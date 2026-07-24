/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@mail.ru>
 *
 * This file is part of LibreTorrent.
 *
 * LibreTorrent is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * LibreTorrent is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LibreTorrent.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.proninyaroslav.libretorrent.core.system;

import org.libtorrent4j.SessionParams;

/**
 * Installs a SAF-backed {@code disk_interface} on a not-yet-started session.
 * <p>
 * Deliberately kept free of any reference to
 * {@code org.libtorrent4j.swig.disk_io_file_provider} or
 * {@code session_params.set_saf_disk_io_constructor} -- those only exist in
 * the unpublished `disk_interface` libtorrent4j fork snapshot, not the stock
 * dependency this app normally builds against. The real implementation
 * ({@code SafDiskIoInstallerImpl}) lives in {@code app/src/safDiskIo/java},
 * a source directory only compiled in when that snapshot is on the
 * classpath (see app/build.gradle's {@code useSafDiskIoSnapshot}); this
 * interface is what lets {@code main} code (e.g. {@code TorrentSessionImpl})
 * reach it without a compile-time dependency on a type that may not exist.
 * See {@link SafDiskIoSupport} for how the two are bridged at runtime.
 */
public interface SafDiskIoInstaller {
    void install(SessionParams params, SafFileSystem safFs);
}
