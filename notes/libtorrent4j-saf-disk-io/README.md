# SAF disk_interface for libtorrent4j -- moved

The working draft (`saf_disk_io.hpp`/`.cpp`, `DiskIoFileProvider.java`,
notes) moved to the actual fork so it can be checked against the real
vendored libtorrent headers and built:

    ../../../libtorrent4j/swig/saf_disk_io.hpp
    ../../../libtorrent4j/swig/saf_disk_io.cpp
    ../../../libtorrent4j/src/main/java/org/libtorrent4j/DiskIoFileProvider.java
    ../../../libtorrent4j/swig/SAF_DISK_IO_NOTES.md   <- start here

Goal: let libtorrent write torrent data through SAF-provided file
descriptors instead of raw filesystem paths, via a custom `disk_interface`
registered through `session_params::disk_io_constructor`. Once a working
build exists there, this repo's side is wiring `SafFileSystem` (see
`app/src/main/java/org/proninyaroslav/libretorrent/core/system/SafFileSystem.java`)
into the provider contract -- see the "LibreTorrent-side wiring" section of
`SAF_DISK_IO_NOTES.md` for specifics.
