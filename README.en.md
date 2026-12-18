# drsconnect

[Español](README.md) · **English**

**drsconnect** connects your Android phone and Linux desktop over [Tailscale](https://tailscale.com): share clipboards and files in both directions, mirror Android notifications, control your computer's cursor and keyboard from the phone, ring a misplaced phone, and use your phone's camera or screen over ADB.

It consists of a small Go daemon (`drsconnectd`), a native Kotlin/Jetpack Compose Android app (`dev.drs.connect`), and optional desktop helper scripts (`drsconnect-cam` and `drsconnect-files`).

## Features

- **Clipboard push** — Send your phone's clipboard to your Linux X11 clipboard (`clipboard` and `primary` selections) in one tap from an Android Quick Settings tile.
- **Bidirectional file transfer** — Share files from any Android app straight to `~/Downloads/drsconnect/`, send files from your Linux terminal to `Download/drsconnect/` on the phone (`drsconnectd send`), or browse the phone's storage with an optional GTK3/ADB file manager (`drsconnect-files`).
- **Notification mirroring** — Forward Android notifications to your Linux desktop via `notify-send`, keep dismissals in sync, and mute noisy apps per package name.
- **Remote touchpad & keyboard** — Control the mouse cursor with single-finger movement, tap-to-click, double-tap drag, two-finger right-click, and two-finger scroll. Send navigation keys, `F1`–`F12`, common shortcuts, media/brightness controls, or typed text.
- **Find my phone (ring)** — Trigger a full-volume alarm on your phone from your computer (`drsconnectd ring`), even when the phone is on silent or vibrate.
- **Phone webcam & screen mirroring** — Expose your phone's front or back camera as a Linux V4L2 webcam (`drsconnect-camera`) for video calls, or open an interactive window with your phone's screen (`drsconnect-cam`).
- **Device & battery status** — Check online state and battery level from the CLI (`drsconnectd devices`), with an optional [Eww](https://github.com/elkowar/eww) bar/panel example in [`contrib/eww/`](contrib/eww/README.md).

## Screenshots

| Touchpad & keys | System | Optional Eww panel |
|---|---|---|
| <img src="docs/images/app-touchpad.png" width="240" alt="Touchpad tab with keys panel"> | <img src="docs/images/app-system.png" width="240" alt="System tab"> | <img src="docs/images/eww-panel.png" width="320" alt="Eww panel with phone status and actions"> |

The optional desktop file manager for the phone's storage (`drsconnect-files`):

<img src="docs/images/desktop-files.png" width="640" alt="drsconnect-files window listing /sdcard">

The desktop panel (QtQuick), showing the phone's status and the camera, mirror, ring and files actions. It lives in [`desktop/`](desktop/README.md) and is optional:

<img src="docs/images/desktop-app.png" width="640" alt="drsconnect desktop panel showing the phone status and actions">

## Desktop panel (optional)

On top of the CLI and scripts, [`desktop/`](desktop/README.md) ships a QtQuick/PySide6 panel for X11 with the phone status, shortcuts to camera, mirror, ring and files, and desktop widgets. Setup and usage are in [`desktop/README.md`](desktop/README.md) (in Spanish).

## Architecture

All `drsconnectd` traffic travels exclusively over your Tailscale network (`tailscale0`), encrypted end-to-end by WireGuard. The Android phone always initiates the connection to the desktop agent.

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

## Requirements

### Core (Agent & App)

- **Linux desktop with an X11 session** — `xdotool`, `xclip`, and `notify-send` (`libnotify-bin` / `libnotify`).
- **Tailscale** — Installed, signed in, and connected to the same tailnet on both `my-laptop` and `my-phone`.
- **Go** — Go toolchain (to build `drsconnectd` from source).
- **Android 8.0+ (API 26+)** — Phone running the Tailscale app; JDK 21 and Android SDK (API 35) if building the APK locally.

### Optional (Camera, Screen Mirroring & ADB File Manager)

- **`adb`** and **`scrcpy`** (v2.0+ required for `--video-source=camera`).
- **`v4l2loopback`** kernel module (`v4l2loopback-dkms` and `v4l-utils`) for the virtual webcam, plus `ffplay` (`ffmpeg`) for local camera preview.
- **Python 3 + GTK 3** (`python3-gi`, `gir1.2-gtk-3.0`) for the `drsconnect-files` graphical phone file manager.

On Debian/Ubuntu, install the desktop runtime dependencies with:

```sh
sudo apt install xdotool xclip libnotify-bin
```

## Step-by-Step Installation

### 1. Build and install on Linux (`my-laptop`)

Using `make` (installs binaries to `~/.local/bin` and the systemd user unit to `~/.config/systemd/user/drsconnectd.service`, without `sudo`):

```sh
git clone https://github.com/tonyslabs/drsconnect.git
cd drsconnect
make install
```

Make sure `~/.local/bin` is on your `PATH`.

<details>
<summary>Manual build & systemd setup (without Make)</summary>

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

Verify `Environment=DISPLAY=:0` and `Environment=XAUTHORITY=%h/.Xauthority` in `~/.config/systemd/user/drsconnectd.service` match your X11 session.
</details>

### 2. Allow your phone's Tailscale hostname

`drsconnectd` refuses to start while `allowed_nodes` is empty. Find your phone's Tailscale hostname (the first label shown in `tailscale status`, e.g. `my-phone`) and authorize it:

```sh
drsconnectd allow my-phone
```

You can inspect or update the allowlist at any time:

```sh
drsconnectd allow --list
drsconnectd allow --remove my-phone
```

### 3. Enable and start the user systemd service

```sh
systemctl --user enable --now drsconnectd
```

Check that it bound to your `tailscale0` IPv4 address:

```sh
journalctl --user -u drsconnectd -n 20
```

### 4. Build and install the Android APK (`my-phone`)

Build the debug APK and install it over USB with `adb` (or copy `app-debug.apk` to your phone):

```sh
cd android
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 5. Pair the phone with your computer

1. Make sure Tailscale is connected on both `my-laptop` and `my-phone`.
2. On `my-laptop`, generate a single-use 6-digit pairing code (valid for 120 seconds):
   ```sh
   drsconnectd pair
   # Code: 482917  (valid for 120 s, single use)
   # Agent: 100.x.y.z:7474
   ```
3. Open **drsconnect** on `my-phone`. In the **Nodes** tab, enter the `IP:port` printed by `drsconnectd pair` (for example `100.x.y.z:7474`) and the 6-digit code, then tap **Pair**.
4. Open the **System** tab in the app and grant:
   - **Notification access** — Required so Android lets drsconnect read and mirror incoming notifications.
   - **Unrestricted battery** — Prevents Android OEM power managers from killing the persistent WebSocket connection in the background.
   - **drsconnect alerts** (Android 13+) — Shows transfer progress and connection status notifications.

## Usage

### Clipboard (Phone → Computer)

Edit your Android Quick Settings panel and drag the **Clipboard** tile (`drsconnect`) into your active tiles. Tapping the tile briefly brings `drsconnect` to the foreground (required by Android 10+ clipboard restrictions), reads the current text clipboard (up to 32 KiB), and copies it to both the `clipboard` (`Ctrl+V`) and `primary` (middle-click) selections on `my-laptop`.

### File Sharing

- **Phone → Computer:** Select one or more files in any Android app, tap **Share**, and choose **drsconnect**. Files are uploaded to `~/Downloads/drsconnect/` (up to 2 GiB per file, SHA-256 verified, never overwriting existing files — duplicates get ` (1)`, ` (2)`, etc.) and trigger a desktop notification.
- **Computer → Phone:** Offer any regular file (up to 2 GiB) from your terminal:
  ```sh
  drsconnectd send ~/Pictures/photo.jpg
  ```
  The phone downloads it automatically into `Download/drsconnect/`, verifies its SHA-256 digest, and posts a notification.
- **ADB File Browser (optional):** Launch `drsconnect-files` on your Linux desktop for a full GTK3 dual-direction file manager over `/sdcard` (supports drag-and-drop uploads, batch downloads, folder creation, rename, and delete over USB or wireless ADB).

### Notification Mirroring

Once **Notification access** is enabled in the **System** tab, notifications posted on `my-phone` appear on `my-laptop` via `notify-send`. Dismissing a notification on the phone closes the matching desktop notification. To silence specific chatty apps, open **System → Muted apps → Edit** and add their Android package names (e.g. `com.example.app`).

### Touchpad & Remote Keyboard

Open the **Touchpad** tab in the Android app:

- **Move cursor:** Drag with one finger.
- **Left click:** Single-finger tap.
- **Right click:** Two-finger tap.
- **Drag and drop:** Double-tap and hold/drag on the second tap.
- **Scroll:** Two-finger vertical or horizontal drag.
- **Special keys & shortcuts:** Switch between **Keys** (`Esc`, `Tab`, sticky `Ctrl`/`Alt`/`Super`/`Shift`, `Del`, `PrtSc`, `Home`, `End`, `PgUp`, `PgDn`), **F1–F12**, **Shortcuts** (`Copy`, `Paste`, `Cut`, `Undo`, `Redo`, `Find`, `Save`, `Alt+Tab`, etc.), and **Media** (playback, volume, brightness).
- **Type text:** Enter text (up to 256 characters) in the bottom field and tap **Send** to type it into the focused window on `my-laptop`.

### Ring Your Phone

```sh
drsconnectd ring        # start ringing at maximum alarm volume
drsconnectd ring off    # stop ringing
```

You can also tap **Silence** in the **System** tab on the phone.

### Phone Camera & Screen Mirroring

`drsconnect-cam` uses `scrcpy` and `adb` (over USB or Tailscale TCP) to turn your phone into a Linux V4L2 webcam or mirror its screen. See [`scripts/README.md`](scripts/README.md) for full configuration (`~/.config/drsconnect/phone.conf`, wireless ADB, and persistent kernel module setup).

```sh
# Load the virtual V4L2 camera device once (requires root)
sudo modprobe v4l2loopback devices=2 exclusive_caps=1,1 card_label=drsconnect-camera-raw,drsconnect-camera video_nr=10,11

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

### Managing Paired Devices

```sh
drsconnectd devices           # list paired devices, online state, and battery %
drsconnectd revoke my-phone   # delete token and immediately close active sessions
drsconnectd version           # print agent version
```

## Security Model

- **Tailscale-only network binding:** `drsconnectd` binds strictly to the IPv4 address of `tailscale0` (port `7474` by default) and rejects unspecified addresses (`0.0.0.0` or `::`). On Android, the app only connects to Tailscale CGNAT addresses (`100.64.0.0/10`) or MagicDNS names (`*.ts.net`). WireGuard encrypts all traffic in transit.
- **Two-layer fail-closed authentication:**
  1. **Node identity (Layer 1):** For every HTTP request and WebSocket upgrade, `drsconnectd` queries Tailscale's LocalAPI (`WhoIs` via `/var/run/tailscale/tailscaled.sock`) using the real TCP `RemoteAddr` (never HTTP headers). If the peer's Tailscale hostname is not in `allowed_nodes`, the request is rejected with `403 Forbidden`.
  2. **Device token (Layer 2):** Pairing uses a 6-digit single-use CSPRNG code valid for 120 seconds; 5 failed attempts lock pairing until a new code is requested locally. Successful pairing issues a 256-bit Bearer token. The server stores only `sha256(token)` in `~/.config/drsconnect/devices.json` (`0600`) and compares hashes in constant time. The Android app encrypts the token at rest using AES-GCM backed by the Android Keystore.
- **Local admin socket:** CLI commands (`pair`, `revoke`, `ring`, `send`, `devices`) talk to the running daemon over `~/.config/drsconnect/admin.sock` created with `0600` permissions inside `~/.config/drsconnect` (`0700`).
- **No shell execution & strict key whitelist:** Desktop actions invoke `xdotool`, `xclip`, and `notify-send` directly via `exec.Command` with fixed argument arrays—never through `sh -c`. `key.press` only accepts an explicit whitelist of navigation, function, and media keys (or single alphanumeric keys combined with modifiers), and explicitly rejects `ctrl+alt` combinations (preventing `Ctrl+Alt+F1..F12` VT switching or `Ctrl+Alt+Del`).
- **Resource limits & privacy-preserving logs:** WebSocket frames are capped at 64 KiB, `clipboard.push` at 32 KiB, `text.type` at 256 characters, `pointer.move` deltas at ±200 px and 120 messages/s, and file transfers at 2 GiB (max 4 concurrent uploads). Sockets sending >20 invalid frames per minute are disconnected. Logs never record clipboard contents, notification text, or tokens.

See [`SECURITY.md`](SECURITY.md) for the full threat model and vulnerability reporting instructions, and [`docs/PROTOCOL.md`](docs/PROTOCOL.md) for the wire specification.

## Troubleshooting

- **`allowed_nodes is empty` on startup:** Run `drsconnectd allow my-phone` (using your phone's Tailscale machine name, lowercase) before starting `drsconnectd`. If `drsconnectd` was already running when you changed `allowed_nodes`, restart it with `systemctl --user restart drsconnectd`.
- **`tailscale0 interface not found`:** Ensure `tailscaled` is running and connected (`tailscale status` and `tailscale ip -4`). When run via systemd, `drsconnectd.service` automatically retries every 5 seconds until `tailscale0` has an IPv4 address.
- **Phone gets `This phone is not allowed` (`403`) when pairing:** Check `tailscale status` on `my-laptop` to confirm the phone's exact hostname (first DNS label), add it with `drsconnectd allow <hostname>`, and restart `drsconnectd`.
- **Touchpad, clipboard, or notifications do nothing on Linux:** Verify you are running an **X11** session (`echo $XDG_SESSION_TYPE` outputs `x11`), `xdotool`, `xclip`, and `notify-send` are installed, and `DISPLAY` / `XAUTHORITY` in `~/.config/systemd/user/drsconnectd.service` match your active session.
- **Phone disconnects when the screen is off:** Enable **Unrestricted battery** in the app's **System** tab, and disable any vendor-specific background sleep limits (for example, Samsung *Settings → Battery → Background usage limits → Never auto sleeping apps*) for both **drsconnect** and **Tailscale**.
- **`drsconnect-camera` not found:** Run `drsconnect-cam doctor` and load `v4l2loopback` with `card_label=drsconnect-camera` (see [`scripts/README.md`](scripts/README.md)).
- **Wireless camera / screen mirroring stops working after rebooting the phone:** Android disables TCP/IP ADB on every reboot. Reconnect the USB cable once and run `adb tcpip 5555`.

## Status & Limitations

`drsconnect` is early-stage software (`v0.1.0`). Please keep these current limitations in mind:

- **X11 only:** Input injection (`xdotool`) and clipboard integration (`xclip`) require X11 on Linux. Wayland compositors are not supported.
- **Manual Android notification access:** Android does not allow apps to request Notification Listener access via an in-app runtime prompt; you must toggle it manually in Android System Settings (reachable from the **System** tab).
- **ADB over TCP resets on phone reboot:** Wireless webcam, screen mirroring, and `drsconnect-files` over Tailscale rely on `adb tcpip 5555`, which Android resets every time the phone restarts.
- **Debug APK only for now:** Prebuilt signed release APKs are not published yet; build and install the debug APK from `android/` with Gradle.
- **One-way clipboard in v1:** Clipboard sync currently pushes from Android to Linux (`clipboard.set` from desktop to phone is reserved in the protocol for a future release).

## Documentation

- [`docs/PROTOCOL.md`](docs/PROTOCOL.md) — HTTP, WebSocket, and admin socket wire specification.
- [`agent/README.md`](agent/README.md) — Go daemon (`drsconnectd`) build, CLI, and configuration reference.
- [`android/README.md`](android/README.md) — Android client build, install, and setup guide.
- [`scripts/README.md`](scripts/README.md) — `drsconnect-cam`, `drsconnect-files`, `phone.conf`, and `v4l2loopback` setup.
- [`contrib/eww/README.md`](contrib/eww/README.md) — Optional Eww desktop panel integration.
- [`SECURITY.md`](SECURITY.md) — Vulnerability disclosure policy and threat model.

## License

Released under the [MIT License](LICENSE). Copyright (c) 2026 tonyslabs.
