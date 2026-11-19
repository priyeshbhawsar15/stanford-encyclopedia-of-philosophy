# Philosophy Reader Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A native Kotlin Android reader for SEP entries with typography/themes, resume, sections rail, footnotes/link sheets, highlights/notes, nested-folder bookmarks, 3-source lookup, light concepts, revisions, backup/export, TTS — all milestones of the spec, verified on the emulator across screen sizes.

**Architecture:** Single-activity Compose app (Material 3, custom tokens from the mockup). Reader = WebView loading bundled `assets/reader/` via `WebViewAssetLoader`; Kotlin↔JS over `WebViewCompat.addWebMessageListener` (`window.bridge`) one way and `evaluateJavascript("Reader.receive(json)")` the other. Content: OkHttp → Jsoup extraction/sanitising → Room cache. No DI framework: a hand-written `AppContainer` on the `Application`.

**Tech Stack:** AGP 9.5.1 (built-in Kotlin) · Gradle 9.9.1 · Kotlin 2.4.21 · KSP 2.3.14 · Compose BOM 2026.09.00 · Navigation Compose 2.10.2 · Room 2.8.5 · DataStore 1.3.0 · WorkManager 2.12.0 · webkit 1.18.0 · OkHttp 5.5.1 · Jsoup 1.24.1 · kotlinx-serialization 1.13.0 · MathJax 3.2.2 (bundled) · JDK 21 · compileSdk/targetSdk 37, minSdk 26.

**Spec:** `docs/superpowers/specs/2026-11-16-sep-reader-design.md` · visual reference `mockups/reader-mockup.html`

## Global Constraints

- App name "Philosophy Reader"; About shows "Unofficial — not affiliated with SEP/Stanford". Package `app.philosophyreader`.
- SEP content is fetched live by the device and cached on device only; never bundled, committed, or proxied. Test fixtures that are real SEP pages live only in the git-ignored `app/src/test/resources/sep/` (downloaded by `scripts/fetch-fixtures.sh`); committed fixtures are synthetic.
- Background SEP requests ≥ 5 s apart (`SepRateLimiter`). No bulk crawling.
- Non-entry pages (contents, search, RSS) are not stored, only derived metadata (slug + title, RSS items).
- Never generate PDFs.
- Claude: model default `claude-opus-5-5` (configurable), `output_config.effort: "low"`, streaming, `fallbacks: "default"` + beta header `server-side-fallback-2026-07-01`. Only term + paragraph + headings + entry title are sent. API key encrypted with an Android Keystore AES-GCM key.
- Wiktionary: `https://en.wiktionary.org/api/rest_v1/page/definition/<term>`, show CC BY-SA attribution.
- Themes Light / Sepia / Dark / AMOLED (+ custom colours) with the mockup's tokens; highlight colours yellow/green/blue/pink per theme.
- Deviation from spec, recorded: MathJax **3** (`tex-mml-chtml`) is bundled instead of MathJax 2 — same TeX delimiters, far smaller, offline.

## Review Focus

1. Entry HTML shapes that differ from the "happy" entry (headings using `<a name>` instead of `id`, no `#toc`, no notes, tables, math, supplements) → pipeline still yields sections and readable text. Test: `SepExtractorTest` synthetic variants + real fixtures when present.
2. Typography/theme change mid-entry → position preserved (anchor = block index + fraction). Test: emulator check via CDP script `tools/cdp.mjs`.
3. Entry revised after annotating → annotations re-anchor by quote or go to Detached, never lost. Test: `anchor-core.test.mjs` (moved text, edited text, deleted text).
4. Offline / network errors → cached entry opens; sheets show an error with Retry, never crash. Test: emulator with airplane mode (`adb shell cmd connectivity airplane-mode enable`).
5. Small phones, large fonts, tablets/landscape → no clipped controls; tablet uses navigation rail. Test: emulator `wm size`/`wm density`/`font_scale`/rotation matrix + API 30 image.

---

## File structure (app module, `app/src/main/java/app/philosophyreader/`)

| Path | Responsibility |
|---|---|
| `App.kt`, `AppContainer.kt`, `MainActivity.kt` | Application, manual DI, single activity |
| `data/db/` | Room `AppDatabase`, entities, DAOs |
| `data/sep/SepClient.kt` | OkHttp fetches for entry, notes, supplement, search, contents, RSS, random |
| `data/sep/SepExtractor.kt` | Jsoup extraction + sanitising → `ExtractedEntry` |
| `data/sep/SepParsers.kt` | search results, contents list, RSS parsing |
| `data/EntryRepository.kt` | cache + revalidation + revisions |
| `data/LibraryRepository.kt` | bookmarks, folders, concepts, annotations |
| `data/lookup/` | `WiktionaryClient`, `ClaudeClient` (SSE), `LookupRepository` |
| `data/settings/` | `SettingsStore` (DataStore), `KeyVault` (Keystore) |
| `data/backup/` | `BackupManager` (JSON), `MarkdownExporter`, workers |
| `data/work/` | `RevisionCheckWorker`, `OfflineFolderWorker`, `AutoBackupWorker` |
| `reader/` | `ReaderScreen`, `ReaderViewModel`, `ReaderWebView`, `Bridge` messages, sheets |
| `tts/` | `TtsService` (foreground, mediaPlayback) |
| `ui/theme/` | tokens, typography, `PhilTheme` |
| `ui/home`, `ui/search`, `ui/library`, `ui/notebook`, `ui/concept`, `ui/settings`, `ui/history` | screens + viewmodels |
| `ui/components/` | shared bits: `MiniRail`, sheets scaffolding, empty states |
| `assets/reader/` | `reader.html`, `reader.css`, `reader.js`, `anchor-core.js`, `fonts/`, `mathjax/` |

## Tasks

### Milestone 1 — Scaffold, pipeline, reader
- [x] T1 Scaffold: Gradle wrapper, version catalog, app module, theme tokens, fonts, bottom-nav shell + adaptive rail; `assembleDebug` installs and launches on emulator.
- [x] T2 `SepExtractor.extract(html: String, slug: String): ExtractedEntry` (title, authors, issued, modified, pubInfo, sections: List<Section(id, title, level)>, articleHtml with `<section data-sec>` wrappers, link rewriting to `data-x="entry|note|anchor|supp|ext"`), `extractNotes(html): Map<String,String>`; JVM tests on synthetic fixture + real fixtures if present.
- [x] T3 Room DB (entries, reading_state, section_progress, history, contents_index) + `EntryRepository.load(slug, force)`; `SepClient` with UA "PhilosophyReader/1.0 (personal reader)".
- [x] T4 Reader web app: port mockup CSS tokens/themes/typography, section rail, footer, block indexing, resume anchor, section-read detection, MathJax 3; bridge protocol.
- [x] T5 ReaderScreen: WebView host, auto-hiding top bar, Aa settings sheet (font, size, line height, para spacing, margins/width, alignment+hyphenation, theme, custom colours), sections drawer with read state + reading time, progress, resume.

### Milestone 2 — Sheets & discovery
- [x] T6 Footnote sheet (notes.html cached), internal-anchor scroll with "Back" chip, entry preview sheet, supplements pushed reader, external → browser.
- [x] T7 Search (+recent), Browse A–Z (contents ≤ weekly), What's new (RSS), Random, History, Home continue-reading with mini rails.

### Milestone 3 — Highlights & notes
- [x] T8 `anchor-core.js` (pure: `describe`, `locate`) with `node --test`; DOM wrap/unwrap; selection bar (colours, Note, Look up, Concept, Copy, Copy with citation); highlight edit sheet; entry note; Detached list.
- [x] T9 Notebook: Highlights / Notes / Concepts tabs, filters (entry, colour, folder, concept), full-text search.

### Milestone 4 — Bookmarks & folders
- [x] T10 Folder tree (nested, multi-membership, Unfiled), create/rename/move/reorder/delete (delete never deletes items), entry + section bookmarks with note, stats (count, read, revised dot), Make offline (rate-limited worker). DAO tests on emulator.

### Milestone 5 — Lookup
- [x] T11 Lookup sheet: SEP tab (exact title pinned), Dictionary (Wiktionary + attribution), Explain (Claude SSE, cached per slug+block+term), Save as concept from each tab; Settings API key + model id.

### Milestone 6 — Concepts
- [x] T12 Concept picker (fuzzy + new), concept list/detail, items (passage/definition/explanation), jump-to-passage, concepts in folders.

### Milestone 7 — Revisions, backup, export
- [x] T13 Daily RSS revision check (on open + worker), revised badges, revalidate on open via `DCTERMS.modified`, re-anchor report.
- [x] T14 Backup JSON export/import (replace w/ confirm), auto-backup to SAF folder (keep N), Markdown export zip; Settings cache size + clear; citation (quarter archive URL).

### Milestone 8 — TTS, focus, polish
- [x] T15 TTS foreground service from current position with paragraph highlight, pause/resume/stop notification; focus mode; About.
- [x] T16 Device matrix: Pixel 8 (1080×2400@420), small (720×1280@320), large font 1.3, landscape, tablet (1600×2560@320 → rail), API 30 image; offline mode; fix every issue found.

## Verification protocol
- JVM: `./gradlew :app:testDebugUnitTest`; JS: `node --test app/src/main/assets/reader/test/`.
- Device: `./gradlew :app:connectedDebugAndroidTest` (DAO tests), `installDebug`, drive with `adb shell input`, inspect with `uiautomator dump` and `tools/cdp.mjs` (WebView DevTools over `adb forward`), screenshots via `adb exec-out screencap -p`.
