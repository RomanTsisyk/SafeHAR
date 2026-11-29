# Certificate on the phone

To read HTTPS, the proxy decrypts the traffic with its own certificate authority (CA). The phone must trust that CA.
Do this once per phone. Use test phones only.

## Copy the certificate to the phone {#copy}

1. Connect the phone and choose it in the phone menu.
2. Press the key button at the top (or Tools → **Proxy Certificate…**), then **Copy to phone**.

The app makes the CA the first time it needs it (it starts mitmproxy for a moment). Then adb copies the certificate to `/sdcard/Download/safehar-ca.crt` on the phone.
The certificate is the same for every phone that this computer records. It contains no private key.

![The certificate dialog](../../site/img/screens/18-certificate-light.png "The certificate dialog. After Copy to phone, step 1 shows a check mark.")

If the dialog says **Connect and select a phone first**, choose the phone in the phone menu. If it says **Could not make the proxy certificate**, see [Troubleshooting](troubleshooting.md#certificate).

## Install it on the phone {#install}

Android does not let an app install a CA. You install it by hand, in the phone's Settings.

**The quick way on any phone:** open Settings, search for **CA certificate**, open the result, choose `safehar-ca.crt` in Download.

The menu path is different between Android versions and phone makers. Usual paths:

| Phone | Path |
|---|---|
| Android 11 and later, stock (for example Pixel) | Settings → Security (& privacy) → More security settings → Encryption & credentials → Install a certificate → **CA certificate** |
| Samsung (One UI) | Settings → Security and privacy → More security settings → Install from device storage → **CA certificate** |
| Android 7–10 | Settings → Security → Encryption & credentials → Install from storage. On many phones you can also tap the file in the Downloads app. |
| Emulator | The same as stock Android. |

What to expect:
- Android shows a warning that a network can be monitored. Tap **Install anyway**.
- If the phone has no screen lock, Android can ask you to set a PIN or pattern first.
- Since Android 11, tapping the `.crt` file in a file manager does not install a CA. Use Settings.
- To check: Settings → Encryption & credentials → **Trusted credentials** → **User** tab shows the certificate (its name starts with `mitmproxy`).

## Which apps trust it {#which-apps}

Since Android 7 (API 24), an app trusts user-installed CAs only when its network security config says so. That means:

| App | Recorded? |
|---|---|
| Your debug build with `<debug-overrides>` that trust user certificates | Yes |
| An app with `targetSdkVersion` 23 or lower | Yes |
| Release builds, most apps from the store, Google services | No: passed through and listed in one notice |
| Apps that pin certificates (for example OkHttp `CertificatePinner`) | No, unless pinning is off in the debug build |
| Chrome and WebView pages | Usually yes (they follow the user CA store or the app's config) |

When the phone rejects the certificate for a host, the app shows the notice **Not recorded, passed through: N hosts that do not trust the proxy certificate** and stops decrypting that host for the rest of the recording. This is normal for Google and system services.

## Debug build: network security config {#debug-config}

For your own app, add a config that trusts user CAs in debug builds only. Release builds are not changed: `debug-overrides` applies only when the app is debuggable.

`res/xml/network_security_config.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <debug-overrides>
        <trust-anchors>
            <certificates src="user" />
            <certificates src="system" />
        </trust-anchors>
    </debug-overrides>
</network-security-config>
```

`AndroidManifest.xml`:

```xml
<application
    android:networkSecurityConfig="@xml/network_security_config"
    ... >
```

If the app already has a network security config, add the `<debug-overrides>` block to it. If the app pins certificates in code, turn pinning off in debug builds.

## Remove the certificate {#remove}

On the phone: Settings → Security → Encryption & credentials → **User credentials** (or **Trusted credentials** → **User**), choose the certificate, **Remove**. Delete `safehar-ca.crt` from Download too.

Remove it when you stop testing. Anyone who has the CA key from the app data folder of this computer can read the HTTPS traffic of a phone that trusts it.

## Make a new certificate {#new-ca}

To make a new CA (for example after the computer was shared or the key may have leaked):
1. Quit SafeHAR.
2. Delete the `mitmproxy` folder in the app data folder (on macOS: `~/Library/Application Support/SafeHAR/mitmproxy`).
3. Start the app and **Copy to phone** again. Remove the old certificate from every phone.

## The "First time with this phone?" notice {#notice}

The notice shows at the start of a recording until **Copy to phone** works once. After that it does not show again, for any phone, because the app does not know which phones have the certificate. Close it with its X.
