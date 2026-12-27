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

import org.libtorrent4j.AddTorrentParams;
import org.libtorrent4j.TorrentHandle;
import org.libtorrent4j.TorrentInfo;
import org.libtorrent4j.swig.add_torrent_params;
import org.proninyaroslav.libretorrent.core.exception.DecodeException;
import org.proninyaroslav.libretorrent.core.model.data.metainfo.TorrentMetaInfo;

import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;

import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.subjects.SingleSubject;

// Session-owned. Never retain a borrowed torrent_file_ptr after removing the handle.
final class MagnetPreview {
    final String uri;
    final HashSet<String> hashes = new HashSet<>(2);
    private final SingleSubject<TorrentMetaInfo> result = SingleSubject.create();
    private final HashSet<Single<TorrentMetaInfo>> owners = new HashSet<>();
    TorrentHandle temporary;
    add_torrent_params params;
    TorrentMetaInfo info;

    MagnetPreview(String uri) {
        this.uri = uri;
    }

    MagnetPreview(String uri, Collection<String> hashes) {
        this.uri = uri;
        this.hashes.addAll(hashes);
    }

    boolean matchesAny(Collection<String> other) {
        for (String hash : other) {
            if (hashes.contains(hash))
                return true;
        }
        return false;
    }

    Single<TorrentMetaInfo> acquire() {
        var owner = result.hide();
        owners.add(owner);
        return owner;
    }

    boolean release(Single<TorrentMetaInfo> owner) {
        return owners.remove(owner) && owners.isEmpty();
    }

    void prepare(TorrentInfo ti, add_torrent_params resume) throws IOException, DecodeException {
        if (ti == null || !ti.isValid())
            throw new IOException("Missing magnet metadata");

        var copy = AddTorrentParams.parseMagnetUri(uri).swig();
        copy.set_ti(ti.swig());
        copy.setInfo_hashes(ti.infoHashes().swig());
        info = new TorrentMetaInfo(ti, resume);
        hashes.addAll(TorrentSessionImpl.infoHashKeys(ti.infoHashes()));
        params = copy;
    }

    // Each attempt changes flags, priorities, trackers and save path independently.
    add_torrent_params copyParams() {
        var copy = AddTorrentParams.parseMagnetUri(uri).swig();
        copy.set_ti(params.ti_ptr());
        copy.setInfo_hashes(params.getInfo_hashes());
        return copy;
    }

    void fail(Exception error) {
        result.onError(error);
    }

    void publish() {
        result.onSuccess(info);
    }
}
