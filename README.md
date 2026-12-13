# File Randomizer Mobile

A native Android app that renames files in a user-selected folder to random 8-character names while preserving file extensions.

## Features
- Pick a folder using Android's Storage Access Framework.
- Preview proposed filenames before changing anything.
- Generate unique 8-character alphanumeric names.
- Preserve extensions, e.g. `holiday.jpg` → `a8K2mP9x.jpg`.
- Stage renames to reduce filename collisions.
- Operates on files directly inside the selected folder. Subfolders are not traversed.
- Custom leaf-and-shuffle app icon.

## Build
Open the project in Android Studio (JDK 17, Android SDK 35), sync Gradle, and run the `app` configuration.

GitHub Actions builds a debug APK on pushes and pull requests. Download `FileRandomizerMobile-debug-apk` from the workflow run's **Artifacts** section.

## Storage and privacy
The app uses Android's Storage Access Framework. It only accesses the folder explicitly selected by the user and does not request broad storage permissions. File contents are not changed.

Some document providers may reject rename requests. The app reports failures where possible; always keep a backup of important files.
