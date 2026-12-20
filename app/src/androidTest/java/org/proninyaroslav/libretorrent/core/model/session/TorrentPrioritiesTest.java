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

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.libtorrent4j.AddTorrentParams;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.TorrentBuilder;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentStatus;
import org.libtorrent4j.TcpEndpoint;
import org.libtorrent4j.AlertListener;
import org.libtorrent4j.alerts.Alert;
import org.libtorrent4j.alerts.AlertType;
import org.libtorrent4j.alerts.TorrentAlert;
import org.libtorrent4j.swig.add_torrent_params;
import org.libtorrent4j.swig.error_code;
import org.libtorrent4j.swig.settings_pack;
import org.proninyaroslav.libretorrent.core.model.data.Priority;
import org.proninyaroslav.libretorrent.core.model.data.entity.FastResume;
import org.proninyaroslav.libretorrent.core.model.data.entity.Torrent;
import org.proninyaroslav.libretorrent.core.storage.AppDatabase;
import org.proninyaroslav.libretorrent.core.storage.TorrentRepositoryImpl;
import org.proninyaroslav.libretorrent.core.system.SystemFacadeHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class TorrentPrioritiesTest {
    @Test
    public void selectedFileCompletesFromLoopbackPeer() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File root = new File(context.getCacheDir(), "priority-transfer-" + System.nanoTime());
        File source = new File(root, "seed/data");
        File nested = new File(source, "nested");
        File destination = new File(root, "download");
        assertTrue(nested.mkdirs());
        assertTrue(destination.mkdirs());
        var random = new java.util.Random(491);
        File[] files = {new File(source, "a"), new File(nested, "b")};
        int[] fileSizes = {1024 * 1024 + 123, 1024 * 1024 - 123};
        for (int i = 0; i < files.length; i++) {
            byte[] data = new byte[fileSizes[i]];
            random.nextBytes(data);
            try (var output = new FileOutputStream(files[i])) {
                output.write(data);
            }
        }
        byte[] encoded = new TorrentBuilder().path(source).setPrivate(true)
                .flags(TorrentBuilder.V1_ONLY).pieceSize(16384).generate().entry().bencode();
        var info = new org.libtorrent4j.TorrentInfo(encoded);
        assertEquals(2, info.numFiles());
        int ignoredIndex = info.files().filePath(0).endsWith("/a") ? 0 : 1;
        int selectedIndex = 1 - ignoredIndex;
        assertTrue(info.files().filePath(ignoredIndex).endsWith("/a"));
        assertTrue(info.files().filePath(selectedIndex).endsWith("/nested/b"));
        assertNotEquals("the boundary must share a piece", 0,
                info.files().fileSize(0) % info.pieceLength());
        var settings = new SettingsPack().listenInterfaces("127.0.0.1:0");
        settings.setEnableDht(false);
        settings.setEnableLsd(false);
        settings.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), false);
        settings.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), false);
        var seeder = new SessionManager(false);
        var downloader = new SessionManager(false);
        var db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
        try {
            seeder.start(new SessionParams(settings));
            downloader.start(new SessionParams(settings));
            seeder.download(info, source.getParentFile());
            await("seed complete", () -> {
                var handle = seeder.find(info.infoHash());
                return handle != null && handle.status(true).isSeeding();
            });
            var params = new add_torrent_params();
            params.set_ti(info.swig());
            params.setSave_path(destination.getAbsolutePath());
            params.setFlags(params.getFlags().and_(TorrentFlags.AUTO_MANAGED.or_(TorrentFlags.PAUSED).inv()));
            var error = new error_code();
            var handle = new TorrentHandle(downloader.swig().add_torrent(params, error));
            assertFalse(error.message(), error.failed());
            String id = handle.infoHash().toHex();
            var repo = new TorrentRepositoryImpl(context, db);
            repo.addTorrent(new Torrent(id, Uri.fromFile(destination), "data", false, 0, false, false));
            var task = new TorrentDownloadImpl(downloader, repo, SystemFacadeHelper.getFileSystemFacade(context),
                    new ConcurrentLinkedQueue<>(), id, handle, false);
            await("initial file check", () -> handle.torrentFile() != null
                    && handle.status(true).state() == TorrentStatus.State.DOWNLOADING);
            Priority[] wanted = new Priority[2];
            wanted[ignoredIndex] = Priority.IGNORE;
            wanted[selectedIndex] = Priority.TOP_PRIORITY;
            task.prioritizeFiles(wanted);
            await("native priorities before transfer", () -> Arrays.equals(wanted, task.getFilePriorities()));
            int port = downloader.swig().listen_port();
            assertTrue(port > 0);
            seeder.find(info.infoHash()).swig().connect_peer(new TcpEndpoint("127.0.0.1", port).swig());
            await("selected file completion", () -> handle.status(true).isFinished());
            long downloaded = handle.status(true).totalWantedDone();
            assertTrue(downloaded >= fileSizes[1]);
            assertTrue(downloaded <= fileSizes[1] + info.pieceLength());
            assertArrayEquals(wanted, task.getFilePriorities());
            assertTrue(org.apache.commons.io.FileUtils.contentEquals(
                    files[1], new File(destination, "data/nested/b")));
        } finally {
            seeder.stop();
            downloader.stop();
            db.close();
            org.apache.commons.io.FileUtils.deleteQuietly(root);
        }
    }

    @Test
    public void persistsChangedPrioritiesWithoutFurtherPieceEvents() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File root = new File(context.getCacheDir(), "priority-" + System.nanoTime());
        File data = new File(root, "data");
        File nested = new File(data, "nested");
        assertTrue(nested.mkdirs());
        for (File file : new File[]{new File(data, "a"), new File(nested, "b")}) {
            try (var output = new FileOutputStream(file)) {
                output.write(new byte[32768]);
            }
        }
        byte[] encoded = new TorrentBuilder().path(data).setPrivate(true).generate().entry().bencode();
        var info = new org.libtorrent4j.TorrentInfo(encoded);
        var settings = new SettingsPack().listenInterfaces("");
        for (var option : new settings_pack.bool_types[]{
                settings_pack.bool_types.enable_dht, settings_pack.bool_types.enable_lsd,
                settings_pack.bool_types.enable_upnp, settings_pack.bool_types.enable_natpmp,
                settings_pack.bool_types.enable_outgoing_tcp, settings_pack.bool_types.enable_outgoing_utp}) {
            settings.setBoolean(option.swigValue(), false);
        }
        var session = new SessionManager();
        var db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
        try {
            session.start(new SessionParams(settings));
            var params = new add_torrent_params();
            params.set_ti(info.swig());
            params.setSave_path(root.getAbsolutePath());
            params.setFlags(params.getFlags().and_(TorrentFlags.AUTO_MANAGED.or_(TorrentFlags.PAUSED).inv()));
            var error = new error_code();
            var handle = new TorrentHandle(session.swig().add_torrent(params, error));
            assertFalse(error.message(), error.failed());
            await("initial check", () -> handle.status(true).isSeeding());
            String id = handle.infoHash().toHex();
            var repo = new TorrentRepositoryImpl(context, db);
            repo.addTorrent(new Torrent(id, Uri.fromFile(root), "data", false, 0, false, false));
            var task = new TorrentDownloadImpl(session, repo, SystemFacadeHelper.getFileSystemFacade(context),
                    new ConcurrentLinkedQueue<>(), id, handle, false);
            task.pauseManually();
            await("initial resume data", () -> repo.getFastResumeById(id) != null);
            SystemClock.sleep(500);
            byte[] sentinel = {1, 2, 3};
            repo.addFastResume(new FastResume(id, sentinel));
            Priority[] wanted = {Priority.IGNORE, Priority.TOP_PRIORITY};
            task.prioritizeFiles(wanted);
            await("native priorities", () -> Arrays.equals(wanted, task.getFilePriorities()));
            await("saved changed priorities", () -> {
                FastResume resume = repo.getFastResumeById(id);
                if (resume == null || Arrays.equals(sentinel, resume.data)) {
                    return false;
                }
                try {
                    var node = new org.libtorrent4j.swig.bdecode_node();
                    var decodeError = new error_code();
                    if (org.libtorrent4j.swig.bdecode_node.bdecode(
                            org.libtorrent4j.Vectors.bytes2byte_vector(resume.data), node, decodeError) != 0) {
                        return false;
                    }
                    var restored = org.libtorrent4j.swig.libtorrent.read_resume_data(node, decodeError);
                    return !decodeError.failed() && Arrays.equals(wanted, PriorityConverter.convert(
                            new AddTorrentParams(restored).filePriorities()));
                } catch (RuntimeException e) {
                    return false;
                }
            });
            Priority[] finalWanted = {Priority.TOP_PRIORITY, Priority.IGNORE};
            SystemClock.sleep(300);
            var saves = new CountDownLatch(20);
            var pendingSaves = new AtomicInteger();
            var maxPendingSaves = new AtomicInteger();
            AlertListener saveListener = new AlertListener() {
                @Override
                public int[] types() {
                    return new int[]{AlertType.SAVE_RESUME_DATA.swig()};
                }

                @Override
                public void alert(Alert<?> alert) {
                    if (((TorrentAlert<?>) alert).handle().swig().eq(handle.swig())) {
                        pendingSaves.decrementAndGet();
                        saves.countDown();
                    }
                }
            };
            session.addListener(saveListener);
            for (int i = 0; i < 20; i++) {
                int pending = pendingSaves.incrementAndGet();
                maxPendingSaves.accumulateAndGet(pending, Math::max);
                task.saveResumeData(true);
            }
            assertTrue("save requests did not overlap", maxPendingSaves.get() > 1);
            task.prioritizeFiles(finalWanted);
            await("latest native priorities", () -> Arrays.equals(finalWanted, task.getFilePriorities()));
            assertTrue("overlapping save alerts", saves.await(10, TimeUnit.SECONDS));
            await("latest priorities saved", () -> {
                var resume = repo.getFastResumeById(id);
                var node = new org.libtorrent4j.swig.bdecode_node();
                var decodeError = new error_code();
                if (org.libtorrent4j.swig.bdecode_node.bdecode(
                        org.libtorrent4j.Vectors.bytes2byte_vector(resume.data), node, decodeError) != 0) {
                    return false;
                }
                var restored = org.libtorrent4j.swig.libtorrent.read_resume_data(node, decodeError);
                return !decodeError.failed() && Arrays.equals(finalWanted, PriorityConverter.convert(
                        new AddTorrentParams(restored).filePriorities()));
            });
            SystemClock.sleep(1000);
            session.removeListener(saveListener);
            FastResume saved = repo.getFastResumeById(id);
            var node = new org.libtorrent4j.swig.bdecode_node();
            var decodeError = new error_code();
            assertEquals(0, org.libtorrent4j.swig.bdecode_node.bdecode(
                    org.libtorrent4j.Vectors.bytes2byte_vector(saved.data), node, decodeError));
            var restored = org.libtorrent4j.swig.libtorrent.read_resume_data(node, decodeError);
            assertFalse(decodeError.message(), decodeError.failed());
            var restarted = new SessionManager();
            try {
                restarted.start(new SessionParams(settings));
                var restartError = new error_code();
                var restoredHandle = new TorrentHandle(restarted.swig().add_torrent(restored, restartError));
                assertFalse(restartError.message(), restartError.failed());
                await("restored native priorities", () -> Arrays.equals(finalWanted,
                        PriorityConverter.convert(restoredHandle.filePriorities())));
            } finally {
                restarted.stop();
            }
        } finally {
            session.stop();
            db.close();
            org.apache.commons.io.FileUtils.deleteQuietly(root);
        }
    }

    private static void await(String stage, BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            SystemClock.sleep(20);
        }
        fail(stage);
    }
}
