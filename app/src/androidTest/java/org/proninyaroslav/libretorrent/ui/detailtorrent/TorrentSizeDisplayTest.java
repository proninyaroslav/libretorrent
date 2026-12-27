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

package org.proninyaroslav.libretorrent.ui.detailtorrent;

import android.content.Context;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.viewpager2.widget.ViewPager2;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.libtorrent4j.TorrentInfo;
import org.proninyaroslav.libretorrent.MainActivity;
import org.proninyaroslav.libretorrent.R;
import org.proninyaroslav.libretorrent.core.RepositoryHelper;
import org.proninyaroslav.libretorrent.core.model.AddTorrentParams;
import org.proninyaroslav.libretorrent.core.model.TorrentEngine;
import org.proninyaroslav.libretorrent.core.model.TorrentInfoProvider;
import org.proninyaroslav.libretorrent.core.model.data.Priority;
import org.proninyaroslav.libretorrent.core.model.data.TorrentStateCode;
import org.proninyaroslav.libretorrent.core.utils.BindingAdapterUtils;
import org.proninyaroslav.libretorrent.ui.home.TorrentListAdapter;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class TorrentSizeDisplayTest {
    private static final long INCLUDED_BYTES = 160L * 1024 * 1024;
    private static final long EXCLUDED_BYTES = 32L * 1024 * 1024;
    private static final boolean LEGACY_ANDROID = Build.VERSION.SDK_INT < Build.VERSION_CODES.O;

    @Test
    public void progressLabelsTheUnitUsedForTheByteCount() {
        Context context = ApplicationProvider.getApplicationContext();
        var configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocale(Locale.US);
        var english = context.createConfigurationContext(configuration);
        String actual = BindingAdapterUtils.formatProgress(english, 1L << 30, 181_848_915_313L, 1);
        String unit = LEGACY_ANDROID ? "GiB" : "GB";
        assertEquals((LEGACY_ANDROID ? "1.00" : "1.07") + " " + unit + "/"
                + (LEGACY_ANDROID ? "169" : "182")
                + " " + unit + " (1%)", normalize(actual));
    }

    // Run on a network-isolated device. The private fixture starts paused and has no peers.
    @Test
    public void screensShowSelectedAndFullSizes() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        var preferences = RepositoryHelper.getSettingsRepository(context);
        boolean dht = preferences.enableDht();
        boolean lsd = preferences.enableLsd();
        boolean upnp = preferences.enableUpnp();
        boolean natPmp = preferences.enableNatPmp();
        preferences.enableDht(false);
        preferences.enableLsd(false);
        preferences.enableUpnp(false);
        preferences.enableNatPmp(false);
        var originalLocales = AppCompatDelegate.getApplicationLocales();
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() ->
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.create(Locale.US)));
        var engine = TorrentEngine.getInstance(context);
        var provider = TorrentInfoProvider.getInstance(context);
        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            provider.observeSessionStats().filter(stats -> stats.listenPort > 0)
                    .firstOrError().timeout(20, TimeUnit.SECONDS).blockingGet();
            verifyScreens(context, scenario, engine, "full", Priority.DEFAULT);
            verifyScreens(context, scenario, engine, "partial", Priority.IGNORE);
        } finally {
            preferences.enableDht(dht);
            preferences.enableLsd(lsd);
            preferences.enableUpnp(upnp);
            preferences.enableNatPmp(natPmp);
            instrumentation.runOnMainSync(() -> AppCompatDelegate.setApplicationLocales(originalLocales));
        }
    }

    private static void verifyScreens(Context context, ActivityScenario<MainActivity> scenario,
                                      TorrentEngine engine, String name, Priority secondPriority)
            throws Exception {
        byte[] metadata = torrentMetadata(name);
        String id = new TorrentInfo(metadata).infoHash().toHex();
        var torrentFile = File.createTempFile("torrent-size", ".torrent", context.getCacheDir());
        try (var file = new FileOutputStream(torrentFile)) {
            file.write(metadata);
        }
        var params = new AddTorrentParams(Uri.fromFile(torrentFile).toString(), false, id, name,
                new Priority[] { Priority.DEFAULT, secondPriority },
                Uri.fromFile(context.getExternalFilesDir(null)), false, true, List.of(), false);
        boolean allSelected = secondPriority != Priority.IGNORE;
        long wanted = allSelected ? INCLUDED_BYTES + EXCLUDED_BYTES : INCLUDED_BYTES;
        String fullText = LEGACY_ANDROID ? "192 MiB" : "201 MB";
        String wantedText = allSelected ? fullText : LEGACY_ANDROID ? "160 MiB" : "168 MB";
        try {
            assertNotNull(engine.addTorrentSync(params, false));
            await("Paused snapshot with " + wanted + " bytes", () -> {
                var snapshot = engine.makeInfoSync(id);
                if (snapshot == null) {
                    return null;
                }
                assertEquals(0L, snapshot.receivedBytes);
                return snapshot.totalBytes == wanted && snapshot.stateCode == TorrentStateCode.PAUSED
                        ? "ready" : null;
            });
            assertTrue(await("List row", () -> rowText(scenario, id))
                    .contains("/" + wantedText));
            scenario.onActivity(activity -> {
                var row = findRow(activity, id);
                assertNotNull(row);
                assertTrue(row.itemView.performClick());
            });
            assertEquals(fullText + " • 2 files", await("Info size", () -> {
                String text = screenText(scenario, R.id.size);
                return text.endsWith("2 files") ? text : null;
            }));
            selectPage(scenario, DetailPagerAdapter.Page.STATE);
            assertTrue(await("Status size", () -> textWhenPresent(scenario, R.id.downloading))
                    .contains("/" + wantedText));
            selectPage(scenario, DetailPagerAdapter.Page.FILES);
            assertEquals(wantedText + " of " + fullText + " selected",
                    await("Files size", () -> textWhenPresent(scenario, R.id.files_size)));
            scenario.onActivity(activity -> activity.getOnBackPressedDispatcher().onBackPressed());
        } finally {
            engine.deleteTorrents(List.of(id), false);
            torrentFile.delete();
        }
    }

    private static byte[] torrentMetadata(String name) throws Exception {
        int pieceLength = 1024 * 1024;
        var pieces = new byte[(int) ((INCLUDED_BYTES + EXCLUDED_BYTES) / pieceLength) * 20];
        var bytes = new ByteArrayOutputStream();
        bytes.write(("d4:infod5:filesld6:lengthi" + INCLUDED_BYTES + "e4:pathl5:a.binee"
                + "d6:lengthi" + EXCLUDED_BYTES + "e4:pathl5:b.bineee4:name"
                + name.length() + ":" + name + "12:piece lengthi" + pieceLength + "e6:pieces"
                + pieces.length + ":").getBytes(StandardCharsets.US_ASCII));
        bytes.write(pieces);
        bytes.write("7:privatei1eee".getBytes(StandardCharsets.US_ASCII));
        return bytes.toByteArray();
    }

    private static RecyclerView.ViewHolder findRow(MainActivity activity, String id) {
        RecyclerView list = activity.findViewById(R.id.torrent_list);
        if (list != null && list.getAdapter() instanceof TorrentListAdapter adapter) {
            var items = adapter.getCurrentList();
            for (int i = 0; i < items.size(); i++) {
                if (id.equals(items.get(i).torrentId)) {
                    return list.findViewHolderForAdapterPosition(i);
                }
            }
        }
        return null;
    }

    private static String rowText(ActivityScenario<MainActivity> scenario, String id) {
        var value = new AtomicReference<String>();
        scenario.onActivity(activity -> {
            var row = findRow(activity, id);
            if (row != null) {
                TextView text = row.itemView.findViewById(R.id.download_counter);
                value.set(normalize(text.getText().toString()));
            }
        });
        return value.get();
    }

    private static void selectPage(ActivityScenario<MainActivity> scenario, DetailPagerAdapter.Page page) {
        scenario.onActivity(activity -> {
            ViewPager2 pager = activity.findViewById(R.id.view_pager);
            assertNotNull(pager);
            pager.setCurrentItem(page.position, false);
        });
    }

    private static String screenText(ActivityScenario<MainActivity> scenario, int viewId) {
        var value = new AtomicReference<>("");
        scenario.onActivity(activity -> {
            TextView text = activity.findViewById(viewId);
            if (text != null) {
                value.set(normalize(text.getText().toString()));
            }
        });
        return value.get();
    }

    private static String textWhenPresent(ActivityScenario<MainActivity> scenario, int id) {
        String text = screenText(scenario, id);
        return text.isEmpty() ? null : text;
    }

    private static String normalize(String text) {
        return text.replace('\u00a0', ' ').replace('\u202f', ' ');
    }

    private static String await(String stage, Supplier<String> read) throws InterruptedException {
        long deadline = SystemClock.elapsedRealtime() + TimeUnit.SECONDS.toMillis(15);
        do {
            String value = read.get();
            if (value != null) {
                return value;
            }
            Thread.sleep(100);
        } while (SystemClock.elapsedRealtime() < deadline);
        throw new AssertionError("Timed out waiting for " + stage);
    }
}
