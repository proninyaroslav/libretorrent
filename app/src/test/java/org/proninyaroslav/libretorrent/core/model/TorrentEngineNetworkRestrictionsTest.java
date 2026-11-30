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

package org.proninyaroslav.libretorrent.core.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TorrentEngineNetworkRestrictionsTest {
    @Test
    public void unmeteredConnectionDoesNotOverrideRoamingRestriction() {
        assertTrue(TorrentEngine.shouldPauseForNetwork(true, true, () -> true, () -> false));
    }

    @Test
    public void meteredConnectionPausesEvenWhenNotRoaming() {
        assertTrue(TorrentEngine.shouldPauseForNetwork(true, true, () -> false, () -> true));
    }

    @Test
    public void unmeteredConnectionWithoutRoamingContinues() {
        assertFalse(TorrentEngine.shouldPauseForNetwork(true, true, () -> false, () -> false));
    }
}
