# SafeHAR

Records an Android phone's network traffic with one click and saves it as a HAR file with private data hidden.
A recording-only alternative to Charles: no map, rewrite or breakpoints.

![SafeHAR](site/img/screenshot.png)

- **One click.** Pick the phone (USB), press **Record**. The app sets the phone proxy over adb.
- **The phone never stays without internet.** The proxy is undone at Stop, quit, crash or a pulled cable (a watchdog on the phone), or at the next start.
- **Private data hidden by default.** Tokens, cookies, passwords, emails, card numbers, JWTs and secret URL parameters are masked before anything is written to disk. Masking is a safety net, not a guarantee.
- **Local only.** The proxy listens on 127.0.0.1. No telemetry.
- **8 languages**, light and dark theme.

## Documentation

Open [`site/docs/index.html`](site/docs/index.html) in a browser (works from the file system), or read the Markdown sources:

- User guide: [install](docs/en/install.md), [first recording](docs/en/first-recording.md), [certificate on the phone](docs/en/certificate.md), [troubleshooting](docs/en/troubleshooting.md), [FAQ](docs/en/faq.md)
- Reference: [settings](docs/en/settings.md), [masking](docs/en/masking.md), [files and formats](docs/en/files.md), [security and privacy](docs/en/security.md)
- Developers: [build from source](docs/en/build.md), [contributing](docs/en/contributing.md), [release checklist](docs/en/release.md)

Product page: https://romantsisyk.github.io/SafeHAR/ (source: [`site/index.html`](site/index.html)). Download: [Releases](https://github.com/RomanTsisyk/SafeHAR/releases/latest).

## Status (0.2.1)

- macOS on Apple silicon: built and tested with a real Android 17 phone. Ad-hoc signed, not notarized (Gatekeeper warning the first time).
- Windows x64, Intel Mac and Linux x64: installers built and self-tested by CI (the app starts, and mitmproxy writes a masked HAR). Not yet tested with a real phone.
- Not done: opening a HAR file in the app (planned).

## Quick start for developers

```bash
python3 -m venv .venv && .venv/bin/pip install mitmproxy==12.3.1
./gradlew :app:run
./gradlew :app:test
python3 -I site/docs/build.py --check   # rebuild and check the docs site
```

Details: [docs/en/build.md](docs/en/build.md).

## License

Copyright 2026 Roman Tsisyk. [Apache License 2.0 with the Commons Clause](LICENSE): you may use, change and share
SafeHAR for free, also inside a company and for commercial work. You may not sell it, or a product or paid service
(hosting, support) whose value comes mainly from it. This makes it source-available, not OSI open source.

mitmproxy (MIT) and the other bundled parts keep their own licences: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
