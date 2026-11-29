# Files and formats

## Recording file names {#names}

Recordings go to the recordings folder. Default: `SafeHAR Recordings` in your home folder (Windows: `C:\Users\<you>\SafeHAR Recordings`). The name is the start time and the phone model:

`2026-11-23_101502_Pixel-8.safe.har`

| Ending | Meaning |
|---|---|
| `.safe.har` | Masking was on. |
| `.UNMASKED.har` | Masking was off. The file holds private data. |
| `.recovered.safe.har` | Recovered after a crash; masking was on. |
| `.recovered.UNMASKED.har` | Recovered after a crash; masking was off or unknown. |
| `.har.part` | A file being written. It is renamed when complete, and removed if writing fails. |

Without a phone, the name is only the date and time. Characters other than letters, digits and `-` in the model name become `-`.

## Where files live {#app-data}

### App data folder {#app-data-folder}

| System | Folder |
|---|---|
| macOS | `~/Library/Application Support/SafeHAR` |
| Windows | `%APPDATA%\SafeHAR` |
| Linux | `$XDG_DATA_HOME/safehar`, or `~/.local/share/safehar` |

| Inside | What it is |
|---|---|
| `settings.json` | The [settings](settings.md). |
| `app.lock` | Makes sure only one SafeHAR runs per user. |
| `phone-state.json` | Exists only while a phone is set up for recording: the serial, port and earlier proxy, so a crash can be undone at the next start. |
| `mitmproxy/mitmproxy-ca.pem`, `mitmproxy-ca.p12` | The proxy CA **with its private key**. Keep it private. |
| `mitmproxy/mitmproxy-ca-cert.pem`, `.cer`, `.p12` | The CA certificate only (no key). The `.cer` goes to the phone as `safehar-ca.crt`. |
| `mitmproxy/mitmproxy-dhparam.pem` | TLS parameters made with the CA. |
| `mitmproxy/upstream-trust.pem` | Only with a company CA set: your CA plus the public roots. |
| `mitmproxy/installed-hint` | Marks that **Copy to phone** worked once. |
| `engines/<id>/` | The built-in mitmproxy, unpacked on first start. Replaced when an update brings a different mitmproxy build. |

### Recordings folder {#recordings-folder}

| Inside | What it is |
|---|---|
| `*.har` | The recordings. |
| `.sessions/<name>/` | The work folder of a recording: `entries.jsonl` (one HAR entry per line; masked when masking is on), `meta.json` (name and masking), `saved` (written after the save). Deleted when the next recording starts or the app quits. A folder without `saved` is recovered at the next start. |

### Permissions {#permissions}

On macOS and Linux, the app data folder, the `.sessions` folder and every work folder are readable only by your user (`0700`), and `entries.jsonl` and every HAR file only by your user (`0600`). On Windows the files are in your user profile.

## The HAR file {#har}

A standard HAR 1.2 file, UTF-8, the same entry format as mitmproxy's own HAR export. Entries are sorted by start time (in recovered files: in the order the requests finished).

| Field | Value |
|---|---|
| `log.creator` | `{"name": "SafeHAR", "version": "0.2.1", "comment": "mitmproxy 12.3.1"}`; in recovered files the comment is `recovered`. |
| `log.comment` | `Recorded by SafeHAR. Private data hidden: N values masked.`, or `… Private data NOT hidden.`, or `Recovered by SafeHAR after an unexpected stop.` |
| `entries[].comment` | An error text, or *WebSocket still open when the recording stopped…* |
| `entries[]._webSocketMessages` | WebSocket messages (`type` send/receive, `time`, `opcode`, `data`), the format Chrome uses. |
| `entries[]._webSocketMessagesTruncated` | The real number of messages, when there were more than 5,000. |
| `request.postData._encoding` | `base64` when a binary request body is stored as base64. |
| `…content.comment` / `postData.comment` | Why a body is missing (see [Limits](#limits)). |

### Limits and notes in the file {#limits}

| Note in the file | Why |
|---|---|
| `Request body not saved: N bytes.` | The request body is over the [body limit](settings.md#body-limit). |
| `Body not saved: N characters.` | The response body is over the body limit. |
| `Body streamed by the proxy (large file), not saved.` | The response body is larger than 4 MB or larger than the body limit, whichever is bigger. |
| `Binary body omitted in safe mode (N bytes).` | Masked file: binary body left out. |
| `Contents of N file part(s) omitted in safe mode.` | Masked file: uploaded files left out. |
| `Binary message omitted in safe mode (N bytes).` | Masked file: binary WebSocket message left out. |
| `[binary omitted in safe mode: N bytes]` | Inside a multipart body: one binary part. |
| `_truncated: N` on a WebSocket message | The message was longer than 65,536 characters (a binary message: of base64) and was cut; N is its real length. |

## Open the file {#open}

| Tool | How |
|---|---|
| Chrome or Edge DevTools | Network tab → Import HAR (the up-arrow button), or drag the file onto the Network tab. |
| Firefox DevTools | Network tab → the gear menu → Import HAR. |
| Charles | File → Import. |
| Offline HAR viewer | Build it from the [source code](https://github.com/RomanTsisyk/SafeHAR/tree/main/viewer) with `python3 -I viewer/build.py`, then open `viewer/dist/har-viewer.html` and drag the file onto the page. The installers do not contain it. |
| Any text editor | It is JSON. Large files are easier in a JSON viewer. |

SafeHAR itself cannot open a HAR file yet (planned).
