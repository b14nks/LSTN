# LSTN

An Android audiobook player for listening to your own files. No account required.

[Download LSTN 1.7 for Android 8 or newer](https://github.com/b14nks/LSTN/releases/tag/v1.7)

## New in 1.7

**Rewind after pause** defaults to five seconds. This applies when you resume after a pause from the player, media controls, timer, loss of audio focus or an output disconnect. It stops at the beginning of the book. Seeking explicitly, including choosing a recovery point, uses the position you chose. Select **Settings / Playback / Rewind after pause** for fixed, Smart rewind or off. Audio overrides can be stored for an individual book.

### Listening

- In **Sleep**, choose a chapter to stop after. The time estimates assume continuous playback at your current speed. Enable **Finish chapter after timer** to let a timed session run to the next chapter boundary.
- **Contents / History / Find my place** offers the most recent session start, pause, pre-jump and book-switch positions. Preview up to eight seconds before jumping. These entries follow your history and private listening preferences.
- **Audio / Pitch, speech and repeat** has independent pitch, a speech equalizer, five editable speed presets and A-B repeat. Set A, listen for at least a second and set B. Clear repeat to continue. A chapter timer takes precedence over repeat. Audio effect support varies by device.
- Optional playback settings pause on headset disconnect or after inactivity and resume on headphone connection while the player service is running. Some Bluetooth receivers report as headphones. Android can pause on speaker fallback independently.
- Use the search icon in Settings to find a section. **Appearance** includes the dark-theme black background, cover width, playing indicator, series progress, scrub labels, marker shapes and transitions. Shortcuts and gesture settings are under **Gestures and shortcuts**.

### Managing audio

- Scan a folder and choose **Review suggested books**. LSTN groups numbered tracks and disc folders. Tap a proposed book to inspect it, split it or skip it. Embedded artwork takes priority over nearby cover, folder, front, albumart and artwork images in JPEG, PNG or WebP format. The original manual import options remain available. Scan on launch is optional.
- Use **Archive or relink** from a book menu. Archiving removes the private audio after confirmation. Keep your original tracks. Reconnect them from **Library / More / Archive** using the saved folder or the document picker. Track boundaries and total duration must match. Verify the selected recording before replacing an existing copy.
- Pin favorites in the book menu. **Sort & filter** has random unstarted picks and smart collections for author, series, duration, remaining time, status, favorites and missing details.
- **Listening statistics** includes a calendar, date ranges, narrator and series rankings, records, monthly goals and CSV export. Completion dates, longest sessions and estimated time saved at faster speeds start in 1.7. Earlier daily records can be incomplete.

### Privacy and backup

- Move a book into a named private collection in its menu. Open **Library / More / Private collections** to access it. These books are hidden from the normal library, search, widgets and car catalog. They are included in full backups. Hiding is not encryption.
- **Settings / Privacy / App lock** requires device authentication when returning to LSTN. Android 11 and later offer strong biometrics or a device credential. Earlier versions use device credentials. Background playback and external controls remain available. The optional network log keeps the last 50 service names and request times.
- **Settings / Backup and restore** supports settings-only export and automatic daily backups in a selected folder. Android schedules the exact time. Choose retention of 3, 5 or 10 copies. LSTN verifies the new file before rotating older scheduled files. A blank password saves readable files. For encrypted scheduled backups, the password is protected locally with Android Keystore. Keep your own copy of the password for restore.
- Backup files exclude audio, covers, app lock, service credentials and folder permissions. Choose a local document provider for offline storage.

## Features introduced in 1.6

### Playback

- In **Audio**, choose **Customize this book** before adjusting speed, boost, smart rewind, silence skipping or either skip interval (1 to 99 seconds). **Use defaults** returns to shared settings. Boost is remembered, so check your device volume before playing.
- Tap the percentage and remaining time to switch to an estimated finish time at the current speed. Pauses and skipped silence can change the estimate.
- Under **Settings / Gestures and shortcuts**, choose the four player shortcuts. The original actions stay available in **More / Player tools**. **Lock seeking** prevents jumps, skips and scrubbing until you unlock or switch books.
- Optional cover gestures use a double-tap on the left or right third to skip, or the middle to play or pause. With fine seeking enabled, drag upward while scrubbing to reduce sensitivity.
- Under **Settings / Sleep**, enable the resume prompt and choose a rewind interval (1 to 120 minutes). After a timer expires, choose where it stopped, where it started, the last chapter start or the rewind interval. Dismiss to keep the saved position. Recovery is off by default.

### Library

- Use the book menu to queue a book. **More / Up next** lets you play, move or remove entries. Finished books leave the queue. Optional autoplay advances on natural completion only when no sleep timer is active.
- Add a series name and decimal number such as 1.5 under **Edit book details**. Group by series for numeric order. Up next suggests the next numbered, unfinished book in the series.
- Long-press a book to select several and change status, author, narrator, series or collections together. Find collections in **Sort & filter**. A collection disappears when empty.
- **Cover artwork** offers the saved cover, a local image via the details editor, a theme-generated design or a fresh extraction from the audio. Extracting embedded artwork replaces the saved image.
- Enable the compact list in Appearance. Under **Settings / Library**, check storage per book and enable swipes under Gestures and shortcuts. Swipe right on a book to play, left for its menu or up on the mini-player title to expand.
- Manual imports warn about matching document IDs or file sizes. Equal sizes alone do not prove a duplicate. You can continue or disable warnings in Library settings.

### Bookmarks and privacy

- **More / Bookmarks** searches titles, categories and notes across books. Rename categories, choose theme colors, or export all notes as Markdown or plain text. Optional previews pause playback and play up to eight seconds of the track without moving your saved position.
- **Settings / Privacy** offers private listening for the current service session. It suspends history, statistics and sleep recovery records. Progress and recent sorting still update. Lock screen titles are hidden by default.
- Offline-only mode blocks Open Library and Audiobookshelf requests in LSTN. The Android picker and cloud document providers can still use the network.
- **Local backup and restore** writes settings and book records including notes and listening history. A blank password creates a readable file. A password encrypts it with AES-256-GCM and a salted PBKDF2-HMAC-SHA256 key (600,000 iterations). Keep the password separately. Backups are limited to 16 MiB.
- Keep your original audio and cover files. Restore matches existing books by duration and track layout plus identity, source or original filename. Reimport audio first on a new device. Review matches before replacing records and preferences. Ambiguous and missing matches are skipped. Folder grants, Android Auto permission, notification visibility and server credentials stay outside the backup.

## Listening

In **Library**, tap **+** to add a book. Select one DRM-free audiobook or multiple tracks from the same book. LSTN sorts tracks by filename, copies them into private storage and remembers your place. Keep the originals. Removing a book deletes its private copy, bookmarks and history.

- Tap a book to open the player. Use the outer arrows to change chapters, skip in either direction (20 seconds by default) or tap the chapter name to browse chapters. For books with multiple chapters, the slider starts in **Chapter** mode. Tap **Chapter** or **Book** beside the chapter name to switch the seek range. Remaining times account for playback speed.
- Open **Audio** to set speed from 0.5× to 3× or boost quiet recordings by up to 12 dB on supported devices.
- Use **Sleep** for a preset, custom minutes or the end of the current chapter. The ring around the moon tracks the countdown.
- Tap **Bookmark** once to save a position. Tap **Edit note** in the confirmation or use the pencil beside a saved bookmark later. Open **Contents** for chapters, bookmarks and listening history.
- Tap **Library** to browse while listening. The mini-player lets you play, pause, seek or bookmark. Tap its title to return to the full player. Playback also continues in the background.

## Listening tools

- **Smart rewind** goes back 2 seconds after a 5-second pause, 5 seconds after 30 seconds, 10 seconds after 5 minutes and 15 seconds after an hour. Explicit seeks cancel rewind for the next start.
- **Audio → Skip silence** detects quiet stretches of at least 1.4 seconds in local audio, leaving space around speech and chapters. It uses extra battery and depends on device codecs. It never uses the microphone.
- Tap **Undo** within six seconds of a jump, seek or skip to return to your previous position.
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

Add **Now playing** or **Recent books** from Android’s widget picker. Widgets display titles on the home screen. Tap a title to open the book. Now playing also controls playback and the configured skips.

**⋯ → Settings → Connections → Android Auto** is off by default. Enable it to share titles and authors with Android Auto and allow browse, play and search controls. Reconnect the car after enabling. Android Auto may restrict apps installed outside Google Play.

**⋯ → Settings → Connections → Audiobookshelf** accepts an HTTPS server URL and API key or access token. Credentials stay in memory until you disconnect or Android recreates the activity. Browse a library and select a book to download its audio into private storage. Downloads need permission on your server and enough free space. Playback is offline.

Select the downloaded item on the same server to send or receive progress and bookmarks. Sending updates the server position and finished flag and sends new bookmark notes. Receiving applies available server progress and imports new bookmarks. Existing bookmarks in the same second are kept. Categories stay local. Transfers run only on request.

## Audiobook folder

Tap the folder icon in **Library** and select a folder in Android. LSTN requests read access to that folder and its subfolders. Scanning checks for audio and a usable duration. Review the relative paths and durations, select files, then choose separate books or combine tracks in the order shown. Importing creates private copies and requires enough device storage. A cloud document provider may download files during a scan.

Tap the circular arrows in **Library** or pull down at the top of the library to check for new audio. Scans run on request or on launch if enabled. LSTN remembers the selected folder when the provider allows it and uses local fingerprints of document IDs to skip files imported since version 1.1. Older imports or files moved to another provider can appear again. Open **⋯ → Settings → Library** to manage access. **Forget folder** releases saved access and keeps imported books and listening progress.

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
