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
import com.jme3.network.transport.UdpClientSocket;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lets players host games, find those of others, and join them, without a
 * server for it. Works in the local network and, with the help of Nostr
 * relays, on the internet.
 *
 * <pre>
 * GameDirectory directory = new GameDirectory(new DirectorySettings("My Game", 1)
 *         .addRelay("wss://relay.example.com").addStunServer("stun.example.com:3478"));
 *
 * // the player who hosts, with a running server of UdpNetwork
 * HostedGame hosted = directory.host(server, new GameInfo("Fun race", 1, 8), Visibility.PUBLIC);
 *
 * // the others
 * directory.startSearch();
 * List&lt;GameListing&gt; games = directory.getGames();   // as often as needed
 * JoinAttempt attempt = directory.join(games.get(0));
 * Client client = attempt.getClient();
 * </pre>
 *
 * <p>Players connect directly, and the relays don't see what they play. If the
 * routers of both players are strict, there is no direct way and joining fails.
 *
 * <p>All methods can be called by any thread, and none waits for the network.
 */
public final class GameDirectory implements AutoCloseable {

    private static final Logger logger = Logger.getLogger(GameDirectory.class.getName());

    /** Data of applications, NIP-78. Each host has one event, which replaces the last one. */
    static final int LISTING = 30078;
    /** Our encrypted messages about joining. Relays pass them on, but don't keep them. */
    static final int SIGNAL = 25178;
    /** What a host answers in the local network. Never sent to a relay. */
    static final int LOCAL_ANSWER = 25179;
    /** NIP-09. */
    static final int DELETION = 5;

    private static final int MAX_GAMES = 500;
    private static final int MAX_LISTING = 1 << 14;
    private static final long LOCAL_INTERVAL = 1500;
    private static final long LOCAL_LIFETIME = 5000;
    private static final long SEARCH_TIME = 12_000;
    private static final long STUN_TIME = 4000;
    private static final long ANSWER_TIME = 12_000;
    private static final long OFFER_INTERVAL = 2000;
    private static final int RECONNECT_PAUSE = 1000;
    private static final int MAX_LOCAL_ADDRESSES = 4;
    private static final int CHECK_SECONDS = 5;

    /** A game that was seen, on the internet or nearby or both. */
    private static final class Found {
        GameListing listing;
        long eventTime = Long.MIN_VALUE;
        GameListing local;
        /** From where it answered, and when. */
        final Map<InetSocketAddress, Long> localSeen = new LinkedHashMap<>();
    }

    private static final class Threads implements ThreadFactory {
        @Override
        public Thread newThread(Runnable task) {
            Thread thread = new Thread(task, "Game directory");
            thread.setDaemon(true);
            return thread;
        }
    }

    private final DirectorySettings settings;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(new Threads());
    private final ExecutorService slowTasks = Executors.newCachedThreadPool(new Threads());
    private final Map<String, Found> found = new LinkedHashMap<>();
    /** The games of this directory, which it doesn't list itself. */
    private final Set<String> ownIds = ConcurrentHashMap.newKeySet();
    private final Set<HostedGame> hosted = new CopyOnWriteArraySet<>();
    /** Closed games whose players may still use the port of the router. */
    private final Set<HostedGame> leaving = new CopyOnWriteArraySet<>();
    private Nostr nostr;
    private LocalNetwork localSearch;
    private ScheduledFuture<?> searchTask;
    /** Who needs the search. It ends with the last one. */
    private final Set<Object> searchers = new HashSet<>();
    private String searchId;
    private volatile String searchNonce;
    private final AtomicInteger subscriptionCount = new AtomicInteger();
    /** Genuine answers from the local network, because checking them takes a while. */
    private final Set<String> checked = Collections.newSetFromMap(new LinkedHashMap<String, Boolean>() {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > MAX_GAMES;
        }
    });
    private boolean closed;

    /**
     * Creates a directory. It doesn't use the network until it is needed.
     *
     * @param settings the settings, which are copied
     */
    public GameDirectory(DirectorySettings settings) {
        this.settings = settings.copy();
        executor.scheduleWithFixedDelay(() -> {
            try {
                checkServers();
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "Could not check the servers", e);
            }
        }, CHECK_SECONDS, CHECK_SECONDS, TimeUnit.SECONDS);
    }

    private synchronized Nostr getNostr() {
        requireOpen();
        if (nostr == null && !settings.getRelays().isEmpty()) {
            nostr = new Nostr(settings.getRelays(), RECONNECT_PAUSE);
        }
        return nostr;
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("The directory is closed");
        }
    }

    void runSlowly(Runnable task) {
        try {
            slowTasks.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "A task failed", e);
                }
            });
        } catch (RejectedExecutionException e) {
            logger.log(Level.FINE, "The directory is closed already");
        }
    }

    // ---- hosting

    /**
     * Lets others find and join a game. If players shouldn't join anymore, close
     * the returned object.
     *
     * @param server a running server of
     * {@link com.jme3.network.transport.UdpNetwork}, with the same name and
     * version as in the settings
     * @param info the description
     * @param visibility who can find it. Ask the player before using
     * {@link Visibility#PUBLIC}.
     * @return the hosted game
     */
    public HostedGame host(Server server, GameInfo info, Visibility visibility) {
        return host(server, info, visibility, null);
    }

    synchronized HostedGame host(Server server, GameInfo info, Visibility visibility, QuickMatch.Mark mark) {
        requireOpen();
        for (HostedGame game : hosted) {
            if (game.getServer() == server) {
                throw new IllegalStateException("The server is already hosted. Close the hosted game first");
            }
        }
        if (!settings.getGameName().equals(server.getGameName()) || settings.getVersion() != server.getVersion()) {
            throw new IllegalArgumentException("The server has another name or version: "
                    + server.getGameName() + " " + server.getVersion());
        }
        HostedGame game = new HostedGame(this, settings, server, info, visibility, mark,
                visibility == Visibility.LOCAL ? null : getNostr(), executor);
        ownIds.add(game.getId());
        hosted.add(game);
        game.start();
        return game;
    }

    void closed(HostedGame game) {
        hosted.remove(game);
        leaving.add(game);
    }

    /** Ends what belongs to stopped servers, and keeps the router open for the others. */
    private synchronized void checkServers() {
        for (HostedGame game : hosted) {
            if (!game.getServer().isRunning()) {
                game.close();
            }
        }
        for (HostedGame game : leaving) {
            if (!game.getServer().isRunning() && leaving.remove(game) && !isPortUsed(game)) {
                runSlowly(game::releasePort);
            }
        }
        for (Set<HostedGame> games : Arrays.asList(hosted, leaving)) {
            for (HostedGame game : games) {
                if (game.needsMapping()) {
                    runSlowly(game::mapPort);
                }
            }
        }
        if (nostr != null) {
            nostr.retryRefused();
        }
        if (closed && leaving.isEmpty()) {
            executor.shutdown();
            slowTasks.shutdown();
        }
    }

    /** Returns whether a new server has the port of a stopped one. */
    private boolean isPortUsed(HostedGame stopped) {
        for (Set<HostedGame> games : Arrays.asList(hosted, leaving)) {
            for (HostedGame game : games) {
                if (game.sharesPort(stopped) && game.getServer().isRunning()) {
                    return true;
                }
            }
        }
        return false;
    }

    // ---- searching

    /**
     * Starts to look for public games and those in the local network.
     */
    public void startSearch() {
        startSearch(this);
    }

    synchronized void startSearch(Object searcher) {
        requireOpen();
        searchers.add(searcher);
        if (searchTask != null) {
            return;
        }
        Nostr internet = getNostr();
        if (internet != null) {
            searchId = "games-" + subscriptionCount.incrementAndGet();
            internet.subscribe(searchId, now -> listingFilter(settings.getTopic(), now),
                    event -> isListing(event, settings.getTopic(), internet.time()), this::addListing);
        }
        searchTask = executor.scheduleWithFixedDelay(this::searchLocally, 0, LOCAL_INTERVAL, TimeUnit.MILLISECONDS);
    }

    private static Map<String, Object> listingFilter(String topic, long now) {
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("kinds", Collections.singletonList(LISTING));
        filter.put("#t", Collections.singletonList(topic));
        filter.put("since", now - HostedGame.LIFETIME_SECONDS);
        filter.put("limit", MAX_GAMES);
        return filter;
    }

    private static boolean isListing(NostrEvent event, String topic, long now) {
        // One from the future would stay forever
        return event.kind == LISTING && topic.equals(event.getTag("t")) && event.content.length() <= MAX_LISTING
                && Math.abs(event.time - now) <= HostedGame.LIFETIME_SECONDS;
    }

    /** Ends the search. The games found so far are forgotten. A {@link QuickMatch} goes on. */
    public void stopSearch() {
        stopSearch(this);
    }

    synchronized void stopSearch(Object searcher) {
        searchers.remove(searcher);
        if (searchers.isEmpty()) {
            endSearch();
        }
    }

    private void endSearch() {
        if (searchTask == null) {
            return;
        }
        searchTask.cancel(false);
        searchTask = null;
        if (nostr != null) {
            nostr.unsubscribe(searchId);
        }
        if (localSearch != null) {
            localSearch.close();
            localSearch = null;
        }
        synchronized (found) {
            found.clear();
        }
    }

    private void addListing(NostrEvent event) {
        long now = nostr.time();
        Map<String, Object> map = Json.parseObject(event.content);
        // An empty one means that the game was closed
        GameListing listing = map.isEmpty() ? null
                : new GameListing(event.publicKey, GameInfo.parse(map), Collections.emptyList(), null,
                        QuickMatch.Mark.parse(map), event.time);
        synchronized (found) {
            Found entry = found.get(event.publicKey);
            if (entry == null) {
                removeOld(now);
                if (found.size() >= MAX_GAMES) {
                    return;
                }
                entry = new Found();
                found.put(event.publicKey, entry);
            }
            if (event.time > entry.eventTime) {
                entry.eventTime = event.time;
                entry.listing = listing;
            }
        }
    }

    private void searchLocally() {
        if (settings.getLocalPort() == 0) {
            return;
        }
        LocalNetwork search;
        synchronized (this) {
            if (searchTask == null || closed) {
                return;
            }
            if (localSearch == null) {
                try {
                    searchNonce = createNonce();
                    localSearch = LocalNetwork.search(this::addLocal);
                } catch (IOException e) {
                    logger.log(Level.FINE, "Can't search in the local network", e);
                    return;
                }
            }
            search = localSearch;
        }
        search.ask(localQuestion(null, searchNonce), settings.getLocalPort());
    }

    private static String createNonce() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return NostrEvent.toHex(bytes);
    }

    private Map<String, Object> localQuestion(String room, String nonce) {
        Map<String, Object> question = new LinkedHashMap<>();
        question.put("nonce", nonce);
        question.put("topic", settings.getTopic());
        if (room != null) {
            question.put("room", room);
        }
        return question;
    }

    private void addLocal(Map<String, Object> answer, InetSocketAddress source) {
        GameListing listing = readLocal(answer, source, null, searchNonce);
        synchronized (found) {
            Found entry = found.get(listing.getId());
            if (entry == null) {
                if (found.size() >= MAX_GAMES) {
                    return;
                }
                entry = new Found();
                found.put(listing.getId(), entry);
            }
            InetSocketAddress address = listing.addresses.get(0);
            if (entry.localSeen.size() < MAX_LOCAL_ADDRESSES || entry.localSeen.containsKey(address)) {
                entry.localSeen.put(address, System.nanoTime());
            }
            entry.local = new GameListing(listing.getId(), listing.getInfo(),
                    new ArrayList<>(entry.localSeen.keySet()), listing.serverKey, listing.mark, listing.time);
        }
    }

    /**
     * @param code the code of the game that is searched, or null
     * @param nonce the random text of the question
     * @throws IllegalArgumentException if it isn't a genuine answer
     */
    private GameListing readLocal(Map<String, Object> answer, InetSocketAddress source, GameCode code,
            String nonce) {
        NostrEvent event = NostrEvent.parse(answer);
        String topic = code == null ? settings.getTopic() : code.room;
        if (event.kind != LOCAL_ANSWER || !topic.equals(event.getTag("t"))) {
            throw new IllegalArgumentException("Not such a game");
        }
        boolean known;
        synchronized (checked) {
            known = checked.contains(event.id);
        }
        if (known ? !event.hasRightId() : !event.isValid()) {
            throw new IllegalArgumentException("A forged answer");
        }
        synchronized (checked) {
            checked.add(event.id);
        }
        Map<String, Object> content = Json.parseObject(
                code == null ? event.content : Nip44.decrypt(code.key, event.content));
        if (!nonce.equals(content.get("nonce"))) {
            throw new IllegalArgumentException("An old answer");
        }
        long port = Json.number(content.get("port"));
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Not a port: " + port);
        }
        Map<String, Object> info = Json.object(content.get("info"));
        return new GameListing(event.publicKey, GameInfo.parse(info),
                Collections.singletonList(new InetSocketAddress(source.getAddress(), (int) port)),
                Base64.getDecoder().decode(Json.string(content.get("key"))), QuickMatch.Mark.parse(info),
                event.time);
    }

    private void removeOld(long now) {
        long localNow = System.nanoTime();
        for (Iterator<Found> i = found.values().iterator(); i.hasNext();) {
            Found entry = i.next();
            entry.localSeen.values().removeIf(seen -> localNow - seen > LOCAL_LIFETIME * 1_000_000);
            if (entry.localSeen.isEmpty()) {
                entry.local = null;
            }
            boolean old = entry.eventTime < now - HostedGame.LIFETIME_SECONDS;
            if (old) {
                entry.listing = null;
            }
            // one that was closed is remembered, as an older event may still arrive
            if (old && entry.local == null) {
                i.remove();
            }
        }
    }

    /**
     * Returns the games that are open now, those in the local network first.
     * The texts in them come from other players.
     *
     * @return a new list
     */
    public List<GameListing> getGames() {
        Nostr internet;
        synchronized (this) {
            internet = nostr;
        }
        long now = internet == null ? System.currentTimeMillis() / 1000 : internet.time();
        List<GameListing> result = new ArrayList<>();
        List<GameListing> others = new ArrayList<>();
        synchronized (found) {
            removeOld(now);
            for (Map.Entry<String, Found> entry : found.entrySet()) {
                Found game = entry.getValue();
                if (ownIds.contains(entry.getKey())) {
                    continue;
                }
                if (game.local != null) {
                    result.add(game.local);
                } else if (game.listing != null) {
                    others.add(game.listing);
                }
            }
        }
        result.addAll(others);
        return result;
    }

    /**
     * Returns whether public games on the internet can be found right now.
     *
     * @return true if at least one relay is connected
     */
    public synchronized boolean isOnline() {
        return nostr != null && nostr.isConnected();
    }

    // ---- joining

    /**
     * Joins a game from the list.
     *
     * @param game the game
     * @return the attempt, which ends with a connected client or a reason
     */
    public JoinAttempt join(GameListing game) {
        return join(game, null, ANSWER_TIME);
    }

    /**
     * @param quick for a quick match, which is refused if the game isn't open for
     * one anymore. Asked before the connection is made, and returns false if it
     * must not be. Otherwise null.
     */
    JoinAttempt join(GameListing game, BooleanSupplier quick, long answerTime) {
        synchronized (this) {
            requireOpen();
        }
        return new JoinAttempt(() -> game.isLocal() ? joinLocally(game, quick)
                : joinOverInternet(game.getId(), null, quick, answerTime));
    }

    /**
     * Brings players together who don't want to choose. They all call this, and
     * whoever finds nobody hosts a public game that the others join. Tell
     * players before that strangers who play along learn their internet address.
     *
     * @param opener starts a server of
     * {@link com.jme3.network.transport.UdpNetwork} on a free port, with the
     * same name and version as in the settings. Called by
     * {@link QuickMatch#update()}, if at all. If the game can't be hosted then,
     * the server is closed.
     * @param info the description of the game, in case this player hosts
     * @return the search, which goes on while its {@code update} is called
     */
    public synchronized QuickMatch quickMatch(Supplier<Server> opener, GameInfo info) {
        requireOpen();
        return new QuickMatch(this, opener, info);
    }

    /**
     * Joins a private game, in the local network or on the internet.
     *
     * @param code the code the host has passed on. Spaces, dashes and lower
     * case don't matter.
     * @return the attempt, which ends with a connected client or a reason
     */
    public JoinAttempt join(String code) {
        synchronized (this) {
            requireOpen();
        }
        return new JoinAttempt(() -> {
            GameCode parsed = GameCode.parse(code, settings.getTopic());
            if (parsed == null) {
                throw new JoinException(JoinException.Reason.NOT_FOUND, "This can't be a code: " + code, null);
            }
            GameListing game = find(parsed);
            return game.isLocal() ? joinLocally(game, null) : joinOverInternet(game.getId(), parsed, null,
                    ANSWER_TIME);
        });
    }

    /** Looks for a private game everywhere. */
    private GameListing find(GameCode code) throws JoinException, InterruptedException {
        BlockingQueue<GameListing> results = new LinkedBlockingQueue<>();
        LocalNetwork local = null;
        Nostr internet = getNostr();
        String nonce = createNonce();
        String subscription = "code-" + subscriptionCount.incrementAndGet();
        try {
            if (settings.getLocalPort() != 0) {
                try {
                    local = LocalNetwork.search((answer, source) -> results.add(readLocal(answer, source, code, nonce)));
                } catch (IOException e) {
                    logger.log(Level.FINE, "Can't search in the local network", e);
                }
            }
            long[] newest = {Long.MIN_VALUE};
            Set<String> closedGames = ConcurrentHashMap.newKeySet();
            if (internet != null) {
                internet.subscribe(subscription, now -> listingFilter(code.room, now),
                        event -> isListing(event, code.room, internet.time()), event -> {
                            Map<String, Object> map = Json.parseObject(Nip44.decrypt(code.key, event.content));
                            if (map.isEmpty()) {
                                closedGames.add(event.publicKey);
                            } else if (event.time > newest[0]) {
                                newest[0] = event.time;
                                results.add(new GameListing(event.publicKey, GameInfo.parse(map),
                                        Collections.emptyList(), null, null, event.time));
                            }
                        });
            }
            long end = System.nanoTime() + SEARCH_TIME * 1_000_000;
            GameListing remote = null;
            while (System.nanoTime() - end < 0) {
                if (internet != null) {
                    internet.retryRefused();
                }
                if (local != null) {
                    local.ask(localQuestion(code.room, nonce), settings.getLocalPort());
                }
                GameListing result = results.poll(remote == null ? 1000 : 300, TimeUnit.MILLISECONDS);
                if (result != null && result.isLocal()) {
                    return collect(result, results);
                }
                if (result != null) {
                    // the same game may answer nearby a moment later
                    remote = result;
                } else if (remote != null && !closedGames.contains(remote.getId())) {
                    return remote;
                }
                if (internet == null || internet.isUnreachable()) {
                    // nobody nearby has answered the first questions either
                    if (System.nanoTime() - end > -SEARCH_TIME * 1_000_000 * 3 / 4) {
                        throw internet == null
                                ? new JoinException(JoinException.Reason.NOT_FOUND, "No nearby game has this code", null)
                                : offline();
                    }
                }
            }
            String refusal = internet == null ? null : internet.getRefusal(subscription);
            if (refusal != null) {
                throw refused(refusal);
            }
            throw new JoinException(JoinException.Reason.NOT_FOUND, "No open game has this code", null);
        } finally {
            if (local != null) {
                local.close();
            }
            if (internet != null) {
                internet.unsubscribe(subscription);
            }
        }
    }

    /** Waits a moment for more addresses of a nearby game. */
    private static GameListing collect(GameListing first, BlockingQueue<GameListing> results)
            throws InterruptedException {
        Set<InetSocketAddress> addresses = new LinkedHashSet<>(first.addresses);
        long end = System.nanoTime() + 150_000_000;
        while (addresses.size() < MAX_LOCAL_ADDRESSES && System.nanoTime() - end < 0) {
            GameListing next = results.poll(Math.max(0, end - System.nanoTime()), TimeUnit.NANOSECONDS);
            if (next != null && next.getId().equals(first.getId())) {
                addresses.addAll(next.addresses);
            }
        }
        return new GameListing(first.getId(), first.getInfo(), new ArrayList<>(addresses), first.serverKey, null, first.time);
    }

    private static JoinException refused(String reason) {
        return new JoinException(JoinException.Reason.OFFLINE, "The relays refuse to send events: " + reason, null);
    }

    private static JoinException offline() {
        return new JoinException(JoinException.Reason.OFFLINE, "No relay can be reached", null);
    }

    private static void checkStillWanted(BooleanSupplier quick) throws JoinException {
        if (quick != null && !quick.getAsBoolean()) {
            throw new JoinException(JoinException.Reason.BUSY, "Somebody else has come first", null);
        }
    }

    private Client joinLocally(GameListing game, BooleanSupplier quick) throws JoinException {
        checkStillWanted(quick);
        UdpClientSocket socket = null;
        boolean connected = false;
        try {
            socket = new UdpClientSocket(settings.getClientSettings());
            Client client = connect(socket, game.addresses, game.serverKey, null);
            connected = true;
            return client;
        } catch (IOException e) {
            throw new JoinException(JoinException.Reason.UNREACHABLE, "No socket: " + e.getMessage(), e);
        } catch (IllegalArgumentException e) {
            throw new JoinException(JoinException.Reason.NO_ANSWER, "The host sent a wrong answer", e);
        } finally {
            if (socket != null && !connected) {
                socket.close();
            }
        }
    }

    /** @param hint what makes a failure likely, or null */
    private Client connect(UdpClientSocket socket, Collection<InetSocketAddress> addresses, byte[] serverKey,
            String hint) throws JoinException {
        try {
            return socket.connect(settings.getGameName(), settings.getVersion(), addresses, serverKey);
        } catch (SocketTimeoutException e) {
            throw new JoinException(JoinException.Reason.UNREACHABLE,
                    hint == null ? "The host can't be reached" : hint, e);
        } catch (IOException e) {
            String message = String.valueOf(e.getMessage());
            throw new JoinException(message.endsWith("The server is full") ? JoinException.Reason.FULL
                    : message.endsWith("The server is busy") ? JoinException.Reason.BUSY : JoinException.Reason.REFUSED,
                    e.getMessage(), e);
        }
    }

    private Client joinOverInternet(String host, GameCode code, BooleanSupplier quick, long answerTime)
            throws JoinException, InterruptedException {
        Nostr internet = getNostr();
        NostrKey key = new NostrKey();
        byte[] conversation = key.conversationWith(host);
        String session = key.publicKeyHex.substring(0, 32);
        String subscription = "join-" + key.publicKeyHex.substring(0, 16);
        BlockingQueue<Map<String, Object>> answers = new LinkedBlockingQueue<>(16);
        UdpClientSocket socket = null;
        boolean connected = false;
        try {
            socket = new UdpClientSocket(settings.getClientSettings());
            PublicAddress address = new PublicAddress(socket.getSideChannel(), settings.getStunServers());
            internet.subscribe(subscription, now -> {
                Map<String, Object> filter = new LinkedHashMap<>();
                filter.put("kinds", Collections.singletonList(SIGNAL));
                filter.put("#p", Collections.singletonList(key.publicKeyHex));
                filter.put("since", now - 60);
                return filter;
            }, HostedGame.isSignalFor(key).and(event -> event.publicKey.equals(host)), event -> {
                Map<String, Object> answer = Json.parseObject(Nip44.decrypt(conversation, event.content));
                if (session.equals(answer.get("session"))) {
                    answers.offer(answer);
                }
            });

            runSlowly(address::resolve);
            waitForAddress(address);
            Map<String, Object> answer = askHost(internet, answers, address, key, host, conversation, session, code,
                    subscription, quick != null, answerTime);
            if (answer.get("refused") != null) {
                throw new JoinException("full".equals(answer.get("refused")) ? JoinException.Reason.FULL
                        : "busy".equals(answer.get("refused")) ? JoinException.Reason.BUSY
                        : JoinException.Reason.REFUSED, "The host refused: " + answer.get("refused"), null);
            }
            Set<InetSocketAddress> addresses = address.choose(Json.list(answer.get("addresses")), true);
            String hint = Boolean.TRUE.equals(answer.get("unpredictable")) ? "The router of the host is too strict"
                    : address.isUnpredictable() ? "The router of this player is too strict" : null;
            if (addresses.isEmpty()) {
                throw new JoinException(JoinException.Reason.UNREACHABLE, "The host doesn't know its address", null);
            }
            checkStillWanted(quick);
            Client client = connect(socket, addresses,
                    Base64.getDecoder().decode(Json.string(answer.get("key"))), hint);
            connected = true;
            return client;
        } catch (IOException e) {
            throw new JoinException(JoinException.Reason.UNREACHABLE, "No socket: " + e.getMessage(), e);
        } catch (IllegalArgumentException e) {
            throw new JoinException(JoinException.Reason.NO_ANSWER, "The host sent a wrong answer", e);
        } finally {
            internet.unsubscribe(subscription);
            if (socket != null && !connected) {
                socket.close();
            }
        }
    }

    private void waitForAddress(PublicAddress address) throws InterruptedException {
        if (settings.getStunServers().isEmpty()) {
            return;
        }
        for (int i = 0; i < STUN_TIME / 50; i++) {
            // A second answer tells more about the router, but isn't worth a long wait
            if (address.isKnown() && (address.isComplete() || i > 20)) {
                return;
            }
            if (i % 5 == 0) {
                address.ask();
            }
            Thread.sleep(50);
        }
    }

    private Map<String, Object> askHost(Nostr internet, BlockingQueue<Map<String, Object>> answers,
            PublicAddress address, NostrKey key, String host, byte[] conversation, String session, GameCode code,
            String subscription, boolean quick, long answerTime) throws JoinException, InterruptedException {
        long end = System.nanoTime() + answerTime * 1_000_000;
        while (System.nanoTime() - end < 0) {
            if (internet.isUnreachable()) {
                throw offline();
            }
            if (!internet.isConnected()) {
                Thread.sleep(50);
                continue;
            }
            internet.retryRefused();
            address.ask();
            Map<String, Object> offer = new LinkedHashMap<>();
            offer.put("session", session);
            offer.put("addresses", HostedGame.format(address.get()));
            if (quick) {
                offer.put("quick", true);
            }
            if (code != null) {
                offer.put("proof", code.proof(host, key.publicKeyHex));
            }
            internet.publish(NostrEvent.create(key, internet.time(), SIGNAL,
                    Collections.singletonList(Arrays.asList("p", host)),
                    Nip44.encrypt(conversation, Json.write(offer))));
            Map<String, Object> answer = answers.poll(OFFER_INTERVAL, TimeUnit.MILLISECONDS);
            if (answer != null) {
                return answer;
            }
        }
        String refusal = internet.getRefusal(subscription);
        if (refusal != null) {
            throw refused(refusal);
        }
        throw new JoinException(JoinException.Reason.NO_ANSWER, "The host doesn't answer", null);
    }

    /**
     * Closes all hosted games and ends all searches. Servers and clients are not
     * affected. If a server is still running, its port of the router is closed
     * some seconds after the server, so close the servers first if the program
     * ends.
     */
    @Override
    public void close() {
        Nostr internet;
        synchronized (this) {
            if (closed) {
                return;
            }
            searchers.clear();
            endSearch();
            closed = true;
            internet = nostr;
        }
        for (HostedGame game : hosted) {
            game.close();
        }
        if (internet != null) {
            internet.close();
        }
        checkServers();
        if (slowTasks.isShutdown()) {
            try {
                // The program may end right after this, and the router should close its port before
                slowTasks.awaitTermination(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
