# Ms Files

An offline Android file manager. Package `com.rokib3101.msfiles`, version 1.8.0.
Kotlin, Jetpack Compose, Material 3. Android 8.0 (API 26) and newer, targets API 36.

**Status:** the file-handling and encryption logic (`core/`) is covered by 28 tests that passed.
The 1.4 app code has **not yet been compiled or run**.

## New: Home, side menu and Settings in the style of Google Files
- Home: search bar with a menu button, recent files, Categories with their sizes, Collections (Starred, Locked folder), All storage
- Side menu: Clean (with total saved), Recycle bin (with size), Settings, Help & feedback
- Settings: Language, Search (clear / pause history, Smart Search), Clean (hidden suggestions), Browse, Other settings
- Smart Search also looks inside text files up to 2 MB, on the device only
- Clean page lists suggestions (large files, duplicates, empty folders, old files, folder sizes) that can be hidden
- These screens have not been compiled; the new tests are in CoreTest

## New in 1.4
- Undo for move, rename and recycle-bin deletes; folder tabs; Copy to / Move to
- Extract .tar, .tar.gz and .tgz; sort a folder's loose files into type folders (with preview and undo)
- Category shortcuts, recent searches, grid search results, Go to folder, start folder
- Folder colors, per-folder sorting, wallpaper colors, optional Home sections
- Video subtitles (.srt/.vtt with the same name), reading bookmarks, APK package details,
  extension-change warning, WhatsApp media sizes

Category lists show up to 500 files.

## Not included
Password-protected ZIP, 7z, RAR, biometric unlock, split-screen dual pane, Wi-Fi transfer, FTP/SMB, cloud
storage and automation. The network features would require internet permission.

## New in 1.3
- Quick folders on Home, and "Add folder to home screen"
- Invert selection, search by date, compact list, thumbnail size and on/off
- Image and video dimensions and SHA-256 in Details
- Extract a ZIP into a folder you choose (it still creates a new folder there)
- Videos resume where you stopped
- Copy, delete and ZIP jobs continue in the background with a notification and Cancel button

## New in 1.2
- **Locked folder:** AES-256-GCM encryption with a password; locks when you leave the app; no screenshots.
  Images and text open in memory (up to 20 MB). Other files must be restored first.
- **Free up space:** empty folders, and files older than 180 or 365 days.
- **Folder sizes:** see which folders use the most space.
- **Images:** make a PDF from several pictures, or a smaller JPEG copy (camera and location details are dropped).

### About the locked folder
- A forgotten password cannot be recovered. There is no reset.
- Anyone with storage access can copy or delete `.MsFilesVault`, and can try guessing the password offline.
  Use a long password. They cannot read the files without it.
- File sizes (approximately) and the number of files are not hidden.
- Deleting the original cannot guarantee that no trace remains on the phone's flash storage.
- The folder survives uninstalling the app. Keep a separate backup of anything important.
- This encryption has not had an independent security review.

## Installing over an older version
Debug APKs built on GitHub are signed with a new key each time, so Android may refuse to update.
If it does, uninstall the old app first. Your files are not affected; app settings and favorites are reset.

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
- [ ] Everything you tried in 1.0: browse, copy, move, rename, compress, extract, open, share
- [ ] Delete to the recycle bin, restore, empty the bin (also on an SD card)
- [ ] Find duplicates, select one copy, delete, then restore it
- [ ] Play audio, leave the app, use the notification controls, then swipe the app away
- [ ] Reading mode with an Arabic text file and a PDF; close it and use "Continue reading"
- [ ] Rename several files and check the preview matches the result
- [ ] Switch the phone language to Arabic and Bengali; try AMOLED black

- [ ] Locked folder: create it, move **copies** of files in, leave the app, unlock, view and restore them
- [ ] Try a wrong password; reinstall the app and unlock the folder again
- [ ] Free up space, Folder sizes, Make PDF and Make smaller copy (try a rotated camera photo)

- [ ] Start a large copy, leave the app, lock the screen; check the notification, Cancel, and the result
- [ ] Quick folders, home-screen shortcut, compact list, date search, Extract to another folder, video resume

- [ ] Undo after moving, renaming and deleting; tabs; Copy to / Move to
- [ ] Sort a **copy** of your Downloads folder, then undo
- [ ] Extract a .tar.gz; play a video with a subtitle file; bookmark a page

## How to use
- Long-press a file to select it. Reading mode and batch rename are in the selection menu.
- Delete offers the recycle bin by default; tick "Delete permanently" to skip it.
- Recycle bin and Duplicate files are on the Home screen.
- In search and recent results, long-press to open the file's folder.

## Limits
- Keep the app open during duplicate scans. Some phones may still stop background copies to save battery.
- The recycle bin works where the app can create a folder at the top of the storage. Elsewhere the file is
  kept and you are told; nothing is deleted permanently without your choice.
- Items in the bin still use space until it is emptied.
- Reading mode shows your own files; no Quran or other religious text is included. For PDFs it turns pages
  right to left. Text files must be UTF-8 or UTF-16.
- USB drives appear only if the phone makes them readable as storage.
- `Android/data` and `Android/obb` are blocked by Android.

## Publishing on Google Play
- Declare both foreground service types (data sync and media playback) in Play Console.
- "All files access" needs the Permissions Declaration Form in Play Console and Google's approval.
  File management is a permitted use. Describe the file manager function clearly in the store listing.
- Sign a release build with your own key, and keep that key safe.
- Publish `PRIVACY.md` at a public URL after adding your contact email.
- Ask fluent readers to review the Bengali and Arabic text in `res/values-bn` and `res/values-ar`.

## Layout
    app/src/main/java/com/rokib3101/msfiles/
      core/   file operations, ZIP, search, sorting (no Android code)
      data/   settings, storage volumes, sharing, running operations
      ui/     screens and viewers
