# Install

## Requirements {#requirements}

| What | Detail |
|---|---|
| Computer | macOS (Apple silicon or Intel), Windows 10/11 x64, or Linux x64. Tested with a phone only on macOS 26, Apple silicon. |
| adb | From Android platform-tools. The app finds it by itself in the usual places (see [adb](#adb)). |
| Phone | Android 7 or later, USB debugging on. Tested on an Android 17 phone and an Android 16 emulator. |
| Disk | About 125 MB (macOS), 150 MB (Windows) or 165–175 MB (Linux) for the installer. On first start the app unpacks its mitmproxy into its data folder. |

Everything else is inside the app: its own Java runtime and the official mitmproxy 12.3.1 build. Do not install Java, Python or mitmproxy for it.

On Windows and Linux use **Ctrl** where these docs say **⌘**.

## Download {#download}

Download the file for your system from the [Releases page](https://github.com/RomanTsisyk/SafeHAR/releases/latest).

| System | File |
|---|---|
| macOS, Apple silicon | `SafeHAR-0.2.1-macos-arm64.dmg` |
| macOS, Intel | `SafeHAR-0.2.1-macos-x64.dmg` |
| Windows 10/11 x64 | `SafeHAR-0.2.1-windows-x64.msi`, or `SafeHAR-0.2.1-windows-x64-portable.zip` (no install, no admin rights) |
| Debian, Ubuntu x64 | `SafeHAR-0.2.1-linux-x64.deb` |
| Other Linux x64 | `SafeHAR-0.2.1-linux-x64-portable.tar.gz` |

The installers are not signed. Download them only from the Releases page. To check a file, compare its SHA-256 with `SHA256SUMS.txt` on the Releases page:

- macOS: `shasum -a 256 <file>`
- Linux: `sha256sum <file>`
- Windows (PowerShell): `(Get-FileHash <file>).Hash.ToLower()`

In `SHA256SUMS.txt` a file name can have a `*` in front of it. Ignore the `*`.

## macOS {#macos}

1. Open `SafeHAR-0.2.1-macos-arm64.dmg` (Intel Mac: `SafeHAR-0.2.1-macos-x64.dmg`) and drag the app onto the **Applications** shortcut.
2. Open the app for the first time. It is ad-hoc signed: not signed with an Apple Developer ID and not notarized, so macOS warns you.
   - Right-click the app → **Open** → **Open**.
   - On macOS 15 or later, if that does not offer **Open**: try to open the app once, then System Settings → Privacy & Security → **Open Anyway**.
   - Or remove the quarantine flag in Terminal:

```
xattr -dr com.apple.quarantine "/Applications/SafeHAR.app"
```

3. If you keep recordings on another disk, macOS can ask whether SafeHAR may access files on that volume. Allow it.
   The dialog can be behind other windows; after 8 seconds the app shows a notice about it.

macOS shows the bundle version 1.0.3 in Finder's Get Info, because macOS does not accept a version that starts with 0. The app itself is version 0.2.1.

## Windows {#windows}

1. MSI: run the `.msi`. It installs for all users and needs admin rights. Portable: unpack the `-portable.zip`.
2. SmartScreen warns because the file is not signed. Click **More info** → **Run anyway**.
3. Start `C:\Program Files\SafeHAR\SafeHAR.exe` (portable: `SafeHAR\SafeHAR.exe` in the unpacked folder).
4. The MSI of 0.2.1 adds no Start-menu entry and no desktop shortcut. To make one, right-click `SafeHAR.exe` → **Send to** → **Desktop (create shortcut)**.

Keep the recordings folder and `%APPDATA%\SafeHAR` out of OneDrive.

## Linux {#linux}

- Debian or Ubuntu: run `sudo apt install ./SafeHAR-0.2.1-linux-x64.deb`, then run `/opt/safehar/bin/SafeHAR`.
   Version 0.2.1 adds no application-menu entry. The command `dpkg -L safehar | grep bin/` shows the path.
- Other Linux: run `tar xzf SafeHAR-0.2.1-linux-x64-portable.tar.gz`, then run `SafeHAR/bin/SafeHAR`.

## adb {#adb}

adb is the only program the app does not bring with it. Android Studio installs it. Without Android Studio:

- macOS: `brew install android-platform-tools`
- Windows: download **SDK Platform-Tools for Windows** from https://developer.android.com/tools/releases/platform-tools. Make the folder `%LOCALAPPDATA%\Android\Sdk` and unpack the zip into it. The zip holds the folder `platform-tools`. The app finds adb there. In PowerShell, run adb with its full path: `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices`. If the list has no phone, install the USB driver of the phone maker.
- Debian, Ubuntu: `sudo apt install adb`
- Other Linux: download **SDK Platform-Tools for Linux** from the same page and unpack the zip into `~/Android/Sdk`. The zip holds the folder `platform-tools`. Run adb as `~/Android/Sdk/platform-tools/adb`.

The app looks for adb in this order:
1. the path in Settings → **Tools** → adb;
2. `$ANDROID_HOME/platform-tools`, `$ANDROID_SDK_ROOT/platform-tools`;
3. the Android Studio SDK folder: `~/Library/Android/sdk/platform-tools` on macOS, `%LOCALAPPDATA%\Android\Sdk\platform-tools` on Windows, `~/Android/Sdk/platform-tools` on Linux;
4. the folders in `PATH`;
5. on macOS, the Homebrew folders `/opt/homebrew/bin` and `/usr/local/bin` (an app started from the Finder or the Dock does not get the `PATH` of your terminal).

If the app still says **adb not found**, set the full path of adb in Settings → **Tools**. To find it, run `which adb` (macOS, Linux) or `where adb` (Windows).

## Check the install {#self-test}

This command checks the app without a phone and without a window. It starts the built-in mitmproxy, sends one request through it, writes a HAR file to a temporary folder and checks that the token in it is masked.

macOS:

```
"/Applications/SafeHAR.app/Contents/MacOS/SafeHAR" --self-test
```

Windows (PowerShell). The app has no console window, so read the exit code (0 = OK):

```
$p = Start-Process "C:\Program Files\SafeHAR\SafeHAR.exe" -ArgumentList "--self-test" -Wait -PassThru -NoNewWindow; $p.ExitCode
```

Linux:

```
/opt/safehar/bin/SafeHAR --self-test
```

For a portable archive, use the path of the unpacked launcher.

On macOS and Linux it prints `OK` and ends with exit code 0. On a problem it prints `FAILED:` and the reason, and ends with exit code 1. On Windows read only the exit code: 0 = OK, 1 = failed. It does not touch your settings or your proxy certificate.

## Update {#update}

Quit the app and install the new version over the old one. Settings, recordings and the proxy certificate stay. If the new version brings a different mitmproxy build, it unpacks it on first start and deletes the old copy.

## Uninstall {#uninstall}

1. Quit the app and remove it:
   - macOS: delete `/Applications/SafeHAR.app`.
   - Windows: Settings → Apps → SafeHAR → Uninstall, or delete the portable folder.
   - Linux: `sudo apt remove safehar`, or delete the portable folder.
2. Delete the app data folder (see [Files and formats](files.md#app-data)). It holds the settings, the proxy certificate **and its private key**, and the unpacked mitmproxy:

| System | App data folder |
|---|---|
| macOS | `~/Library/Application Support/SafeHAR` |
| Windows | `%APPDATA%\SafeHAR` |
| Linux | `$XDG_DATA_HOME/safehar`, or `~/.local/share/safehar` |

3. Optional: delete the recordings folder (default: `SafeHAR Recordings` in your home folder, with its hidden `.sessions` folder).
4. On the phone, remove the certificate: Settings → Security → Encryption & credentials → **User credentials** (names differ between phone makers). See [Remove the certificate](certificate.md#remove).

> Anyone who has the CA key from the app data folder can read the HTTPS traffic of a phone that trusts the certificate. Remove the certificate from the phone when you stop testing.
