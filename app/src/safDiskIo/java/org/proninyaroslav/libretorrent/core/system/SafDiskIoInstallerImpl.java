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
 * Only compiled in when built against the SAF disk_interface libtorrent4j
 * snapshot (see app/build.gradle's {@code useSafDiskIoSnapshot} and this
 * source set's placement under {@code src/safDiskIo/java}, not {@code main}).
 * Instantiated reflectively by {@link SafDiskIoSupport} -- see that class
 * for why.
 */
public class SafDiskIoInstallerImpl implements SafDiskIoInstaller {
    @Override
    public void install(SessionParams params, SafFileSystem safFs) {
        params.swig().set_saf_disk_io_constructor(new SafDiskIoFileProvider(safFs));
    }
}
