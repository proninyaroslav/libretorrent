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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.libtorrent4j.AnnounceEntry;
import org.libtorrent4j.BDecodeNode;
import org.libtorrent4j.Entry;
import org.libtorrent4j.swig.add_torrent_params;
import org.libtorrent4j.swig.error_code;
import org.proninyaroslav.libretorrent.core.RepositoryHelper;
import org.proninyaroslav.libretorrent.core.system.SystemFacadeHelper;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RunWith(AndroidJUnit4.class)
public class TorrentSessionTrackerTest {
    private static final String TRACKER = "https://primary.example/announce";
    private static final String DEFAULT_TRACKER = "https://default.example/announce";
    private TorrentSessionImpl session;

    @Before
    public void createSessionWrapperWithoutStartingIt() {
        Context context = ApplicationProvider.getApplicationContext();
        session = new TorrentSessionImpl(RepositoryHelper.getTorrentRepository(context),
                SystemFacadeHelper.getFileSystemFacade(context), SystemFacadeHelper.getSystemFacade(context),
                context);
        session.setDefaultTrackersList(new String[]{DEFAULT_TRACKER});
    }

    @Test
    public void mergedTrackersKeepTheirOriginalTier() {
        String mirror = "https://mirror.example/announce";
        String fallback = "https://backup.example/announce";
        var metadata = Entry.fromMap(Map.of("announce-list", List.of(List.of(TRACKER, mirror), List.of(fallback))));
        var trackers = session.extractTrackers(BDecodeNode.bdecode(metadata.bencode()).swig(), false);
        var tiers = trackers.stream().collect(Collectors.toMap(AnnounceEntry::url, AnnounceEntry::tier));

        assertEquals(Map.of(TRACKER, 0, mirror, 0, fallback, 1), tiers);
    }

    @Test
    public void privateMetadataKeepsOnlyItsOwnTrackers() {
        var params = loadParams(true);

        session.addDefaultTrackers(params);

        assertEquals(List.of(TRACKER), params.getTrackers());
    }

    @Test
    public void publicMetadataKeepsDefaultTrackers() {
        var params = loadParams(false);

        session.addDefaultTrackers(params);

        assertEquals(List.of(TRACKER, DEFAULT_TRACKER), params.getTrackers());
    }

    @Test
    public void requestedDefaultTrackersAreAvailableBeforeMetadata() {
        var params = new add_torrent_params();

        session.addDefaultTrackers(params);

        assertEquals(List.of(DEFAULT_TRACKER), params.getTrackers());
    }

    private static add_torrent_params loadParams(boolean isPrivate) {
        // One piece with a dummy hash. Only the metadata is parsed in these tests.
        String bencode = "d8:announce" + TRACKER.length() + ":" + TRACKER
                + "4:infod6:lengthi1e4:name4:test12:piece lengthi16384e6:pieces20:01234567890123456789"
                + (isPrivate ? "7:privatei1e" : "") + "ee";
        var data = BDecodeNode.bdecode(bencode.getBytes(StandardCharsets.US_ASCII));
        var error = new error_code();
        var params = add_torrent_params.load_torrent_parsed(data.swig(), error);

        assertFalse(error.message(), error.failed());
        return params;
    }
}
