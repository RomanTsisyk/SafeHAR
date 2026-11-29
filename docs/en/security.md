# Security and privacy

What SafeHAR does with your data, what it changes on the phone, and what to keep safe.

## What stays on your computer {#local}

- The app has no telemetry, no update check, no account and no server of its own. It sends no data of its own anywhere.
- Recordings, work files and settings stay on your computer, in the folders listed in [Files](files.md#app-data).
- The phone's own traffic still goes to the real servers it talks to. The proxy only reads it on the way.

## Network exposure {#network}

- The proxy listens on `127.0.0.1` only. Other computers and phones on your network cannot use it.
- The phone reaches the proxy through `adb reverse` over USB, not over the network.
- The app and the engine talk over a second `127.0.0.1` socket. The engine must first send a random token that only the app knows; other connections are closed.
- If the app stops, the engine sees its socket close and stops too. A proxy never runs without the app.

## What changes on the phone {#phone}

| Change | When it is undone |
|---|---|
| Global HTTP proxy `127.0.0.1:<port>` | At Stop, quit, crash, cable pull (watchdog) or the next start. See [How recording works](recording.md#proxy-off). |
| `adb reverse tcp:<port>` | At Stop, or at the next start after a crash. It also goes away when adb restarts. |
| A watchdog `adb shell` during a recording | Ends with the recording. |
| `safehar-ca.crt` in Download, and the CA in the user store | Only when you remove them. See [Remove the certificate](certificate.md#remove). |

The app makes no other changes to the phone. It needs no root and installs nothing on the phone.

## The proxy CA {#ca}

The proxy CA is made on your computer the first time it is needed and is unique to your computer. Its **private key** is in the `mitmproxy` folder of the app data folder.

- Anyone who has this key can read the HTTPS traffic of every phone that trusts the certificate, if they can also put themselves between that phone and the network. Keep the key private; do not copy the app data folder to shared places.
- Install the certificate only on test phones. Remove it when you stop testing.
- To make a new CA, see [Make a new certificate](certificate.md#new-ca).
- The self-test uses a temporary CA and does not touch yours.

## Recorded data {#data}

- With masking on, private values are replaced before anything is written to disk. See [Masking](masking.md).
- Masking cannot be left off by accident: off lasts one recording, and the file name says `.UNMASKED`.
- Work files and HAR files are readable only by your user account (on macOS and Linux: `0600`, folders `0700`).
- The default recordings folder is outside Documents and Desktop, so iCloud and OneDrive do not sync it. The app warns when the folder you choose looks synced.
- For company data, keep the recordings folder on an encrypted disk.

## What the app cannot protect {#limits}

- Masking is a safety net, not a guarantee. See [What is not masked](masking.md#not-masked).
- Anyone who can use your user account can read your recordings and the CA key.
- A recording shows which hosts and paths an app uses, even when all values are masked.
- Unmasked files hold passwords and tokens in clear text.

## The app itself {#app}

- The app contains the official mitmproxy 12.3.1 build, unchanged. The build checks its SHA-256 against a pinned value for each OS.
- The macOS app is ad-hoc signed and not notarized in this version. The installers are not signed, so macOS and Windows cannot confirm who made them. Download them only from the [GitHub Releases page](https://github.com/RomanTsisyk/SafeHAR/releases) and compare the SHA-256 with `SHA256SUMS.txt`. See [Download](install.md#download).

## Reporting a security problem {#report}

Report it privately: open the [Security tab](https://github.com/RomanTsisyk/SafeHAR/security) of the repository and click **Report a vulnerability**. Do not use a public issue. Do not attach recordings.
