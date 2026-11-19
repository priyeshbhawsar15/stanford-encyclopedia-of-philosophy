# SEP Reader — Design

Date: 2026-11-16
Status: Draft for approval

## 1. Intent

A personal Android app for reading the Stanford Encyclopedia of Philosophy (SEP)
and building a private catalogue of philosophical concepts while reading.

The owner will spend most of their time **reading long SEP entries end to end**.
The biggest obstacle to understanding is **unfamiliar terminology** that today
forces them to leave the article (Google, another tab). Secondary goal: keep
**bookmarks, notes, highlights and concept pages** so the reading turns into a
lasting personal catalogue for their own learning.

It is a **reader**, not a website wrapper: the app fetches SEP entries, strips
the site chrome, and renders the article text in its own reading view.

## 2. Goals, non-goals, anti-goals

**Goals**
- A reading view comfortable for multi-hour sessions on long entries
  (often 15k+ words), fully customisable typography.
- Never lose your place: per-entry resume, per-section progress.
- Look up any term without leaving the page (SEP, dictionary, AI-in-context).
- Capture while reading: highlights, notes, bookmarks, concept pages — in one gesture.
- Organise bookmarks in nested folders.
- All user data on-device, with backup/restore so nothing is lost.

**Non-goals (for now)**
- iOS. Android only, installed on the owner's own phone.
- Public distribution (Play Store). Personal use only — see §4.
- Accounts, cloud sync, sharing, collaboration.
- Citation-manager features beyond "copy citation".
- Flashcards / spaced repetition (possible later).
- Rich concept graph (concept-to-concept links, concept summaries) — later.

**Anti-goals (would make it a failure even if it works)**
- Feels like a website in a frame (SEP's layout, nav bars, jumping off-page for footnotes).
- Losing annotations when SEP revises an entry, or when the phone is lost.
- Redistributing SEP content (bundling entries in the APK, serving them from a server).
- Breaking reading flow: lookups, footnotes and cross-links must not navigate away
  from the current position unless the user chooses to.

## 3. Constraints

### 3.1 Legal (from SEP Terms of Use, https://plato.stanford.edu/info.html)
- Users may read, download, copy and store entries on devices they own → on-device
  caching of entries is fine.
- No redistribution beyond private correspondence; no commercial use.
  → Content is **fetched live by the device from plato.stanford.edu** and cached
  locally only. Never bundled, never proxied.
- Non-entry pages (TOC, about pages, etc.) may not be stored/reproduced except fair use
  → fetch them live for display (e.g. contents list), cache only derived metadata
  (entry slug + title list) needed for search/browse.
- Friends-of-SEP PDFs are a paid benefit → never generate/replicate PDFs.
- Don't use SEP/Stanford branding as the app identity. Working name: **"Philosophy
  Reader"**, with an "Unofficial — not affiliated with SEP/Stanford" line in About.
- robots.txt asks `crawl-delay: 5`. The app must **not bulk-crawl**. Fetches are
  user-initiated (open entry, search, lookup). Background work (revision checks,
  "make offline" for a folder) is rate-limited to ≥5 s between requests.

### 3.2 Platform
- **Native Android app in Kotlin** (owner's decision, 2026-11-16; replaces the
  earlier React Native plan). Android only. Developed on Linux; built with
  Gradle and installed on the owner's phone via USB/ADB.
- Owner provides their own Anthropic API key for the AI "Explain" feature.
- Visual reference: `mockups/reader-mockup.html` (approved). Its colour tokens,
  themes (Light, Sepia, Dark, AMOLED), typography and layouts are the target look.

### 3.3 SEP site facts (verified 2026-11-16)
- Entry URL: `https://plato.stanford.edu/entries/<slug>/`
- Entry HTML structure: `#aueditable` contains `h1` (title), `#pubinfo`
  ("First published …; substantive revision …"), `#preamble`, `#toc`, `#main-text`
  (sections are `h2/h3/h4` with stable `id`s), `#bibliography`, `#academic-tools`,
  `#other-internet-resources`, `#related-entries`.
- Metadata in `<meta>`: `citation_title`, `citation_author` (multiple),
  `citation_publication_date`, `DCTERMS.issued`, `DCTERMS.modified`.
- Footnotes live on a separate page `entries/<slug>/notes.html`, anchors
  `#note-N` (`<div id="note-N">`). Entries may also have supplement pages
  (e.g. `supplement1.html`, `catalog.html`) linked relatively.
- Cross-entry links are relative: `../<other-slug>/`.
- Math uses **MathJax 2** (`MathJax.js?config=TeX-MML-AM_CHTML`) with TeX delimiters.
  Entries don't set `X-Frame-Options`/CSP.
- Search: `GET /search/searcher.py?query=<q>` → HTML; results in
  `.result_listing` with `.result_title`, `.result_snippet`, `.result_author`,
  link pattern `/search/r?entry=/entries/<slug>/…`.
- New/revised feed: `GET /rss/sep.xml` (RSS 2.0; item title, link, description
  begins "[Revised entry by … on <date>. Changes to: …]", `pubDate`).
- Contents list: `GET /contents.html` (all entry titles + slugs).
- Random: `GET /cgi-bin/encyclopedia/random` → 302 to an entry.
- Fixed quarterly editions: `https://plato.stanford.edu/archives/<win|spr|sum|fall><YYYY>/entries/<slug>/`.

## 4. Approaches considered (reader rendering)

| | Approach | Trade-offs |
|---|---|---|
| **A (chosen)** | Own reader page inside an Android WebView: app fetches entry HTML, extracts the article, injects into a bundled reader HTML/CSS/JS; rest of app is native Kotlin/Compose. | + MathJax works as-is; + native browser text selection across paragraphs; + precise highlight anchoring with standard web-annotation techniques; + full typography control. − Two worlds (reader JS ↔ Kotlin) bridged by a typed message channel. |
| B | Parse HTML into native Compose text. | Text selection and highlighting across paragraphs is hard; math and complex tables would need rebuilding. |
| C | Show the SEP website in a WebView and overlay features. | Site layout fights user typography; highlights break when SEP changes markup; it's the "wrapper" the owner explicitly doesn't want. |

Owner chose **A** (confirmed that typography is fully customisable with it).

## 5. Feature specification

### 5.1 Reading view
- Renders: title, authors, pub/revision line, preamble, main text, then collapsible
  Bibliography, Related Entries; Academic Tools and Other Internet Resources shown
  as plain link lists (or omitted — builder's call).
- **Typography settings (global, live-applied, scroll position preserved):**
  font family (bundled: a serif such as Literata or Source Serif 4, a sans,
  plus system font), size (fine steps), line height, paragraph spacing,
  side margins / max line width, alignment (left / justified with hyphenation).
- **Themes:** light, sepia, dark, true black (OLED), and custom text/background
  colours. Highlight colours adapt per theme.
- **Quick settings panel** reachable from the reader (Aa button).
- **Focus mode:** hides all chrome; tap to reveal.
- **Section navigation:** drawer listing the entry's sections (h2/h3/h4), each with
  read state and estimated reading time; tap to jump.
- **Progress:** top/bottom progress bar for the entry; a section is marked
  "read" when the reader scrolls past its end (manual toggle too).
- **Resume:** reopening an entry restores the exact position (anchor to nearest
  block + offset, not raw pixels, so it survives typography changes).
- **Footnotes:** tapping a footnote marker opens a bottom sheet with the note text
  (fetched from `notes.html`, cached with the entry). No navigation.
- **Bibliography references / internal anchors:** open in a sheet or scroll with a
  "back to where I was" chip.
- **Links to other SEP entries:** open a preview sheet (title + opening paragraph)
  with "Open entry"; opening pushes a new reader screen onto the stack (back returns
  to exact position).
- **External links:** open in the system browser.
- **Supplement pages** (same-entry `.html` links): open in a pushed reader screen.
- **Math:** MathJax 2 bundled in the app (not loaded from SEP — robots disallows
  `/MathJax/` and offline must work).
- **Listen (TTS):** read the entry aloud using Android TTS, starting from the
  current position, highlighting the current paragraph; pause/resume; continues
  with screen off is nice-to-have (builder's call on feasibility in v1).

### 5.2 Selection actions
Selecting text in the reader shows a custom action bar:
**Highlight (colour) · Note · Look up · Save as concept · Copy · Copy with citation.**

### 5.3 Term lookup (the key comprehension feature)
Triggered by *Look up* on a selection (or long-press on a single word).
A bottom sheet over the text with three tabs:

1. **SEP** (default tab): runs SEP search for the term; shows top results with
   title + snippet. Exact title match (from cached contents list) is pinned first
   with its opening paragraph. Tap → entry preview sheet → "Open entry".
2. **Dictionary:** Wiktionary definition via the Wikimedia REST API
   (`https://en.wiktionary.org/api/rest_v1/page/definition/<term>`). Show
   attribution (CC BY-SA). Cached.
3. **Explain ✦:** runs only when tapped. Sends to Claude: the term, the
   surrounding paragraph (plus the section heading and entry title), and asks for
   a plain-language explanation of what the term means **in this passage**, a
   one-line general definition, and 1–3 SEP entries worth reading next (as slugs
   if known). Streams the answer into the sheet.
   - Model: `claude-opus-5-5`; `output_config.effort: "low"` (short, chat-like
     answer — builder may tune); adaptive thinking default; streaming;
     server-side refusal fallback enabled (`fallbacks: "default"` with beta
     `server-side-fallback-2026-07-01`). Model id configurable in Settings.
   - Use the official Anthropic Java SDK (`com.anthropic:anthropic-java`) from
     Kotlin. If it proves unsuitable on Android, call
     `POST https://api.anthropic.com/v1/messages` directly with OkHttp
     (streaming via SSE) — builder verifies.
   - API key entered once in Settings, stored encrypted with an Android
     Keystore-backed key.
     If no key: tab shows "Add your API key in Settings".
   - Responses cached per (entry slug, paragraph anchor, term) → repeat lookups
     are free and offline.
   - Only the term + one paragraph + headings are sent; never the whole entry.
- Every tab has **Save as concept** (see 5.5).

### 5.4 Highlights & notes
- Highlights in ≥4 colours; optional note on any highlight.
- Free-standing note on a passage (note without colour) and an entry-level note.
- **Anchoring:** store each annotation with (a) a text-quote selector (exact text
  + ~32 chars prefix/suffix), (b) a text-position selector within its section,
  (c) section id, and (d) the entry's `DCTERMS.modified` date at time of
  annotation. Re-anchor on load by quote first, then position, (W3C Web
  Annotation model, as used by Hypothesis).
- **Orphans:** if an annotation can't be re-anchored after a revision, it is kept
  and listed under "Detached" on the entry, with the original quoted text and a
  link to the archived edition it was made on.
- **Notebook screen:** all highlights and notes across all entries, filterable
  by entry, colour, folder, concept; full-text search over notes and highlighted text.

### 5.5 Concepts (light version)
- A concept = name + optional short summary + a list of pinned items:
  highlights/passages (with entry + section back-links), saved dictionary
  definitions, saved AI explanations.
- Created from any selection or lookup tab via *Save as concept*; picker
  offers existing concepts (fuzzy search) or "New concept".
- Concepts list screen + concept detail screen. Tapping a passage jumps to it in
  the entry.
- Concepts can be placed in bookmark folders (5.6).
- Later (not v1): concept-to-concept links, related-concept suggestions.

### 5.6 Bookmarks & folders
- Bookmark an **entry** or a **section** of an entry. Section bookmarks show
  nested under their entry.
- **Nested folders**, unlimited depth. Create, rename, move, reorder, delete.
  Deleting a folder never deletes bookmarks (they become Unfiled if in no other folder).
- An item (entry bookmark or concept) **can be in multiple folders** (folders
  are collections, not locations).
- **Unfiled** inbox for one-tap bookmarks.
- Optional short note per bookmark ("why I saved this").
- Folder row shows: item count, how many entries read, revised-since-saved badge.
- Sketch:
  ```
  Bookmarks                         [+ Folder]
  ▾ 📁 Ethics 101                    5 · 2 read
     ▾ 📁 Week 3
         Kant's Moral Philosophy      ● revised
           └ §5 The Categorical Imperative
         Consequentialism
     ▸ 📁 Week 4
  ▸ 📁 Thesis research               12 · 4 read
  ▸ 📥 Unfiled                        3
  ```
- Folder action "Make available offline" downloads all entries in it,
  rate-limited (≥5 s apart).

### 5.7 Discovery
- **Search** SEP (same endpoint as lookup tab 1), with recent searches.
- **Browse** all entries A–Z (from `contents.html`, refreshed at most weekly).
- **What's new:** parsed RSS feed (new + revised entries).
- **Random entry.**
- **History:** every entry opened, with timestamp and progress — a trail.
- **Continue reading:** home screen shows in-progress entries.

### 5.8 Revisions
- On app open (online, at most once per day), fetch RSS; for any cached or
  annotated entry listed as revised, mark it "revised" (badge in library,
  folders, entry header) and show the RSS "Changes to: …" note.
- Opening a revised entry fetches the new version, re-anchors annotations,
  reports detached ones.
- Entries not in the RSS window are re-validated when opened (compare
  `DCTERMS.modified`).

### 5.9 Citation
- "Copy citation" on entry/section/selection, in SEP's recommended format
  (https://plato.stanford.edu/cite.html), using the archived edition URL for the
  current quarter. Plain text only.

### 5.10 Data, backup, export
- All data in on-device SQLite.
- **Backup:** export a single JSON file (all user data, no SEP content) via the
  Android share/save sheet; **restore** from such a file (replace, with confirmation).
- **Auto-backup:** optional; writes the backup file daily to a user-picked folder
  (Android Storage Access Framework), keeping the last N copies. Lets the owner
  point it at a Google Drive / Syncthing folder.
- **Markdown export:** notes, highlights and concepts as Markdown files
  (one per entry and one per concept, with YAML frontmatter: title, slug, url,
  authors, tags/folders), zipped or written to a picked folder.
- Settings: typography, theme, API key, model id, auto-backup, cache size + clear cache.

## 6. Architecture (decided parts)

- **Kotlin, native Android**, single-activity app. UI in **Jetpack Compose**
  (Material 3 components with a custom theme built from the mockup's tokens),
  Navigation Compose, ViewModels + Kotlin coroutines/Flow.
- **Navigation:** bottom tabs *Home (continue reading, what's new) · Search ·
  Library (bookmarks & folders) · Notebook (highlights/notes/concepts)*; Settings
  reachable from Home. Reader is a full-screen destination (no tab bar).
- **Reader:** an Android `WebView` loading a **bundled reader web app**
  (HTML/CSS/JS in app assets, served via `androidx.webkit.WebViewAssetLoader`).
  Kotlin sends it the cleaned article HTML + settings + annotations; it posts
  back events (selection, scroll position, section progress, footnote tap, link
  tap, highlight tap). Typed JSON message protocol over `androidx.webkit`
  `WebMessageListener` (or `addJavascriptInterface`), defined once and mirrored
  on both sides. The selection action bar and bottom sheets are native Compose
  overlays driven by these events.
- **Content pipeline:** fetch entry HTML (+ `notes.html` lazily) with OkHttp →
  parse with **Jsoup**: extract `#aueditable` parts and metadata → sanitise
  (strip scripts, site nav, inline handlers; rewrite links into app routes) →
  store cleaned HTML + metadata in the database cache → hand to reader.
- **Storage:** **Room** (SQLite) for all user data and cache; **DataStore** for
  settings; API key encrypted with an Android Keystore key.
- **Background work:** **WorkManager** for daily revision checks, auto-backup,
  and folder "make offline" downloads (≥5 s between SEP requests).
- **Read-aloud:** Android `TextToSpeech`, with a foreground media service so it
  continues with the screen off.
- Dependency injection, minSdk and exact library versions are the builder's call.
- **No backend server.** All network calls go device → plato.stanford.edu /
  en.wiktionary.org / api.anthropic.com.

Rough data model (builder refines):
`entries(slug, title, authors, issued, modified, cached_html, notes_html, fetched_at, revised_flag)`,
`reading_state(slug, anchor, offset, percent, updated_at)`,
`section_progress(slug, section_id, read_at)`,
`annotations(id, slug, section_id, quote, prefix, suffix, pos_start, pos_end, color, note, entry_modified, status)`,
`entry_notes(slug, body)`,
`folders(id, parent_id, name, sort)`,
`bookmarks(id, slug, section_id?, note, created_at)`,
`folder_items(folder_id, item_type[bookmark|concept], item_id, sort)`,
`concepts(id, name, summary)`, `concept_items(concept_id, type, ref, payload)`,
`lookups_cache(key, source, payload, created_at)`, `history(slug, opened_at)`,
`contents_index(slug, title)`.

## 7. Build order (suggested milestones)

1. Content pipeline + reader view with typography/themes, MathJax, resume, section drawer.
2. Footnotes/links sheets, discovery (search, browse, random, what's new), history.
3. Highlights, notes, anchoring, Notebook.
4. Bookmarks with nested folders.
5. Lookup sheet: SEP + Wiktionary, then Explain (Claude).
6. Concepts (light).
7. Revisions handling, backup/restore/auto-backup, Markdown export.
8. TTS, focus mode, polish.

## 8. Left to the builder
- Exact libraries (state management, ORM, bottom sheets, fonts), project layout.
- Reader web app bundling approach.
- Visual design of screens (owner will review mockups before UI is finalised).
- Whether Academic Tools / Other Internet Resources sections are shown.
- TTS background-playback feasibility for v1.
- Testing strategy (unit tests for extraction/anchoring are expected; extraction
  tested against a few saved entries with notes, supplements and math).
