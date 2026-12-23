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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asks the router to open a UDP port for this computer, with UPnP or NAT-PMP
 * (RFC 6886). Not thread-safe, and each call can take seconds.
 */
final class PortMapping {

    private static final Logger logger = Logger.getLogger(PortMapping.class.getName());
    /** For how long the router keeps the port open, in seconds. */
    static final int LIFETIME = 3600;
    private static final int TIMEOUT = 1500;
    private static final int MAX_DOCUMENT = 1 << 18;
    private static final Pattern SERVICE = Pattern.compile(
            "<serviceType>\\s*(urn:schemas-upnp-org:service:WAN(?:IP|PPP)Connection:[0-9])\\s*</serviceType>"
            + "((?:(?!</service>).)*)", Pattern.DOTALL);

    /** Asks one kind of router. */
    private interface Router {

        InetSocketAddress open(int port) throws IOException;

        void close(int port) throws IOException;
    }

    private final int port;
    private final InetSocketAddress upnpAddress;
    private final int natPmpPort;
    private Router router;

    PortMapping(int port) {
        this(port, new InetSocketAddress("239.255.255.250", 1900), 5351);
    }

    PortMapping(int port, InetSocketAddress upnpAddress, int natPmpPort) {
        this.port = port;
        this.upnpAddress = upnpAddress;
        this.natPmpPort = natPmpPort;
    }

    /**
     * Opens the port, or keeps it open.
     *
     * @return the address from outside, or null if the router doesn't do it
     */
    InetSocketAddress open() {
        if (router != null) {
            try {
                return router.open(port);
            } catch (IOException e) {
                logger.log(Level.FINE, "The router doesn't keep the port open: {0}", e.toString());
                router = null;
            }
        }
        for (InetAddress local : PublicAddress.localAddresses()) {
            if (!local.isSiteLocalAddress()) {
                continue;
            }
            byte[] gateway = local.getAddress();
            // Java can't tell the address of the router, but it nearly always is this one
            gateway[3] = 1;
            try {
                InetAddress address = InetAddress.getByAddress(gateway);
                if (!address.equals(local)) {
                    InetSocketAddress result = open(new NatPmp(local, address));
                    if (result != null) {
                        return result;
                    }
                }
            } catch (IOException e) {
                logger.log(Level.FINE, "No NAT-PMP: {0}", e.toString());
            }
            try {
                InetSocketAddress result = open(findUpnp(local));
                if (result != null) {
                    return result;
                }
            } catch (IOException | RuntimeException e) {
                logger.log(Level.FINE, "No UPnP: {0}", e.toString());
            }
        }
        return null;
    }

    private InetSocketAddress open(Router candidate) throws IOException {
        if (candidate == null) {
            return null;
        }
        InetSocketAddress result = candidate.open(port);
        InetAddress ip = result.getAddress();
        if (ip.isAnyLocalAddress() || ip.isSiteLocalAddress() || ip.isLoopbackAddress() || isShared(ip)) {
            // There is one more router behind this one, so it doesn't help
            candidate.close(port);
            return null;
        }
        router = candidate;
        return result;
    }

    /** Addresses that providers use when many customers share one, RFC 6598. */
    private static boolean isShared(InetAddress ip) {
        byte[] bytes = ip.getAddress();
        return bytes.length == 4 && bytes[0] == 100 && (bytes[1] & 0xc0) == 64;
    }

    /** Closes the port, if it was opened. */
    void close() {
        if (router != null) {
            try {
                router.close(port);
            } catch (IOException e) {
                logger.log(Level.FINE, "The router didn't close the port: {0}", e.toString());
            }
            router = null;
        }
    }

    private final class NatPmp implements Router {

        private final InetAddress local;
        private final InetAddress gateway;

        NatPmp(InetAddress local, InetAddress gateway) {
            this.local = local;
            this.gateway = gateway;
        }

        private ByteBuffer ask(byte[] request, int size) throws IOException {
            try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(local, 0))) {
                socket.connect(gateway, natPmpPort);
                DatagramPacket answer = new DatagramPacket(new byte[64], 64);
                for (int wait = 250; ; wait *= 2) {
                    socket.send(new DatagramPacket(request, request.length));
                    socket.setSoTimeout(wait);
                    try {
                        socket.receive(answer);
                    } catch (SocketTimeoutException e) {
                        if (wait >= 500) {
                            throw e;
                        }
                        continue;
                    }
                    ByteBuffer in = ByteBuffer.wrap(answer.getData(), 0, answer.getLength());
                    if (in.remaining() < size || in.get(1) != (byte) (request[1] | 128) || in.getShort(2) != 0) {
                        throw new IOException("NAT-PMP was refused");
                    }
                    return in;
                }
            }
        }

        private ByteBuffer map(int inside, int lifetime) throws IOException {
            return ask(ByteBuffer.allocate(12).put((byte) 0).put((byte) 1).putShort((short) 0)
                    .putShort((short) inside).putShort((short) (lifetime == 0 ? 0 : inside)).putInt(lifetime)
                    .array(), 16);
        }

        @Override
        public InetSocketAddress open(int inside) throws IOException {
            ByteBuffer answer = ask(new byte[]{0, 0}, 12);
            byte[] address = new byte[4];
            answer.position(8);
            answer.get(address);
            int outside = map(inside, LIFETIME).getShort(10) & 0xffff;
            return new InetSocketAddress(InetAddress.getByAddress(address), outside);
        }

        @Override
        public void close(int inside) throws IOException {
            map(inside, 0);
        }
    }

    private Router findUpnp(InetAddress local) throws IOException {
        String search = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\n"
                + "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
        byte[] request = search.getBytes(StandardCharsets.US_ASCII);
        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(local, 0))) {
            socket.send(new DatagramPacket(request, request.length, upnpAddress));
            socket.send(new DatagramPacket(request, request.length, upnpAddress));
            long end = System.nanoTime() + TIMEOUT * 1_000_000L;
            while (true) {
                int left = (int) ((end - System.nanoTime()) / 1_000_000);
                if (left <= 0) {
                    return null;
                }
                socket.setSoTimeout(left);
                DatagramPacket answer = new DatagramPacket(new byte[2048], 2048);
                try {
                    socket.receive(answer);
                } catch (SocketTimeoutException e) {
                    return null;
                }
                String text = new String(answer.getData(), 0, answer.getLength(), StandardCharsets.ISO_8859_1);
                Matcher location = Pattern.compile("(?im)^location:\\s*(http://\\S+)\\s*$").matcher(text);
                if (location.find()) {
                    try {
                        Router result = readUpnp(local, answer.getAddress(), URI.create(location.group(1)));
                        if (result != null) {
                            return result;
                        }
                    } catch (IOException | IllegalArgumentException e) {
                        logger.log(Level.FINE, "Not a usable router: {0}", e.toString());
                    }
                }
            }
        }
    }

    private Router readUpnp(InetAddress local, InetAddress gateway, URI location) throws IOException {
        // A device can only talk about itself, or it could make this computer call others
        if (!gateway.getHostAddress().equals(location.getHost())) {
            return null;
        }
        String description = request(location.toURL(), null, null);
        Matcher service = SERVICE.matcher(description);
        while (service.find()) {
            Matcher control = Pattern.compile("<controlURL>\\s*([^<\\s]+)\\s*</controlURL>")
                    .matcher(service.group(2));
            if (control.find()) {
                URI uri = location.resolve(control.group(1));
                if (gateway.getHostAddress().equals(uri.getHost()) && "http".equals(uri.getScheme())) {
                    return new Upnp(local, uri.toURL(), service.group(1));
                }
            }
        }
        return null;
    }

    private static String request(URL url, String action, String body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url.openConnection(java.net.Proxy.NO_PROXY);
        try {
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(2 * TIMEOUT);
            connection.setInstanceFollowRedirects(false);
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                connection.setRequestProperty("SOAPAction", '"' + action + '"');
                connection.getOutputStream().write(bytes);
            }
            if (connection.getResponseCode() != 200) {
                throw new IOException("The router answered " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream result = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int count = in.read(buffer); count >= 0; count = in.read(buffer)) {
                    result.write(buffer, 0, count);
                    if (result.size() > MAX_DOCUMENT) {
                        throw new IOException("The answer of the router is too long");
                    }
                }
                return new String(result.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static final class Upnp implements Router {

        private final InetAddress local;
        private final URL control;
        private final String service;

        Upnp(InetAddress local, URL control, String service) {
            this.local = local;
            this.control = control;
            this.service = service;
        }

        private String call(String action, String arguments) throws IOException {
            return request(control, service + "#" + action, "<?xml version=\"1.0\"?>\r\n"
                    + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                    + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:" + action
                    + " xmlns:u=\"" + service + "\">" + arguments + "</u:" + action + "></s:Body></s:Envelope>");
        }

        private static String mapping(int port) {
            return "<NewRemoteHost></NewRemoteHost><NewExternalPort>" + port
                    + "</NewExternalPort><NewProtocol>UDP</NewProtocol>";
        }

        private void map(int port, int lifetime) throws IOException {
            call("AddPortMapping", mapping(port) + "<NewInternalPort>" + port + "</NewInternalPort>"
                    + "<NewInternalClient>" + local.getHostAddress() + "</NewInternalClient><NewEnabled>1"
                    + "</NewEnabled><NewPortMappingDescription>jMonkeyEngine game</NewPortMappingDescription>"
                    + "<NewLeaseDuration>" + lifetime + "</NewLeaseDuration>");
        }

        @Override
        public InetSocketAddress open(int port) throws IOException {
            Matcher address = Pattern.compile("<NewExternalIPAddress>\\s*([0-9]{1,3}(?:\\.[0-9]{1,3}){3})\\s*<")
                    .matcher(call("GetExternalIPAddress", ""));
            if (!address.find()) {
                throw new IOException("The router has no address");
            }
            try {
                map(port, LIFETIME);
            } catch (IOException e) {
                // some only know mappings without an end
                map(port, 0);
            }
            return new InetSocketAddress(InetAddress.getByName(address.group(1)), port);
        }

        @Override
        public void close(int port) throws IOException {
            call("DeletePortMapping", mapping(port));
        }
    }
}
