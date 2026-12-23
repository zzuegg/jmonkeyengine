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
import com.jme3.network.transport.UdpNetwork;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds other players without asking anybody to choose. Created with
 * {@link GameDirectory#quickMatch}.
 *
 * <p>Whoever finds nobody for some seconds hosts a game that others can find.
 * If two players do that at the same time, one of them joins the other. A game
 * calls {@link #update()} in each frame until it has enough players or has
 * waited long enough, then {@link #settle()}.
 *
 * <p>Only games opened by a quick match are joined, and only those of the same
 * name and version.
 *
 * <p>Not thread-safe. Nothing happens outside of the methods, and none of them
 * waits for the network.
 */
public final class QuickMatch implements AutoCloseable {

    /**
     * What this player does at the moment.
     */
    public enum Role {

        /** Nobody was found so far. */
        SEARCHING,

        /**
         * This player hosts, and may still be alone. While nobody has joined, it
         * can change to {@link #GUEST}.
         */
        HOST,

        /** This player has joined another one. */
        GUEST,

        /** This player can't host. See {@link QuickMatch#getFailure()}. */
        FAILED
    }

    /**
     * What players of a quick match tell each other in the list of games.
     */
    static final class Mark {

        private static final int MAX_UNREACHED = 4;

        /** How many have joined the host. */
        final int guests;
        /** The hosts that this one could not reach, so they should try it from their side. */
        final List<String> unreached;

        Mark(int guests, List<String> unreached) {
            this.guests = guests;
            this.unreached = Collections.unmodifiableList(new ArrayList<>(unreached.subList(
                    Math.max(0, unreached.size() - MAX_UNREACHED), unreached.size())));
        }

        void write(Map<String, Object> map) {
            map.put("quick", guests);
            map.put("unreached", unreached);
        }

        /** Returns null if the game isn't one of a quick match. */
        static Mark parse(Map<String, Object> map) {
            if (map.get("quick") == null) {
                return null;
            }
            List<String> unreached = new ArrayList<>();
            for (Object id : Json.list(map.get("unreached"))) {
                if (unreached.size() < MAX_UNREACHED) {
                    unreached.add(Json.string(id));
                }
            }
            return new Mark((int) Math.max(0, Math.min(1_000_000, Json.number(map.get("quick")))), unreached);
        }
    }

    /**
     * Keeps others out as soon as this player goes to somebody else, or two
     * players could join each other.
     */
    private static final class Decision implements BooleanSupplier {

        /** The own server, or null. */
        private final Server server;
        private boolean withdrawn;

        Decision(Server server) {
            this.server = server;
        }

        /** Called by the thread that joins, when the other host has answered. */
        @Override
        public synchronized boolean getAsBoolean() {
            return !withdrawn && (server == null || UdpNetwork.pause(server));
        }

        synchronized void withdraw() {
            withdrawn = true;
            if (server != null) {
                UdpNetwork.resume(server);
            }
        }
    }

    private static final Logger logger = Logger.getLogger(QuickMatch.class.getName());

    private static final long MILLISECOND = 1_000_000;
    private static final long LOOK_INTERVAL = 100 * MILLISECOND;
    private static final int FIRST_SEARCH = 2500;
    /** So that two players who start together rarely open a game together. */
    private static final int FIRST_SEARCH_SPREAD = 1500;
    /**
     * So long a new host only joins those who aren't alone. Until then all
     * others know it, and agree who goes to whom.
     */
    private static final int WELCOME_TIME = 2500;
    /** A host that doesn't answer for so long has probably crashed. */
    private static final int ANSWER_TIME = 7000;
    private static final int BUSY_PAUSE = 1000;
    private static final int BUSY_PAUSE_SPREAD = 2000;
    private static final int LONG_PAUSE = 15_000;

    private final GameDirectory directory;
    private final Supplier<Server> opener;
    private final GameInfo info;

    private Role role = Role.SEARCHING;
    private boolean settled;
    private boolean closed;
    private Server server;
    private HostedGame hosted;
    private Client client;
    private RuntimeException failure;

    private long hostTime;
    private long welcomeEnd;
    private long lookTime;
    private JoinAttempt attempt;
    private Decision decision;
    private String target;
    /** The hosts not to join, and until when. */
    private final Map<String, Long> skipped = new HashMap<>();
    private final Map<String, Integer> failures = new HashMap<>();
    private final List<String> unreached = new ArrayList<>();
    private int markedGuests;

    QuickMatch(GameDirectory directory, Supplier<Server> opener, GameInfo info) {
        if (opener == null || info == null) {
            throw new IllegalArgumentException("The opener or the description is missing");
        }
        this.directory = directory;
        this.opener = opener;
        this.info = info;
        restart();
    }

    private void restart() {
        role = Role.SEARCHING;
        long now = System.nanoTime();
        hostTime = now + pause(FIRST_SEARCH, FIRST_SEARCH_SPREAD);
        lookTime = now;
    }

    private static long pause(int milliseconds, int spread) {
        return (milliseconds + ThreadLocalRandom.current().nextInt(spread)) * MILLISECOND;
    }

    /**
     * Goes on with the search. Call this in each frame.
     *
     * @return the role of this player
     */
    public Role update() {
        if (closed || settled || role == Role.FAILED) {
            return role;
        }
        directory.startSearch(this);
        if (role == Role.GUEST) {
            if (!UdpNetwork.isConnected(client)) {
                logger.log(Level.FINE, "The host has left, looking for another one");
                // It may only be the connection that was lost
                skipped.put(target, System.nanoTime() + LONG_PAUSE * MILLISECOND);
                client = null;
                restart();
            }
            return role;
        }
        if (role == Role.HOST && !server.isRunning()) {
            fail(new IllegalStateException("The server has stopped"));
            return role;
        }
        if (role == Role.HOST && hosted.isClosed()) {
            // by the game, which wants no players now
            return role;
        }
        if (attempt != null) {
            if (attempt.isDone()) {
                finishAttempt();
            } else if (hosted != null && !server.getConnections().isEmpty()) {
                // Somebody was faster
                cancelAttempt();
            }
            return role;
        }
        long now = System.nanoTime();
        if (now - lookTime < 0) {
            return role;
        }
        lookTime = now + LOOK_INTERVAL;
        if (role == Role.HOST) {
            int guests = server.getConnections().size();
            if (guests != markedGuests) {
                mark(guests);
            }
        }
        if (role == Role.SEARCHING && now - hostTime >= 0) {
            // Even if there are others, as they may all be gone
            host();
        } else {
            lookForHost(now);
        }
        return role;
    }

    /** Joins the best host, if there is one. */
    private void lookForHost(long now) {
        if (hosted != null && (!server.getConnections().isEmpty() || hosted.isExpectingPlayers())) {
            return;
        }
        GameListing best = null;
        for (GameListing game : directory.getGames()) {
            if (isSuitable(game, now) && (best == null || compare(game, best) < 0)) {
                best = game;
            }
        }
        if (best == null) {
            return;
        }
        logger.log(Level.FINE, "Joining {0}", best);
        target = best.getId();
        decision = new Decision(hosted == null ? null : server);
        attempt = directory.join(best, decision, ANSWER_TIME);
    }

    private boolean isSuitable(GameListing game, long now) {
        if (game.mark == null || game.getInfo().isFull()) {
            return false;
        }
        Long end = skipped.get(game.getId());
        if (end != null && (end == Long.MAX_VALUE || now - end < 0)) {
            return false;
        }
        // Of two who are alone, only one goes to the other, except if that didn't work
        return hosted == null || game.mark.guests > 0
                || game.getId().compareTo(hosted.getId()) < 0 && now - welcomeEnd >= 0
                || game.mark.unreached.contains(hosted.getId());
    }

    /** Everybody has the same order, so that players come together. */
    private int compare(GameListing a, GameListing b) {
        if (!failures.isEmpty() && a.time != b.time) {
            // Some are gone, but hardly those that came last
            return Long.compare(b.time, a.time);
        }
        int result = Integer.compare(b.mark.guests, a.mark.guests);
        return result != 0 ? result : a.getId().compareTo(b.getId());
    }

    private void finishAttempt() {
        JoinAttempt done = attempt;
        attempt = null;
        try {
            client = done.getClient();
            if (hosted != null) {
                hosted.close();
                hosted = null;
                server = null;
            }
            role = Role.GUEST;
        } catch (JoinException e) {
            logger.log(Level.FINE, "Could not join", e);
            skip(e);
            decision.withdraw();
        } catch (InterruptedException e) {
            // Somebody wants this thread to end. The result is still there for the next call.
            attempt = done;
            Thread.currentThread().interrupt();
        }
    }

    private void skip(JoinException problem) {
        long now = System.nanoTime();
        switch (problem.getReason()) {
            case UNREACHABLE:
                // Without a timeout, it wasn't even tried and may work later
                if (problem.getCause() instanceof SocketTimeoutException) {
                    skipped.put(target, Long.MAX_VALUE);
                } else {
                    skipForLonger(now);
                }
                if (!unreached.contains(target)) {
                    unreached.add(target);
                }
                if (hosted != null) {
                    mark(markedGuests);
                }
                break;
            case REFUSED:
            case NO_ANSWER:
                skipForLonger(now);
                break;
            default:
                skipped.put(target, now + pause(BUSY_PAUSE, BUSY_PAUSE_SPREAD));
                break;
        }
    }

    /** Longer each time, as most of these hosts are gone. */
    private void skipForLonger(long now) {
        int count = failures.merge(target, 1, Integer::sum);
        skipped.put(target, now + ((long) LONG_PAUSE << Math.min(10, 2 * count - 2)) * MILLISECOND);
    }

    private void host() {
        try {
            server = opener.get();
            // It may be one from before
            UdpNetwork.resume(server);
            markedGuests = 0;
            hosted = directory.host(server, info, Visibility.PUBLIC, new Mark(0, unreached));
            welcomeEnd = System.nanoTime() + WELCOME_TIME * MILLISECOND;
            role = Role.HOST;
        } catch (RuntimeException e) {
            if (server != null && server.isRunning()) {
                server.close();
            }
            server = null;
            fail(e);
        }
    }

    private void mark(int guests) {
        markedGuests = guests;
        hosted.setMark(new Mark(guests, unreached));
    }

    private void fail(RuntimeException reason) {
        logger.log(Level.WARNING, "A quick match is not possible", reason);
        failure = reason;
        endSearch();
        if (hosted != null) {
            hosted.close();
        }
        role = Role.FAILED;
    }

    private void cancelAttempt() {
        attempt.cancel();
        attempt = null;
        decision.withdraw();
    }

    private void endSearch() {
        if (attempt != null) {
            cancelAttempt();
        }
        directory.stopSearch(this);
    }

    /**
     * Returns the role after the last call of {@link #update()}.
     *
     * @return the role
     */
    public Role getRole() {
        return role;
    }

    /**
     * Returns the server that the opener has started. It belongs to the game,
     * which also closes it when it isn't needed anymore, for example because the
     * role has changed to {@link Role#GUEST}.
     *
     * @return the server, or null if this player doesn't host
     */
    public Server getServer() {
        return server;
    }

    /**
     * Returns the game that others can find. Change its description when players
     * come and go.
     *
     * @return the hosted game, or null if this player doesn't host
     */
    public HostedGame getHostedGame() {
        return hosted;
    }

    /**
     * Returns the connection to the host. Add services and listeners to it, then
     * start it. If it was started, it belongs to the game, which closes it.
     *
     * @return the client, or null if this player isn't a guest
     */
    public Client getClient() {
        return client;
    }

    /**
     * Returns why this player can't host.
     *
     * @return the exception of the opener or the directory, or null
     */
    public RuntimeException getFailure() {
        return failure;
    }

    /**
     * Ends the search, for example because the game begins. The role doesn't
     * change anymore. A hosted game stays in the list, but no quick match looks
     * for it. A player who was told the address before may still arrive. Close
     * the hosted game to keep out everybody.
     */
    public void settle() {
        if (settled || closed) {
            return;
        }
        settled = true;
        endSearch();
        if (hosted != null && role == Role.HOST) {
            hosted.setMark(null);
        }
    }

    /**
     * Lets others find this player again after {@link #settle()}, for example
     * between two rounds. Only for a host whose server is still running. If the
     * hosted game was closed, there is a new one.
     */
    public void reopen() {
        if (role != Role.HOST || closed) {
            throw new IllegalStateException("Only possible while hosting");
        }
        if (settled || hosted.isClosed()) {
            int guests = server.getConnections().size();
            if (hosted.isClosed()) {
                hosted = directory.host(server, hosted.getInfo(), Visibility.PUBLIC, new Mark(guests, unreached));
            }
            settled = false;
            mark(guests);
        }
    }

    /**
     * Ends the search and closes the hosted game. The server and a client that
     * was started are not affected.
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        if (!settled) {
            endSearch();
        }
        closed = true;
        if (hosted != null) {
            hosted.close();
        }
        if (client != null && !client.isStarted()) {
            UdpNetwork.abandon(client);
        }
    }
}
