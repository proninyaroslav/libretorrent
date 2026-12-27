# JNI, SWIG Director Lifetime & Build/ABI Parity

Focus on the Java ↔ JNI ↔ C++ boundary between `libretorrent` and `<libtorrent4j-repo>`.

## 1. SWIG Director & Raw-Pointer Ownership

Inspect `<libtorrent4j-repo>/swig/{libtorrent.i,libtorrent/session_params.i,saf_disk_io_listener.hpp}` and the generated `SwigDirector_disk_io_file_provider` in `swig/libtorrent_jni.{h,cpp}` and `disk_io_file_provider.java`:

- **Strong Java reference retention**: `session_params::set_saf_disk_io_constructor(disk_io_file_provider* provider)` stores a raw non-owning pointer inside the `std::function` constructor and in `saf_disk_io::m_provider`.
  - Check whether the Java caller retains a strong reference to `SafDiskIoFileProvider` for the entire lifetime of `SessionManager` / native `lt::session` (including across `write_session_params` / session restart).
  - Check whether `disk_io_file_provider` uses weak or strong global refs in `Swig::Director` (`swig_connect_director` `weak_global` flag) and whether `finalize()` / `delete()` can destroy the C++ director while `saf_disk_io` still holds `m_provider`.
- **Destruction order**: verify what happens when `TorrentSessionImpl.stop()` / `SessionManager.stop()` destroys the native `lt::session` and `saf_disk_io` while director callbacks or worker threads are active.

## 2. JNI Threading & Exception Safety

- **Worker thread attachment**: `saf_job_queue` spawns `std::thread` workers that invoke virtual methods on `SwigDirector_disk_io_file_provider`.
  - Verify how SWIG's `JNIEnvWrapper` attaches/detaches native worker threads to `JavaVM`, whether repeated attach/detach occurs per call or once per thread, and whether threads detach before exiting (Android ART aborts on exiting an attached native thread without `DetachCurrentThread`).
  - Verify Android vs desktop `AttachCurrentThread` signature (`JNIEnv**` vs `void**` in vendored `<libtorrent4j-repo>/swig/jni.h`).
- **Pending Java exceptions**: verify that `SafDiskIoFileProvider` methods catch `Throwable` (or that SWIG director checks/clears `ExceptionCheck()`), preventing JNI calls with a pending exception (fatal under ART/CheckJNI).
- **String/type marshaling**: check UTF-8 / modified UTF-8 handling for non-ASCII torrent paths across `std::string` ↔ `jstring`, and `long` ↔ `int` SWIG typemaps for fd values (`open_file` / `release_file`).

## 3. Public SWIG API Surface

- Check `<libtorrent4j-repo>/swig/libtorrent.hpp` and `src/main/java/org/libtorrent4j/swig/libtorrent.java` for test-only native helpers (e.g. `test_open_native_fd`, `test_close_native_fd`) exported into the production Java API and whether they carry platform/security implications (Windows builds, unguarded POSIX `::open`/`::close`).

## 4. LibreTorrent Reflection Bridge & ABI/SDK Parity

Inspect `settings.gradle`, `gradle/libs.versions.toml`, `app/build.gradle`, `SafDiskIoSupport.java`, `SafDiskIoInstaller.java`, `SafDiskIoInstallerImpl.java`, and `<libtorrent4j-repo>/{build.gradle.kts,swig/android-build/Dockerfile}`:

- **Default vs snapshot builds**: verify `SafDiskIoSupport.tryInstall()` behavior when `useSafDiskIoSnapshot=false` (expected `ClassNotFoundException` fallback) vs `true`, and ProGuard/R8 keep rules for reflectively loaded `SafDiskIoInstallerImpl` and SWIG director callbacks in `release` (`minifyEnabled true`).
- **ABI consistency**: verify all 4 Android ABIs (`armeabi-v7a`, `arm64-v8a`, `x86`, `x86_64`) resolve matching Java + native versions when snapshot mode is enabled; mixed versions (e.g. snapshot Java jar with stock native `.so` on another ABI) risk `UnsatisfiedLinkError`.
- **Android API / NDK compatibility**: compare `app/build.gradle` `minSdkVersion` against `<libtorrent4j-repo>` NDK/API target (`swig/android-build/Dockerfile`, `swig/config/android-*-config.jam`).
- **Version pin alignment**: compare `libtorrent4j` and `libtorrent4jSaf` in `gradle/libs.versions.toml` with `version` in `<libtorrent4j-repo>/build.gradle.kts` and `signing {}` requirements for local publishing.
