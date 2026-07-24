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

package org.proninyaroslav.libretorrent.core.exception;

/*
 * Thrown when a save path's type (SAF vs classic filesystem) doesn't match
 * the disk I/O backend the current session was actually started with. The
 * backend is chosen once, at session start, from the default save location
 * (see TorrentSessionImpl#isSafDiskIoActive) -- a per-torrent save path of
 * the other type can't be honored without a second, differently-configured
 * session.
 *
 * Unchecked -- see UnsupportedTorrentVersionException's Javadoc for why.
 */

public class MismatchedStorageBackendException extends RuntimeException {
    public MismatchedStorageBackendException() {
    }

    public MismatchedStorageBackendException(String message) {
        super(message);
    }
}
