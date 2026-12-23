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

import com.jme3.network.Client;
import com.jme3.network.Server;
import com.jme3.network.serializing.Serializer;
import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.UdpNetwork;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hosts and joins real games on this computer, with relays that also go wrong.
 */
@Timeout(60)
public class GameDirectoryTest {

    private static final String GAME = "Test Kart";

    private final List<AutoCloseable> open = new ArrayList<>();
    private TestRelay relay;
    private int stunPort;
    /** So many questions about the own address get lost. */
    private volatile int lostQuestions;
    private int localPort;

    @BeforeEach
    public void setUp() throws Exception {
        Serializer.initialize();
        relay = add(new TestRelay());
        stunPort = startStun(0);
        try (DatagramSocket socket = new DatagramSocket()) {
            localPort = socket.getLocalPort();
        }
    }

    @AfterEach
    public void tearDown() throws Exception {
        Collections.reverse(open);
        for (AutoCloseable closeable : open) {
            closeable.close();
        }
        Serializer.initialize();
    }

    private <T extends AutoCloseable> T add(T closeable) {
        open.add(closeable);
        return closeable;
    }

    /** @param shift how wrong the ports in the answers are, like behind a strict router */
    private int startStun(int shift) throws IOException {
        DatagramSocket socket = add(new DatagramSocket(0, InetAddress.getLoopbackAddress()));
        Thread thread = new Thread(() -> {
            DatagramPacket packet = new DatagramPacket(new byte[1500], 1500);
            while (!socket.isClosed()) {
                try {
                    packet.setLength(1500);
                    socket.receive(packet);
                    if (lostQuestions-- > 0) {
                        continue;
                    }
                    byte[] answer = new byte[32];
                    System.arraycopy(packet.getData(), 0, answer, 0, 20);
                    int port = packet.getPort() + shift ^ 0x2112;
                    byte[] rest = {0, 0x20, 0, 8, 0, 1, (byte) (port >> 8), (byte) port,
                        127 ^ 0x21, 0x12, (byte) 0xA4, 1 ^ 0x42};
                    System.arraycopy(rest, 0, answer, 20, 12);
                    answer[0] = 1;
                    answer[1] = 1;
                    answer[3] = 12;
                    socket.send(new DatagramPacket(answer, 32, packet.getSocketAddress()));
                } catch (IOException e) {
                    // closed
                }
            }
        }, "Test STUN");
        thread.setDaemon(true);
        thread.start();
        return socket.getLocalPort();
    }

    /** For players who only meet on the internet. */
    private DirectorySettings internet() {
        TransportSettings client = new TransportSettings();
        client.setTimeout(3000);
        return new DirectorySettings(GAME, 7).addRelay(relay.getAddress())
                .addStunServer("127.0.0.1:" + stunPort).setLocalPort(0).setPortMapping(false)
                .setClientSettings(client);
    }

    /** For players who only meet in the local network. */
    private DirectorySettings nearby() {
        return new DirectorySettings(GAME, 7).setLocalPort(localPort);
    }

    private GameDirectory directory(DirectorySettings settings) {
        return add(new GameDirectory(settings));
    }

    private Server server() throws IOException {
        Serializer.initialize();
        TransportSettings settings = new TransportSettings();
        settings.setTimeout(3000);
        Server server = UdpNetwork.createServer(GAME, 7, 0, settings);
        server.start();
        open.add(() -> {
            if (server.isRunning()) {
                server.close();
            }
        });
        return server;
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 4000 && !condition.getAsBoolean(); i++) {
            Thread.sleep(5);
        }
        assertTrue(condition.getAsBoolean());
    }

    private static GameListing waitForGame(GameDirectory directory) throws InterruptedException {
        waitFor(() -> directory.getGames().size() == 1);
        return directory.getGames().get(0);
    }

    private void play(Client client, Server server) throws InterruptedException {
        client.start();
        open.add(() -> {
            if (client.isStarted()) {
                client.close();
            }
        });
        waitFor(client::isConnected);
        waitFor(() -> server.getConnections().size() == 1);
    }

    private static JoinException.Reason failure(JoinAttempt attempt) {
        JoinException e = assertThrows(JoinException.class, attempt::getClient);
        assertNotNull(e.getMessage());
        return e.getReason();
    }

    @Test
    public void testPublicGame() throws Exception {
        Server server = server();
        GameDirectory host = directory(internet());
        HostedGame hosted = host.host(server, new GameInfo("Fun race", 1, 8).with("track", "Drum Temple"),
                Visibility.PUBLIC);
        waitFor(hosted::isListed);
        assertNull(hosted.getProblem());
        assertNull(hosted.getCode());

        GameDirectory player = directory(internet());
        assertTrue(player.getGames().isEmpty());
        player.startSearch();
        GameListing game = waitForGame(player);
        assertEquals("Fun race", game.getInfo().getTitle());
        assertEquals("Drum Temple", game.getInfo().get("track"));
        assertFalse(game.isLocal());
        assertTrue(player.isOnline());

        hosted.setInfo(new GameInfo("Fun race", 2, 8));
        waitFor(() -> player.getGames().get(0).getInfo().getPlayers() == 2);

        play(player.join(game).getClient(), server);

        hosted.close();
        waitFor(() -> player.getGames().isEmpty());
        assertEquals(1, server.getConnections().size());
        assertEquals(JoinException.Reason.NO_ANSWER, failure(player.join(game)));
        assertEquals(1, server.getConnections().size());
    }

    @Test
    public void testNothingSecretIsPublished() throws Exception {
        Server server = server();
        GameDirectory host = directory(internet());
        HostedGame secret = host.host(server, new GameInfo("My secret race", 1, 8), Visibility.PRIVATE);
        waitFor(secret::isListed);
        HostedGame known = host.host(server(), new GameInfo("My public race", 1, 8), Visibility.PUBLIC);
        waitFor(known::isListed);
        GameDirectory player = directory(internet());
        player.join(secret.getCode()).getClient();
        player.startSearch();
        player.join(waitForGame(player)).getClient();
        secret.close();

        waitFor(() -> relay.received.size() >= 7);
        boolean anyOfPrivate = false;
        for (Map<String, Object> event : relay.received) {
            String text = Json.write(event);
            // the address of the host or a player
            assertFalse(text.contains("127.0.0.1"), text);
            assertFalse(text.contains("secret race"), text);
            assertFalse(text.contains(secret.getCode()), text);
            assertFalse(text.contains(secret.getCode().substring(5)), text);
            anyOfPrivate |= text.contains("jme-room-");
            assertFalse(text.contains("jme-room-") && text.contains(GAME), text);
        }
        assertTrue(anyOfPrivate);
        // and it's not in the list of public games
        assertEquals("My public race", waitForGame(player).getInfo().getTitle());
    }

    @Test
    public void testPrivateGame() throws Exception {
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Friends", 1, 8), Visibility.PRIVATE);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        play(player.join(hosted.getCode().toLowerCase().replace("-", "")).getClient(), server);

        assertEquals(JoinException.Reason.NOT_FOUND, failure(player.join("hello")));
        String wrong = (hosted.getCode().startsWith("A") ? "B" : "A") + hosted.getCode().substring(1);
        assertEquals(JoinException.Reason.NOT_FOUND, failure(player.join(wrong)));

        // someone who knows the host from its events, but not the code
        GameListing guessed = new GameListing(hosted.getId(), hosted.getInfo(), Collections.emptyList(), null);
        assertEquals(JoinException.Reason.NO_ANSWER, failure(player.join(guessed)));
    }

    @Test
    public void testLocalNetwork() throws Exception {
        GameDirectory host = directory(nearby());
        Server server = server();
        HostedGame hosted = host.host(server, new GameInfo("Near", 1, 8), Visibility.LOCAL);
        // a second host on the same computer, and one of another game
        HostedGame secret = host.host(server(), new GameInfo("Secret", 1, 8), Visibility.PRIVATE);

        GameDirectory player = directory(nearby());
        player.startSearch();
        GameListing game = waitForGame(player);
        assertEquals("Near", game.getInfo().getTitle());
        assertTrue(game.isLocal());
        hosted.setInfo(new GameInfo("Near", 2, 8));
        waitFor(() -> player.getGames().get(0).getInfo().getPlayers() == 2);
        assertEquals(1, player.getGames().size());
        play(player.join(game).getClient(), server);
        assertNotNull(secret.getCode());

        GameDirectory other = directory(new DirectorySettings(GAME, 8).setLocalPort(localPort));
        other.startSearch();
        Thread.sleep(500);
        assertTrue(other.getGames().isEmpty());

        hosted.close();
        waitFor(() -> player.getGames().isEmpty());
    }

    @Test
    public void testLocalNetworkWithCode() throws Exception {
        Server server = server();
        HostedGame secret = directory(nearby()).host(server, new GameInfo("Secret", 1, 8), Visibility.PRIVATE);
        waitFor(() -> secret.getCode() != null);
        GameDirectory player = directory(nearby());
        long start = System.nanoTime();
        play(player.join(secret.getCode()).getClient(), server);
        assertTrue(System.nanoTime() - start < 3e9);
        assertEquals(JoinException.Reason.NOT_FOUND, failure(player.join("AAAA-AAAA")));
    }

    @Test
    public void testGameNearbyAndOnTheInternetIsListedOnce() throws Exception {
        DirectorySettings both = internet().setLocalPort(localPort);
        HostedGame hosted = directory(both).host(server(), new GameInfo("Both", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(both);
        player.startSearch();
        waitFor(() -> player.isOnline() && player.getGames().size() == 1 && player.getGames().get(0).isLocal());
        Thread.sleep(500);
        assertEquals(1, player.getGames().size());
        // also with a game that nobody nearby answers for
        HostedGame far = directory(internet()).host(server(), new GameInfo("Far", 1, 8), Visibility.PUBLIC);
        waitFor(() -> player.getGames().size() == 2);
        assertTrue(player.getGames().get(0).isLocal());
        assertEquals("Far", player.getGames().get(1).getInfo().getTitle());
        assertNotNull(far);
    }

    @Test
    public void testFullGame() throws Exception {
        HostedGame hosted = directory(internet()).host(server(), new GameInfo("Full", 8, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        GameListing game = waitForGame(player);
        assertTrue(game.getInfo().isFull());
        assertEquals(JoinException.Reason.FULL, failure(player.join(game)));
        hosted.setInfo(new GameInfo("Full", 7, 8));
        player.join(game).getClient();
    }

    @Test
    public void testCancel() throws Exception {
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        GameListing game = waitForGame(player);
        for (int wait : new int[]{0, 20, 100, 300, 600, 1000}) {
            JoinAttempt attempt = player.join(game);
            Thread.sleep(wait);
            attempt.cancel();
            assertEquals(JoinException.Reason.CANCELED, failure(attempt), "after " + wait);
            assertTrue(attempt.isDone());
        }
        // nobody stays on the server
        waitFor(() -> server.getConnections().isEmpty());
        play(player.join(game).getClient(), server);
    }

    @Test
    public void testAddressIsKnownLate() throws Exception {
        lostQuestions = 5;
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        play(player.join(waitForGame(player)).getClient(), server);
        assertTrue(lostQuestions < 0);
    }

    @Test
    public void testSlowRelay() throws Exception {
        relay.delay = 400;
        relay.copies = 3;
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Slow", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        play(player.join(waitForGame(player)).getClient(), server);
        Thread.sleep(1000);
        assertEquals(1, server.getConnections().size());
    }

    @Test
    public void testRelayGoesAwayAndComesBack() throws Exception {
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        GameListing game = waitForGame(player);

        int port = relay.getPort();
        relay.close();
        waitFor(() -> !hosted.isListed() && !player.isOnline());
        waitFor(() -> hosted.getProblem() != null);
        // what is known stays in the list for now
        assertEquals(1, player.getGames().size());
        assertEquals(JoinException.Reason.OFFLINE, failure(player.join(game)));

        // the new one knows nothing, so the host has to tell it again
        TestRelay again = add(new TestRelay(port));
        waitFor(() -> hosted.isListed() && player.isOnline());
        assertNull(hosted.getProblem());
        assertFalse(again.received.isEmpty());
        play(player.join(game).getClient(), server);
    }

    @Test
    public void testRelayFailsWhileJoining() throws Exception {
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        GameListing game = waitForGame(player);
        relay.deadlyKind = GameDirectory.SIGNAL;
        JoinAttempt attempt = player.join(game);
        waitFor(() -> relay.countSessions() == 0 && !player.isOnline());
        relay.deadlyKind = -1;
        // it may have noticed in the moment without a connection, or not at all
        try {
            play(attempt.getClient(), server);
        } catch (JoinException e) {
            assertEquals(JoinException.Reason.OFFLINE, e.getReason());
        }
    }

    @Test
    public void testOneOfTwoRelaysIsEnough() throws Exception {
        int dead;
        try (ServerSocket socket = new ServerSocket(0)) {
            dead = socket.getLocalPort();
        }
        // one that accepts connections but never says anything
        add(new ServerSocket(0, 50, InetAddress.getLoopbackAddress()));
        ServerSocket silent = (ServerSocket) open.get(open.size() - 1);
        DirectorySettings settings = internet().addRelay("ws://127.0.0.1:" + dead)
                .addRelay("ws://127.0.0.1:" + silent.getLocalPort());
        Server server = server();
        HostedGame hosted = directory(settings).host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        assertNull(hosted.getProblem());
        GameDirectory player = directory(settings);
        player.startSearch();
        play(player.join(waitForGame(player)).getClient(), server);
    }

    @Test
    public void testNoRelayAtAll() throws Exception {
        relay.close();
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Race", 1, 8), Visibility.PRIVATE);
        waitFor(() -> hosted.getProblem() != null && hosted.getCode() != null);
        assertEquals(JoinException.Reason.OFFLINE, failure(directory(internet()).join(hosted.getCode())));
    }

    @Test
    public void testRelayRefuses() throws Exception {
        relay.refusal = "blocked: only for members";
        HostedGame hosted = directory(internet()).host(server(), new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(() -> hosted.getProblem() != null);
        assertTrue(hosted.getProblem().contains("only for members"), hosted.getProblem());
        assertFalse(hosted.isListed());
    }

    @Test
    public void testRelayThatSendsNoEvents() throws Exception {
        relay.silence = "auth-required: only for members";
        HostedGame hosted = directory(internet()).host(server(), new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(() -> hosted.getProblem() != null);
        assertTrue(hosted.getProblem().contains("only for members"), hosted.getProblem());
        relay.silence = null;
        waitFor(() -> hosted.isListed() && hosted.getProblem() == null);
    }

    @Test
    public void testRelayAllowsFewSubscriptions() throws Exception {
        relay.maxSubscriptions = 2;
        HostedGame first = directory(internet()).host(server(), new GameInfo("First", 1, 8), Visibility.PRIVATE);
        GameDirectory both = directory(internet());
        HostedGame second = both.host(server(), new GameInfo("Second", 1, 8), Visibility.PUBLIC);
        both.startSearch();
        waitFor(() -> first.isListed() && second.isListed());
        // the third one is refused, which must not disturb the others
        JoinAttempt attempt = both.join(first.getCode());
        for (int i = 0; i < 100; i++) {
            assertTrue(second.isListed() && both.isOnline());
            Thread.sleep(10);
        }
        both.stopSearch();
        attempt.getClient();
        assertEquals(2, relay.countSessions());
    }

    @Test
    public void testRelayRefusesOnlyTheHost() throws Exception {
        relay.maxSubscriptions = 1;
        GameDirectory host = directory(internet());
        host.startSearch();
        waitFor(host::isOnline);
        HostedGame hosted = host.host(server(), new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(() -> hosted.getProblem() != null);
        assertTrue(hosted.getProblem().contains("too many"), hosted.getProblem());
        assertFalse(hosted.isListed());
        assertEquals(JoinException.Reason.OFFLINE, failure(host.join("AAAA-AAAA")));
        relay.maxSubscriptions = 2;
        waitFor(hosted::isListed);
        assertNull(hosted.getProblem());
    }

    @Test
    public void testWithoutStunServer() throws Exception {
        DirectorySettings settings = new DirectorySettings(GAME, 7).addRelay(relay.getAddress()).setLocalPort(0)
                .setPortMapping(false);
        Server server = server();
        HostedGame hosted = directory(settings).host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(settings);
        player.startSearch();
        JoinAttempt attempt = player.join(waitForGame(player));
        // only works if this computer is in a local network
        try {
            play(attempt.getClient(), server);
        } catch (JoinException e) {
            assertEquals(JoinException.Reason.UNREACHABLE, e.getReason());
        }
    }

    @Test
    public void testSameCodeTwiceAtOnce() throws Exception {
        String longText = String.join("", Collections.nCopies(64, "\u7334"));
        GameInfo info = new GameInfo(longText, 1, 8);
        for (int i = 0; i < GameInfo.MAX_PROPERTIES; i++) {
            info = info.with(i + longText, longText);
        }
        HostedGame hosted = directory(internet()).host(server(), info, Visibility.PRIVATE);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        JoinAttempt canceled = player.join(hosted.getCode());
        JoinAttempt one = player.join(hosted.getCode());
        JoinAttempt two = player.join(hosted.getCode());
        Thread.sleep(300);
        canceled.cancel();
        one.getClient();
        two.getClient();
    }

    @Test
    public void testServerStops() throws Exception {
        GameDirectory host = directory(internet());
        Server server = server();
        HostedGame hosted = host.host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        assertThrows(IllegalStateException.class,
                () -> host.host(server, new GameInfo("Race", 1, 8), Visibility.PRIVATE));
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        waitForGame(player);
        server.close();
        waitFor(() -> player.getGames().isEmpty());
        assertFalse(hosted.isListed());
    }

    @Test
    public void testSameServerAgain() throws Exception {
        GameDirectory host = directory(internet());
        Server server = server();
        host.host(server, new GameInfo("First", 1, 8), Visibility.PRIVATE).close();
        HostedGame hosted = host.host(server, new GameInfo("Second", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        GameListing game = waitForGame(player);
        assertEquals("Second", game.getInfo().getTitle());
        play(player.join(game).getClient(), server);
    }

    @Test
    public void testPretendersInTheLocalNetwork() throws Exception {
        Server server = server();
        HostedGame secret = directory(nearby()).host(server, new GameInfo("Secret", 1, 8), Visibility.PRIVATE);
        HostedGame known = directory(nearby()).host(server(), new GameInfo("Known", 1, 8), Visibility.LOCAL);
        waitFor(() -> secret.getCode() != null);
        NostrKey key = new NostrKey();
        String content = "{\"port\":9,\"key\":\"AAAA\",\"info\":" + Json.write(new GameInfo("Fake", 1, 8).toMap())
                + ",\"nonce\":\"";
        // it answers sooner than the real ones, and knows everything that is said nearby
        LocalNetwork pretender = LocalNetwork.host(localPort, (question, source) -> {
            Object topic = question.get("room") != null ? question.get("room") : question.get("topic");
            Map<String, Object> answer = new LinkedHashMap<>(NostrEvent.create(key, 1, GameDirectory.LOCAL_ANSWER,
                    Collections.singletonList(java.util.Arrays.asList("t", (String) topic)), content + question.get("nonce") + "\"}").toMap());
            if (question.get("room") == null) {
                answer.put("pubkey", known.getId());
            }
            return answer;
        });
        open.add(pretender::close);
        GameDirectory player = directory(nearby());
        player.startSearch();
        assertEquals("Known", waitForGame(player).getInfo().getTitle());
        play(player.join(secret.getCode()).getClient(), server);
        Thread.sleep(500);
        assertEquals("Known", waitForGame(player).getInfo().getTitle());
    }

    @Test
    public void testLyingRelay() throws Exception {
        HostedGame hosted = directory(internet()).host(server(), new GameInfo("True title", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        relay.forger = event -> {
            Map<String, Object> forged = new LinkedHashMap<>(event);
            forged.put("content", String.valueOf(event.get("content")).replace("True title", "False title"));
            return forged;
        };
        GameDirectory player = directory(internet());
        player.startSearch();
        waitFor(player::isOnline);
        Thread.sleep(500);
        assertTrue(player.getGames().isEmpty());
        relay.forger = event -> Collections.singletonMap("id", null);
        relay.disconnectAll();
        waitFor(() -> !player.isOnline());
        waitFor(player::isOnline);
        relay.forger = event -> event;
        relay.disconnectAll();
        assertEquals("True title", waitForGame(player).getInfo().getTitle());
    }

    @Test
    public void testSlowClocks() throws Exception {
        testWrongClocks(3 * 3600);
    }

    @Test
    public void testFastClocks() throws Exception {
        testWrongClocks(-3 * 3600);
    }

    private void testWrongClocks(int seconds) throws Exception {
        relay.clockOffset = seconds;
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        long offset = Json.number(relay.received.get(relay.received.size() - 1).get("created_at"))
                - System.currentTimeMillis() / 1000;
        assertTrue(Math.abs(offset - seconds) < 5, "offset " + offset);
        GameDirectory player = directory(internet());
        player.startSearch();
        play(player.join(waitForGame(player)).getClient(), server);
    }

    @Test
    public void testManyGames() throws Exception {
        // a relay full of listings, some of them nonsense
        GameDirectory player = directory(internet());
        player.startSearch();
        waitFor(player::isOnline);
        Nostr nostr = new Nostr(internet().getRelays(), 1000);
        open.add(nostr::close);
        waitFor(nostr::isConnected);
        String topic = internet().getTopic();
        String[] contents = {"nonsense", "[]", "{\"title\":1}", Json.write(new GameInfo("Good", 1, 4).toMap())};
        for (int i = 0; i < 40; i++) {
            nostr.publish(NostrEvent.create(new NostrKey(), nostr.time(), GameDirectory.LISTING,
                    java.util.Arrays.asList(java.util.Arrays.asList("d", "x"), java.util.Arrays.asList("t", topic)),
                    contents[i % 4]));
        }
        // from the future, so they would stay forever
        for (int i = 0; i < 510; i++) {
            nostr.publish(NostrEvent.create(new NostrKey(), nostr.time() + 1_000_000, GameDirectory.LISTING,
                    java.util.Arrays.asList(java.util.Arrays.asList("d", "x"), java.util.Arrays.asList("t", topic)),
                    contents[3]));
            if (i % 50 == 0) {
                // more at once would not be sent
                int count = 41 + i;
                waitFor(() -> relay.received.size() == count);
            }
        }
        waitFor(() -> relay.received.size() == 550);
        nostr.publish(NostrEvent.create(new NostrKey(), nostr.time(), GameDirectory.LISTING,
                java.util.Arrays.asList(java.util.Arrays.asList("d", "x"), java.util.Arrays.asList("t", topic)),
                Json.write(new GameInfo("Last", 1, 4).toMap())));
        waitFor(() -> player.getGames().size() == 11);
        Thread.sleep(300);
        assertEquals(11, player.getGames().size());
        player.stopSearch();
        assertTrue(player.getGames().isEmpty());
        player.startSearch();
        waitFor(() -> player.getGames().size() == 11);
    }

    @Test
    public void testStrictRouterIsExplained() throws Exception {
        // the two servers see different ports, and none of them is right
        int second = startStun(1);
        int third = startStun(2);
        DirectorySettings strict = new DirectorySettings(GAME, 7).addRelay(relay.getAddress()).setLocalPort(0)
                .setPortMapping(false).addStunServer("127.0.0.1:" + second).addStunServer("127.0.0.1:" + third);
        TransportSettings client = new TransportSettings();
        client.setTimeout(3000);
        strict.setClientSettings(client);
        HostedGame hosted = directory(strict).host(server(), new GameInfo("Race", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        waitFor(() -> hosted.getProblem() != null);
        assertTrue(hosted.getProblem().contains("router"));
        GameDirectory player = directory(strict);
        player.startSearch();
        JoinAttempt attempt = player.join(waitForGame(player));
        JoinException e = assertThrows(JoinException.class, attempt::getClient);
        assertEquals(JoinException.Reason.UNREACHABLE, e.getReason());
        assertTrue(e.getMessage().contains("router of the host"), e.getMessage());
    }

    @Test
    public void testWrongUse() throws Exception {
        GameDirectory directory = directory(nearby());
        Server wrongVersion = UdpNetwork.createServer(GAME, 6, 0, new TransportSettings());
        GameInfo info = new GameInfo("Race", 1, 8);
        assertThrows(IllegalArgumentException.class, () -> directory.host(wrongVersion, info, Visibility.LOCAL));
        Server stopped = UdpNetwork.createServer(GAME, 7, 0, new TransportSettings());
        assertThrows(IllegalStateException.class, () -> directory.host(stopped, info, Visibility.LOCAL));
        assertThrows(IllegalArgumentException.class, () -> nearby().addRelay("https://example.com"));
        assertThrows(IllegalArgumentException.class, () -> nearby().addStunServer("example.com"));
        directory.close();
        directory.close();
        assertThrows(IllegalStateException.class, directory::startSearch);
        assertThrows(IllegalStateException.class, () -> directory.join("AAAA-AAAA"));
        assertTrue(directory.getGames().isEmpty());
    }
}
