# drsconnect — Android App

Kotlin + Jetpack Compose (`applicationId dev.drs.connect`, `minSdk 26`, `targetSdk 35`). Android client for the `drsconnectd` desktop agent (see [`../docs/PROTOCOL.md`](../docs/PROTOCOL.md)).

## Build and Test

```sh
cd android
./gradlew assembleDebug        # outputs app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # runs unit tests
```

Requires JDK 21 (or JDK 17+) and the Android SDK (`ANDROID_HOME` environment variable or `sdk.dir` in `android/local.properties`).

> **Note:** Only debug APK builds (`assembleDebug`) are configured right now; signed release builds are not published yet.

## Install Manually

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## First-Time Setup

1. On your Linux computer (`my-laptop`), make sure your phone's Tailscale hostname is allowed (`drsconnectd allow my-phone`), the agent is running, and generate a pairing code:
   ```sh
   drsconnectd pair
   ```
   This prints a single-use 6-digit code (valid for 120 seconds) and your computer's `IP:port` (e.g. `100.x.y.z:7474`).
2. Open **drsconnect** on your phone (`my-phone`). In the **Nodes** tab:
   - Enter your computer's Tailscale `IP:port` (the field starts empty; only Tailscale CGNAT `100.64–127.x.x.x` or MagicDNS `*.ts.net` addresses are accepted; port defaults to `7474` if omitted).
   - Enter the 6-digit code and tap **Pair**.
3. Open the **System** tab and grant:
   - **Notification access** — Opens Android system settings (Android provides no in-app runtime dialog for Notification Listeners).
   - **Unrestricted battery** — Keeps the WebSocket alive in the background (on Samsung devices, also check *Settings → Battery → Background usage limits* and remove `drsconnect` from sleeping apps).
   - **drsconnect alerts** (Android 13+) — Requested automatically right after pairing, or from the **System** tab, to display transfer progress and status notifications.
   - **Muted apps** *(optional)* — Add package names (`com.package.app`) whose notifications should not be forwarded to your computer.
4. **Clipboard Quick Settings tile:** Edit Android's Quick Settings panel and drag the **Clipboard** tile into your active bar to push copied text to your computer in one tap.
5. **File sharing:** Select **drsconnect** in Android's Share sheet to upload files to `~/Downloads/drsconnect/` on your computer. Files sent from your computer (`drsconnectd send <file>`) are saved to `Download/drsconnect/` on the phone.

## Security Notes

- The device Bearer token is stored encrypted at rest with an AES-GCM key backed by the Android Keystore.
- Plain HTTP/WebSocket is restricted exclusively to Tailscale addresses (`100.64.0.0/10` and `*.ts.net`), so WireGuard encrypts all traffic in transit.
- Clipboard contents, notification text, and tokens are never written to logs.
