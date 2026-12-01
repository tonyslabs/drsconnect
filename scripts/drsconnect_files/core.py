"""Pure logic + adb wrapper for drsconnect-files. Does not depend on GTK."""
import os
import posixpath
import re
import shlex
import shutil
import subprocess
from dataclasses import dataclass
from typing import List, Optional, Tuple

CONFIG_KEYS = ("DRSCONNECT_ADB", "DRSCONNECT_SCRCPY", "DRSCONNECT_SERIAL", "DRSCONNECT_WIFI",
               "DRSCONNECT_CAM_SERIAL", "DRSCONNECT_CAM_WIFI", "DRSCONNECT_SCREEN_MARGIN_TOP",
               "DRSCONNECT_FILES_ROOT")
_ALIASES = {"DRSCONNECT_SERIAL": "DRSCONNECT_CAM_SERIAL", "DRSCONNECT_WIFI": "DRSCONNECT_CAM_WIFI"}


def config_path(env=None) -> str:
    env = os.environ if env is None else env
    explicit = env.get("DRSCONNECT_CONFIG")
    if explicit:
        return explicit
    base = env.get("XDG_CONFIG_HOME") or os.path.join(os.path.expanduser("~"), ".config")
    return os.path.join(base, "drsconnect", "phone.conf")


def parse_conf(text: str) -> dict:
    """Parse KEY=VALUE lines ('#' comment lines, optional quotes). Never evaluates anything;
    unknown keys are ignored."""
    out = {}
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, _, val = line.partition("=")
        key, val = key.strip(), val.strip()
        if len(val) >= 2 and val[0] == val[-1] and val[0] in "\"'":
            val = val[1:-1]
        if key in CONFIG_KEYS:
            out[key] = val
    return out


def load_config(env=None, path=None) -> dict:
    """Effective settings: environment wins over the config file."""
    env = os.environ if env is None else env
    path = path or config_path(env)
    try:
        with open(path, encoding="utf-8") as fh:
            file_vals = parse_conf(fh.read())
    except OSError:
        file_vals = {}
    cfg = {}
    for key in CONFIG_KEYS:
        if env.get(key):
            cfg[key] = env[key]
        elif key in file_vals and not (key in _ALIASES and env.get(_ALIASES[key])):
            cfg[key] = file_vals[key]
    return cfg


def _settings():
    cfg = load_config()
    adb = cfg.get("DRSCONNECT_ADB") or shutil.which("adb") or ""
    serial = cfg.get("DRSCONNECT_SERIAL") or cfg.get("DRSCONNECT_CAM_SERIAL") or ""
    wifi = cfg.get("DRSCONNECT_WIFI") or cfg.get("DRSCONNECT_CAM_WIFI") or ""
    return cfg, adb, serial, wifi


_CFG, ADB, SERIAL, WIFI_SERIAL = _settings()
ROOT = _CFG.get("DRSCONNECT_FILES_ROOT", "/sdcard")
MAX_ENTRIES = 5000


class FilesError(Exception):
    """Error with a message ready to show to the user."""


# ---------------------------------------------------------------- rutas

def sanitize_remote_path(path: str, root: str = ROOT) -> str:
    """Normalize a remote path and require it to stay inside `root`."""
    root = posixpath.normpath(root)
    if not path or "\x00" in path or "\n" in path or "\r" in path:
        raise FilesError("Invalid path.")
    if not path.startswith("/"):
        path = posixpath.join(root, path)
    norm = posixpath.normpath(path)
    if norm.startswith("//"):  # normpath conserva '//' inicial
        norm = "/" + norm.lstrip("/")
    if norm != root and not norm.startswith(root.rstrip("/") + "/"):
        raise FilesError("Path outside %s: not allowed." % root)
    return norm


def validate_name(name: str) -> str:
    """Single-component name (rename / new folder)."""
    name = name.strip()
    if not name or name in (".", "..") or "/" in name or "\x00" in name \
            or "\n" in name or "\r" in name:
        raise FilesError("Invalid name (empty, or containing \"/\" or line breaks).")
    return name


def quote(path: str) -> str:
    return shlex.quote(path)


def parent_of(path: str, root: str = ROOT) -> str:
    root = posixpath.normpath(root)
    if posixpath.normpath(path) == root:
        return root
    return posixpath.dirname(posixpath.normpath(path)) or root


# ---------------------------------------------------------------- parseo

@dataclass
class Entry:
    name: str
    is_dir: bool
    size: int
    mtime: str  # "YYYY-MM-DD HH:MM"


_LS_RE = re.compile(
    r"^(?P<type>[-dlcbps])(?P<perm>[rwxsStT-]{9})[.+@]?\s+\d+\s+\S+\s+\S+\s+"
    r"(?P<size>\d+(?:,\s*\d+)?)\s+"
    r"(?P<date>\d{4}-\d\d-\d\d)\s+(?P<time>\d\d:\d\d)(?::\d\d(?:\.\d+)?)?"
    r"(?:\s+[+-]\d{4})?\s(?P<name>.+)$"
)


def parse_ls(output: str) -> List[Entry]:
    """Parse toybox `ls -lAL --full-time` output. Ignores "total" and
    non-matching lines; names may contain spaces and accents."""
    entries = []
    for line in output.splitlines():
        m = _LS_RE.match(line.rstrip("\r"))
        if not m:
            continue
        name = m.group("name")
        if name in (".", ".."):
            continue
        t = m.group("type")
        size = m.group("size")
        size = int(size.split(",")[-1].strip()) if "," in size else int(size)
        entries.append(Entry(name, t == "d", size, "%s %s" % (m.group("date"), m.group("time"))))
    return entries


def sort_entries(entries: List[Entry]) -> List[Entry]:
    return sorted(entries, key=lambda e: (not e.is_dir, e.name.casefold()))


def human_size(n: int) -> str:
    v = float(n)
    for unit in ("B", "KB", "MB", "GB"):
        if v < 1024 or unit == "GB":
            return "%d B" % v if unit == "B" else "%.1f %s" % (v, unit)
        v /= 1024
    return "%d B" % n


def translate_error(text: str) -> str:
    t = (text or "").lower()
    if any(k in t for k in ("no devices", "device offline", "not found", "unauthorized",
                            "closed", "no such device", "cannot connect", "failed to connect",
                            "transport")) and "no such file" not in t:
        return "The phone is not connected or got disconnected."
    if "permission denied" in t or "operation not permitted" in t:
        return "Permission denied: Android does not allow touching that path."
    if "no space" in t:
        return "Not enough space on the destination."
    if "read-only" in t:
        return "The destination is read-only."
    if "no such file" in t or "does not exist" in t:
        return "The file or folder no longer exists."
    if "not a directory" in t:
        return "Not a folder."
    if "file exists" in t:
        return "Something with that name already exists."
    return (text or "Unknown error.").strip()[:400]


def uris_to_paths(data: str) -> List[str]:
    """Convert a text/uri-list (drag & drop) into local paths."""
    from urllib.parse import unquote, urlparse
    out = []
    for line in data.splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        u = urlparse(line)
        if u.scheme == "file":
            out.append(unquote(u.path))
    return out


# ---------------------------------------------------------------- adb

ADB_MISSING = ('adb not found. Install it (e.g. "sudo apt install adb") or set DRSCONNECT_ADB.')
NOT_CONNECTED = "Phone not connected."
NOT_CONNECTED_MARK = "not connected"


def _run(args, timeout=30, adb=None) -> subprocess.CompletedProcess:
    try:
        return subprocess.run(args, capture_output=True, timeout=timeout)
    except FileNotFoundError:
        raise FilesError(ADB_MISSING)
    except subprocess.TimeoutExpired:
        raise FilesError("The phone took too long to respond.")


def _text(b: bytes) -> str:
    return b.decode("utf-8", "replace")


def select_device(adb=None, serial=None, wifi=None) -> str:
    """Same logic as drsconnect-cam: use DRSCONNECT_SERIAL if set; otherwise the single
    authorized ADB device (several -> error). DRSCONNECT_WIFI is tried only if configured."""
    adb = ADB if adb is None else adb
    requested = SERIAL if serial is None else serial
    wifi = WIFI_SERIAL if wifi is None else wifi
    if not adb:
        raise FilesError(ADB_MISSING)

    def devices():
        r = _run([adb, "devices"], 15, adb)
        if r.returncode != 0:
            raise FilesError("Could not query adb.")
        res = []
        for line in _text(r.stdout).splitlines()[1:]:
            parts = line.split("\t")
            if len(parts) >= 2 and parts[1].strip() == "device":
                res.append(parts[0])
        return res

    def try_wifi():
        try:
            subprocess.run([adb, "connect", wifi], capture_output=True, timeout=6)
        except (subprocess.TimeoutExpired, OSError):
            pass
        return devices()

    devs = devices()
    if requested:
        if requested not in devs and wifi:
            devs = try_wifi()
            if requested not in devs and wifi in devs:
                requested = wifi
        if requested not in devs:
            raise FilesError("%s (%s is not connected or not authorized)." % (NOT_CONNECTED, requested))
        return requested
    if not devs and wifi:
        devs = try_wifi()
    if not devs:
        raise FilesError("%s No authorized Android device found; connect the phone by USB "
                         "with USB debugging enabled." % NOT_CONNECTED)
    if len(devs) > 1:
        raise FilesError("Several Android devices are connected (%s). Set DRSCONNECT_SERIAL "
                         "to choose one." % ", ".join(devs))
    return devs[0]


class Phone:
    def __init__(self, serial: str, root: str = ROOT):
        self.serial = serial
        self.root = root

    def _p(self, path: str) -> str:
        return sanitize_remote_path(path, self.root)

    def _adb(self, *args, timeout=60) -> subprocess.CompletedProcess:
        if not ADB:
            raise FilesError(ADB_MISSING)
        return _run([ADB, "-s", self.serial, *args], timeout)

    def _shell(self, cmd: str, timeout=60) -> subprocess.CompletedProcess:
        return self._adb("shell", cmd, timeout=timeout)

    def _check(self, r: subprocess.CompletedProcess):
        if r.returncode != 0:
            raise FilesError(translate_error(_text(r.stderr) or _text(r.stdout)))

    def list_dir(self, path: str) -> Tuple[List[Entry], bool]:
        path = self._p(path)
        r = self._shell("ls -lAL --full-time -- %s/" % quote(path.rstrip("/")))
        out = _text(r.stdout)
        if r.returncode != 0 and not out.strip():
            raise FilesError(translate_error(_text(r.stderr) or out))
        entries = parse_ls(out)
        truncated = len(entries) > MAX_ENTRIES
        return sort_entries(entries[:MAX_ENTRIES]), truncated

    def exists(self, path: str) -> bool:
        return self._shell("test -e %s" % quote(self._p(path))).returncode == 0

    def mkdir(self, path: str):
        self._check(self._shell("mkdir -- %s" % quote(self._p(path))))

    def delete(self, path: str):
        path = self._p(path)
        if path == posixpath.normpath(self.root):
            raise FilesError("Cannot delete the root folder.")
        self._check(self._shell("rm -rf -- %s" % quote(path), timeout=600))

    def rename(self, src: str, dst: str):
        src, dst = self._p(src), self._p(dst)
        if self.exists(dst):
            raise FilesError("\"%s\" already exists." % posixpath.basename(dst))
        self._check(self._shell("mv -- %s %s" % (quote(src), quote(dst))))

    def pull(self, remote: str, local_dir: str):
        remote = self._p(remote)
        os.makedirs(local_dir, exist_ok=True)
        self._check(self._adb("pull", remote, local_dir + "/", timeout=3600))

    def push(self, local: str, remote_dir: str):
        remote_dir = self._p(remote_dir)
        if not os.path.exists(local):
            raise FilesError("Local file does not exist: %s" % local)
        self._check(self._adb("push", local, remote_dir + "/", timeout=3600))

    def free_space(self) -> Optional[str]:
        r = self._shell("df -k %s | tail -1" % quote(self.root))
        try:
            f = _text(r.stdout).split()
            return "%s free" % human_size(int(f[3]) * 1024)
        except (IndexError, ValueError):
            return None
