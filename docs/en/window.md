# The window

![The main window](../../site/img/screens/06-overview-light.png "Top bar, filter bar, request list, details pane and status bar.")

On Windows and Linux use **Ctrl** where this page says **⌘**.

## Top bar {#top-bar}

From left to right:

| Control | What it does |
|---|---|
| Phone menu | Chooses the phone. Shows each connected phone with its serial number and state. Also: **No phone: set the proxy by hand** and **Look for phones again**. The list refreshes every 3 seconds. |
| **Record** / **Stop and save** | Starts or stops the recording (<kbd>⌘R</kbd>). While the proxy starts it says **Starting…**; while the file is written, **Saving…**. |
| **REC** label | Red, during a recording: the time and the number of requests. |
| **Show file** | After a save: opens the folder (with the file selected where the system supports it). |
| Masking button | **Private data hidden** (green) or **Private data visible** (orange). Click to change it before a recording. See [Masking](masking.md#turn-off). |
| Key button | The certificate dialog. See [Certificate on the phone](certificate.md). |
| Settings button | Settings (<kbd>⌘,</kbd>). See [Settings](settings.md). |

During a recording you cannot change the phone, the masking or the settings.

## Notices {#notices}

Notices are bars under the top bar. A notice with a blue (i) icon is information. A yellow notice with a warning icon is a warning. Click a notice to show all of its text; click again to make it short. The X closes it.
When there are more than three, **+ N more notices** shows the rest.

![Notices](../../site/img/screens/12-notices-light.png "Three notices: the certificate tip, hosts that do not trust the proxy certificate, and a server TLS error with a hint.")

Every notice and what to do: [Troubleshooting](troubleshooting.md#notices).

## Filter bar {#filter}

- **Filter box** (<kbd>⌘F</kbd>): type words separated by spaces. A request is shown when **every** word matches: the word is part of the URL, or it is the method (`post`), or it is the status (`404`). Not case-sensitive. <kbd>Esc</kbd> clears the box.
- **Status buttons:** **All**, **2xx**, **3xx**, **4xx**, **5xx**, **Failed**. Each one except **All** shows its count. **Failed** means there was no response (for example a connection error).
- On the right: the number of requests shown, and the trash button that clears the list (<kbd>⌘K</kbd>). Clearing is off during a recording. It clears only the list on screen; a saved file stays.

![Filter by status](../../site/img/screens/09-filter-errors-light.png "The Failed filter shows only requests that got no response.")

![Filter by text](../../site/img/screens/10-search-light.png "The filter box: here, all requests whose URL contains products.")

## Request list {#list}

One row per finished request: **#**, **Status**, **Method**, **Host**, **Path**, **Type**, **Size**, **Time**.
- A small shield after the path means that private values in this request are masked in the saved file.
- Slow times (over 1 second) are orange. Failed requests are red and show **ERR** in the **Status** column.
- <kbd>↑</kbd> and <kbd>↓</kbd> move through the list from anywhere in the window.
- Drag the line between the list and the details to change their widths.

A request shows in the list when it **finishes**. A WebSocket shows when it closes, or at **Stop and save** if it is still open.

## Details {#details}

Click a row to see it on the right. The header shows the method, status, size, time and the URL. Three buttons copy:
- **Copy URL**;
- **Copy as cURL**: a `curl` command with the method, headers and text body;
- **Copy response body**.

The copies come from the saved data, so masked values stay `[REDACTED]`. A short message confirms each copy.

![Copy as cURL](../../site/img/screens/15-copied-curl-light.png "After Copy as cURL: the message at the bottom confirms the copy.")

Tabs:

| Tab | Shows |
|---|---|
| **Summary** | URL, method, status, error, server IP, HTTP version, type, size, time, start time; how many values were masked. |
| **Request** | Headers, query parameters and body of what the phone sent. |
| **Response** | Headers and body of the answer. JSON is coloured, `[REDACTED]` is marked. Images are shown. Bodies over 200,000 characters are cut on screen only; the file has all of it. |
| **Messages** | Only for WebSockets: sent and received messages. The screen shows the first 2,000; the file has up to 5,000. |
| **Timing** | Waiting, Connect, TLS, Send, Server, Receive and Total, as bars. |

![A masked login request](../../site/img/screens/04-masked-login-request-light.png "Request tab: the password, email, Authorization header and device id are masked.")

![WebSocket messages](../../site/img/screens/07-websocket-light.png "Messages tab of a WebSocket.")

![Timing](../../site/img/screens/08-timing-light.png "Timing tab.")

Text in the details can be selected and copied with <kbd>⌘C</kbd>.

## Status bar {#status-bar}

At the bottom: the state (**Ready**, **Starting the proxy…**, **Recording** and the phone, **Saving…**), the number of requests and their total size, the name of the saved file (click to open the folder), the masking setting, and the versions of the app and of mitmproxy.

## Keyboard and menu {#keys}

| Keys | Action | Menu |
|---|---|---|
| <kbd>⌘R</kbd> | Start recording, or stop and save | Recording → Start Recording / Stop and Save |
| <kbd>⌘K</kbd> | Clear the list | Recording → Clear List |
| — | Open the folder of the saved file | Recording → Show Saved File |
| <kbd>⌘F</kbd> | Go to the filter box | Edit → Find |
| <kbd>Esc</kbd> | Clear the filter | — |
| <kbd>↑</kbd> <kbd>↓</kbd> | Previous or next request | — |
| — | Certificate dialog | Tools → Proxy Certificate… |
| <kbd>⌘,</kbd> | Settings | Tools → Settings… |

## Text size and theme {#appearance}

Settings → **Appearance**: **Same as the system**, **Light** or **Dark**, and the text size **A−**, **A**, **A+**. On macOS the title bar follows the theme after the next start.

![Large text](../../site/img/screens/20-large-text-light.png "Text size A+.")
