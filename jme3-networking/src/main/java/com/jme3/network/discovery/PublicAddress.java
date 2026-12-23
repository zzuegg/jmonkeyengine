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

import com.jme3.network.transport.UdpSideChannel;
import java.io.UncheckedIOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds out how the internet sees a socket, by asking STUN servers (RFC 8489),
 * and opens the way for packets from other players through the own router.
 */
final class PublicAddress implements UdpSideChannel.Receiver {

    private static final Logger logger = Logger.getLogger(PublicAddress.class.getName());
    private static final int COOKIE = 0x2112A442;
    private static final int REQUEST = 0x0001;
    private static final int RESPONSE = 0x0101;
    private static final int MAPPED = 0x0001;
    private static final int XOR_MAPPED = 0x0020;
    private static final int HEADER = 20;
    private static final int MAX_CHOSEN = 5;
    private static final int MAX_LOCAL = 4;
    /** The router may use one port for the host, and tell each STUN server another one. */
    private static final int MAX_PORTS = 3;

    private final UdpSideChannel channel;
    private final List<String> serverNames;
    private final byte[] transaction = new byte[12];
    private final Set<InetSocketAddress> servers = ConcurrentHashMap.newKeySet();
    /** What each server answered. */
    private final Map<InetSocketAddress, InetSocketAddress> answers = new ConcurrentHashMap<>();

    PublicAddress(UdpSideChannel channel, List<String> serverNames) {
        this.channel = channel;
        this.serverNames = serverNames;
        new SecureRandom().nextBytes(transaction);
        channel.setReceiver(this);
    }

    /** Looks up the servers. This can take seconds. */
    void resolve() {
        for (String name : serverNames) {
            int colon = name.lastIndexOf(':');
            int port = Integer.parseInt(name.substring(colon + 1));
            try {
                // one address of each kind is enough
                boolean four = false;
                boolean six = false;
                for (InetAddress address : InetAddress.getAllByName(name.substring(0, colon))) {
                    if (address instanceof Inet4Address ? !four : !six) {
                        servers.add(new InetSocketAddress(address, port));
                        four |= address instanceof Inet4Address;
                        six |= address instanceof Inet6Address;
                    }
                }
            } catch (UnknownHostException e) {
                logger.log(Level.FINE, "Unknown STUN server {0}", name);
            }
        }
    }

    /** Asks all servers. Repeating this also keeps the port of the router open. */
    void ask() {
        byte[] request = ByteBuffer.allocate(HEADER).putShort((short) REQUEST).putShort((short) 0)
                .putInt(COOKIE).put(transaction).array();
        for (InetSocketAddress server : servers) {
            channel.send(request, server);
        }
    }

    @Override
    public void receive(byte[] data, InetSocketAddress source) {
        ByteBuffer in = ByteBuffer.wrap(data);
        if (data.length < HEADER || !servers.contains(source) || in.getShort() != RESPONSE
                || (in.getShort() & 0xffff) != data.length - HEADER || in.getInt() != COOKIE
                || !Arrays.equals(Arrays.copyOfRange(data, 8, HEADER), transaction)) {
            return;
        }
        in.position(HEADER);
        InetSocketAddress result = null;
        while (in.remaining() >= 4) {
            int type = in.getShort() & 0xffff;
            int size = in.getShort() & 0xffff;
            if (size > in.remaining()) {
                return;
            }
            int start = in.position();
            if (type == XOR_MAPPED || type == MAPPED && result == null) {
                result = readAddress(data, start, size, type == XOR_MAPPED);
            }
            in.position(Math.min(data.length, start + (size + 3 & ~3)));
        }
        if (result != null) {
            answers.put(source, result);
        }
    }

    private static InetSocketAddress readAddress(byte[] data, int start, int size, boolean masked) {
        int count = size - 4;
        if (count != 4 && count != 16) {
            return null;
        }
        int port = (data[start + 2] & 0xff) << 8 | data[start + 3] & 0xff;
        byte[] address = Arrays.copyOfRange(data, start + 4, start + size);
        if (masked) {
            port ^= COOKIE >>> 16;
            for (int i = 0; i < count; i++) {
                // the cookie, followed by the number of the transaction
                address[i] ^= data[4 + i];
            }
        }
        try {
            return port == 0 ? null : new InetSocketAddress(InetAddress.getByAddress(address), port);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    /** Returns true if every server has answered. */
    boolean isComplete() {
        return answers.size() == servers.size();
    }

    boolean isKnown() {
        return !answers.isEmpty();
    }

    /** Returns the known addresses of this socket, as others see them. */
    Set<InetSocketAddress> get() {
        return new LinkedHashSet<>(answers.values());
    }

    /**
     * Returns true if the router uses another port for each target. Then
     * nobody can know the port that it is going to use for a player.
     */
    boolean isUnpredictable() {
        InetSocketAddress first = null;
        for (InetSocketAddress address : answers.values()) {
            if (address.getAddress() instanceof Inet4Address) {
                if (first != null && !first.equals(address)) {
                    return true;
                }
                first = address;
            }
        }
        return false;
    }

    /** Sends something to a player, so that the own router lets the answers in. */
    void open(InetSocketAddress target) {
        // the first byte means that it is neither a packet of the game nor of STUN
        channel.send(new byte[]{'P', 'j', 'M', 'E'}, target);
    }

    /**
     * Returns the address in the local network that leads to the internet.
     * Others, for example of a VPN, are only returned if none does.
     */
    List<InetSocketAddress> getLocal() {
        List<InetSocketAddress> targets = new ArrayList<>(servers);
        // One that belongs to nobody. Nothing is sent, so that doesn't matter.
        targets.add(new InetSocketAddress("192.0.2.1", 9));
        for (InetSocketAddress server : targets) {
            try (DatagramSocket socket = new DatagramSocket()) {
                // doesn't send anything, but chooses the network
                socket.connect(server);
                InetAddress address = socket.getLocalAddress();
                if (address instanceof Inet4Address && isInside(address)) {
                    return Collections.singletonList(new InetSocketAddress(address, channel.getPort()));
                }
            } catch (SocketException | UncheckedIOException e) {
                logger.log(Level.FINE, "No way to {0}: {1}", new Object[]{server, e});
            }
        }
        // In a network without a way out, nobody can tell which one is right
        List<InetSocketAddress> result = new ArrayList<>();
        for (InetAddress address : localAddresses()) {
            if (isInside(address) && result.size() < MAX_LOCAL) {
                result.add(new InetSocketAddress(address, channel.getPort()));
            }
        }
        return result;
    }

    /** Returns all IPv4 addresses of this computer, except for the loopback. */
    static List<InetAddress> localAddresses() {
        List<InetAddress> result = new ArrayList<>();
        try {
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (network.isUp() && !network.isLoopback()) {
                    for (InetAddress address : Collections.list(network.getInetAddresses())) {
                        if (address instanceof Inet4Address) {
                            result.add(address);
                        }
                    }
                }
            }
        } catch (SocketException e) {
            logger.log(Level.FINE, "Could not list the networks", e);
        }
        return result;
    }

    /** Writes an address as text, like 1.2.3.4:5 or [1:2::3]:4. */
    static String format(InetSocketAddress address) {
        String host = address.getAddress().getHostAddress();
        int zone = host.indexOf('%');
        host = zone < 0 ? host : host.substring(0, zone);
        return (host.indexOf(':') >= 0 ? '[' + host + ']' : host) + ':' + address.getPort();
    }

    /**
     * Reads an address without ever looking up a name.
     *
     * @throws IllegalArgumentException if it isn't one
     */
    static InetSocketAddress parse(String text) {
        int colon = text.lastIndexOf(':');
        String host = colon < 0 ? "" : text.substring(0, colon);
        String port = text.substring(colon + 1);
        boolean four = host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}");
        boolean six = host.matches("\\[[0-9a-fA-F:.]*:[0-9a-fA-F:.]*\\]");
        if (!four && !six || !port.matches("[0-9]{1,5}")) {
            throw new IllegalArgumentException("Not an address: " + text);
        }
        try {
            return new InetSocketAddress(InetAddress.getByName(host), Integer.parseInt(port));
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Not an address: " + text);
        }
    }

    /**
     * Reads addresses that a stranger gave, and keeps those to which packets may
     * be sent. Nobody may use this computer to disturb others.
     *
     * @param texts the addresses
     * @param neighbors true to allow addresses in the local network, if the
     * stranger seems to be in the same one
     * @return a few addresses, the first ones first
     * @throws IllegalArgumentException if one is not an address
     */
    Set<InetSocketAddress> choose(List<Object> texts, boolean neighbors) {
        List<InetSocketAddress> all = new ArrayList<>();
        boolean neighbor = isClosedNetwork();
        for (Object text : texts) {
            if (all.size() < 2 * MAX_CHOSEN) {
                InetSocketAddress address = parse(Json.string(text));
                all.add(address);
                neighbor |= isOwn(address.getAddress());
            }
        }
        Set<InetSocketAddress> result = new LinkedHashSet<>();
        Map<InetAddress, Integer> counts = new HashMap<>();
        for (InetSocketAddress address : all) {
            InetAddress ip = address.getAddress();
            boolean allowed = address.getPort() != 0 && (isPublic(ip) || isOwn(ip)
                    || neighbors && neighbor && isInside(ip));
            if (allowed && result.size() < MAX_CHOSEN && counts.merge(ip, 1, Integer::sum) <= MAX_PORTS) {
                result.add(address);
            }
        }
        return result;
    }

    /**
     * Returns whether this seems to be a network of its own, for example of a
     * school. Then there is no STUN server, or it only sees inner addresses. A
     * server that doesn't answer means nothing.
     */
    boolean isClosedNetwork() {
        for (InetSocketAddress own : answers.values()) {
            if (!isInside(own.getAddress())) {
                return false;
            }
        }
        return serverNames.isEmpty() || !answers.isEmpty();
    }

    private static boolean isInside(InetAddress ip) {
        return ip.isSiteLocalAddress() || PortMapping.isShared(ip);
    }

    private static boolean isPublic(InetAddress ip) {
        byte[] bytes = ip.getAddress();
        boolean uniqueLocal = bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
        boolean broadcast = bytes.length == 4 && (bytes[0] & 0xff) >= 240;
        return !uniqueLocal && !broadcast && !ip.isAnyLocalAddress() && !ip.isMulticastAddress()
                && !PortMapping.isShared(ip) && !ip.isLoopbackAddress() && !ip.isLinkLocalAddress() && !ip.isSiteLocalAddress();
    }

    /** Returns whether the internet sees this computer with the same address. */
    boolean isOwn(InetAddress ip) {
        for (InetSocketAddress own : answers.values()) {
            if (own.getAddress().equals(ip)) {
                return true;
            }
        }
        return false;
    }
}
