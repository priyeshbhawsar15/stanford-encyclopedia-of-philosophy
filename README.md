<img src="assets/icon.svg" width="64" height="64" alt="">

# Philosophy Reader

**A calm, phone-first way to read the [Stanford Encyclopedia of Philosophy](https://plato.stanford.edu/) on Android, made for reading long entries all the way through.**

Typography you can tune, footnotes and cross-references that open in place, highlights and notes that survive revisions, and look-up for the terms that slow you down.

> [!NOTE]
> Unofficial personal project. Not affiliated with or endorsed by the Stanford Encyclopedia of Philosophy, the Metaphysics Research Lab or Stanford University.
> Entries are fetched by your phone straight from plato.stanford.edu and cached on that phone only. Nothing from the SEP is bundled with the app, mirrored or redistributed.

<p align="center">
  <img src="docs/screenshots/home.webp" width="32%" alt="Home: Continue reading cards with progress by section, and SEP's What's New list">
  <img src="docs/screenshots/reader.webp" width="32%" alt="Reader: Hedonism entry with highlights in four colours and an underlined passage note">
  <img src="docs/screenshots/text-settings.webp" width="32%" alt="Text settings sheet in the sepia theme: size, theme, font, line height, paragraph spacing, margins">
</p>

## Contents

- [Reading](#reading)
- [Highlight, note, look up](#highlight-note-look-up)
- [Find entries](#find-entries)
- [Library and Notebook](#library-and-notebook)
- [Backups and export](#backups-and-export)
- [How the app treats the SEP](#how-the-app-treats-the-sep)
- [Build and run](#build-and-run)
- [Tests](#tests)
- [Project layout](#project-layout)
- [Credits and licences](#credits-and-licences)

## Reading

<p align="center">
  <img src="docs/screenshots/reader-dark.webp" width="32%" alt="Reader in the dark theme with the section rail on the left edge">
  <img src="docs/screenshots/sections.webp" width="32%" alt="Sections drawer showing read state and minutes per section">
  <img src="docs/screenshots/entry-preview.webp" width="32%" alt="Preview sheet for a linked entry (Qualia) opened from inside Consciousness">
</p>

- **Your typography.** Choose Literata, Source Serif 4, EB Garamond or Atkinson Hyperlegible. Adjust size, line height, paragraph spacing, margins and line width, and turn justification and hyphenation on or off.
- **Themes.** Light, Sepia, Dark, AMOLED black, follow-the-system, or your own colours.
- **Know where you are.** A rail on the left edge shows the sections. The footer names the current section and your percentage. The **Sections** drawer marks the sections you've read and how long each one takes, and adds up the time left.
- **Pick up exactly where you left off,** down to the paragraph, on every entry you've opened.
- **Stay in the text.** Footnotes, links to other SEP entries and supplements open in a sheet over the page, and you go to the full entry only if you choose to. Formulas render offline with bundled MathJax.
- **Focus mode** hides everything but the text. **Read aloud** keeps going with the screen off.

## Highlight, note, look up

<p align="center">
  <img src="docs/screenshots/selection.webp" width="32%" alt="Selection toolbar: four highlight colours, Note, Look up, Concept, Copy, Cite">
  <img src="docs/screenshots/lookup-sep.webp" width="32%" alt="Look up sheet, SEP tab: the exact-title entry pinned first, then search results with the term in bold">
  <img src="docs/screenshots/lookup-dictionary.webp" width="32%" alt="Look up sheet, Dictionary tab: Wiktionary senses for 'phenomenal'">
</p>

- **Highlight** in four colours, write **notes** on passages or on a whole entry, and **copy with citation** in the SEP's recommended format, using the archived edition's URL.
- **Annotations survive revisions.** When the SEP revises an entry, highlights are re-anchored by their quoted text. Any that can't be placed go to *Detached* rather than being lost.
- **Look up** any word or phrase without leaving the page:
  - **SEP** finds the entry with the exact title (pinned first) and other entries that discuss the term.
  - **Dictionary** shows Wiktionary definitions.
  - **Explain** asks Claude to explain the term in the context of the paragraph you're reading. It uses your own Anthropic API key, stored encrypted with Android Keystore. Only the term, its paragraph, the section headings and the entry title are sent.
- **Concepts.** Save a term with its passage to a light concept page, which collects the passages you save for that idea across entries.

## Find entries

<p align="center">
  <img src="docs/screenshots/search.webp" width="32%" alt="SEP search for 'free will' with the matched words in bold, as on the website">
  <img src="docs/screenshots/chronological.webp" width="32%" alt="Chronological list of new and revised entries, grouped by month, with New/Revised filters">
</p>

- **Search** uses the SEP's own search. Matched terms are shown in bold, as on the website, and recent searches are kept.
- **A–Z** browses the full table of contents.
- **Chronological** lists new and revised entries by month, with *All / New / Revised* filters. *Show earlier updates* steps back through older editions' What's New pages.
- **Home** shows *Continue reading* with progress by section, and the SEP's latest new and revised entries. If you were only browsing, remove an entry from *Continue reading* or *History*, and undo if you change your mind.
- **Random** opens a random entry.

## Library and Notebook

<p align="center">
  <img src="docs/screenshots/library.webp" width="32%" alt="Library: Ethics and Philosophy of Mind folders with bookmarked entries and reading progress">
  <img src="docs/screenshots/notebook.webp" width="32%" alt="Notebook: highlights across entries with colour, entry, folder and concept filters">
</p>

- **Bookmarks** can point to an entry or a single section. Each can carry a "why I saved this" note.
- **Folders** can be nested, and one bookmark can sit in several folders. New bookmarks start in *Unfiled*. Make a whole folder available offline to read its entries without a connection.
- **Notebook** gathers every highlight, note and concept across all entries. Filter by entry, colour, folder or concept, or search the full text.

## Backups and export

- Back up to and restore from a single JSON file, or let the app write a backup every day to a folder you choose.
- Export highlights and notes as Markdown, ready for Obsidian or any notes app.
- A daily check of the SEP's RSS feed marks entries that were revised since you read them.

## How the app treats the SEP

The SEP is a free resource run by a small team, and the app tries to be a well-behaved guest:

- **Fetched on demand, cached on device.** An entry is downloaded only when you open it, or when you mark it for offline reading. The cache stays on your phone. There is no server in between.
- **Rate-limited background requests.** The app makes only two automatic requests: a once-a-day RSS check and a once-a-week table-of-contents refresh. Background requests are spaced at least **5 seconds** apart, as robots.txt asks.
- **No hot-linking of SEP assets.** MathJax and the fonts are bundled in the app, so it never loads them from the SEP (robots.txt disallows `/MathJax/`).
- **Attribution everywhere.** Every entry shows its authors and dates, links to the original page, and copies citations in the SEP's format.
- **Identifiable.** Requests carry a `PhilosophyReader/1.0` user agent.

If you get value from the SEP, consider supporting it through the [Friends of the SEP Society](https://plato.stanford.edu/support/friends.html) or a [donation](https://plato.stanford.edu/support/).

## Build and run

Requirements: JDK 21 and the Android SDK with platform 37. Android Studio installs both. The app runs on Android 8.0 (API 26) and newer.

Open the folder in Android Studio and press **Run**, or:

```bash
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug           # onto a connected phone or running emulator
./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk (signed with the debug key; personal use)
```

To install on your own phone, enable *Developer options → USB debugging*, connect the phone and run `./gradlew :app:installDebug`. Alternatively, copy the release APK to the phone and open it.

To use **Explain**, add your Anthropic API key in *Settings*. Everything else works without an account.

## Tests

```bash
./gradlew :app:testDebugUnitTest                 # extractor, parsers, editions, citations, folder tree, lookup parsing, Markdown export
node --test app/src/test/js/                     # text anchoring (quote/position selectors)
./gradlew :app:connectedDebugAndroidTest         # Room + repositories on a device/emulator (uninstalls the app afterwards)
scripts/fetch-fixtures.sh                        # optional: real SEP pages for extra extractor tests (git-ignored, 5 s apart)
```

Real SEP pages used as test fixtures live in `app/src/test/resources/sep/`, which is git-ignored on purpose. Never commit SEP content.

Emulator helpers used during development:

- `scripts/deploy.sh` builds, installs and launches the app.
- `scripts/ui.py` taps by label and takes screenshots.
- `scripts/cdp.mjs` evaluates JavaScript inside the reader WebView.

## Project layout

| Path | What |
|---|---|
| `app/src/main/java/app/philosophyreader/data` | Room database, SEP client/extractor/parsers, repositories, lookup (Wiktionary, Claude), backup, workers |
| `app/src/main/java/app/philosophyreader/reader` | Reader screen, view model, WebView bridge, sheets (text settings, sections, footnotes, lookup, notes…) |
| `app/src/main/java/app/philosophyreader/ui` | Home, Search (search, A–Z, chronological), Library, Notebook, Concept, History, Settings, theme |
| `app/src/main/java/app/philosophyreader/tts` | Read-aloud foreground service |
| `app/src/main/assets/reader` | Reader page: HTML/CSS/JS, anchoring core, fonts, MathJax 3 |
| `docs/superpowers` | [Design spec](docs/superpowers/specs/2026-11-16-sep-reader-design.md) and [implementation plan](docs/superpowers/plans/2026-11-18-philosophy-reader.md) |
| `mockups/reader-mockup.html` | The approved interactive design mockup |

**Stack:** Kotlin, Jetpack Compose (Material 3), Room, DataStore, WorkManager, OkHttp, Jsoup, kotlinx.serialization, an AndroidX WebView for the reading surface, and the Anthropic Java SDK for *Explain*.

## Credits and licences

- **Content:** © the Stanford Encyclopedia of Philosophy and the entries' authors. The app displays it from plato.stanford.edu and does not redistribute it. The screenshots above show short excerpts of *Hedonism* (Moore & Burke), *Consciousness* (Van Gulick) and *Qualia* (Tye) for illustration only.
- **Fonts:** Literata, Source Serif 4, EB Garamond, Atkinson Hyperlegible and Schibsted Grotesk, all under the SIL Open Font License.
- **MathJax 3:** Apache License 2.0.
- **Definitions:** [Wiktionary](https://en.wiktionary.org/), CC BY-SA 4.0. Shown with attribution in the look-up sheet.
