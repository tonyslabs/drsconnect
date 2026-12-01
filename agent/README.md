# drsconnectd — Desktop Go Agent

HTTP + WebSocket daemon that listens exclusively on the `tailscale0` IPv4 interface (port `7474` by default). Wire contract: [`../docs/PROTOCOL.md`](../docs/PROTOCOL.md).

## Build and Test

```sh
cd agent
go build -o drsconnectd ./cmd/drsconnectd
go vet ./... && go test ./... -race
```

Unit tests inject test doubles and never invoke `xdotool`, `xclip`, `notify-send`, or a real Tailscale socket.

## Configure Allowed Nodes

`allowed_nodes` in `~/.config/drsconnect/config.toml` starts empty (`[]`), and `drsconnectd run` refuses to start until at least one Tailscale node hostname (first DNS label, lowercase) is allowed:

```sh
./drsconnectd allow my-phone           # add a phone hostname to allowed_nodes
./drsconnectd allow --list             # print allowed hostnames
./drsconnectd allow --remove my-phone  # remove a hostname from allowed_nodes
```

If `drsconnectd` is already running when you update `allowed_nodes`, restart it (`systemctl --user restart drsconnectd`) so the new allowlist takes effect.

## Run

```sh
./drsconnectd run                        # binds to <tailscale0 IPv4>:7474 (exits if tailscale0 has no IPv4)
./drsconnectd run --listen 100.x.y.z:7474
```

Runtime dependencies on the Linux desktop (X11 session): `xdotool`, `xclip`, `notify-send`, and Tailscale (`tailscaled` LocalAPI at `/var/run/tailscale/tailscaled.sock`).

Configuration and state live in `~/.config/drsconnect/` (`0700`, overridable via `DRSCONNECT_CONFIG_DIR`):

- `config.toml` (`0600`) — `listen`, `allowed_nodes`, and `download_dir` (created automatically if missing).
- `devices.json` (`0600`) — paired device names and `sha256(token)` digests only (raw tokens are never stored).
- `admin.sock` (`0600`) — local Unix socket used by CLI subcommands while the daemon is running.

## CLI Subcommands

```sh
./drsconnectd pair                # print a single-use 6-digit code valid for 120 s (agent must be running)
./drsconnectd devices             # list paired devices, online state, and battery level
./drsconnectd revoke my-phone     # delete the device's token and close its active sessions
./drsconnectd ring [on|off]       # ring (or silence) the paired phone at max alarm volume
./drsconnectd send <file>         # offer a local file (<= 2 GiB) for download to the phone
./drsconnectd version             # print version
```

## `systemd --user` Service

From the repository root, `make install` installs `drsconnectd` to `~/.local/bin/drsconnectd` and [`packaging/systemd/drsconnectd.service`](../packaging/systemd/drsconnectd.service) to `~/.config/systemd/user/drsconnectd.service`.

Example unit (`~/.config/systemd/user/drsconnectd.service`):

```ini
[Unit]
Description=drsconnect agent (phone <-> desktop over Tailscale)
Documentation=https://github.com/tonyslabs/drsconnect
After=graphical-session.target
StartLimitIntervalSec=0

[Service]
Type=simple
ExecStart=%h/.local/bin/drsconnectd run
# xdotool / xclip / notify-send require access to the X11 session
Environment=DISPLAY=:0
Environment=XAUTHORITY=%h/.Xauthority
Restart=on-failure
RestartSec=5
NoNewPrivileges=yes
RestrictAddressFamilies=AF_UNIX AF_INET AF_INET6 AF_NETLINK
MemoryMax=256M

[Install]
WantedBy=default.target
```

Enable and start it after allowing your phone:

```sh
drsconnectd allow my-phone
systemctl --user daemon-reload
systemctl --user enable --now drsconnectd
```
