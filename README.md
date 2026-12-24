# Ms Files

An offline Android file manager. Package `com.rokib3101.msfiles`, version 1.0.0.
Kotlin, Jetpack Compose, Material 3. Android 8.0 (API 26) and newer, targets API 36.

**Status:** the file-handling logic (`core/`) is covered by 13 tests that passed.
The Android app itself has **not yet been compiled or run**. The first build may report errors.

## Build it

### Android Studio
1. Install a recent Android Studio.
2. Unzip, then choose **Open** and pick the `MsFiles` folder.
3. Wait for Gradle sync (it downloads libraries, so internet is needed).
4. Connect your phone with USB debugging on, then press **Run**.
   For an APK file: **Build > Build App Bundle(s) / APK(s) > Build APK(s)**.

### GitHub (no Android Studio needed)
1. Create a repository and upload the contents of the `MsFiles` folder, including the hidden `.github` folder.
2. Open the **Actions** tab and wait for **Build APK** to finish.
3. Download **MsFiles-debug-apk** from the finished run and install it on your phone.

If a build fails, copy the error text and send it back so it can be fixed.

## Test on your phone first, with copies of files
Deleting is permanent in this version. Try these with unimportant copies:

- [ ] Grant access, then browse internal storage (and SD card / USB if you have one)
- [ ] Create, rename, copy, move, delete
- [ ] Paste a file where the same name exists: try Keep both, Replace, Skip
- [ ] Cancel a large copy
- [ ] Compress a folder, then extract it
- [ ] Open an image, video, audio file, PDF and text file (Bengali and Arabic)
- [ ] Share a file to another app, and share from another app into Ms Files
- [ ] Switch the phone language to Bengali, and try dark theme

## How to use
- Long-press a file to select it.
- In search and recent results, long-press to open the file's folder.
- In Large files, long-press to select, then delete.

## Limits in version 1.0
- Keep the app open during long copies; Android may stop it in the background.
- USB drives appear only if the phone makes them readable as storage.
- `Android/data` and `Android/obb` are blocked by Android.
- APK files can be browsed and shared, but the app does not request permission to install them.
- No undo, recycle bin, duplicate finder, background audio, batch rename or locked folder yet.
- Password-protected ZIP files are not supported.

## Publishing on Google Play
- "All files access" needs the Permissions Declaration Form in Play Console and Google's approval.
  File management is a permitted use. Describe the file manager function clearly in the store listing.
- Sign a release build with your own key, and keep that key safe.
- Publish `PRIVACY.md` at a public URL after adding your contact email.
- Ask a fluent reader to review the Bengali text in `res/values-bn/strings.xml`.

## Layout
    app/src/main/java/com/rokib3101/msfiles/
      core/   file operations, ZIP, search, sorting (no Android code)
      data/   settings, storage volumes, sharing, running operations
      ui/     screens and viewers
