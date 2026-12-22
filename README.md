# Books

A minimal, offline EPUB reader for Android that builds its library from a folder on your phone.

## Features

- Library built automatically from an EPUB folder you choose (subfolders included, up to 10 levels deep; hidden files and folders starting with `.` are skipped).
- Library stays in sync: new, changed and deleted files are picked up on start, on resume, when the storage provider reports a change, and about every 15 seconds while the app is visible.
- Grid or list library view, sorted by most recently read, then most recently added.
- "Continue reading" card with progress; per-book "% read" labels.
- Covers, titles and authors read from the EPUB metadata.
- Three reading modes: horizontal pages, vertical pages, and continuous scroll.
- Appearance panel with live preview: 5 page themes, 9 font choices, text size, boldness, line and paragraph spacing, margins, justification and hyphenation.
- Table of contents, a progress slider across the whole book, and in-book link navigation.
- Reading position is saved per book and restored on open.
- "Open with" support for EPUB files from other apps (file managers, etc.).
- Screen stays on while reading; immersive mode hides system bars.
- Light/dark app theme follows the system; predictive back gesture supported.

## How to use

### Add books

1. On first launch, tap **Choose Books folder** and pick the folder where you keep your EPUBs (the picker opens at `Books` in internal storage). Grant access.
2. EPUBs in that folder and its subfolders appear in the library. Adding or removing files there updates the library automatically.
3. To force a check, pull down on the library or open library settings (gear icon) and tap **Rescan now**.
4. To use a different folder, open library settings and tap **Change folder**.
5. Alternatively, open an `.epub` from a file manager with **Books**; it is imported and opened directly.

### Library

- Tap a book to open it.
- Long-press a book to remove it from the library (a confirmation appears). The original file is not deleted. A book whose file is still in the Books folder will be re-added by the next scan; delete the file to remove it for good.
- Toolbar: toggle grid/list view, and open library settings.

### Reading

- Tap the center of the page to show or hide the controls.
- Pages mode (horizontal): tap the left 28% of the screen for the previous page, the right 28% for the next page, or swipe.
- Vertical pages mode: tap the top 25% for previous, the bottom 25% for next, or swipe.
- Scroll mode: scroll continuously; tapping toggles the controls.
- Tap links inside the book to follow them.
- Page turns continue across chapter boundaries.
- With controls visible:
  - Back arrow returns to the library.
  - Contents button opens the table of contents; tap an entry to jump.
  - Text-format button opens the Appearance panel.
  - Bottom bar shows the chapter title, percent read (and page number in page modes); drag the slider to seek anywhere in the book.

### Appearance settings

- Theme: Paper, Sepia, Gray, Dark, Black.
- Reading mode: Pages (horizontal), Pages (vertical), Scroll.
- Font: Publisher (the book's own fonts), Literata, Source Serif, Lora, Inter, Atkinson, Serif, Sans, Mono.
- Text size (12-40), boldness (300-800), line spacing (1.0-2.4), paragraph spacing (0-2), side margins (0-80), top and bottom margins (0-96).
- Justify text and split words across lines (hyphenation) toggles.

The panel is non-modal: the page reflows live as you change settings. Tap the page or press back to close it. Settings apply to all books.

## Permissions

The app declares no Android permissions. Access to your books is granted through the system folder picker (Storage Access Framework): Books keeps a persistable read-only grant for the one folder you choose. If the grant is revoked or the folder is removed, the app returns to the folder picker. Books copies EPUBs into its own private storage so they remain readable, and the app does not request network access.

## Build & install

Requirements:

- JDK 17 or newer
- Android SDK (the project compiles against API 37; minSdk is 31, so Android 12+ devices)

```
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`.

To install on a connected device or running emulator:

```
./gradlew installDebug
```

### Signing

Android only installs an update if it is signed with the same key as the installed app, so builds look for your own key in `~/Developer/tools/signing.properties`:

```properties
storeFile=/home/you/Developer/tools/local.keystore
storePassword=...
keyAlias=eclipse
keyPassword=...
```

The [Eclipse installer](https://itsjaspermilan.com/eclipse) creates this key the first time it runs. To make one by hand, use `keytool -genkeypair -keystore ~/Developer/tools/local.keystore -alias eclipse -keyalg RSA -keysize 4096 -validity 10000`. If the file is missing, Gradle falls back to the standard Android debug key. No key is stored in this repo, and builds are never signed with anyone else's key. Back your key up: if you lose it, you have to uninstall the apps (which wipes their data) before you can update them.

## Project structure

```
app/src/main/
  AndroidManifest.xml            Launcher activity and EPUB "open with" filter
  assets/book.js                 In-page script: pagination, scrolling, tap/swipe handling
  assets/fonts/                  Bundled fonts (Literata, Source Serif, Lora, Inter, Atkinson)
  kotlin/dev/books/
    MainActivity.kt              Folder picker, folder watching, "open with" handling
    data/Epub.kt                 EPUB parsing (metadata, spine, table of contents, cover)
    data/Importer.kt             Copies EPUBs to app storage, extracts metadata and cover
    data/LibrarySync.kt          Scans the chosen folder and syncs the library
    data/Store.kt                Library, reading positions and settings persistence
    data/Page.kt                 Themes, fonts, CSS generation, local page server
    ui/Root.kt                   Library/reader navigation and predictive back
    ui/Library.kt                Library screen, onboarding, library settings
    ui/Reader.kt                 Reader screen (WebView) and controls
    ui/Sheets.kt                 Contents and Appearance panels
    ui/Theme.kt, Icons.kt        App theme and icons
```
