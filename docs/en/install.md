# Install

## Requirements {#requirements}

| What | Detail |
|---|---|
| Computer | macOS on Apple silicon (tested with a phone on macOS 26), macOS on Intel, Windows 10/11 x64, Linux x64. The last three are not yet tested with a phone. |
| adb | From Android platform-tools. The app finds it by itself in the usual places (see [adb](#adb)). |
| Phone | Android 7 or later, USB debugging on. Tested on an Android 17 phone and an Android 16 emulator. |
| Disk | About 125 MB for the installer. On first start the app unpacks its mitmproxy into its data folder. |

Everything else is inside the app: its own Java runtime and the official mitmproxy 12.3.1 build.

## macOS {#macos}

1. Open `SafeHAR-0.2.1-macos-arm64.dmg` (Intel Mac: `SafeHAR-0.2.1-macos-x64.dmg`) and drag the app onto the **Applications** shortcut.
   macOS shows the bundle version 1.0.3 in Finder's Get Info, because macOS does not accept a version that starts with 0. The app itself is version 0.2.1.
2. Open the app for the first time. It is ad-hoc signed: not signed with an Apple Developer ID and not notarized, so macOS warns you.
   - Right-click the app → **Open** → **Open**.
   - On macOS 15 or later, if that does not offer **Open**: try to open the app once, then System Settings → Privacy & Security → **Open Anyway**.
   - Or remove the quarantine flag in Terminal:

```
xattr -dr com.apple.quarantine "/Applications/SafeHAR.app"
```

3. If you keep recordings on another disk, macOS can ask whether SafeHAR may access files on that volume. Allow it.
   The dialog can be behind other windows; after 8 seconds the app shows a notice about it.

## adb {#adb}

adb is the only thing the app does not bring with it. Install Android platform-tools from developer.android.com/tools/releases/platform-tools, with Android Studio, or with Homebrew:

```
brew install android-platform-tools
```

The app looks for adb in this order:
1. the path in Settings → **Tools** → adb;
2. `$ANDROID_HOME/platform-tools`, `$ANDROID_SDK_ROOT/platform-tools`;
3. the Android Studio SDK folder: `~/Library/Android/sdk/platform-tools` on macOS, `%LOCALAPPDATA%\Android\Sdk\platform-tools` on Windows, `~/Android/Sdk/platform-tools` on Linux;
4. the folders in `PATH`;
5. on macOS, the Homebrew folders `/opt/homebrew/bin` and `/usr/local/bin` (an app started from the Finder or the Dock does not get the `PATH` of your Terminal).

If the app still says **adb not found**, set the path in Settings → **Tools** (the output of `which adb`).

## Check the install {#self-test}

This command checks the app without a phone and without a window. It starts the built-in mitmproxy, sends one request through it, writes a HAR file to a temporary folder and checks that the token in it is masked.

```
"/Applications/SafeHAR.app/Contents/MacOS/SafeHAR" --self-test
```

It prints `OK` and ends with exit code 0. On a problem it prints `FAILED:` and the reason, and ends with exit code 1. It does not touch your settings or your proxy certificate.

## Windows, Linux, Intel Mac {#other-systems}

Windows x64, Intel Mac and Linux x64: installers built and self-tested by CI (the app starts, and mitmproxy writes a masked HAR). Not yet tested with a real phone.

Windows:

1. Download `SafeHAR-0.2.1-windows-x64.msi` or `SafeHAR-0.2.1-windows-x64-portable.zip`.
2. Run the MSI, or unpack the zip and run `SafeHAR.exe`.
3. The installer is unsigned, so SmartScreen shows a warning. Click **More info** → **Run anyway**.

Linux:

1. Download `SafeHAR-0.2.1-linux-x64.deb` or `SafeHAR-0.2.1-linux-x64-portable.tar.gz`.
2. On Debian or Ubuntu, run `sudo apt install ./SafeHAR-0.2.1-linux-x64.deb`.
3. For the portable file, run `tar xzf SafeHAR-0.2.1-linux-x64-portable.tar.gz` and start the launcher in `bin/`.

Intel Mac: use `SafeHAR-0.2.1-macos-x64.dmg` and the [macOS](#macos) steps.
On Windows and Linux use **Ctrl** where these docs say **⌘**.

## Update {#update}

Quit the app and install the new version over the old one. Settings, recordings and the proxy certificate stay. The new version unpacks its mitmproxy on first start and deletes the old copy.

## Uninstall {#uninstall}

1. Quit the app and delete it (on macOS: `/Applications/SafeHAR.app`).
2. Delete the app data folder. It holds the settings, the proxy certificate **and its private key**, and the unpacked mitmproxy:

| System | App data folder |
|---|---|
| macOS | `~/Library/Application Support/SafeHAR` |
| Windows | `%APPDATA%\SafeHAR` |
| Linux | `$XDG_DATA_HOME/safehar`, or `~/.local/share/safehar` |

3. Optional: delete the recordings folder (default `~/SafeHAR Recordings`, with its hidden `.sessions` folder).
4. On the phone, remove the certificate: Settings → Security → Encryption & credentials → **User credentials** (names differ between phone makers). See [Remove the certificate](certificate.md#remove).

> Anyone who has the CA key from the app data folder can read the HTTPS traffic of a phone that trusts the certificate. Remove the certificate from the phone when you stop testing.
