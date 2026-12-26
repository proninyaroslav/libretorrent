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

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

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
}
