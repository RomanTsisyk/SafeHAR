# Troubleshooting

Find your symptom. Texts in **bold** are the exact texts the app shows.

## The phone {#phone}

### adb not found {#adb-missing}

The app cannot find adb. Install Android platform-tools, or set the path in Settings → **Tools** → adb.
If adb works in a terminal but not in the app, the app does not see the `PATH` of your shell (on macOS this is common with Homebrew). Set the full path in Settings: the output of `which adb` (macOS, Linux) or `where adb` (Windows). See [Install → adb](install.md#adb).

### No phone connected / Waiting for a phone… {#no-phone}

- Use a USB cable that carries data (some cables only charge).
- Turn on USB debugging in Developer options.
- Windows: install the USB driver of the phone maker.
- Linux: if `adb devices` says `no permissions`, add your user to the `plugdev` group and reconnect the phone.
- Run `adb devices` in a terminal (Windows: PowerShell). If the terminal does not know `adb`, use its full path (see [Install → adb](install.md#adb)). If the phone is not there either, the problem is between the phone and adb, not in SafeHAR.
- In the phone menu choose **Look for phones again**.

### tap Allow on the phone {#unauthorized}

The phone has not allowed this computer yet. Unlock the phone and tap **Allow** in the **Allow USB debugging?** dialog. If the dialog does not show: Developer options → **Revoke USB debugging authorizations**, then reconnect.

### offline {#offline}

adb sees the phone but cannot talk to it. Reconnect the cable, or run `adb kill-server` and connect again.

### The phone is in the list but greyed out {#greyed}

Only phones in the state "device" can be chosen. Wait for **tap Allow on the phone** / **offline** to go away.

## Starting a recording {#start}

### Could not start: … {#start-failed}

The text after the colon says why. Common reasons:

| Text | What to do |
|---|---|
| **mitmproxy (mitmdump) not found. Set its path in Settings.** | Do not install mitmproxy. The built-in copy is missing or could not be unpacked. Check that the app data folder is writable and the disk is not full, then start the app again. If the text stays, install the app again. |
| **The engine files are missing from the app.** | The app is damaged. Reinstall it. |
| **adb reverse failed on …** | Reconnect the phone, check `adb devices`, try again. |
| **Could not set the proxy on …** | The phone refused the command. Run `adb shell settings put global http_proxy :0` in a terminal to see the error. |
| **The engine did not start in 90 s.** | See [Starting takes long](#slow-start). |
| … address already in use … | Another program uses the port and the 19 ports after it. Set another port in Settings. |

### Starting takes long {#slow-start}

The notice **Still starting…** shows when a start takes more than 8 seconds. On macOS the system can wait for you: allow access to the recordings folder. The dialog can be behind other windows. On Windows and Linux, wait: the app stops the start after 90 seconds.
The first start after an install also takes longer, because the app unpacks mitmproxy.

## No requests, or some are missing {#no-requests}

Check in this order:
1. **Is the certificate on the phone?** See [Certificate on the phone](certificate.md#install).
2. **Does your app trust it?** Only builds whose network security config allows user certificates (usually debug builds). See [Which apps trust it](certificate.md#which-apps).
3. **Is your host in the pass-through notice?** Then the phone rejected the certificate for it. Fix 1 or 2, then record again: the app remembers rejected hosts only until the recording stops.
4. **Does the app use the system proxy?** Many Flutter apps and some SDKs ignore it. They are not recorded.
5. **Is the host in Settings → Hosts to pass through?** Then it is not recorded on purpose.
6. **Did the request finish?** A request shows when it finishes; a long download or an open WebSocket shows later (a WebSocket at the latest at Stop).

To check the phone proxy: `adb shell settings get global http_proxy` prints `127.0.0.1:<port>` during a recording.

## Notices {#notices}

| Notice | Meaning and what to do |
|---|---|
| **First time with this phone? Put the proxy certificate on it…** | Information. See [Certificate](certificate.md). It stops after the first **Copy to phone**. |
| **Not recorded, passed through: N hosts that do not trust the proxy certificate (…)** | The phone rejected the certificate for these hosts. Normal for Google and system services. If your app's host is listed, see [No requests](#no-requests). |
| **Connection from the proxy to HOST failed: REASON.** | See [Server TLS errors](#server-tls). |
| **No phone selected. The proxy listens on 127.0.0.1:PORT.** | You chose **No phone**. See [Without a phone](recording.md#manual). |
| **PHONE was disconnected. The phone turned its proxy off by itself, and the recording was stopped and saved.** | The cable was pulled or adb lost the phone. Nothing to undo. |
| **The recording engine stopped (code N). The phone proxy was turned off. What was recorded is saved.** | mitmdump ended by itself. The last lines of its log are in the notice (click it). Try again; if it repeats, run the [self-test](install.md#self-test). |
| **The last run did not end cleanly. The proxy on SERIAL was turned off.** | The app found a proxy left by a crash and undid it. Nothing to do. |
| **Recovered N requests from an unfinished recording: FILE** | A recording that was not saved is now a `.recovered` file. See [Crash recovery](recording.md#recovery). |
| **Masking is on again. Private data was visible only in the last recording.** | Masking was off for one recording; it is on again. |
| **Could not save the HAR file: …** | Check that the recordings folder exists, is writable and the disk is not full. The data is still in `.sessions` and is recovered at the next start. |
| **This folder seems to sync to a cloud (iCloud, OneDrive, Dropbox…).** | Choose a folder that does not sync. See [Settings](settings.md#folder). |

## Server TLS errors {#server-tls}

**Connection from the proxy to HOST failed: REASON.** The proxy could not open a TLS connection to the real server.

| Reason contains | Likely cause | What to do |
|---|---|---|
| `certificate required`, `handshake` | The server wants a client certificate (mTLS). | Settings → **Client certificate (mTLS)**: a PEM file with the certificate and the key. |
| `verify`, `unable to get local issuer certificate` | The server uses a private CA, or a company network inspects TLS. | Settings → **Company CA for upstream TLS**: the CA file (PEM or DER). |
| anything else | Network problem, server down. | Check the server from this computer. |

## Certificate dialog {#certificate}

| Text | What to do |
|---|---|
| **Copy to phone** is greyed out | No phone is selected, or adb was not found. Choose the phone in the phone menu; see [adb not found](#adb-missing). |
| **Could not make the proxy certificate. Check the mitmdump path in Settings.** | Do not install mitmproxy. Clear Settings → Tools → mitmdump. Check that the app data folder is writable. Run the [self-test](install.md#self-test). |
| **Could not copy the certificate: …** | adb could not write to Download. Unlock the phone and try again. |

## The details pane {#details}

**Could not read this request. The recording file may have been moved or deleted.** The details are read from the work file of the recording. If the work folder in `.sessions` was moved or deleted, the rows of that recording cannot be opened. Open the saved `.har` file in another tool.

## The phone has no internet {#no-internet}

The proxy is probably still set. Normally the watchdog or the next start of the app fixes it. To fix it now:

```
adb shell settings put global http_proxy :0
```

Or start SafeHAR with the phone connected: it undoes a proxy it left.

## macOS blocks the app {#gatekeeper}

See [Install → macOS](install.md#macos): right-click → Open → Open, **Open Anyway** in System Settings, or the `xattr` command.

## Windows blocks the installer {#smartscreen}

SmartScreen warns because the file is not signed. Click **More info** → **Run anyway**. See [Install](install.md#windows).

## Still stuck {#help}

Report the problem in the [GitHub issues](https://github.com/RomanTsisyk/SafeHAR/issues). Include the result of the [self-test](install.md#self-test), your system and its version, the installer file you used, the phone model and Android version, and the text of the notice. Never attach an `.UNMASKED.har` file.
