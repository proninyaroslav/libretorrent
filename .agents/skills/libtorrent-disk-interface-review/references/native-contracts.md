# Native `disk_interface` & Upstream `libtorrent` Contracts

Authoritative references live in `<libtorrent4j-repo>/swig/deps/libtorrent/` (exact pinned submodule commit). Compare `<libtorrent4j-repo>/swig/saf_disk_io.{hpp,cpp}` against `include/libtorrent/disk_interface.hpp`, `storage_defs.hpp`, `disk_buffer_holder.hpp`, `file_storage.hpp`, and `src/{posix_disk_io.cpp,posix_storage.cpp,disk_job_fence.cpp,part_file.cpp}`.

## 1. Object, Buffer & FD Ownership

- **`storage_params` lifetime**: verify whether `storage_params::files` and `renamed_files` are non-owning references valid only during `new_torrent()` (must be deep-copied if used asynchronously).
- **`storage_holder` / `remove_torrent`**: verify slot allocation/reuse, refcounting (`shared_ptr<torrent_entry>` vs raw storage index), and whether in-flight worker jobs can outlive `remove_torrent()`.
- **Buffers (`disk_buffer_holder` / `buffer_allocator_interface`)**: verify allocation/deallocation symmetry (`free_disk_buffer`), ownership transfer on `async_read` / `async_write`, and buffer lifetime when posting completion handlers or on error paths.
- **File descriptors**: verify single ownership (exactly one `close()` / `release_file()`), behavior on failed `open_file()` (`< 0`), and race-free invalidation during `async_release_files`, `async_stop_torrent`, `async_delete_files`, and `remove_torrent`.

## 2. Threading, Ordering & Cancellation

- **Worker pool vs `lt::io_context`**: verify how `saf_job_queue` workers dispatch completion handlers back to `m_ioc` (`boost::asio::post`) and whether libtorrent relies on per-torrent / per-piece ordering between `async_write`, `async_read`, `async_hash`, `async_clear_piece`, and fence jobs (`async_release_files`, `async_move_storage`, `async_rename_file`, `async_delete_files`, `async_stop_torrent`). Compare directly with `src/disk_job_fence.cpp` and `src/posix_disk_io.cpp`.
- **Happens-before**: with `>1` worker thread, verify whether a queued `async_hash` or `async_read` can run before or concurrently with an `async_write` for the same piece/range, and whether `boost::asio::post()` from multiple threads can reorder completion callbacks.
- **Shutdown & abort**: check `abort(bool wait)`, `~saf_disk_io()`, and `~saf_job_queue()`:
  - Are pending jobs drained or cancelled cleanly?
  - Are completion handlers invoked or safely destroyed without touching a destroyed `saf_disk_io` / `io_context`?
  - Are all open fds released on shutdown?

## 3. POSIX I/O, Partial Operations & Errors

- **Partial `pread`/`pwrite` and `EINTR`**: loop until full slice length is transferred or real error/EOF occurs; handle `EINTR` retries.
- **EOF / sparse / short files**: on `pread` returning `0` (short/unwritten file), check whether `posix_storage.cpp` zero-fills or returns an error for `async_read` vs `async_hash`.
- **Error propagation**: check `lt::storage_error` fields (`ec`, `file()`, `operation`) for `open_file`, `pread`, `pwrite`, `rename_file`, `delete_file`, `move_storage`. Note where `errno` is lost (e.g. generic `EIO` from Java callbacks).
- **Backpressure & resource limits**: check `async_write` return value (contract for signaling write-queue saturation), unbounded job queue growth in `saf_job_queue`, and open-fd count limits for multi-file torrents.

## 4. BitTorrent Storage Semantics

Verify each operation against `disk_interface.hpp` and `posix_disk_io.cpp`:

- **v1, v2, and hybrid torrents**:
  - `async_hash` (v1 SHA-1, piece-level, `disk_job_flags_t` such as `volatile_read` / `v1_hash`).
  - `async_hash2` (v2/hybrid BEP 52 per-block SHA-256). Verify exact failure contract (`storage_error` + handler arguments) so returning an error cannot violate libtorrent invariants (e.g. in `piece_picker`).
- **Piece mapping & pad files**: `file_storage::map_block(piece, offset, size)` across multi-file boundaries; check handling of pad files (`file_storage::pad_file_at(file_index)` — must not create/open/write real files for pad entries).
- **File priorities & partfile**: `async_set_file_priority`, `dont_download` files sharing boundary pieces with wanted files (compare with `part_file.cpp` / `posix_storage.cpp`).
- **Resume data & `force_recheck`**: `async_check_files` contract (return `status_t` flags: `no_error`, `need_full_check`, `fatal_disk_error`, `file_exist`, resume data fast-resume validation, missing files).
- **Rename, move, delete & flags**:
  - `async_rename_file`: update internal `file_storage` (`rename_file`) and cached fds/paths consistently.
  - `async_move_storage`: honor `move_flags_t` (`always_replace_files`, `fail_if_exist`, `dont_replace`, `reset_save_path`, `reset_save_path_unchecked`) and update `save_path` only on success.
  - `async_delete_files`: honor `remove_flags_t` (e.g. `delete_files`, `delete_partfile`) and close open fds before deletion.
- **Async completion guarantee**: every `async_*` method with a handler must invoke its handler (when non-empty) on `m_ioc` in all success and error paths, never synchronously on a caller-incompatible stack or silently dropped.
