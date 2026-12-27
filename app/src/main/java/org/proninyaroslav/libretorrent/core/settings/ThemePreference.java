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

package org.proninyaroslav.libretorrent.core.settings;

import com.squareup.moshi.JsonDataException;
import com.squareup.moshi.Moshi;
import com.squareup.moshi.Types;
import com.squareup.moshi.adapters.PolymorphicJsonAdapterFactory;

import org.proninyaroslav.libretorrent.core.model.data.preferences.PrefTheme;

import java.io.IOException;
import java.util.Map;

final class ThemePreference {
    private ThemePreference() {}

    private static final Moshi moshi = new Moshi.Builder()
            .add(PolymorphicJsonAdapterFactory.of(PrefTheme.class, "type")
                    .withSubtype(PrefTheme.System.class, "system")
                    .withSubtype(PrefTheme.Light.class, "light")
                    .withSubtype(PrefTheme.Dark.class, "dark")
            )
            .build();

    record Decoded(PrefTheme theme, boolean legacyBlack) {}

    static Decoded decode(String json) {
        if (json != null) {
            try {
                var theme = moshi.adapter(PrefTheme.class).fromJson(json);
                // The subtype is authoritative; a persisted id may be inconsistent.
                if (theme instanceof PrefTheme.Dark) {
                    return new Decoded(new PrefTheme.Dark(), false);
                } else if (theme instanceof PrefTheme.Light) {
                    return new Decoded(new PrefTheme.Light(), false);
                } else if (theme instanceof PrefTheme.System) {
                    return new Decoded(new PrefTheme.System(), false);
                }
            } catch (JsonDataException e) {
                // Older releases stored Black as a separate theme subtype.
                try {
                    var type = Types.newParameterizedType(Map.class, String.class, Object.class);
                    Map<String, Object> legacy = moshi.<Map<String, Object>>adapter(type).fromJson(json);
                    if (legacy != null && "black".equals(legacy.get("type"))) {
                        return new Decoded(new PrefTheme.Dark(), true);
                    }
                } catch (IOException | JsonDataException ignored) {
                    // Invalid preference: fall back to the system theme below.
                }
            } catch (IOException ignored) {
                // Invalid preference: fall back to the system theme below.
            }
        }
        return new Decoded(new PrefTheme.System(), false);
    }

    static String encode(PrefTheme theme) {
        return moshi.adapter(PrefTheme.class).toJson(theme);
    }
}
