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

import org.junit.Test;

import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SessionAddsTest {
    private final SessionAdds adds = new SessionAdds();

    @Test
    public void duplicateCheckDoesNotSkipOrCancelRestore() {
        var check = adds.reserve("a", List.of("a"));
        assertNotNull(check);
        assertFalse(adds.active("a"));

        var restore = adds.beginRestore("a", List.of("a"));
        assertNotNull(restore);
        assertFalse(adds.beginAdd(check));

        adds.abort(check);
        assertTrue(adds.active("a"));
        assertFalse(adds.startDrain());

        var completed = adds.complete(List.of("a"));
        assertNotNull(completed);
        assertEquals("a", completed.id);
        assertFalse(completed.add);
        assertTrue(adds.startDrain());
    }

    @Test
    public void shutdownWaitsForLateAddAndRestore() {
        var add = adds.reserve("a", List.of("a"));
        assertNotNull(add);
        assertTrue(adds.beginAdd(add));
        assertNull(adds.beginRestore("a", List.of("a")));

        var restore = adds.beginRestore("b", List.of("b"));
        assertNotNull(restore);
        assertFalse(adds.startDrain());

        var completedAdd = adds.complete(List.of("a"));
        assertNotNull(completedAdd);
        assertTrue(completedAdd.add);
        assertFalse(adds.startDrain());

        var completedRestore = adds.complete(List.of("b"));
        assertNotNull(completedRestore);
        assertFalse(completedRestore.add);
        assertTrue(adds.startDrain());
        assertTrue(adds.isDraining());
        assertFalse(adds.startDrain());
        assertNull(adds.reserve("c", List.of("c")));
        assertNull(adds.beginRestore("c", List.of("c")));

        adds.reset();
        assertFalse(adds.isDraining());
        assertNotNull(adds.reserve("c", List.of("c")));
    }

    @Test
    public void failedSubmissionReleasesShutdown() {
        var add = adds.reserve("a", List.of("a"));
        assertNotNull(add);
        assertFalse(adds.startDrain());
        assertTrue(adds.beginAdd(add));
        assertNull(adds.reserve("a", List.of("a")));

        adds.abort(add);
        assertFalse(adds.busy(List.of("a")));
        assertTrue(adds.startDrain());
    }

    @Test
    public void hybridRestoreCompletesByV2HashAndPreservesOriginalId() {
        var restore = adds.beginRestore("v1hash", List.of("v1hash"));
        assertNotNull(restore);
        assertTrue(adds.addHashes(restore, Set.of("v1hash", "v2hash")));
        assertTrue(adds.busy(List.of("v2hash")));
        assertFalse(adds.startDrain());

        var active = adds.findActive(List.of("v2hash"));
        assertNotNull(active);
        assertEquals("v1hash", active.id);
        assertFalse(active.add);

        var completed = adds.complete(List.of("v2hash"));
        assertNotNull(completed);
        assertEquals("v1hash", completed.id);
        assertFalse(completed.add);
        assertFalse(adds.busy(List.of("v1hash")));
        assertTrue(adds.startDrain());
    }

    @Test
    public void hybridAddBlocksConcurrentOperationsOnEitherHash() {
        var add = adds.reserve("v2hash", List.of("v2hash"));
        assertNotNull(add);
        assertTrue(adds.addHashes(add, Set.of("v1hash", "v2hash")));

        assertTrue(adds.busy(List.of("v1hash")));
        assertNull(adds.reserve("v1hash", List.of("v1hash")));

        var restore = adds.beginRestore("v1hash", List.of("v1hash"));
        assertNotNull(restore);
        assertFalse(adds.beginAdd(add));

        adds.abort(restore);
        assertTrue(adds.beginAdd(add));
        assertNull(adds.beginRestore("v1hash", List.of("v1hash")));

        var completed = adds.complete(List.of("v1hash"));
        assertNotNull(completed);
        assertEquals("v2hash", completed.id);
        assertTrue(completed.add);
        assertTrue(adds.startDrain());
    }

    @Test
    public void addHashesDetectsConflictBetweenConcurrentHybridAdds() {
        var first = adds.reserve("v1hash", List.of("v1hash"));
        var second = adds.reserve("v2hash", List.of("v2hash"));
        assertNotNull(first);
        assertNotNull(second);
        assertFalse(adds.addHashes(second, Set.of("v1hash", "v2hash")));

        adds.abort(first);
        assertTrue(adds.addHashes(second, Set.of("v1hash", "v2hash")));
        adds.abort(second);
        assertTrue(adds.startDrain());
    }
}
