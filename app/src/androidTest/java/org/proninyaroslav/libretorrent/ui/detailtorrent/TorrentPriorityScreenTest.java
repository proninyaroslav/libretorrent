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
import android.content.DialogInterface;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.view.ActionMode;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.selection.SelectionTracker;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.viewpager2.widget.ViewPager2;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.libtorrent4j.TorrentBuilder;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.Vectors;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.swig.bdecode_node;
import org.libtorrent4j.swig.error_code;
import org.libtorrent4j.swig.libtorrent;
import org.libtorrent4j.swig.settings_pack;
import org.proninyaroslav.libretorrent.MainActivity;
import org.proninyaroslav.libretorrent.R;
import org.proninyaroslav.libretorrent.core.RepositoryHelper;
import org.proninyaroslav.libretorrent.core.model.AddTorrentParams;
import org.proninyaroslav.libretorrent.core.model.TorrentEngine;
import org.proninyaroslav.libretorrent.core.model.TorrentInfoProvider;
import org.proninyaroslav.libretorrent.core.model.data.Priority;
import org.proninyaroslav.libretorrent.core.model.session.TorrentSessionImpl;
import org.proninyaroslav.libretorrent.ui.detailtorrent.pages.files.ChangePriorityDialog;
import org.proninyaroslav.libretorrent.ui.detailtorrent.pages.files.TorrentContentFileItem;
import org.proninyaroslav.libretorrent.ui.detailtorrent.pages.files.TorrentContentFilesAdapter;
import org.proninyaroslav.libretorrent.ui.detailtorrent.pages.files.TorrentsDetailsFilesFragment;
import org.proninyaroslav.libretorrent.ui.home.TorrentListAdapter;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class TorrentPriorityScreenTest {
    @Test
    public void sortedNestedFilesKeepTheirNativePriorities() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        File root = new File(context.getCacheDir(), "priority-screen-" + System.nanoTime());
        File source = new File(root, "seed/data");
        File nested = new File(source, "folder");
        File destination = new File(root, "download");
        assertTrue(nested.mkdirs());
        assertTrue(destination.mkdirs());
        makeFile(new File(nested, "small.bin"), 32768);
        makeFile(new File(nested, "large.bin"), 98304);
        makeFile(new File(source, "outside.bin"), 65536);
        byte[] encoded = new TorrentBuilder().path(source).setPrivate(true).generate().entry().bencode();
        TorrentInfo nativeInfo = new TorrentInfo(encoded);
        String id = nativeInfo.infoHash().toHex();
        File torrentFile = new File(root, "fixture.torrent");
        try (FileOutputStream stream = new FileOutputStream(torrentFile)) {
            stream.write(encoded);
        }
        var pref = RepositoryHelper.getSettingsRepository(context);
        boolean dht = pref.enableDht(), lsd = pref.enableLsd(), upnp = pref.enableUpnp(), nat = pref.enableNatPmp();
        pref.enableDht(false);
        pref.enableLsd(false);
        pref.enableUpnp(false);
        pref.enableNatPmp(false);
        var engine = TorrentEngine.getInstance(context);
        var provider = TorrentInfoProvider.getInstance(context);
        var repo = RepositoryHelper.getTorrentRepository(context);
        Field sessionField = TorrentEngine.class.getDeclaredField("session");
        sessionField.setAccessible(true);
        var session = (TorrentSessionImpl) sessionField.get(engine);
        Priority[] expected = new Priority[nativeInfo.numFiles()];
        Arrays.fill(expected, Priority.DEFAULT);
        int small = fileIndex(nativeInfo, "small.bin");
        int large = fileIndex(nativeInfo, "large.bin");
        int outside = fileIndex(nativeInfo, "outside.bin");

        try (var scenario = ActivityScenario.launch(MainActivity.class)) {
            try {
                provider.observeSessionStats().filter(stats -> stats.listenPort > 0)
                        .firstOrError().timeout(20, TimeUnit.SECONDS).blockingGet();
                var params = new AddTorrentParams(Uri.fromFile(torrentFile).toString(), false,
                        id, nativeInfo.name(), expected.clone(), Uri.fromFile(destination), false, true, List.of(), false);
                assertNotNull(engine.addTorrentSync(params, false));
                await("torrent handle", () -> nativeHandle(session, nativeInfo) != null);
                await("home row", () -> homeRow(scenario, id));
                scenario.onActivity(activity -> assertTrue(homeRowOnMain(activity, id).itemView.performClick()));
                await("details pager", () -> onActivity(scenario, activity -> activity.findViewById(R.id.view_pager) != null));
                scenario.onActivity(activity -> ((ViewPager2) activity.findViewById(R.id.view_pager))
                        .setCurrentItem(DetailPagerAdapter.Page.FILES.position, false));
                await("torrent root", () -> fileRow(scenario, "data"));
                scenario.onActivity(activity -> assertTrue(fileRowOnMain(activity, "data").itemView.performClick()));
                await("folder", () -> fileRow(scenario, "folder"));
                scenario.onActivity(activity -> {
                    activity.findViewById(R.id.filter_toggle_button).performClick();
                    activity.findViewById(R.id.sort_by_size).performClick();
                    activity.findViewById(R.id.sort_asc_button).performClick();
                    assertTrue(fileRowOnMain(activity, "folder").itemView.performClick());
                });
                await("nested files sorted by size", () -> fileRow(scenario, "small.bin")
                        && fileRow(scenario, "large.bin") && onActivity(scenario, activity -> {
                            RecyclerView list = activity.findViewById(R.id.file_list);
                            var items = ((TorrentContentFilesAdapter) list.getAdapter()).getCurrentList();
                            int smallPosition = -1;
                            int largePosition = -1;
                            for (int i = 0; i < items.size(); i++) {
                                if (items.get(i).name.equals("small.bin")) smallPosition = i;
                                if (items.get(i).name.equals("large.bin")) largePosition = i;
                            }
                            return smallPosition >= 0 && largePosition > smallPosition;
                        }));
                scenario.onActivity(activity ->
                        fileRowOnMain(activity, "small.bin").itemView.findViewById(R.id.priority).performClick());
                expected[small] = Priority.IGNORE;
                await("unchecked native index", () -> prioritiesEqual(session, nativeInfo, expected));

                // Enter selection through the same SelectionTracker used by touch and TV input.
                scenario.onActivity(activity -> {
                    TorrentsDetailsFilesFragment fragment = findFragment(activity.getSupportFragmentManager(),
                            TorrentsDetailsFilesFragment.class);
                    assertNotNull(fragment);
                    try {
                        Field trackerField = TorrentsDetailsFilesFragment.class.getDeclaredField("selectionTracker");
                        trackerField.setAccessible(true);
                        @SuppressWarnings("unchecked")
                        var tracker = (SelectionTracker<TorrentContentFileItem>) trackerField.get(fragment);
                        RecyclerView list = activity.findViewById(R.id.file_list);
                        var adapter = (TorrentContentFilesAdapter) list.getAdapter();
                        TorrentContentFileItem item = adapter.getCurrentList().stream()
                                .filter(entry -> entry.name.equals("large.bin")).findFirst().orElseThrow();
                        assertTrue(tracker.select(item));
                        Field modeField = TorrentsDetailsFilesFragment.class.getDeclaredField("actionMode");
                        modeField.setAccessible(true);
                        var mode = (ActionMode) modeField.get(fragment);
                        assertNotNull(mode);
                        assertTrue(mode.getMenu().performIdentifierAction(R.id.change_priority_menu, 0));
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                });
                await("priority dialog", () -> onActivity(scenario, activity ->
                        findFragment(activity.getSupportFragmentManager(), ChangePriorityDialog.class) != null));
                scenario.onActivity(activity -> {
                    var dialogFragment = findFragment(activity.getSupportFragmentManager(), ChangePriorityDialog.class);
                    var dialog = (AlertDialog) dialogFragment.requireDialog();
                    dialog.findViewById(R.id.priority_high).performClick();
                    dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
                });
                expected[large] = Priority.TOP_PRIORITY;
                await("high native index", () -> prioritiesEqual(session, nativeInfo, expected));
                assertEquals(Priority.DEFAULT, expected[outside]);

                // Alternate rapidly without waiting for native callbacks, then check the final intent.
                scenario.onActivity(activity -> {
                    for (int i = 0; i < 20; i++) {
                        fileRowOnMain(activity, "small.bin").itemView.findViewById(R.id.priority).performClick();
                    }
                });
                SystemClock.sleep(3000);
                android.util.Log.i("PriorityScreenTest", "expected " + Arrays.toString(expected)
                        + " native " + Arrays.toString(nativeHandle(session, nativeInfo).filePriorities())
                        + " saved " + savedPriorities(repo.getFastResumeById(id).data));
                await("final native priorities", () -> prioritiesEqual(session, nativeInfo, expected));
                await("saved final priorities", () -> {
                    var resume = repo.getFastResumeById(id);
                    return resume != null && savedPrioritiesEqual(resume.data, expected);
                });
                SystemClock.sleep(2000);
                assertTrue("native priorities changed after settling", prioritiesEqual(session, nativeInfo, expected));
                assertTrue("resume data regressed after settling", savedPrioritiesEqual(repo.getFastResumeById(id).data, expected));
                var node = new bdecode_node();
                var error = new error_code();
                assertEquals(0, bdecode_node.bdecode(Vectors.bytes2byte_vector(repo.getFastResumeById(id).data),
                        node, error));
                var restored = libtorrent.read_resume_data(node, error);
                assertFalse(error.message(), error.failed());
                var settings = new SettingsPack().listenInterfaces("");
                for (var option : new settings_pack.bool_types[]{
                        settings_pack.bool_types.enable_dht, settings_pack.bool_types.enable_lsd,
                        settings_pack.bool_types.enable_upnp, settings_pack.bool_types.enable_natpmp,
                        settings_pack.bool_types.enable_outgoing_tcp, settings_pack.bool_types.enable_outgoing_utp}) {
                    settings.setBoolean(option.swigValue(), false);
                }
                var restarted = new SessionManager(false);
                try {
                    restarted.start(new SessionParams(settings));
                    var restartError = new error_code();
                    var restoredHandle = new TorrentHandle(restarted.swig().add_torrent(restored, restartError));
                    assertFalse(restartError.message(), restartError.failed());
                    await("restored native priorities", () -> prioritiesEqual(restoredHandle, expected));
                } finally {
                    restarted.stop();
                }
            } finally {
                engine.deleteTorrents(List.of(id), false);
                await("torrent deletion", () -> repo.getTorrentById(id) == null);
            }
        } finally {
            pref.enableDht(dht);
            pref.enableLsd(lsd);
            pref.enableUpnp(upnp);
            pref.enableNatPmp(nat);
            org.apache.commons.io.FileUtils.deleteQuietly(root);
        }
    }

    private static void makeFile(File file, int size) throws Exception {
        byte[] bytes = new byte[size];
        new java.util.Random(System.nanoTime()).nextBytes(bytes);
        try (var output = new FileOutputStream(file)) {
            output.write(bytes);
        }
    }

    private static int fileIndex(TorrentInfo info, String name) {
        for (int i = 0; i < info.numFiles(); i++) {
            if (info.files().filePath(i).endsWith("/" + name)) return i;
        }
        throw new AssertionError("Missing file " + name);
    }

    private static TorrentHandle nativeHandle(TorrentSessionImpl session, TorrentInfo info) {
        return session.find(info.infoHash());
    }

    private static boolean prioritiesEqual(TorrentSessionImpl session, TorrentInfo info, Priority[] expected) {
        var handle = nativeHandle(session, info);
        if (handle == null) return false;
        return prioritiesEqual(handle, expected);
    }

    private static boolean prioritiesEqual(TorrentHandle handle, Priority[] expected) {
        var actual = handle.filePriorities();
        if (actual.length != expected.length) return false;
        for (int i = 0; i < actual.length; i++) {
            if (actual[i].swig() != expected[i].value()) return false;
        }
        return true;
    }

    private static boolean savedPrioritiesEqual(byte[] data, Priority[] expected) {
        var node = new bdecode_node();
        var error = new error_code();
        if (bdecode_node.bdecode(Vectors.bytes2byte_vector(data), node, error) != 0) return false;
        var restored = libtorrent.read_resume_data(node, error);
        if (error.failed()) return false;
        var actual = new org.libtorrent4j.AddTorrentParams(restored).filePriorities();
        if (actual.length != expected.length) return false;
        for (int i = 0; i < actual.length; i++) {
            if (actual[i].swig() != expected[i].value()) return false;
        }
        return true;
    }

    private static String savedPriorities(byte[] data) {
        var node = new bdecode_node();
        var error = new error_code();
        if (bdecode_node.bdecode(Vectors.bytes2byte_vector(data), node, error) != 0) return "decode error";
        var restored = libtorrent.read_resume_data(node, error);
        return Arrays.toString(new org.libtorrent4j.AddTorrentParams(restored).filePriorities());
    }

    private static boolean homeRow(ActivityScenario<MainActivity> scenario, String id) {
        return onActivity(scenario, activity -> homeRowOnMain(activity, id) != null);
    }

    private static RecyclerView.ViewHolder homeRowOnMain(MainActivity activity, String id) {
        RecyclerView list = activity.findViewById(R.id.torrent_list);
        if (list == null || !(list.getAdapter() instanceof TorrentListAdapter adapter)) return null;
        for (int i = 0; i < adapter.getCurrentList().size(); i++) {
            if (adapter.getCurrentList().get(i).torrentId.equals(id)) return list.findViewHolderForAdapterPosition(i);
        }
        return null;
    }

    private static boolean fileRow(ActivityScenario<MainActivity> scenario, String name) {
        return onActivity(scenario, activity -> fileRowOnMain(activity, name) != null);
    }

    private static RecyclerView.ViewHolder fileRowOnMain(MainActivity activity, String name) {
        RecyclerView list = activity.findViewById(R.id.file_list);
        if (list == null || !(list.getAdapter() instanceof TorrentContentFilesAdapter adapter)) return null;
        for (int i = 0; i < adapter.getCurrentList().size(); i++) {
            if (adapter.getCurrentList().get(i).name.equals(name)) return list.findViewHolderForAdapterPosition(i);
        }
        return null;
    }

    private static <T extends Fragment> T findFragment(FragmentManager manager, Class<T> type) {
        for (Fragment fragment : manager.getFragments()) {
            if (type.isInstance(fragment)) return type.cast(fragment);
            T child = findFragment(fragment.getChildFragmentManager(), type);
            if (child != null) return child;
        }
        return null;
    }

    private static boolean onActivity(ActivityScenario<MainActivity> scenario,
                                      java.util.function.Predicate<MainActivity> check) {
        var result = new AtomicBoolean();
        scenario.onActivity(activity -> result.set(check.test(activity)));
        return result.get();
    }

    private static void await(String stage, BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition.getAsBoolean()) return;
            SystemClock.sleep(30);
        }
        fail("Timed out waiting for " + stage);
    }
}
