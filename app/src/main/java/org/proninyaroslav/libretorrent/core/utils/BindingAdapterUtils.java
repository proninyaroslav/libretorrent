/*
 * Copyright (C) 2019-2025 Yaroslav Pronin <proninyaroslav@mail.ru>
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

package org.proninyaroslav.libretorrent.core.utils;

import android.content.Context;
import android.os.Build;
import android.text.BidiFormatter;
import android.text.format.Formatter;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.databinding.BindingAdapter;

import org.proninyaroslav.libretorrent.R;
import org.proninyaroslav.libretorrent.core.model.data.TorrentInfo;
import org.proninyaroslav.libretorrent.core.model.data.metainfo.TorrentMetaInfo;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class BindingAdapterUtils {
    private static final String[] BINARY_FILE_SIZE_UNITS = { "KiB", "MiB", "GiB", "TiB", "PiB" };

    public static String formatTorrentFileSize(@NonNull Context context, long bytes) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O || bytes <= 900) {
            return Formatter.formatFileSize(context, bytes);
        }

        // Android 7 uses powers of 1024 with decimal unit labels.
        float size = bytes / 1024f;
        int unit = 0;
        while (size > 900 && unit < BINARY_FILE_SIZE_UNITS.length - 1) {
            size /= 1024;
            unit++;
        }
        var locale = context.getResources().getConfiguration().getLocales().get(0);
        var text = String.format(locale, size < 100 ? "%.2f %s" : "%.0f %s",
                size, BINARY_FILE_SIZE_UNITS[unit]);
        return BidiFormatter.getInstance(locale).unicodeWrap(text);
    }

    @BindingAdapter(value = {"fileSize", "formatFileSize"}, requireAll = false)
    public static void formatFileSize(@NonNull TextView view,
                                      long fileSize,
                                      @Nullable String formatFileSize) {
        Context context = view.getContext();
        String sizeStr = (fileSize >= 0 ?
                Formatter.formatFileSize(context, fileSize) :
                context.getString(R.string.not_available));
        view.setText((formatFileSize == null ? sizeStr : String.format(formatFileSize, sizeStr)));
    }

    @BindingAdapter({"formatDate"})
    public static void formatDate(@NonNull TextView view, long date) {
        view.setText(SimpleDateFormat.getDateTimeInstance()
                .format(new Date(date)));
    }

    public static String formatProgress(@NonNull Context context,
                                        long downloaded,
                                        long total,
                                        int progress) {
        return context.getString(R.string.download_counter_template,
                formatTorrentFileSize(context, progress == 100 ? total : downloaded),
                formatTorrentFileSize(context, total),
                progress);
    }

    public static String formatETA(@NonNull Context context,
                                   long ETA) {
        return ETA <= 0 || ETA >= TorrentInfo.MAX_ETA
                ? Utils.INFINITY_SYMBOL
                : DateUtils.formatElapsedTime(context, ETA);
    }

    @BindingAdapter(value = {"floatNum", "floatPrecision"}, requireAll = false)
    public static void formatFloat(@NonNull TextView view, double floatNum, int floatPrecision) {
        view.setText(String.format(Locale.getDefault(),
                "%,." + (floatPrecision <= 0 ? 3 : floatPrecision) + "f",
                floatNum));
    }

    public static String formatPieces(@NonNull Context context,
                                      int downloadedPieces,
                                      int numPieces,
                                      int pieceLength) {
        return context.getString(R.string.torrent_pieces_template,
                downloadedPieces,
                numPieces,
                Formatter.formatFileSize(context, pieceLength));
    }

    public static String formatSpeed(@NonNull Context context,
                                     long uploadSpeed,
                                     long downloadSpeed) {
        return context.getString(R.string.download_upload_speed_template,
                Formatter.formatFileSize(context, downloadSpeed),
                Formatter.formatFileSize(context, uploadSpeed));
    }

    public static String formatPiecesInfo(@NonNull Context context,
                                          int downloadedPieces,
                                          int allPiecesCount,
                                          int pieceLength) {
        String pieceLengthStr = Formatter.formatFileSize(context, pieceLength);

        return context.getString(R.string.torrent_pieces_template,
                downloadedPieces, allPiecesCount, pieceLengthStr);
    }

    @BindingAdapter(value = {"torrentFilesSize", "torrentFilesCount"})
    public static void formatTorrentSize(@NonNull TextView view, long filesSize, int filesCount) {
        var context = view.getContext();
        var sizeStr = (filesSize >= 0 ?
                Formatter.formatFileSize(context, filesSize) :
                context.getString(R.string.not_available));
        setTorrentSizeText(view, sizeStr, filesCount);
    }

    @BindingAdapter("torrentMetaInfoSize")
    public static void formatTorrentMetaInfoSize(@NonNull TextView view, @Nullable TorrentMetaInfo metaInfo) {
        var context = view.getContext();
        var size = metaInfo == null ? context.getString(R.string.not_available)
                : formatTorrentFileSize(context, metaInfo.torrentSize);
        setTorrentSizeText(view, size, metaInfo == null ? 0 : metaInfo.fileCount);
    }

    private static void setTorrentSizeText(TextView view, String sizeStr, int filesCount) {
        view.setText(view.getResources().getQuantityString(
                R.plurals.torrent_info_size_template_plural, filesCount, sizeStr, filesCount));
    }
}
