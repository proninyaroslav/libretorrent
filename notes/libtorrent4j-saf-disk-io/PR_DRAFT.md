# PR draft: `disk_interface`-based SAF disk I/O extension point

Target: `aldenml/libtorrent4j` (upstream), from `proninyaroslav/libtorrent4j@disk_interface`.

---

## Title

Add a `disk_interface`-based extension point for custom/virtual storage backends (e.g. Android SAF)

## Body

### Why

LibreTorrent (an Android client built on libtorrent4j) needs to save torrent
data through Android's Storage Access Framework (SAF) in some configurations
— i.e. through a `ContentResolver`/`DocumentFile` layer instead of direct
filesystem paths, since SAF is the only sanctioned way to write to
non-app-owned storage on modern Android. libtorrent's built-in storage
backends assume real file paths, so there's currently no clean way to do
this.

An earlier attempt at this problem (in LibreTorrent itself, not upstream)
wrapped individual POSIX calls (`open`/`pread`/`pwrite`/...) so libtorrent's
existing storage backend could be redirected without changing libtorrent.
That approach was abandoned — different Android devices/vendors cover POSIX
syscalls inconsistently at the point libtorrent calls them, which produced
device-specific bugs that were hard to reproduce and fix (see
proninyaroslav/libretorrent#88, #89).

This PR takes a different approach: implement `disk_interface` directly and
let a Java-side callback object (`disk_io_file_provider`, a SWIG director)
supply file descriptors and handle file/storage lifecycle operations. This
avoids the POSIX-coverage problem structurally, since the implementation
only ever needs the handful of operations it explicitly calls, not whatever
libtorrent's internal storage backend happens to call.

### What's in this PR

- `swig/saf_disk_io_listener.hpp` — `disk_io_file_provider`: the
  Java-implementable callback interface (`open_file`, `release_file`,
  `delete_file`, `rename_file`, `move_storage`), wired as a SWIG director
  (the same mechanism already used for `alert_notify_callback`,
  `list_files_listener`, `set_piece_hashes_listener`).
- `swig/saf_disk_io.{hpp,cpp}` — `saf_disk_io`, a `disk_interface`
  implementation that resolves torrent files to native fds via the provider
  and does reads/writes/hashing against those fds on a small internal
  worker pool.
- `SessionParams.set_saf_disk_io_constructor(disk_io_file_provider)` — the
  entry point, added via `%extend` in `swig/libtorrent/session_params.i`,
  wiring into `session_params::disk_io_constructor`.
- `swig/libtorrent.hpp`: `test_open_native_fd`/`test_close_native_fd` —
  test-only helpers so the test below can get a real native fd from a plain
  JVM without needing an actual Android SAF provider.
- `src/test/java/org/libtorrent4j/SafDiskIoTest.java` — an end-to-end test:
  a leecher session backed by a custom `disk_io_file_provider` downloads a
  small torrent from a plain-filesystem seeder over loopback, then asserts
  the downloaded bytes match byte-for-byte. This exercises `new_torrent`,
  `async_write`, `async_hash`, and `async_check_files` for real, not just
  that the JNI bridge compiles.

### Status: works, with one known concurrency bug I haven't root-caused

The test above passes reliably, but only with `saf_disk_io`'s internal
worker pool forced to a single thread. With more than one thread (the
originally intended default), I hit a reproducible data-corruption bug: one
piece out of several would consistently fail hash verification, and by the
alert log, `PIECE_FINISHED [chk: failed]` was being reported *before*
`FILE_ASYNC_WRITE_COMPLETE` for that same piece — i.e. the hash check seems
to be running before the corresponding write is actually visible. My
leading hypothesis is that `boost::asio::post()` doesn't guarantee relative
ordering between handlers posted concurrently from different worker
threads, and something in this file's job dispatch relies on that ordering
without meaning to — but I have not isolated it further than that. It's
called out in detail, with specific things I'd check next, in
`swig/SAF_DISK_IO_NOTES.md` (included in this PR) under "Known correctness
gaps."

Other known gaps, roughly in priority order (also in that file):
- `async_hash2` (BitTorrent v2/hybrid torrent support) is unimplemented and
  deliberately fails loudly — but I found that feeding a hybrid torrent to
  this `disk_interface` doesn't fail gracefully, it crashes the JVM with a
  SIGSEGV inside `piece_picker::completed_hash_job`. That might be worth a
  separate look regardless of who implements `async_hash2` — a
  `disk_interface` returning an error shouldn't be able to take down the
  caller.
- No errno/failure-reason propagation from provider callbacks back to
  `storage_error` (everything maps to a generic `EIO`).
- `async_check_files` is a stub (always reports success).
- `async_set_file_priority` is a no-op (no partfile support).
- `get_status()`/`update_stats_counters()` are stubs.
- No write backpressure (`async_write` never reports "queue full").

I'm opening this now rather than waiting until all of the above is fixed,
because I'd rather get early feedback on the overall shape of the
extension point (is `disk_interface` + a director-based provider the right
seam for this at all, from upstream's point of view?) before sinking more
time into it — happy to keep iterating on this branch either way.

### A note on how this was built

I want to be upfront about this: I'm the maintainer of LibreTorrent, but my
C++ is basic and I don't know libtorrent's internals well. I used an AI
coding assistant (Claude) heavily throughout — for reading libtorrent's
source to figure out the right extension point, for the initial
implementation, and for debugging. I did not just accept its output,
though: everything above was actually built, and the concurrency bug in
particular was found by running the real test repeatedly against a real
build (locally and on this fork's CI) and reading the actual alert-order
logs, not by inspection. But I'd ask reviewers to look more carefully than
usual at anything touching threading/memory ordering in `saf_disk_io.cpp`
specifically, since that's exactly the area where my own ability to catch a
subtle mistake is weakest. If something looks off, please say so plainly —
I'd rather be corrected than have this merged with a bug I couldn't have
caught myself.

### Testing

- `SafDiskIoTest` (included) passes reliably, single-threaded worker pool.
- Built and confirmed on: Linux x86_64 (local, full JVM load test),
  Android arm64/x86_64 (this fork's CI), macOS arm64 (this fork's CI).
- Full details, including the exact bugs found and fixed while getting the
  test green, are in `swig/SAF_DISK_IO_NOTES.md`.
