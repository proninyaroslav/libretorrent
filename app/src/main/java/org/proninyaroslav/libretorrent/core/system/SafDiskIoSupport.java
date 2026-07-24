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

import android.util.Log;

import org.libtorrent4j.SessionParams;

/**
 * Reflective bridge to {@code SafDiskIoInstallerImpl}, which only exists
 * when the app was built with {@code -Plibretorrent.useSafDiskIoSnapshot=true}
 * (see app/build.gradle) against a libtorrent4j build that actually includes
 * `saf_disk_io`. This is the one place that indirection is needed -- every
 * other class involved talks only to the {@link SafDiskIoInstaller}
 * interface or plain SAF/session types that are always present.
 * <p>
 * On a normal build (the impl class doesn't exist at all), {@link #tryInstall}
 * simply fails to find it and returns {@code false}, so callers fall back to
 * the regular disk I/O backend -- this is expected, not an error condition,
 * for anyone who hasn't opted into the experimental snapshot build.
 */
public final class SafDiskIoSupport {
    private static final String TAG = SafDiskIoSupport.class.getSimpleName();
    private static final String IMPL_CLASS =
            "org.proninyaroslav.libretorrent.core.system.SafDiskIoInstallerImpl";

    private SafDiskIoSupport() {
    }

    public static boolean tryInstall(SessionParams params, SafFileSystem safFs) {
        try {
            Class<?> implClass = Class.forName(IMPL_CLASS);
            SafDiskIoInstaller installer = (SafDiskIoInstaller) implClass.getDeclaredConstructor().newInstance();
            installer.install(params, safFs);

            return true;

        } catch (ClassNotFoundException e) {
            Log.w(TAG, "The configured save location is a SAF path, but this build of " +
                    "libretorrent wasn't compiled against a libtorrent4j snapshot that " +
                    "includes saf_disk_io -- falling back to the default disk I/O backend, " +
                    "which can't write through a SAF path. See app/build.gradle's " +
                    "useSafDiskIoSnapshot for how to build against one.");
            return false;

        } catch (ReflectiveOperationException e) {
            Log.e(TAG, "Failed to install SAF disk I/O backend", e);
            return false;
        }
    }
}
