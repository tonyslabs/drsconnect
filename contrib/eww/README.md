# Eww integration (optional example)

drsconnect itself ships no desktop widget. This folder is a small, self-contained example for
[Eww](https://github.com/elkowar/eww) users: a panel that shows paired phones (online, battery) and buttons for
camera, pairing code, phone screen, ring, send file, and the phone file manager.

1. Copy `drsconnect-eww` somewhere on your `PATH` (e.g. `~/.local/bin/`) and `chmod +x` it.
   It calls `drsconnectd`, `drsconnect-cam` and `drsconnect-files` (installed by `make install`).
2. Copy `drsconnect.yuck` and `drsconnect.scss` into your Eww config dir, then add
   `(include "drsconnect.yuck")` to `eww.yuck` and `@import "drsconnect";` to `eww.scss`.
3. `eww open drsconnect_win`.

Call `eww` with an absolute `-c <config dir>` from scripts and keybindings: mixing relative and absolute config
paths can start a second daemon that steals the socket and leaves orphaned windows.

Overrides: `DRSCONNECT_BIN`, `DRSCONNECT_CAM_BIN`, `DRSCONNECT_FILES_BIN` point to custom binaries.
