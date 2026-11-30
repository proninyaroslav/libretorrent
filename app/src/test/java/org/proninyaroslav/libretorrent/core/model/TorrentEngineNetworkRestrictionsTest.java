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

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.ArrayList;
import java.util.Collection;

@RunWith(Parameterized.class)
public class TorrentEngineNetworkRestrictionsTest {
    @Parameterized.Parameters(name = "roamingRestriction={0}, unmeteredOnly={1}, roaming={2}, metered={3}")
    public static Collection<Object[]> combinations() {
        Collection<Object[]> cases = new ArrayList<>();
        for (boolean roamingRestriction : new boolean[]{false, true})
            for (boolean unmeteredOnly : new boolean[]{false, true})
                for (boolean roaming : new boolean[]{false, true})
                    for (boolean metered : new boolean[]{false, true})
                        cases.add(new Object[]{roamingRestriction, unmeteredOnly, roaming, metered});
        return cases;
    }

    private final boolean roamingRestriction;
    private final boolean unmeteredOnly;
    private final boolean roaming;
    private final boolean metered;

    public TorrentEngineNetworkRestrictionsTest(boolean roamingRestriction, boolean unmeteredOnly,
                                                boolean roaming, boolean metered) {
        this.roamingRestriction = roamingRestriction;
        this.unmeteredOnly = unmeteredOnly;
        this.roaming = roaming;
        this.metered = metered;
    }

    @Test
    public void pausesWhenAnyEnabledRestrictionApplies() {
        boolean expected = (roamingRestriction && roaming) || (unmeteredOnly && metered);
        assertEquals(expected, TorrentEngine.shouldPauseForNetwork(
                roamingRestriction, unmeteredOnly, () -> roaming, () -> metered));
    }
}
