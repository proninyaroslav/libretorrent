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
 * Thrown when a BitTorrent v2 or v1+v2 hybrid torrent is added to a session
 * running SAF disk I/O, which can't handle it (see
 * core/system/SafDiskIoFileProvider).
 *
 * Unchecked, like IllegalArgumentException (which TorrentSessionImpl's
 * private download() overloads already throw for other invalid-input cases
 * at this same call depth) -- the alternative would be threading a checked
 * `throws` clause through every caller of those overloads (interactive add,
 * watch-directory auto-add, session restore, magnet metadata resolution),
 * all of which already funnel unexpected failures through a broad
 * `catch (Exception e)` further up.
 */

public class UnsupportedTorrentVersionException extends RuntimeException {
    public UnsupportedTorrentVersionException() {
    }

    public UnsupportedTorrentVersionException(String message) {
        super(message);
    }
}
