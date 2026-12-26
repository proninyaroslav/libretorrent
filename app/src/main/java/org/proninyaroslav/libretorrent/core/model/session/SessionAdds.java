/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@gmail.com>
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

package org.proninyaroslav.libretorrent.core.model.session;

import java.util.HashSet;

// A duplicate check can overlap restoration of an existing row. Only a new
// insertion or a restore awaiting its alert counts as an active download.
final class SessionAdds {
    private final HashSet<String> checking = new HashSet<>();
    private final HashSet<String> adding = new HashSet<>();
    private final HashSet<String> restoring = new HashSet<>();
    private boolean draining;

    synchronized boolean reserve(String id) {
        return !draining && !adding.contains(id) && checking.add(id);
    }

    synchronized boolean beginAdd(String id) {
        if (draining || !checking.contains(id) || restoring.contains(id))
            return false;
        checking.remove(id);
        return adding.add(id);
    }

    synchronized boolean beginRestore(String id) {
        return !draining && !adding.contains(id) && restoring.add(id);
    }

    synchronized boolean isAdding(String id) {
        return adding.contains(id);
    }

    synchronized boolean active(String id) {
        return adding.contains(id) || restoring.contains(id);
    }

    synchronized boolean busy(String id) {
        return checking.contains(id) || active(id);
    }

    synchronized void abortAdd(String id) {
        checking.remove(id);
        adding.remove(id);
    }

    synchronized boolean complete(String id) {
        restoring.remove(id);
        return adding.remove(id);
    }

    synchronized boolean startDrain() {
        if (draining || !checking.isEmpty() || !adding.isEmpty() || !restoring.isEmpty())
            return false;
        draining = true;
        return true;
    }

    synchronized void reset() {
        checking.clear();
        adding.clear();
        restoring.clear();
        draining = false;
    }
}
