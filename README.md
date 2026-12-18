# LSTN

An Android audiobook player for listening to your own files. No account required.

[Download LSTN 1.5 for Android 8 or newer](https://github.com/b14nks/LSTN/releases/tag/v1.5)

## Listening

In **Library**, tap **+** to add a book. Select one DRM-free audiobook or multiple tracks from the same book. LSTN sorts tracks by filename, copies them into private storage and remembers your place. Keep the originals. Removing a book deletes its private copy, bookmarks and history.

- Tap a book to open the player. Use the outer arrows to change chapters, skip 20 seconds in either direction or tap the chapter name to browse chapters. For books with multiple chapters, the slider starts in **Chapter** mode. Tap **Chapter** or **Book** beside the chapter name to switch the seek range. Remaining times account for playback speed.
- Open **Audio** to set speed from 0.5× to 3× or boost quiet recordings by up to 12 dB on supported devices.
- Use **Sleep** for a preset, custom minutes or the end of the current chapter. The ring around the moon tracks the countdown.
- Tap **Bookmark** once to save a position. Tap **Edit note** in the confirmation or use the pencil beside a saved bookmark later. Open **Contents** for chapters, bookmarks and listening history.
- Tap **Library** to browse while listening. The mini-player lets you play, pause, seek or bookmark. Tap its title to return to the full player. Playback also continues in the background.

## Listening tools

- **Audio → Smart rewind** goes back 2 seconds after a 5-second pause, 5 seconds after 30 seconds, 10 seconds after 5 minutes and 15 seconds after an hour. Explicit seeks cancel rewind for the next start.
- **Audio → Skip silence** detects quiet stretches of at least 1.4 seconds in local audio, leaving space around speech and chapters. It uses extra battery and depends on device codecs. It never uses the microphone.
- Tap **Undo** within six seconds of a jump, seek or 20-second skip to return to your previous position.
- **Sleep** offers a 15-second fade and an optional shake gesture on devices with an accelerometer. Shake twice within 30 seconds before or after the timer stops playback to start another 10 minutes. Motion detection with the screen off depends on the device.
- **Edit note → Category** labels bookmarks as Favorite, Quote, Note or Revisit. Filter them under **Contents → Bookmarks**.
- **⋯ → Listening statistics** shows playback time for books in your library, the current finished count and a comparison of the last seven days with the previous seven. Tap a day to see its listening time. Streaks and author totals use the local records still available. Under **Settings → Privacy**, you can pause history and statistics independently. Resetting time preserves positions and history.

## Optional views

Both options start off. Open **⋯ → Settings** to enable either one.

- **Library → Continue Listening** adds up to eight unfinished books to the full library when there is room. Tap one to resume.
- **Playback → Distraction-free mode** lets you tap the player cover to open a dimmed player with larger controls. Press Back to leave it. Long-press the cover in the regular player for book details.

## Finding books

Tap the magnifying glass in **Library** to search titles and authors on your device. Combine words from title, author, series, narrator or chapters in any order. Tap **×** to return to the full list.

Tap **All books** beside the library heading to filter by **Not started**, **In progress** or **Finished**. Tap **⋯** on a book and select its listening status to change its status without moving your listening position or clearing bookmarks and history. Starting playback again switches the book to In progress. Reaching the end marks it Finished.

Tap the current sort order beside the filter to open **Sort & filter**. Choose **Recently played**, **Recently added**, title (A–Z or Z–A), author, listening progress or duration. The default is title A–Z. LSTN remembers the filter and sort order and applies both to search results.

Recently played uses playback starts, not opening a book or skipping. For older imports, LSTN uses the latest play still in the book's history and estimates the import date from the first private audio file. Books without a known date sort last.

Use **Sort & filter → Switch to grid** for a cover grid. Choose two or three columns and adjust cover fit in **Settings → Appearance**. With at least 20 books sorted by title or author, drag the scroll handle to jump by letter. **Group by** lists series, authors or narrators with counts. Select a group or tap × to clear it. Enter missing series and narrator names in **Edit book details**.

## Widgets and connections

Add **Now playing** or **Recent books** from Android’s widget picker. Widgets display titles on the home screen. Tap a title to open the book. Now playing also controls playback and 20-second skips.

**⋯ → Settings → Connections → Android Auto** is off by default. Enable it to share titles and authors with Android Auto and allow browse, play and search controls. Reconnect the car after enabling. Android Auto may restrict apps installed outside Google Play.

**⋯ → Settings → Connections → Audiobookshelf** accepts an HTTPS server URL and API key or access token. Credentials stay in memory until you disconnect or Android recreates the activity. Browse a library and select a book to download its audio into private storage. Downloads need permission on your server and enough free space. Playback is offline.

Select the downloaded item on the same server to send or receive progress and bookmarks. Sending updates the server position and finished flag and sends new bookmark notes. Receiving applies available server progress and imports new bookmarks. Existing bookmarks in the same second are kept. Categories stay local. Transfers run only on request.

## Audiobook folder

Tap the folder icon in **Library** and select a folder in Android. LSTN requests read access to that folder and its subfolders. Scanning checks for audio and a usable duration. Review the relative paths and durations, select files, then choose separate books or combine tracks in the order shown. Importing creates private copies and requires enough device storage. A cloud document provider may download files during a scan.

Tap the circular arrows in **Library** or pull down at the top of the library to check for new audio. Scans run only on request. LSTN remembers the selected folder when the provider allows it and uses local fingerprints of document IDs to skip files imported since version 1.1. Older imports or files moved to another provider can appear again. Open **⋯ → Settings → Library** to manage access. **Forget folder** releases saved access and keeps imported books and listening progress.

## Optional [KRNL](https://github.com/b14nks/KRNL) theme sync

Open **⋯ → Settings → Appearance → Theme** to change themes. In-app menus, editors and confirmation dialogs follow the active theme. The Android file picker uses its system appearance.

LSTN starts in Device mode with Paper in light mode and Monochrome in dark mode. Choose **Themes → Device** to restore these defaults. A manual preset stays selected when the device switches modes.

Select **Themes → Follow KRNL**, then enable **Settings → Connections & data → LSTN → Sync theme** in KRNL 1.24.2 or newer in the same Android profile. Until the first sync, LSTN uses the device theme. If sharing pauses, it keeps the last preset. Choosing Device or any manual theme disables the receiver. Only preset names are shared, with no network access or listening data involved.

## Storage and privacy

LSTN sends no analytics, performs no automatic web lookups and disables Android cloud backup. System audio controls receive playback position and duration but no book title. A cloud-backed document provider may access its own network.

Tap a chapter, bookmark or history row to jump. History holds the last 100 starts and pre-jump positions per book. Speed persists. Boost resets when the playback service exits. Chapters come from track boundaries, MP4 chpl, QuickTime chapter tracks and basic ID3 CHAP frames. Add manual markers for unrecognized files. Codec and boost support depend on Android and the device.

Tap **⋯ → Edit book details** beside a book to update title, author, series and narrator or choose a cover from your device. Saving a cover replaces only the private artwork. Open Library search appears when title, author or cover is missing. Review the editable query before sending. A selected result fills blanks only. Search sends the query and cover downloads send a cover ID. The provider also sees your IP.

## Build on Windows

Run `./build.ps1` in PowerShell. The script expects the following folders under `../.tools` or a directory supplied with `-Tools`.

- `jdk17*/bin` with JDK 17
- `android-15` with Android SDK Build Tools 35, including aapt, d8, zipalign and apksigner
- `android-35/android.jar` from Android SDK Platform 35

Use `./build.ps1 -VerifyOnly` to run the engine tests and check the unsigned APK. A full build generates a local debug key and a Windows user-encrypted password file on first use. Keep both files private. Your own builds require the same signing key for updates. Published APKs retain the original debug signing certificate for update compatibility.
