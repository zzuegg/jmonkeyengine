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

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Uses several relays as if they were one. An event is reported once, however
 * many of them have it, and only if its signature is right.
 */
final class Nostr implements NostrRelay.Listener {

    private static final Logger logger = Logger.getLogger(Nostr.class.getName());
    private static final int REMEMBERED_EVENTS = 4096;
    private static final int MAX_UNCHECKED = 512;

    /** Hears what becomes of published events. */
    interface AnswerListener {
        void answered(NostrRelay relay, String eventId, boolean accepted, String message);

        /** A relay is gone for now. When it returns, it may have forgotten everything. */
        void disconnected(NostrRelay relay);
    }

    private static final class Subscription {
        final LongFunction<Map<String, Object>> filter;
        final Predicate<NostrEvent> check;
        final Consumer<NostrEvent> handler;
        final Set<String> seen = Collections.newSetFromMap(new LinkedHashMap<String, Boolean>() {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > REMEMBERED_EVENTS;
            }
        });

        Subscription(LongFunction<Map<String, Object>> filter, Predicate<NostrEvent> check,
                Consumer<NostrEvent> handler) {
            this.filter = filter;
            this.check = check;
            this.handler = handler;
        }
    }

    private final List<NostrRelay> relays = new ArrayList<>();
    private final Map<String, Subscription> subscriptions = new ConcurrentHashMap<>();
    private final List<Runnable> connectListeners = new CopyOnWriteArrayList<>();
    private final List<AnswerListener> answerListeners = new CopyOnWriteArrayList<>();
    /** Checking a signature takes some milliseconds. If too many come, some are dropped. */
    private final ThreadPoolExecutor checker = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(MAX_UNCHECKED), task -> {
                Thread thread = new Thread(task, "Nostr events");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.DiscardPolicy());

    Nostr(List<URI> uris, int firstPause) {
        checker.allowCoreThreadTimeOut(true);
        for (URI uri : uris) {
            relays.add(new NostrRelay(uri, this, firstPause));
        }
        for (NostrRelay relay : relays) {
            relay.start();
        }
    }

    /** Returns the time in seconds since 1970, by the clock of the relays if they tell it. */
    long time() {
        List<Long> offsets = new ArrayList<>();
        for (NostrRelay relay : relays) {
            Long offset = relay.getServerTimeOffset();
            if (offset != null) {
                offsets.add(offset);
            }
        }
        Collections.sort(offsets);
        // the clocks of players can be wrong by hours
        long offset = offsets.isEmpty() ? 0 : offsets.get(offsets.size() / 2);
        return (System.currentTimeMillis() + offset) / 1000;
    }

    boolean isConnected() {
        for (NostrRelay relay : relays) {
            if (relay.isConnected()) {
                return true;
            }
        }
        return false;
    }

    /** Returns true if every relay was tried and none works. */
    boolean isUnreachable() {
        for (NostrRelay relay : relays) {
            if (!relay.hasFailed()) {
                return false;
            }
        }
        return true;
    }

    /** Returns why relays failed last. */
    String getFailure() {
        List<String> result = new ArrayList<>();
        for (NostrRelay relay : relays) {
            if (!relay.getFailure().isEmpty()) {
                result.add(relay.getFailure());
            }
        }
        return String.join(", ", result);
    }

    /** Adds something to do each time a relay was connected. */
    void addConnectListener(Runnable listener) {
        connectListeners.add(listener);
    }

    void removeConnectListener(Runnable listener) {
        connectListeners.remove(listener);
    }

    void addAnswerListener(AnswerListener listener) {
        answerListeners.add(listener);
    }

    void removeAnswerListener(AnswerListener listener) {
        answerListeners.remove(listener);
    }

    /**
     * Asks for events.
     *
     * @param id the name of the subscription
     * @param filter creates the filter from the current time
     * @param check a quick look at events before their signature is checked
     * @param handler receives the genuine ones, each once
     */
    void subscribe(String id, LongFunction<Map<String, Object>> filter, Predicate<NostrEvent> check,
            Consumer<NostrEvent> handler) {
        subscriptions.put(id, new Subscription(filter, check, handler));
        Map<String, Object> current = filter.apply(time());
        for (NostrRelay relay : relays) {
            relay.subscribe(id, current);
        }
    }

    void unsubscribe(String id) {
        subscriptions.remove(id);
        for (NostrRelay relay : relays) {
            relay.unsubscribe(id);
        }
    }

    /** To be called again and again, as relays may refuse something only for a while. */
    void retryRefused() {
        for (NostrRelay relay : relays) {
            relay.retryRefused();
        }
    }

    /** Returns why a relay doesn't send events for a subscription, or null if there is one that does. */
    String getRefusal(String id) {
        String result = null;
        for (NostrRelay relay : relays) {
            if (relay.isConnected()) {
                result = relay.getRefusal(id);
                if (result == null) {
                    return null;
                }
            }
        }
        return result;
    }

    void publish(NostrEvent event) {
        for (NostrRelay relay : relays) {
            relay.publish(event);
        }
    }

    @Override
    public void connected(NostrRelay relay) {
        subscriptions.forEach((id, subscription) -> {
            relay.subscribe(id, subscription.filter.apply(time()));
            if (!subscriptions.containsKey(id)) {
                // it has ended in this moment
                relay.unsubscribe(id);
            }
        });
        for (Runnable listener : connectListeners) {
            listener.run();
        }
    }

    @Override
    public void disconnected(NostrRelay relay) {
        for (AnswerListener listener : answerListeners) {
            listener.disconnected(relay);
        }
    }

    @Override
    public void retry(NostrRelay relay, Set<String> ids) {
        for (String id : ids) {
            Subscription subscription = subscriptions.get(id);
            if (subscription != null) {
                relay.subscribeAgain(id, subscription.filter.apply(time()));
            }
        }
    }

    @Override
    public void eventReceived(String id, NostrEvent event) {
        Subscription subscription = subscriptions.get(id);
        if (subscription == null || !subscription.check.test(event)) {
            return;
        }
        synchronized (subscription.seen) {
            if (subscription.seen.contains(event.id)) {
                return;
            }
        }
        checker.execute(() -> {
            synchronized (subscription.seen) {
                if (subscription.seen.contains(event.id)) {
                    return;
                }
            }
            if (!event.isValid()) {
                return;
            }
            synchronized (subscription.seen) {
                subscription.seen.add(event.id);
            }
            try {
                subscription.handler.accept(event);
            } catch (RuntimeException e) {
                logger.log(Level.FINE, "Ignored an event: {0}", e.toString());
            }
        });
    }

    @Override
    public void answered(NostrRelay relay, String eventId, boolean accepted, String message) {
        if (!accepted) {
            logger.log(Level.FINE, "{0} refused an event: {1}", new Object[]{relay, message});
        }
        for (AnswerListener listener : answerListeners) {
            listener.answered(relay, eventId, accepted, message);
        }
    }

    void close() {
        for (NostrRelay relay : relays) {
            relay.close();
        }
        checker.shutdown();
    }
}
