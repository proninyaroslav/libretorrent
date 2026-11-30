/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@gmail.com>
 *
 * This file is part of LibreTorrent, distributed under the GNU GPL v3 or later.
 */
package org.proninyaroslav.libretorrent.core.model.session;

import org.junit.Test;
import org.libtorrent4j.TorrentStatus;
import org.proninyaroslav.libretorrent.core.model.data.TorrentStateCode;

import static org.junit.Assert.assertEquals;

public class TorrentRecheckStateTest {
    @Test
    public void checkingTakesPrecedenceOverPauseAndCompletion() {
        assertEquals(TorrentStateCode.CHECKING, TorrentDownloadImpl.stateCodeForStatus(
                TorrentStatus.State.CHECKING_FILES, true, true));
        assertEquals(TorrentStateCode.CHECKING, TorrentDownloadImpl.stateCodeForStatus(
                TorrentStatus.State.CHECKING_RESUME_DATA, true, false));
        assertEquals(TorrentStateCode.CHECKING, TorrentDownloadImpl.stateCodeForStatus(
                TorrentStatus.State.CHECKING_FILES, false, false));
    }

    @Test
    public void pausedAndActiveStatesReturnAfterChecking() {
        assertEquals(TorrentStateCode.PAUSED, TorrentDownloadImpl.stateCodeForStatus(
                TorrentStatus.State.SEEDING, true, true));
        assertEquals(TorrentStateCode.PAUSED, TorrentDownloadImpl.stateCodeForStatus(
                TorrentStatus.State.DOWNLOADING, true, false));
        assertEquals(TorrentStateCode.SEEDING, TorrentDownloadImpl.stateCodeForStatus(
                TorrentStatus.State.SEEDING, false, true));
        assertEquals(TorrentStateCode.DOWNLOADING, TorrentDownloadImpl.stateCodeForStatus(
                TorrentStatus.State.DOWNLOADING, false, false));
    }
}
