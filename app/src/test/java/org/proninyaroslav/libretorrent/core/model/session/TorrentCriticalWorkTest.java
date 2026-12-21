/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@gmail.com>
 * Copyright (C) 2019, 2020 Yaroslav Pronin <proninyaroslav@mail.ru>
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

import static org.junit.Assert.*;

public class TorrentCriticalWorkTest {
    @Test
    public void stopWaitsForOneFollowUpSaveAndMove() {
        var work = new TorrentCriticalWork();
        assertTrue(work.beginSave(false));
        var stop = work.awaitIdle().test();
        for (int i = 0; i < 20; i++)
            assertFalse(work.beginSave(true));
        assertTrue(work.finishSave(true));
        stop.assertNotComplete();
        work.setMoving(true);
        assertFalse(work.finishSave(true));
        stop.assertNotComplete();
        work.setMoving(false);
        stop.assertComplete();
    }

    @Test
    public void periodicRequestsDoNotExtendPendingSave() {
        var work = new TorrentCriticalWork();
        assertTrue(work.beginSave(true));
        assertFalse(work.beginSave(false));
        assertFalse(work.finishSave(true));
        work.awaitIdle().test().assertComplete();
        assertTrue(work.beginSave(false));
    }
    @Test
    public void finalSaveRetriesFailureAndWaitsForSuccess() {
        var work = new TorrentCriticalWork();
        assertTrue(work.beginSave(true));
        assertFalse(work.beginFinalSave());
        var stop = work.awaitIdle().test();
        assertTrue(work.finishSave(false));
        assertTrue(work.finishSave(false));
        stop.assertNotComplete();
        assertFalse(work.finishSave(true));
        stop.assertComplete();
    }


    @Test
    public void finalSaveReportsFailureAfterOneRetry() {
        var work = new TorrentCriticalWork();
        assertTrue(work.beginFinalSave());
        var stop = work.awaitIdle().test();
        assertTrue(work.finishSave(false));
        stop.assertNotComplete();
        assertFalse(work.finishSave(false));
        stop.assertError(IllegalStateException.class);
    }
}
