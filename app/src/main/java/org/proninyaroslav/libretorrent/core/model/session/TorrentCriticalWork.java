/*
 * Copyright (C) 2026 Yaroslav Pronin <proninyaroslav@gmail.com>
 * Copyright (C) 2019, 2020 Yaroslav Pronin <proninyaroslav@mail.ru>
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

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.subjects.BehaviorSubject;

class TorrentCriticalWork {
    private final BehaviorSubject<Boolean> busy = BehaviorSubject.createDefault(false);
    private boolean moving;
    private boolean saving;
    private boolean saveAgain;

    synchronized void setMoving(boolean moving) {
        this.moving = moving;
        busy.onNext(moving || saving);
    }

    synchronized boolean beginSave(boolean force) {
        if (saving) {
            saveAgain |= force;
            return false;
        }
        saving = true;
        busy.onNext(true);
        return true;
    }

    // Keep shutdown waiting across a queued priority change or final save.
    synchronized boolean finishSave() {
        if (saveAgain) {
            saveAgain = false;
            return true;
        }
        saving = false;
        busy.onNext(moving);
        return false;
    }

    Completable awaitIdle() {
        return busy.filter(active -> !active).firstOrError().ignoreElement();
    }
}
