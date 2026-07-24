/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@mail.ru>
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

package org.proninyaroslav.libretorrent.core.system;

import android.content.ContentResolver;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.documentfile.provider.DocumentFile;

import org.libtorrent4j.swig.disk_io_file_provider;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Bridges libtorrent4j's {@code disk_interface} extension point (the
 * `saf_disk_io` backend in proninyaroslav/libtorrent4j's `disk_interface`
 * branch) to {@link SafFileSystem}, so a session can write torrent data
 * directly into a SAF tree instead of a plain filesystem path.
 * <p>
 * This is a SWIG director subclass -- there's no other example of one in
 * this codebase to mirror (the other libtorrent4j callbacks used here, e.g.
 * {@code AlertListener}, are plain Java interfaces, not directors). The
 * only requirement is extending {@link disk_io_file_provider} and
 * overriding its methods; the no-arg superclass constructor self-registers
 * with the native side.
 * <p>
 * `save_path`/`relative_path` strings arriving from native code are exactly
 * {@link SafFileSystem.FakePath}'s serialized form -- this is the existing
 * contract already produced by {@code FileSystemFacade.makeFileSystemPath()}
 * for a SAF download directory, not a new format invented here.
 * <p>
 * There is no channel back to native code for a real failure reason (no
 * errno equivalent in the `disk_interface` callback contract), so every
 * method here degrades to the interface's own failure sentinel ({@code -1}
 * or {@code false}) on any error, after logging it. That surfaces to
 * libtorrent as a generic disk I/O failure -- a known, accepted limitation
 * inherited from the native side, not something this class attempts to fix.
 */
public class SafDiskIoFileProvider extends disk_io_file_provider {
    private static final String TAG = SafDiskIoFileProvider.class.getSimpleName();

    private final SafFileSystem safFs;

    public SafDiskIoFileProvider(@NonNull SafFileSystem safFs) {
        this.safFs = safFs;
    }

    @Override
    public int open_file(String infoHash, int fileIndex, String relativePath, String savePath) {
        try {
            SafFileSystem.FakePath target = resolveFile(savePath, relativePath);
            if (target == null) {
                return -1;
            }
            return safFs.openFD(target, "rw");

        } catch (Throwable e) {
            Log.e(TAG, "open_file failed: " + relativePath + " in " + savePath, e);
            return -1;
        }
    }

    @Override
    public void release_file(String infoHash, int fileIndex, int fd, String relativePath, String savePath) {
        /* Native code owns and closes the raw fd it was handed by open_file -- nothing to do here. */
    }

    @Override
    public boolean delete_file(String infoHash, int fileIndex, String relativePath, String savePath) {
        try {
            SafFileSystem.FakePath target = resolveFile(savePath, relativePath);
            if (target == null) {
                return false;
            }
            return safFs.delete(target);

        } catch (FileNotFoundException e) {
            return false;
        } catch (Throwable e) {
            Log.e(TAG, "delete_file failed: " + relativePath + " in " + savePath, e);
            return false;
        }
    }

    @Override
    public boolean rename_file(String infoHash, int fileIndex, String relativePath, String savePath, String newName) {
        try {
            SafFileSystem.FakePath target = resolveFile(savePath, relativePath);
            if (target == null) {
                return false;
            }
            Uri fileUri = safFs.getFileUri(target, false);
            if (fileUri == null) {
                return false;
            }
            DocumentFile file = DocumentFile.fromSingleUri(safFs.appContext(), fileUri);
            if (file == null || !file.renameTo(newName)) {
                return false;
            }
            /* renameTo() can change the effective document identity/path;
             * the old cache entry (keyed by the pre-rename FakePath string)
             * would otherwise keep resolving to a stale DocumentFile. */
            SafFileSystem.invalidateCache(target.toString());

            return true;

        } catch (Throwable e) {
            Log.e(TAG, "rename_file failed: " + relativePath + " in " + savePath + " -> " + newName, e);
            return false;
        }
    }

    @Override
    public boolean move_storage(String infoHash, String oldSavePath, String newSavePath) {
        try {
            SafFileSystem.FakePath oldPath = SafFileSystem.FakePath.deserialize(oldSavePath);
            SafFileSystem.FakePath newPath = SafFileSystem.FakePath.deserialize(newSavePath);
            if (oldPath == null || newPath == null) {
                return false;
            }
            if (!TextUtils.equals(oldPath.safRoot().getAuthority(), newPath.safRoot().getAuthority())) {
                /* No file-index enumeration is passed to move_storage, only
                 * two whole-path strings -- there's no reliable way to copy
                 * an arbitrary set of files across two unrelated SAF roots
                 * from here without risking orphaned partial copies. Fail
                 * cleanly instead; same-root moves (the common case: saving
                 * under a different subfolder of the same tree) are the
                 * supported path below. */
                Log.w(TAG, "move_storage: cross-root moves aren't supported (" +
                        oldPath.safRoot() + " -> " + newPath.safRoot() + ")");
                return false;
            }

            Uri sourceUri = safFs.getFileUri(oldPath, false);
            if (sourceUri == null) {
                return false;
            }
            Uri sourceParentUri = safFs.getParentDirUri(sourceUri);
            if (sourceParentUri == null) {
                return false;
            }

            SafFileSystem.FakePath newParentPath = parentOf(newPath);
            Uri targetParentUri = safFs.getFileUri(newParentPath, true);
            if (targetParentUri == null) {
                return false;
            }

            ContentResolver resolver = safFs.appContext().getContentResolver();
            Uri movedUri = DocumentsContract.moveDocument(resolver, sourceUri, sourceParentUri, targetParentUri);
            if (movedUri == null) {
                return false;
            }

            String oldName = lastSegment(oldPath.relativePath());
            String newName = lastSegment(newPath.relativePath());
            if (!TextUtils.equals(oldName, newName)) {
                DocumentsContract.renameDocument(resolver, movedUri, newName);
            }

            SafFileSystem.invalidateCache(oldPath.toString());

            return true;

        } catch (Throwable e) {
            Log.e(TAG, "move_storage failed: " + oldSavePath + " -> " + newSavePath, e);
            return false;
        }
    }

    private static SafFileSystem.FakePath resolveFile(String savePath, String relativePath) {
        SafFileSystem.FakePath base = SafFileSystem.FakePath.deserialize(savePath);
        if (base == null) {
            return null;
        }
        String joined = TextUtils.isEmpty(base.relativePath())
                ? relativePath
                : base.relativePath() + File.separator + relativePath;

        return new SafFileSystem.FakePath(base.safRoot(), joined);
    }

    private static SafFileSystem.FakePath parentOf(SafFileSystem.FakePath path) {
        String[] nodes = path.makeRelativePathNodes();
        if (nodes.length <= 1) {
            return new SafFileSystem.FakePath(path.safRoot(), "");
        }
        StringBuilder parent = new StringBuilder();
        for (int i = 0; i < nodes.length - 1; i++) {
            if (i > 0) {
                parent.append(File.separator);
            }
            parent.append(nodes[i]);
        }

        return new SafFileSystem.FakePath(path.safRoot(), parent.toString());
    }

    private static String lastSegment(String relativePath) {
        if (TextUtils.isEmpty(relativePath)) {
            return relativePath;
        }
        int idx = relativePath.lastIndexOf(File.separatorChar);

        return idx < 0 ? relativePath : relativePath.substring(idx + 1);
    }
}
