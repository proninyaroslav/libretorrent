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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.proninyaroslav.libretorrent.R;
import org.proninyaroslav.libretorrent.core.model.data.preferences.PrefTheme;

@RunWith(AndroidJUnit4.class)
public class SettingsRepositoryImplTest {
    @Test
    public void readSessionSettingsRestoresSavedDownloadLimit() {
        var repository = new SettingsRepositoryImpl(ApplicationProvider.getApplicationContext());
        int originalLimit = repository.maxDownloadSpeedLimit();
        int savedLimit = 128 * 1024;

        try {
            repository.maxDownloadSpeedLimit(savedLimit);

            var reloaded = new SettingsRepositoryImpl(ApplicationProvider.getApplicationContext());
            assertEquals(savedLimit, reloaded.readSessionSettings().downloadRateLimit);
            repository.maxDownloadSpeedLimit(0);
            assertEquals(0, reloaded.readSessionSettings().downloadRateLimit);
        } finally {
            repository.maxDownloadSpeedLimit(originalLimit);
        }
    }

    @Test
    public void migratesLegacyBlackThemeAndPersistsBothSettings() {
        Context context = ApplicationProvider.getApplicationContext();
        var preferences = PreferenceManager.getDefaultSharedPreferences(context);
        var themeKey = context.getString(R.string.pref_key_theme);
        var blackKey = context.getString(R.string.pref_key_theme_black_backgrounds);
        var originalTheme = preferences.getString(themeKey, null);
        boolean hadBlack = preferences.contains(blackKey);
        boolean originalBlack = preferences.getBoolean(blackKey, false);
        try {
            preferences.edit().putString(themeKey, "{\"type\":\"black\",\"id\":3}")
                    .putBoolean(blackKey, false).apply();
            var repository = new SettingsRepositoryImpl(context);
            assertTrue(repository.theme() instanceof PrefTheme.Dark);
            assertTrue(repository.blackBackgrounds());
            assertFalse(ThemePreference.decode(preferences.getString(themeKey, null)).legacyBlack());

            var reloaded = new SettingsRepositoryImpl(context);
            assertTrue(reloaded.theme() instanceof PrefTheme.Dark);
            assertTrue(reloaded.blackBackgrounds());
            reloaded.blackBackgrounds(false);
            assertTrue(reloaded.theme() instanceof PrefTheme.Dark);
            assertFalse(reloaded.blackBackgrounds());

            preferences.edit().putString(themeKey, "{\"type\":\"unknown\"}").apply();
            assertTrue(reloaded.theme() instanceof PrefTheme.System);
            assertFalse(reloaded.blackBackgrounds());
            preferences.edit().putInt(themeKey, 3).apply();
            assertTrue(reloaded.theme() instanceof PrefTheme.System);
        } finally {
            var editor = preferences.edit();
            if (originalTheme == null) {
                editor.remove(themeKey);
            } else {
                editor.putString(themeKey, originalTheme);
            }
            if (hadBlack) {
                editor.putBoolean(blackKey, originalBlack);
            } else {
                editor.remove(blackKey);
            }
            editor.apply();
        }
    }
}
