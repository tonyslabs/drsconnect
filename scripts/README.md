# Desktop Scripts (`drsconnect-cam`, `drsconnect-files` & `drsconnect-adb`)

Optional desktop utilities that work alongside `drsconnectd` over USB ADB or wireless ADB over Tailscale:

- **`drsconnect-cam`** — Exposes your Android phone's camera as a Linux V4L2 webcam (`drsconnect-camera`) via `scrcpy` + `v4l2loopback`, and mirrors/controls the phone's screen in a desktop window.
- **`drsconnect-files`** — GTK3 graphical file manager for your phone's `/sdcard` storage over `adb` (supports drag-and-drop uploads, batch downloads, opening files locally, creating folders, renaming, and deleting).

- **`drsconnect-adb`** — Keeps wireless ADB to the phone alive over Tailscale: if the phone rebooted and lost `adb tcpip 5555`, it finds the wireless-debugging port and restores the fixed port. Reads `DRSCONNECT_WIFI` (`host:port`) from `~/.config/drsconnect/phone.conf`; usage `drsconnect-adb [--quiet]`.

None of the scripts ever invokes `sudo`.

## Requirements

- `adb` and `scrcpy` (v2.0+ required for `--video-source=camera`).
- For the virtual webcam (`drsconnect-cam start`): `v4l2loopback` kernel module (`v4l2loopback-dkms`, `v4l-utils`), plus `ffplay` (`ffmpeg`) for `drsconnect-cam preview`.
- For `drsconnect-files`: Python 3 with PyGObject and GTK 3 (`python3-gi`, `gir1.2-gtk-3.0`).
- USB debugging enabled and authorized on `my-phone`.

## Configuration (`~/.config/drsconnect/phone.conf` & Environment Variables)

Both `drsconnect-cam` and `drsconnect-files` read optional settings from `~/.config/drsconnect/phone.conf` (or `$XDG_CONFIG_HOME/drsconnect/phone.conf`; override the file path with `DRSCONNECT_CONFIG`).

- Format: plain `KEY=VALUE` lines with optional quotes and `#` comments.
- The file is parsed safely as data—**never** `source`d or evaluated by a shell.
- **Environment variables always take precedence** over values in `phone.conf`.

| Variable | Legacy Alias | Default | Description |
|---|---|---|---|
| `DRSCONNECT_ADB` | — | `adb` in `PATH` | Path to the `adb` executable. |
| `DRSCONNECT_SCRCPY` | — | `scrcpy` in `PATH` | Path to the `scrcpy` executable (`drsconnect-cam`). |
| `DRSCONNECT_SERIAL` | `DRSCONNECT_CAM_SERIAL` | *(auto)* | USB serial of your phone (`adb devices`). If unset and exactly one authorized ADB device is connected, that device is used automatically. |
| `DRSCONNECT_WIFI` | `DRSCONNECT_CAM_WIFI` | *(unset)* | Wireless ADB endpoint (`host:port`, e.g. `100.x.y.z:5555` over Tailscale). Used as an automatic fallback via `adb connect` when USB is unplugged. If unset, no wireless connection is attempted. |
| `DRSCONNECT_SCREEN_MARGIN_TOP` | — | `48` | Pixels reserved at the top of the primary monitor (for a desktop bar) when sizing and placing the `drsconnect-cam screen` window. |
| `DRSCONNECT_FILES_ROOT` | — | `/sdcard` | Remote root directory to confine `drsconnect-files`. |

Example `~/.config/drsconnect/phone.conf`:

```ini
# Phone identifiers (USB serial + optional ADB over Tailscale)
DRSCONNECT_SERIAL=YOUR_USB_SERIAL
DRSCONNECT_WIFI=100.x.y.z:5555

# Optional custom tool paths or top bar margin
# DRSCONNECT_ADB=/usr/bin/adb
# DRSCONNECT_SCRCPY=/usr/local/bin/scrcpy
DRSCONNECT_SCREEN_MARGIN_TOP=48
```

### Wireless ADB over Tailscale (Optional)

To use `drsconnect-cam` and `drsconnect-files` without a USB cable:

1. Connect `my-phone` via USB once and enable TCP/IP mode on port `5555`:
   ```sh
   adb tcpip 5555
   ```
2. Set `DRSCONNECT_WIFI=100.x.y.z:5555` (your phone's Tailscale IPv4) in `~/.config/drsconnect/phone.conf` and unplug the cable.

> **Limitation:** Android resets `adb tcpip 5555` every time the phone reboots. After a phone restart, plug in the USB cable once and run `adb tcpip 5555` again.

## Loading `v4l2loopback` (Virtual Camera Kernel Module)

`drsconnect-cam start` looks for a V4L2 loopback device whose card label is `drsconnect-camera`. Install and load the module manually with `sudo`:

```sh
# Install module and V4L2 utilities (Debian/Ubuntu)
sudo apt install v4l2loopback-dkms v4l-utils linux-headers-$(uname -r)

# Load immediately for the current boot (creates /dev/video10 "drsconnect-camera-raw", which scrcpy feeds, and /dev/video11 "drsconnect-camera", the corrected stream apps should use; the desktop app produces video11. With a single device the old layout still works but the stream arrives mirrored)
sudo modprobe v4l2loopback devices=2 exclusive_caps=1,1 card_label=drsconnect-camera-raw,drsconnect-camera video_nr=10,11
```

### Making `v4l2loopback` Persistent Across Reboots

Create `/etc/modules-load.d/drsconnect-v4l2loopback.conf` and `/etc/modprobe.d/drsconnect-v4l2loopback.conf` (or copy the ready-made files from [`../packaging/modprobe/`](../packaging/modprobe/)):

```sh
sudo install -m 0644 packaging/modprobe/modules-load.conf /etc/modules-load.d/drsconnect-v4l2loopback.conf
sudo install -m 0644 packaging/modprobe/v4l2loopback.conf /etc/modprobe.d/drsconnect-v4l2loopback.conf
```

Equivalent file contents if creating them manually:

- `/etc/modules-load.d/drsconnect-v4l2loopback.conf`:
  ```text
  v4l2loopback
  ```
- `/etc/modprobe.d/drsconnect-v4l2loopback.conf`:
  ```text
  options v4l2loopback devices=2 exclusive_caps=1,1 card_label=drsconnect-camera-raw,drsconnect-camera video_nr=10,11
  ```

## Using `drsconnect-cam`

```sh
# Check dependencies, ADB device authorization, and v4l2loopback status
drsconnect-cam doctor

# List available phone cameras and supported resolutions
drsconnect-cam list

# Start virtual webcam (defaults: --facing back --size 1280x720 --fps 30 --bitrate 6M)
drsconnect-cam start
drsconnect-cam start --facing front --size 1920x1080 --fps 30 --bitrate 8M

# Check status, preview locally with ffplay, or stop
drsconnect-cam status
drsconnect-cam preview
drsconnect-cam stop

# Mirror and control the phone screen in a desktop window (with clipboard sync & audio)
drsconnect-cam screen
drsconnect-cam screen --max-size 1100 --bitrate 8M --no-audio
drsconnect-cam screen-status
drsconnect-cam screen-stop
```

If multiple Android devices are connected, pass `--serial SERIAL` (or set `DRSCONNECT_SERIAL`).

For a quick camera latency check, open an on-screen stopwatch on `my-laptop`, point the phone camera at it, and compare real time against `drsconnect-cam preview`.

## Using `drsconnect-files`

```sh
drsconnect-files
```

Opens a GTK3 file browser rooted at `/sdcard` (or `DRSCONNECT_FILES_ROOT`). Drag and drop files from your Linux desktop to upload them to the current folder, or select remote items to download, open locally (`xdg-open`), rename, or delete.

Run the script unit tests from `scripts/` with:

```sh
python3 -m unittest discover -s drsconnect_files/tests -t .
```
