/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.network.discovery;

import com.jme3.network.transport.TransportSettings;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tells a {@link GameDirectory} what to look for, and with whose help.
 *
 * <p>Without any relays, only games in the local network are found. The engine
 * has no default for relays and STUN servers, because they belong to somebody:
 * use your own, or those of others within their rules.
 */
public final class DirectorySettings {

    /** The port on which hosts listen in the local network, unless changed. */
    public static final int DEFAULT_LOCAL_PORT = 5121;

    private final String gameName;
    private final int version;
    private final List<URI> relays = new ArrayList<>();
    private final List<String> stunServers = new ArrayList<>();
    private int localPort = DEFAULT_LOCAL_PORT;
    private boolean portMapping = true;
    private TransportSettings clientSettings = new TransportSettings();

    /**
     * Creates settings that only use the local network.
     *
     * @param gameName the name of the game, the same as for its server
     * @param version the version, the same as for its server. Players only see
     * games with their own version.
     */
    public DirectorySettings(String gameName, int version) {
        if (gameName == null || gameName.isEmpty()) {
            throw new IllegalArgumentException("The game needs a name");
        }
        this.gameName = gameName;
        this.version = version;
    }

    DirectorySettings copy() {
        DirectorySettings copy = new DirectorySettings(gameName, version);
        copy.relays.addAll(relays);
        copy.stunServers.addAll(stunServers);
        copy.localPort = localPort;
        copy.portMapping = portMapping;
        copy.clientSettings = clientSettings;
        return copy;
    }

    /**
     * Returns the name of the game.
     *
     * @return the name
     */
    public String getGameName() {
        return gameName;
    }

    /**
     * Returns the version of the game.
     *
     * @return the version
     */
    public int getVersion() {
        return version;
    }

    /**
     * Adds a Nostr relay, which passes messages between players that can't
     * reach each other yet. Players find each other if they have one relay in
     * common, so several make it safer. A relay sees the internet addresses of
     * those who use it, but not the messages about joining.
     *
     * @param address the address, for example wss://relay.example.com
     * @return these settings
     */
    public DirectorySettings addRelay(String address) {
        URI uri = URI.create(address);
        String scheme = String.valueOf(uri.getScheme()).toLowerCase(Locale.ROOT);
        if (!scheme.equals("wss") && !scheme.equals("ws") || uri.getHost() == null) {
            throw new IllegalArgumentException("Not the address of a relay: " + address);
        }
        relays.add(uri);
        return this;
    }

    /**
     * Returns the Nostr relays.
     *
     * @return a copy of the list
     */
    public List<URI> getRelays() {
        return new ArrayList<>(relays);
    }

    /**
     * Adds a STUN server, which tells players their own address as the internet
     * sees it. Without one, only players in the same network and hosts with an
     * open port can be joined. With two, a failed connection can be explained
     * better.
     *
     * @param address the name and port, for example stun.example.com:3478
     * @return these settings
     */
    public DirectorySettings addStunServer(String address) {
        int colon = address.lastIndexOf(':');
        if (colon < 1 || !address.substring(colon + 1).matches("[0-9]{1,5}")) {
            throw new IllegalArgumentException("Not a name and port: " + address);
        }
        stunServers.add(address);
        return this;
    }

    /**
     * Returns the STUN servers.
     *
     * @return a copy of the list
     */
    public List<String> getStunServers() {
        return new ArrayList<>(stunServers);
    }

    /**
     * Sets the UDP port on which hosts listen for players in the local network.
     * It must be the same for all of them.
     *
     * @param port the port, or 0 to not use the local network
     * @return these settings
     */
    public DirectorySettings setLocalPort(int port) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Not a port: " + port);
        }
        this.localPort = port;
        return this;
    }

    /**
     * Returns the port for the local network.
     *
     * @return the port, or 0
     */
    public int getLocalPort() {
        return localPort;
    }

    /**
     * Sets whether a host asks its router to open the port of the game, with
     * UPnP or NAT-PMP. The router closes it when the game is closed. This makes
     * a host reachable for more players. Not done for {@link Visibility#LOCAL}.
     *
     * @param enabled true to ask, which is the default
     * @return these settings
     */
    public DirectorySettings setPortMapping(boolean enabled) {
        this.portMapping = enabled;
        return this;
    }

    /**
     * Returns whether a host asks its router to open the port.
     *
     * @return true if it does
     */
    public boolean isPortMapping() {
        return portMapping;
    }

    /**
     * Sets how the connections of joining players work, for example their
     * credentials. The expected key of the server is set by the directory.
     *
     * @param settings the settings
     * @return these settings
     */
    public DirectorySettings setClientSettings(TransportSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("The settings are missing");
        }
        this.clientSettings = settings;
        return this;
    }

    /**
     * Returns the settings for the connections of joining players.
     *
     * @return the settings
     */
    public TransportSettings getClientSettings() {
        return clientSettings;
    }

    /** What separates this game and version from all others. */
    String getTopic() {
        return "jme-game-" + gameName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-")
                + "-" + Integer.toHexString(gameName.hashCode()) + "-" + version;
    }
}
