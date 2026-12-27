/*
 * Copyright (C) 2016-2025 Yaroslav Pronin <proninyaroslav@mail.ru>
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
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.util.Pair;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.libtorrent4j.AlertListener;
import org.libtorrent4j.AnnounceEntry;
import org.libtorrent4j.BDecodeNode;
import org.libtorrent4j.ErrorCode;
import org.libtorrent4j.InfoHash;
import org.libtorrent4j.SessionHandle;
import org.libtorrent4j.SessionManager;
import org.libtorrent4j.SessionParams;
import org.libtorrent4j.SettingsPack;
import org.libtorrent4j.Sha1Hash;
import org.libtorrent4j.TorrentFlags;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.Vectors;
import org.libtorrent4j.alerts.Alert;
import org.libtorrent4j.alerts.AlertType;
import org.libtorrent4j.alerts.I2pAlert;
import org.libtorrent4j.alerts.ListenFailedAlert;
import org.libtorrent4j.alerts.MetadataReceivedAlert;
import org.libtorrent4j.alerts.PortmapErrorAlert;
import org.libtorrent4j.alerts.SessionErrorAlert;
import org.libtorrent4j.alerts.AddTorrentAlert;
import org.libtorrent4j.alerts.TorrentErrorAlert;
import org.libtorrent4j.swig.add_torrent_params;
import org.libtorrent4j.swig.alert;
import org.libtorrent4j.swig.alert_category_t;
import org.libtorrent4j.swig.announce_entry;
import org.libtorrent4j.swig.bdecode_node;
import org.libtorrent4j.swig.byte_vector;
import org.libtorrent4j.swig.entry;
import org.libtorrent4j.swig.error_code;
import org.libtorrent4j.swig.info_hash_t;
import org.libtorrent4j.swig.ip_filter;
import org.libtorrent4j.swig.libtorrent;
import org.libtorrent4j.swig.session_params;
import org.libtorrent4j.swig.settings_pack;
import org.libtorrent4j.swig.sha1_hash;
import org.libtorrent4j.swig.string_vector;
import org.libtorrent4j.swig.torrent_flags_t;
import org.libtorrent4j.swig.torrent_handle;
import org.proninyaroslav.libretorrent.core.exception.DecodeException;
import org.proninyaroslav.libretorrent.core.exception.MismatchedStorageBackendException;
import org.proninyaroslav.libretorrent.core.exception.TorrentAlreadyExistsException;
import org.proninyaroslav.libretorrent.core.exception.UnknownUriException;
import org.proninyaroslav.libretorrent.core.exception.UnsupportedTorrentVersionException;
import org.proninyaroslav.libretorrent.core.model.AddTorrentParams;
import org.proninyaroslav.libretorrent.core.model.TorrentEngineListener;
import org.proninyaroslav.libretorrent.core.model.data.MagnetInfo;
import org.proninyaroslav.libretorrent.core.model.data.Priority;
import org.proninyaroslav.libretorrent.core.model.data.SessionStats;
import org.proninyaroslav.libretorrent.core.model.data.entity.FastResume;
import org.proninyaroslav.libretorrent.core.model.data.entity.Torrent;
import org.proninyaroslav.libretorrent.core.model.data.metainfo.TorrentMetaInfo;
import org.proninyaroslav.libretorrent.core.settings.SessionSettings;
import org.proninyaroslav.libretorrent.core.storage.TorrentRepository;
import org.proninyaroslav.libretorrent.core.system.FileDescriptorWrapper;
import org.proninyaroslav.libretorrent.core.system.FileSystemFacade;
import org.proninyaroslav.libretorrent.core.system.SafDiskIoSupport;
import org.proninyaroslav.libretorrent.core.system.SafFileSystem;
import org.proninyaroslav.libretorrent.core.system.SystemFacade;
import org.proninyaroslav.libretorrent.core.utils.Utils;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class TorrentSessionImpl extends SessionManager
        implements TorrentSession {
    private static final String TAG = TorrentSession.class.getSimpleName();

    private static final int[] INNER_LISTENER_TYPES = new int[]{
            AlertType.ADD_TORRENT.swig(),
            AlertType.METADATA_RECEIVED.swig(),
            AlertType.SESSION_ERROR.swig(),
            AlertType.PORTMAP_ERROR.swig(),
            AlertType.LISTEN_FAILED.swig(),
            AlertType.LOG.swig(),
            AlertType.DHT_LOG.swig(),
            AlertType.PEER_LOG.swig(),
            AlertType.PORTMAP_LOG.swig(),
            AlertType.TORRENT_LOG.swig(),
            AlertType.SESSION_STATS.swig(),
            AlertType.TORRENT_ERROR.swig(),
            AlertType.I2P.swig(),
    };

    /* Base unit in KiB. Used for create torrent */
    private static final int[] pieceSize = {0, 16, 32, 64, 128, 256, 512, 1024, 2048, 4096, 8192, 16384, 32768};
    /* Possible torrent versions to create. Zero is hybrid */
    private static final int[] torrentVersions = {0, 1, 2};
    private static final String PEER_FINGERPRINT = "Lr"; /* called peer id */
    private static final String USER_AGENT = "LibreTorrent %s";

    private final InnerListener innerListener;
    private final ConcurrentLinkedQueue<TorrentEngineListener> listeners = new ConcurrentLinkedQueue<>();
    private SessionSettings settings = new SessionSettings();
    private final ReentrantLock settingsLock = new ReentrantLock();
    private final Queue<LoadTorrentTask> restoreTorrentsQueue = new ConcurrentLinkedQueue<>();
    private final ExecutorService loadTorrentsExec;
    private final ConcurrentHashMap<String, TorrentDownload> torrentTasks = new ConcurrentHashMap<>();
    private final HashMap<String, MagnetPreview> magnets = new HashMap<>();
    private final SessionAdds adds = new SessionAdds();
    private final Object syncMagnet = new Object();
    private final CompositeDisposable disposables = new CompositeDisposable();
    private final TorrentRepository repo;
    private final FileSystemFacade fs;
    private final SystemFacade system;
    private final Context appContext;
    private final SessionLogger sessionLogger;
    private boolean started;
    private final AtomicBoolean stopRequested;
    private Thread parseIpFilterThread;
    /*
     * Whether this running session was actually started with saf_disk_io
     * (not just whether the configured save path looks like a SAF one --
     * see start(), which can fall back to the regular backend if the app
     * wasn't built against a libtorrent4j snapshot that includes it).
     */
    private volatile boolean safDiskIoActive;

    public TorrentSessionImpl(@NonNull TorrentRepository repo,
                              @NonNull FileSystemFacade fs,
                              @NonNull SystemFacade system,
                              @NonNull Context appContext) {
        super(false);

        this.stopRequested = new AtomicBoolean(false);
        this.started = false;
        this.sessionLogger = new SessionLogger();
        this.repo = repo;
        this.fs = fs;
        this.system = system;
        this.appContext = appContext;
        innerListener = new InnerListener();
        loadTorrentsExec = Executors.newCachedThreadPool();
    }

    /*
     * True if this session was started with the experimental SAF disk I/O
     * backend (saf_disk_io), determined dynamically at start() from whether
     * the configured default save location is a SAF path. See
     * core/system/SafDiskIoFileProvider and SessionSettings#saveTorrentsIn.
     */
    public boolean isSafDiskIoActive() {
        return safDiskIoActive;
    }

    @Override
    public SessionLogger getLogger() {
        return sessionLogger;
    }

    @Override
    public void addListener(TorrentEngineListener listener) {
        listeners.add(listener);
    }

    @Override
    public void removeListener(TorrentEngineListener listener) {
        listeners.remove(listener);
    }

    @Override
    public TorrentDownload getTask(String id) {
        return torrentTasks.get(id);
    }

    public void setSettings(@NonNull SessionSettings settings) {
        setSettings(settings, true);
    }

    @Override
    public void setSettings(@NonNull SessionSettings settings, boolean keepPort) {
        settingsLock.lock();

        try {
            this.settings = settings;
            applySettings(settings, keepPort);

        } finally {
            settingsLock.unlock();
        }
    }

    @Override
    public SessionSettings getSettings() {
        settingsLock.lock();

        try {
            return new SessionSettings(settings);

        } finally {
            settingsLock.unlock();
        }
    }

    private boolean operationNotAllowed() {
        return swig() == null || stopRequested.get();
    }

    @Override
    public Torrent addTorrent(
            @NonNull AddTorrentParams params,
            boolean removeFile
    ) throws
            IOException,
            TorrentAlreadyExistsException,
            DecodeException,
            UnknownUriException {
        if (operationNotAllowed())
            return null;

        Torrent torrent = new Torrent(
                params.sha1hash,
                params.downloadPath,
                params.name,
                params.addPaused, System.currentTimeMillis(),
                params.sequentialDownload,
                params.firstLastPiecePriority
        );

        String key;
        Set<String> initialHashes = new HashSet<>(2);
        initialHashes.add(torrent.id);
        if (params.fromMagnet) {
            org.libtorrent4j.AddTorrentParams parsed = org.libtorrent4j.AddTorrentParams.parseMagnetUri(params.source);
            key = parsed.getInfoHashes().getBest().toHex();
            initialHashes.addAll(infoHashKeys(parsed.getInfoHashes()));
        } else {
            key = torrent.id;
        }
        SessionAdds.Entry addEntry;
        synchronized (syncMagnet) {
            if (operationNotAllowed())
                throw new IOException("Torrent session stopped");
            addEntry = adds.reserve(torrent.id, initialHashes);
            if (addEntry == null)
                throw new IOException("Torrent is still being added: " + torrent.id);
        }
        try {
            return addReservedTorrent(torrent, key, addEntry, params, removeFile);
        } catch (Exception e) {
            adds.abort(addEntry);
            checkStop();
            throw e;
        }
    }

    private Torrent addReservedTorrent(Torrent torrent, String key, SessionAdds.Entry addEntry,
                                       AddTorrentParams params, boolean removeFile)
            throws IOException, TorrentAlreadyExistsException, DecodeException, UnknownUriException {
        add_torrent_params prepared = null;
        if (!params.fromMagnet) {
            prepared = loadTorrentFileParams(params);
            if (!adds.addHashes(addEntry, infoHashKeys(prepared.getInfo_hashes())))
                throw new IOException("Torrent is still being added: " + torrent.id);
        }

        String existingId = findExistingTorrentId(adds.hashesOf(addEntry));
        if (existingId != null) {
            mergeTorrent(existingId, params);
            throw new TorrentAlreadyExistsException();
        }

        String path = fs.makeFileSystemPath(params.downloadPath);
        File saveDir = new File(path);

        List<MagnetPreview> cancelledPending = new ArrayList<>();
        Set<String> activeHandleHashes = null;
        synchronized (syncMagnet) {
            if (operationNotAllowed())
                throw new IOException("Torrent session stopped");
            if (params.fromMagnet) {
                var preview = magnets.get(key);
                boolean selected = params.filePriorities != null && params.filePriorities.length > 0;
                if (preview != null && preview.info != null && preview.uri.equals(params.source)
                        && preview.info.sha1Hash.equals(torrent.id) && params.filePriorities != null) {
                    if (selected && params.filePriorities.length != preview.info.fileCount)
                        throw new IOException("Invalid magnet file selection");
                    prepared = preview.copyParams();
                    if (!adds.addHashes(addEntry, infoHashKeys(prepared.getInfo_hashes())))
                        throw new IOException("Torrent is still being added: " + torrent.id);
                } else {
                    if (selected)
                        throw new IOException("Magnet preview expired");
                    torrent.setMagnetUri(params.source);
                }
            }

            Set<String> allHashes = adds.hashesOf(addEntry);
            TorrentHandle activeHandle = findNonPreviewByHashes(allHashes);
            if (activeHandle != null) {
                activeHandleHashes = infoHashKeys(activeHandle.swig().info_hashes());
                activeHandleHashes.add(activeHandle.infoHash().toHex());
            } else {
                if (!adds.beginAdd(addEntry))
                    throw new IOException("Torrent is being restored: " + torrent.id);

                cancelledPending.addAll(removeConflictingPendingPreviews(allHashes));
            }
        }
        if (activeHandleHashes != null) {
            String activeExistingId = findExistingTorrentId(activeHandleHashes);
            if (activeExistingId != null) {
                mergeTorrent(activeExistingId, params);
                throw new TorrentAlreadyExistsException();
            }
            throw new IOException("Torrent already active: " + torrent.id);
        }

        for (var pending : cancelledPending) {
            if (params.fromMagnet && pending.uri.equals(params.source) && params.filePriorities != null)
                pending.fail(new CancellationException());
            else
                pending.fail(new IOException("Torrent is being added by another source"));
        }

        repo.addTorrent(torrent);
        try {
            if (!params.tags.isEmpty())
                repo.replaceTags(torrent.id, params.tags);
            if (torrent.isDownloadingMetadata()) {
                download(params.source, saveDir, params.addPaused, params.sequentialDownload);
            } else {
                download(prepared,
                        saveDir,
                        params.fromMagnet && params.filePriorities.length == 0 ? null : params.filePriorities,
                        params.sequentialDownload,
                        params.addPaused
                );
            }

        } catch (Exception e) {
            repo.deleteTorrent(torrent);
            throw e;
        } finally {
            if (removeFile && !params.fromMagnet) {
                try {
                    fs.deleteFile(Uri.parse(params.source));
                } catch (UnknownUriException e) {
                    // Ignore
                }
            }
        }

        return torrent;
    }

    private add_torrent_params loadTorrentFileParams(AddTorrentParams params)
            throws IOException, UnknownUriException {
        byte[] bencode;
        try (FileDescriptorWrapper w = fs.getFD(Uri.parse(params.source))) {
            FileDescriptor fd = w.open("r");
            try (FileInputStream fin = new FileInputStream(fd)) {
                bencode = IOUtils.toByteArray(fin);
            }
        }
        if (bencode == null)
            throw new IllegalArgumentException("Torrent data is null");

        /*
         * load_torrent_parsed fully populates add_torrent_params from the torrent file,
         * including trackers, tracker_tiers, url_seeds, comment, created_by,
         * creation_date, and ti. In libtorrent 2.x these fields live in
         * add_torrent_params, not in torrent_info, so using set_ti() alone loses them.
         */
        bdecode_node n = BDecodeNode.bdecode(bencode).swig();
        error_code ec = new error_code();
        add_torrent_params p = add_torrent_params.load_torrent_parsed(n, ec);
        if (ec.value() != 0)
            throw new IllegalArgumentException("Can't load torrent: " + ec.message());

        TorrentInfo ti = new TorrentInfo(p.ti_ptr());
        int numFiles = ti.files().numFiles();
        if (params.filePriorities == null || params.filePriorities.length == 0) {
            params.filePriorities = new Priority[numFiles];
            Arrays.fill(params.filePriorities, Priority.DEFAULT);
        } else if (params.filePriorities.length != numFiles) {
            throw new IllegalArgumentException("Priorities count should be equals to the number of files");
        }
        return p;
    }

    @Override
    public void deleteTorrent(@NonNull String id, boolean withFiles) {
        if (operationNotAllowed())
            return;

        TorrentDownload task = getTask(id);
        if (task == null) {
            Torrent torrent = repo.getTorrentById(id);
            if (torrent != null)
                repo.deleteTorrent(torrent);

            notifyListeners((listener) ->
                    listener.onTorrentRemoved(id));
        } else {
            task.remove(withFiles);
        }
    }

    @Override
    public void restoreTorrents() {
        if (operationNotAllowed())
            return;

        for (Torrent torrent : repo.getAllTorrents()) {
            if (torrent == null || isTorrentAlreadyRunning(torrent.id))
                continue;

            String path = null;
            try {
                path = fs.makeFileSystemPath(torrent.downloadPath);
            } catch (UnknownUriException e) {
                Log.e(TAG, "Unable to restore torrent:");
                Log.e(TAG, Log.getStackTraceString(e));
            }
            LoadTorrentTask loadTask = new LoadTorrentTask(torrent.id);
            if (path != null && torrent.isDownloadingMetadata()) {
                loadTask.putMagnet(
                        torrent.getMagnet(),
                        new File(path),
                        torrent.manuallyPaused,
                        torrent.sequentialDownload
                );
            }
            restoreTorrentsQueue.add(loadTask);
        }
        runNextLoadTorrentTask();
    }

    @Override
    public Pair<MagnetInfo, Single<TorrentMetaInfo>> fetchMagnet(@NonNull String uri) throws Exception {
        org.libtorrent4j.AddTorrentParams parsed = org.libtorrent4j.AddTorrentParams.parseMagnetUri(uri);
        MagnetInfo info = toMagnetInfo(uri, parsed);
        String key = info.getSha1hash();
        Set<String> reqHashes = infoHashKeys(parsed.getInfoHashes());
        reqHashes.add(key);
        MagnetPreview preview;
        Single<TorrentMetaInfo> owner;
        boolean existingTask;
        synchronized (syncMagnet) {
            if (!started || operationNotAllowed())
                throw new IOException("Torrent session stopped");
            preview = findPreviewByHashes(reqHashes);
            if (preview != null) {
                if (!preview.uri.equals(uri))
                    throw new IOException("Another magnet preview is active for " + key);
                return Pair.create(info, preview.acquire());
            }

            if (adds.busy(reqHashes))
                throw new IOException("Torrent is still being added: " + key);
            preview = new MagnetPreview(uri, reqHashes);
            var existing = findByHashes(reqHashes);
            existingTask = existing != null && existing.isValid();
            if (existingTask) {
                if (!hasTaskFor(existing))
                    throw new IOException("Torrent is still being added: " + key);
                preview.prepare(existing.torrentFile(), existing.swig().get_resume_data());
                magnets.put(key, preview);
            } else {
                var p = parsed.swig();
                p.setName(info.getName());
                p.setSave_path(newMagnetSavePath().getAbsolutePath());
                p.setFlags(p.getFlags().and_(TorrentFlags.AUTO_MANAGED.inv())
                        .or_(TorrentFlags.UPLOAD_MODE).or_(TorrentFlags.STOP_WHEN_READY)
                        .or_(TorrentFlags.DUPLICATE_IS_ERROR));
                addDefaultTrackers(p);
                magnets.put(key, preview);
                try {
                    var ec = new error_code();
                    var handle = swig().add_torrent(p, ec);
                    if (ec.failed() || !handle.is_valid())
                        throw new IOException("Cannot fetch magnet: " + ec.message());
                    preview.temporary = new TorrentHandle(handle);
                    handle.resume();
                } catch (Exception e) {
                    magnets.remove(key);
                    removeTemporary(preview);
                    throw e;
                }
            }
            owner = preview.acquire();
        }
        if (existingTask)
            preview.publish();
        return Pair.create(info, owner);
    }

    @Override
    public MagnetInfo parseMagnet(@NonNull String uri) {
        return toMagnetInfo(uri, org.libtorrent4j.AddTorrentParams.parseMagnetUri(uri));
    }

    private static MagnetInfo toMagnetInfo(String uri, org.libtorrent4j.AddTorrentParams p) {
        String sha1hash = p.getInfoHashes().getBest().toHex();
        String name = (TextUtils.isEmpty(p.getName()) ? sha1hash : p.getName());

        return new MagnetInfo(uri, sha1hash, name,
                Arrays.asList(PriorityConverter.convert(p.filePriorities())));
    }

    static Set<String> infoHashKeys(InfoHash hashes) {
        Set<String> keys = new HashSet<>(2);
        if (hashes == null)
            return keys;
        if (hashes.hasV1())
            keys.add(hashes.getV1().toHex());
        if (hashes.hasV2())
            keys.add(hashes.getBest().toHex());
        return keys;
    }

    static Set<String> infoHashKeys(info_hash_t hashes) {
        Set<String> keys = new HashSet<>(2);
        if (hashes == null)
            return keys;
        if (hashes.has_v1())
            keys.add(hashes.getV1().to_hex());
        if (hashes.has_v2())
            keys.add(hashes.get_best().to_hex());
        return keys;
    }

    private MagnetPreview findPreviewByHashes(Collection<String> hashes) {
        for (var preview : magnets.values()) {
            if (preview.matchesAny(hashes))
                return preview;
        }
        return null;
    }

    private List<MagnetPreview> removeConflictingPendingPreviews(Collection<String> hashes) {
        List<MagnetPreview> removed = new ArrayList<>();
        Iterator<MagnetPreview> it = magnets.values().iterator();
        while (it.hasNext()) {
            MagnetPreview preview = it.next();
            if (preview.temporary != null && preview.matchesAny(hashes)) {
                it.remove();
                removeTemporary(preview);
                removed.add(preview);
            }
        }
        return removed;
    }

    private TorrentHandle findByHashes(Collection<String> hashes) {
        for (String hash : hashes) {
            if (hash == null || hash.length() != 40)
                continue;
            TorrentHandle th = find(Sha1Hash.parseHex(hash));
            if (th != null && th.isValid())
                return th;
        }
        return null;
    }

    private TorrentHandle findNonPreviewByHashes(Collection<String> hashes) {
        for (String hash : hashes) {
            if (hash == null || hash.length() != 40)
                continue;
            TorrentHandle th = find(Sha1Hash.parseHex(hash));
            if (th != null && th.isValid() && temporaryPreview(th) == null)
                return th;
        }
        return null;
    }

    private boolean hasTaskFor(TorrentHandle th) {
        for (String h : infoHashKeys(th.swig().info_hashes())) {
            if (torrentTasks.containsKey(h))
                return true;
        }
        return torrentTasks.containsKey(th.infoHash().toHex());
    }

    private String findExistingTorrentId(Collection<String> hashes) {
        for (String hash : hashes) {
            if (repo.getTorrentById(hash) != null)
                return hash;
        }
        return null;
    }

    static File newMagnetSavePath() {
        // save_path names a directory. Metadata-only fetches do not need to create it.
        return new File(FileUtils.getTempDirectory(), "libretorrent-magnet-" + UUID.randomUUID());
    }

    @Override
    public void cancelFetchMagnet(@NonNull String infoHash) {
        releasePreview(infoHash, null);
    }

    @Override
    public void cancelFetchMagnet(@NonNull String infoHash, @NonNull Single<TorrentMetaInfo> owner) {
        releasePreview(infoHash, owner);
    }

    private MagnetPreview releasePreview(String key, Single<TorrentMetaInfo> owner) {
        MagnetPreview preview;
        synchronized (syncMagnet) {
            preview = magnets.get(key);
            if (preview == null || (owner != null && !preview.release(owner)))
                return null;
            magnets.remove(key);
            removeTemporary(preview);
        }
        if (preview.info == null)
            preview.fail(new CancellationException());
        return preview;
    }

    private void removeTemporary(MagnetPreview preview) {
        if (preview.temporary != null) {
            remove(preview.temporary, SessionHandle.DELETE_FILES);
            preview.temporary = null;
        }
    }

    private MagnetPreview temporaryPreview(TorrentHandle handle) {
        for (var preview : magnets.values()) {
            if (preview.temporary != null && preview.temporary.swig().eq(handle.swig()))
                return preview;
        }
        return null;
    }

    private void mergeTorrent(String id, AddTorrentParams params) {
        if (operationNotAllowed()) {
            return;
        }

        var task = torrentTasks.get(id);
        if (task == null) {
            return;
        }

        task.setSequentialDownload(params.sequentialDownload);
        if (params.filePriorities != null) {
            task.prioritizeFiles(params.filePriorities);
        }
        task.setFirstLastPiecePriority(params.firstLastPiecePriority);

        try {
            mergeTrackersAndSeeds(id, params);
            task.saveResumeData(true);
        } catch (Exception e) {
            Log.e(TAG, "Unable to merge trackers and seeds:", e);
        }

        if (params.addPaused) {
            task.pauseManually();
        } else {
            task.resumeManually();
        }
    }

    private void mergeTrackersAndSeeds(String id, AddTorrentParams params) throws IOException {
        var th = find(Sha1Hash.parseHex(id));
        if (th != null) {
            if (params.fromMagnet) {
                var p = org.libtorrent4j.AddTorrentParams.parseMagnetUri(params.source).swig();
                var trackers = p.getTrackers();
                var tiers = p.getTracker_tiers();
                for (int i = 0; i < trackers.size(); i++) {
                    var entry = new AnnounceEntry(trackers.get(i));
                    entry.swig().setSource((short) announce_entry.tracker_source.source_magnet_link.swigValue());
                    if (i < tiers.size())
                        entry.tier(tiers.get(i).shortValue());
                    th.addTracker(entry);
                }
                var seeds = p.getUrl_seeds();
                for (int i = 0; i < seeds.size(); i++)
                    th.addUrlSeed(seeds.get(i));
                return;
            }
            byte[] b = FileUtils.readFileToByteArray(new File(Objects.requireNonNull(Uri.parse(params.source).getPath())));
            bdecode_node n = BDecodeNode.bdecode(b).swig();

            for (var tracker : extractTrackers(n, params.fromMagnet)) {
                th.addTracker(tracker);
            }
            for (var webSeed : extractUrlSeeds(n)) {
                th.addUrlSeed(webSeed);
            }
        }
    }

    List<AnnounceEntry> extractTrackers(bdecode_node n, boolean fromMagnet) {
        var announceNode = n.dict_find_list_ex("announce-list");
        if (!announceNode.type().equals(bdecode_node.type_t.list_t)) {
            var urls = new ArrayList<AnnounceEntry>(1);
            AnnounceEntry e = new AnnounceEntry(n.dict_find_string_value_ex("announce"));
            e.failLimit((short) 0);
            if (fromMagnet) {
                e.swig().setSource((short) announce_entry.tracker_source.source_magnet_link.swigValue());
            } else {
                e.swig().setSource((short) announce_entry.tracker_source.source_torrent.swigValue());
            }
            if (!e.url().isEmpty()) {
                urls.add(e);
            }
            return urls;
        } else {
            var urls = new ArrayList<AnnounceEntry>(announceNode.list_size());
            for (var i = 0; i < announceNode.list_size(); i++) {
                var tier = announceNode.list_at(i);
                if (!tier.type().equals(bdecode_node.type_t.list_t)) {
                    continue;
                }
                for (var j = 0; j < tier.list_size(); j++) {
                    AnnounceEntry e = new AnnounceEntry(tier.list_string_value_at_ex(j));
                    if (e.url().isEmpty()) {
                        continue;
                    }
                    e.tier((short) i);
                    e.failLimit((short) 0);
                    if (fromMagnet) {
                        e.swig().setSource((short) announce_entry.tracker_source.source_magnet_link.swigValue());
                    } else {
                        e.swig().setSource((short) announce_entry.tracker_source.source_torrent.swigValue());
                    }
                    urls.add(e);
                }
            }

            // Shuffle each tier
            Collections.shuffle(urls);
            urls.sort(Comparator.comparingInt(AnnounceEntry::tier));

            return urls;
        }
    }

    private List<String> extractUrlSeeds(bdecode_node n) {
        var urls = new ArrayList<String>();

        var urlSeeds = n.dict_find_list_ex("url-list");
        if (urlSeeds.type().equals(bdecode_node.type_t.string_t) && urlSeeds.string_length() > 0) {
            urls.add(urlSeeds.string_value_ex());
        } else if (urlSeeds.type().equals(bdecode_node.type_t.list_t)) {
            // Only add a URL once
            var unique = new HashSet<String>();
            for (var i = 0; i < urlSeeds.list_size(); i++) {
                var url = urlSeeds.list_at(i);
                if (!url.type().equals(bdecode_node.type_t.string_t) || url.string_length() == 0) {
                    continue;
                }
                var urlStr = url.string_value_ex();
                if (!unique.add(urlStr)) {
                    continue;
                }
                urls.add(urlStr);
            }
        }

        return urls;
    }

    @Override
    public long getDownloadSpeed() {
        return stats().downloadRate();
    }

    @Override
    public long getUploadSpeed() {
        return stats().uploadRate();
    }

    @Override
    public long getTotalDownload() {
        return stats().totalDownload();
    }

    @Override
    public long getTotalUpload() {
        return stats().totalUpload();
    }

    @Override
    public int getDownloadSpeedLimit() {
        SettingsPack settingsPack = settings();

        return (settingsPack == null ? -1 : settingsPack.downloadRateLimit());
    }

    @Override
    public int getUploadSpeedLimit() {
        SettingsPack settingsPack = settings();

        return (settingsPack == null ? -1 : settingsPack.uploadRateLimit());
    }

    @Override
    public int getListenPort() {
        return (swig() == null ? -1 : swig().listen_port());
    }

    @Override
    public long getDhtNodes() {
        return stats().dhtNodes();
    }

    @Override
    public void enableIpFilter(@NonNull Uri path) {
        if (operationNotAllowed())
            return;

        if (parseIpFilterThread != null && !parseIpFilterThread.isInterrupted())
            parseIpFilterThread.interrupt();

        parseIpFilterThread = new Thread(() -> {
            if (operationNotAllowed() || Thread.interrupted())
                return;

            IPFilterImpl filter = new IPFilterImpl();
            int ruleCount = new IPFilterParser().parseFile(path, fs, filter);
            if (Thread.interrupted())
                return;
            if (ruleCount != 0 && swig() != null && !operationNotAllowed())
                swig().set_ip_filter(filter.getFilter());

            notifyListeners((listener) ->
                    listener.onIpFilterParsed(ruleCount));
        });
        parseIpFilterThread.start();
    }

    @Override
    public void disableIpFilter() {
        if (operationNotAllowed())
            return;

        if (parseIpFilterThread != null && !parseIpFilterThread.isInterrupted())
            parseIpFilterThread.interrupt();

        swig().set_ip_filter(new ip_filter());
    }

    @Override
    public void pauseAll() {
        if (operationNotAllowed())
            return;

        for (TorrentDownload task : torrentTasks.values()) {
            if (task == null)
                continue;
            task.pause();
        }
    }

    @Override
    public void resumeAll() {
        if (operationNotAllowed())
            return;

        for (TorrentDownload task : torrentTasks.values()) {
            if (task == null)
                continue;
            task.resume();
        }
    }

    @Override
    public void pauseAllManually() {
        if (operationNotAllowed())
            return;

        for (TorrentDownload task : torrentTasks.values()) {
            if (task == null)
                continue;
            task.pauseManually();
        }
    }

    @Override
    public void resumeAllManually() {
        if (operationNotAllowed())
            return;

        for (TorrentDownload task : torrentTasks.values()) {
            if (task == null)
                continue;
            task.resumeManually();
        }
    }

    @Override
    public void setMaxConnectionsPerTorrent(int connections) {
        if (operationNotAllowed())
            return;

        settings.connectionsLimitPerTorrent = connections;
        for (TorrentDownload task : torrentTasks.values()) {
            if (task == null)
                continue;
            task.setMaxConnections(connections);
        }
    }

    @Override
    public void setMaxUploadsPerTorrent(int uploads) {
        if (operationNotAllowed())
            return;

        settings.uploadsLimitPerTorrent = uploads;
        for (TorrentDownload task : torrentTasks.values()) {
            if (task == null)
                continue;
            task.setMaxUploads(uploads);
        }
    }

    @Override
    public void setAutoManaged(boolean autoManaged) {
        if (operationNotAllowed())
            return;

        settings.autoManaged = autoManaged;
        for (TorrentDownload task : torrentTasks.values())
            task.setAutoManaged(autoManaged);
    }

    @Override
    public boolean isDHTEnabled() {
        SettingsPack sp = settings();

        return sp != null && sp.isEnableDht();
    }

    @Override
    public boolean isPeXEnabled() {
        /* PeX enabled by default in session_handle.session_flags_t::add_default_plugins */
        return true;
    }

    @Override
    public void start() {
        if (isRunning())
            return;

        SessionParams params = loadSettings();
        SettingsPack settingsPack = params.getSettings();
        settings_pack sp = settingsPack.swig();

        /*
         * Disk I/O backend choice is dynamic, not a separate on/off setting:
         * if the configured default save location is a SAF path, use the
         * experimental saf_disk_io backend (see core/system/SafDiskIoFileProvider);
         * otherwise behave exactly as before. This can fall back to the
         * regular backend below if the app wasn't built against a
         * libtorrent4j snapshot that actually includes saf_disk_io -- see
         * SafDiskIoSupport.
         */
        boolean saveInSafPath = !TextUtils.isEmpty(settings.saveTorrentsIn)
                && Utils.isSafPath(appContext, Uri.parse(settings.saveTorrentsIn));
        safDiskIoActive = saveInSafPath
                && SafDiskIoSupport.tryInstall(params, SafFileSystem.getInstance(appContext));

        if (safDiskIoActive) {
            // Nothing else to do -- SafDiskIoSupport.tryInstall() already
            // called session_params.set_saf_disk_io_constructor().
        } else if (settings.posixDiskIo) {
            // Internally set the session to use a simple posix disk I/O back-end, used
            // for systems that don't have a 64-bit virtual address space or don't support
            // memory mapped files. This option only to use in particular situations, like
            // Android devices with faulty drivers.
            params.setPosixDiskIO();
        } else {
            params.setDefaultDiskIO();
        }

        sp.set_str(settings_pack.string_types.dht_bootstrap_nodes.swigValue(), dhtBootstrapNodes());
        sp.set_bool(settings_pack.bool_types.enable_ip_notifier.swigValue(), false);
        sp.set_int(settings_pack.int_types.alert_queue_size.swigValue(), 5000);
        sp.set_bool(settings_pack.bool_types.announce_to_all_trackers.swigValue(), true);
        sp.set_bool(settings_pack.bool_types.announce_to_all_tiers.swigValue(), true);
        sp.set_bool(settings_pack.bool_types.validate_https_trackers.swigValue(), false);

        String versionName = system.getAppVersionName();
        if (versionName != null) {
            int[] version = Utils.getVersionComponents(versionName);

            String fingerprint = libtorrent.generate_fingerprint(PEER_FINGERPRINT,
                    version[0], version[1], version[2], 0);
            sp.set_str(settings_pack.string_types.peer_fingerprint.swigValue(), fingerprint);

            String userAgent = String.format(USER_AGENT, Utils.getAppVersionNumber(versionName));
            sp.set_str(settings_pack.string_types.user_agent.swigValue(), userAgent);

            Log.i(TAG, "Peer fingerprint: " + sp.get_str(settings_pack.string_types.peer_fingerprint.swigValue()));
            Log.i(TAG, "User agent: " + sp.get_str(settings_pack.string_types.user_agent.swigValue()));
        }

        if (settings.useRandomPort) {
            setRandomPort(settings);
        }
        settingsToSettingsPack(settings, params.getSettings());

        super.start(params);
    }

    @Override
    public void requestStop() {
        if (stopRequested.getAndSet(true))
            return;

        checkStop();
    }

    private void stopTasks() {
        disposables.add(Observable.fromIterable(torrentTasks.values())
                .filter(Objects::nonNull)
                .map(TorrentDownload::requestStop)
                .toList()
                .flatMapCompletable(Completable::merge) /* Wait for all torrents */
                .subscribe(
                        this::handleStoppingTasks,
                        (err) -> {
                            Log.e(TAG, "Error stopping torrents: " +
                                    Log.getStackTraceString(err));
                            handleStoppingTasks();
                        }
                ));
    }

    private void handleStoppingTasks() {
        /* Handles must be destructed before the session is destructed */
        torrentTasks.clear();
        super.stop();
    }

    private void checkStop() {
        // Include tasks registered by late ADD_TORRENT alerts in the final save.
        // Never stop the native session on its own alert thread.
        if (stopRequested.get() && adds.startDrain())
            Schedulers.io().scheduleDirect(this::stopTasks);
    }

    @Override
    public boolean isRunning() {
        return super.isRunning() && started;
    }

    @Override
    public long dhtNodes() {
        return super.dhtNodes();
    }

    @Override
    public int[] getPieceSizeList() {
        return pieceSize;
    }

    @Override
    public int[] getTorrentVersionList() {
        return torrentVersions;
    }

    @Override
    protected void onBeforeStart() {
        addListener(torrentTaskListener);
        addListener(innerListener);
    }

    @Override
    protected void onAfterStart() {
        /*
         * Overwrite default behaviour of super.start()
         * and enable logging in onAfterStart()
         */
        if (settings.logging) {
            SettingsPack sp = settings();
            if (sp == null)
                return;
            sp.setInteger(settings_pack.int_types.alert_mask.swigValue(), getAlertMask(settings).to_int());
            applySettingsPack(sp);

            enableSessionLogger(true);
        }

        saveSettings();
        started = true;
        disposables.add(Completable.fromRunnable(() ->
                        notifyListeners(TorrentEngineListener::onSessionStarted))
                .subscribeOn(Schedulers.io())
                .subscribe());
    }

    private void enableSessionLogger(boolean enable) {
        if (enable) {
            sessionLogger.resume();

        } else {
            sessionLogger.stopRecording();
            sessionLogger.pause();
            sessionLogger.clean();
        }
    }

    @Override
    protected void onBeforeStop() {
        disposables.clear();
        started = false;
        enableSessionLogger(false);
        parseIpFilterThread = null;
        List<MagnetPreview> cancelled;
        synchronized (syncMagnet) {
            cancelled = new ArrayList<>(magnets.values());
            magnets.clear();
        }
        for (var preview : cancelled) {
            if (preview.info == null)
                preview.fail(new IOException("Torrent session stopped"));
        }
        removeListener(torrentTaskListener);
        removeListener(innerListener);
    }

    @Override
    protected void onAfterStop() {
        adds.reset();
        stopRequested.set(false);
        notifyListeners(TorrentEngineListener::onSessionStopped);
    }

    @Override
    protected void onApplySettings(SettingsPack sp) {
        saveSettings();
    }

    private final TorrentEngineListener torrentTaskListener = new TorrentEngineListener() {
        @Override
        public void onTorrentRemoved(@NonNull String id) {
            torrentTasks.remove(id);
        }
    };

    private final class InnerListener implements AlertListener {
        @Override
        public int[] types() {
            return INNER_LISTENER_TYPES;
        }

        @Override
        public void alert(Alert<?> alert) {
            switch (alert.type()) {
                case ADD_TORRENT:
                    var added = (AddTorrentAlert) alert;
                    var source = added.handle();
                    Set<String> alertHashes = infoHashKeys(added.params().getInfoHashes());
                    if (source.isValid())
                        alertHashes.addAll(infoHashKeys(source.swig().info_hashes()));
                    if (added.error().isError()) {
                        SessionAdds.Entry completed = adds.complete(alertHashes);
                        if (completed != null) {
                            handleFailedAddAlert(completed, added.error().getMessage());
                            checkStop();
                            if (!completed.add)
                                runNextLoadTorrentTask();
                        }
                        break;
                    }
                    TorrentHandle th = null;
                    SessionAdds.Entry staleCompleted = null;
                    synchronized (syncMagnet) {
                        if (source.isValid() && temporaryPreview(source) != null)
                            break;
                        if (source.isValid()) {
                            TorrentHandle found = find(source.infoHash());
                            if (found != null && found.swig().eq(source.swig()))
                                th = found;
                        }
                        if (th == null)
                            staleCompleted = adds.complete(alertHashes);
                    }
                    if (th == null) {
                        if (staleCompleted != null) {
                            if (staleCompleted.add)
                                cleanupOrphanTorrent(staleCompleted.id);
                            checkStop();
                            if (!staleCompleted.add)
                                runNextLoadTorrentTask();
                        }
                        break;
                    }
                    alertHashes.addAll(infoHashKeys(th.swig().info_hashes()));
                    SessionAdds.Entry active = adds.findActive(alertHashes);
                    if (active == null && (stopRequested.get() || adds.isDraining()))
                        break;
                    String taskId = (active != null ? active.id : th.infoHash().toHex());
                    try {
                        torrentTasks.put(taskId, newTask(th, taskId));
                        if (active != null && active.add)
                            notifyListeners(listener -> listener.onTorrentAdded(taskId));
                        else
                            notifyListeners(listener -> listener.onTorrentLoaded(taskId));
                    } finally {
                        SessionAdds.Entry completed = adds.complete(alertHashes);
                        checkStop();
                        if (completed == null || !completed.add)
                            runNextLoadTorrentTask();
                    }
                    break;
                case METADATA_RECEIVED:
                    completePreview(((MetadataReceivedAlert) alert).handle(), null);
                    break;
                case SESSION_STATS:
                    handleStats();
                    break;
                case TORRENT_ERROR:
                    var error = (TorrentErrorAlert) alert;
                    if (error.error().isError())
                        completePreview(error.handle(), new IOException(error.error().getMessage()));
                    break;
                default:
                    checkError(alert);
                    if (settings.logging)
                        sessionLogger.send(alert);
                    break;
            }
        }
    }

    private void checkError(Alert<?> alert) {
        notifyListeners((listener) -> {
            String msg = null;
            switch (alert.type()) {
                case SESSION_ERROR: {
                    SessionErrorAlert sessionErrorAlert = (SessionErrorAlert) alert;
                    ErrorCode error = sessionErrorAlert.error();
                    msg = SessionErrors.getErrorMsg(error);
                    if (!SessionErrors.isNonCritical(error))
                        listener.onSessionError(msg);
                    break;
                }
                case LISTEN_FAILED: {
                    ListenFailedAlert listenFailedAlert = (ListenFailedAlert) alert;
                    msg = SessionErrors.getErrorMsg(listenFailedAlert.error());
                    ErrorCode error = listenFailedAlert.error();
                    if (!SessionErrors.isNonCritical(error))
                        listener.onSessionError(msg);
                    break;
                }
                case PORTMAP_ERROR: {
                    PortmapErrorAlert portmapErrorAlert = (PortmapErrorAlert) alert;
                    ErrorCode error = portmapErrorAlert.error();
                    msg = SessionErrors.getErrorMsg(error);
                    if (!SessionErrors.isNonCritical(error))
                        listener.onNatError(msg);
                    break;
                }
                case I2P: {
                    I2pAlert i2pAlert = (I2pAlert) alert;
                    ErrorCode error = i2pAlert.getError();
                    msg = "I2P error: " + error.getMessage();
                    Log.e(TAG, msg);
                    listener.onSessionError(msg);
                    break;
                }
            }

            if (msg != null)
                Log.e(TAG, "Session error: " + msg);
        });
    }

    private void handleFailedAddAlert(SessionAdds.Entry completed, String errorMsg) {
        Log.e(TAG, "Cannot add torrent " + completed.id + ": " + errorMsg);
        if (completed.add) {
            cleanupOrphanTorrent(completed.id);
        } else if (!operationNotAllowed()) {
            Torrent torrent = repo.getTorrentById(completed.id);
            if (torrent != null) {
                torrent.error = errorMsg;
                repo.updateTorrent(torrent);
            }
            notifyListeners(listener -> listener.onRestoreSessionError(completed.id));
        }
    }

    private void cleanupOrphanTorrent(String id) {
        if (torrentTasks.containsKey(id))
            return;
        Torrent torrent = repo.getTorrentById(id);
        if (torrent != null) {
            repo.deleteTorrent(torrent);
            notifyListeners(listener -> listener.onTorrentRemoved(id));
        }
    }

    private void completePreview(TorrentHandle handle, Exception failure) {
        MagnetPreview preview;
        synchronized (syncMagnet) {
            preview = temporaryPreview(handle);
            if (preview == null)
                return;
            try {
                if (failure == null)
                    preview.prepare(handle.torrentFile(), handle.swig().get_resume_data());
            } catch (Exception e) {
                failure = e;
            } finally {
                removeTemporary(preview);
            }
            if (failure != null)
                magnets.values().remove(preview);
        }
        if (failure == null)
            preview.publish();
        else
            preview.fail(failure instanceof RuntimeException ? new IOException(failure) : failure);
    }

    private void handleStats() {
        if (operationNotAllowed())
            return;

        notifyListeners((listener) -> listener.onSessionStats(
                new SessionStats(dhtNodes(),
                        getTotalDownload(),
                        getTotalUpload(),
                        getDownloadSpeed(),
                        getUploadSpeed(),
                        getListenPort()))
        );
    }

    private static String dhtBootstrapNodes() {
        return "dht.libtorrent.org:25401" + "," +
                "router.bittorrent.com:6881" + "," +
                "dht.transmissionbt.com:6881" + "," +
                /* For IPv6 DHT */
                "outer.silotis.us:6881";
    }

    private SessionParams loadSettings() {
        try {
            String sessionPath = repo.getSessionFile();
            if (sessionPath == null)
                return new SessionParams(defaultSettingsPack());

            File sessionFile = new File(sessionPath);
            if (sessionFile.exists()) {
                byte[] data = FileUtils.readFileToByteArray(sessionFile);
                byte_vector buffer = Vectors.bytes2byte_vector(data);
                bdecode_node n = new bdecode_node();
                error_code ec = new error_code();
                int ret = bdecode_node.bdecode(buffer, n, ec);
                if (ret == 0) {
                    session_params params = session_params.read_session_params(n);
                    /* Prevents GC */
                    buffer.clear();

                    return new SessionParams(params);
                } else {
                    throw new IllegalArgumentException("Can't decode data: " + ec.message());
                }

            } else {
                return new SessionParams(defaultSettingsPack());
            }

        } catch (Exception e) {
            Log.e(TAG, "Error loading session state: ");
            Log.e(TAG, Log.getStackTraceString(e));

            return new SessionParams(defaultSettingsPack());
        }
    }

    private void saveSettings() {
        try {
            session_params params = swig().session_state();
            entry e = session_params.write_session_params(params);
            byte[] b = Vectors.byte_vector2bytes(e.bencode());
            repo.saveSession(b);

        } catch (Exception e) {
            Log.e(TAG, "Error saving session state: ");
            Log.e(TAG, Log.getStackTraceString(e));
        }
    }

    private SettingsPack defaultSettingsPack() {
        SettingsPack sp = new SettingsPack();
        settingsToSettingsPack(settings, sp);

        return sp;
    }

    private void settingsToSettingsPack(SessionSettings settings, SettingsPack sp) {
        sp.activeDownloads(settings.activeDownloads);
        sp.activeSeeds(settings.activeSeeds);
        sp.activeLimit(settings.activeLimit);
        sp.maxPeerlistSize(settings.maxPeerListSize);
        sp.tickInterval(settings.tickInterval);
        sp.inactivityTimeout(settings.inactivityTimeout);
        sp.connectionsLimit(settings.connectionsLimit);
        sp.listenInterfaces(getIface(settings.inetAddress, settings.portRangeFirst));
        sp.setInteger(settings_pack.int_types.max_retry_port_bind.swigValue(),
                settings.portRangeSecond - settings.portRangeFirst);
        /*
         * DHT, LSD, UPnP and NAT-PMP can't be routed through a proxy or I2P, so they're forced
         * off when the user requires all connections to go through the proxy or has I2P enabled,
         * to avoid leaking the real IP address and DNS queries.
         */
        boolean proxyKillSwitch = settings.proxyType != SessionSettings.ProxyType.NONE
                && settings.proxyRequireAllConnections;
        boolean i2pKillSwitch = settings.i2pEnabled && !settings.i2pHostname.isEmpty();
        boolean killSwitch = proxyKillSwitch || i2pKillSwitch;
        sp.setEnableDht(settings.dhtEnabled && !killSwitch);
        sp.setBoolean(settings_pack.bool_types.enable_lsd.swigValue(), settings.lsdEnabled && !killSwitch);
        sp.setBoolean(settings_pack.bool_types.enable_incoming_utp.swigValue(), settings.utpEnabled);
        sp.setBoolean(settings_pack.bool_types.enable_outgoing_utp.swigValue(), settings.utpEnabled);
        sp.setBoolean(settings_pack.bool_types.enable_upnp.swigValue(), settings.upnpEnabled && !killSwitch);
        sp.setBoolean(settings_pack.bool_types.enable_natpmp.swigValue(), settings.natPmpEnabled && !killSwitch);
        var encryptModeOutcoming = convertEncryptMode(settings.encryptModeOutcoming);
        var encryptModeIncoming = convertEncryptMode(settings.encryptModeIncoming);
        var encLevel = getAllowedEncryptLevel(settings.encryptModeOutcoming, settings.encryptModeIncoming);
        sp.setInteger(settings_pack.int_types.in_enc_policy.swigValue(), encryptModeIncoming);
        sp.setInteger(settings_pack.int_types.out_enc_policy.swigValue(), encryptModeOutcoming);
        sp.setInteger(settings_pack.int_types.allowed_enc_level.swigValue(), encLevel);
        sp.uploadRateLimit(settings.uploadRateLimit);
        sp.downloadRateLimit(settings.downloadRateLimit);
        sp.anonymousMode(settings.anonymousMode);
        sp.seedingOutgoingConnections(settings.seedingOutgoingConnections);
        sp.setInteger(settings_pack.int_types.alert_mask.swigValue(), getAlertMask(settings).to_int());
        sp.setBoolean(settings_pack.bool_types.validate_https_trackers.swigValue(), settings.validateHttpsTrackers);

        applyI2p(settings, sp);
        applyProxy(settings, sp);
    }

    private void applyI2p(SessionSettings settings, SettingsPack sp) {
        sp.setString(settings_pack.string_types.i2p_hostname.swigValue(),
                settings.i2pEnabled ? settings.i2pHostname : "");
        if (settings.i2pEnabled && !settings.i2pHostname.isEmpty()) {
            sp.setInteger(settings_pack.int_types.i2p_port.swigValue(),
                    settings.i2pPort);
            sp.setBoolean(settings_pack.bool_types.allow_i2p_mixed.swigValue(),
                    settings.allowI2pMixed);
            sp.setInteger(settings_pack.int_types.i2p_inbound_quantity.swigValue(),
                    settings.i2pInboundQuantity);
            sp.setInteger(settings_pack.int_types.i2p_outbound_quantity.swigValue(),
                    settings.i2pOutboundQuantity);
            sp.setInteger(settings_pack.int_types.i2p_inbound_length.swigValue(),
                    settings.i2pInboundLength);
            sp.setInteger(settings_pack.int_types.i2p_outbound_length.swigValue(),
                    settings.i2pOutboundLength);
            sp.setInteger(settings_pack.int_types.i2p_inbound_length_variance.swigValue(),
                    settings.i2pInboundLengthVariance);
            sp.setInteger(settings_pack.int_types.i2p_outbound_length_variance.swigValue(),
                    settings.i2pOutboundLengthVariance);
        }
    }

    private void applyProxy(SessionSettings settings, SettingsPack sp) {
        int proxyType = convertProxyType(settings.proxyType, settings.proxyRequiresAuth);
        sp.setInteger(settings_pack.int_types.proxy_type.swigValue(), proxyType);
        if (settings.proxyType != SessionSettings.ProxyType.NONE) {
            sp.setInteger(settings_pack.int_types.proxy_port.swigValue(), settings.proxyPort);
            sp.setString(settings_pack.string_types.proxy_hostname.swigValue(), settings.proxyAddress);
            if (settings.proxyRequiresAuth) {
                sp.setString(settings_pack.string_types.proxy_username.swigValue(), settings.proxyLogin);
                sp.setString(settings_pack.string_types.proxy_password.swigValue(), settings.proxyPassword);
            }
            sp.setBoolean(settings_pack.bool_types.proxy_peer_connections.swigValue(),
                    settings.proxyPeersToo || settings.proxyRequireAllConnections);
            sp.setBoolean(settings_pack.bool_types.proxy_tracker_connections.swigValue(), true);
            sp.setBoolean(settings_pack.bool_types.proxy_hostnames.swigValue(), true);
        }
    }

    private alert_category_t getAlertMask(SessionSettings settings) {
        alert_category_t mask = alert.all_categories;
        if (!settings.logging) {
            alert_category_t log_mask = alert.session_log_notification;
            log_mask = log_mask.or_(alert.torrent_log_notification);
            log_mask = log_mask.or_(alert.peer_log_notification);
            log_mask = log_mask.or_(alert.dht_log_notification);
            log_mask = log_mask.or_(alert.port_mapping_log_notification);
            log_mask = log_mask.or_(alert.picker_log_notification);

            mask = mask.and_(log_mask.inv());
        }

        return mask;
    }

    private int convertEncryptMode(SessionSettings.EncryptMode mode) {
        return switch (mode) {
            case ENABLED -> settings_pack.enc_policy.pe_enabled.swigValue();
            case FORCED -> settings_pack.enc_policy.pe_forced.swigValue();
            default -> settings_pack.enc_policy.pe_disabled.swigValue();
        };
    }

    private int getAllowedEncryptLevel(
            SessionSettings.EncryptMode modeOutcoming,
            SessionSettings.EncryptMode modeIncoming
    ) {
        if (modeOutcoming == SessionSettings.EncryptMode.FORCED
                || modeIncoming == SessionSettings.EncryptMode.FORCED) {
            return settings_pack.enc_level.pe_rc4.swigValue();
        } else {
            return settings_pack.enc_level.pe_both.swigValue();
        }
    }

    private int convertProxyType(SessionSettings.ProxyType mode, boolean authRequired) {
        return switch (mode) {
            case SOCKS4 -> settings_pack.proxy_type_t.socks4.swigValue();
            case SOCKS5 -> (authRequired ?
                    settings_pack.proxy_type_t.socks5_pw.swigValue() :
                    settings_pack.proxy_type_t.socks5.swigValue());
            case HTTP -> (authRequired ?
                    settings_pack.proxy_type_t.http_pw.swigValue() :
                    settings_pack.proxy_type_t.http.swigValue());
            default -> settings_pack.proxy_type_t.none.swigValue();
        };
    }

    private String getIface(String inetAddress, int portRangeFirst) {
        String iface;
        if (inetAddress.equals(SessionSettings.DEFAULT_INETADDRESS)) {
            iface = "0.0.0.0:%1$d,[::]:%1$d";

        } else {
            /* IPv6 test */
            if (inetAddress.contains(":"))
                iface = "[" + inetAddress + "]";
            else
                iface = inetAddress;

            iface = iface + ":%1$d";
        }

        return String.format(iface, portRangeFirst);
    }

    private void applySettingsPack(SettingsPack sp) {
        applySettings(sp);
        saveSettings();
    }

    private void applySettings(SessionSettings settings, boolean keepPort) {
        applyMaxStoredLogs(settings);
        applySessionLoggerFilters(settings);
        enableSessionLogger(settings.logging);

        if (!keepPort && settings.useRandomPort) {
            setRandomPort(settings);
        }

        SettingsPack sp = settings();
        if (sp != null) {
            settingsToSettingsPack(settings, sp);
            applySettingsPack(sp);
        }
    }

    private void setRandomPort(SessionSettings settings) {
        var range = SessionSettings.getRandomRangePort();
        settings.portRangeFirst = range.first;
        settings.portRangeSecond = range.second;
    }

    private void applyMaxStoredLogs(SessionSettings settings) {
        if (settings.maxLogSize == sessionLogger.getMaxStoredLogs())
            return;

        sessionLogger.setMaxStoredLogs(settings.maxLogSize);
    }

    private void applySessionLoggerFilters(SessionSettings settings) {
        disposables.add(Completable.fromRunnable(() ->
                        sessionLogger.applyFilterParams(new SessionLogger.SessionFilterParams(
                                settings.logSessionFilter,
                                settings.logDhtFilter,
                                settings.logPeerFilter,
                                settings.logPortmapFilter,
                                settings.logTorrentFilter
                        )))
                .subscribeOn(Schedulers.computation())
                .subscribe());
    }

    private TorrentDownload newTask(TorrentHandle th, String id) {
        TorrentDownload task = new TorrentDownloadImpl(this, repo, fs, listeners,
                id, th, settings.autoManaged);
        task.setMaxConnections(settings.connectionsLimitPerTorrent);
        task.setMaxUploads(settings.uploadsLimitPerTorrent);

        return task;
    }

    private interface CallListener {
        void apply(TorrentEngineListener listener);
    }

    private void notifyListeners(@NonNull CallListener l) {
        for (TorrentEngineListener listener : listeners) {
            if (listener != null)
                l.apply(listener);
        }
    }

    private void runNextLoadTorrentTask() {
        if (operationNotAllowed()) {
            restoreTorrentsQueue.clear();

            return;
        }

        LoadTorrentTask task;
        try {
            task = restoreTorrentsQueue.poll();

        } catch (Exception e) {
            Log.e(TAG, Log.getStackTraceString(e));

            return;
        }

        if (task != null)
            loadTorrentsExec.execute(task);
    }

    private boolean isTorrentAlreadyRunning(String torrentId) {
        return torrentTasks.containsKey(torrentId) || adds.active(torrentId);
    }

    private final class LoadTorrentTask implements Runnable {
        private final String torrentId;
        private File saveDir = null;
        private String magnetUri = null;
        private boolean isMagnet = false;
        private boolean magnetPaused = false;
        private boolean magnetSequentialDownload = false;

        LoadTorrentTask(String torrentId) {
            this.torrentId = torrentId;
        }

        public void putMagnet(
                String magnetUri,
                File saveDir,
                boolean magnetPaused,
                boolean magnetSequentialDownload
        ) {
            this.magnetUri = magnetUri;
            this.saveDir = saveDir;
            this.magnetPaused = magnetPaused;
            this.magnetSequentialDownload = magnetSequentialDownload;
            isMagnet = true;
        }

        @Override
        public void run() {
            if (operationNotAllowed() || torrentTasks.containsKey(torrentId)) {
                runNextLoadTorrentTask();
                return;
            }
            SessionAdds.Entry entry = adds.beginRestore(torrentId, Collections.singleton(torrentId));
            if (entry == null) {
                runNextLoadTorrentTask();
                return;
            }
            try {
                if (isMagnet)
                    restoreMagnet(entry, magnetUri, saveDir, magnetPaused, magnetSequentialDownload);
                else
                    restoreDownload(entry, torrentId);

            } catch (Exception e) {
                adds.abort(entry);
                checkStop();
                runNextLoadTorrentTask();
                if (operationNotAllowed())
                    return;
                Log.e(TAG, "Unable to restore torrent from previous session: " + torrentId, e);
                Torrent torrent = repo.getTorrentById(torrentId);
                if (torrent != null) {
                    torrent.error = e.toString();
                    repo.updateTorrent(torrent);
                }

                notifyListeners((listener) ->
                        listener.onRestoreSessionError(torrentId));
            }
        }
    }

    /*
     * Guards against the two ways adding a torrent can go wrong under the
     * dynamically-selected saf_disk_io backend (see start()):
     *
     * - A v2/hybrid torrent needs async_hash2, which saf_disk_io doesn't
     *   implement -- and feeding one to it doesn't just fail cleanly, it
     *   crashes the process (SIGSEGV inside libtorrent's piece_picker). Has
     *   to be rejected here, before async_add_torrent, not after.
     * - Since the backend is chosen once for the whole session (there's no
     *   per-torrent disk_interface in libtorrent), a torrent whose own save
     *   path doesn't match the type the session actually started with (e.g.
     *   a per-torrent override into a classic folder while the session is
     *   running saf_disk_io) can't be honored either.
     */
    private void verifySafDiskIoCompatibility(TorrentInfo ti, File saveDir) {
        if (!safDiskIoActive)
            return;

        if (ti != null && ti.hasV2()) {
            throw new UnsupportedTorrentVersionException(
                    "BitTorrent v2/hybrid torrents aren't supported while SAF disk I/O is active: " + ti.name());
        }

        boolean saveDirIsSaf = saveDir != null && SafFileSystem.FakePath.isFakePath(saveDir.getPath());
        if (!saveDirIsSaf) {
            throw new MismatchedStorageBackendException(
                    "This torrent's save path isn't a SAF path, but the running session is using SAF disk I/O: " + saveDir);
        }
    }

    private void restoreMagnet(SessionAdds.Entry entry, String magnetUri, File saveDir,
                               boolean paused, boolean sequentialDownload) {
        if (operationNotAllowed())
            throw new IllegalStateException("Torrent session stopped");

        error_code ec = new error_code();
        add_torrent_params p = libtorrent.parse_magnet_uri(magnetUri, ec);
        if (ec.value() != 0)
            throw new IllegalArgumentException(ec.message());

        if (!adds.addHashes(entry, infoHashKeys(p.getInfo_hashes())))
            throw new IllegalStateException("Torrent already active: " + entry.id);

        List<MagnetPreview> cancelledPending;
        synchronized (syncMagnet) {
            if (operationNotAllowed())
                throw new IllegalStateException("Torrent session stopped");
            Set<String> hashes = adds.hashesOf(entry);
            if (findNonPreviewByHashes(hashes) != null)
                throw new IllegalStateException("Torrent already active: " + entry.id);
            cancelledPending = removeConflictingPendingPreviews(hashes);
        }
        for (var pending : cancelledPending)
            pending.fail(new IOException("Torrent is being restored"));

        download(magnetUri, saveDir, paused, sequentialDownload);
    }

    private void download(add_torrent_params p, File saveDir, Priority[] priorities,
                          boolean sequentialDownload, boolean paused) {
        TorrentInfo ti = new TorrentInfo(p.ti_ptr());
        verifySafDiskIoCompatibility(ti, saveDir);

        if (saveDir != null)
            p.setSave_path(saveDir.getAbsolutePath());

        if (priorities != null) {
            if (ti.files().numFiles() != priorities.length)
                throw new IllegalArgumentException("Priorities count should be equals to the number of files");

            byte_vector v = new byte_vector();
            for (Priority priority : priorities) {
                if (priority == null)
                    v.add(org.libtorrent4j.Priority.IGNORE.swig());
                else
                    v.add(PriorityConverter.convert(priority).swig());
            }
            p.set_file_priorities(v);
        }

        torrent_flags_t flags = p.getFlags();
        /* Force saving resume data */
        flags = flags.or_(TorrentFlags.NEED_SAVE_RESUME);

        if (settings.autoManaged)
            flags = flags.or_(TorrentFlags.AUTO_MANAGED);
        else
            flags = flags.and_(TorrentFlags.AUTO_MANAGED.inv());

        if (sequentialDownload)
            flags = flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD);
        else
            flags = flags.and_(TorrentFlags.SEQUENTIAL_DOWNLOAD.inv());

        if (paused)
            flags = flags.or_(TorrentFlags.PAUSED);
        else
            flags = flags.and_(TorrentFlags.PAUSED.inv());

        /* Apply I2P torrent flag if the torrent has .i2p trackers */
        if (settings.i2pEnabled && ti.isI2p()) {
            flags = flags.or_(TorrentFlags.I2P_TORRENT);
        }

        p.setFlags(flags);

        addDefaultTrackers(p);

        swig().async_add_torrent(p);
    }

    private void download(TorrentInfo ti, File saveDir,
                          Priority[] priorities, boolean sequentialDownload,
                          boolean paused) {
        if (operationNotAllowed())
            return;

        if (ti == null)
            throw new IllegalArgumentException("Torrent info is null");
        if (!ti.isValid())
            throw new IllegalArgumentException("Torrent info not valid");

        torrent_handle th = swig().find_torrent(ti.swig().info_hash());
        if (th != null && th.is_valid()) {
            /* Found a download with the same hash */
            return;
        }

        verifySafDiskIoCompatibility(ti, saveDir);

        add_torrent_params p = new add_torrent_params();

        p.set_ti(ti.swig());
        if (saveDir != null)
            p.setSave_path(saveDir.getAbsolutePath());

        if (priorities != null) {
            if (ti.files().numFiles() != priorities.length)
                throw new IllegalArgumentException("Priorities count should be equals to the number of files");

            byte_vector v = new byte_vector();
            for (Priority priority : priorities) {
                if (priority == null)
                    v.add(org.libtorrent4j.Priority.IGNORE.swig());
                else
                    v.add(PriorityConverter.convert(priority).swig());
            }

            p.set_file_priorities(v);
        }

        torrent_flags_t flags = p.getFlags();
        /* Force saving resume data */
        flags = flags.or_(TorrentFlags.NEED_SAVE_RESUME);

        if (settings.autoManaged)
            flags = flags.or_(TorrentFlags.AUTO_MANAGED);
        else
            flags = flags.and_(TorrentFlags.AUTO_MANAGED.inv());

        if (sequentialDownload)
            flags = flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD);
        else
            flags = flags.and_(TorrentFlags.SEQUENTIAL_DOWNLOAD.inv());

        if (paused)
            flags = flags.or_(TorrentFlags.PAUSED);
        else
            flags = flags.and_(TorrentFlags.PAUSED.inv());

        /* Apply I2P torrent flag if the torrent has .i2p trackers */
        if (settings.i2pEnabled && ti.isI2p()) {
            flags = flags.or_(TorrentFlags.I2P_TORRENT);
        }

        p.setFlags(flags);

        addDefaultTrackers(p);

        swig().async_add_torrent(p);
    }

    @Override
    public void download(
            @NonNull String magnetUri,
            File saveDir,
            boolean paused,
            boolean sequentialDownload
    ) {
        if (operationNotAllowed())
            throw new IllegalStateException("Torrent session stopped");

        error_code ec = new error_code();
        add_torrent_params p = libtorrent.parse_magnet_uri(magnetUri, ec);

        if (ec.value() != 0)
            throw new IllegalArgumentException(ec.message());

        sha1_hash info_hash = p.getInfo_hashes().get_best();
        if (info_hash == null)
            throw new IllegalArgumentException("Missing magnet hash");
        torrent_handle th = swig().find_torrent(info_hash);
        if (th != null && th.is_valid()) {
            throw new IllegalStateException("Torrent already active: " + info_hash.to_hex());
        }

        if (saveDir != null)
            p.setSave_path(saveDir.getAbsolutePath());

        if (TextUtils.isEmpty(p.getName()))
            p.setName(info_hash.to_hex());

        torrent_flags_t flags = p.getFlags();

        flags = flags.and_(TorrentFlags.AUTO_MANAGED.inv());
        if (paused)
            flags = flags.or_(TorrentFlags.PAUSED);
        else
            flags = flags.and_(TorrentFlags.PAUSED.inv());
        if (sequentialDownload)
            flags = flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD);
        else
            flags = flags.and_(TorrentFlags.SEQUENTIAL_DOWNLOAD.inv());

        p.setFlags(flags);

        addDefaultTrackers(p);

        swig().async_add_torrent(p);
    }

    void addDefaultTrackers(add_torrent_params p) {
        String[] defaultTrackers = getSettings().defaultTrackersList;
        if (defaultTrackers == null || defaultTrackers.length == 0)
            return;

        var metadata = p.ti_ptr();
        if (metadata != null && metadata.priv())
            return;

        string_vector trackers = p.getTrackers();
        if (trackers == null) {
            trackers = new string_vector();
        }
        trackers.addAll(Arrays.asList(defaultTrackers));
        p.setTrackers(trackers);
    }

    @Override
    public void setDefaultTrackersList(@NonNull String[] trackersList) {
        settings.defaultTrackersList = trackersList;
    }

    private void restoreDownload(SessionAdds.Entry entry, String id) throws IOException {
        if (operationNotAllowed())
            throw new IllegalStateException("Torrent session stopped");

        FastResume fastResume = repo.getFastResumeById(id);
        if (fastResume == null)
            throw new IOException("Fast resume data not found");

        error_code ec = new error_code();
        byte_vector buffer = Vectors.bytes2byte_vector(fastResume.data);

        bdecode_node n = new bdecode_node();
        int ret = bdecode_node.bdecode(buffer, n, ec);
        if (ret != 0)
            throw new IllegalArgumentException("Can't decode data: " + ec.message());
        ec.clear();

        add_torrent_params p = libtorrent.read_resume_data(n, ec);
        if (ec.value() != 0)
            throw new IllegalArgumentException("Unable to read the resume data: " + ec.message());

        if (!adds.addHashes(entry, infoHashKeys(p.getInfo_hashes())))
            throw new IllegalStateException("Torrent already active: " + id);

        torrent_flags_t flags = p.getFlags();
        /* Disable force saving resume data, because they already have */
        flags = flags.and_(TorrentFlags.NEED_SAVE_RESUME.inv());

        if (settings.autoManaged)
            flags = flags.or_(TorrentFlags.AUTO_MANAGED);
        else
            flags = flags.and_(TorrentFlags.AUTO_MANAGED.inv());

        /* I2P flag is already persisted in fast resume data, but ensure
         * it's set if I2P is enabled and the torrent has .i2p trackers.
         * libtorrent handles this automatically when loading resume data. */

        p.setFlags(flags);

        List<MagnetPreview> cancelledPending;
        synchronized (syncMagnet) {
            /* After reading the metadata some time may have passed */
            if (operationNotAllowed())
                throw new IllegalStateException("Torrent session stopped");
            Set<String> hashes = adds.hashesOf(entry);
            if (findNonPreviewByHashes(hashes) != null)
                throw new IllegalStateException("Torrent already active: " + id);
            cancelledPending = removeConflictingPendingPreviews(hashes);
        }
        for (var pending : cancelledPending)
            pending.fail(new IOException("Torrent is being restored"));

        swig().async_add_torrent(p);
    }
}
