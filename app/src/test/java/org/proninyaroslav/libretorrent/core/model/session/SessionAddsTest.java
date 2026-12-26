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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SessionAddsTest {
    private final SessionAdds adds = new SessionAdds();

    @Test
    public void duplicateCheckDoesNotSkipOrCancelRestore() {
        assertTrue(adds.reserve("a"));
        assertFalse(adds.active("a"));
        assertTrue(adds.beginRestore("a"));
        assertFalse(adds.beginAdd("a"));
        adds.abortAdd("a");
        assertTrue(adds.active("a"));
        assertFalse(adds.startDrain());
        assertFalse(adds.complete("a"));
        assertTrue(adds.startDrain());
    }

    @Test
    public void shutdownWaitsForLateAddAndRestore() {
        assertTrue(adds.reserve("a"));
        assertTrue(adds.beginAdd("a"));
        assertFalse(adds.beginRestore("a"));
        assertTrue(adds.beginRestore("b"));
        assertFalse(adds.startDrain());
        assertTrue(adds.complete("a"));
        assertFalse(adds.startDrain());
        assertFalse(adds.complete("b"));
        assertTrue(adds.startDrain());
        assertFalse(adds.startDrain());
        assertFalse(adds.reserve("c"));
        assertFalse(adds.beginRestore("c"));
        adds.reset();
        assertTrue(adds.reserve("c"));
    }

    @Test
    public void failedSubmissionReleasesShutdown() {
        assertTrue(adds.reserve("a"));
        assertFalse(adds.startDrain());
        assertTrue(adds.beginAdd("a"));
        assertFalse(adds.reserve("a"));
        adds.abortAdd("a");
        assertFalse(adds.busy("a"));
        assertTrue(adds.startDrain());
    }
}
