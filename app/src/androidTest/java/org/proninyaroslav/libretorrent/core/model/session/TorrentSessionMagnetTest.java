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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.net.Uri;

import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStore;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.apache.commons.io.FileUtils;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.TcpEndpoint;
import org.libtorrent4j.swig.settings_pack;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.swig.add_torrent_params;
import org.libtorrent4j.swig.libtorrent;
import org.proninyaroslav.libretorrent.core.RepositoryHelper;
import org.proninyaroslav.libretorrent.core.model.AddTorrentParams;
import org.proninyaroslav.libretorrent.core.model.TorrentEngine;
import org.proninyaroslav.libretorrent.ui.addtorrent.AddTorrentViewModel;
import org.proninyaroslav.libretorrent.core.model.data.Priority;
import org.proninyaroslav.libretorrent.core.settings.SessionSettings;
import org.proninyaroslav.libretorrent.core.system.SystemFacadeHelper;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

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

    // Two aligned files, three pieces. Only the info dictionary is available over ut_metadata.
    private static TorrentInfo fixture(boolean v1, boolean v2) {
        String tree = "9:file treed1:ad0:d6:lengthi32768e11:pieces root32:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaee"
                + "1:bd0:d6:lengthi16384e11:pieces root32:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbeee";
        String files = "5:filesld6:lengthi32768e4:pathl1:aeed6:lengthi16384e4:pathl1:beee";
        String pieces = "6:pieces60:012345678901234567890123456789012345678901234567890123456789";
        String data = "d4:infod" + (v2 ? tree : "") + (v1 ? files : "")
                + (v2 ? "12:meta versioni2e" : "") + "4:name4:test12:piece lengthi16384e"
                + (v1 ? pieces : "") + "ee";
        return TorrentInfo.bdecode(data.getBytes(StandardCharsets.US_ASCII));
    }

    private static String magnetUri(TorrentInfo ti) {
        String v1 = ti.hasV1() ? "xt=urn:btih:" + ti.infoHashes().getV1().toHex() : "";
        String v2 = ti.hasV2() ? "xt=urn:btmh:1220" + ti.swig().info_hashes().getV2().to_hex() : "";
        return "magnet:?" + v1 + (ti.hasV1() && ti.hasV2() ? "&" : "") + v2;
    }

    @Test
    public void previewWithoutPieceLayers() throws Exception {
        for (int version = 0; version <= 2; version++) {
            var ti = fixture(version != 2, version != 1);
            assertEquals(version != 2, ti.hasV1());
            assertEquals(version != 1, ti.hasV2());
            var params = new add_torrent_params();
            params.set_ti(ti.swig());
            if (ti.hasV2()) {
                org.junit.Assert.assertThrows(RuntimeException.class,
                        () -> libtorrent.write_torrent_file_buf_ex(params));
            }
            var preview = new MagnetPreview(magnetUri(ti));
            preview.prepare(ti, params);
            ti.swig().delete();
            params.delete();
            preview.publish();
            var info = preview.acquire().test().assertComplete().assertNoErrors().values().get(0);
            assertEquals(2, info.fileCount);
            assertEquals("test/a", info.fileList.get(0).getPath());
            assertEquals(32768, info.fileList.get(0).getSize());
            assertEquals(1, info.fileList.get(1).getIndex());
            assertEquals(49152, new TorrentInfo(preview.params.ti_ptr()).totalSize());
        }
    }

    @Test
    public void missingMetadataIsAnError() {
        var preview = new MagnetPreview("magnet:");
        org.junit.Assert.assertThrows(IOException.class,
                () -> preview.prepare(null, new add_torrent_params()));
    }

    private static TorrentSessionImpl localSession(android.content.Context context) {
        var session = new TorrentSessionImpl(RepositoryHelper.getTorrentRepository(context),
                SystemFacadeHelper.getFileSystemFacade(context), SystemFacadeHelper.getSystemFacade(context),
                context);
        startLocal(session);
        return session;
    }

    private static void startLocal(TorrentSessionImpl session) {
        var settings = new SessionSettings();
        settings.inetAddress = "127.0.0.1";
        settings.dhtEnabled = settings.lsdEnabled = settings.upnpEnabled = settings.natPmpEnabled = false;
        settings.autoManaged = settings.logging = false;
        session.setSettings(settings);
        session.start();
    }

    private static void await(java.util.function.BooleanSupplier ready) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!ready.getAsBoolean() && System.nanoTime() < end)
            Thread.sleep(50);
        assertTrue(ready.getAsBoolean());
    }

    private static void checkDialog(Application app, TorrentInfo ti, int port) throws Exception {
        // Use the actual engine, restricting its native session before the VM can start the service.
        var engine = TorrentEngine.getInstance(app);
        var field = TorrentEngine.class.getDeclaredField("session");
        field.setAccessible(true);
        var session = (TorrentSessionImpl) field.get(engine);
        assertFalse(session.isRunning());
        var previous = session.getSettings();
        var store = new ViewModelStore();
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var uri = Uri.parse("magnet:?xt=urn:btih:" + ti.infoHashes().getV1().toHex() + "&so=0");
        startLocal(session);
        try {
            var provider = new ViewModelProvider(store, new ViewModelProvider.AndroidViewModelFactory(app));
            instrumentation.runOnMainSync(() -> {
                var model = provider.get(AddTorrentViewModel.class);
                model.startDecode(uri);
                // Reattaching the view before the first state update must not acquire twice.
                model.startDecode(uri);
            });
            var hash = ti.infoHashes().getV1();
            await(() -> session.find(hash) != null);
            session.find(hash).swig().connect_peer(new TcpEndpoint("127.0.0.1", port).swig());
            var vm = provider.get(AddTorrentViewModel.class);
            await(() -> vm.getDecodeState().getValue().status == AddTorrentViewModel.Status.FETCHING_MAGNET_COMPLETED);
            instrumentation.runOnMainSync(vm::makeFileTree);
            assertEquals(32768, vm.fileTree.selectedFileSize());
            assertEquals(ti.infoHash().toHex(), vm.info.get().sha1Hash);
            instrumentation.runOnMainSync(store::clear);
            var reopened = session.fetchMagnet(uri.toString());
            reopened.second.test().assertNotComplete().assertNoErrors();
            assertTrue(session.find(hash) != null);
            session.cancelFetchMagnet(reopened.first.getSha1hash(), reopened.second);
        } finally {
            instrumentation.runOnMainSync(store::clear);
            session.stop();
            session.setSettings(previous);
        }
    }

    // Opt in only on a disposable, isolated emulator with permission for loopback traffic.
    @Test
    public void loopbackPreviewAndPausedAdd() throws Exception {
        checkLoopbackAdd(false);
    }

    @Test
    public void feedUsesItsOwnMagnetWhilePreviewIsReady() throws Exception {
        checkLoopbackAdd(true);
    }

    private void checkLoopbackAdd(boolean feed) throws Exception {
        org.junit.Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localMagnet")));
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var repo = RepositoryHelper.getTorrentRepository(context);
        assertTrue(repo.getAllTorrents().isEmpty());
        var base = new File(context.getCacheDir(), "preview-" + java.util.UUID.randomUUID());
        var seed = new File(base, "seed");
        var target = new File(base, "target");
        assertTrue(target.mkdirs());
        // Hybrid fixture contains two all-zero files with 16 KiB pieces.
        FileUtils.writeByteArrayToFile(new File(seed, "test/a"), new byte[32768]);
        FileUtils.writeByteArrayToFile(new File(seed, "test/b"), new byte[16384]);
        TorrentInfo ti;
        try (var in = InstrumentationRegistry.getInstrumentation().getContext().getAssets()
                .open("preview-hybrid.torrent")) {
            ti = TorrentInfo.bdecode(org.apache.commons.io.IOUtils.toByteArray(in));
        }
        var hash = ti.infoHash();
        var uri = magnetUri(ti);
        // The seed has no database row and must never write the client's FastResume.
        var server = new SessionManager(false);
        var settings = new SettingsPack();
        settings.listenInterfaces("127.0.0.1:0");
        settings.setEnableDht(false);
        settings.setEnableLsd(false);
        settings.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), false);
        settings.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), false);
        server.start(new SessionParams(settings));
        var client = localSession(context);
        try {
            server.download(ti, seed);
            await(() -> server.find(hash) != null && server.find(hash).status().isSeeding());
            checkDialog((Application) context.getApplicationContext(), ti, server.swig().listen_port());
            var cancelled = client.fetchMagnet(uri);
            client.cancelFetchMagnet(cancelled.first.getSha1hash());
            cancelled.second.test().assertError(java.util.concurrent.CancellationException.class);

            var ready = client.fetchMagnet(uri);
            client.find(hash).swig().connect_peer(new TcpEndpoint("127.0.0.1", server.swig().listen_port()).swig());
            ready.second.timeout(15, TimeUnit.SECONDS).blockingGet();
            client.cancelFetchMagnet(ready.first.getSha1hash(), ready.second);
            assertTrue(client.find(hash) == null);

            var request = client.fetchMagnet(uri);
            client.cancelFetchMagnet(ready.first.getSha1hash(), ready.second);
            var repeated = client.fetchMagnet(uri);
            client.cancelFetchMagnet(request.first.getSha1hash(), request.second);
            client.find(hash).swig().connect_peer(new TcpEndpoint("127.0.0.1", server.swig().listen_port()).swig());
            var info = repeated.second.timeout(15, TimeUnit.SECONDS).blockingGet();
            repeated.second.test().assertValue(info).assertComplete();
            assertEquals(2, info.fileCount);
            assertTrue(repo.getAllTorrents().isEmpty());
            assertTrue(client.getTask(info.sha1Hash) == null);
            var params = new AddTorrentParams(uri, true, info.sha1Hash, "test",
                    new Priority[]{Priority.DEFAULT, Priority.IGNORE}, Uri.fromFile(target),
                    true, true, java.util.Collections.emptyList(), false);
            if (feed) {
                String source = uri + "&so=1";
                params.source = source;
                params.filePriorities = null;
                var added = client.addTorrent(params, false);
                assertEquals(source, added.getMagnet());
                await(() -> client.getTask(added.id) != null);
                var shared = client.fetchMagnet(uri);
                shared.second.test().assertValue(info);
                client.cancelFetchMagnet(shared.first.getSha1hash(), shared.second);
                client.cancelFetchMagnet(repeated.first.getSha1hash(), repeated.second);
                assertTrue(client.find(hash).isValid());
                return;
            }
            params.downloadPath = Uri.parse("invalid://preview");
            org.junit.Assert.assertThrows(org.proninyaroslav.libretorrent.core.exception.UnknownUriException.class,
                    () -> client.addTorrent(params, false));
            assertTrue(repo.getAllTorrents().isEmpty());
            params.downloadPath = Uri.fromFile(target);
            var torrent = client.addTorrent(params, false);
            assertFalse(torrent.isDownloadingMetadata());
            await(() -> client.getTask(torrent.id) != null);
            client.cancelFetchMagnet(request.first.getSha1hash());
            assertTrue(client.getTask(torrent.id).isPaused());
            assertEquals(org.libtorrent4j.Priority.IGNORE, client.find(hash).filePriorities()[1]);
            var duplicate = client.fetchMagnet(uri);
            duplicate.second.test().assertComplete().assertNoErrors();
            client.cancelFetchMagnet(duplicate.first.getSha1hash(), duplicate.second);
            assertTrue(client.find(hash).isValid());
            await(() -> repo.getFastResumeById(torrent.id) != null);
            client.stop();
            var restored = localSession(context);
            try {
                restored.restoreTorrents();
                await(() -> restored.getTask(torrent.id) != null);
                assertTrue(restored.getTask(torrent.id).isPaused());
                assertEquals(org.libtorrent4j.Priority.IGNORE, restored.find(hash).filePriorities()[1]);
            } finally {
                restored.stop();
            }
        } finally {
            client.stop();
            server.stop();
            var row = repo.getTorrentById(hash.toHex());
            if (row != null)
                repo.deleteTorrent(row);
            FileUtils.deleteDirectory(base);
        }
    }

    @Test
    public void torrentFileReplacesPendingPreview() throws Exception {
        org.junit.Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localMagnet")));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        var repo = RepositoryHelper.getTorrentRepository(context);
        assertTrue(repo.getAllTorrents().isEmpty());
        var file = File.createTempFile("preview", ".torrent", context.getCacheDir());
        try (var in = instrumentation.getContext().getAssets().open("preview-hybrid.torrent")) {
            FileUtils.copyInputStreamToFile(in, file);
        }
        var ti = TorrentInfo.bdecode(FileUtils.readFileToByteArray(file));
        var id = ti.infoHash().toHex();
        var client = localSession(context);
        try {
            // Hybrid .torrent must cancel a pending v1-only preview even though keys differ (v1 vs v2).
            var v1Magnet = "magnet:?xt=urn:btih:" + ti.infoHashes().getV1().toHex();
            var pending = client.fetchMagnet(v1Magnet);
            var params = new AddTorrentParams(Uri.fromFile(file).toString(), false, id, "test",
                    new Priority[]{Priority.DEFAULT, Priority.IGNORE}, Uri.parse("invalid://preview"),
                    false, true, java.util.Collections.emptyList(), false);
            org.junit.Assert.assertThrows(org.proninyaroslav.libretorrent.core.exception.UnknownUriException.class,
                    () -> client.addTorrent(params, false));
            pending.second.test().assertNotComplete().assertNoErrors();

            params.downloadPath = Uri.fromFile(context.getCacheDir());
            client.addTorrent(params, false);
            pending.second.test().assertError(IOException.class);
            await(() -> client.getTask(id) != null);
            assertTrue(client.getTask(id).isPaused());
            assertEquals(org.libtorrent4j.Priority.IGNORE, client.find(ti.infoHash()).filePriorities()[1]);
        } finally {
            client.stop();
            var row = repo.getTorrentById(id);
            if (row != null)
                repo.deleteTorrent(row);
            file.delete();
        }
    }

    @Test
    public void earlyConfirmationRetainsMagnetAndPause() throws Exception {
        org.junit.Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("localMagnet")));
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var repo = RepositoryHelper.getTorrentRepository(context);
        assertTrue(repo.getAllTorrents().isEmpty());
        var client = localSession(context);
        var hash = fixture(true, false).infoHash().toHex();
        String uri = "magnet:?xt=urn:btih:" + hash;
        try {
            var pending = client.fetchMagnet(uri);
            var other = client.fetchMagnet(uri);
            var params = new AddTorrentParams(uri, true, hash, "test", new Priority[0],
                    Uri.parse("invalid://preview"), false, true,
                    java.util.Collections.emptyList(), false);
            org.junit.Assert.assertThrows(org.proninyaroslav.libretorrent.core.exception.UnknownUriException.class,
                    () -> client.addTorrent(params, false));
            pending.second.test().assertNotComplete().assertNoErrors();
            other.second.test().assertNotComplete().assertNoErrors();

            params.downloadPath = Uri.fromFile(context.getCacheDir());
            var torrent = client.addTorrent(params, false);
            assertEquals(uri, torrent.getMagnet());
            pending.second.test().assertError(java.util.concurrent.CancellationException.class);
            other.second.test().assertError(java.util.concurrent.CancellationException.class);
            await(() -> client.getTask(hash) != null);
            assertTrue(client.getTask(hash).isPaused());
            org.junit.Assert.assertThrows(IOException.class, () -> client.fetchMagnet(uri));
            assertTrue(client.getTask(hash).isPaused());
        } finally {
            client.stop();
            var row = repo.getTorrentById(hash);
            if (row != null)
                repo.deleteTorrent(row);
        }
    }
}
