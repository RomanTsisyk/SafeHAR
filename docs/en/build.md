# Build from source

This page is for people who change the code. To use SafeHAR, do not install Python or mitmproxy: [install](install.md) the app and adb.

## Requirements {#requirements}

- Get the source: `git clone https://github.com/RomanTsisyk/SafeHAR.git`
- JDK 17 or later to run Gradle (21 is used). For the installers Gradle downloads a full Temurin JDK 21 with `jpackage` once, through the toolchain resolver: Android Studio's bundled JBR has no `jpackage`.
- Python 3.12 or later, for development runs and the engine tests.
- Node.js, only for the viewer tests and the masking parity test.
- adb and an Android phone or emulator, to try a real recording.

## Run in development {#dev-run}

```bash
python3 -m venv .venv && .venv/bin/pip install mitmproxy==12.3.1   # the engine for development runs
./gradlew :app:run                                                 # starts the app; it finds .venv/bin/mitmdump
```

On Windows (PowerShell): `py -m venv .venv; .venv\Scripts\pip install mitmproxy==12.3.1`, then `.\gradlew.bat :app:run`. The app then uses `.venv\Scripts\mitmdump.exe`.

Development runs set the system property `tr.root` to the repo folder. The app then takes `engine/addon.py` and `.venv/bin/mitmdump` (Windows: `.venv\Scripts\mitmdump.exe`) from there. `Paths.kt` lists every place the app looks.

## Tests {#tests}

```bash
.venv/bin/python -m unittest discover -s engine/tests -p "test_*.py"   # engine: entries, masking, end to end
(cd viewer && node test/make-fixtures.js && node --test test/core.test.js)   # viewer core
./gradlew :app:test                                                     # Kotlin tests
```

Windows (PowerShell): `.venv\Scripts\python -m unittest discover -s engine/tests -p "test_*.py"`; `cd viewer; node test/make-fixtures.js; node --test test/core.test.js; cd ..`; `.\gradlew.bat :app:test`.

- The masking parity test (`engine/tests/test_redact.py`) runs the Python and the JavaScript masking on the same files and compares the results. It is skipped without Node and the viewer fixtures.
- `./gradlew :app:test` also renders screenshots without a window or a phone: every main screen in 8 languages × 2 themes to `app/build/screenshots/`, and the 40 English screens for the product page and these docs to `app/build/site-screens/` (`ScreenshotTest.siteScreens`). On Linux it needs a display (`xvfb-run`).
- The installed app has its own check: `--self-test` (see [Install](install.md#self-test)).

## Package {#package}

```bash
./gradlew :app:createDistributable   # the app folder, with mitmproxy inside
./gradlew :app:packageDmg            # macOS installer; packageMsi on Windows, packageDeb on Linux
```

`jpackage` builds only for the system it runs on, so each system builds its own installer.

- `bundleMitmproxy` downloads the official mitmproxy 12.3.1 build for the building system into `.cache/mitmproxy/` and checks its SHA-256. The hashes for macOS (Apple silicon and Intel), Windows x64 and Linux x64 are pinned in `app/build.gradle.kts`; another archive (for example Linux arm64) is accepted and its hash printed: check it and pin it.
- The archive goes into the app unchanged. On first use the app unpacks it into `engines/<first 16 characters of the hash>/` in the app data folder (system `tar` on macOS and Linux, built-in zip code on Windows). This keeps the notarized signature of `mitmproxy.app` valid on macOS.
- The macOS `.dmg` gets an **Applications** shortcut added after `packageDmg` (`addApplicationsLinkToDmg`).
- Versions: `packageVersion = "0.2.2"` and `Har.VERSION`. macOS refuses a bundle version that starts with 0, so the macOS bundle is `1.0.4`.

## Continuous integration {#ci}

`.github/workflows/build.yml` builds, tests, packages and self-tests on macOS arm64, macOS x64, Windows x64 and Linux x64, on every push to `main`, on every pull request and on every tag `v*`. A tag `v*` or a manual run ("Run workflow") also uploads the installers with SHA-256 sums, and a tag `v*` makes a draft GitHub release. Release steps: [Release checklist](release.md).

## Architecture {#architecture}

```
Compose Desktop app (Kotlin)                        mitmdump (mitmproxy 12) + engine/addon.py
  adb: reverse, proxy on/off, watchdog    <------   JSON lines on a 127.0.0.1 socket (one short row per request)
  list + details read from entries.jsonl  <------   entries.jsonl: one HAR entry per line; masked when masking is on
  Stop: writes the .har (sorted, streamed)
```

| File | Job |
|---|---|
| `app/.../Main.kt` | Window, menu bar, keys, `--self-test` switch. |
| `Recorder.kt` | Start and stop, phone setup and undo, crash recovery, CA creation, certificate push. |
| `Engine.kt` | Starts mitmdump, the event socket and its token, port choice. |
| `Adb.kt` | adb commands and the watchdog script. |
| `Har.kt` | The row model, HAR writer and recovery. |
| `Paths.kt` | Folders per system, tool discovery, file permissions, synced-folder check. |
| `Bundled.kt` | Unpacks the built-in mitmproxy. |
| `UpstreamTrust.kt` | Company CA + public roots bundle. |
| `Settings.kt` | `settings.json`. |
| `Ui.kt`, `Detail.kt`, `Components.kt`, `Theme.kt`, `Icons.kt`, `Format.kt` | The interface. |
| `I18n.kt` + `resources/i18n/messages_*.properties` | Texts and plural rules. |
| `SelfTest.kt` | The installed-app check. |
| `engine/addon.py` | mitmproxy add-on: events, TLS pass-through, writes entries. |
| `engine/entries.py` | One HAR entry per flow, body and WebSocket limits. |
| `engine/redact.py` | Masking; a port of `viewer/src/core.js`. |
| `viewer/` | The offline HAR viewer (not shipped in the app). |
| `site/` | Product page; `site/docs/` these docs. |

The engine uses only the Python standard library and mitmproxy, because it runs inside the portable mitmdump.

## Engine protocol {#protocol}

The app starts:

```
mitmdump -q --listen-host 127.0.0.1 -p <port> --set confdir=<app data>/mitmproxy \
  --set stream_large_bodies=<bytes: the larger of 4 MB and the body limit + 1> -s engine/addon.py \
  --set tr_session=<session folder> --set tr_events=<app socket port> \
  --set tr_mask=<true|false> --set tr_max_body=<bytes> [--set tr_passthrough=a.com,b.com] \
  [--set client_certs=<pem>] [--set ssl_verify_upstream_trusted_ca=<bundle>]
```

with the environment variable `TR_TOKEN`. Add-on options:

| Option | Default | Meaning |
|---|---|---|
| `tr_session` | `./session` | Folder for `entries.jsonl`. |
| `tr_events` | 0 | Port of the app's socket on 127.0.0.1. 0 prints events to stdout. |
| `tr_mask` | true | Mask every entry before it is written. |
| `tr_rules` | — | JSON file with masking rules `{headers, keys, query, values}`. Not set by the app. |
| `tr_max_body` | 2 MB | Largest body kept, in bytes. |
| `tr_passthrough` | — | Comma-separated host suffixes that are not decrypted. |
| `tr_learn_passthrough` | true | Stop decrypting a host after the phone rejects the certificate. |

Events from the engine (one JSON object per line):

| `t` | Fields |
|---|---|
| `hello` | `token`, `protocol` (1). The app closes the socket if the token is wrong. |
| `ready` | `mitmproxy` version, `listen`, `ca`, `entries`, `mask` |
| `entry` | `id`, `method`, `url`, `host`, `status`, `mime`, `size`, `time`, `ts`, `start`, `ws`, `error`, `masked`, `off`, `len` (byte range of the line in `entries.jsonl`) |
| `tls` | `side` (`phone` or `server`), `host`, `reason`, `passthrough` |
| `done` | `count` |

Command from the app: `{"cmd":"stop"}`. When the socket closes, the engine shuts down.

You can run the engine alone for a test: `mitmdump -s engine/addon.py --set tr_session=/tmp/s` prints one line per entry.
