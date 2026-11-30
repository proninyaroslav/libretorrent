/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@gmail.com>
 *
 * This file is part of LibreTorrent, distributed under the GNU GPL v3 or later.
 */
package org.proninyaroslav.libretorrent.core.model.session;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.libtorrent4j.AlertListener;
import org.libtorrent4j.LibTorrent;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.TorrentStatus;
import org.libtorrent4j.alerts.Alert;
import org.libtorrent4j.alerts.AlertType;
import org.libtorrent4j.swig.add_torrent_params;
import org.libtorrent4j.swig.error_code;
import org.libtorrent4j.swig.settings_pack;
import org.libtorrent4j.swig.torrent_flags_t;
import org.proninyaroslav.libretorrent.core.model.data.TorrentStateCode;
import org.proninyaroslav.libretorrent.core.model.data.entity.Torrent;
import org.proninyaroslav.libretorrent.core.storage.AppDatabase;
import org.proninyaroslav.libretorrent.core.storage.TorrentRepositoryImpl;
import org.proninyaroslav.libretorrent.core.system.SystemFacadeHelper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

public class TorrentForceRecheckTest {
    private static final int PIECE_SIZE = 16 * 1024;

    @Test
    public void rechecksCompleteTorrentAndKeepsManualPause() throws Exception {
        verifyRecheck(true, false, false);
    }

    @Test
    public void rechecksPartialTorrentAfterGlobalPauseAndKeepsManualPause() throws Exception {
        verifyRecheck(true, true, true);
    }

    @Test
    public void rechecksActivePartialTorrentWithoutPausingIt() throws Exception {
        verifyRecheck(false, true, false);
    }

    @Test
    public void recoversCheckAlreadyWaitingOnManualPause() throws Exception {
        verifyRecheck(true, true, false, true);
    }

    @Test
    public void activeTorrentWaitsForGlobalResume() throws Exception {
        verifyRecheck(false, true, true);
    }

    private void verifyRecheck(boolean manuallyPaused, boolean partial, boolean globallyPaused)
            throws Exception {
        verifyRecheck(manuallyPaused, partial, globallyPaused, false);
    }

    @Test
    public void repeatedAutomaticPauseDoesNotLoseManualRecheck() throws Exception {
        verifyRecheck(true, true, false, false, true);
    }

    private void verifyRecheck(boolean manuallyPaused, boolean partial, boolean globallyPaused,
                               boolean alreadyChecking) throws Exception {
        verifyRecheck(manuallyPaused, partial, globallyPaused, alreadyChecking, false);
    }

    private void verifyRecheck(boolean manuallyPaused, boolean partial, boolean globallyPaused,
                               boolean alreadyChecking, boolean repeatPause)
            throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File directory = new File(context.getCacheDir(), "recheck-" + System.nanoTime());
        assertTrue(directory.mkdir());
        File payload = new File(directory, "payload");
        var session = new SessionManager();
        var db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
        try {
            try {
                byte[] piece = new byte[PIECE_SIZE];
                int pieceCount = repeatPause ? 16384 : 2;
                try (var output = new FileOutputStream(payload)) {
                    for (int i = 0; i < pieceCount; i++)
                        output.write(piece);
                }
                TorrentInfo info = createMetainfo(piece, pieceCount);
                var settings = new SettingsPack().listenInterfaces("");
                for (var setting : new settings_pack.bool_types[]{
                        settings_pack.bool_types.enable_dht, settings_pack.bool_types.enable_lsd,
                        settings_pack.bool_types.enable_upnp, settings_pack.bool_types.enable_natpmp,
                        settings_pack.bool_types.enable_outgoing_tcp, settings_pack.bool_types.enable_outgoing_utp}) {
                    settings.setBoolean(setting.swigValue(), false);
                }
                session.start(new SessionParams(settings));
                var params = new add_torrent_params();
                params.set_ti(info.swig());
                params.setSave_path(directory.getAbsolutePath());
                params.setFlags(params.getFlags().and_(TorrentFlags.AUTO_MANAGED.or_(TorrentFlags.PAUSED).inv()));
                var error = new error_code();
                var handle = new TorrentHandle(session.swig().add_torrent(params, error));
                assertFalse(error.message(), error.failed());
                await("initial check", () -> handle.status(true).isSeeding());

                String id = handle.infoHash().toHex();
                var repo = new TorrentRepositoryImpl(context, db);
                repo.addTorrent(new Torrent(id, Uri.fromFile(directory), payload.getName(), false, 0, false, false));
                var task = new TorrentDownloadImpl(session, repo, SystemFacadeHelper.getFileSystemFacade(context),
                        new ConcurrentLinkedQueue<>(), id, handle, false);
                if (manuallyPaused) {
                    task.pauseManually();
                    await("manual pause", () -> hasFlag(handle, TorrentFlags.PAUSED));
                }
                if (partial) {
                    try (var file = new RandomAccessFile(payload, "rw")) {
                        file.seek(PIECE_SIZE);
                        file.write(1);
                    }
                }
                if (globallyPaused) {
                    session.pause();
                    await("global pause", session::isPaused);
                }

                var checked = new CountDownLatch(1);
                session.addListener(new AlertListener() {
                    @Override
                    public int[] types() {
                        return new int[]{AlertType.TORRENT_CHECKED.swig()};
                    }

                    @Override
                    public void alert(Alert<?> alert) {
                        checked.countDown();
                    }
                });
                if (alreadyChecking) {
                    handle.forceRecheck();
                    await("native check blocked by manual pause",
                            () -> handle.status(true).state() == TorrentStatus.State.CHECKING_FILES);
                    assertEquals(TorrentStateCode.PAUSED, task.getStateCode());
                    task.resume();
                    SystemClock.sleep(300);
                    assertTrue("automatic resume must preserve manual pause", hasFlag(handle, TorrentFlags.PAUSED));
                    assertEquals(TorrentStatus.State.CHECKING_FILES, handle.status(true).state());
                }
                task.forceRecheck();
                if (repeatPause) {
                    await("recheck resumed with stop-when-ready",
                            () -> hasFlag(handle, TorrentFlags.STOP_WHEN_READY));
                    task.pause();
                    await("first automatic pause", () -> hasFlag(handle, TorrentFlags.PAUSED));
                    task.pause();
                    task.resume();
                }
                if (globallyPaused) {
                    await("waiting for global resume",
                            () -> handle.status(true).state() == TorrentStatus.State.CHECKING_FILES);
                    task.forceRecheck();
                    assertTrue(session.isPaused());
                    assertEquals(TorrentStateCode.PAUSED, task.getStateCode());
                    assertEquals(1, checked.getCount());
                    if (manuallyPaused) {
                        await("stop-when-ready armed",
                                () -> hasFlag(handle, TorrentFlags.STOP_WHEN_READY));
                        // Replace any earlier snapshot with a sentinel. Only a new save
                        // can replace it before the assertions below.
                        byte[] sentinel = new byte[]{1, 2, 3};
                        repo.addFastResume(new org.proninyaroslav.libretorrent.core.model.data.entity.FastResume(id, sentinel));
                        var savedEvent = new CountDownLatch(1);
                        session.addListener(new AlertListener() {
                            @Override
                            public int[] types() {
                                return new int[]{AlertType.SAVE_RESUME_DATA.swig()};
                            }

                            @Override
                            public void alert(Alert<?> alert) {
                                savedEvent.countDown();
                            }
                        });
                        task.saveResumeData(true);
                        assertTrue("resume data alert", savedEvent.await(8, TimeUnit.SECONDS));
                        await("new resume data stored", () -> {
                            var saved = repo.getFastResumeById(id);
                            return saved != null && !java.util.Arrays.equals(sentinel, saved.data);
                        });
                        var buffer = org.libtorrent4j.Vectors.bytes2byte_vector(repo.getFastResumeById(id).data);
                        var node = new org.libtorrent4j.swig.bdecode_node();
                        var decodeError = new error_code();
                        assertEquals(0, org.libtorrent4j.swig.bdecode_node.bdecode(buffer, node, decodeError));
                        var restored = org.libtorrent4j.swig.libtorrent.read_resume_data(node, decodeError);
                        assertFalse(decodeError.message(), decodeError.failed());
                        assertTrue(restored.getFlags().and_(TorrentFlags.PAUSED).non_zero());
                        assertFalse(restored.getFlags().and_(TorrentFlags.STOP_WHEN_READY).non_zero());

                        var restarted = new SessionManager();
                        try {
                            restarted.start(new SessionParams(settings));
                            var restartError = new error_code();
                            var restoredHandle = new TorrentHandle(restarted.swig().add_torrent(restored, restartError));
                            assertFalse(restartError.message(), restartError.failed());
                            await("paused after restart", () -> hasFlag(restoredHandle, TorrentFlags.PAUSED));
                            assertTrue(repo.getTorrentById(id).manuallyPaused);
                        } finally {
                            restarted.stop();
                        }
                    }
                    task.pause();
                    await("automatic pause", () -> hasFlag(handle, TorrentFlags.PAUSED));
                    task.resume();
                    session.resume();
                }
                assertTrue("Force recheck did not finish with native " + LibTorrent.version()
                                + " (" + LibTorrent.revision() + ")",
                        checked.await(8, TimeUnit.SECONDS));
                assertEquals(partial ? pieceCount - 1 : pieceCount, handle.status(true).numPieces());
                assertEquals(manuallyPaused, hasFlag(handle, TorrentFlags.PAUSED));
                assertFalse(hasFlag(handle, TorrentFlags.STOP_WHEN_READY));
                assertEquals(manuallyPaused, repo.getTorrentById(id).manuallyPaused);
                assertEquals(manuallyPaused ? TorrentStateCode.PAUSED : TorrentStateCode.DOWNLOADING,
                        task.getStateCode());
                assertEquals(0, handle.status(true).totalPayloadDownload());
                assertEquals(0, handle.status(true).totalPayloadUpload());
            } finally {
                session.stop();
            }
        } finally {
            db.close();
            payload.delete();
            directory.delete();
        }
    }

    private static TorrentInfo createMetainfo(byte[] piece, int pieceCount) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-1").digest(piece);
        var data = new ByteArrayOutputStream();
        data.write(("d4:infod6:lengthi" + (long) PIECE_SIZE * pieceCount + "e4:name7:payload12:piece lengthi"
                + PIECE_SIZE + "e6:pieces" + (20 * pieceCount) + ":").getBytes(StandardCharsets.US_ASCII));
        for (int i = 0; i < pieceCount; i++)
            data.write(hash);
        data.write("ee".getBytes(StandardCharsets.US_ASCII));
        return TorrentInfo.bdecode(data.toByteArray());
    }

    private static boolean hasFlag(TorrentHandle handle, torrent_flags_t flag) {
        return handle.status(true).flags().and_(flag).non_zero();
    }

    private static void await(String description, BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 8000;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(20);
        }
        assertTrue(description, condition.getAsBoolean());
    }
}
