# First recording

Before you start: [install](install.md) SafeHAR and adb.

This takes about five minutes the first time. Later recordings are one click.

## 1. Connect the phone {#connect}

1. On the phone, open Settings → About phone and tap **Build number** seven times (Samsung: Settings → About phone → Software information).
2. Open Settings → System → **Developer options** and turn on **USB debugging**.
3. Connect the phone by USB. When the phone asks **Allow USB debugging?**, tap **Allow**.
4. Start SafeHAR (Windows, Linux: the launcher path is in [Windows](install.md#windows), [Linux](install.md#linux)). The phone shows in the phone menu at the top left. If it is the only phone, the app picks it. Next time the app picks the phone you used last.

![The first screen with a phone found over USB](../../site/img/screens/01-welcome-light.png "The first screen: the phone is found and ready to record.")

If the phone menu says **tap Allow on the phone** or **offline**, or the phone is not in the list, see [Troubleshooting](troubleshooting.md#phone).

## 2. Put the certificate on the phone (once) {#certificate}

The phone must trust the proxy certificate of this computer, or you see no HTTPS.

1. Press the key button at the top (or **Certificate…** on the first screen), then **Copy to phone**.
   The app makes the certificate if it does not exist yet, so you do not need to record first.
   The file goes to the phone's Download folder as `safehar-ca.crt`.
2. On the phone, install it as a **CA certificate**. The exact menu depends on the phone: see [Certificate on the phone](certificate.md#install).

![The certificate dialog](../../site/img/screens/18-certificate-light.png "The certificate dialog: Copy to phone, then the steps on the phone.")

## 3. Use a build that trusts the certificate {#debug-build}

Since Android 7 an app trusts a user-installed certificate only when its network security config allows it. Usually this is a **debug build** of your own app.
Release builds and most other apps do not trust it, and that is fine: their hosts are passed through and listed in one notice.
See [Which apps trust it](certificate.md#which-apps).

## 4. Record {#record}

1. Press **Record** (<kbd>⌘R</kbd>; Windows, Linux: <kbd>Ctrl+R</kbd>). The app sets the proxy on the phone. This takes 1–3 seconds.
2. Use your app on the phone. Requests show up in the list as they finish.
3. Click a request to see its details on the right.

![A recording in progress](../../site/img/screens/03-recording-response-light.png "Recording: the red REC label shows the time and the number of requests.")

## 5. Stop and save {#save}

Press **Stop and save** (<kbd>⌘R</kbd>; Windows, Linux: <kbd>Ctrl+R</kbd>). The app turns the phone proxy off and writes the HAR file to the recordings folder.
**Show file** opens the folder.

![After the save](../../site/img/screens/14-saved-light.png "Saved: the file name shows in the status bar, and Show file opens the folder.")

The phone proxy is turned off also when you quit the app, when the app crashes, or when you pull the cable. See [How recording works](recording.md#proxy-off).

## Next {#next}

- Open the file in Chrome DevTools (Network → Import HAR) or Charles (File → Import). See [Files and formats](files.md#open).
- Before you share a file, read [Masking](masking.md#before-sharing).
