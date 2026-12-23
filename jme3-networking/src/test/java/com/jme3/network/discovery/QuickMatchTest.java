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
import com.jme3.network.discovery.QuickMatch.Role;
import com.jme3.network.serializing.Serializer;
import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.UdpNetwork;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Players who only press a button, on this computer and with relays and routers
 * that go wrong.
 */
@Timeout(90)
public class QuickMatchTest extends DiscoveryTest {

    /** Does what a game does. */
    private final class Player {

        final GameDirectory directory;
        final QuickMatch match;
        Server server;
        int opened;

        Player(DirectorySettings settings) {
            directory = directory(settings);
            match = directory.quickMatch(() -> {
                opened++;
                try {
                    server = server();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return server;
            }, new GameInfo("Quick race", 1, 8));
            open.add(match);
        }

        Role update() {
            Role role = match.update();
            if (role == Role.GUEST && !match.getClient().isStarted()) {
                if (server != null) {
                    // the lobby where this player was alone
                    server.close();
                    server = null;
                }
                Client client = match.getClient();
                open.add(() -> UdpNetwork.abandon(client));
                match.getClient().start();
            }
            return role;
        }

        int guests() {
            return server == null ? 0 : server.getConnections().size();
        }
    }

    private final List<Player> players = new ArrayList<>();

    private Player player(DirectorySettings settings) {
        Player player = new Player(settings);
        players.add(player);
        return player;
    }

    /** Lets all games run until something happens. */
    private void play(double seconds, BooleanSupplier end) throws InterruptedException {
        long stop = System.nanoTime() + (long) (seconds * 1e9);
        while (!end.getAsBoolean() && System.nanoTime() - stop < 0) {
            players.forEach(Player::update);
            Thread.sleep(10);
        }
    }

    private boolean isMatched(int guests) {
        int hosts = 0;
        int joined = 0;
        for (Player player : players) {
            Role role = player.match.getRole();
            hosts += role == Role.HOST ? 1 : 0;
            joined += role == Role.GUEST && player.match.getClient().isConnected() ? 1 : 0;
        }
        return hosts == 1 && joined == guests && players.stream().mapToInt(Player::guests).sum() == guests;
    }

    private boolean isNobodyAlone() {
        return players.stream().allMatch(player -> player.match.getRole() == Role.GUEST
                ? player.match.getClient().isConnected() : player.guests() > 0);
    }

    private void assertMatched(double seconds) throws InterruptedException {
        play(seconds, () -> isMatched(players.size() - 1));
        StringBuilder state = new StringBuilder();
        for (Player player : players) {
            state.append(player.match.getRole()).append(' ').append(player.guests()).append(", ");
        }
        assertTrue(isMatched(players.size() - 1), state.toString());
    }

    @Test
    public void testJoinsWhoeverWaits() throws Exception {
        Player first = player(internet());
        play(10, () -> first.match.getRole() == Role.HOST && first.match.getHostedGame().isListed());
        assertSame(first.server, first.match.getServer());
        assertNull(first.match.getClient());

        long start = System.nanoTime();
        Player second = player(internet());
        assertMatched(10);
        assertEquals(0, second.opened);
        assertNull(second.match.getServer());
        assertTrue(System.nanoTime() - start < 3e9, "It took " + (System.nanoTime() - start) / 1e9 + " s");

        player(internet());
        assertMatched(10);
        assertEquals(2, first.guests());
    }

    @Test
    public void testAllAtOnce() throws Exception {
        relay.latency = 300;
        for (int i = 0; i < 8; i++) {
            player(internet());
        }
        // Rarely there are two groups, but nobody is alone
        play(40, this::isNobodyAlone);
        play(3, () -> false);
        assertTrue(isNobodyAlone());
    }

    /** Both open a game before they see each other. */
    @Test
    public void testTwoHostsBecomeOne() throws Exception {
        relay.latency = 1500;
        Player one = player(internet());
        Player other = player(internet());
        play(10, () -> one.opened + other.opened == 2);
        assertEquals(2, one.opened + other.opened);
        assertMatched(30);
    }

    @Test
    public void testNearbyWithoutInternet() throws Exception {
        relay.close();
        DirectorySettings settings = internet().setLocalPort(localPort);
        Player one = player(settings);
        play(10, () -> one.match.getRole() == Role.HOST);
        assertEquals(Role.HOST, one.match.getRole());
        player(settings);
        player(settings);
        assertMatched(20);
    }

    @Test
    public void testNearbyAtOnce() throws Exception {
        for (int i = 0; i < 4; i++) {
            player(nearby());
        }
        assertMatched(30);
    }

    /** Nobody can connect to one of them, so that one has to be the guest, whoever tries first. */
    @Test
    public void testUnreachableHost() throws Exception {
        int wrong = startStun(1);
        DirectorySettings strict = new DirectorySettings(GAME, 7).addRelay(relay.getAddress())
                .addStunServer("127.0.0.1:" + wrong).setLocalPort(0).setPortMapping(false)
                .setClientSettings(internet().getClientSettings());
        Player unreachable = player(strict);
        play(10, () -> unreachable.match.getRole() == Role.HOST && unreachable.match.getHostedGame().isListed());
        Player second = player(internet());
        assertMatched(40);
        assertEquals(Role.GUEST, unreachable.match.getRole());
        assertEquals(Role.HOST, second.match.getRole());
    }

    @Test
    public void testHostLeaves() throws Exception {
        Player first = player(internet());
        play(10, () -> first.match.getRole() == Role.HOST && first.match.getHostedGame().isListed());
        Player second = player(internet());
        assertMatched(10);

        players.remove(first);
        first.match.close();
        first.server.close();
        play(10, () -> second.match.getRole() == Role.SEARCHING);
        assertEquals(Role.SEARCHING, second.match.getRole());
        assertNull(second.match.getClient());
        play(10, () -> second.match.getRole() == Role.HOST);
        player(internet());
        assertMatched(20);
        assertEquals(Role.HOST, second.match.getRole());
    }

    /** The list still shows some whose computers were switched off. */
    @Test
    public void testHostsDoNotAnswer() throws Exception {
        Nostr nostr = new Nostr(Collections.singletonList(URI.create(relay.getAddress())), 100);
        open.add(nostr::close);
        waitFor(nostr::isConnected);
        String topic = internet().getTopic();
        for (int i = 0; i < 5; i++) {
            Map<String, Object> content = new GameInfo("Gone", 5, 8).toMap();
            new QuickMatch.Mark(4, Collections.emptyList()).write(content);
            nostr.publish(NostrEvent.create(new NostrKey(), nostr.time(), GameDirectory.LISTING,
                    Arrays.asList(Arrays.asList("d", topic), Arrays.asList("t", topic)), Json.write(content)));
        }
        waitFor(() -> relay.received.size() == 5);
        Player first = player(internet());
        play(14, () -> first.match.getRole() == Role.HOST);
        assertEquals(Role.HOST, first.match.getRole());
        player(internet());
        assertMatched(50);
    }

    /** The host is still there, and the guest comes back. */
    @Test
    public void testConnectionIsLost() throws Exception {
        Player first = player(internet());
        play(10, () -> first.match.getRole() == Role.HOST && first.match.getHostedGame().isListed());
        Player second = player(internet());
        assertMatched(10);
        // a listener that doesn't close the client
        second.match.getClient().addErrorListener((source, error) -> { });
        UdpNetwork.abandon(second.match.getClient());
        play(5, () -> second.match.getRole() == Role.SEARCHING);
        assertEquals(Role.SEARCHING, second.match.getRole());
        assertMatched(40);
    }

    /** The list of a menu and a quick match use the same search. */
    @Test
    public void testSearchIsShared() throws Exception {
        HostedGame other = directory(internet()).host(server(), new GameInfo("Other", 1, 8), Visibility.PUBLIC);
        waitFor(other::isListed);
        Player player = player(internet());
        player.directory.startSearch();
        waitForGame(player.directory);
        player.update();
        player.match.settle();
        assertEquals(1, player.directory.getGames().size());
        player.directory.stopSearch();
        assertTrue(player.directory.getGames().isEmpty());

        Player next = player(internet());
        next.directory.startSearch();
        next.update();
        next.directory.stopSearch();
        waitForGame(next.directory);
        next.match.close();
        assertTrue(next.directory.getGames().isEmpty());
    }

    @Test
    public void testOnlyTheSameVersionAndQuickMatches() throws Exception {
        HostedGame friends = directory(internet()).host(server(), new GameInfo("Friends", 1, 8), Visibility.PUBLIC);
        waitFor(friends::isListed);
        DirectorySettings newer = new DirectorySettings(GAME, 8).addRelay(relay.getAddress()).setLocalPort(0)
                .setPortMapping(false);
        GameDirectory other = directory(newer);
        Serializer.initialize();
        Server server = UdpNetwork.createServer(GAME, 8, 0,
                new TransportSettings());
        QuickMatch newerMatch = add(other.quickMatch(() -> {
            server.start();
            open.add(server::close);
            return server;
        }, new GameInfo("Newer", 1, 8)));
        Player player = player(internet());
        play(8, () -> {
            newerMatch.update();
            return false;
        });
        assertEquals(Role.HOST, newerMatch.getRole());
        assertEquals(Role.HOST, player.match.getRole());
        assertEquals(0, player.guests());
        assertEquals(1, player.directory.getGames().size());
        // but whoever chooses from the list sees the quick one, too
        GameDirectory list = directory(internet());
        list.startSearch();
        waitFor(() -> list.getGames().size() == 2);
    }

    @Test
    public void testSettle() throws Exception {
        Player first = player(internet());
        play(10, () -> first.match.getRole() == Role.HOST && first.match.getHostedGame().isListed());
        GameDirectory list = directory(internet());
        list.startSearch();
        waitFor(() -> list.getGames().size() == 1 && list.getGames().get(0).mark != null);
        first.match.settle();
        // somebody who still has the old list
        GameListing old = list.getGames().get(0);
        GameDirectory outdated = directory(internet());
        assertEquals(JoinException.Reason.BUSY, assertThrows(JoinException.class,
                () -> outdated.join(old, () -> true, 5000).getClient()).getReason());
        waitFor(() -> list.getGames().get(0).mark == null);
        Player late = player(internet());
        play(7, () -> false);
        assertEquals(0, first.guests());
        assertEquals(Role.HOST, late.match.getRole());

        first.match.getHostedGame().close();
        first.match.reopen();
        assertMatched(20);

        HostedGame game = first.match.getHostedGame() != null ? first.match.getHostedGame()
                : late.match.getHostedGame();
        assertTrue(game.isListed());
        players.forEach(player -> player.match.close());
        assertFalse(game.isListed());
        waitFor(() -> list.getGames().isEmpty());
        // the game itself goes on
        assertEquals(1, first.guests() + late.guests());
    }

    /** While somebody joins another game, nobody can join in the same moment. */
    @Test
    public void testPausedServer() throws Exception {
        Server server = server();
        HostedGame hosted = directory(internet()).host(server, new GameInfo("Busy", 1, 8), Visibility.PUBLIC);
        waitFor(hosted::isListed);
        GameDirectory player = directory(internet());
        player.startSearch();
        GameListing listing = waitForGame(player);
        assertTrue(UdpNetwork.pause(server));
        assertTrue(UdpNetwork.isPaused(server));
        assertEquals(JoinException.Reason.BUSY,
                assertThrows(JoinException.class, () -> player.join(listing).getClient()).getReason());

        HostedGame near = directory(nearby()).host(server, new GameInfo("Busy", 1, 8), Visibility.LOCAL);
        GameDirectory neighbor = directory(nearby());
        neighbor.startSearch();
        GameListing nearListing = waitForGame(neighbor);
        assertEquals(JoinException.Reason.BUSY,
                assertThrows(JoinException.class, () -> neighbor.join(nearListing).getClient()).getReason());
        near.close();

        UdpNetwork.resume(server);
        play(player.join(listing).getClient(), server);
        assertFalse(UdpNetwork.pause(server));
        assertFalse(UdpNetwork.isPaused(server));
    }

    @Test
    public void testServerDoesNotOpen() throws Exception {
        QuickMatch match = add(directory(internet()).quickMatch(() -> {
            throw new IllegalStateException("No free port");
        }, new GameInfo("Quick race", 1, 8)));
        waitFor(() -> match.update() == Role.FAILED);
        assertEquals("No free port", match.getFailure().getMessage());

        // a server of another version
        Server wrong = server();
        QuickMatch other = add(directory(new DirectorySettings(GAME, 9)).quickMatch(() -> wrong,
                new GameInfo("Quick race", 1, 8)));
        waitFor(() -> other.update() == Role.FAILED);
        assertFalse(wrong.isRunning());
        assertNull(other.getServer());

        assertNull(match.getHostedGame());
        assertThrows(IllegalStateException.class, match::reopen);
        match.settle();
        match.close();
        match.close();
    }
}
