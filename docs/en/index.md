# SafeHAR docs

SafeHAR records the network traffic of an Android phone over USB and saves it as a HAR file with private data hidden.
It records only: there is no map, rewrite or breakpoints. These docs are for version 0.2.1.

![The main window during a recording: the request list on the left, the details of one request on the right](../../site/img/screens/06-overview-light.png "A recording of a made-up shop API. The shield next to a path means that private values in that request are masked.")

## Start here {#start}

1. [Download and install](install.md#download) the app, then install adb. Do not install Python or mitmproxy: the installer includes them.
2. [Record for the first time](first-recording.md): connect the phone, put the certificate on it, press **Record**.
3. Something does not work? See [Troubleshooting](troubleshooting.md) and the [FAQ](faq.md).

## What it records {#records}

- HTTP and HTTPS that uses the Android **system proxy**: REST, HTTP/2, WebSocket, WebView and most SDKs.
- HTTPS only from apps that trust the proxy certificate. On Android 7 and later this is usually a **debug build** of your own app. See [Certificate on the phone](certificate.md).
- One phone at a time, connected by USB (an emulator works the same way).

It does **not** record:
- apps that ignore the system proxy (for example many Flutter apps);
- hosts that do not trust the proxy certificate (Google and system services, release builds). They are passed through untouched and listed in one notice;
- other protocols (for example raw TCP, UDP, QUIC).

## What you get {#output}

A file `<date>_<time>_<phone>.safe.har` in the `SafeHAR Recordings` folder in your home folder. Tokens, cookies, passwords, emails and card numbers in it are replaced by `[REDACTED]`.
It opens in Chrome DevTools and Charles. See [Files and formats](files.md) and [Masking](masking.md).

## Status of this version {#status}

| Area | Status |
|---|---|
| macOS on Apple silicon | Built and tested (macOS 26, an Android 17 phone over USB, an Android 16 emulator). |
| Windows x64, Linux x64, Intel Mac | Installers built and self-tested by CI (the packaged app starts, records one request through its mitmproxy and saves a masked HAR). Not yet tested with a real phone. |
| Signing | Not signed. macOS: ad-hoc only, not notarized, so Gatekeeper warns the first time. Windows: SmartScreen warns. See [Install](install.md). |
| Open a HAR file in the app | Planned, not done. Use Chrome DevTools or Charles. |
| Mocks, rewrite, breakpoints | Not planned for now. |

## All pages {#pages}

**User guide:** [Install](install.md) · [First recording](first-recording.md) · [Certificate on the phone](certificate.md) · [The window](window.md) · [How recording works](recording.md) · [Troubleshooting](troubleshooting.md) · [FAQ](faq.md)

**Reference:** [Settings](settings.md) · [Masking](masking.md) · [Files and formats](files.md) · [Security and privacy](security.md)

**Developers (English):** [Build from source](build.md) · [Contributing](contributing.md) · [Release checklist](release.md)
