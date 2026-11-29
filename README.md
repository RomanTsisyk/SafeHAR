# SafeHAR

Records an Android phone's network traffic with one click and saves it as a HAR file with private data hidden.
A recording-only alternative to Charles: no map, rewrite or breakpoints.

![SafeHAR](site/img/screenshot.png)

- **One click.** Pick the phone (USB), press **Record**. The app sets the phone proxy over adb.
- **The phone never stays without internet.** The proxy is undone at Stop, quit, crash or a pulled cable (a watchdog on the phone), or at the next start.
- **Private data hidden by default.** Tokens, cookies, passwords, emails, card numbers, JWTs and secret URL parameters are masked before anything is written to disk. Masking is a safety net, not a guarantee.
- **Local only.** The proxy listens on 127.0.0.1. No telemetry.
- **8 languages**, light and dark theme.

## Install

1. Download the installer for your system from [Releases](https://github.com/RomanTsisyk/SafeHAR/releases/latest): `.dmg` (macOS), `.msi` or portable `.zip` (Windows), `.deb` or portable `.tar.gz` (Linux).
2. Install adb (Android platform-tools). That is the only other program you need.

The installer includes its own Java runtime and the official mitmproxy 12.3.1 build. Do not install Python or mitmproxy for it. Steps and the first-start warnings: [install](docs/en/install.md).

## Documentation

Read the docs at https://romantsisyk.github.io/SafeHAR/docs/, or read the Markdown sources:

- User guide: [install](docs/en/install.md), [first recording](docs/en/first-recording.md), [certificate on the phone](docs/en/certificate.md), [troubleshooting](docs/en/troubleshooting.md), [FAQ](docs/en/faq.md)
- Reference: [settings](docs/en/settings.md), [masking](docs/en/masking.md), [files and formats](docs/en/files.md), [security and privacy](docs/en/security.md)
- Developers: [build from source](docs/en/build.md), [contributing](docs/en/contributing.md), [release checklist](docs/en/release.md)

Product page: https://romantsisyk.github.io/SafeHAR/ (source: [`site/index.html`](site/index.html)). Download: [Releases](https://github.com/RomanTsisyk/SafeHAR/releases/latest).

## Status (0.2.1)

- macOS on Apple silicon: built and tested with a real Android 17 phone. Ad-hoc signed, not notarized (Gatekeeper warning the first time).
- Windows x64, Intel Mac and Linux x64: installers built and self-tested by CI (the packaged app starts, records one request through its mitmproxy and saves a masked HAR). Not yet tested with a real phone. Unsigned: Windows shows a SmartScreen warning.
- Not done: opening a HAR file in the app (planned).

## Quick start for developers

Only to build or run from source. The installers do not need Python or mitmproxy: a run from source takes mitmproxy from `<repo>/.venv`.

```bash
python3 -m venv .venv && .venv/bin/pip install mitmproxy==12.3.1
./gradlew :app:run
./gradlew :app:test
python3 -I site/docs/build.py --check   # rebuild and check the docs site
```

Windows (PowerShell): `py -m venv .venv; .venv\Scripts\pip install mitmproxy==12.3.1`, then `.\gradlew.bat :app:run`.

Details: [docs/en/build.md](docs/en/build.md).

## License

Copyright 2026 Roman Tsisyk. [Apache License 2.0 with the Commons Clause](LICENSE): you may use, change and share
SafeHAR for free, also inside a company and for commercial work. You may not sell it, or a product or paid service
(hosting, support) whose value comes mainly from it. This makes it source-available, not OSI open source.

mitmproxy (MIT) and the other bundled parts keep their own licences: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
