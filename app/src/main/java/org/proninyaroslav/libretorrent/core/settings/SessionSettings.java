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

package org.proninyaroslav.libretorrent.core.settings;

import androidx.annotation.NonNull;

import org.libtorrent4j.Pair;
import org.proninyaroslav.libretorrent.BuildConfig;

import java.util.Random;

public class SessionSettings
{
    public static final int DEFAULT_ACTIVE_DOWNLOADS = 4;
    public static final int DEFAULT_ACTIVE_SEEDS = 4;
    public static final int DEFAULT_MAX_PEER_LIST_SIZE = 200;
    public static final int DEFAULT_TICK_INTERVAL = 1000;
    public static final int DEFAULT_INACTIVITY_TIMEOUT = 60;
    public static final int MIN_CONNECTIONS_LIMIT = 2;
    public static final int DEFAULT_CONNECTIONS_LIMIT = 200;
    public static final int DEFAULT_CONNECTIONS_LIMIT_PER_TORRENT = 40;
    public static final int DEFAULT_UPLOADS_LIMIT_PER_TORRENT = 4;
    public static final int DEFAULT_ACTIVE_LIMIT = 6;
    public static final int DEFAULT_DOWNLOAD_RATE_LIMIT = 0;
    public static final int DEFAULT_UPLOAD_RATE_LIMIT = 0;
    public static final boolean DEFAULT_DHT_ENABLED = true;
    public static final boolean DEFAULT_LSD_ENABLED = true;
    public static final boolean DEFAULT_UTP_ENABLED = true;
    public static final boolean DEFAULT_UPNP_ENABLED = true;
    public static final boolean DEFAULT_NATPMP_ENABLED = true;
    public static final EncryptMode DEFAULT_ENCRYPT_MODE = EncryptMode.ENABLED;
    public static final boolean DEFAULT_AUTO_MANAGED = false;
    public static final String DEFAULT_INETADDRESS = "0.0.0.0";
    public static final int DEFAULT_PORT_RANGE_FIRST = 37000;
    public static final int DEFAULT_PORT_RANGE_SECOND = 57010;
    public static final ProxyType DEFAULT_PROXY_TYPE = ProxyType.NONE;
    public static final String DEFAULT_PROXY_ADDRESS = "";
    public static final int DEFAULT_PROXY_PORT = 8080;
    public static final boolean DEFAULT_PROXY_PEERS_TOO = true;
    public static final boolean DEFAULT_PROXY_REQUIRE_ALL_CONNECTIONS = false;
    public static final boolean DEFAULT_PROXY_REQUIRES_AUTH = false;
    public static final String DEFAULT_PROXY_LOGIN = "";
    public static final String DEFAULT_PROXY_PASSWORD = "";
    public static final boolean DEFAULT_ANONYMOUS_MODE = false;
    public static final boolean DEFAULT_SEEDING_OUTGOING_CONNECTIONS = true;
    public static final boolean DEFAULT_LOGGING = BuildConfig.SESSION_LOGGING;
    public static final int DEFAULT_MAX_LOG_SIZE = 10000;
    public static final boolean DEFAULT_LOG_SESSION_FILTER = true;
    public static final boolean DEFAULT_LOG_DHT_FILTER = false;
    public static final boolean DEFAULT_LOG_PEER_FILTER = false;
    public static final boolean DEFAULT_LOG_PORTMAP_FILTER = false;
    public static final boolean DEFAULT_LOG_TORRENT_FILTER = false;
    public static final boolean DEFAULT_USE_RANDOM_PORT = true;
    public static final boolean DEFAULT_VALIDATE_HTTPS_TRACKERS = true;
    public static final boolean DEFAULT_POSIX_DISK_IO = false;
    // I2P defaults
    public static final String DEFAULT_I2P_HOSTNAME = "127.0.0.1";
    public static final int DEFAULT_I2P_PORT = 7656;
    public static final boolean DEFAULT_ALLOW_I2P_MIXED = false;
    public static final int DEFAULT_I2P_INBOUND_QUANTITY = 3;
    public static final int DEFAULT_I2P_OUTBOUND_QUANTITY = 3;
    public static final int DEFAULT_I2P_INBOUND_LENGTH = 3;
    public static final int DEFAULT_I2P_OUTBOUND_LENGTH = 3;
    public static final int DEFAULT_I2P_INBOUND_LENGTH_VARIANCE = 0;
    public static final int DEFAULT_I2P_OUTBOUND_LENGTH_VARIANCE = 0;

    public int activeDownloads = DEFAULT_ACTIVE_DOWNLOADS;
    public int activeSeeds = DEFAULT_ACTIVE_SEEDS;
    public int maxPeerListSize = DEFAULT_MAX_PEER_LIST_SIZE;
    public int tickInterval = DEFAULT_TICK_INTERVAL;
    public int inactivityTimeout = DEFAULT_INACTIVITY_TIMEOUT;
    public int connectionsLimit = DEFAULT_CONNECTIONS_LIMIT;
    public int connectionsLimitPerTorrent = DEFAULT_CONNECTIONS_LIMIT_PER_TORRENT;
    public int uploadsLimitPerTorrent = DEFAULT_UPLOADS_LIMIT_PER_TORRENT;
    public int activeLimit = DEFAULT_ACTIVE_LIMIT;
    public int portRangeFirst = DEFAULT_PORT_RANGE_FIRST;
    public int portRangeSecond = DEFAULT_PORT_RANGE_SECOND;
    public int downloadRateLimit = DEFAULT_DOWNLOAD_RATE_LIMIT;
    public int uploadRateLimit = DEFAULT_UPLOAD_RATE_LIMIT;
    public boolean dhtEnabled = DEFAULT_DHT_ENABLED;
    public boolean lsdEnabled = DEFAULT_LSD_ENABLED;
    public boolean utpEnabled = DEFAULT_UTP_ENABLED;
    public boolean upnpEnabled = DEFAULT_UPNP_ENABLED;
    public boolean natPmpEnabled = DEFAULT_NATPMP_ENABLED;
    public EncryptMode encryptModeOutcoming = DEFAULT_ENCRYPT_MODE;
    public EncryptMode encryptModeIncoming = DEFAULT_ENCRYPT_MODE;
    public boolean autoManaged = DEFAULT_AUTO_MANAGED;
    public String inetAddress = DEFAULT_INETADDRESS;
    public ProxyType proxyType = DEFAULT_PROXY_TYPE;
    public String proxyAddress = DEFAULT_PROXY_ADDRESS;
    public int proxyPort = DEFAULT_PROXY_PORT;
    public boolean proxyPeersToo = DEFAULT_PROXY_PEERS_TOO;
    public boolean proxyRequireAllConnections = DEFAULT_PROXY_REQUIRE_ALL_CONNECTIONS;
    public boolean proxyRequiresAuth = DEFAULT_PROXY_REQUIRES_AUTH;
    public String proxyLogin = DEFAULT_PROXY_LOGIN;
    public String proxyPassword = DEFAULT_PROXY_PASSWORD;
    public boolean anonymousMode = DEFAULT_ANONYMOUS_MODE;
    public boolean seedingOutgoingConnections = DEFAULT_SEEDING_OUTGOING_CONNECTIONS;
    public boolean logging = DEFAULT_LOGGING;
    public int maxLogSize = DEFAULT_MAX_LOG_SIZE;
    public boolean logSessionFilter = DEFAULT_LOG_SESSION_FILTER;
    public boolean logDhtFilter = DEFAULT_LOG_DHT_FILTER;
    public boolean logPeerFilter = DEFAULT_LOG_PEER_FILTER;
    public boolean logPortmapFilter = DEFAULT_LOG_PORTMAP_FILTER;
    public boolean logTorrentFilter = DEFAULT_LOG_TORRENT_FILTER;
    public boolean useRandomPort = DEFAULT_USE_RANDOM_PORT;
    public String[] defaultTrackersList = new String[]{};
    public boolean validateHttpsTrackers = DEFAULT_VALIDATE_HTTPS_TRACKERS;
    public boolean posixDiskIo = DEFAULT_POSIX_DISK_IO;
    /*
     * The configured default save location, as a serialized Uri. Determines
     * disk I/O backend choice at session start: a "content://" (SAF) value
     * selects saf_disk_io (see TorrentSessionImpl#isSafDiskIoActive), a
     * "file://" one behaves exactly as before. No separate on/off setting --
     * this is the single source of truth, mirroring SettingsRepository's own
     * saveTorrentsIn().
     */
    public String saveTorrentsIn = "";

    // I2P settings
    public boolean i2pEnabled = false;
    public String i2pHostname = "127.0.0.1";
    public int i2pPort = 7656;
    public boolean allowI2pMixed = false;
    public int i2pInboundQuantity = 3;
    public int i2pOutboundQuantity = 3;
    public int i2pInboundLength = 3;
    public int i2pOutboundLength = 3;
    public int i2pInboundLengthVariance = 0;
    public int i2pOutboundLengthVariance = 0;

    public SessionSettings() {}

    public SessionSettings(SessionSettings other)
    {
        this.activeDownloads = other.activeDownloads;
        this.activeSeeds = other.activeSeeds;
        this.maxPeerListSize = other.maxPeerListSize;
        this.tickInterval = other.tickInterval;
        this.inactivityTimeout = other.inactivityTimeout;
        this.connectionsLimit = other.connectionsLimit;
        this.connectionsLimitPerTorrent = other.connectionsLimitPerTorrent;
        this.uploadsLimitPerTorrent = other.uploadsLimitPerTorrent;
        this.activeLimit = other.activeLimit;
        this.portRangeFirst = other.portRangeFirst;
        this.portRangeSecond = other.portRangeSecond;
        this.downloadRateLimit = other.downloadRateLimit;
        this.uploadRateLimit = other.uploadRateLimit;
        this.dhtEnabled = other.dhtEnabled;
        this.lsdEnabled = other.lsdEnabled;
        this.utpEnabled = other.utpEnabled;
        this.upnpEnabled = other.upnpEnabled;
        this.natPmpEnabled = other.natPmpEnabled;
        this.encryptModeIncoming = other.encryptModeIncoming;
        this.encryptModeOutcoming = other.encryptModeOutcoming;
        this.autoManaged = other.autoManaged;
        this.inetAddress = other.inetAddress;
        this.proxyType = other.proxyType;
        this.proxyAddress = other.proxyAddress;
        this.proxyPort = other.proxyPort;
        this.proxyPeersToo = other.proxyPeersToo;
        this.proxyRequireAllConnections = other.proxyRequireAllConnections;
        this.proxyRequiresAuth = other.proxyRequiresAuth;
        this.proxyLogin = other.proxyLogin;
        this.proxyPassword = other.proxyPassword;
        this.anonymousMode = other.anonymousMode;
        this.seedingOutgoingConnections = other.seedingOutgoingConnections;
        this.logging = other.logging;
        this.maxLogSize = other.maxLogSize;
        this.logSessionFilter = other.logSessionFilter;
        this.logDhtFilter = other.logDhtFilter;
        this.logPeerFilter = other.logPeerFilter;
        this.logPortmapFilter = other.logPortmapFilter;
        this.logTorrentFilter = other.logTorrentFilter;
        this.useRandomPort = other.useRandomPort;
        this.defaultTrackersList = other.defaultTrackersList;
        this.validateHttpsTrackers = other.validateHttpsTrackers;
        this.posixDiskIo = other.posixDiskIo;
        this.saveTorrentsIn = other.saveTorrentsIn;

        this.i2pEnabled = other.i2pEnabled;
        this.i2pHostname = other.i2pHostname;
        this.i2pPort = other.i2pPort;
        this.allowI2pMixed = other.allowI2pMixed;
        this.i2pInboundQuantity = other.i2pInboundQuantity;
        this.i2pOutboundQuantity = other.i2pOutboundQuantity;
        this.i2pInboundLength = other.i2pInboundLength;
        this.i2pOutboundLength = other.i2pOutboundLength;
        this.i2pInboundLengthVariance = other.i2pInboundLengthVariance;
        this.i2pOutboundLengthVariance = other.i2pOutboundLengthVariance;
    }

    public enum EncryptMode
    {
        ENABLED(0),

        FORCED(1),

        DISABLED(2);

        EncryptMode(int val)
        {
            this.val = val;
        }

        private final int val;

        public int value()
        {
            return val;
        }

        public static EncryptMode fromValue(int value)
        {
            EncryptMode[] enumValues = EncryptMode.class.getEnumConstants();
            assert enumValues != null;
            for (EncryptMode ev : enumValues) {
                if (ev.value() == value)
                    return ev;
            }
            throw new IllegalArgumentException("Invalid value");
        }
    }

    public enum ProxyType
    {
        NONE(0),
        SOCKS4(1),
        SOCKS5(2),
        HTTP(3);

        private final int value;

        ProxyType(int value)
        {
            this.value = value;
        }

        public static ProxyType fromValue(int value)
        {
            ProxyType[] enumValues = ProxyType.class.getEnumConstants();
            assert enumValues != null;
            for (ProxyType ev : enumValues) {
                if (ev.value() == value) {
                    return ev;
                }
            }

            return NONE;
        }

        public int value()
        {
            return value;
        }
    }

    /*
     * Get the first port in range [37000, 57000] and the second `first` + 10
     */

    @NonNull
    public static Pair<Integer, Integer> getRandomRangePort()
    {
        int port = DEFAULT_PORT_RANGE_FIRST + new Random().nextInt(
                DEFAULT_PORT_RANGE_SECOND - 10 - DEFAULT_PORT_RANGE_FIRST);

        return new Pair<>(port , port + 10);
    }
}
