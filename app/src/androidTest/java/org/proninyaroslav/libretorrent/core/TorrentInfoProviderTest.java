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

package org.proninyaroslav.libretorrent.core;

import android.app.Notification;
import android.app.NotificationManager;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.widget.ProgressBar;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;

import org.apache.commons.io.FileUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.libtorrent4j.Address;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.TcpEndpoint;
import org.libtorrent4j.TorrentBuilder;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.swig.ip_filter;
import org.libtorrent4j.swig.settings_pack;
import org.proninyaroslav.libretorrent.AbstractTest;
import org.proninyaroslav.libretorrent.MainActivity;
import org.proninyaroslav.libretorrent.R;
import org.proninyaroslav.libretorrent.core.model.AddTorrentParams;
import org.proninyaroslav.libretorrent.core.model.TorrentEngine;
import org.proninyaroslav.libretorrent.core.model.TorrentInfoProvider;
import org.proninyaroslav.libretorrent.core.model.data.Priority;
import org.proninyaroslav.libretorrent.core.model.data.TorrentInfo;
import org.proninyaroslav.libretorrent.core.model.data.TorrentListState;
import org.proninyaroslav.libretorrent.core.model.data.TorrentStateCode;
import org.proninyaroslav.libretorrent.core.model.data.PeerInfo;
import org.proninyaroslav.libretorrent.core.model.data.TrackerInfo;
import org.proninyaroslav.libretorrent.core.utils.Utils;
import org.proninyaroslav.libretorrent.ui.home.TorrentListAdapter;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class TorrentInfoProviderTest extends AbstractTest
{
    private static final String TAG = TorrentInfoProviderTest.class.getSimpleName();
    private static final Pattern PERCENT = Pattern.compile("(\\p{Nd}+)%");
    private static final int GLOBAL_PEER_CLASS_MASK = 1;

    private AddTorrentParams params;
    private String torrentUrl = "https://webtorrent.io/torrents/wired-cd.torrent";
    private String torrentName = "The WIRED CD - Rip. Sample. Mash. Share";
    private String torrentHash = "a88fda5954e89178c372716a6a78b8180ed4dad3";
    private int filesCount = 18;
    private Uri dir;

    @Before
    @Override
    public void init()
    {
        context = ApplicationProvider.getApplicationContext();
    }

    @After
    @Override
    public void finish() {
        if (db != null) {
            super.finish();
        }
    }

    private void initPublicTorrent() {
        super.init();
        dir = Uri.parse("file://" + fs.getDefaultDownloadPath());
        var p = new Priority[filesCount];
        Arrays.fill(p, Priority.DEFAULT);
        params = new AddTorrentParams(downloadTorrent(torrentUrl), false,
                torrentHash, torrentName,
                p, dir,
                false, false, new ArrayList<>(), false);
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    public void observeListDuringDownloadAndAfterReaddingWithFiles() throws Exception {
        var root = Files.createTempDirectory(context.getExternalFilesDir(null).toPath(), "list-progress");
        var seedDir = Files.createDirectory(root.resolve("seed"));
        var downloadDir = Files.createDirectory(root.resolve("download"));
        var payload = seedDir.resolve(root.getFileName() + ".bin");
        try (var file = Files.newOutputStream(payload)) {
            var random = new Random(395L);
            var buffer = new byte[64 * 1024];
            for (int i = 0; i < 24 * 16; i++) {
                random.nextBytes(buffer);
                file.write(buffer);
            }
        }
        byte[] bencode = new TorrentBuilder().path(payload.toFile()).setPrivate(true)
                .generate().entry().bencode();
        var torrentFile = Files.write(root.resolve("progress.torrent"), bencode);
        var nativeInfo = new org.libtorrent4j.TorrentInfo(bencode);
        var hash = nativeInfo.infoHash();
        var id = hash.toHex();
        var addParams = new AddTorrentParams(Uri.fromFile(torrentFile.toFile()).toString(), false,
                id, nativeInfo.name(), new Priority[] { Priority.DEFAULT },
                Uri.fromFile(downloadDir.toFile()), false, false, Collections.emptyList(), false);
        var snapshots = new AtomicReference<TorrentListState.Loaded>();
        var seeder = new SessionManager(false);
        var subscriptions = new CompositeDisposable();
        var settings = new SettingsPack().listenInterfaces("127.0.0.1:0")
                .uploadRateLimit(512 * 1024)
                .setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), false)
                .setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), false);
        settings.setEnableDht(false);
        settings.setEnableLsd(false);
        var pref = RepositoryHelper.getSettingsRepository(context);
        boolean dhtEnabled = pref.enableDht();
        boolean lsdEnabled = pref.enableLsd();
        boolean upnpEnabled = pref.enableUpnp();
        boolean natPmpEnabled = pref.enableNatPmp();
        pref.enableDht(false);
        pref.enableLsd(false);
        pref.enableUpnp(false);
        pref.enableNatPmp(false);
        engine = TorrentEngine.getInstance(context);
        stateProvider = TorrentInfoProvider.getInstance(context);

        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            subscriptions.add(stateProvider.observeInfoList().ofType(TorrentListState.Loaded.class)
                    .subscribe(snapshot -> {
                        snapshots.set(snapshot);
                        var info = listInfo(snapshot, id);
                        Log.i(TAG, info == null ? "No list entry" : info.stateCode + " " + info.progress);
                    }));
            int port = stateProvider.observeSessionStats().map(stats -> stats.listenPort)
                    .filter(value -> value > 0).firstOrError().timeout(20, TimeUnit.SECONDS)
                    .blockingGet();
            seeder.start(new SessionParams(settings));
            // Apply the global upload limit to the loopback peer as well.
            var peerClasses = new ip_filter();
            var loopback = Address.parseIp("127.0.0.1").swig();
            peerClasses.add_rule(loopback, loopback, GLOBAL_PEER_CLASS_MASK);
            seeder.swig().set_peer_class_filter(peerClasses);
            seeder.download(nativeInfo, seedDir.toFile(), null, null, List.of(),
                    TorrentFlags.SEED_MODE);
            await("local seeder", () -> seeder.find(hash) != null);
            var seed = seeder.find(hash);
            var endpoint = new TcpEndpoint("127.0.0.1", port);

            assertNotNull(engine.addTorrentSync(addParams, false));
            await("first download ready", () -> {
                var info = listInfo(snapshots.get(), id);
                return info != null && info.stateCode == TorrentStateCode.DOWNLOADING;
            });
            seed.swig().connect_peer(endpoint.swig());
            await("initial download progress on the list", () -> {
                var info = listInfo(snapshots.get(), id);
                int progress = adapterProgress(scenario, id);
                return info != null && info.progress >= 5 && progress >= 5 && progress < 100;
            });

            engine.pauseResumeTorrent(id);
            await("paused torrent", () -> {
                var info = listInfo(snapshots.get(), id);
                return info != null && info.stateCode == TorrentStateCode.PAUSED;
            });
            int pausedProgress = listInfo(snapshots.get(), id).progress;
            assertTrue(pausedProgress > 0 && pausedProgress < 100);
            engine.deleteTorrents(List.of(id), false);
            await("removed torrent", () -> listInfo(snapshots.get(), id) == null
                    && adapterProgress(scenario, id) == -1);
            assertTrue(Files.isRegularFile(downloadDir.resolve(payload.getFileName())));

            assertNotNull(engine.addTorrentSync(addParams, false));
            await("re-added torrent ready", () -> {
                var info = listInfo(snapshots.get(), id);
                return info != null && info.stateCode == TorrentStateCode.DOWNLOADING
                        && info.progress > 0 && info.progress < 100;
            });
            seed.swig().connect_peer(endpoint.swig());
            await("progress after re-add in provider, adapter and notification", () -> {
                var info = listInfo(snapshots.get(), id);
                int progress = adapterProgress(scenario, id);
                int notificationProgress = notificationProgress(nativeInfo.name());
                if (info != null && info.progress >= progress && progress < 100
                        && progress >= notificationProgress && notificationProgress > pausedProgress) {
                    Log.i(TAG, "Provider " + info.progress + "%, list " + progress
                            + "%, notification " + notificationProgress + "%");
                    return true;
                }
                return false;
            });
        } finally {
            subscriptions.dispose();
            seeder.stop();
            engine.deleteTorrents(List.of(id), false);
            FileUtils.deleteQuietly(root.toFile());
            pref.enableDht(dhtEnabled);
            pref.enableLsd(lsdEnabled);
            pref.enableUpnp(upnpEnabled);
            pref.enableNatPmp(natPmpEnabled);
        }
    }

    private static TorrentInfo listInfo(TorrentListState.Loaded state, String id) {
        return state == null ? null : state.list().stream()
                .filter(info -> id.equals(info.torrentId)).findFirst().orElse(null);
    }

    private static int adapterProgress(ActivityScenario<MainActivity> scenario, String id) {
        int[] progress = { -1 };
        scenario.onActivity(activity -> {
            RecyclerView list = activity.findViewById(R.id.torrent_list);
            if (list != null && list.getAdapter() instanceof TorrentListAdapter adapter) {
                var items = adapter.getCurrentList();
                for (int i = 0; i < items.size(); i++) {
                    var item = items.get(i);
                    if (id.equals(item.torrentId)) {
                        var row = list.findViewHolderForAdapterPosition(i);
                        if (row != null) {
                            ProgressBar bar = row.itemView.findViewById(R.id.progress);
                            progress[0] = bar.getProgress() == item.progress ? item.progress : -2;
                        } else {
                            progress[0] = -2;
                        }
                        break;
                    }
                }
            }
        });
        return progress[0];
    }

    private int notificationProgress(String torrentName) {
        var manager = context.getSystemService(NotificationManager.class);
        return Arrays.stream(manager.getActiveNotifications())
                .filter(notification -> notification.getId() == -1)
                .map(notification -> notification.getNotification().extras)
                .filter(extras -> torrentName.contentEquals(
                        extras.getCharSequence(Notification.EXTRA_TITLE, "")))
                .map(extras -> PERCENT.matcher(extras.getCharSequence(Notification.EXTRA_TEXT, "")))
                .filter(matcher -> matcher.find())
                .mapToInt(matcher -> Integer.parseInt(matcher.group(1)))
                .findFirst().orElse(-1);
    }

    private static void await(String stage, BooleanSupplier condition) throws InterruptedException {
        long deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(25);
        do {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(100);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail("Timed out waiting for " + stage);
    }

    @Test
    public void observeStateTest()
    {
        initPublicTorrent();
        CountDownLatch c = new CountDownLatch(1);

        assertTrue(engine.isRunning());

        Disposable d = stateProvider.observeInfo(params.sha1hash)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe((info) -> {
                    Log.d(TAG, "info=" + info);
                    assertEquals(params.sha1hash, info.torrentId);
                    if (info.stateCode == TorrentStateCode.FINISHED ||
                        info.stateCode == TorrentStateCode.SEEDING) {
                        c.countDown();
                        assertEquals(100, info.progress);
                    }
                });

        try {
            engine.addTorrentSync(params, true);
            c.await();

        } catch (Exception e) {
            fail(Log.getStackTraceString(e));
        } finally {
            d.dispose();
            engine.deleteTorrents(Collections.singletonList(params.sha1hash), true);
        }
    }

    @Test
    public void observeAdvancedStateTest()
    {
        initPublicTorrent();
        CountDownLatch c = new CountDownLatch(3);

        assertTrue(engine.isRunning());

        Disposable d = stateProvider.observeAdvancedInfo(params.sha1hash)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe((info) -> {
                    Log.d(TAG, "info=" + info);
                    assertEquals(params.sha1hash, info.torrentId);
                    c.countDown();
                });

        try {
            engine.addTorrentSync(params, true);
            c.await();

        } catch (Exception e) {
            fail(Log.getStackTraceString(e));
        } finally {
            d.dispose();
            engine.deleteTorrents(Collections.singletonList(params.sha1hash), true);
        }
    }

    @Test
    public void observeTrackersStateTest()
    {
        initPublicTorrent();
        CountDownLatch c = new CountDownLatch(1);

        assertTrue(engine.isRunning());

        Disposable d = stateProvider.observeTrackersInfo(params.sha1hash)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe((infoList) -> {
                    if (!infoList.isEmpty()) {
                        c.countDown();
                        for (TrackerInfo info : infoList) {
                            Log.d(TAG, "info=" + info);
                            assertNotNull(info);
                            assertNotNull(info.url);
                        }
                    }
                });

        try {
            engine.addTorrentSync(params, true);
            c.await();

        } catch (Exception e) {
            fail(Log.getStackTraceString(e));
        } finally {
            d.dispose();
            engine.deleteTorrents(Collections.singletonList(params.sha1hash), true);
        }
    }

    @Test
    public void observePeersStateTest()
    {
        initPublicTorrent();
        CountDownLatch c = new CountDownLatch(1);

        assertTrue(engine.isRunning());

        Disposable d = stateProvider.observePeersInfo(params.sha1hash)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe((infoList) -> {
                    if (!infoList.isEmpty()) {
                        c.countDown();
                        for (PeerInfo info : infoList) {
                            Log.d(TAG, "info=" + info);
                            assertNotNull(info);
                            assertNotNull(info.ip);
                        }
                    }
                });

        try {
            engine.addTorrentSync(params, true);
            c.await();

        } catch (Exception e) {
            fail(Log.getStackTraceString(e));
        } finally {
            d.dispose();
            engine.deleteTorrents(Collections.singletonList(params.sha1hash), true);
        }
    }

    @Test
    public void observePiecesStateTest()
    {
        initPublicTorrent();
        CountDownLatch c = new CountDownLatch(1);

        assertTrue(engine.isRunning());

        Disposable d = stateProvider.observePiecesInfo(params.sha1hash)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe((pieces) -> {
                    c.countDown();
                    assertNotEquals(0, pieces.length);
                    boolean[] expectedPieces = engine.getPieces(params.sha1hash);
                    assertEquals(expectedPieces.length, pieces.length);
                });

        try {
            engine.addTorrentSync(params, true);
            c.await();

        } catch (Exception e) {
            fail(Log.getStackTraceString(e));
        } finally {
            d.dispose();
            engine.deleteTorrents(Collections.singletonList(params.sha1hash), true);
        }
    }

    private String downloadTorrent(String url)
    {
        File tmp = fs.makeTempFile(".torrent");
        try {
            byte[] response = Utils.fetchHttpUrl(context, url);
            org.apache.commons.io.FileUtils.writeByteArrayToFile(tmp, response);

        } catch (Exception e) {
            fail(Log.getStackTraceString(e));
        }

        return "file://" + tmp.getAbsolutePath();
    }
}
