# SAF disk I/O — Review Index

Self-contained entry point for independent review sessions: revisions, submodule pin, dependencies, changed-file map, entry points, and verified vs historical claims. No defect verdicts.

## 1. Repositories, Revisions & Submodule (verified on disk)

| Repo | Remote | Branch | HEAD | Merge-base | Tree |
|---|---|---|---|---|---|
| `.` (`libretorrent`) | `git@gitlab.com:proninyaroslav/libretorrent.git` | `saf-disk-io` | `8f358a8bf319d4f7f50acb5bb40367c9c1314786` | `origin/master` `223f12af030bab070182ab4d833699890838ede2` (`Version 4.2.1`) | clean (except this index) |
| `<libtorrent4j-repo>` | `git@github.com:proninyaroslav/libtorrent4j.git` | `disk_interface` | `60ef662765f91412f7cbe949614ef94217be590a` | `master` `da7d2403f06a0939bc2c51a88e67a6c4a85512ef` (`version 2.1.0-39 (#312)`) | untracked `swig/SAF_DISK_IO_NOTES.md` |

- Naming note: the request wrote `proninyaroslav/libtorrent`; the app repository is `proninyaroslav/libretorrent`.
- `<libtorrent4j-repo>` also has `fix-android-min-api-24` at `da7d2403f06a0939bc2c51a88e67a6c4a85512ef` (`master`).
- Submodule `<libtorrent4j-repo>/swig/deps/libtorrent` (`https://github.com/arvidn/libtorrent.git`, per `<libtorrent4j-repo>/.gitmodules`): checked out clean at `24a3adf35d3e689bde700371337aad61b160bafa` (`v2.0.11-674-g24a3adf35`, `Bumping libdatachannel to latest and format issue fix`).
- `<libtorrent4j-repo>/swig/bin` does not exist on disk.

### Commits above merge-base

| Repo | Commit | Subject |
|---|---|---|
| `.` | `19116fc7634109f935c9835cf132ac9ab64ce45c` | `WIP: SAF disk-interface support` (18 files, +840/−18) |
| `.` | `5f7af6f3b9c8cf4f05591b3bcdcf3ef75087f005` | `Document the SAF disk I/O implementation plan` |
| `.` | `8f358a8bf319d4f7f50acb5bb40367c9c1314786` | `Merge branch 'master' into saf-disk-io` (`5f7af6f3`, `223f12af`) |
| `<libtorrent4j-repo>` | `9f914cf10cb1a30e438781cfb0fd611a702aade0` | `Initial dist_interface implementation` |
| `<libtorrent4j-repo>` | `81737029856b32898689ab21298d375fe0d90abb` | `Temporary enable ci` |
| `<libtorrent4j-repo>` | `5da6aea298c52aee23ed3b0ae7216e3262610f27` | `Fix build` |
| `<libtorrent4j-repo>` | `898ab5dcd36668e4b8a9121db740f6ff8af10777` | `Fix android build` |
| `<libtorrent4j-repo>` | `a4eedd896743b0f8c006435835b613a8be69c4b8` | `Replace manual JNI to SWIG; add tests` (drops `DiskIoFileProvider.java`) |
| `<libtorrent4j-repo>` | `60ef662765f91412f7cbe949614ef94217be590a` | `Fix test` (`SafDiskIoTest.java`, `saf_disk_io.cpp`) |

## 2. Dependencies & Build Configuration (verified on HEAD)

| Item | `libretorrent` (`8f358a8b`) | `libtorrent4j` (`60ef662`) |
|---|---|---|
| Artifact group / version | `libtorrent4j = "2.1.0-38"`, `libtorrent4jSaf = "2.1.0-39-disk-interface-SNAPSHOT"` (`gradle/libs.versions.toml:23,26`) | `group = "org.libtorrent4j"`, `version = "2.1.0-39"` (`<libtorrent4j-repo>/build.gradle.kts:15-16`) |
| Snapshot toggle | Gradle property `libretorrent.useSafDiskIoSnapshot` (default `false`): adds `mavenLocal()` (`settings.gradle:23-25`), adds `src/safDiskIo/java` (`app/build.gradle:67-76`), swaps `libtorrent4j` + `libtorrent4j-android-arm64` to `libtorrent4jSaf`; `arm`/`x86`/`x86_64` remain on `libtorrent4j` (`app/build.gradle:222-237`) | No snapshot property; `signing {}` block declared unconditionally (`<libtorrent4j-repo>/build.gradle.kts:11,234`) |
| SDK / toolchain | `minSdkVersion 24`, `targetSdkVersion 36`, `compileSdkVersion 36`, Java 17, core library desugaring (`app/build.gradle:28-30,130-132`) | Java 8 (`build.gradle.kts:20-21`); NDK `r29`, Boost `1.90.0`, OpenSSL `3.5.5`, Android API level `28` (`<libtorrent4j-repo>/swig/android-build/Dockerfile:10-13,44,52,60`, introduced in `c4334c9` on `master`) |
| Native build files | N/A | `<libtorrent4j-repo>/swig/CMakeLists.txt:16-24` adds `saf_disk_io.hpp`/`.cpp`; `<libtorrent4j-repo>/swig/Jamfile:53-56` adds `saf_disk_io.cpp` |
| Version change in merge | `19116fc7` had `libtorrent4j = "2.1.0-39"`; merge `8f358a8b` adopted `2.1.0-38` from `223f12af` while keeping `libtorrent4jSaf = "2.1.0-39-disk-interface-SNAPSHOT"` | Unchanged (`2.1.0-39`) |

## 3. Changed-File Map

### `libretorrent`: `origin/master...HEAD` (22 files, +1017/−26)

Prefixes: `$M` = `app/src/main/java/org/proninyaroslav/libretorrent`, `$S` = `app/src/safDiskIo/java/org/proninyaroslav/libretorrent`, `$T` = `app/src/androidTest/java/org/proninyaroslav/libretorrent`.

| File | Δ | Key symbols / role |
|---|---|---|
| `settings.gradle` | +7/−0 | Conditional `mavenLocal()` |
| `gradle/libs.versions.toml` | +8/−0 | `libtorrent4jSaf`, 5 `libtorrent4j-saf*` |
| `app/build.gradle` | +41/−5 | `useSafDiskIoSnapshot`, `src/safDiskIo/java`, dep branch |
| `$M/core/exception/MismatchedStorageBackendException.java` | +40/−0 | Unchecked save-path/backend mismatch |
| `$M/core/exception/UnsupportedTorrentVersionException.java` | +43/−0 | Unchecked v2/hybrid under SAF |
| `$M/core/system/SafDiskIoInstaller.java` | +41/−0 | `install(SessionParams, SafFileSystem)` |
| `$M/core/system/SafDiskIoSupport.java` | +68/−0 | Reflective `tryInstall()` |
| `$M/core/system/SafFileSystem.java` | +15/−0 | `appContext()`, `invalidateCache(String)` |
| `$S/core/system/SafDiskIoFileProvider.java` | +229/−0 | `extends disk_io_file_provider` (5 overrides + path helpers) |
| `$S/core/system/SafDiskIoInstallerImpl.java` | +36/−0 | Calls `set_saf_disk_io_constructor` |
| `$M/core/model/TorrentEngine.java` | +2/−1 | Passes `appContext` to `TorrentSessionImpl` |
| `$M/core/model/data/metainfo/TorrentMetaInfo.java` | +7/−0 | `hasV2` field + `Parcelable` byte |
| `$M/core/model/session/TorrentSessionImpl.java` | +81/−8 | `appContext`, `safDiskIoActive`, `start()`, `verifySafDiskIoCompatibility()`, both `download()` |
| `$M/core/settings/SessionSettings.java` | +11/−0 | `saveTorrentsIn` + copy ctor |
| `$M/core/settings/SettingsRepositoryImpl.java` | +1/−0 | Sets `settings.saveTorrentsIn` |
| `$M/ui/filemanager/FileManagerFragment.java` | +72/−9 | `SHOW_SAF_PICKER = false`, `OpenDocumentTree`, `shouldUseSystemPicker`, `onSystemDirChosen` |
| `$T/core/model/session/I2pSettingsTest.java` | +7/−1 | `TorrentSessionImpl` ctor arg |
| `$T/core/model/session/TorrentSessionMagnetTest.java` | +2/−1 | `TorrentSessionImpl` ctor arg |
| `$T/core/model/session/TorrentSessionTrackerTest.java` | +2/−1 | `TorrentSessionImpl` ctor arg |
| `.agents/plans/libtorrent4j-saf-disk-io-implementation.md` | +163/−0 | Plan |
| `notes/libtorrent4j-saf-disk-io/PR_DRAFT.md` | +123/−0 | Upstream PR draft |
| `notes/libtorrent4j-saf-disk-io/README.md` | +18/−0 | Pointer note (still names `DiskIoFileProvider.java`) |

### `libtorrent4j`: `master...HEAD` (19 files, +2057/−7)

Prefix: `$J` = `<libtorrent4j-repo>/src/main/java/org/libtorrent4j/swig`.

| File | Δ | Key symbols / role |
|---|---|---|
| `<libtorrent4j-repo>/swig/saf_disk_io_listener.hpp` | +55/−0 | `struct disk_io_file_provider` (5 virtuals) |
| `<libtorrent4j-repo>/swig/saf_disk_io.hpp` | +187/−0 | `saf_job_queue`, `saf_disk_io`, `torrent_entry`, `saf_disk_io_constructor` |
| `<libtorrent4j-repo>/swig/saf_disk_io.cpp` | +484/−0 | `lt::disk_interface` + `lt::buffer_allocator_interface`; `m_pool(1)` |
| `<libtorrent4j-repo>/swig/libtorrent.i` | +10/−0 | `#include`s, `%feature("director")`, early `%include` |
| `<libtorrent4j-repo>/swig/libtorrent/session_params.i` | +8/−0 | `%extend set_saf_disk_io_constructor` |
| `<libtorrent4j-repo>/swig/libtorrent.hpp` | +18/−0 | `test_open_native_fd`, `test_close_native_fd` |
| `<libtorrent4j-repo>/swig/CMakeLists.txt` | +4/−2 | Registers `saf_disk_io.{hpp,cpp}` |
| `<libtorrent4j-repo>/swig/Jamfile` | +1/−0 | Registers `saf_disk_io.cpp` |
| `<libtorrent4j-repo>/.github/workflows/{android,linux,macos,windows}.yml` | +1/−0 each | `disk_interface` push trigger |
| `<libtorrent4j-repo>/src/test/java/org/libtorrent4j/SafDiskIoTest.java` | +202/−0 | `testDownloadThroughCustomDiskIo`, `PlainFileDiskIoProvider` |
| `$J/disk_io_file_provider.java` | +92/−0 | Generated SWIG director proxy |
| `$J/session_params.java` | +4/−0 | Generated `set_saf_disk_io_constructor` |
| `$J/libtorrent.java` | +8/−0 | Generated `test_{open,close}_native_fd` |
| `$J/libtorrent_jni.java` | +32/−0 | Generated JNI + 5 director callbacks |
| `<libtorrent4j-repo>/swig/libtorrent_jni.h` | +19/−0 | Generated `SwigDirector_disk_io_file_provider` |
| `<libtorrent4j-repo>/swig/libtorrent_jni.cpp` | +929/−5 | Generated JNI/director glue (not read in full) |
| `<libtorrent4j-repo>/swig/SAF_DISK_IO_NOTES.md` | untracked (241 lines) | Author's working notes |

## 4. Entry Points & Contracts

Uses `$M`/`$S`/`$J` prefixes from §3.

| Flow | Chain & symbols | Locations |
|---|---|---|
| Backend init | `TorrentSessionImpl.start()` → `Utils.isSafPath()` → `SafDiskIoSupport.tryInstall()` → `Class.forName("...SafDiskIoInstallerImpl")` → `SafDiskIoInstallerImpl.install()` → `set_saf_disk_io_constructor(new SafDiskIoFileProvider(safFs))` | `$M/core/model/session/TorrentSessionImpl.java:999,1016-1024`; `$M/core/utils/Utils.java:705`; `$M/core/system/SafDiskIoSupport.java:42,47-67`; `$S/core/system/SafDiskIoInstallerImpl.java:33-35`; `<libtorrent4j-repo>/swig/libtorrent/session_params.i:52-55`; `<libtorrent4j-repo>/swig/saf_disk_io.cpp:478` |
| Provider lifetime contract | Comments state raw non-owning `provider*` must outlive the session (incl. `write_session_params` restart); `install()` passes `new SafDiskIoFileProvider(safFs)` inline without a Java field | `<libtorrent4j-repo>/swig/libtorrent/session_params.i:49-51`; `<libtorrent4j-repo>/swig/saf_disk_io.hpp:171-173,185`; `$S/core/system/SafDiskIoInstallerImpl.java:34` |
| Director callbacks | `open_file`/`release_file`/`delete_file`/`rename_file`/`move_storage` | `<libtorrent4j-repo>/swig/saf_disk_io_listener.hpp:26,32,36,43,52` ↔ `$S/core/system/SafDiskIoFileProvider.java:71,86,91,107,133` |
| `SafFileSystem` hooks | `appContext`, `invalidateCache`, `FakePath.{deserialize,isFakePath}`, `getFileUri`, `delete`, `openFD`, `getParentDirUri` | `$M/core/system/SafFileSystem.java:85,96,123,149,193,219,289,293,351,361,370,486` |
| Native `disk_interface` | `saf_job_queue`, ctor `m_pool(1)`, `new_torrent`, `remove_torrent`, `release_all`, `fd_for`, `async_{read,write,hash,hash2,move_storage,release_files,delete_files,check_files,rename_file,stop_torrent,set_file_priority,clear_piece}`, `update_stats_counters`, `get_status`, `abort`/`submit_jobs`/`settings_updated` | `<libtorrent4j-repo>/swig/saf_disk_io.cpp:56-87,104-109,132,150,164,178,212,237,267,298,312,350,362,379,392,414,427,441,450,452,474-476` |
| Compatibility guard | `verifySafDiskIoCompatibility()` called in `download(add_torrent_params, ...)` & `download(TorrentInfo, ...)`; `isSafDiskIoActive()` is on `TorrentSessionImpl` only (not `TorrentSession`) | `$M/core/model/session/TorrentSessionImpl.java:203,1770,1814,1817,1867,1884`; `$M/core/model/session/TorrentSession.java` |
| Other add/path sites | `TorrentEngine.{addTorrent,setDownloadPath}`, `TorrentSessionImpl.restoreMagnet`, `TorrentDownloadImpl.setDownloadPath` (`th.moveStorage`), `AddTorrentFragment` catch (`TorrentAlreadyExistsException` only) | `$M/core/model/TorrentEngine.java:348,352,622`; `TorrentSessionImpl.java:1786`; `$M/core/model/session/TorrentDownloadImpl.java:1214-1230`; `$M/ui/addtorrent/AddTorrentFragment.java:288-289` (none call `verifySafDiskIoCompatibility`) |
| UI picker gate | `SHOW_SAF_PICKER = false`, `openDocument{,Tree}Launcher`, `shouldUseSystemPicker`, `onSystem{File,Dir}Chosen`, `returnSystemPickerResult` | `$M/ui/filemanager/FileManagerFragment.java:115-116,128,143,147,450,459,468,481,496` |
| JVM test | `testDownloadThroughCustomDiskIo()`, `TorrentBuilder.V1_ONLY`, `TORRENT_RESUMED`, `set_saf_disk_io_constructor`, `PlainFileDiskIoProvider` (`test_{open,close}_native_fd`) | `<libtorrent4j-repo>/src/test/java/org/libtorrent4j/SafDiskIoTest.java:47,68,84,92,125,170,177,182` |

## 5. Confirmed Facts vs Historical / Unverified

**Confirmed on HEADs (`8f358a8b` / `60ef662`)**:
- All revisions, merge-base, submodule pin, dependency versions, file deltas, and line pointers in §§1–4.
- `saf_disk_io.cpp:109` sets `m_pool(1)`.
- `swig/libtorrent.hpp:378-386` defines `test_open_native_fd`/`test_close_native_fd`, exposed via `$J/libtorrent.java:491-497`.
- No `TorrentMetaInfo`/`hasV2` Parcelable test exists in `app/src/test` or `app/src/androidTest` (`TorrentInfo.hasV2()` is called only in `TorrentSessionMagnetTest.java:95-107`).
- `MismatchedStorageBackendException` and `UnsupportedTorrentVersionException` appear only in their definitions and `TorrentSessionImpl.java`.
- Issue-ref mismatch: `notes/libtorrent4j-saf-disk-io/PR_DRAFT.md:29` cites `proninyaroslav/libretorrent#88, #89`; the transcript cites `aldenml/libtorrent4j#88, #89`.
- `notes/libtorrent4j-saf-disk-io/README.md` still names deleted `DiskIoFileProvider.java` (removed in `a4eedd8`).
- Plan items absent on HEADs `8f358a8b` / `60ef662`: `setDownloadPath()`/`addTorrent()` guards, `AddTorrentFragment`/`AddTorrentViewModel` handling, `hasV2` Parcelable unit test, and `<libtorrent4j-repo>/build.gradle.kts` version bump (plan: `.agents/plans/libtorrent4j-saf-disk-io-implementation.md`).
- **No builds or tests were run for this index.**

**Historical / unverified (not re-run on current HEADs)**:

| Claim | Primary source | Caveat |
|---|---|---|
| CI `x86_64-b2` failed at `SafDiskIoTest.waitUntilFinished:161`; `arm-b2` built without tests | `notes/libtorrent4j-saf-disk-io/{fail,success}.log` (`2026-07-15T18:08:53Z`, submodule `24a3adf35`) | No checked-out SHA in logs; **assumption**: timestamps sit after `a4eedd8` (`18:08:34Z`) and before `60ef662` (`19:04:11Z`) |
| `SafDiskIoTest` passed 4× locally (Linux, `m_pool(1)`, temporary non-static boost/libstdc++ CMake flags reverted) | Transcript (`18:50Z–18:54Z`), `SAF_DISK_IO_NOTES.md`, `PR_DRAFT.md:65-67,119` | Not re-run on `60ef662` here |
| 4-thread pool hash failures (`PIECE_FINISHED [chk: failed]` before `FILE_ASYNC_WRITE_COMPLETE`) | Transcript (`18:47Z`), `SAF_DISK_IO_NOTES.md`, `PR_DRAFT.md:65-75` | Observation only; `boost::asio::post()` ordering is stated as a hypothesis |
| Hybrid v1+v2 torrent caused SIGSEGV in `piece_picker::completed_hash_job` via unimplemented `async_hash2` | Transcript (`18:44Z–18:54Z`), `SAF_DISK_IO_NOTES.md`, `PR_DRAFT.md:79-85` | Not reproduced here |
| `libretorrent` compiled (`base`/`play` debug, androidTest, unit tests) | Transcript (`20:29Z–20:31Z`) | Predates merge `8f358a8b` (`2026-12-27`) |
| On-device Android testing with a real `DocumentsProvider` and local snapshot | Plan (`L3-4,39-47`), transcript | Not performed |

## 6. Primary Sources

- `.agents/plans/libtorrent4j-saf-disk-io-implementation.md`
- `notes/libtorrent4j-saf-disk-io/{PR_DRAFT.md,README.md,fail.log,success.log}`
- `<libtorrent4j-repo>/swig/SAF_DISK_IO_NOTES.md` (untracked)
- Transcript: `libretorrent-saf-agent-transcript.md` (external session attachment, not tracked in VCS)
