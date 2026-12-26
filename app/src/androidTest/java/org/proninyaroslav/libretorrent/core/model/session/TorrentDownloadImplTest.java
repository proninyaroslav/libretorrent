/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@gmail.com>
 * Copyright (C) 2018, 2019 Yaroslav Pronin <proninyaroslav@mail.ru>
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
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.libtorrent4j.AddTorrentParams;
import org.libtorrent4j.Priority;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.TcpEndpoint;
import org.libtorrent4j.TorrentBuilder;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentStatus;
import org.libtorrent4j.Vectors;
import org.libtorrent4j.swig.add_torrent_params;
import org.libtorrent4j.swig.bdecode_node;
import org.libtorrent4j.swig.error_code;
import org.libtorrent4j.swig.libtorrent;
import org.libtorrent4j.swig.settings_pack;
import org.proninyaroslav.libretorrent.core.model.data.entity.FastResume;
import org.proninyaroslav.libretorrent.core.model.data.entity.Torrent;
import org.proninyaroslav.libretorrent.core.storage.AppDatabase;
import org.proninyaroslav.libretorrent.core.storage.TorrentRepositoryImpl;
import org.proninyaroslav.libretorrent.core.system.SystemFacadeHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class TorrentDownloadImplTest
{
    @Test
    public void getFileIndicesBep53Test()
    {
        String baseMagnet = "magnet:?xt=urn:btih:cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd&so=";
        final int n = 100;
        final int indicesLen = 100;
        Random rand = new Random();

        for (int i = 0; i < n; i++) {
            Priority[] expectedPriorities = rand
                            .ints(indicesLen, Priority.IGNORE.swig(), Priority.TWO.swig())
                            .mapToObj(Priority::fromSwig)
                            .toArray(Priority[]::new);

            String indicesStr = TorrentDownloadImpl.getFileIndicesBep53(expectedPriorities);
            AddTorrentParams params = null;
            try {
                params = AddTorrentParams.parseMagnetUri(baseMagnet + indicesStr);

            } catch (IllegalArgumentException e) {
                fail(e.getMessage());
            }

            Priority[] actualPriorities = params.filePriorities();
            boolean equal = true;
            for (int j = 0; j < actualPriorities.length; j++) {
                if (expectedPriorities[j].swig() != actualPriorities[j].swig()) {
                    equal = false;
                    break;
                }
            }

            assertFalse("expected: " + Arrays.toString(expectedPriorities) + "\n" +
                    "actual: " + "[" + indicesStr + "]; " + Arrays.toString(actualPriorities), equal);
        }
    }

    @Test
    public void checkpointUploadWithoutPieceEvents() throws Exception {
        verifyUploadRestore(false);
    }

    @Test
    public void stopSavesUploadInsideCheckpointInterval() throws Exception {
        verifyUploadRestore(true);
    }

    private void verifyUploadRestore(boolean stop) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File root = new File(context.getCacheDir(), "checkpoint-" + System.nanoTime());
        File source = new File(root, "seed/data");
        File destination = new File(root, "download");
        assertTrue(source.getParentFile().mkdirs());
        assertTrue(destination.mkdirs());
        byte[] content = new byte[1024 * 1024];
        new Random(496).nextBytes(content);
        try (var output = new FileOutputStream(source)) {
            output.write(content);
        }
        byte[] encoded = new TorrentBuilder().path(source).setPrivate(true)
                .flags(TorrentBuilder.V1_ONLY).pieceSize(16384).generate().entry().bencode();
        var info = new org.libtorrent4j.TorrentInfo(encoded);
        var settings = new SettingsPack().listenInterfaces("127.0.0.1:0");
        settings.setEnableDht(false);
        settings.setEnableLsd(false);
        settings.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), false);
        settings.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), false);
        var seeder = new SessionManager(false);
        var downloader = new SessionManager(false);
        String probe = InstrumentationRegistry.getArguments().getString("checkpointProbe");
        boolean disk = "before".equals(probe) || "after".equals(probe);
        if (disk)
            context.deleteDatabase("checkpoint-test.db");
        var db = (disk ? Room.databaseBuilder(context, AppDatabase.class, "checkpoint-test.db")
                : Room.inMemoryDatabaseBuilder(context, AppDatabase.class)).build();
        var peerDb = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
        try {
            seeder.start(new SessionParams(settings));
            downloader.start(new SessionParams(settings));
            seeder.download(info, source.getParentFile());
            await("seed complete", () -> {
                var handle = seeder.find(info.infoHash());
                return handle != null && handle.status(true).isSeeding();
            });
            var handle = seeder.find(info.infoHash());
            String id = handle.infoHash().toHex();
            var failNextWrite = new java.util.concurrent.atomic.AtomicBoolean();
            var failedWrites = new java.util.concurrent.atomic.AtomicInteger();
            var repo = new TorrentRepositoryImpl(context, db) {
                @Override
                public void addFastResume(FastResume resume) {
                    if (failNextWrite.get() && decode(resume).getTotal_uploaded() > 0
                            && failNextWrite.compareAndSet(true, false)) {
                        failedWrites.incrementAndGet();
                        throw new android.database.sqlite.SQLiteException("Injected Room write failure");
                    }
                    super.addFastResume(resume);
                }
            };
            repo.addTorrent(new Torrent(id, Uri.fromFile(source.getParentFile()), "data", false, 0, false, false));
            var task = new TorrentDownloadImpl(seeder, repo, SystemFacadeHelper.getFileSystemFacade(context),
                    new ConcurrentLinkedQueue<>(), id, handle, false);
            task.saveResumeData(true);
            await("initial snapshot", () -> repo.getFastResumeById(id) != null);
            assertEquals(0, decode(repo.getFastResumeById(id)).getTotal_uploaded());
            var params = new add_torrent_params();
            params.set_ti(info.swig());
            params.setSave_path(destination.getAbsolutePath());
            params.setFlags(params.getFlags().and_(TorrentFlags.AUTO_MANAGED.or_(TorrentFlags.PAUSED).inv()));
            var addError = new error_code();
            var peer = new TorrentHandle(downloader.swig().add_torrent(params, addError));
            assertFalse(addError.message(), addError.failed());
            await("downloader ready", () -> peer.status(true).state() == TorrentStatus.State.DOWNLOADING);
            var peerRepo = new TorrentRepositoryImpl(context, peerDb);
            peerRepo.addTorrent(new Torrent(id, Uri.fromFile(destination), "data", false, 0, false, false));
            var peerTask = new TorrentDownloadImpl(downloader, peerRepo, SystemFacadeHelper.getFileSystemFacade(context),
                    new ConcurrentLinkedQueue<>(), id, peer, false);
            handle.swig().connect_peer(new TcpEndpoint("127.0.0.1", downloader.swig().listen_port()).swig());
            await("transfer finished", () -> peer.status(true).isSeeding());
            await("upload accounted", () -> handle.status(true).allTimeUpload() >= content.length);
            long uploaded = handle.status(true).allTimeUpload();
            if ("before".equals(probe)) {
                assertEquals(0, decode(repo.getFastResumeById(id)).getTotal_uploaded());
                android.os.Process.killProcess(android.os.Process.myPid());
                fail("Process must exit before the checkpoint");
            }
            long start = SystemClock.elapsedRealtime();
            if (stop) {
                assertEquals(0, decode(repo.getFastResumeById(id)).getTotal_uploaded());
                failNextWrite.set(true);
                assertTrue(task.requestStop().blockingAwait(5, TimeUnit.SECONDS));
                assertEquals(1, failedWrites.get());
            }
            while (!stop && SystemClock.elapsedRealtime() - start < 15000
                    && decode(repo.getFastResumeById(id)).getTotal_uploaded() != uploaded) {
                SystemClock.sleep(100);
            }
            var saved = decode(repo.getFastResumeById(id));
            assertEquals(uploaded, saved.getTotal_uploaded());
            if (disk) {
                android.os.Process.killProcess(android.os.Process.myPid());
                fail("Process must exit after committing the checkpoint");
            }
            assertTrue(peerTask.requestStop().blockingAwait(5, TimeUnit.SECONDS));
            long downloaded = peer.status(true).allTimeDownload();
            assertTrue(downloaded >= content.length);
            var peerSaved = decode(peerRepo.getFastResumeById(id));
            assertEquals(downloaded, peerSaved.getTotal_downloaded());
            seeder.stop();
            downloader.stop();
            assertRestoredCounters(settings, saved);
            assertRestoredCounters(settings, peerSaved);
        } finally {
            seeder.stop();
            downloader.stop();
            db.close();
            peerDb.close();
            org.apache.commons.io.FileUtils.deleteQuietly(root);
        }
    }

    @Test
    public void restoreDiskCheckpointInNewProcess() {
        String probe = InstrumentationRegistry.getArguments().getString("checkpointProbe");
        org.junit.Assume.assumeTrue("before".equals(probe) || "after".equals(probe));
        Context context = ApplicationProvider.getApplicationContext();
        var db = Room.databaseBuilder(context, AppDatabase.class, "checkpoint-test.db").build();
        try {
            var repo = new TorrentRepositoryImpl(context, db);
            var saved = decode(repo.getFastResumeById(repo.getAllTorrents().get(0).id));
            assertEquals("before".equals(probe) ? 0 : 1024 * 1024, saved.getTotal_uploaded());
            var settings = new SettingsPack().listenInterfaces("127.0.0.1:0");
            settings.setEnableDht(false);
            settings.setEnableLsd(false);
            settings.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), false);
            settings.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), false);
            assertRestoredCounters(settings, saved);
        } finally {
            db.close();
        }
    }

    private static void assertRestoredCounters(SettingsPack settings, add_torrent_params saved) {
        var restarted = new SessionManager();
        try {
            restarted.start(new SessionParams(settings));
            var error = new error_code();
            var restored = new TorrentHandle(restarted.swig().add_torrent(saved, error));
            assertFalse(error.message(), error.failed());
            var first = restored.status(true);
            assertEquals(saved.getTotal_uploaded(), first.allTimeUpload());
            assertEquals(saved.getTotal_downloaded(), first.allTimeDownload());
        } finally {
            restarted.stop();
        }
    }

    private static add_torrent_params decode(FastResume resume) {
        var node = new bdecode_node();
        var error = new error_code();
        var buffer = Vectors.bytes2byte_vector(resume.data);
        assertEquals(0, bdecode_node.bdecode(buffer, node, error));
        var params = libtorrent.read_resume_data(node, error);
        assertFalse(error.message(), error.failed());
        return params;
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
