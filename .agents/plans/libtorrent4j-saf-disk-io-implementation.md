# SAF storage mode for LibreTorrent (code-flag-gated, experimental)

**Implemented** on `saf-disk-io` in LibreTorrent commit
`19116fc7634109f935c9835cf132ac9ab64ce45c` (WIP: SAF disk-interface support).
The original plan follows. On-device SAF verification remains unconfirmed.

## Context

The sibling fork `/home/yaroslav/dev/git/libtorrent4j` (branch `disk_interface`,
already committed there) implements a libtorrent `disk_interface` backend
(`saf_disk_io`) that routes all torrent disk I/O through a Java callback
(`org.libtorrent4j.swig.disk_io_file_provider`) instead of opening real
filesystem paths — this is what lets LibreTorrent eventually write torrent
data into an Android SAF tree instead of a plain directory. That work is
functionally proven (an end-to-end JVM test passes) but has real, documented
limitations: the disk-IO worker pool is forced single-threaded to avoid an
unresolved data-corruption race, `async_hash2` is unimplemented and **crashes
the whole process (SIGSEGV) if a BitTorrent v2/hybrid torrent reaches it**,
`async_check_files`/`async_set_file_priority` are stubs, and multi-file
torrents are untested. None of that is in scope to fix here — this plan is
about wiring the app around it safely, gated so it can be turned on for local
testing without shipping it or crashing on ordinary torrents.

**Revised after discussion**: rather than one static flag deciding everything,
only *one* thing stays behind a code-level flag — whether the save-path/
add-torrent-file pickers offer the system document picker at all (this is a
UI-exposure decision, since the native backend is still crash-risky on v2/
hybrid torrents and shouldn't be broadly exposed yet). Which `disk_interface`
a session actually uses is decided **dynamically, at session start**, purely
from the *type* of path the user has configured: if `pref.saveTorrentsIn()`
is a `content://` (SAF) Uri (checked via the already-existing
`Utils.isSafPath()`), the session initializes with `saf_disk_io`; if it's a
plain `file://` path, everything behaves exactly as today. No separate
"enable SAF disk I/O" flag exists — the engine just follows whatever path
type is actually configured, same "changes apply on next session start"
model already used for `posixDiskIo`. The UI flag is the only on-ramp: since
there's currently no way to get a SAF tree Uri into that preference without
the new system picker, flipping the UI flag on and picking a SAF folder is
what makes the dynamic engine check start selecting `saf_disk_io` on the next
restart. When the UI flag is off, nothing changes anywhere — SAF continues to
be used only the way it already is today (reading the added .torrent file
via `ContentResolver`, arbitrary Uri reads through `FileSystemFacade`).

**Hard constraint on this sandbox**: I cannot build the fork's Android native
`.so` here (`docker` is present but permission-denied in this environment;
`swig/bin/` doesn't exist yet — no Android ABI has been built). So this round
delivers all the app-side Java code plus the Gradle plumbing to consume a
locally-published snapshot, but the actual snapshot build + publish, and all
on-device verification (SAF only behaves like SAF on a real
`DocumentsProvider`), has to happen on your end. I'll be explicit in each
milestone about what I can verify (compiles, JVM-testable logic) vs. what
needs you to run the Docker build and test on a device/emulator.

## Milestone 0 — Local snapshot dependency wiring (Gradle only, no app logic)

**Fork side** (you run this, not me — needs Docker access I don't have):
- Bump `version` in `/home/yaroslav/dev/git/libtorrent4j/build.gradle.kts`
  from `"2.1.0-39"` to `"2.1.0-39-disk-interface-SNAPSHOT"` so it can never
  collide with the real Maven Central cache entry.
- Build one Android ABI via the documented Docker path
  (`swig/android-build/build-arm64.sh` or the x86_64 equivalent for an
  emulator), then `./gradlew jar && ./gradlew nativeAndroidArm64Jar`.
- `./gradlew tasks --all | grep sign` to find the per-publication sign tasks,
  then `./gradlew publishToMavenLocal -x signMavenJavaPublication -x signMavenAndroidArm64Publication`
  (adjust to whichever publications you actually built) — the `signing {}`
  block is unconditional and will fail without a GPG key otherwise.

**LibreTorrent side** (I'll do this):
- `settings.gradle`: add `mavenLocal()` to the `dependencyResolutionManagement`
  repositories block, gated behind a Gradle property so it's never consulted
  unless explicitly requested:
  ```groovy
  if (providers.gradleProperty("libretorrent.useSafDiskIoSnapshot").getOrElse("false").toBoolean()) {
      mavenLocal()
  }
  ```
- `gradle/libs.versions.toml`: add a second version entry,
  `libtorrent4j-saf = "2.1.0-39-disk-interface-SNAPSHOT"`.
- `app/build.gradle`: read the same Gradle property once near the top; branch
  the 5 existing `implementation libs.libtorrent4j*` lines (~197-201) between
  the stock coordinates and the snapshot ones when the property is set. Only
  the ABI you actually built locally needs the snapshot artifact — the other
  3 per-ABI jars can stay pinned to `2.1.0-39` (harmless mismatch, since only
  one ABI runs on your dev device at a time); note this caveat in a comment.
- This is a Gradle property (`-Plibretorrent.useSafDiskIoSnapshot=true`), not
  a build flavor/type — it's the minimal mechanism that's invisible to CI and
  release builds unless someone deliberately passes it.

*Verification I can do*: `./gradlew :app:dependencies -Plibretorrent.useSafDiskIoSnapshot=true | grep libtorrent4j` resolves to the SNAPSHOT version; without the property, resolves to `2.1.0-39`. No native code exercised yet.

## Milestone 1 — `disk_io_file_provider` Java implementation

New class `app/src/main/java/org/proninyaroslav/libretorrent/core/system/SafDiskIoFileProvider.java`, extending the SWIG director `disk_io_file_provider` (no existing director-subclass in this codebase to mirror — this is a new pattern, will document that inline). Its only collaborator is the existing `SafFileSystem` (same package) — no new abstraction layer needed.

- `open_file(infoHash, fileIndex, relativePath, savePath)`: deserialize `savePath` via `SafFileSystem.FakePath`, join with `relativePath` to build the target `FakePath`, delegate to the existing `SafFileSystem.openFD(FakePath, "rw")` (already returns a detached native fd — no changes needed there).
- `delete_file` → existing `SafFileSystem.delete(FakePath)`.
- `release_file` → no-op (native side owns and closes the raw fd once handed over).
- `rename_file(..., newName)`: resolve the `DocumentFile` via `SafFileSystem.getFileUri(...)` → `DocumentFile.fromSingleUri(...).renameTo(newName)`. Must evict the affected entry from `SafFileSystem`'s internal `DocumentFile` cache afterward — `renameTo()` can change the effective path but the cache is keyed by the old path string.
- `move_storage(oldSavePath, newSavePath)`: parse both as `FakePath`. If they share the same SAF root authority, use `DocumentsContract.moveDocument(resolver, sourceUri, sourceParentUri, targetParentUri)` (add a small `FakePath`-aware parent-resolution helper to `SafFileSystem`, since one doesn't exist yet for `FakePath` specifically). **If the authorities differ (moving across separate SAF roots), hard-fail (`return false`) rather than attempting a manual recursive copy** — the `move_storage` callback only gives old/new save paths, not a file-index enumeration, so a hand-rolled cross-root copy risks leaving orphaned partial files; a clean failure is safer than that, and cross-root moves are an edge case.
- No new error-reporting channel: every method catches broadly, logs, and returns the interface's existing failure sentinel (`-1`/`false`) — this is a known, accepted limitation inherited from the fork (failures surface to libtorrent as a generic disk error), not something to solve here.
- One instance per `TorrentSessionImpl`, constructed once in `start()` (Milestone 3), not per-torrent (all methods already take `infoHash`).

*Verification I can do*: this compiles against the stock dependency once the class signature matches the director type (verifiable now, since `disk_io_file_provider.java` is already committed and generated in the fork — I can read it directly for the exact override signatures). Actual `DocumentFile`/`DocumentsContract` behavior needs a real `ContentResolver` — I'll check for reusable fixtures in `app/src/androidTest` (`FakeFsModule`/`FakeSystemFacade`) but full confidence needs you to run it on-device.

## Milestone 2 — Reject BitTorrent v2/hybrid torrents when the session is running SAF disk I/O

Necessary because a v2/hybrid torrent reaching `saf_disk_io` crashes the whole process, and libtorrent only supports one `disk_interface` per session (no per-torrent selection) — so this has to be a hard pre-add guard, not a per-torrent fallback. Since the backend is now chosen dynamically (Milestone 3) rather than via a static flag, the guard has to check **the running session's actual state**, not a constant — expose a runtime `TorrentSessionImpl.isSafDiskIoActive()` (set once in `start()`, alongside the dynamic decision itself) for this and Milestone 3 to share.

- `TorrentMetaInfo.java`: add a `boolean hasV2` field, set from `TorrentInfo.hasV2()` when metadata is parsed, included in the `Parcelable` read/write.
- New `core/exception/UnsupportedTorrentVersionException.java`, same shape as its sibling exceptions in that package.
- Guard in `TorrentSessionImpl.addTorrent(AddTorrentParams, boolean)` — the one choke point both the interactive add-torrent flow and the watch-directory auto-add flow (`TorrentEngine.java` watch-dir handling) funnel through. When `isSafDiskIoActive()` and the torrent's bencode is already known, decode and check `hasV2()`; reject before `async_add_torrent` runs.
- Magnets add a wrinkle: v1/v2-ness isn't knowable until metadata arrives, which can be after the torrent already exists as a placeholder row in the UI. The guard needs to run again at whatever point `TorrentSessionImpl` transitions a magnet from "fetching metadata" to "known" (locate via the metadata-merge callback in that file) — if it's v2/hybrid at that point, remove the torrent and surface a clear error rather than letting it silently proceed. I'll trace the exact merge callback while implementing rather than guessing a line number now.
- **Per-torrent save-path mismatch guard** (new, follows from making the backend choice dynamic): a user can set a custom save path for an individual torrent (`AddTorrentInfoFragment`, or move-storage later) that doesn't match the *type* of path the session was actually started with — e.g. session started with `saf_disk_io` because the global default is a SAF path, but this one torrent gets a classic `file://` override, or vice versa. Since the interface is fixed for the session's lifetime, a mismatched per-torrent path would silently fail. Add the same `Utils.isSafPath()` check against `isSafDiskIoActive()` wherever a custom save path is accepted (`TorrentEngine.addTorrent(Uri file, Uri savePath)` and `TorrentDownloadImpl.setDownloadPath()`), rejecting with a clear error (reuse `UnsupportedTorrentVersionException`'s sibling shape, or a new `MismatchedStorageBackendException`) instead of silently failing later inside `saf_disk_io`.
- `AddTorrentFragment.java`'s existing exception→dialog `instanceof` chain (~line 285) gets new branches for the exception(s) above. The watch-dir path gets a log line distinguishing rejection reasons (no UI to show a dialog to there).
- Also add an early, UX-only check in `AddTorrentViewModel.addTorrent()` right after metadata is available, purely so the interactive flow fails fast instead of waiting on the full add pipeline — not load-bearing for safety, the real guard is in `TorrentSessionImpl`.

*Verification I can do*: `hasV2`/Parcelable round-trip is plain-JVM unit-testable (`app/src/test`) with a v1 and a v2/hybrid `.torrent` fixture. The actual `addTorrent()` reject-path needs a real session — this is `app/src/androidTest` territory (existing `TorrentEngineTest`-style tests already spin up sessions) and, importantly, **does not need the SAF snapshot dependency at all** since the guard fires before anything disk-interface-related runs — I can write and you can run this test against the stock build.

## Milestone 3 — Dynamic session wiring (no engine-side flag)

- `TorrentSessionImpl.start()` (~line 815): the disk-IO branch now derives its choice from the configured default save path, not a constant:
  ```java
  Uri saveTorrentsIn = Uri.parse(pref.saveTorrentsIn());
  boolean safDiskIo = Utils.isSafPath(saveTorrentsIn);
  if (safDiskIo) {
      safDiskIoFileProvider = new SafDiskIoFileProvider(SafFileSystem.getInstance(appContext));
      params.swig().set_saf_disk_io_constructor(safDiskIoFileProvider);
  } else if (settings.posixDiskIo) {
      params.setPosixDiskIO();
  } else {
      params.setDefaultDiskIO();
  }
  this.safDiskIoActive = safDiskIo; // backs isSafDiskIoActive(), read by Milestone 2's guards
  ```
  First step here is confirming the exact `SessionParams`/`session_params` Java wrapper method name against the actual fork jar (I described it from the SWIG `%extend` added earlier this session, but haven't re-read the generated `SessionParams.java` in this pass).
- Add `public boolean isSafDiskIoActive()` to `TorrentSessionImpl` (and to whatever interface it implements, if `TorrentSession` needs to expose it to callers like `TorrentEngine`/`AddTorrentViewModel` for Milestone 2's guards).
- Same "restart to apply" model as `posixDiskIo` today: changing `pref.saveTorrentsIn()`'s path type mid-session doesn't retroactively change the running session's backend — it takes effect on the next session start. Worth a one-line note in `StorageSettingsFragment` near the existing "apply after reboot" messaging once the picker UI (Milestone 4) can actually produce a SAF path there.
- `download()` (3 overloads) and `TorrentDownloadImpl.setDownloadPath()`: verified by reading the actual code that **no changes are needed** — `fs.makeFileSystemPath()` already produces `SafFileSystem.FakePath`'s serialized string for a SAF Uri, `File(path).getAbsolutePath()` only prepends a leading slash which `FakePath.deserialize()` already tolerates, and there's no `File.exists()`/`.mkdirs()` guard on the save path in either method that would choke on a fake path. Treat this milestone as verification, not a coding task, unless on-device testing surfaces an edge case.

*Verification*: needs the Milestone 0 snapshot jar — genuinely blocked on you running the Docker build. Once wired, test with a **single-file, v1-only torrent only** (matches the fork's own currently-proven-safe surface).

## Milestone 4 — System picker for save-path and add-torrent-file selection (the one remaining flag)

Single change point covers every call site (`AddTorrentInfoFragment`, `StorageSettingsFragment`'s 4 dir pickers, `TorrentDetailsInfoFragment`/`TorrentDetailsFragment`, `HomeFragment.openTorrentFileDialog()`), since they all go through `FileManagerFragment` + `FileManagerConfig`, none register their own picker launcher.

This is where the *only* remaining code-level flag lives — it purely gates whether the system document picker is offered at all, since that's the sole practical way a user can get a SAF path into a save-path preference in the first place (there's no other on-ramp), and exposing it broadly means exposing the still-crash-risky native backend broadly (Milestone 3 will pick it up automatically the moment a SAF path is configured). Put it where it's actually consumed: `private static final boolean SHOW_SAF_PICKER = false;` in `ui/filemanager/FileManagerFragment.java` (not in `core/model/session/` — it no longer has anything to do with session/engine code, Milestone 3 has none).

- `FileManagerFragment.java`: add a second `ActivityResultLauncher<Uri>` for `ActivityResultContracts.OpenDocumentTree()`, alongside the existing `OpenDocument()` one.
- Replace `shouldUseSystemFilePicker()` with a mode-aware version: keep the existing Play-flavor/API-R/`allowSaf` condition verbatim as the fallback branch (unchanged today, still applies when `SHOW_SAF_PICKER` is off), and add a new unconditional branch — when `SHOW_SAF_PICKER` and `config.allowSaf`, route **both** `FILE_CHOOSER` and `DIR_CHOOSER` to the system picker (`ACTION_OPEN_DOCUMENT` / `ACTION_OPEN_DOCUMENT_TREE` respectively). `SAVE_FILE` mode and any `allowSaf=false` config (e.g. `CreateTorrentFragment`'s pickers, which need a real path for native file hashing) are untouched by design.
- New `onSystemDirChosen(Uri)` handler mirroring the existing `onSystemFileChosen`, but taking both read *and* write persistable permission (`FLAG_GRANT_READ_URI_PERMISSION | FLAG_GRANT_WRITE_URI_PERMISSION`) since a chosen tree becomes a write destination.
- Accepted simplification: this doesn't distinguish "torrent-data-relevant" pickers from incidental ones (feed backup/restore, log export, ip-filter file) — under the flag, all `allowSaf=true` `FILE_CHOOSER`/`DIR_CHOOSER` sites uniformly switch to the system picker. That's harmless (the system picker works fine for picking a log file too) and keeps this a single change point instead of threading a new `FileManagerConfig` field through every call site.

*Verification I can do*: none of this depends on the fork snapshot — `ACTION_OPEN_DOCUMENT_TREE`/`ACTION_OPEN_DOCUMENT` work with the stock dependency. This is testable on any emulator/device once the flag is flipped on, independent of Milestone 3.

## What I can't verify in this sandbox

- No Android emulator/device is driven from here — SAF only behaves like SAF against a real `DocumentsProvider`, so Milestones 1, 3, and end-to-end Milestone 5 testing need you on a real device/emulator.
- Docker is present but not permitted from this sandbox, so I can't produce the Android native `.so` for Milestone 0 — that step is yours.
- I'll get everything to compile against the stock `2.1.0-39` dependency (Milestones 1, 2, 4, and the wiring code in Milestone 3) and write what unit/instrumented tests I reasonably can, but flipping `SHOW_SAF_PICKER = true`, picking a SAF folder as the save location, and actually downloading something into it is a manual step on your end once the snapshot jar exists.

## Suggested build order

Build Milestones 1, 2, and 4 first (fully independent of the fork snapshot, so I can get them compiling and unit-tested against the stock dependency right away). Milestone 0 is on you, in parallel. Milestone 3 (session wiring) is the only piece genuinely blocked on Milestone 0 landing — do it last, then flip the flag on a local build and manually verify with a small single-file v1 torrent.
