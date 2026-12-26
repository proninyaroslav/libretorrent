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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

// Tracks in-flight add and restore operations across both v1 and v2 info hashes.
// A duplicate check can overlap restoration of an existing row; only an active
// add or restore awaiting its ADD_TORRENT alert blocks another active operation.
final class SessionAdds {
    static final class Entry {
        final String id;
        final boolean add;
        private final HashSet<String> hashes;
        private boolean active;

        Entry(String id, boolean add, Collection<String> hashes, boolean active) {
            this.id = id;
            this.add = add;
            this.hashes = new HashSet<>(hashes);
            this.hashes.add(id);
            this.active = active;
        }

        private boolean matchesAny(Collection<String> other) {
            for (String hash : other) {
                if (hashes.contains(hash))
                    return true;
            }
            return false;
        }
    }

    private final ArrayList<Entry> entries = new ArrayList<>();
    private boolean draining;

    synchronized Entry reserve(String id, Collection<String> hashes) {
        if (draining)
            return null;
        Set<String> keys = withId(id, hashes);
        for (Entry e : entries) {
            if (e.add && e.matchesAny(keys))
                return null;
        }
        Entry entry = new Entry(id, true, keys, false);
        entries.add(entry);
        return entry;
    }

    synchronized boolean addHashes(Entry entry, Collection<String> moreHashes) {
        if (entry == null || !entries.contains(entry) || moreHashes == null || moreHashes.isEmpty())
            return entry != null && entries.contains(entry);
        for (Entry e : entries) {
            if (e == entry)
                continue;
            if (entry.add) {
                if (e.add && e.matchesAny(moreHashes))
                    return false;
            } else {
                if (e.active && e.matchesAny(moreHashes))
                    return false;
            }
        }
        entry.hashes.addAll(moreHashes);
        return true;
    }

    synchronized Set<String> hashesOf(Entry entry) {
        if (entry == null)
            return Collections.emptySet();
        return new HashSet<>(entry.hashes);
    }

    synchronized boolean beginAdd(Entry entry) {
        if (draining || entry == null || !entry.add || entry.active || !entries.contains(entry))
            return false;
        for (Entry e : entries) {
            if (e != entry && !e.add && e.matchesAny(entry.hashes))
                return false;
        }
        entry.active = true;
        return true;
    }

    synchronized Entry beginRestore(String id, Collection<String> hashes) {
        if (draining)
            return null;
        Set<String> keys = withId(id, hashes);
        for (Entry e : entries) {
            if (e.active && e.matchesAny(keys))
                return null;
        }
        Entry entry = new Entry(id, false, keys, true);
        entries.add(entry);
        return entry;
    }

    synchronized Entry findActive(Collection<String> hashes) {
        if (hashes == null || hashes.isEmpty())
            return null;
        for (Entry e : entries) {
            if (e.active && e.matchesAny(hashes))
                return e;
        }
        return null;
    }

    synchronized boolean active(String id) {
        return findActive(Collections.singleton(id)) != null;
    }

    synchronized boolean busy(Collection<String> hashes) {
        if (hashes == null || hashes.isEmpty())
            return false;
        for (Entry e : entries) {
            if (e.matchesAny(hashes))
                return true;
        }
        return false;
    }

    synchronized void abort(Entry entry) {
        entries.remove(entry);
    }

    synchronized Entry complete(Collection<String> hashes) {
        if (hashes == null || hashes.isEmpty())
            return null;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (e.active && e.matchesAny(hashes)) {
                entries.remove(i);
                return e;
            }
        }
        return null;
    }

    synchronized boolean startDrain() {
        if (draining || !entries.isEmpty())
            return false;
        draining = true;
        return true;
    }

    synchronized boolean isDraining() {
        return draining;
    }

    synchronized void reset() {
        entries.clear();
        draining = false;
    }

    private static Set<String> withId(String id, Collection<String> hashes) {
        Set<String> keys = new HashSet<>();
        if (hashes != null)
            keys.addAll(hashes);
        keys.add(id);
        return keys;
    }
}
