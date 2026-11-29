# Contributing

The source is at https://github.com/RomanTsisyk/SafeHAR.

1. For a bug or an idea, open an [issue](https://github.com/RomanTsisyk/SafeHAR/issues) first.
2. Fork the repo and make a branch.
3. Run the three test suites (see [Build](build.md#tests)) and `python3 -I site/docs/build.py --check`.
4. Open a pull request. CI builds and tests it on macOS, Windows and Linux.

Report a masking leak or a security problem privately: see [Security](security.md#report).

These are the rules for changes.

## Ground rules {#rules}

- **Company-neutral.** The product, its docs, tests and screenshots never name an employer, its apps, servers or data. Use made-up demo data only (`api.example.test`, `Pixel 8`, `Jane`).
- **No real recordings in the repo.** Test HAR files are generated (`viewer/test/make-fixtures.js`) or written by hand with fake values.
- **Privacy first.** A change must not make the app send data, listen on more than 127.0.0.1, or write unmasked data when masking is on.
- **Every fact in the docs is checked against the code.** Do not describe a button, setting or behaviour you have not found in the code.

## Masking changes {#masking}

The masking rules exist twice: `engine/redact.py` (app) and `viewer/src/core.js` (viewer). Change both, then run the engine tests with Node installed: the parity test compares them on the same files. Add a test for every new rule in `engine/tests/test_redact.py`, and update [Masking](masking.md).

## Translations {#translations}

UI texts are in `app/src/main/resources/i18n/messages_<lang>.properties` (UTF-8). English (`messages_en.properties`) is the source.

- Keep the placeholders `{0}`, `{1}` and `{mod}` (the shortcut key: ⌘ on macOS, Ctrl+ elsewhere).
- Plural texts have keys ending in `.one`, `.few`, `.many`, `.other` (CLDR rules, see `I18n.kt`). Give every form your language uses.
- `I18nTest` fails when a language misses a key or a placeholder.
- Check the result on the screenshots: `./gradlew :app:test` renders every main screen in every language to `app/build/screenshots/<lang>-<theme>-*.png`. Look for cut text (for example the status pills and buttons are narrow).
- To add a language: add the file, add the code and name to `I18n.languages`, add plural rules if needed.

Docs translations: the docs are in English (`docs/en/`). To add a language, add its code to `LANGS` and a `UI` block in `site/docs/build.py` and put the pages in `docs/<code>/`. Keep the `{#id}` of every heading the same as in English; `site/docs/build.py --check` fails otherwise. Developer pages stay English only.

## Screenshots {#screenshots}

All screenshots are rendered by `app/src/test/kotlin/io/github/romantsisyk/safehar/ScreenshotTest.kt` from a made-up recording, not taken from a real phone:
- `siteScreens` writes 20 screens × light and dark to `app/build/site-screens/`. Copy them to `site/img/screens/` when the UI changes.
- the per-language screens go to `app/build/screenshots/`.

To add a screen for the docs, add a case to `siteScreens` with a state from `Recorder.showForTest`.

## Docs {#docs}

```bash
python3 -I site/docs/build.py --check
```

builds `site/docs/` from `docs/en/*.md` and checks every link, anchor and image. The command writes `site/docs/`. Commit the rebuilt files with your change. Standard library only; no download. The pages and their order are in `PAGES` in `build.py`. The output works from the file system (open `site/docs/index.html`), so keep links relative and use no external files.

Markdown supported: headings with optional `{#id}`, paragraphs, lists, fenced code, tables, notes that start with `>` (`> [!WARNING]` for a warning), bold, italic, inline code, links, the `kbd` tag, and an image on its own line as a figure. An image whose name ends in `-light.png` gets the matching `-dark.png` in dark mode.

## Code style {#style}

- Kotlin: follow the existing files; no new dependency without a reason (icons are drawn in `Icons.kt`).
- Python engine: standard library + mitmproxy only.
- Comments say why, not what.
- Run all three test suites before you ask for a review.
