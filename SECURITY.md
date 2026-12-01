# Security Policy

## Reporting a Vulnerability

Please **do not** report security vulnerabilities through public GitHub issues, discussions, or pull requests.

Instead, report them privately using **GitHub Security Advisories**:

- **Report URL:** <https://github.com/tonyslabs/drsconnect/security/advisories/new>

When submitting a report, please include:

1. The affected component (`agent`, `android`, or `scripts`).
2. Exact steps to reproduce or a minimal proof of concept.
3. What an attacker would need (e.g., network position, tailnet membership, local user access) and the potential impact.

We will acknowledge receipt and work with you on a fix before any public disclosure.

## Supported Versions

| Version | Supported |
|---|---|
| `0.1.x` / `main` | Yes |

## Threat Model Summary

### Assets protected

- Desktop X11 session input (mouse cursor, keystrokes, typed text) and clipboard.
- Desktop filesystem (preventing arbitrary file reads, overwrites, or path traversal).
- Mirrored notification contents, clipboard text, and device credentials.

### Trust boundaries & assumptions

- **Untrusted:** Local Wi-Fi / LAN segments, the public internet, and **other nodes on the same tailnet** that are neither in `allowed_nodes` nor paired.
- **Trusted:** The local Linux user account and X11 session on `my-laptop`, the paired Android app sandbox on `my-phone`, and Tailscale's WireGuard data plane + local daemon (`tailscaled`).

### Controls in place

1. **Tailnet-only network exposure**
   - `drsconnectd` binds to the `tailscale0` IPv4 address on port `7474` by default and refuses unspecified bind addresses (`0.0.0.0`, `::`).
   - Transport encryption and peer IP authenticity are provided by Tailscale (WireGuard). Even though HTTP/WebSocket is unencrypted at the application layer, the Android client refuses to pair with non-tailnet hosts (requiring `100.64.0.0/10` or `*.ts.net`).
2. **Two-layer authentication (fail-closed)**
   - **Layer 1 — Node identity (`WhoIs`):** Every request queries `/var/run/tailscale/tailscaled.sock` with the kernel-reported `r.RemoteAddr` (never HTTP headers) and checks the node's short hostname against `allowed_nodes`. `drsconnectd` refuses to start when `allowed_nodes` is empty.
   - **Layer 2 — Device bearer token:** Pairing (`POST /v1/pair`) requires Layer 1 plus a single-use 6-digit code (120 s TTL; 5 failed attempts lock pairing until a new code is issued locally). Pairing returns a 256-bit random token. `drsconnectd` stores only `sha256(token)` in `~/.config/drsconnect/devices.json` (`0600`) and compares hashes in constant time. On Android, the token is encrypted with an Android Keystore `AES-GCM` key (`allowBackup="false"`). Revoking a device (`drsconnectd revoke <name>`) immediately closes its open WebSocket sessions.
3. **Subprocess & configuration safety**
   - `drsconnectd` never invokes a shell (`sh -c`); `xdotool`, `xclip`, and `notify-send` run via `exec.Command` with fixed argument lists and a 5-second timeout.
   - `key.press` enforces a strict key whitelist; single letters/digits require a modifier, and `ctrl+alt` combinations are rejected (blocking VT switching and `Ctrl+Alt+Del`).
   - `drsconnect-cam` and `drsconnect-files` parse `~/.config/drsconnect/phone.conf` line-by-line as plain `KEY=VALUE` data and never `source` or `eval` it.
4. **Filesystem, resource & logging protections**
   - Uploads (`PUT /v1/files/{name}`) are limited to 2 GiB and 4 concurrent streams, sanitized via `filepath.Base` (rejecting `..`, path separators, NUL, and control characters), written to `.part` temp files, checked against `sha256` if supplied, and atomically hard-linked with unique ` (n)` suffixes so existing files cannot be overwritten.
   - Desktop-to-phone offers (`GET /v1/outbox/{id}`) serve only explicitly offered regular files `<= 2 GiB` under random in-memory IDs that expire after 1 hour.
   - WebSocket frames (64 KiB), clipboard pushes (32 KiB), `text.type` payloads (256 chars), `pointer.move` rate (120 msg/s), and invalid frames (disconnects after >20/min) are strictly bounded.
   - `~/.config/drsconnect/` (`0700`) and `admin.sock` (`0600`) restrict local CLI control to the owning Unix user.
   - Logs never include bearer tokens, clipboard contents, notification text, or full filesystem paths outside `~/Downloads/drsconnect`.

### Known risks & out-of-scope scenarios

- **Local X11 session compromise:** X11 does not isolate clients sharing the same `DISPLAY` and `XAUTHORITY`; another process running as your user already has equivalent input and clipboard access.
- **Wireless ADB (`adb tcpip 5555`):** When enabled on Android for optional `drsconnect-cam` / `drsconnect-files` wireless use, `adbd` listens on TCP port `5555` on the phone's network interfaces (not solely `tailscale0`). Although ADB requires RSA key authorization, you should avoid leaving TCP ADB enabled on untrusted Wi-Fi networks.
