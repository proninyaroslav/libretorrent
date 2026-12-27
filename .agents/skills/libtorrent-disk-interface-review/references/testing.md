# Testing, Isolation & Verification Rules

Strict verification rules for `libretorrent` and `libtorrent4j` disk I/O testing.

## 1. Mandatory Network Isolation (Zero External Traffic)

- **Hard prohibition** (aligned with `AGENTS.md`): NEVER start a torrent transfer from an external `.torrent` file or magnet link, and NEVER connect to external peers, trackers, or DHT nodes.
- All torrent tests MUST use:
  - **Synthetic payloads** generated in-memory / temporary folders (deterministic PRNG seed).
  - **Local loopback peers only** (`127.0.0.1:0` listen interface, explicit `TcpEndpoint("127.0.0.1", port)`).
  - **Discovery disabled** on every test session:
    - `enable_dht = false`
    - `enable_lsd = false`
    - `enable_upnp = false` / `enable_natpmp = false` (or equivalent settings)
    - no external tracker URLs in test `.torrent` files.
- Verify network isolation before and during test execution (confirm sandboxed/offline execution or explicit loopback-only session config and alert logs showing no external connections).

## 2. Required Verification Matrix

Always assert **byte-for-byte data integrity** (`assertArrayEquals` / cryptographic hash match) on downloaded/rechecked files, not just alert completion.

Key scenarios to cover (mark any unexecuted scenario explicitly as untested):

- **Core transfer**: single-file v1, multi-file v1 (pieces spanning file boundaries), pad files.
- **BitTorrent v2 / hybrid**: explicit rejection when SAF backend is active (no SIGSEGV), or full v2/hybrid verification if `async_hash2` is implemented.
- **Concurrency stress**: `>1` worker threads in `saf_job_queue`, repeated runs (e.g. ≥10 iterations), concurrent reads/writes/hashes/rechecks.
- **Lifecycle & error paths**: `async_check_files` / `force_recheck` (missing, truncated, corrupted files), `async_set_file_priority` (`dont_download` boundary pieces), `async_rename_file`, `async_move_storage` (same-root, cross-root, existing target), `async_delete_files`, session stop/abort mid-transfer, provider returning `-1`/`false` or throwing.
- **LibreTorrent app layer**: `TorrentMetaInfo.hasV2` Parcelable round-trip, `SafDiskIoSupport` fallback when snapshot absent, compatibility guards across interactive add / magnet / watch-dir / `setDownloadPath` / session restore, ProGuard/R8 release build check.

## 3. Native & JNI Diagnostics

Use wherever the environment allows:

- **Host CMake builds (`<libtorrent4j-repo>`)**: compile `saf_disk_io.cpp` + `libtorrent_jni.cpp` with **ASan + UBSan** (`-fsanitize=address,undefined`) and **TSan** (`-fsanitize=thread`) to catch data races, use-after-free on `m_provider`/`torrent_entry`, and buffer/lifetime bugs under `SafDiskIoTest`.
- **Android emulator / device**: enable **CheckJNI** (`adb shell setprop debug.checkjni 1`) to catch invalid JNI references, unattached threads, and pending exceptions across `SwigDirector_disk_io_file_provider`.
- **Gradle commands** (from `AGENTS.md` / repo root):
  - `./gradlew :app:testBaseDebugUnitTest`
  - `./gradlew :app:assembleBaseDebug` / `:app:assemblePlayDebug`
  - `./gradlew :app:lintBaseDebug`
  - `./gradlew :app:connectedBaseDebugAndroidTest` (device/emulator)
  - With snapshot: pass `-Plibretorrent.useSafDiskIoSnapshot=true` (requires locally published `libtorrent4j` snapshot in `mavenLocal()`).

## 4. Reporting Untested Scenarios & Constraints

Every review or test report MUST include an explicit **Verification Scope & Limitations** section listing:
- exact commands run and on which commit SHAs;
- which sanitizers / CheckJNI / ABIs were actually exercised;
- what could **not** be verified (e.g. real Android `DocumentsProvider` / SD card SAF tree, missing Docker/NDK `.so` build, single-ABI snapshot mismatch, non-local cloud SAF providers).
