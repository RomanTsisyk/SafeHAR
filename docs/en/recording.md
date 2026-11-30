# How recording works

## What Record does {#start}

When you press **Record**, the app:

1. finds mitmdump (the built-in mitmproxy, or the path in Settings) and makes the proxy CA if it does not exist yet;
2. picks a port: the port in Settings (default 8090) or, if it is busy, the first free one of the next 19;
3. starts mitmdump with the SafeHAR add-on, listening on `127.0.0.1:<port>` only;
4. on the phone, runs `adb reverse tcp:<port> tcp:<port>`: the phone's `127.0.0.1:<port>` now leads to this computer over USB;
5. remembers the phone's current proxy setting, then sets `settings put global http_proxy 127.0.0.1:<port>`;
6. starts a small **watchdog** shell on the phone (see [below](#watchdog)).

![Starting](../../site/img/screens/02-starting-light.png "While the proxy starts, the button says Starting….")

A start takes 1–3 seconds. The very first start after an install can take longer, because the app unpacks mitmproxy. If the engine does not start in 90 seconds, the app shows **The engine did not start in 90 s.**

Because the phone reaches the proxy through `adb reverse`, the phone and the computer do not need to be on the same Wi-Fi, and the proxy is never open to the network.

## While recording {#during}

- Each request is written to disk, already masked, the moment it finishes. The window keeps only one short row per request, so long recordings do not fill the memory.
- The work files are in `<recordings folder>/.sessions/<date>_<time>_<phone>/` (see [Files](files.md#recordings-folder)).
- The phone, the masking and the settings are locked.

## Stop and save {#stop}

**Stop and save** stops the engine, turns the phone proxy off (or puts back the proxy the phone had before), removes the `adb reverse` rule and writes the HAR file. The entries in the file are sorted by start time. If nothing was recorded, no file is written.

## The proxy is always turned off {#proxy-off}

The phone must never stay with a proxy that leads nowhere: it would have no internet. So the proxy is undone in every case:

| What happens | What turns the proxy off | Recording |
|---|---|---|
| **Stop and save** | The app. A proxy the phone had before is put back. | Saved. |
| You close the window, or quit on macOS (<kbd>⌘Q</kbd>, the Dock menu) | The app stops and saves first. | Saved. |
| The app crashes or is killed (`kill -9`) | The watchdog on the phone, within about a second. | Recovered at the next start. |
| The USB cable is pulled, or adb stops | The watchdog on the phone. | The app notices, stops and saves, and shows **… was disconnected**. |
| The engine (mitmdump) stops by itself | The app. | Saved. Notice **The recording engine stopped (code N)**. |
| Log out, shut down, <kbd>Ctrl+C</kbd> in a terminal | The app, best effort, and the watchdog. | Recovered at the next start, if the app could not save first. |
| None of the above worked | The next start of the app. Notice **The last run did not end cleanly. The proxy on … was turned off.** | Recovered at the next start. |

If the app dies, the engine also sees that its link to the app is closed and stops by itself. A proxy server never runs without the app.

### The watchdog {#watchdog}

The watchdog is one `adb shell` command that runs on the phone during a recording. It waits until the connection to the computer ends: the app quits or crashes, adb stops, or the cable is pulled. Then it sets the proxy to none (`:0`), but only if the proxy is still the one SafeHAR set.

Unlike **Stop and save**, the watchdog does not put back a proxy the phone had before the recording. It sets "no proxy".

To undo the proxy by hand:

```
adb shell settings put global http_proxy :0
adb reverse --remove-all
```

## Crash recovery {#recovery}

At start, the app looks in `<recordings folder>/.sessions/` for recordings that were not saved. It writes each one as a HAR file next to the other recordings and shows **Recovered N requests from an unfinished recording**:
- `<name>.recovered.safe.har` when the recording was masked;
- `<name>.recovered.UNMASKED.har` when it was not, or when the app cannot tell.

Recovered entries are in the order the requests finished, not sorted.

![After a crash](../../site/img/screens/16-after-crash-light.png "The next start after a crash: the requests were recovered and the phone proxy was turned off.")

The app recovers only from the recordings folder that is set now. If you changed the folder after a crash, set it back, start the app once, then change it again.

## Hosts that are passed through {#passthrough}

A host is not decrypted and not recorded when:
- it is in Settings → **Hosts to pass through**. A name covers its subdomains: `example.com` also covers `api.example.com`;
- the phone rejected the proxy certificate for it. The app then lets that host through untouched for the rest of the recording, so the app on the phone keeps working. All such hosts are listed in one notice.

Passed-through traffic still goes through the proxy to the real server; it is only not read.

## mTLS and company CAs {#tls}

Two settings are for servers that the proxy cannot reach with the defaults:
- **Client certificate (mTLS):** for a server that asks for a client certificate. Give a PEM file with the certificate and its private key. The proxy shows it to every server that asks for one.
- **Company CA for upstream TLS:** for servers signed by a private CA (test servers often are), or a network that inspects TLS. Give a PEM or DER file. The app adds it to the usual public roots, so public servers stay trusted.

When the connection from the proxy to a server fails, the notice **Connection from the proxy to … failed** says why and suggests the setting that can help. See [Troubleshooting](troubleshooting.md#server-tls).

## WebSocket {#websocket}

WebSocket connections are recorded with their messages. A WebSocket shows in the list when it closes. If it is still open at **Stop and save**, it is saved with the messages up to that moment and the note *WebSocket still open when the recording stopped*.

Limits per connection: 5,000 messages; messages longer than 65,536 characters are cut (after masking). Binary messages are left out of masked files. See [Files](files.md#limits).

## Body limits {#bodies}

- **Largest body to keep** (default 2 MB, up to 64 MB): a request or response body over the limit is left out of the file. The request itself is still recorded.
- Bodies larger than 4 MB or larger than the limit (whichever is bigger) are streamed through the proxy and never kept. Smaller bodies over the limit get a note of their size; a streamed response gets a "streamed" note, a streamed request body no note.
- With the limit at 0, no body is kept.

## Without a phone {#manual}

Choose **No phone: set the proxy by hand** in the phone menu. **Record** then starts only the proxy, on `127.0.0.1:<port>`, and the notice shows the address.

![No phone](../../site/img/screens/19-no-phone-light.png "No phone connected: the first screen says what to do.")

Use this for a client **on this computer**, for example a desktop app or a browser. The proxy listens on 127.0.0.1 only, so other devices on the network cannot use it. For HTTPS, the client must trust the proxy CA: the certificate file is `mitmproxy-ca-cert.pem` in the `mitmproxy` folder of the [app data folder](files.md#app-data).

An Android emulator does not need this mode: it is an adb device and is recorded like a phone.
