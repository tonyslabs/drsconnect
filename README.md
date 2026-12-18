# drsconnect

**Español** · [English](README.en.md)

**drsconnect** conecta tu teléfono Android y tu escritorio Linux a través de [Tailscale](https://tailscale.com): comparte el portapapeles y archivos en ambas direcciones, refleja las notificaciones de Android, controla el cursor y el teclado de tu computadora desde el teléfono, haz sonar un teléfono extraviado y usa la cámara o la pantalla de tu teléfono mediante ADB.

Consta de un pequeño demonio en Go (`drsconnectd`), una aplicación nativa para Android en Kotlin/Jetpack Compose (`dev.drs.connect`) y scripts auxiliares opcionales para el escritorio (`drsconnect-cam` y `drsconnect-files`).

## Características

- **Envío de portapapeles** — Envía el portapapeles de tu teléfono al portapapeles X11 de Linux (selecciones `clipboard` y `primary`) con un solo toque desde un mosaico de Configuración rápida de Android.
- **Transferencia bidireccional de archivos** — Comparte archivos desde cualquier aplicación de Android directamente a `~/Downloads/drsconnect/`, envía archivos desde tu terminal de Linux a `Download/drsconnect/` en el teléfono (`drsconnectd send`) o explora el almacenamiento del teléfono con un gestor de archivos opcional en GTK3/ADB (`drsconnect-files`).
- **Espejo de notificaciones** — Reenvía las notificaciones de Android a tu escritorio Linux mediante `notify-send`, mantén sincronizados los descartes y silencia aplicaciones ruidosas por nombre de paquete.
- **Touchpad y teclado remotos** — Controla el cursor del ratón con movimiento de un dedo, toque para clic, doble toque para arrastrar, clic derecho con dos dedos y desplazamiento con dos dedos. Envía teclas de navegación, `F1`–`F12`, atajos comunes, controles multimedia y de brillo, o texto escrito.
- **Encontrar mi teléfono (hacer sonar)** — Activa una alarma a máximo volumen en tu teléfono desde tu computadora (`drsconnectd ring`), incluso cuando el teléfono esté en silencio o en vibración.
- **Cámara web y espejo de pantalla del teléfono** — Expón la cámara frontal o trasera de tu teléfono como una cámara web V4L2 en Linux (`drsconnect-camera`) para videollamadas, o abre una ventana interactiva con la pantalla de tu teléfono (`drsconnect-cam`).
- **Estado del dispositivo y batería** — Consulta el estado de conexión y el nivel de batería desde la CLI (`drsconnectd devices`), con un ejemplo opcional de barra/panel para [Eww](https://github.com/elkowar/eww) en [`contrib/eww/`](contrib/eww/README.md).

## Capturas de pantalla

| **Touchpad** y teclas | **System** | Panel opcional de Eww |
|---|---|---|
| <img src="docs/images/app-touchpad.png" width="240" alt="Pestaña Touchpad con panel de teclas"> | <img src="docs/images/app-system.png" width="240" alt="Pestaña System"> | <img src="docs/images/eww-panel.png" width="320" alt="Panel de Eww con el estado del teléfono y acciones"> |

El gestor de archivos de escritorio opcional para el almacenamiento del teléfono (`drsconnect-files`):

<img src="docs/images/desktop-files.png" width="640" alt="Ventana de drsconnect-files listando /sdcard">

Panel de escritorio (QtQuick), con el estado del teléfono y las acciones de cámara, espejo, sonar y archivos. Está en [`desktop/`](desktop/README.md) y es opcional:

<img src="docs/images/desktop-app.png" width="640" alt="Panel de escritorio de drsconnect con el estado del teléfono y las acciones">

## Panel de escritorio (opcional)

Además de la CLI y los scripts, [`desktop/`](desktop/README.md) incluye un panel QtQuick/PySide6 para X11 con el estado del teléfono, accesos a cámara, espejo, sonar y archivos, y widgets de escritorio. Instalación y uso en [`desktop/README.md`](desktop/README.md).

## Arquitectura

Todo el tráfico de `drsconnectd` viaja exclusivamente a través de tu red Tailscale (`tailscale0`), cifrado de extremo a extremo por WireGuard. El teléfono Android siempre inicia la conexión hacia el agente de escritorio.

```text
  my-phone (Android 8+, 100.x.y.z)             my-laptop (Linux + X11, 100.x.y.z)
 +--------------------------------+           +----------------------------------------+
 | drsconnect Android app         |           | drsconnectd                            |
 |  - Nodes / Pair / Status       |  HTTP +   |  - Listens ONLY on <tailscale0>:7474   |
 |  - Touchpad & Key panels       | WebSocket |  - Layer 1: Tailscale LocalAPI WhoIs   |
 |  - NotificationListenerService |==========>|             (tailscaled.sock)          |
 |  - Quick Settings Clipboard    | WireGuard |  - Layer 2: SHA-256 Bearer token auth  |
 |  - Share sheet & FileReceiver  |  :7474    |  - Runs xdotool, xclip, notify-send    |
 |  - Alarm RingController        |           |  - ~/Downloads/drsconnect/             |
 +--------------------------------+           +-------------------+--------------------+
                                                                  | Unix socket (0600)
                                                                  | ~/.config/drsconnect/admin.sock
                                                                  v
                                                CLI: drsconnectd pair | devices | revoke
                                                     drsconnectd send | ring | allow

 +--------------------------------+           +----------------------------------------+
 | Android adbd                   |  USB or   | Optional desktop scripts               |
 |  - Camera & display capture    |<=========>|  - drsconnect-cam (scrcpy + v4l2)      |
 |  - /sdcard storage             |  ADB/TCP  |    -> /dev/video10 (drsconnect-camera) |
 +--------------------------------+           |  - drsconnect-files (GTK3 + adb)       |
                                              +----------------------------------------+
```

## Requisitos

### Principales (agente y aplicación)

- **Escritorio Linux con sesión X11** — `xdotool`, `xclip` y `notify-send` (`libnotify-bin` / `libnotify`).
- **Tailscale** — Instalado, con sesión iniciada y conectado a la misma tailnet tanto en `my-laptop` como en `my-phone`.
- **Go** — Toolchain de Go (para compilar `drsconnectd` desde el código fuente).
- **Android 8.0+ (API 26+)** — Teléfono ejecutando la aplicación de Tailscale; JDK 21 y Android SDK (API 35) si compilas el APK localmente.

### Opcionales (cámara, espejo de pantalla y gestor de archivos ADB)

- **`adb`** y **`scrcpy`** (se requiere v2.0+ para `--video-source=camera`).
- Módulo del kernel **`v4l2loopback`** (`v4l2loopback-dkms` y `v4l-utils`) para la cámara web virtual, además de `ffplay` (`ffmpeg`) para la vista previa local de la cámara.
- **Python 3 + GTK 3** (`python3-gi`, `gir1.2-gtk-3.0`) para el gestor gráfico de archivos del teléfono `drsconnect-files`.

En Debian/Ubuntu, instala las dependencias de ejecución del escritorio con:

```sh
sudo apt install xdotool xclip libnotify-bin
```

## Instalación paso a paso

### 1. Compilar e instalar en Linux (`my-laptop`)

Usando `make` (instala los binarios en `~/.local/bin` y la unidad de usuario de systemd en `~/.config/systemd/user/drsconnectd.service`, sin `sudo`):

```sh
git clone https://github.com/tonyslabs/drsconnect.git
cd drsconnect
make install
```

Asegúrate de que `~/.local/bin` esté en tu `PATH`.

<details>
<summary>Compilación manual y configuración de systemd (sin Make)</summary>

```sh
cd agent
go build -o ~/.local/bin/drsconnectd ./cmd/drsconnectd
cd ..
install -m 0755 scripts/drsconnect-cam ~/.local/bin/drsconnect-cam
install -m 0755 scripts/drsconnect-files ~/.local/bin/drsconnect-files
cp -r scripts/drsconnect_files ~/.local/bin/
mkdir -p ~/.config/systemd/user
install -m 0644 packaging/systemd/drsconnectd.service ~/.config/systemd/user/drsconnectd.service
systemctl --user daemon-reload
```

Verifica que `Environment=DISPLAY=:0` y `Environment=XAUTHORITY=%h/.Xauthority` en `~/.config/systemd/user/drsconnectd.service` coincidan con tu sesión X11.
</details>

### 2. Autorizar el nombre de host de Tailscale de tu teléfono

`drsconnectd` se niega a iniciar mientras `allowed_nodes` esté vacío. Busca el nombre de host de Tailscale de tu teléfono (la primera etiqueta mostrada en `tailscale status`, p. ej. `my-phone`) y autorízalo:

```sh
drsconnectd allow my-phone
```

Puedes consultar o actualizar la lista de permitidos en cualquier momento:

```sh
drsconnectd allow --list
drsconnectd allow --remove my-phone
```

### 3. Habilitar e iniciar el servicio de usuario de systemd

```sh
systemctl --user enable --now drsconnectd
```

Comprueba que se haya asociado a la dirección IPv4 de tu interfaz `tailscale0`:

```sh
journalctl --user -u drsconnectd -n 20
```

### 4. Compilar e instalar el APK de Android (`my-phone`)

Compila el APK de depuración e instálalo por USB con `adb` (o copia `app-debug.apk` a tu teléfono):

```sh
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 5. Emparejar el teléfono con tu computadora

1. Asegúrate de que Tailscale esté conectado tanto en `my-laptop` como en `my-phone`.
2. En `my-laptop`, genera un código de emparejamiento de 6 dígitos de un solo uso (válido por 120 segundos):
   ```sh
   drsconnectd pair
   # Code: 482917  (valid for 120 s, single use)
   # Agent: 100.x.y.z:7474
   ```
3. Abre **drsconnect** en `my-phone`. En la pestaña **Nodes**, ingresa el `IP:port` mostrado por `drsconnectd pair` (por ejemplo `100.x.y.z:7474`) y el código de 6 dígitos, y luego toca **Pair**.
4. Abre la pestaña **System** en la aplicación y concede:
   - **Notification access** — Necesario para que Android permita a drsconnect leer y reflejar las notificaciones entrantes.
   - **Unrestricted battery** — Evita que los gestores de energía del fabricante en Android cierren la conexión WebSocket persistente en segundo plano.
   - **drsconnect alerts** (Android 13+) — Muestra notificaciones de progreso de transferencia y estado de conexión.

## Uso

### Portapapeles (teléfono → computadora)

Edita el panel de Configuración rápida de Android y arrastra el mosaico **Clipboard** (`drsconnect`) a tus mosaicos activos. Al tocar el mosaico, `drsconnect` pasa brevemente al primer plano (requerido por las restricciones del portapapeles de Android 10+), lee el texto actual del portapapeles (hasta 32 KiB) y lo copia tanto en la selección `clipboard` (`Ctrl+V`) como en `primary` (clic central) de `my-laptop`.

### Compartir archivos

- **Teléfono → Computadora:** Selecciona uno o varios archivos en cualquier aplicación de Android, toca **Share** y elige **drsconnect**. Los archivos se suben a `~/Downloads/drsconnect/` (hasta 2 GiB por archivo, verificados con SHA-256, sin sobrescribir archivos existentes — los duplicados reciben ` (1)`, ` (2)`, etc.) y generan una notificación en el escritorio.
- **Computadora → Teléfono:** Envía cualquier archivo regular (de hasta 2 GiB) desde tu terminal:
  ```sh
  drsconnectd send ~/Pictures/photo.jpg
  ```
  El teléfono lo descarga automáticamente en `Download/drsconnect/`, verifica su resumen SHA-256 y muestra una notificación.
- **Explorador de archivos ADB (opcional):** Ejecuta `drsconnect-files` en tu escritorio Linux para abrir un gestor de archivos bidireccional completo en GTK3 sobre `/sdcard` (admite subida mediante arrastrar y soltar, descargas por lotes, creación de carpetas, renombrado y eliminación por USB o ADB inalámbrico).

### Espejo de notificaciones

Una vez habilitado **Notification access** en la pestaña **System**, las notificaciones publicadas en `my-phone` aparecen en `my-laptop` mediante `notify-send`. Descartar una notificación en el teléfono cierra la notificación correspondiente en el escritorio. Para silenciar aplicaciones específicas con muchas notificaciones, abre **System → Muted apps → Edit** y añade sus nombres de paquete de Android (p. ej. `com.example.app`).

### Touchpad y teclado remotos

Abre la pestaña **Touchpad** en la aplicación de Android:

- **Mover el cursor:** Arrastra con un dedo.
- **Clic izquierdo:** Toque con un dedo.
- **Clic derecho:** Toque con dos dedos.
- **Arrastrar y soltar:** Doble toque manteniendo presionado y arrastrando en el segundo toque.
- **Desplazamiento:** Arrastra con dos dedos en vertical u horizontal.
- **Teclas especiales y atajos:** Alterna entre **Keys** (`Esc`, `Tab`, modificadores fijos `Ctrl`/`Alt`/`Super`/`Shift`, `Del`, `PrtSc`, `Home`, `End`, `PgUp`, `PgDn`), **F1–F12**, **Shortcuts** (`Copy`, `Paste`, `Cut`, `Undo`, `Redo`, `Find`, `Save`, `Alt+Tab`, etc.) y **Media** (reproducción, volumen, brillo).
- **Escribir texto:** Ingresa texto (hasta 256 caracteres) en el campo inferior y toca **Send** para escribirlo en la ventana activa de `my-laptop`.

### Hacer sonar tu teléfono

```sh
drsconnectd ring        # start ringing at maximum alarm volume
drsconnectd ring off    # stop ringing
```

También puedes tocar **Silence** en la pestaña **System** del teléfono.

### Cámara del teléfono y espejo de pantalla

`drsconnect-cam` utiliza `scrcpy` y `adb` (por USB o TCP sobre Tailscale) para convertir tu teléfono en una cámara web V4L2 en Linux o reflejar su pantalla. Consulta [`scripts/README.md`](scripts/README.md) para ver la configuración completa (`~/.config/drsconnect/phone.conf`, ADB inalámbrico y configuración persistente del módulo del kernel).

```sh
# Load the virtual V4L2 camera device once (requires root)
sudo modprobe v4l2loopback devices=1 exclusive_caps=1 card_label=drsconnect-camera video_nr=10

# Check dependencies and start the virtual webcam
drsconnect-cam doctor
drsconnect-cam list
drsconnect-cam start --facing back --size 1280x720 --fps 30
drsconnect-cam preview
drsconnect-cam stop

# Mirror and control the phone screen in a desktop window
drsconnect-cam screen
drsconnect-cam screen-stop
```

### Gestión de dispositivos emparejados

```sh
drsconnectd devices           # list paired devices, online state, and battery %
drsconnectd revoke my-phone   # delete token and immediately close active sessions
drsconnectd version           # print agent version
```

## Modelo de seguridad

- **Asociación de red exclusiva a Tailscale:** `drsconnectd` escucha estrictamente en la dirección IPv4 de `tailscale0` (puerto `7474` por defecto) y rechaza direcciones no especificadas (`0.0.0.0` o `::`). En Android, la aplicación solo se conecta a direcciones CGNAT de Tailscale (`100.64.0.0/10`) o nombres MagicDNS (`*.ts.net`). WireGuard cifra todo el tráfico en tránsito.
- **Autenticación de dos capas con fallo seguro (*fail-closed*):**
  1. **Identidad de nodo (Capa 1):** En cada solicitud HTTP y actualización a WebSocket, `drsconnectd` consulta la LocalAPI de Tailscale (`WhoIs` mediante `/var/run/tailscale/tailscaled.sock`) usando el `RemoteAddr` TCP real (nunca cabeceras HTTP). Si el nombre de host de Tailscale del par no está en `allowed_nodes`, la solicitud se rechaza con `403 Forbidden`.
  2. **Token de dispositivo (Capa 2):** El emparejamiento utiliza un código CSPRNG de 6 dígitos de un solo uso válido durante 120 segundos; 5 intentos fallidos bloquean el emparejamiento hasta que se solicite localmente un código nuevo. Un emparejamiento exitoso emite un token Bearer de 256 bits. El servidor almacena únicamente `sha256(token)` en `~/.config/drsconnect/devices.json` (`0600`) y compara los hashes en tiempo constante. La aplicación de Android cifra el token en reposo usando AES-GCM respaldado por Android Keystore.
- **Socket de administración local:** Los comandos de la CLI (`pair`, `revoke`, `ring`, `send`, `devices`) se comunican con el demonio en ejecución a través de `~/.config/drsconnect/admin.sock`, creado con permisos `0600` dentro de `~/.config/drsconnect` (`0700`).
- **Sin ejecución de shell y lista blanca estricta de teclas:** Las acciones de escritorio invocan `xdotool`, `xclip` y `notify-send` directamente mediante `exec.Command` con arreglos fijos de argumentos, nunca a través de `sh -c`. `key.press` solo acepta una lista blanca explícita de teclas de navegación, función y multimedia (o teclas alfanuméricas individuales combinadas con modificadores), y rechaza explícitamente combinaciones `ctrl+alt` (evitando el cambio de terminal virtual con `Ctrl+Alt+F1..F12` o `Ctrl+Alt+Del`).
- **Límites de recursos y registros respetuosos con la privacidad:** Las tramas WebSocket están limitadas a 64 KiB, `clipboard.push` a 32 KiB, `text.type` a 256 caracteres, los deltas de `pointer.move` a ±200 px y 120 mensajes/s, y las transferencias de archivos a 2 GiB (máximo 4 subidas simultáneas). Los sockets que envían más de 20 tramas inválidas por minuto se desconectan. Los registros nunca guardan el contenido del portapapeles, el texto de las notificaciones ni los tokens.

Consulta [`SECURITY.md`](SECURITY.md) para ver el modelo de amenazas completo y las instrucciones de reporte de vulnerabilidades, y [`docs/PROTOCOL.md`](docs/PROTOCOL.md) para la especificación del protocolo.

## Solución de problemas

- **`allowed_nodes is empty` al iniciar:** Ejecuta `drsconnectd allow my-phone` (usando el nombre de máquina de tu teléfono en Tailscale, en minúsculas) antes de iniciar `drsconnectd`. Si `drsconnectd` ya estaba en ejecución cuando modificaste `allowed_nodes`, reinícialo con `systemctl --user restart drsconnectd`.
- **`tailscale0 interface not found`:** Asegúrate de que `tailscaled` esté en ejecución y conectado (`tailscale status` y `tailscale ip -4`). Cuando se ejecuta mediante systemd, `drsconnectd.service` reintenta automáticamente cada 5 segundos hasta que `tailscale0` tenga una dirección IPv4.
- **El teléfono recibe `This phone is not allowed` (`403`) al emparejar:** Revisa `tailscale status` en `my-laptop` para confirmar el nombre de host exacto del teléfono (primera etiqueta DNS), añádelo con `drsconnectd allow <hostname>` y reinicia `drsconnectd`.
- **El touchpad, el portapapeles o las notificaciones no hacen nada en Linux:** Verifica que estés ejecutando una sesión **X11** (`echo $XDG_SESSION_TYPE` devuelve `x11`), que `xdotool`, `xclip` y `notify-send` estén instalados, y que `DISPLAY` / `XAUTHORITY` en `~/.config/systemd/user/drsconnectd.service` coincidan con tu sesión activa.
- **El teléfono se desconecta cuando se apaga la pantalla:** Activa **Unrestricted battery** en la pestaña **System** de la aplicación y desactiva cualquier límite de suspensión en segundo plano específico del fabricante (por ejemplo, en Samsung: *Settings → Battery → Background usage limits → Never auto sleeping apps*) tanto para **drsconnect** como para **Tailscale**.
- **No se encuentra `drsconnect-camera`:** Ejecuta `drsconnect-cam doctor` y carga `v4l2loopback` con `card_label=drsconnect-camera` (consulta [`scripts/README.md`](scripts/README.md)).
- **La cámara inalámbrica o el espejo de pantalla dejan de funcionar tras reiniciar el teléfono:** Android desactiva ADB por TCP/IP en cada reinicio. Vuelve a conectar el cable USB una vez y ejecuta `adb tcpip 5555`.

## Estado y limitaciones

`drsconnect` es software en etapa temprana (`v0.1.0`). Ten en cuenta las siguientes limitaciones actuales:

- **Solo X11:** La inyección de entrada (`xdotool`) y la integración del portapapeles (`xclip`) requieren X11 en Linux. Los compositores Wayland no están soportados.
- **Acceso manual a notificaciones en Android:** Android no permite que las aplicaciones soliciten acceso al servicio de escucha de notificaciones mediante un diálogo en tiempo de ejecución dentro de la app; debes activarlo manualmente en la configuración del sistema de Android (accesible desde la pestaña **System**).
- **ADB sobre TCP se restablece al reiniciar el teléfono:** La cámara web inalámbrica, el espejo de pantalla y `drsconnect-files` sobre Tailscale dependen de `adb tcpip 5555`, que Android desactiva cada vez que el teléfono se reinicia.
- **Solo APK de depuración por ahora:** Aún no se publican APKs de versión firmados precompilados; compila e instala el APK de depuración desde `android/` con Gradle.
- **Portapapeles unidireccional en v1:** Actualmente la sincronización del portapapeles envía desde Android hacia Linux (`clipboard.set` del escritorio al teléfono está reservado en el protocolo para una versión futura).

## Documentación

- [`docs/PROTOCOL.md`](docs/PROTOCOL.md) — Especificación del protocolo para HTTP, WebSocket y el socket de administración.
- [`agent/README.md`](agent/README.md) — Referencia de compilación, CLI y configuración del demonio en Go (`drsconnectd`).
- [`android/README.md`](android/README.md) — Guía de compilación, instalación y configuración del cliente Android.
- [`scripts/README.md`](scripts/README.md) — Configuración de `drsconnect-cam`, `drsconnect-files`, `phone.conf` y `v4l2loopback`.
- [`contrib/eww/README.md`](contrib/eww/README.md) — Integración opcional con el panel de escritorio Eww.
- [`SECURITY.md`](SECURITY.md) — Política de divulgación de vulnerabilidades y modelo de amenazas.

## Licencia

Publicado bajo la [Licencia MIT](LICENSE). Copyright (c) 2026 tonyslabs.
