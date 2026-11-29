# Design review, 2026-11-23 (version 0.2.0)

> History, not user docs. Current docs: `docs/en/`, `site/docs/`. Note: finding 4 planned a "Details" button for notices; it was built as a notice you click to expand.

Compared with current desktop developer tools (Chrome DevTools Network panel, Proxyman, HTTP Toolkit, Charles 5)
and the Material 3 desktop guidance. Source: `Ui.kt`, `Detail.kt`, `Main.kt`, `docs/screenshot.png` (before).

## Findings (by severity)

| # | Area | Problem | Fix |
|---|---|---|---|
| 1 | Density | Material 3 sizes are for touch: 40 dp buttons, 56 dp filter field, 48 dp touch targets. A dev tool shows 24–28 dp rows and 28–32 dp controls. The filter bar alone takes 70 px. | Compact components (32 dp), `LocalMinimumInteractiveComponentSize` off, 28 dp table rows. |
| 2 | Icons | No icons. The phone label uses an emoji that renders as an empty box (screenshot, top left). Record/stop use `●`/`■` characters. | Own vector icon set (`Icons.kt`, no new dependency), icon buttons with tooltips. |
| 3 | Feedback | "Copy URL", "Copy as cURL", "Copy response" give no feedback. Settings save gives none. | Snackbar-style toast "Copied". |
| 4 | Banners | Two hints take 140 px; the TLS hint is a 2-line paragraph; colours are hard-coded (`0x33F2A33A`) and fail contrast in light mode. | Compact banners: icon, one line, "Details" expands, close icon; semantic warning/info colours per theme. |
| 5 | Type scale | Ad-hoc sizes (11, 12, 13, 15, 16, 22 sp) and weights. | One `Typography` + mono style; tokens in `Theme.kt`. |
| 6 | Colour | Partial scheme: no `surfaceContainer*` tones, no success/warning colours, 4xx orange is a literal, status text green is low-contrast on dark. | Full light/dark schemes, `StatusColors` local, status and method pills. |
| 7 | Table | No hover state, no zebra, no keyboard (↑/↓), fixed 56/44 split, header looks like a row. | Hover + selection, ↑/↓/Page Up/Page Down, draggable splitter, sticky header on container tone, status pill, method colour, right-aligned numbers. |
| 8 | Detail | Equal-width tabs stretch over the pane; actions are text links; key/value list uses bold mono keys at 180 dp; JSON has no syntax colours; timing is numbers only. | Left-aligned compact tabs, icon actions, two-tone key/value grid with row lines, JSON highlighting (keys, strings, numbers, literals, masked values), timing waterfall. |
| 9 | Top bar | Mixed control styles (filled, outlined pills, switch with label); no brand mark; state shown only by button colour. | Toolbar: logo, device selector, primary record button, live status pill, mask toggle chip, icon buttons (certificate, settings). |
| 10 | Desktop conventions | No menu bar, no shortcuts, no status bar, no window minimum size, no app icon. | macOS/Windows menu bar with ⌘R record, ⌘F filter, ⌘, settings, ⌘K clear; status bar (count, data size, file, engine); min window 960×600; app icon. |
| 11 | Empty state | Plain numbered list, no visual anchor, device state not shown. | Hero icon, step cards, live device status, primary action. |
| 12 | Dialogs | Settings: 8 fields with long labels in one column. Certificate: long text. | Grouped sections (Recording, TLS, Tools) with helper text, browse buttons for paths, numbered steps with status. |
| 13 | Accessibility | Status only by colour; outline-colour text below 4.5:1 in places; no tooltips for icon-only controls. | Text + colour in pills, `onSurfaceVariant` for secondary text, tooltips on all icon buttons. |

## Result (0.2.1, same day)

All 13 findings fixed. Checked in the running app with a fake adb (no real phone) and local test traffic:
first screen, recording, list, all detail tabs, settings and certificate dialogs, menu bar, toast, light and dark theme.
Screenshots: `docs/screenshot.png`, `docs/screenshot-dark.png`.

- Also fixed: "No phone" chosen by hand was replaced by the auto-chosen phone on the next 3 s refresh.
- ↑/↓ keys: logic covered by `UiLogicTest`; the key routing was not checked on screen (the test tool sends keys to a
  background window, which macOS does not deliver).
- Open: the .dmg window has no Applications shortcut (jpackage default).

## Not changed

- Behaviour of recording, proxy setup and masking (no engine or `Recorder` logic changes beyond UI state).
- Language stays English (Ukrainian UI is a separate step).
