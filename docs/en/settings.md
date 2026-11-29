# Settings

Open with the settings button, Tools → **Settings…** or <kbd>⌘,</kbd> (Windows, Linux: <kbd>Ctrl+,</kbd>). Press **Save** to keep the changes. Settings are locked during a recording.

![Settings](../../site/img/screens/17-settings-light.png "The settings dialog.")

The settings are stored in `settings.json` in the [app data folder](files.md#app-data). The key name is given for each setting.

## Appearance {#appearance}

| Setting | Values | Default | Key |
|---|---|---|---|
| Theme | **Same as the system**, **Light**, **Dark** | Same as the system | `theme` (`system`, `light`, `dark`) |
| Text size | **A−**, **A**, **A+** | A | `textScale` (0.9, 1.0, 1.15) |

On macOS the title bar takes the new theme at the next start.

## Language {#language}

English, Українська, Polski, Čeština, Deutsch, Français, Italiano, Español, or **Same as the system** (key `language`: `system` or a code such as `uk`). The text changes when you press **Save**, without a restart. If the system language is not one of these, English is used. Some translations are not yet reviewed by native speakers. The macOS app menu (About, Hide, Quit) stays in English.

## Recording {#recording}

### Save recordings to {#folder}

The folder for HAR files. Default: `SafeHAR Recordings` in your home folder (key `recordingsDir`). The work files of a recording go to the hidden `.sessions` folder inside it, so recorded data stays on the disk you choose.

The default is outside Documents and Desktop, because iCloud and OneDrive often sync those. If the folder you choose looks synced (iCloud Drive, a Desktop & Documents folder in iCloud, OneDrive, Dropbox, Google Drive, Box), the field turns red and the app shows a notice at start. Use an encrypted disk for company data.

### Proxy port {#port}

Default 8090 (key `port`). Allowed: 1024–65535. If the port is busy, the first free port of the next 19 is used. The phone reaches it through `adb reverse`, so the number only needs to be free on this computer.

### Largest body to keep (MB) {#body-limit}

Default 2 (key `maxBodyMb`). Allowed: 0–64. A request or response body over the limit is left out of the file; the request itself is kept. 0 keeps no bodies.

The proxy streams every body larger than 4 MB or larger than the limit (whichever is bigger) without keeping it. A body between the limit and that size is left out with a note of its size. A streamed response body gets the note *Body streamed by the proxy (large file), not saved.*; a streamed request body gets no note.

The response limit counts characters of the body as stored in the HAR file. A binary body is stored as base64, which is about 4/3 of its size in bytes.

### Hosts to pass through {#passthrough}

Comma-separated host names (key `passthrough`), for example `example.com, telemetry.example.net`. These hosts are not decrypted and not recorded; their traffic goes to the server untouched. A name covers its subdomains. Not case-sensitive.

Use it for hosts you do not need, or for hosts that break when decrypted.

## TLS {#tls}

### Client certificate (mTLS) {#client-cert}

A PEM file that holds the client certificate **and** its private key (key `clientCert`). The proxy shows it to servers that ask for a client certificate. Leave empty if no server needs one.

If your certificate and key are in two files, put both in one file, certificate first:

```
cat client.crt client.key > client.pem
```

### Company CA for upstream TLS {#upstream-ca}

A PEM or DER file with one or more CA certificates (key `upstreamCa`): the private CA that signs your servers, or the CA of a network that inspects TLS. The app writes a file that holds your CA **and** the public roots of its Java runtime (`mitmproxy/upstream-trust.pem` in the app data folder) and gives that to the proxy, so public servers stay trusted.

## Tools {#tools}

| Setting | Empty means | Key |
|---|---|---|
| adb | The app finds adb by itself (Android SDK folders, `PATH`). See [Install → adb](install.md#adb). | `adbPath` |
| mitmdump | The mitmproxy built into the app. | `mitmdumpPath` |

The folder buttons open a file chooser. A custom mitmdump must be a compatible mitmproxy (the app is tested with 12.3.1).

## Not in the dialog {#hidden}

| Key | What it is |
|---|---|
| `lastSerial` | The phone chosen last time. |

The masking button is not stored: every start of the app begins with masking on, and "off" lasts one recording at most.

To reset all settings, quit the app and delete `settings.json`.
