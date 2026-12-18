# LSTN

An Android audiobook player for listening to your own files. No account required.

[Download LSTN 1.2.2 for Android 8 or newer](https://github.com/b14nks/LSTN/releases/tag/v1.2.2)

## Listening

In **Library**, tap **Add book**. Select one DRM-free audiobook or multiple tracks from the same book. LSTN sorts tracks by filename, copies them into private storage and remembers your place. Keep the originals. Removing a book deletes its private copy, bookmarks and history.

- Tap a book to open the player. Skip 20 seconds in either direction or tap the chapter name to browse chapters.
- Open **Audio** to set speed from 0.5× to 3× or boost quiet recordings by up to 12 dB on supported devices.
- Use **Sleep** for a fixed duration or the end of the current chapter.
- Tap **Bookmark** to save a position. Open **Contents** for chapters, bookmarks and listening history.
- Tap **Library** to browse while listening. The mini-player lets you play, pause, seek or bookmark. Tap its title to return to the full player. Playback also continues in the background.

## Finding books

Tap the magnifying glass in **Library** to search titles and authors on your device. Combine parts of a title and author in any order. Tap **×** to return to the full list.

Tap **All books** beside the library heading to filter by **Not started**, **In progress** or **Finished**. Tap **⋯ → Status** on a book to change its status without moving your listening position or clearing bookmarks and history. Starting playback again switches the book to In progress. Reaching the end marks it Finished.

The sort icon beside Search opens **Sort & filter**. Choose **Recently played**, **Recently added**, title (A–Z or Z–A), author, listening progress or duration. The default is title A–Z. LSTN remembers the filter and sort order and applies both to search results.

Recently played uses playback starts, not opening a book or skipping. For older imports, LSTN uses the latest play still in the book's history and estimates the import date from the first private audio file. Books without a known date sort last.

## Audiobook folder

Open **Library → Folder** and select a folder in Android. LSTN requests read access to that folder and its subfolders. Scanning checks for audio and a usable duration. Review the relative paths and durations, select files, then choose separate books or combine tracks in the order shown. Importing creates private copies and requires enough device storage. A cloud document provider may download files during a scan.

Tap **Library → Rescan** to check for new audio. Scans run only on request. LSTN remembers the selected folder when the provider allows it and uses local fingerprints of document IDs to skip files imported since version 1.1. Older imports or files moved to another provider can appear again. Tap the folder icon beside **Rescan** to manage access. **Forget folder** releases saved access and keeps imported books and listening progress.

## Optional [KRNL](https://github.com/b14nks/KRNL) theme sync

Open the top-right **⋯** menu to change themes. In-app menus, editors and confirmation dialogs follow the active theme. The Android file picker uses its system appearance.

LSTN starts in Device mode with Paper in light mode and Monochrome in dark mode. Choose **Themes → Device** to restore these defaults. A manual preset stays selected when the device switches modes.

Select **Themes → Follow KRNL**, then enable **Settings → Connections & data → LSTN → Sync theme** in KRNL 1.24.2 or newer in the same Android profile. Until the first sync, LSTN uses the device theme. If sharing pauses, it keeps the last preset. Choosing Device or any manual theme disables the receiver. Only preset names are shared, with no network access or listening data involved.

## Storage and privacy

LSTN has no analytics or automatic web lookups and disables Android cloud backup. System audio controls receive playback position and duration but no book title. A cloud-backed document provider may access its own network.

Tap a chapter, bookmark or history row to jump. History holds the last 100 starts and pre-jump positions per book. Speed persists. Boost resets when the playback service exits. Chapters come from track boundaries, MP4 chpl, QuickTime chapter tracks and basic ID3 CHAP frames. Add manual markers for unrecognized files. Codec and boost support depend on Android and the device.

Tap **⋯** beside a book in the library to edit its details. Open Library search appears when title, author or cover is missing. Review the editable query before sending. A selected result fills blanks only. Search sends the query and cover downloads send a cover ID. The provider also sees your IP.

## Build on Windows

Run `./build.ps1` in PowerShell. The script expects the following folders under `../.tools` or a directory supplied with `-Tools`.

- `jdk17*/bin` with JDK 17
- `android-15` with Android SDK Build Tools 35, including aapt, d8, zipalign and apksigner
- `android-35/android.jar` from Android SDK Platform 35

Use `./build.ps1 -VerifyOnly` to run the engine tests and check the unsigned APK. A full build generates a local debug key and a Windows user-encrypted password file on first use. Keep both files private. Your own builds require the same signing key for updates. Published APKs retain the original debug signing certificate for update compatibility.
