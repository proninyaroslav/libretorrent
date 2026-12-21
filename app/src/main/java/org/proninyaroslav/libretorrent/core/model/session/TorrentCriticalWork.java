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
    private final BehaviorSubject<State> state = BehaviorSubject.createDefault(State.IDLE);
    private enum State { BUSY, IDLE, FINAL_SAVE_FAILED }
    private boolean finalSaveFailed;
    private boolean moving;
    private boolean saving;
    private boolean saveAgain;
    private int finalRetries;
    private boolean finalSave;

    synchronized void setMoving(boolean moving) {
        this.moving = moving;
        publishState();
    }

    synchronized boolean beginSave(boolean force) {
        if (saving) {
            saveAgain |= force;
            return false;
        }
        saving = true;
        publishState();
        return true;
    }

    synchronized boolean beginFinalSave() {
        finalSave = true;
        finalRetries = 1;
        return beginSave(true);
    }

    // Keep shutdown waiting across a queued priority change or final save.
    synchronized boolean finishSave(boolean success) {
        if (saveAgain) {
            saveAgain = false;
            return true;
        }
        if (finalSave && !success && finalRetries > 0) {
            finalRetries--;
            return true;
        }
        finalSaveFailed = finalSave && !success;
        finalSave = false;
        saving = false;
        publishState();
        return false;
    }

    private void publishState() {
        state.onNext(moving || saving ? State.BUSY
                : finalSaveFailed ? State.FINAL_SAVE_FAILED : State.IDLE);
    }

    Completable awaitIdle() {
        return state.filter(value -> value != State.BUSY).firstOrError()
                .flatMapCompletable(value -> value == State.FINAL_SAVE_FAILED
                        ? Completable.error(new IllegalStateException("Final resume data save failed"))
                        : Completable.complete());
    }
}
