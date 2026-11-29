# FAQ

## Do I need Python, Java or mitmproxy? {#python}

No. The installer includes its own Java runtime and mitmproxy. Install only adb. See [Install](install.md).

## Is it free? {#free}

Yes. The licence is the Apache License 2.0 with the Commons Clause: you may use, change and share the app for free, also inside a company and for commercial work. You may not sell it, or a product or paid service (hosting, support) whose value comes mainly from it. mitmproxy, which it contains, is MIT-licensed.

## How is it different from Charles or mitmproxy? {#compare}

SafeHAR only records, and it does the setup for you: one click sets the phone proxy over adb, the proxy is always undone, and the saved HAR is masked by default.
It has no map, rewrite, breakpoints or throttling. For those, use Charles, Proxyman, HTTP Toolkit or mitmproxy itself.

## Does it work with release builds? {#release-builds}

Usually not. Since Android 7 an app trusts a user-installed CA only when its network security config allows it, which is usually only in debug builds. The hosts of such apps are passed through and listed in one notice. See [Which apps trust it](certificate.md#which-apps).

## Do I need root? {#root}

No. The app uses only adb: `adb reverse` and `settings put global http_proxy`. The certificate goes into the user store, which needs no root.

## Do the phone and the computer need the same Wi-Fi? {#wifi}

No. The phone reaches the proxy over USB through `adb reverse`. The phone's own internet connection (Wi-Fi or mobile data) carries the traffic to the real servers.

## Can I record over Wi-Fi without a cable? {#wireless}

Not tested. A phone connected with `adb connect` (wireless debugging) shows in the phone menu like a USB phone, and the same adb commands are used, so it can work. If the wireless link drops, the watchdog turns the proxy off as with a pulled cable.

## Can I record two phones at once? {#two-phones}

No. One recording, one phone. Run them one after the other.

## Can I record iOS, or a desktop app? {#ios}

Not automatically. With **No phone: set the proxy by hand** the proxy runs on `127.0.0.1:<port>` of this computer, so a client **on this computer** can use it (it must trust the proxy CA). A phone on Wi-Fi, such as an iPhone, cannot reach it. See [Without a phone](recording.md#manual).

## Why are some requests missing? {#missing}

See [No requests, or some are missing](troubleshooting.md#no-requests).

## Is masking a guarantee? {#guarantee}

No. It is a safety net. A field with an unusual name can slip through. Open the file and check it before you share it. See [Masking](masking.md#not-masked).

## Can I turn masking off? {#unmasked}

Yes, for one recording: click **Private data hidden** before you press **Record**. The file is then named `.UNMASKED.har`, and masking turns on again by itself after that recording. See [Masking](masking.md#turn-off).

## Can I change the masking rules? {#rules}

Not in the app yet. The rules are in the source code (`engine/redact.py`). The offline HAR viewer in the [source code](https://github.com/RomanTsisyk/SafeHAR/tree/main/viewer) has editable rules and can make a new safe copy of a file. Build it with `python3 -I viewer/build.py`. The installers do not contain it.

## Can I open a HAR file in SafeHAR? {#open-har}

Not yet (planned). Use Chrome DevTools (Network → Import HAR), Charles (File → Import), or the offline HAR viewer (see [Files and formats](files.md#open)).

## Does the app send anything to the internet? {#telemetry}

No. It has no telemetry, no update check and no account. Only the phone's own traffic leaves the computer, to the servers the phone talks to. See [Security and privacy](security.md).

## What happens if the app crashes during a recording? {#crash}

The watchdog on the phone turns the proxy off within about a second, and the next start of the app saves what was recorded as a `.recovered` file. See [How recording works](recording.md#proxy-off).

## Where are my files? {#where}

Recordings: `SafeHAR Recordings` in your home folder (Windows: `C:\Users\<you>\SafeHAR Recordings`). You can change it in Settings. App data: see [Files and formats](files.md#app-data).

## How do I remove everything? {#uninstall}

See [Uninstall](install.md#uninstall). Remember to remove the certificate from the phone.
