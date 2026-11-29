# Release checklist

The CI workflow (`.github/workflows/build.yml`) builds and self-tests every installer; it runs on every push. The self-test proves that the app starts and that mitmproxy runs and writes a masked HAR. It cannot prove the parts that need a person, a phone and a real desktop. Check those by hand before a release.

> [!WARNING] As of 0.2.1, only the macOS Apple silicon build has been installed and tested with a phone. CI builds and self-tests the other builds. Check them with a phone and fix this page.

## 0. Before you tag {#before}

- [ ] Version in `app/build.gradle.kts` (`packageVersion`, macOS `packageVersion`) and `Har.VERSION` in `Har.kt`.
- [ ] Version in `site/index.html`, `site/docs/build.py` (`VERSION`) and the docs pages that name it.
- [ ] mitmproxy SHA-256 pinned for every archive in `app/build.gradle.kts` (`mitmSha256`).
- [ ] All three test suites pass (see [Build](build.md#tests)).
- [ ] Screenshots rendered again and copied to `site/img/screens/` if the UI changed.
- [ ] `python3 -I site/docs/build.py --check` reports 0 problems.
- [ ] The "Status of this version" table on the docs home page is true.

## 1. Get and check the files {#download}

Download the files from the draft release, or from the run page (Artifacts) of a manual run ("Run workflow"). A plain push does not keep the installers. Compare each file with `SHA256SUMS.txt` (release) or `<name>.sha256` (run artifacts):
- macOS: `shasum -a 256 <file>`
- Linux: `sha256sum <file>`
- Windows (PowerShell): `Get-FileHash <file>`

## 2. Install and start {#install}

| System | File | Install | Expected warning |
|---|---|---|---|
| macOS Apple silicon | `…-macos-arm64.dmg` | drag to Applications | Gatekeeper: right-click → Open, or System Settings → Privacy & Security → Open Anyway |
| macOS Intel | `…-macos-x64.dmg` | drag to Applications | same |
| Windows 10/11 | `…-windows-x64.msi` or `…-windows-x64-portable.zip` | run the MSI, or unpack the zip and run `SafeHAR.exe` | SmartScreen: More info → Run anyway |
| Linux (Debian, Ubuntu) | `…-linux-x64.deb` | `sudo apt install ./SafeHAR-…deb` | none |
| Other Linux | `…-linux-x64-portable.tar.gz` | `tar xzf …` and run the launcher in `bin/` | none |

Then run the self-test from a terminal. Paths for Windows and Linux are expected, not yet confirmed:
- macOS: `"/Applications/SafeHAR.app/Contents/MacOS/SafeHAR" --self-test`
- Windows: `& "C:\Program Files\SafeHAR\SafeHAR.exe" --self-test; $LASTEXITCODE` (0 = OK)
- Linux: find the launcher with `dpkg -L safehar | grep bin/`, then run it with `--self-test`.

## 3. Checks with a phone {#phone}

Use a test phone and a debug build of an app whose network security config trusts user certificates. adb must be installed or set in Settings.

| # | Check | Pass when |
|---|---|---|
| 1 | Connect the phone, start the app | the phone shows in the phone menu |
| 2 | Certificate → Copy to phone | `Download/safehar-ca.crt` is on the phone |
| 3 | Install the certificate on the phone | Android shows it under User credentials |
| 4 | Record, use the debug app for one minute | requests show in the list, details open, private values are `[REDACTED]` |
| 5 | Stop and save | a `.safe.har` file is in the recordings folder; it opens in Chrome DevTools (Network → Import) |
| 6 | Phone proxy after stop | `adb shell settings get global http_proxy` prints `:0` or `null`; `adb reverse --list` is empty |
| 7 | Record, then kill the app (`kill -9`, Task Manager) | the phone proxy is off within a few seconds; the next start recovers the requests into `….recovered.safe.har` |
| 8 | Record, then pull the USB cable | the phone turns its proxy off by itself; the app stops, saves and says the phone was disconnected |
| 9 | Masking off for one recording | the file is `.UNMASKED.har`; the masking button is green again afterwards |
| 10 | Switch the language in Settings | all text changes at once, no restart; nothing is cut |
| 11 | Light and dark theme, text size A− / A / A+ | text stays readable, nothing is cut |
| 12 | A screen with live data (WebSocket), then Stop while it is open | the WebSocket row is saved with its messages and the note "still open when the recording stopped" |
| 13 | Settings: a host in "Hosts to pass through", body limit 0 | that host is not in the list; bodies show "Body not saved" |
| 14 | `--self-test` | prints `OK`, exit code 0 |

Windows only: check that the recordings folder and `%APPDATA%\SafeHAR` are not in OneDrive.
Linux only: check that the window has a title bar and an icon on your desktop (GNOME, KDE).

## 4. Report {#report}

Write the system, the version, the file name and the result of each check. Attach a HAR only after you have opened it and checked that it holds no private data. Never attach an `.UNMASKED.har`.
