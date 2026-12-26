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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;

@RunWith(AndroidJUnit4.class)
public class TorrentSessionMagnetTest {
    // This checks path construction only, not metadata retrieval or native crash resolution.
    @Test
    public void magnetSavePathsAreDistinctAndDoNotCreateFiles() throws IOException {
        File first = TorrentSessionImpl.newMagnetSavePath();
        try {
            File second = TorrentSessionImpl.newMagnetSavePath();
            try {
                assertTrue(first.isAbsolute());
                assertTrue(first.getParentFile().isDirectory());
                assertNotEquals(first, second);
                assertFalse("Metadata fetch should not create a file at its save path", first.exists());
                assertFalse(second.exists());
            } finally {
                second.delete();
            }
        } finally {
            first.delete();
        }
    }
}
