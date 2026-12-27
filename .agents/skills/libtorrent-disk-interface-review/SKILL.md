---
name: libtorrent-disk-interface-review
description: >-
  Project-specific guide for independent engineering review, debugging, and
  verification of LibreTorrent's custom Android SAF disk_interface backend
  across LibreTorrent and libtorrent4j. Use when reviewing, auditing,
  debugging, or testing saf_disk_io, disk_io_file_provider, SafDiskIoFileProvider,
  SafDiskIoSupport, or SAF torrent storage wiring.
---

# LibreTorrent SAF `disk_interface` Review

Project-specific rules and entry points for reviewing and verifying the custom
Android SAF disk I/O backend spanning `libretorrent`, `libtorrent4j`, and the
pinned upstream `libtorrent` submodule.

Do not duplicate generic C++, concurrency, or debugging playbooks; apply them
alongside the project-specific contracts below.

## 1. Session Start: Pin Current Revisions (Mandatory)

Never assume prior SHAs, line numbers, or build outcomes are still current.
Before reading code or writing findings, record exact revisions:

```bash
# In libretorrent repo root
git rev-parse HEAD
git merge-base origin/master HEAD
git status --short --branch

# In the libtorrent4j checkout (<libtorrent4j-repo>)
git -C <libtorrent4j-repo> rev-parse HEAD
git -C <libtorrent4j-repo> merge-base master HEAD
git -C <libtorrent4j-repo> submodule status swig/deps/libtorrent
git -C <libtorrent4j-repo> status --short --branch
```

If `.agents/plans/saf-disk-io-review-index.md` exists, use it only as a
navigation hint—re-verify every cited symbol, version, and behavior against the
live HEADs.

## 2. Architectural Map & Boundaries

```text
LibreTorrent UI (FileManagerFragment: OpenDocumentTree / OpenDocument)
  └─> SettingsRepository / SessionSettings (saveTorrentsIn Uri)
        └─> TorrentSessionImpl (dynamic backend choice at start(), pre-add guards)
              └─> SafDiskIoSupport (reflective loader in main)
                    └─> SafDiskIoInstallerImpl + SafDiskIoFileProvider (src/safDiskIo)
                          ├─> SafFileSystem (FakePath, DocumentFile cache, openFD, delete)
                          └─> SWIG Director: org.libtorrent4j.swig.disk_io_file_provider
                                └─> C++ saf_disk_io (lt::disk_interface + saf_job_queue)
                                      └─> upstream libtorrent (pinned submodule)
```

| Layer | Repository / Path | Responsibility |
|---|---|---|
| App UI & settings | `app/src/main/java/.../ui/filemanager/FileManagerFragment.java`, `core/settings/{SessionSettings,SettingsRepositoryImpl}.java` | SAF tree/file picking, persistable URI grants, `saveTorrentsIn` config |
| Session & guards | `app/src/main/java/.../core/model/{TorrentEngine,session/TorrentSessionImpl,session/TorrentDownloadImpl}.java`, `core/model/data/metainfo/TorrentMetaInfo.java` | Dynamic backend selection at session start, compatibility checks, `moveStorage` |
| Reflective bridge | `app/src/main/java/.../core/system/{SafDiskIoInstaller,SafDiskIoSupport}.java` | Decouples default builds from snapshot-only SWIG director types |
| Java SAF provider | `app/src/safDiskIo/java/.../core/system/{SafDiskIoInstallerImpl,SafDiskIoFileProvider}.java`, `app/src/main/java/.../core/system/SafFileSystem.java` | Translates `savePath`/`relativePath` (`FakePath`) to SAF fds and document ops |
| SWIG & native backend | `<libtorrent4j-repo>/swig/{saf_disk_io_listener.hpp,saf_disk_io.hpp,saf_disk_io.cpp,libtorrent.i,libtorrent/session_params.i,libtorrent.hpp}` | Director interface, `lt::disk_interface` impl, `session_params` constructor hook |
| Build & snapshot wiring | `settings.gradle`, `gradle/libs.versions.toml`, `app/build.gradle`, `<libtorrent4j-repo>/{build.gradle.kts,swig/CMakeLists.txt,swig/Jamfile}` | `libretorrent.useSafDiskIoSnapshot`, ABI jars, NDK/API compatibility |

## 3. Authoritative Contract Sources

Verify API behavior against the **exact pinned submodule** in
`<libtorrent4j-repo>/swig/deps/libtorrent`—never against memory or other
libtorrent versions:

- Interface & types: `include/libtorrent/{disk_interface.hpp,storage_defs.hpp,session_params.hpp,file_storage.hpp,disk_buffer_holder.hpp,error_code.hpp}`
- Reference implementations: `src/{posix_disk_io.cpp,posix_storage.cpp,mmap_disk_io.cpp,disk_job_fence.cpp,part_file.cpp,storage_utils.cpp}`
- SWIG director & JNI glue: `<libtorrent4j-repo>/swig/{libtorrent.i,libtorrent/session_params.i,saf_disk_io_listener.hpp}` (inspect generated `libtorrent_jni.{h,cpp}` only for targeted director lifecycle/typemap checks, not wholesale)
- App SAF contract: `app/src/main/java/org/proninyaroslav/libretorrent/core/system/{SafFileSystem.java,SafFsModule.java,FileSystemFacadeImpl.java}`

## 4. Progressive Disclosure (Load References On Demand)

Load only the reference files needed for the current review scope:

- Native `disk_interface`, threading, I/O semantics, v1/v2/hybrid, resume/recheck, priorities, remove/move/rename: [references/native-contracts.md](./references/native-contracts.md)
- SWIG director ownership/GC lifetime, JNI thread attachment, reflection bridge, ABI/NDK parity: [references/jni-lifecycle.md](./references/jni-lifecycle.md)
- Android SAF grants, fd lifecycle, `FakePath`/cache semantics, mixed paths, non-torrent file safety: [references/android-saf.md](./references/android-saf.md)
- Test isolation (zero external traffic), integrity checks, sanitizers/CheckJNI, reporting gaps: [references/testing.md](./references/testing.md)

## 5. Independent Review Methodology

1. **Verify against exact upstream**: cite the pinned `swig/deps/libtorrent` header/source when claiming a contract violation.
2. **Classify strictly**: label every item as one of:
   - `Confirmed Defect` (proven reachable violation on current HEAD)
   - `Hypothesis` (plausible risk requiring runtime/repro confirmation)
   - `Known Limitation` (explicitly documented/scoped gap, verified still present)
   - `Improvement` (non-bug hardening, maintainability, or API cleanliness)
3. **Zero inherited verdicts**: treat prior notes, plans, PR drafts, and transcripts as leads only; re-verify independently before adopting any claim.
4. **Prove reachability**: trace a concrete call path from app/session entry point to failure site; note any gating flag (`useSafDiskIoSnapshot`, `SHOW_SAF_PICKER`, `m_pool` size).
5. **Read-only by default**: do not modify production code during an independent review unless explicitly authorized.
6. **Verification gate**: never mark an issue fixed without directly verifying the fix under the conditions that trigger it.

## 6. Finding Output Format

Report every finding with all 10 fields:

```markdown
### [ID] Short title
- **Severity**: Critical | High | Medium | Low | Info
- **Confidence**: High | Medium | Low (and class: Confirmed Defect | Hypothesis | Known Limitation | Improvement)
- **Repository & Revision**: `<repo>@<full-sha>`
- **Location**: `<relative/path>:<line[-line]>` (`<symbol>`)
- **Violated Contract**: exact upstream/SWIG/SAF/app invariant + authoritative source path
- **Trigger Scenario**: concrete reachable sequence of calls/events
- **Impact**: crash, silent corruption, fd/memory leak, data loss, ABI failure, etc.
- **Evidence**: direct code/log/test proof from current HEAD
- **Minimal Reproduction / Verification**: smallest isolated test or check (offline/loopback only)
- **Possible Fix Direction**: concise architectural direction (no unsolicited code edits)
```
