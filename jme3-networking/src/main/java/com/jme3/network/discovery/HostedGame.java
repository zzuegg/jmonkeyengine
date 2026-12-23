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

import com.jme3.network.Server;
import com.jme3.network.transport.UdpNetwork;
import com.jme3.network.transport.UdpSideChannel;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A game that others can find and join. Created with
 * {@link GameDirectory#host}. All methods can be called by any thread, and none
 * waits for the network.
 */
public final class HostedGame implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(HostedGame.class.getName());
    private static final int REFRESH_SECONDS = 30;
    /** Without a sign of life for so long, players don't see the game anymore. */
    static final int LIFETIME_SECONDS = 80;
    private static final int MIN_UPDATE_INTERVAL = 3000;
    private static final int STUN_SECONDS = 15;
    private static final int STARTING_TIME = 8000;
    private static final int OPENING_INTERVAL = 200;
    private static final int OPENING_TIME = 10_000;
    private static final int MAX_LOCAL_ANSWERS = 64;
    private static final int MAX_SIGNATURES = 50;
    private static final int MAX_OPENING = 32;
    private static final int MAX_OPEN_ADDRESSES = 48;
    private static final int MAX_PORTS_PER_ADDRESS = 6;
    private static final int MAX_ADDRESSES = 8;
    private static final int MAX_SIGNAL_AGE = 60;

    private final GameDirectory directory;
    private final DirectorySettings settings;
    private final Server server;
    private final Visibility visibility;
    private final Nostr nostr;
    private final ScheduledExecutorService executor;
    private final NostrKey key = new NostrKey();
    private final String serverKey;
    private final UdpSideChannel channel;
    private final int port;
    private final List<ScheduledFuture<?>> tasks = new ArrayList<>();
    private final Runnable connectListener = this::publishSoon;
    private final Nostr.AnswerListener answerListener = new Nostr.AnswerListener() {
        @Override
        public void answered(NostrRelay relay, String eventId, boolean accepted, String message) {
            if (eventId.equals(lastEventId)) {
                if (accepted) {
                    listedBy.add(relay);
                    problem = null;
                } else if (listedBy.isEmpty()) {
                    problem = "A relay refused the game: " + message;
                }
            }
        }

        @Override
        public void disconnected(NostrRelay relay) {
            listedBy.remove(relay);
        }
    };

    private volatile GameInfo info;
    /** Set while others can find it with {@link QuickMatch}. */
    private volatile QuickMatch.Mark mark;
    private volatile GameCode code;
    private volatile boolean closed;
    private volatile String problem;
    private volatile String localProblem;
    /** The relays that have the game. */
    private final Set<NostrRelay> listedBy = ConcurrentHashMap.newKeySet();
    private LocalNetwork local;
    private volatile PublicAddress publicAddress;
    private volatile PortMapping mapping;
    private volatile InetSocketAddress mapped;
    private volatile long lastMapping = System.nanoTime();
    private boolean released;

    private volatile long openedAt;
    private long lastPublish;
    private long lastEventTime;
    private volatile String lastEventId;
    private boolean publishPlanned;
    /** The ways that are being opened, by the key of the player. */
    private final Map<String, Opening> opening = new LinkedHashMap<>();
    /** What each searching player gets, because signing takes a while. */
    private final Map<String, NostrEvent> localAnswers = new HashMap<>();
    private GameInfo localInfo;
    private QuickMatch.Mark localMark;
    /** How many answers were signed for each computer lately. */
    private final Map<InetAddress, Integer> signatures = new HashMap<>();
    private long signaturesSince = System.nanoTime();

    private static final class Opening {
        final Set<InetSocketAddress> addresses;
        final long until;

        Opening(Set<InetSocketAddress> addresses, long until) {
            this.addresses = addresses;
            this.until = until;
        }
    }

    HostedGame(GameDirectory directory, DirectorySettings settings, Server server, GameInfo info,
            Visibility visibility, QuickMatch.Mark mark, Nostr nostr, ScheduledExecutorService executor) {
        this.directory = directory;
        this.settings = settings;
        this.server = server;
        this.info = info;
        this.visibility = visibility;
        this.mark = mark;
        this.nostr = nostr;
        this.executor = executor;
        this.channel = UdpNetwork.getSideChannel(server);
        this.serverKey = Base64.getEncoder().encodeToString(UdpNetwork.getPublicKey(server));
        this.port = channel.getPort();
        if (port == 0) {
            throw new IllegalStateException("Start the server before hosting the game");
        }
    }

    String getId() {
        return key.publicKeyHex;
    }

    void start() {
        executor.execute(guard(this::open));
    }

    private Runnable guard(Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "A task for the hosted game failed", e);
            }
        };
    }

    private void open() {
        if (visibility == Visibility.PRIVATE) {
            // slow, so not while others wait
            code = GameCode.create(settings.getTopic());
        }
        synchronized (this) {
            if (closed) {
                return;
            }
            if (settings.getLocalPort() != 0) {
                try {
                    local = LocalNetwork.host(settings.getLocalPort(), this::answerLocal);
                } catch (IOException e) {
                    logger.log(Level.WARNING, "The game can't be found in the local network", e);
                    localProblem = "The game can't be found in the local network: " + e.getMessage();
                }
            }
            if (visibility != Visibility.LOCAL && nostr != null) {
                openToInternet();
            }
        }
    }

    private void openToInternet() {
        PublicAddress address = new PublicAddress(channel, settings.getStunServers());
        publicAddress = address;
        directory.runSlowly(() -> {
            address.resolve();
            address.ask();
        });
        openedAt = System.nanoTime();
        repeat(address::ask, STUN_SECONDS * 1000, STUN_SECONDS * 1000);
        // packets get lost
        repeat(() -> {
            if (!address.isComplete() && isStarting()) {
                address.ask();
            }
        }, 300, 300);
        repeat(this::openWays, OPENING_INTERVAL, OPENING_INTERVAL);
        repeat(this::publish, REFRESH_SECONDS * 1000, REFRESH_SECONDS * 1000);
        if (settings.isPortMapping()) {
            mapping = new PortMapping(port);
            directory.runSlowly(this::mapPort);
        }
        nostr.addAnswerListener(answerListener);
        nostr.addConnectListener(connectListener);
        nostr.subscribe(subscription(), now -> {
            Map<String, Object> filter = new LinkedHashMap<>();
            filter.put("kinds", Collections.singletonList(GameDirectory.SIGNAL));
            filter.put("#p", Collections.singletonList(key.publicKeyHex));
            filter.put("since", now - MAX_SIGNAL_AGE);
            return filter;
        }, isSignalFor(key), this::receiveOffer);
        publish();
    }

    /** Returns true while it is normal that the own address isn't known. */
    private boolean isStarting() {
        return System.nanoTime() - openedAt < STARTING_TIME * 1_000_000L;
    }

    private void repeat(Runnable task, long delay, long interval) {
        tasks.add(executor.scheduleWithFixedDelay(guard(task), delay, interval, TimeUnit.MILLISECONDS));
    }

    private String subscription() {
        return "host-" + key.publicKeyHex.substring(0, 16);
    }

    static Predicate<NostrEvent> isSignalFor(NostrKey key) {
        return event -> event.kind == GameDirectory.SIGNAL && key.publicKeyHex.equals(event.getTag("p"))
                && event.content.length() < 8192;
    }

    /** Opens the port of the router, or keeps it open. */
    void mapPort() {
        if (mapping != null) {
            synchronized (mapping) {
                if (!released) {
                    mapped = mapping.open();
                    lastMapping = System.nanoTime();
                }
            }
        }
    }

    /** Returns true if this game also needs the port of the router that the other one had. */
    boolean sharesPort(HostedGame other) {
        return other != this && other.port == port && visibility != Visibility.LOCAL && settings.isPortMapping();
    }

    boolean needsMapping() {
        return mapping != null && System.nanoTime() - lastMapping > PortMapping.LIFETIME / 3 * 1_000_000_000L;
    }

    /**
     * Returns the code that players need to join a private game. It is created
     * a moment after hosting has started.
     *
     * @return the code, or null if the game isn't private or the code isn't
     * ready yet
     */
    public String getCode() {
        GameCode current = code;
        return current == null ? null : current.text;
    }

    /**
     * Returns who can find the game.
     *
     * @return the visibility
     */
    public Visibility getVisibility() {
        return visibility;
    }

    /**
     * Returns the description of the game.
     *
     * @return the description
     */
    public GameInfo getInfo() {
        return info;
    }

    /**
     * Returns the server of the game.
     *
     * @return the server
     */
    public Server getServer() {
        return server;
    }

    /**
     * Changes the description, for example after a player has joined. On the
     * internet, it can take some seconds until others see it.
     *
     * @param info the new description
     */
    public void setInfo(GameInfo info) {
        if (info == null) {
            throw new IllegalArgumentException("The description is missing");
        }
        this.info = info;
        if (publicAddress != null) {
            publishSoon();
        }
    }

    boolean isClosed() {
        return closed;
    }

    void setMark(QuickMatch.Mark mark) {
        this.mark = mark;
        if (publicAddress != null) {
            publishSoon();
        }
    }

    /** Returns true while a player that was told the address may still connect. */
    boolean isExpectingPlayers() {
        long now = System.nanoTime();
        synchronized (opening) {
            opening.values().removeIf(way -> way.until - now < 0);
            return !opening.isEmpty();
        }
    }

    private static Map<String, Object> describe(GameInfo info, QuickMatch.Mark mark) {
        Map<String, Object> map = info.toMap();
        if (mark != null) {
            mark.write(map);
        }
        return map;
    }

    /**
     * Returns whether players on the internet can find the game right now. Not
     * used for {@link Visibility#LOCAL}.
     *
     * @return true if at least one relay has the game and is connected
     */
    public boolean isListed() {
        if (!closed) {
            for (NostrRelay relay : listedBy) {
                // a relay that doesn't pass on what players send is of no use
                if (relay.getRefusal(subscription()) == null) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns what keeps players from finding or joining the game.
     *
     * @return a text for the log or the developer, or null if no problem is
     * known
     */
    public String getProblem() {
        if (visibility != Visibility.LOCAL && !closed) {
            if (nostr == null) {
                return "There are no relays in the settings";
            }
            if (nostr.isUnreachable()) {
                return "No relay can be used: " + nostr.getFailure();
            }
            PublicAddress current = publicAddress;
            if (current != null && mapped == null && current.isUnpredictable()) {
                return "The router makes it hard for some players to connect";
            }
            String refusal = nostr.getRefusal(subscription());
            if (refusal != null) {
                return "The relays refuse to send events: " + refusal;
            }
        }
        return problem != null ? problem : localProblem;
    }

    // ---- the list on the internet

    /** Publishes the description, but not too often. */
    private void publishSoon() {
        synchronized (this) {
            if (closed || publishPlanned) {
                return;
            }
            publishPlanned = true;
            long wait = lastPublish == 0 ? 0
                    : lastPublish + MIN_UPDATE_INTERVAL - System.nanoTime() / 1_000_000;
            executor.schedule(guard(this::publish), Math.max(100, wait), TimeUnit.MILLISECONDS);
        }
    }

    private synchronized void publish() {
        publishPlanned = false;
        // Before, the time may be wrong. This is called again when there is a connection.
        if (!closed && nostr.isConnected()) {
            lastPublish = System.nanoTime() / 1_000_000;
            publish(describe(info, mark));
        }
    }

    /** Returns the word under which players search. For a private game it only means something with its code. */
    private String getTopic() {
        return code == null ? settings.getTopic() : code.room;
    }

    private void publish(Map<String, Object> content) {
        // Only a later one replaces the last one
        lastEventTime = Math.max(lastEventTime + 1, nostr.time());
        String text = Json.write(content);
        NostrEvent event = NostrEvent.create(key, lastEventTime, GameDirectory.LISTING, Arrays.asList(
                Arrays.asList("d", getTopic()),
                Arrays.asList("t", getTopic()),
                Arrays.asList("expiration", String.valueOf(lastEventTime + LIFETIME_SECONDS))),
                code == null ? text : Nip44.encrypt(code.key, text));
        lastEventId = event.id;
        nostr.publish(event);
    }

    // ---- players on the internet

    private void receiveOffer(NostrEvent event) {
        if (closed || Math.abs(event.time - nostr.time()) > MAX_SIGNAL_AGE) {
            return;
        }
        byte[] conversation = key.conversationWith(event.publicKey);
        Map<String, Object> offer = Json.parseObject(Nip44.decrypt(conversation, event.content));
        String session = Json.string(offer.get("session"));
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("session", session);
        GameCode current = code;
        if (current != null && !current.proof(key.publicKeyHex, event.publicKey).equals(offer.get("proof"))) {
            // somebody without the code must not even learn that the game is there
            return;
        }
        if (!publicAddress.isKnown() && mapped == null && isStarting() && !settings.getStunServers().isEmpty()) {
            if (!Boolean.TRUE.equals(offer.get("quick"))) {
                // The player asks again, and then there may be an address to tell
                return;
            }
            answer.put("refused", "busy");
        } else if (info.isFull()) {
            answer.put("refused", "full");
        } else if (UdpNetwork.isPaused(server) || mark == null && Boolean.TRUE.equals(offer.get("quick"))) {
            answer.put("refused", "busy");
        } else {
            List<Object> texts = Json.list(offer.get("addresses"));
            Set<InetSocketAddress> addresses = publicAddress.choose(texts, false);
            // In a closed network, the inner address is all there is
            boolean neighbor = mapped == null && publicAddress.isClosedNetwork();
            for (InetSocketAddress address : addresses) {
                neighbor |= publicAddress.isOwn(address.getAddress());
            }
            openFor(event.publicKey, addresses);
            answer.put("addresses", format(getAddresses(neighbor)));
            answer.put("key", serverKey);
            answer.put("unpredictable", publicAddress.isUnpredictable() && mapped == null);
        }
        nostr.publish(NostrEvent.create(key, nostr.time(), GameDirectory.SIGNAL,
                Collections.singletonList(Arrays.asList("p", event.publicKey)),
                Nip44.encrypt(conversation, Json.write(answer))));
    }

    /**
     * Returns where the server may be reached.
     *
     * @param neighbor true if the player claims to be behind the same router.
     * Others don't get to know the address in the local network.
     */
    private Set<InetSocketAddress> getAddresses(boolean neighbor) {
        Set<InetSocketAddress> result = new LinkedHashSet<>();
        InetSocketAddress open = mapped;
        if (open != null) {
            result.add(open);
        }
        result.addAll(publicAddress.get());
        if (neighbor) {
            result.addAll(publicAddress.getLocal());
        }
        return result;
    }

    static List<String> format(Collection<InetSocketAddress> addresses) {
        List<String> result = new ArrayList<>();
        for (InetSocketAddress address : addresses) {
            if (result.size() < MAX_ADDRESSES) {
                result.add(PublicAddress.format(address));
            }
        }
        return result;
    }

    private void openFor(String player, Set<InetSocketAddress> addresses) {
        synchronized (opening) {
            // to the end, as the oldest ones are given up first
            opening.remove(player);
            opening.put(player, new Opening(addresses, System.nanoTime() + OPENING_TIME * 1_000_000L));
            if (opening.size() > MAX_OPENING) {
                opening.remove(opening.keySet().iterator().next());
            }
        }
    }

    private void openWays() {
        long now = System.nanoTime();
        Set<InetSocketAddress> addresses = new LinkedHashSet<>();
        synchronized (opening) {
            opening.values().removeIf(way -> way.until - now < 0);
            List<Set<InetSocketAddress>> ways = new ArrayList<>();
            for (Opening way : opening.values()) {
                ways.add(way.addresses);
            }
            choose(ways, addresses);
        }
        for (InetSocketAddress address : addresses) {
            publicAddress.open(address);
        }
    }

    /** Limits the packets, as nobody may use this to flood others. By chance, so that every player gets a share. */
    private static void choose(List<Set<InetSocketAddress>> ways, Set<InetSocketAddress> result) {
        Collections.shuffle(ways);
        List<Iterator<InetSocketAddress>> left = new ArrayList<>();
        for (Set<InetSocketAddress> way : ways) {
            left.add(way.iterator());
        }
        Map<InetAddress, Integer> counts = new HashMap<>();
        while (!left.isEmpty()) {
            // one of each player, then the next one of each
            left.removeIf(iterator -> !iterator.hasNext());
            for (Iterator<InetSocketAddress> iterator : left) {
                InetSocketAddress address = iterator.next();
                if (result.size() < MAX_OPEN_ADDRESSES
                        && counts.merge(address.getAddress(), 1, Integer::sum) <= MAX_PORTS_PER_ADDRESS) {
                    result.add(address);
                }
            }
        }
    }

    // ---- players in the local network

    private Map<String, Object> answerLocal(Map<String, Object> question, InetAddress source) {
        if (closed || !settings.getTopic().equals(question.get("topic"))) {
            return null;
        }
        GameCode current = code;
        if (visibility == Visibility.PRIVATE && (current == null || !current.room.equals(question.get("room")))
                || visibility != Visibility.PRIVATE && question.get("room") != null) {
            return null;
        }
        Object nonce = question.get("nonce");
        if (!(nonce instanceof String) || ((String) nonce).length() > 64) {
            return null;
        }
        NostrEvent answer = createLocalAnswer((String) nonce, source);
        return answer == null ? null : answer.toMap();
    }

    /** Only called by the thread for the local network. */
    private NostrEvent createLocalAnswer(String nonce, InetAddress source) {
        GameInfo current = info;
        QuickMatch.Mark currentMark = mark;
        if (current != localInfo || currentMark != localMark || localAnswers.size() > MAX_LOCAL_ANSWERS) {
            localAnswers.clear();
            localInfo = current;
            localMark = currentMark;
        }
        long now = System.nanoTime();
        if (now - signaturesSince > 10_000_000_000L) {
            signatures.clear();
            signaturesSince = now;
        }
        // One computer must not keep this thread busy with new questions
        if (!localAnswers.containsKey(nonce) && signatures.merge(source, 1, Integer::sum) > MAX_SIGNATURES) {
            return null;
        }
        return localAnswers.computeIfAbsent(nonce, value -> signLocalAnswer(value, describe(current, currentMark)));
    }

    private NostrEvent signLocalAnswer(String nonce, Map<String, Object> description) {
        Map<String, Object> content = new LinkedHashMap<>();
        // proves that the answer isn't an old one
        content.put("nonce", nonce);
        content.put("port", port);
        content.put("key", serverKey);
        content.put("info", description);
        // signed, and for a private game encrypted, so that nobody nearby can pretend to be the host
        String text = Json.write(content);
        return NostrEvent.create(key, System.currentTimeMillis() / 1000, GameDirectory.LOCAL_ANSWER,
                Collections.singletonList(Arrays.asList("t", getTopic())),
                code == null ? text : Nip44.encrypt(code.key, text));
    }

    /**
     * Stops new players from finding and joining the game. The server and its
     * players are not affected, so this also suits a race that has started.
     */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (ScheduledFuture<?> task : tasks) {
            task.cancel(false);
        }
        if (local != null) {
            local.close();
        }
        if (publicAddress != null) {
            // an empty description, so that lists drop it at once
            publish(Collections.emptyMap());
            nostr.publish(NostrEvent.create(key, lastEventTime, GameDirectory.DELETION, Collections.singletonList(
                    Arrays.asList("a", GameDirectory.LISTING + ":" + key.publicKeyHex + ":" + getTopic())),
                    ""));
            channel.setReceiver(null);
            nostr.unsubscribe(subscription());
            nostr.removeAnswerListener(answerListener);
            nostr.removeConnectListener(connectListener);
        }
        directory.closed(this);
    }

    /** Closes the port of the router, which players may still use after {@link #close()}. */
    void releasePort() {
        if (mapping != null) {
            synchronized (mapping) {
                released = true;
                mapping.close();
            }
        }
    }
}
