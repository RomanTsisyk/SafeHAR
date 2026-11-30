# Release checklist

The CI workflow (`.github/workflows/build.yml`) builds every installer and self-tests the packaged app; it runs on every push to `main`, on every pull request and on every tag `v*`. The self-test proves that the packaged app starts, records one request through its mitmproxy and saves a masked HAR. It cannot prove the parts that need a person, a phone and a real desktop. Check those by hand before a release.

> [!WARNING] As of 0.2.2, only the macOS Apple silicon build has been installed and tested with a phone. CI builds and self-tests the other builds. Check them with a phone and fix this page.

## 0. Before you tag {#before}

- [ ] Version in `app/build.gradle.kts` (`packageVersion`, macOS `packageVersion`) and `Har.VERSION` in `Har.kt`.
- [ ] Version in `site/index.html`, `site/docs/build.py` (`VERSION`), `README.md` (Status), `SECURITY.md` (Supported versions) and the docs pages that name it (`docs/en/index.md`, `install.md`, `files.md`, `build.md` and `release.md`).
- [ ] mitmproxy SHA-256 pinned for every archive in `app/build.gradle.kts` (`mitmSha256`).
- [ ] All three test suites pass (see [Build](build.md#tests)).
- [ ] Screenshots rendered again and copied to `site/img/screens/` if the UI changed.
- [ ] `python3 -I site/docs/build.py --check` reports 0 problems.
- [ ] Commit the rebuilt `site/docs/`: a push to `main` that changes `site/` publishes the site. The site shows the new version from this push. Publish the draft soon after.
- [ ] The "Status of this version" table on the docs home page is true.

## 1. Tag {#tag}

1. Push the commit to `main` and wait for a green CI run.
2. Run `git tag -a v0.2.2 -m "SafeHAR 0.2.2"`, then `git push origin v0.2.2`.
3. The run of the tag makes a **draft** release with all installers and `SHA256SUMS.txt`.
4. Do sections 2 to 5 with the files of the draft.

## 2. Get and check the files {#download}

Download the files from the draft release, or from the run page (Artifacts) of a manual run ("Run workflow"). A plain push does not keep the installers. Compare each file with `SHA256SUMS.txt` (release) or `<name>.sha256` (run artifacts):
- macOS: `shasum -a 256 <file>`
- Linux: `sha256sum <file>`
- Windows (PowerShell): `(Get-FileHash <file>).Hash.ToLower()`

In `SHA256SUMS.txt` a file name can have a `*` in front of it. Ignore the `*`.

## 3. Install and start {#install}

| System | File | Install | Expected warning |
|---|---|---|---|
| macOS Apple silicon | `…-macos-arm64.dmg` | drag to Applications | Gatekeeper: right-click → Open, or System Settings → Privacy & Security → Open Anyway |
| macOS Intel | `…-macos-x64.dmg` | drag to Applications | same |
| Windows 10/11 | `…-windows-x64.msi` or `…-windows-x64-portable.zip` | run the MSI, or unpack the zip and run `SafeHAR\SafeHAR.exe` | SmartScreen: More info → Run anyway |
| Linux (Debian, Ubuntu) | `…-linux-x64.deb` | `sudo apt install ./SafeHAR-…deb` | none |
| Other Linux | `…-linux-x64-portable.tar.gz` | `tar xzf …` and run `SafeHAR/bin/SafeHAR` | none |

Then run the self-test from a terminal. Paths for Windows and Linux are the jpackage defaults, not yet confirmed on a machine:
- macOS: `"/Applications/SafeHAR.app/Contents/MacOS/SafeHAR" --self-test`
- Windows (PowerShell): `$p = Start-Process "C:\Program Files\SafeHAR\SafeHAR.exe" -ArgumentList "--self-test" -Wait -PassThru -NoNewWindow; $p.ExitCode` (0 = OK)
- Linux: `/opt/safehar/bin/SafeHAR --self-test` (confirm the path with `dpkg -L safehar | grep bin/`).

## 4. Checks with a phone {#phone}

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
| 10 | Switch the language in Settings | all text changes after Save, no restart; nothing is cut |
| 11 | Light and dark theme, text size A− / A / A+ | text stays readable, nothing is cut |
| 12 | A screen with live data (WebSocket), then Stop while it is open | the WebSocket row is saved with its messages and the note "still open when the recording stopped" |
| 13 | Settings: a host in "Hosts to pass through", body limit 0 | that host is not in the list; bodies show "Body not saved" |
| 14 | `--self-test` | prints `OK`, exit code 0 |

Windows only: check that the recordings folder and `%APPDATA%\SafeHAR` are not in OneDrive.
Linux only: check that the window has a title bar and an icon on your desktop (GNOME, KDE).

## 5. Report {#report}

Write the system, the version, the file name and the result of each check. Attach a HAR only after you have opened it and checked that it holds no private data. Never attach an `.UNMASKED.har`.

## 6. Publish {#publish}

Publish the draft. Then check that the **Download** button on the product page opens the new release.
