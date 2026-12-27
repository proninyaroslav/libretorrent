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

package org.proninyaroslav.libretorrent.core.settings;

import static org.junit.Assert.*;

import org.junit.Test;
import org.proninyaroslav.libretorrent.core.model.data.preferences.PrefTheme;

public class ThemePreferenceTest {
    @Test
    public void decodesLegacyBlackAsDarkAndMarksForMigration() {
        var decoded = ThemePreference.decode("{\"id\":3,\"type\":\"black\"}");
        assertTrue(decoded.theme() instanceof PrefTheme.Dark);
        assertEquals(2, decoded.theme().getId());
        assertTrue(decoded.legacyBlack());
    }

    @Test
    public void preservesCurrentThemeTypesWithoutMigration() {
        for (var theme : new PrefTheme[]{new PrefTheme.System(), new PrefTheme.Light(), new PrefTheme.Dark()}) {
            var decoded = ThemePreference.decode(ThemePreference.encode(theme));
            assertEquals(theme.getClass(), decoded.theme().getClass());
            assertEquals(theme.getId(), decoded.theme().getId());
            assertFalse(decoded.legacyBlack());
        }
    }

    @Test
    public void normalizesInconsistentThemeIds() {
        String[] types = {"system", "light", "dark"};
        PrefTheme[] themes = {new PrefTheme.System(), new PrefTheme.Light(), new PrefTheme.Dark()};
        for (int i = 0; i < types.length; i++) {
            for (int id : new int[]{-1, 0, 1, 2, 3, 999}) {
                String json = "{\"type\":\"" + types[i] + "\",\"id\":" + id + "}";
                var decoded = ThemePreference.decode(json);
                assertEquals(json, themes[i].getClass(), decoded.theme().getClass());
                assertEquals(json, themes[i].getId(), decoded.theme().getId());
                assertFalse(json, decoded.legacyBlack());
            }
        }
    }

    @Test
    public void fallsBackToSystemForInvalidValues() {
        for (String json : new String[]{null, "null", "{}", "{\"type\":\"unknown\"}",
                "{\"type\":\"future\"}", "{\"type\":\"black\"", "[]", "not json"}) {
            var decoded = ThemePreference.decode(json);
            assertTrue("Failed for " + json, decoded.theme() instanceof PrefTheme.System);
            assertFalse(decoded.legacyBlack());
        }
    }
}
