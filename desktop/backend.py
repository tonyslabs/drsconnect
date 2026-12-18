"""Backend de la interfaz de escritorio de drsconnect.

Habla con el agente por su socket unix de administración (solo lectura + acciones
tipadas), consulta tailscale para la ruta y lanza los scripts existentes. Nunca
usa shell: todos los comandos son listas de argumentos.
"""
import http.client
import json
import os
import shutil
import socket
import subprocess
import tempfile
import threading
import time
from pathlib import Path
from urllib.parse import unquote, urlparse

from PySide6.QtCore import Property, QObject, QTimer, Signal, Slot

HOME = Path.home()
CONF = Path(os.environ.get("XDG_CONFIG_HOME", HOME / ".config")) / "drsconnect"
RUNTIME = Path(os.environ.get("XDG_RUNTIME_DIR", "/tmp"))
SCRIPTS = Path(os.environ.get("DRSCONNECT_SCRIPTS", Path(__file__).resolve().parent.parent / "scripts"))
DOWNLOADS = HOME / "Downloads" / "drsconnect"
CAM_LOG = Path(os.environ.get("XDG_STATE_HOME", HOME / ".local/state")) / "drsconnect" / "cam.log"


class _UnixConn(http.client.HTTPConnection):
    def __init__(self, path):
        super().__init__("localhost", timeout=3)
        self._path = path

    def connect(self):
        self.sock = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
        self.sock.settimeout(3)
        self.sock.connect(self._path)


def admin(method, path, body=None):
    """Llamada al socket admin del agente. Devuelve (status, json|None)."""
    conn = _UnixConn(str(CONF / "admin.sock"))
    try:
        data = json.dumps(body).encode() if body is not None else None
        conn.request(method, path, body=data, headers={"Content-Type": "application/json"})
        r = conn.getresponse()
        raw = r.read()
        try:
            return r.status, json.loads(raw or b"null")
        except ValueError:
            return r.status, None
    except OSError:
        return 0, None
    finally:
        conn.close()


def tailnet_peers():
    try:
        out = subprocess.run(["tailscale", "status", "--json"], capture_output=True, text=True, timeout=4).stdout
        peers = json.loads(out).get("Peer") or {}
    except (OSError, ValueError, subprocess.SubprocessError):
        return []
    rows = []
    for p in peers.values():
        rows.append({"host": p.get("HostName", ""), "dns": (p.get("DNSName") or "").split(".")[0], "os": p.get("OS", ""), "online": bool(p.get("Online")),
                     "direct": bool(p.get("CurAddr")), "relay": p.get("Relay", "")})
    return rows


def friendly_error(text):
    """Convierte la salida de los scripts/scrcpy en una causa corta para el usuario."""
    t = (text or "").lower()
    rules = (
        ("v4l2loopback", "falta el módulo v4l2loopback (cámara virtual)"),
        ("drsconnect-camera device not found", "no existe la cámara virtual (v4l2loopback)"),
        ("not connected or not authorized", "el móvil no está conectado por ADB (USB o inalámbrico)"),
        ("unauthorized", "el móvil no autorizó la depuración USB"),
        ("no authorized", "el móvil no está autorizado en ADB"),
        ("no adb device", "no hay móvil conectado por ADB"),
        ("no device", "no hay móvil conectado por ADB"),
        ("device not found", "no hay móvil conectado por ADB"),
        ("more than one", "hay varios móviles ADB: define DRSCONNECT_SERIAL"),
        ("scrcpy not found", "scrcpy no está instalado"),
        ("camera access", "Android denegó el acceso a la cámara"),
        ("could not open camera", "no se pudo abrir la cámara del móvil"),
        ("permission denied", "permiso denegado"),
        ("busy", "la cámara está en uso por otra app"),
    )
    for needle, msg in rules:
        if needle in t:
            return msg
    lines = [ln.strip() for ln in (text or "").splitlines() if ln.strip()]
    last = lines[-1] if lines else ""
    last = last.removeprefix("Error:").strip()
    return last[:90] or "causa desconocida"


def tail_text(path, n=15):
    try:
        return "\n".join(Path(path).read_text(errors="replace").splitlines()[-n:])
    except OSError:
        return ""


def cam_facing(pidfile=None):
    """'back' | 'front' según el scrcpy de la webcam en marcha (por su línea de comandos)."""
    try:
        pid = Path(pidfile or RUNTIME / "drsconnect-cam.pid").read_text().strip()
        for arg in Path("/proc", pid, "cmdline").read_bytes().split(b"\0"):
            if arg.startswith(b"--camera-facing="):
                return arg.split(b"=", 1)[1].decode()
    except (OSError, ValueError):
        pass
    return "back"


def video_by_label(label):
    for d in sorted(Path("/sys/class/video4linux").glob("video*")):
        try:
            if (d / "name").read_text().strip() == label:
                return "/dev/" + d.name
        except OSError:
            continue
    return None


def find_video():
    """Dispositivo donde escribe scrcpy: 'drsconnect-camera-raw' (modo dos cámaras) o el 'drsconnect-camera' clásico."""
    return os.environ.get("DRSCONNECT_VIDEO") or video_by_label("drsconnect-camera-raw") \
        or video_by_label("drsconnect-camera") or "/dev/video10"


def find_fixed_output():
    """Cámara virtual corregida que ven las apps; solo existe con dos dispositivos v4l2loopback."""
    return video_by_label("drsconnect-camera") if video_by_label("drsconnect-camera-raw") else None


PREVIEW_TITLE = "drsconnect-cam"
PREVIEW_LONG, PREVIEW_SHORT = 320, 180   # 16:9 (el flujo de la webcam es 1280x720)
SENSOR = {"back": 90, "front": 270}      # orientación típica del sensor en Android (Galaxy S incluido)


def needed_cw(facing, rotation):
    """Grados en sentido horario para ver la imagen derecha, dado el giro del teléfono (0..3 = 0/90/180/270°).
    Fórmula estándar de Android: trasera (sensor - giro), frontal (sensor + giro)."""
    deg = (rotation % 4) * 90
    return (SENSOR["back"] - deg) % 360 if facing == "back" else (SENSOR["front"] + deg) % 360


def preview_geometry(theta, facing="back"):
    """(ancho, alto, filtro de vídeo) de la vista previa: giro de theta° horarios y un volteo horizontal
    DESPUÉS del giro (el flujo de scrcpy llega en espejo en ambas cámaras, medido en un Galaxy S21)."""
    filters = {0: [], 90: ["transpose=1"], 180: ["transpose=1", "transpose=1"], 270: ["transpose=2"]}
    portrait = theta in (90, 270)
    w, h = (PREVIEW_SHORT, PREVIEW_LONG) if portrait else (PREVIEW_LONG, PREVIEW_SHORT)
    chain = filters.get(theta, []) + ["hflip"]
    return w, h, ",".join(chain) or None


def preview_argv(video, anchor, theta=0, facing="back", fixed=False):
    """ffplay sin marco y de baja latencia sobre el v4l2loopback (sin buffers ni sincronía de reloj).
    anchor = (borde derecho, borde superior): la ventana queda pegada arriba a la derecha."""
    w, h, vf = preview_geometry(theta, facing)
    if fixed:
        # el corrector ya giró y quitó el espejo: solo se recortan las barras negras si el móvil va vertical
        vf = "crop=ih*9/16:ih" if theta in (90, 270) else None
    argv = ["ffplay", "-loglevel", "error", "-noborder", "-alwaysontop", "-window_title", PREVIEW_TITLE,
            "-x", str(w), "-y", str(h), "-left", str(anchor[0] - w), "-top", str(anchor[1]),
            "-fflags", "nobuffer", "-flags", "low_delay", "-framedrop", "-probesize", "32",
            "-analyzeduration", "0", "-sync", "ext"]
    if vf:
        argv += ["-vf", vf]
    return argv + ["-f", "v4l2", "-framerate", "30", "-video_size", "1280x720", "-i", video]


def fix_argv(raw, out, theta):
    """ffmpeg que gira (según el teléfono), quita el espejo y republica en 1280x720 fijo (barras negras si va vertical)."""
    rot = {0: [], 90: ["transpose=1"], 180: ["transpose=1", "transpose=1"], 270: ["transpose=2"]}.get(theta, [])
    chain = rot + ["hflip", "scale=-2:720", "pad=1280:720:(ow-iw)/2:0:black", "format=yuyv422"]
    return ["ffmpeg", "-loglevel", "error", "-fflags", "nobuffer", "-flags", "low_delay", "-f", "v4l2",
            "-framerate", "30", "-video_size", "1280x720", "-i", raw, "-vf", ",".join(chain), "-f", "v4l2", out]


def read_conf():
    out = {}
    try:
        for line in (CONF / "phone.conf").read_text().splitlines():
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                out[k.strip()] = v.strip().strip("'\"")
    except OSError:
        pass
    return {**out, **{k: v for k, v in os.environ.items() if k.startswith("DRSCONNECT_")}}


def phone_rotation():
    """Giro actual del teléfono (0..3) vía ADB; None si no se puede leer."""
    c = read_conf()
    adb = c.get("DRSCONNECT_ADB") or "adb"
    try:
        devs = subprocess.run([adb, "devices"], capture_output=True, text=True, timeout=4).stdout.splitlines()[1:]
        ok = [ln.split()[0] for ln in devs if ln.split()[1:2] == ["device"]]
        if not ok:
            return None
        want = [c.get("DRSCONNECT_SERIAL"), c.get("DRSCONNECT_WIFI")]
        serial = next((w for w in want if w in ok), ok[0])
        out = subprocess.run([adb, "-s", serial, "shell", "dumpsys display | grep -m1 -o 'mCurrentOrientation=[0-9]'"],
                             capture_output=True, text=True, timeout=5).stdout
        return int(out.strip().split("=")[1])
    except (OSError, subprocess.SubprocessError, ValueError, IndexError):
        return None


def pid_alive(path, needle=None):
    try:
        pid = Path(path).read_text().strip()
        if not pid.isdigit():
            return False
        if needle is None:
            return Path("/proc", pid).exists()
        return needle.encode() in Path("/proc", pid, "cmdline").read_bytes()
    except OSError:
        return False


def route_label(peer):
    if not peer or not peer["online"]:
        return "sin ruta"
    return "directo" if peer["direct"] else ("relay " + peer["relay"]).strip()


def human_age(ts, now=None):
    d = max(0, int((now or time.time()) - ts))
    if d < 60:
        return "ahora"
    if d < 3600:
        return f"{d // 60} min"
    if d < 86400:
        return f"{d // 3600} h"
    return f"{d // 86400} d"


def recent_files(limit=4, root=DOWNLOADS):
    try:
        items = [p for p in root.iterdir() if p.is_file()]
    except OSError:
        return []
    items.sort(key=lambda p: p.stat().st_mtime, reverse=True)
    return [{"name": p.name, "age": human_age(p.stat().st_mtime), "size": p.stat().st_size, "path": str(p)}
            for p in items[:limit]]


MODELS = {  # prefijo de modelo Samsung -> (nombre comercial, relación alto/ancho)
    "SM-G990": ("Galaxy S21 FE", 2.17), "SM-G991": ("Galaxy S21", 2.17), "SM-G996": ("Galaxy S21+", 2.17),
    "SM-G998": ("Galaxy S21 Ultra", 2.18), "SM-S901": ("Galaxy S22", 2.17), "SM-S906": ("Galaxy S22+", 2.17),
    "SM-S908": ("Galaxy S22 Ultra", 2.18), "SM-S911": ("Galaxy S23", 2.17), "SM-S916": ("Galaxy S23+", 2.17),
    "SM-S918": ("Galaxy S23 Ultra", 2.18), "SM-S921": ("Galaxy S24", 2.17), "SM-S926": ("Galaxy S24+", 2.17),
    "SM-S928": ("Galaxy S24 Ultra", 2.18),
}


def model_info(name):
    """Nombre comercial y proporciones a partir del modelo que reporta el teléfono."""
    n = (name or "").upper()
    for k, (title, ratio) in MODELS.items():
        if n.startswith(k):
            return {"title": title, "ratio": ratio, "brand": "samsung"}
    if n.startswith("IPHONE"):
        return {"title": name, "ratio": 2.16, "brand": "apple"}
    return {"title": name or "Teléfono", "ratio": 2.1, "brand": "android"}


def allowed_nodes():
    """Hostnames de tailnet permitidos en el agente (config.toml), en orden."""
    try:
        import tomllib
        cfg = tomllib.loads((CONF / "config.toml").read_text())
        return [str(x).lower() for x in cfg.get("allowed_nodes", [])]
    except (OSError, ValueError):
        return []


def build_state(devices_json, peers, cam, screen, ring, allowed=()):
    """Une el estado del agente con tailscale. Función pura (testeable)."""
    phones = [p for p in peers if p["os"].lower() in ("android", "ios")]
    rows = []
    devs = (devices_json or {}).get("devices") or []
    for i, d in enumerate(devs):
        online = bool(d.get("online"))
        # el agente identifica por modelo; tailscale por hostname. Se asocia por
        # allowed_nodes (mismo orden) y, sin eso, por el único teléfono en línea
        peer = None
        if len(allowed) == len(devs):
            peer = next((p for p in peers if p.get("dns", "").lower() == allowed[i]), None)
        if peer is None:
            online_phones = [p for p in phones if p["online"]]
            peer = online_phones[0] if len(online_phones) == 1 else None
        if not online:
            peer = None
        rows.append({"name": d.get("name", ""), "model": model_info(d.get("name", "")), "online": online,
                     "battery": d.get("battery") if online else -1,
                     "route": route_label(peer) if online else "sin conexión"})
    return {"devices": rows, "cam": cam, "screen": screen, "ring": ring}


class Backend(QObject):
    changed = Signal()
    toast = Signal(str)
    pairResult = Signal(str, int)
    switchingChanged = Signal()

    def __init__(self, fake=False, fakecam=False, parent=None):
        super().__init__(parent)
        self._fake = fake
        self._fakecam = fakecam
        self.preview_anchor = (0, 0)   # (borde derecho, borde superior) del monitor primario; lo fija main.py
        self._ringing = False       # estado local de «sonando» (el agente no lo expone)
        self._pv = None
        self._fx = None             # corrector ffmpeg (raw -> cámara virtual corregida)
        self._pv_want = False
        self._facing = "back"       # cámara elegida desde la ventana (se usa al encender)
        self._switching = False
        self._state = {"devices": [], "cam": False, "screen": False, "ring": False, "agent": False}
        self._files = []
        self._peers = []
        self._peers_at = 0.0
        self._lock = threading.Lock()
        self.changed.connect(lambda: None)
        self._timer = QTimer(self)
        self._timer.setInterval(4000)
        self._timer.timeout.connect(self.refresh)
        self._timer.start()
        self.refresh()

    # ---- propiedades para QML ----
    def _get_state(self):
        return self._state

    def _get_files(self):
        return self._files

    state = Property("QVariant", _get_state, notify=changed)
    files = Property("QVariant", _get_files, notify=changed)

    # ---- refresco en hilo ----
    @Slot()
    def refresh(self):
        threading.Thread(target=self._poll, daemon=True).start()

    def _poll(self):
        if self._fake:
            state = {"devices": [{"name": "SM-G991U1", "model": model_info("SM-G991U1"), "online": True, "battery": 82, "route": "directo"}],
                     "cam": self._fakecam, "screen": False, "ring": False, "agent": True, "facing": self._facing}
            files = [{"name": "foto_0412.jpg", "age": "3 min", "size": 2_400_000, "path": ""},
                     {"name": "presupuesto.pdf", "age": "1 h", "size": 310_000, "path": ""},
                     {"name": "nota.txt", "age": "2 d", "size": 900, "path": ""}]
        else:
            status, dj = admin("GET", "/devices")
            if time.time() - self._peers_at > 8:
                self._peers, self._peers_at = tailnet_peers(), time.time()
            state = build_state(dj, self._peers, pid_alive(RUNTIME / "drsconnect-cam.pid", "scrcpy"),
                                pid_alive(RUNTIME / "drsconnect-screen.pid", "--window-title=drsconnect"),
                                self._ringing, allowed_nodes())
            state["agent"] = status == 200
            state["facing"] = cam_facing() if state["cam"] else self._facing
            files = recent_files()
        if not self._fake:
            self._sync_preview(bool(state["cam"]))
        with self._lock:
            changed = state != self._state or files != self._files
            self._state, self._files = state, files
        if changed:
            self.changed.emit()

    # ---- acciones (todas tipadas; sin shell) ----
    def _spawn(self, argv):
        try:
            subprocess.Popen(argv, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                             stderr=subprocess.DEVNULL, start_new_session=True)
            return True
        except OSError:
            self.toast.emit("No se pudo lanzar " + os.path.basename(argv[0]))
            return False

    @Slot(bool)
    def setCamera(self, on):
        self._toggle("cam", on, ("--facing", self._facing) if on else ())

    @Slot(bool)
    def setScreen(self, on):
        self._toggle("screen", on)

    def _fail(self, what, detail):
        """Avisa en la ventana (toast) y en el escritorio (dunst) de que algo no arrancó."""
        msg = f"{what}: {detail}"
        self.toast.emit(msg)
        try:
            subprocess.Popen(["notify-send", "-a", "drsconnect", "-u", "normal", "-i", "dialog-warning",
                              f"No se pudo activar {what.lower()}", detail],
                             stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        except OSError:
            pass

    def _toggle(self, kind, on, extra=()):
        if self._fake:
            return
        what = "La cámara" if kind == "cam" else "El espejo"
        cmd = ("start" if kind == "cam" else "screen") if on else ("stop" if kind == "cam" else "screen-stop")
        pidfile = RUNTIME / ("drsconnect-cam.pid" if kind == "cam" else "drsconnect-screen.pid")
        needle = "scrcpy" if kind == "cam" else "--window-title=drsconnect"

        def run():
            # la salida va a un fichero: los scripts dejan scrcpy en segundo plano y un pipe nunca cerraría
            with tempfile.TemporaryFile() as out:
                try:
                    rc = subprocess.run([str(SCRIPTS / "drsconnect-cam"), cmd, *extra], stdin=subprocess.DEVNULL,
                                        stdout=out, stderr=subprocess.STDOUT, timeout=30,
                                        start_new_session=True).returncode
                except (OSError, subprocess.SubprocessError) as e:
                    rc = -1
                    out.write(str(e).encode())
                out.seek(0)
                text = out.read().decode(errors="replace")
            if on:
                if rc != 0:
                    self._fail(what, friendly_error(text))
                else:
                    # scrcpy puede morir segundos después de lanzarse (permiso de cámara, USB, etc.)
                    ok = True
                    for _ in range(12):
                        time.sleep(0.5)
                        if not pid_alive(pidfile, needle):
                            ok = False
                            break
                    if not ok:
                        self._fail(what, friendly_error(tail_text(CAM_LOG)) if kind == "cam"
                                   else friendly_error(text) if text.strip() else "se cerró al abrirse")
            elif rc != 0:
                self.toast.emit(f"No se pudo desactivar {what.lower()}")
            self.refresh()
        threading.Thread(target=run, daemon=True).start()

    def _get_switching(self):
        return self._switching

    switching = Property(bool, _get_switching, notify=switchingChanged)

    @Slot(str)
    def setFacing(self, facing):
        """Elige cámara trasera/frontal. Con la webcam encendida se reinicia (scrcpy no cambia en caliente)."""
        if facing not in ("back", "front"):
            return
        self._facing = facing
        if self._fake or not pid_alive(RUNTIME / "drsconnect-cam.pid", "scrcpy"):
            self._state = {**self._state, "facing": facing}
            self.changed.emit()
            return

        def run():
            self._switching = True
            self.switchingChanged.emit()
            self._stop_preview()
            try:
                subprocess.run([str(SCRIPTS / "drsconnect-cam"), "stop"], stdin=subprocess.DEVNULL,
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=15)
                for _ in range(20):          # esperar a que scrcpy suelte el dispositivo
                    if not pid_alive(RUNTIME / "drsconnect-cam.pid", "scrcpy"):
                        break
                    time.sleep(0.2)
                time.sleep(0.5)
                self._toggle("cam", True, ("--facing", facing))
                time.sleep(3.5)
            finally:
                self._switching = False
                self.switchingChanged.emit()
                self.refresh()
        threading.Thread(target=run, daemon=True).start()

    # ---- vista previa: ffplay sin marco, en tiempo real, solo mientras la webcam está encendida ----
    def _preview_running(self):
        return self._pv is not None and self._pv.poll() is None

    def _stop_preview(self):
        self._pv_want = False
        if self._preview_running():
            self._pv.terminate()
        self._pv = None
        self._stop_fix()

    def _stop_fix(self):
        if self._fx is not None and self._fx.poll() is None:
            self._fx.terminate()
        self._fx = None

    def _start_fix(self, theta):
        """Corrector para las apps (OBS, Zoom…): solo si hay dos cámaras virtuales cargadas."""
        out = find_fixed_output()
        self._stop_fix()
        if not out:
            return
        try:
            self._fx = subprocess.Popen(fix_argv(find_video(), out, theta), stdin=subprocess.DEVNULL,
                                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, start_new_session=True)
        except OSError:
            self._fx = None

    def _sync_preview(self, cam_on):
        if self._fake:
            return
        if not cam_on or self._switching:
            self._stop_preview()
        elif not self._pv_want:
            self._pv_want = True
            threading.Thread(target=self._preview_loop, daemon=True).start()

    def _preview_loop(self):
        """Mantiene la vista previa: la reinicia si la cámara cambia o el teléfono gira (imagen siempre derecha)."""
        theta = None
        facing = None
        last_rot = 0
        while self._pv_want:
            rot = phone_rotation()
            last_rot = last_rot if rot is None else rot
            cur = cam_facing()
            want = needed_cw(cur, last_rot)
            changed = want != theta or cur != facing
            fx_dead = find_fixed_output() is not None and (self._fx is None or self._fx.poll() is not None)
            if changed or fx_dead:
                self._start_fix(want)
            if changed or not self._preview_running():
                if self._preview_running():
                    self._pv.terminate()
                    time.sleep(0.15)
                theta, facing = want, cur
                out = find_fixed_output()
                if out:
                    time.sleep(1.5)        # que el corrector abra la cámara corregida antes de leerla
                if shutil.which("bspc"):      # solo bspwm; en otros gestores se ignora
                    subprocess.run(["bspc", "rule", "-a", "ffplay", "-o", "state=floating", "sticky=on"],
                                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                try:
                    self._pv = subprocess.Popen(preview_argv(out or find_video(), self.preview_anchor, theta, facing, fixed=bool(out)),
                                                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                                stderr=subprocess.DEVNULL, start_new_session=True)
                except OSError:
                    self.toast.emit("ffplay no está instalado: sin vista previa")
                    self._pv_want = False
                    return
                self._place_preview(theta)
            time.sleep(1.5)
        if self._preview_running():
            self._pv.terminate()
        self._stop_fix()

    def _place_preview(self, theta):
        """bspwm puede recolocar la ventana: se fija arriba a la derecha, encima y en todos los escritorios."""
        w, _, _ = preview_geometry(theta)
        x, y = self.preview_anchor[0] - w, self.preview_anchor[1]
        if not shutil.which("xdotool"):   # opcional: ffplay ya se abre con -left/-top/-alwaysontop
            return
        for _ in range(25):
            time.sleep(0.2)
            try:
                r = subprocess.run(["xdotool", "search", "--name", "^" + PREVIEW_TITLE + "$"], capture_output=True, text=True)
                ids = r.stdout.split()
                if ids:
                    wid = ids[0]
                    subprocess.run(["xdotool", "windowmove", wid, str(x), str(y)], stderr=subprocess.DEVNULL)
                    if shutil.which("wmctrl"):
                        subprocess.run(["wmctrl", "-i", "-r", hex(int(wid)), "-b", "add,above,sticky,skip_taskbar,skip_pager"],
                                       stderr=subprocess.DEVNULL)
                    return
            except (OSError, ValueError):
                return

    @Slot(bool)
    def ring(self, on):
        def run():
            s, _ = admin("POST", "/ring", {"on": on})
            if s == 200:
                self._ringing = bool(on)
            self.toast.emit("Sonando el móvil" if (s == 200 and on) else "Móvil en silencio" if s == 200
                            else "El móvil no está en línea")
        if not self._fake:
            threading.Thread(target=run, daemon=True).start()

    @Slot()
    def pair(self):
        def run():
            s, j = admin("POST", "/pair")
            if s == 200 and j:
                self.pairResult.emit(str(j.get("code", "")), int(j.get("expires_in", 0)))
            else:
                self.toast.emit("El agente no responde")
        if self._fake:
            self.pairResult.emit("482915", 300)
            return
        threading.Thread(target=run, daemon=True).start()

    @Slot(str)
    def sendFile(self, path):
        path = unquote(urlparse(path).path) if path.startswith("file://") else path

        def run():
            s, _ = admin("POST", "/send", {"path": path})
            self.toast.emit("Archivo enviado" if s == 200 else "No se pudo enviar el archivo")
        if not self._fake:
            threading.Thread(target=run, daemon=True).start()

    @Slot()
    def openPhoneFiles(self):
        if not self._fake:
            self._spawn([str(SCRIPTS / "drsconnect-files")])

    @Slot()
    def openDownloads(self):
        if not self._fake:
            self._spawn(["xdg-open", str(DOWNLOADS)])

    @Slot(str)
    def openPath(self, path):
        if path and not self._fake:
            self._spawn(["xdg-open", path])
