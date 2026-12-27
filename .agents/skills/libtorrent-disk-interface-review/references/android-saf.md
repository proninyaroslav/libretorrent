# Android SAF Semantics & LibreTorrent Integration

Inspect `FileManagerFragment.java`, `SafFileSystem.java`, `SafFsModule.java`, `SafDiskIoFileProvider.java`, `TorrentSessionImpl.java`, `TorrentDownloadImpl.java`, `TorrentEngine.java`, `AddTorrentFragment.java`, `AddTorrentViewModel.java`, and `StorageSettingsFragment.java`.

## 1. URI Permissions & Persistable Grants

- **`OpenDocumentTree` vs `OpenDocument`**: verify `takePersistableUriPermission` requests `FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_WRITE_URI_PERMISSION` for save directories (`onSystemDirChosen`) and handles `SecurityException` or providers that do not support persistable grants.
- **Persistence & revocation**: verify behavior after app restart / device reboot when a previously granted tree URI is revoked, unmounted (SD card removed), or points to a deleted folder.
- **Provider capability**: `ContentResolver.openFileDescriptor(uri, "rw")` yields a seekable POSIX fd on local `ExternalStorageProvider`, but cloud/virtual `DocumentsProvider` implementations may return non-seekable pipes or reject `"rw"` / random `pread`/`pwrite`. Check failure behavior.

## 2. File Descriptor Lifecycle

- Trace fd creation (`SafFileSystem.openFD` → `ParcelFileDescriptor.detachFd()`) through `SafDiskIoFileProvider.open_file()` into `saf_disk_io::fd_for()` and closing via `release_file()` / `::close()`.
- Verify there is **no double-close** and **no fd leak** when:
  - `open_file` returns a valid fd but native code encounters an error or concurrent open;
  - `release_file` is implemented as a no-op vs closing the fd (confirm which side owns `::close(fd)` in every code path!).
- Check open-fd scaling on torrents with hundreds/thousands of files (Android per-process fd soft limit).

## 3. SAF vs POSIX Filesystem Semantics

- **`FakePath` contract**: verify `FileSystemFacade.makeFileSystemPath()` → `new File(path).getAbsolutePath()` (leading `/` prepended) → `FakePath.deserialize()` round-trip, and `FakePath.isFakePath()` checks.
- **`DocumentFile` `LruCache`**: verify cache key consistency and invalidation (`SafFileSystem.invalidateCache`) on `rename_file`, `move_storage`, `delete_file`, and external changes—including nested directory entries and renamed parent folders.
- **Concurrency & creation**: `SafFileSystem.getFileUri(..., create=true)` creates intermediate directories and files via `DocumentFile.createDirectory`/`createFile`. Check concurrent creation races (duplicate `"file (1)"` suffixes on Android SAF!) and case-insensitivity / FAT32/exFAT filename restrictions.
- **Rename & move**:
  - `rename_file`: check whether `newName` can contain subdirectories (`relativePath` vs basename) and how `DocumentFile.renameTo()` behaves when moving across subdirectories.
  - `move_storage`: check what `oldSavePath`/`newSavePath` actually denote in libtorrent (`save_path` directory vs torrent root folder/files!), same-authority `DocumentsContract.moveDocument` vs cross-authority failure, and whether `move_storage` could move the entire user-selected SAF root directory instead of only the torrent's files.

## 4. Mixed Paths, Guards & Session Restore

- **Session-wide backend constraint**: libtorrent selects one `disk_interface` per session at `TorrentSessionImpl.start()` (derived from `SessionSettings.saveTorrentsIn`).
- Check every path where a torrent or save directory enters the engine:
  - interactive add (`.torrent` file and magnet URI),
  - watch-directory auto-add,
  - per-torrent custom save path override,
  - `TorrentDownloadImpl.setDownloadPath()` / `moveStorage`,
  - session restore after app restart (existing `file://` torrents when default `saveTorrentsIn` changes to `content://`, or vice versa),
  - magnet metadata arrival (v2/hybrid detection after metadata download).
- Check UI/UX error surfacing (e.g. `AddTorrentFragment` exception handling, `StorageSettingsFragment` restart-to-apply notice, `SHOW_SAF_PICKER` gating vs `allowSaf=false` pickers like `CreateTorrentFragment`).

## 5. Protecting Non-Torrent Files

- Verify path normalization and traversal guards on `relativePath` (e.g. `..`, leading `/`, empty `relativePath`) before `open_file`, `delete_file`, `rename_file`, and `move_storage`.
- Ensure `delete_file` and `move_storage` can never delete, overwrite, or move the user's SAF tree root or unrelated sibling files/folders in the chosen directory.
