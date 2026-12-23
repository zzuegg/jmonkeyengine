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
package com.jme3.network.sync;

import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests objects and their prediction with a faked network.
 */
public class SyncTest {

    private static final SyncSchema THING = new SyncSchema("thing");
    private static final VectorField POSITION = THING.vector("position", 0.01f);
    private static final AngleField HEADING = THING.angle("heading", 12);
    private static final IntegerField SCORE = THING.integer("score");
    private static final VectorField VELOCITY = THING.vector("velocity", 0.001f).ownerOnly();

    private static final SyncSchema INPUT = new SyncSchema("input");
    private static final NumberField THROTTLE = INPUT.number("throttle", 1 / 127f);
    private static final FlagField JUMP = INPUT.flag("jump");

    private final VirtualGame game = new VirtualGame(new SyncProtocol(120, 4).add(THING).setInput(INPUT));

    private static float x(SyncValues values) {
        return POSITION.get(values, null).x;
    }

    private static void moveTo(HostedObject object, float x) {
        POSITION.set(object.getValues(), new Vector3f(x, 0, 0));
    }

    /** The state every client must show for each object and tick. */
    private Map<Long, SyncValues> record() {
        Map<Long, SyncValues> states = new HashMap<>();
        java.util.function.IntConsumer inner = game.step;
        game.step = tick -> {
            inner.accept(tick);
            for (HostedObject object : game.server.getObjects()) {
                SyncValues copy = new SyncValues(THING);
                copy.set(object.getValues());
                states.put((long) object.getId() << 32 | tick, copy);
            }
        };
        return states;
    }

    private static void check(VirtualGame.Player player, Map<Long, SyncValues> states) {
        for (RemoteObject object : player.sync.getObjects()) {
            SyncValues expected = states.get((long) object.getId() << 32 | object.latestTick());
            SyncValues actual = object.getLatestValues(null);
            assertTrue(POSITION.get(expected, null).distance(POSITION.get(actual, null)) < 0.01f);
            assertEquals(SCORE.get(expected), SCORE.get(actual));
            assertEquals(HEADING.get(expected), HEADING.get(actual), 0.001f);
            Vector3f velocity = object.isOwned() ? VELOCITY.get(expected, null) : Vector3f.ZERO;
            assertTrue(velocity.distance(VELOCITY.get(actual, null)) < 0.001f);
        }
    }

    @Test
    public void testStatesSurviveABadNetwork() {
        List<HostedObject> objects = new ArrayList<>();
        Set<HostedObject> resting = new HashSet<>();
        boolean[] calm = {false};
        game.step = tick -> {
            if (calm[0]) {
                return;
            }
            if (game.random.nextInt(20) == 0 && objects.size() < 60) {
                objects.add(game.server.create(THING));
            }
            if (game.random.nextInt(25) == 0 && !objects.isEmpty()) {
                objects.remove(game.random.nextInt(objects.size())).remove();
            }
            for (HostedObject object : objects) {
                if (game.random.nextInt(100) == 0 && !resting.remove(object)) {
                    resting.add(object);
                }
                if (game.random.nextInt(400) == 0) {
                    object.setOwner(object.getOwner() != null ? null
                            : game.players.get(game.random.nextInt(3)).connection);
                }
                if (!resting.contains(object)) {
                    SyncValues v = object.getValues();
                    Vector3f velocity = new Vector3f(game.random.nextFloat(), game.random.nextFloat(), 0);
                    VELOCITY.set(v, velocity);
                    POSITION.set(v, POSITION.get(v, null).add(velocity));
                    HEADING.set(v, HEADING.get(v) + 0.3f);
                    SCORE.set(v, game.random.nextInt(5));
                }
            }
        };
        Map<Long, SyncValues> states = record();
        for (int i = 0; i < 3; i++) {
            VirtualGame.Player player = game.join(60);
            player.link(0.02 + 0.05 * i, 0.03, 0.1 * (i + 1));
            player.frame = () -> check(player, states);
        }
        for (int i = 0; i < 6; i++) {
            game.run(20);
            // more packets in one direction than can be remembered
            VirtualGame.Player player = game.players.get(i % 3);
            (i < 3 ? player.up : player.down).cut = true;
            game.run(5);
            player.up.cut = false;
            player.down.cut = false;
        }
        calm[0] = true;
        game.run(4);
        for (VirtualGame.Player player : game.players) {
            assertEquals(objects.size(), player.sync.getObjects().size());
            for (HostedObject object : objects) {
                RemoteObject remote = player.sync.getObject(object.getId());
                assertEquals(object.getOwner() == player.connection, remote.isOwned());
                assertTrue(POSITION.get(object.getValues(), null)
                        .distance(POSITION.get(remote.getValues(), null)) < 0.01f);
            }
            assertEquals(player.added.size() - player.removed.size(), objects.size());
            assertEquals(player.added.size(), new HashSet<>(player.added).size());
        }
    }

    @Test
    public void testRestingObjectsCostNothing() {
        for (int i = 0; i < 200; i++) {
            moveTo(game.server.create(THING), i);
        }
        VirtualGame.Player player = game.join(60);
        player.link(0.03, 0, 0);
        game.run(2);
        assertEquals(200, player.sync.getObjects().size());
        player.down.maxPacket = 0;
        game.run(2);
        assertTrue(player.down.maxPacket <= 11, "bytes: " + player.down.maxPacket);
    }

    @Test
    public void testMovementIsSmooth() {
        HostedObject object = game.server.create(THING);
        int start = game.tick + 600;
        // rests, goes with 12 units per second, stops
        game.step = tick -> moveTo(object, Math.max(0, Math.min(tick - start, 1200)) * 0.1f);
        VirtualGame.Player player = game.join(144);
        player.link(0.04, 0.02, 0.03);
        float[] last = {0};
        double[] worst = new double[3];
        player.frame = () -> {
            if (player.sync.getObjects().isEmpty()) {
                return;
            }
            float x = x(player.sync.getObjects().get(0).getValues());
            double expected = Math.max(0, Math.min(player.sync.getViewTick() - start, 1200)) * 0.1;
            worst[0] = Math.max(worst[0], Math.abs(x - expected));
            worst[1] = Math.max(worst[1], x - last[0]);
            worst[2] = Math.min(worst[2], x - last[0]);
            last[0] = x;
        };
        game.run(20);
        assertEquals(120, last[0], 0.01f);
        assertTrue(worst[0] < 0.25, "off by " + worst[0]);
        // 0.083 per frame, and at most 10% faster to catch up
        assertTrue(worst[1] < 0.12, "jump by " + worst[1]);
        assertTrue(worst[2] > -0.011, "back by " + worst[2]);
        assertTrue(player.sync.getViewDelay() < 0.12, "delay " + player.sync.getViewDelay());
    }

    @Test
    public void testDelayAdaptsToTheNetwork() {
        HostedObject object = game.server.create(THING);
        game.step = tick -> moveTo(object, tick);
        VirtualGame.Player good = game.join(60);
        good.link(0.02, 0, 0);
        VirtualGame.Player bad = game.join(60);
        bad.link(0.02, 0.1, 0.1);
        game.run(10);
        double delay = game.tick - good.sync.getViewTick();
        // 20 ms on the way, 33 ms between updates, up to a frame and a step
        assertTrue(delay / 120 < 0.075, "delay " + delay / 120);
        assertTrue(bad.sync.getViewTick() < good.sync.getViewTick() - 8);
        bad.link(0.02, 0, 0);
        game.run(10);
        assertEquals(good.sync.getViewTick(), bad.sync.getViewTick(), 3);
    }

    @Test
    public void testTeleportDoesNotGlide() {
        HostedObject object = game.server.create(THING);
        VirtualGame.Player player = game.join(250);
        player.link(0.03, 0.02, 0.2);
        Set<Float> seen = new HashSet<>();
        player.frame = () -> {
            for (RemoteObject remote : player.sync.getObjects()) {
                seen.add((float) Math.rint(x(remote.getValues())));
            }
        };
        for (int i = 1; i <= 20; i++) {
            game.run(0.5);
            moveTo(object, i * 100);
            object.teleported();
        }
        game.run(1);
        assertEquals(21, seen.size(), seen.toString());
    }

    @Test
    public void testLimitedTraffic() {
        List<HostedObject> objects = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            objects.add(game.server.create(THING));
        }
        game.server.setLimits(500, 2);
        HostedObject secret = objects.get(0);
        HostedObject urgent = objects.get(1);
        game.server.setFilter((object, client) -> object == secret ? 0 : object == urgent ? 10 : 1);
        game.step = tick -> {
            for (HostedObject object : objects) {
                moveTo(object, tick);
            }
        };
        VirtualGame.Player player = game.join(60);
        player.link(0.03, 0.01, 0.02);
        game.run(5);
        assertTrue(player.down.maxPacket <= 500);
        assertEquals(399, player.sync.getObjects().size());
        assertNull(player.sync.getObject(secret.getId()));
        int oldest = Integer.MAX_VALUE;
        for (RemoteObject object : player.sync.getObjects()) {
            oldest = Math.min(oldest, object.latestTick());
        }
        assertTrue(game.tick - oldest < 120, "oldest " + (game.tick - oldest));
        assertTrue(game.tick - player.sync.getObject(urgent.getId()).latestTick() < 24);

        // the client loses what it must not have anymore, and gets it back
        game.server.setFilter((object, client) -> object == urgent ? 0 : 1);
        game.run(1);
        assertNull(player.sync.getObject(urgent.getId()));
        game.server.setFilter(null);
        game.run(1);
        assertNotNull(player.sync.getObject(urgent.getId()));
        assertEquals(400, player.sync.getObjects().size());
    }

    @Test
    public void testRareUpdatesStaySmooth() {
        List<HostedObject> objects = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            objects.add(game.server.create(THING));
        }
        // each one gets about 3 updates per second
        game.server.setLimits(300, 1);
        game.step = tick -> {
            for (HostedObject object : objects) {
                moveTo(object, tick * 0.1f);
            }
        };
        VirtualGame.Player player = game.join(60);
        game.run(5);
        RemoteObject object = player.sync.getObjects().get(7);
        float[] last = {x(object.getValues())};
        float first = last[0];
        float[] worst = {0, 0};
        player.frame = () -> {
            float x = x(object.getValues());
            worst[0] = Math.max(worst[0], x - last[0]);
            worst[1] = Math.min(worst[1], x - last[0]);
            last[0] = x;
        };
        game.run(5);
        assertEquals(60, last[0] - first, 6);
        // 0.2 per frame would be perfect
        assertTrue(worst[0] < 0.75, "jump by " + worst[0]);
        assertTrue(worst[1] > -0.05, "back by " + worst[1]);
    }

    @Test
    public void testStoppingAfterALostUpdateDoesNotOvershoot() {
        HostedObject object = game.server.create(THING);
        int[] stop = {0};
        game.step = tick -> moveTo(object, Math.min(tick, stop[0]) * 0.1f);
        VirtualGame.Player player = game.join(144);
        for (int i = 0; i < 50; i++) {
            stop[0] = game.tick + 100 + i;
            // the first one after the stop doesn't arrive
            game.run(100 / 120.0);
            player.down.cut = true;
            game.run(i / 1200.0);
            player.down.cut = false;
            game.run(1);
            assertEquals(stop[0] * 0.1f, x(player.sync.getObjects().get(0).getValues()), 0.01f);
        }
    }

    @Test
    public void testManyPacketsAndALongWay() {
        VirtualGame fast = new VirtualGame(new SyncProtocol(60, 1).add(THING));
        fast.server.setLimits(200, 16);
        List<HostedObject> objects = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            objects.add(fast.server.create(THING));
            moveTo(objects.get(i), i);
        }
        VirtualGame.Player player = fast.join(60);
        player.link(0.15, 0.01, 0.01);
        fast.run(5);
        assertEquals(1000, player.sync.getObjects().size());
        player.down.maxPacket = 0;
        fast.run(1);
        assertTrue(player.down.maxPacket <= 13, "still sends " + player.down.maxPacket);

        // removing many doesn't stop the others
        fast.step = tick -> moveTo(objects.get(999), tick);
        for (int i = 0; i < 900; i++) {
            objects.get(i).remove();
        }
        for (int i = 0; i < 20; i++) {
            fast.run(0.05);
            int latest = player.sync.getObject(1000).latestTick();
            assertTrue(i < 8 || fast.tick - latest < 20, "behind by " + (fast.tick - latest));
        }
        fast.run(1);
        assertEquals(100, player.sync.getObjects().size());
    }

    @Test
    public void testCopyingValuesKeepsATeleport() {
        SyncValues values = new SyncValues(THING);
        HostedObject object = game.server.create(THING);
        object.teleported();
        object.getValues().set(values);
        object.getValues().reset();
        assertEquals(1, object.getValues().cut);
    }

    @Test
    public void testTicksFromZero() {
        game.tick = -3;
        HostedObject object = game.server.create(THING);
        VirtualGame.Player player = game.join(60);
        player.frame = () -> assertTrue(Math.abs(player.sync.getViewTick() - game.tick) < 30,
                game.tick + ": " + player.sync.getViewTick());
        game.run(1);
        assertNotNull(player.sync.getObject(object.getId()));
    }

    @Test
    public void testObjectComesBackDuringASlowFrame() {
        HostedObject object = game.server.create(THING);
        VirtualGame.Player player = game.join(60);
        Map<Integer, RemoteObject> byId = new HashMap<>();
        player.sync.addListener(new SyncListener() {
            @Override
            public void objectAdded(RemoteObject added) {
                assertNull(byId.put(added.getId(), added));
            }

            @Override
            public void objectRemoved(RemoteObject removed) {
                assertSame(removed, byId.remove(removed.getId()));
            }
        });
        for (int i = 0; i < 20; i++) {
            game.run(0.5);
            game.server.setFilter((o, client) -> 0);
            game.run(0.05 + 0.005 * i);
            game.server.setFilter(null);
            player.nextFrame += 0.6;
            game.run(1);
            assertSame(player.sync.getObject(object.getId()), byId.get(object.getId()));
        }
        assertTrue(player.added.size() > 5, "came back " + player.added.size());
    }

    // ---- prediction

    /** Accelerates, brakes by friction, and can be pushed. */
    private static final class Body {
        final Vector3f position = new Vector3f();
        final Vector3f velocity = new Vector3f();

        void step(SyncValues input) {
            velocity.x += THROTTLE.get(input) * 0.25f;
            if (JUMP.get(input) && position.y == 0) {
                velocity.y = 6;
            }
            velocity.y -= 0.1f;
            velocity.multLocal(0.99f, 1, 0.99f);
            position.scaleAdd(1 / 120f, velocity, position);
            if (position.y <= 0) {
                position.y = 0;
                velocity.y = 0;
            }
        }

        void save(SyncValues values) {
            POSITION.set(values, position);
            VELOCITY.set(values, velocity);
        }
    }

    private static final class Driver implements PredictedSimulation {
        final Body body = new Body();
        float throttle;
        boolean jump;
        int replays;

        @Override
        public void readInput(SyncValues input) {
            THROTTLE.set(input, throttle);
            JUMP.set(input, jump);
        }

        @Override
        public void load(SyncValues state) {
            POSITION.get(state, body.position);
            VELOCITY.get(state, body.velocity);
        }

        @Override
        public void save(SyncValues state) {
            body.save(state);
        }

        @Override
        public void step(SyncValues input, int tick, boolean replay) {
            body.step(input);
            if (replay) {
                replays++;
            }
        }
    }

    private final Body serverBody = new Body();
    private int realInputs;
    private int inputs;
    private double serverViewError;

    private HostedObject drive(VirtualGame.Player player, Driver driver) {
        HostedObject kart = game.server.create(THING);
        kart.setOwner(player.connection);
        SyncValues input = new SyncValues(INPUT);
        java.util.function.IntConsumer others = game.step;
        game.step = tick -> {
            others.accept(tick);
            inputs++;
            if (game.server.getInput(player.connection, tick, input)) {
                realInputs++;
            }
            serverBody.step(input);
            serverBody.save(kart.getValues());
        };
        player.sync.addListener(new SyncListener() {
            @Override
            public void objectAdded(RemoteObject object) {
                if (object.isOwned()) {
                    player.sync.predict(object, driver);
                }
            }

            @Override
            public void objectRemoved(RemoteObject object) {
            }
        });
        return kart;
    }

    @Test
    public void testPredictionIsRightAndAhead() {
        VirtualGame.Player player = game.join(60);
        player.link(0.05, 0.02, 0.03);
        Driver driver = new Driver();
        drive(player, driver);
        game.run(3);
        inputs = 0;
        realInputs = 0;
        int before = player.sync.getPrediction().getCorrections();
        player.frame = () -> {
            if (game.random.nextInt(20) == 0) {
                driver.throttle = game.random.nextFloat() * 2 - 1;
                driver.jump = game.random.nextInt(4) == 0;
            }
        };
        game.run(60);
        int corrections = player.sync.getPrediction().getCorrections() - before;
        assertTrue(realInputs > inputs * 0.98, realInputs + " of " + inputs + " inputs in time");
        assertTrue(corrections < 60, corrections + " corrections in 1800 updates");
        double ahead = (player.sync.getPrediction().getTick() - game.tick) / 120.0;
        assertTrue(ahead > 0.05 && ahead < 0.14, "ahead by " + ahead);
    }

    @Test
    public void testCorrectionIsSmooth() {
        VirtualGame.Player player = game.join(120);
        player.link(0.05, 0, 0);
        Driver driver = new Driver();
        drive(player, driver);
        driver.throttle = 0.5f;
        game.run(5);
        int before = player.sync.getPrediction().getCorrections();
        assertTrue(before <= 5, "corrections: " + before);

        float[] last = {Float.NaN};
        float[] worst = {0};
        player.frame = () -> {
            float x = x(player.sync.getPrediction().getValues());
            if (!Float.isNaN(last[0])) {
                worst[0] = Math.max(worst[0], Math.abs(x - last[0]));
            }
            last[0] = x;
        };
        // something the client can't know
        serverBody.position.x += 2;
        serverBody.velocity.x += 3;
        game.run(2);
        assertEquals(before + 1, player.sync.getPrediction().getCorrections());
        assertTrue(player.sync.getPrediction().getLastCorrection() > 2);
        assertTrue(worst[0] < 0.4, "jump by " + worst[0]);
        assertTrue(driver.replays > 10);
        // the client is ahead, so compare with the server a little later
        float x = driver.body.position.x;
        int ahead = player.sync.getPrediction().getTick() - game.tick;
        assertEquals(serverBody.position.x + serverBody.velocity.x * ahead / 120f, x, 0.15f);
    }

    @Test
    public void testServerChangesAFieldThatIsNotSimulated() {
        VirtualGame.Player player = game.join(60);
        player.link(0.05, 0, 0);
        Driver driver = new Driver();
        HostedObject kart = drive(player, driver);
        game.run(3);
        int before = player.sync.getPrediction().getCorrections();
        SCORE.set(kart.getValues(), 5);
        game.run(1);
        player.frame = () -> assertEquals(5, SCORE.get(player.sync.getPrediction().getValues()));
        game.run(1);
        assertEquals(before + 1, player.sync.getPrediction().getCorrections());
    }

    @Test
    public void testStartingAgain() {
        VirtualGame.Player player = game.join(60);
        player.link(0.1, 0.02, 0.05);
        drive(player, new Driver());
        game.server.create(THING);
        for (int i = 1; i < 10; i++) {
            game.run(2);
            assertEquals(2, player.sync.getObjects().size());
            assertEquals(2 * i, player.added.size());
            assertEquals(2 * i - 2, player.removed.size());
            inputs = 0;
            realInputs = 0;
            game.run(1);
            assertTrue(realInputs > inputs * 0.9, realInputs + " of " + inputs);
            player.start();
        }
    }

    @Test
    public void testPredictionSurvivesAnOutage() {
        VirtualGame.Player player = game.join(60);
        player.link(0.05, 0.01, 0);
        Driver driver = new Driver();
        drive(player, driver);
        driver.throttle = 1;
        game.run(3);
        player.up.cut = true;
        player.down.cut = true;
        game.run(6);
        player.up.cut = false;
        player.down.cut = false;
        game.run(3);
        inputs = 0;
        realInputs = 0;
        int before = player.sync.getPrediction().getCorrections();
        game.run(3);
        assertEquals(inputs, realInputs, 4);
        assertTrue(player.sync.getPrediction().getCorrections() - before <= 1);
        assertFalse(player.added.size() > 1);
    }

    /** Mostly even frames, but some take several times as long, and a few much longer. */
    private java.util.function.DoubleSupplier unevenFrames(double normal, double worst) {
        return () -> {
            int dice = game.random.nextInt(200);
            return dice == 0 ? worst * (0.5 + game.random.nextDouble() / 2)
                    : dice < 15 ? normal * (2 + game.random.nextInt(3))
                    : normal * (0.7 + 0.6 * game.random.nextDouble());
        };
    }

    /** What the players of a race notice. */
    private static final class Experience {
        double worstError;
        double worstOwnJump;
        int frames;
        int badFrames;
        double realInputs;
        int corrections;
        double lastView = Double.NaN;
        double lastOwn = Double.NaN;
        double lastTime;
    }

    private Experience play(double hostWorst, double clientWorst, double delay, double jitter, double loss,
            boolean outages) {
        HostedObject other = game.server.create(THING);
        java.util.function.IntToDoubleFunction path = tick -> 8 * Math.sin(tick / 90.0);
        game.step = tick -> moveTo(other, (float) path.applyAsDouble(tick));
        VirtualGame.Player player = game.join(60);
        player.link(delay, jitter, loss);
        player.up.duplicates = 0.02;
        player.down.duplicates = 0.02;
        Driver driver = new Driver();
        drive(player, driver);
        game.run(4);

        if (hostWorst > 0) {
            game.serverFrames = unevenFrames(1 / 60.0, hostWorst);
        }
        if (clientWorst > 0) {
            player.frameTimes = unevenFrames(1 / 60.0, clientWorst);
        }
        Experience result = new Experience();
        player.frame = () -> {
            if (game.random.nextInt(40) == 0) {
                driver.throttle = game.random.nextFloat() * 2 - 1;
            }
            RemoteObject remote = player.sync.getObject(other.getId());
            double view = player.sync.getViewTick();
            double x = x(remote.getValues());
            double own = x(player.sync.getPrediction().getValues());
            double low = Math.floor(view);
            double right = path.applyAsDouble((int) low)
                    + (path.applyAsDouble((int) low + 1) - path.applyAsDouble((int) low)) * (view - low);
            double error = Math.abs(x - right);
            result.frames++;
            result.worstError = Math.max(result.worstError, error);
            if (error > 0.3) {
                result.badFrames++;
            }
            if (!Double.isNaN(result.lastView)) {
                assertTrue(view >= result.lastView - 60 && Double.isFinite(own));
                double seconds = game.time - result.lastTime;
                // what is more than the movement of about 20 units per second
                result.worstOwnJump = Math.max(result.worstOwnJump,
                        Math.abs(own - result.lastOwn) - 22 * seconds);
            }
            result.lastTime = game.time;
            result.lastView = view;
            result.lastOwn = own;
        };
        inputs = 0;
        realInputs = 0;
        int before = player.sync.getPrediction().getCorrections();
        for (int i = 0; i < 12; i++) {
            game.run(5);
            if (outages) {
                player.up.cut = true;
                player.down.cut = true;
                game.run(0.4);
                player.up.cut = false;
                player.down.cut = false;
            }
        }
        result.realInputs = realInputs / (double) inputs;
        result.corrections = player.sync.getPrediction().getCorrections() - before;
        // whatever happened, it must recover completely
        game.serverFrames = null;
        player.frameTimes = () -> 1 / 60.0;
        player.link(delay, 0, 0);
        game.run(8);
        inputs = 0;
        realInputs = 0;
        result.lastView = Double.NaN;
        double worst = result.worstError;
        result.worstError = 0;
        game.run(3);
        assertTrue(realInputs > inputs * 0.99, "after it: " + realInputs + " of " + inputs);
        assertTrue(result.worstError < 0.1, "after it: " + result.worstError);
        result.worstError = worst;
        return result;
    }

    @Test
    public void testBadNetwork() {
        Experience result = play(0, 0, 0.06, 0.03, 0.05, false);
        assertTrue(result.realInputs > 0.99, "inputs " + result.realInputs);
        assertTrue(result.worstError < 0.1, "error " + result.worstError);
        assertTrue(result.corrections < 5, "corrections " + result.corrections);
    }

    /** The clock of the shown moment must not depend on how long frames are. */
    @Test
    public void testSlowUnevenFrames() {
        HostedObject other = game.server.create(THING);
        java.util.function.IntToDoubleFunction path = tick -> 0.2 * tick + 3 * Math.sin(tick / 60.0);
        game.step = tick -> moveTo(other, (float) path.applyAsDouble(tick));
        game.serverFrames = () -> (0.5 + game.random.nextDouble()) / 30;
        for (int i = 0; i < 2; i++) {
            VirtualGame.Player player = game.join(60);
            player.link(0.12 * i, 0.05 * i, 0.1 * i);
            player.frameTimes = () -> game.random.nextInt(100) == 0 ? 0.4 + 0.4 * game.random.nextDouble()
                    : (0.5 + game.random.nextDouble()) / 25;
            game.run(4);
            int[] frames = new int[3];
            player.frame = () -> {
                RemoteObject remote = player.sync.getObject(other.getId());
                double view = player.sync.getViewTick();
                int low = (int) Math.floor(view);
                double right = path.applyAsDouble(low)
                        + (path.applyAsDouble(low + 1) - path.applyAsDouble(low)) * (view - low);
                frames[0]++;
                if (Math.abs(x(remote.getValues()) - right) > 0.1) {
                    frames[1]++;
                }
                if (view > remote.latestTick()) {
                    frames[2]++;
                }
            };
            game.run(60);
            assertTrue(frames[1] < frames[0] * 0.01, frames[1] + " of " + frames[0] + " wrong");
            assertTrue(frames[2] < frames[0] * 0.04, frames[2] + " of " + frames[0] + " guessed");
        }
    }

    /** A host that loads something stands still for seconds, and doesn't catch up. */
    @Test
    public void testHostStandsStill() {
        VirtualGame.Player player = game.join(60);
        player.link(0.03, 0.01, 0.01);
        Driver driver = new Driver();
        drive(player, driver);
        java.util.function.IntConsumer inner = game.step;
        game.step = tick -> {
            inner.accept(tick);
            driver.throttle = (float) Math.sin(tick * 0.05);
        };
        double[] stall = {0};
        game.serverFrames = () -> {
            double frame = 1 / 60.0 + stall[0];
            stall[0] = 0;
            return frame;
        };
        game.run(5);
        double usual = player.sync.getPrediction().getTick() - game.tick;
        for (double length : new double[]{0.3, 0.6, 1.2, 1.9, 2.5, 5, 0.5}) {
            int[] most = {0};
            player.frame = () -> most[0] = Math.max(most[0], player.sync.getPrediction().getTick() - game.tick);
            int corrections = player.sync.getPrediction().getCorrections();
            stall[0] = length;
            game.run(length + 3);
            // what the player did meanwhile still counts
            assertTrue(player.sync.getPrediction().getCorrections() - corrections <= 1, "after " + length + " s");
            assertTrue(most[0] < usual + 130, length + " s: " + most[0] + " ticks ahead");
            inputs = 0;
            realInputs = 0;
            int before = player.sync.getPrediction().getCorrections();
            game.run(2);
            double ahead = player.sync.getPrediction().getTick() - game.tick;
            assertEquals(usual, ahead, 8, "after " + length + " s");
            assertTrue(realInputs > inputs * 0.99, "after " + length + " s: " + realInputs + " of " + inputs);
            assertTrue(player.sync.getPrediction().getCorrections() - before <= 1);
        }
    }

    /** Packets that are only held up for a while look like a standstill at first. */
    @Test
    public void testNetworkStandsStill() {
        for (boolean slow : new boolean[]{false, true}) {
            VirtualGame game = new VirtualGame(new SyncProtocol(120, slow ? 90 : 4).add(THING).setInput(INPUT));
            HostedObject other = game.server.create(THING);
            VirtualGame.Player player = game.join(60);
            HostedObject own = game.server.create(THING);
            own.setOwner(player.connection);
            Driver driver = new Driver();
            game.step = tick -> moveTo(other, tick);
            player.link(0.03, 0, 0);
            game.run(2);
            RemoteObject kart = player.sync.getObject(own.getId());
            player.sync.predict(kart, driver);
            game.run(slow ? 12 : 4);
            double usualView = game.tick - player.sync.getViewTick();
            double usualLead = player.sync.getPrediction().getTick() - game.tick;
            for (double length : slow ? new double[]{0} : new double[]{0.25, 0.5, 0.9}) {
                // everything arrives at the end, spread over some frames
                double end = game.time + length;
                player.frame = () -> {
                    double left = end - game.time;
                    player.down.delay = Math.max(0.03, 0.03 + left + 0.05 * game.random.nextDouble());
                };
                game.run(length + 0.6);
                for (int i = 0; i < 300; i++) {
                    game.run(1 / 60.0);
                    double lead = player.sync.getPrediction().getTick() - game.tick;
                    assertEquals(usualLead, lead, 5, length + " s, frame " + i);
                }
                // it was careful for some seconds, but not longer
                assertEquals(usualView, game.tick - player.sync.getViewTick(), 6, "after " + length + " s");
            }
        }
    }

    @Test
    public void testDroppedFramesOnTheClient() {
        Experience result = play(0, 0.5, 0.06, 0.03, 0.05, false);
        // what the player does during a frozen picture can't arrive in time
        assertTrue(result.realInputs > 0.9, "inputs " + result.realInputs);
        assertTrue(result.worstError < 0.8, "error " + result.worstError);
        assertTrue(result.worstOwnJump < 0.5, "jump " + result.worstOwnJump);
        assertTrue(result.corrections < 15, "corrections " + result.corrections);
    }

    @Test
    public void testDroppedFramesOnTheHost() {
        Experience result = play(0.5, 0, 0.06, 0.03, 0.05, false);
        assertTrue(result.realInputs > 0.99, "inputs " + result.realInputs);
        assertTrue(result.badFrames < result.frames * 0.01, "bad frames " + result.badFrames);
        assertTrue(result.worstError < 0.5, "error " + result.worstError);
        assertTrue(result.worstOwnJump < 0.1, "jump " + result.worstOwnJump);
        assertTrue(result.corrections < 5, "corrections " + result.corrections);
    }

    @Test
    public void testDroppedFramesEverywhereOnABadNetwork() {
        Experience result = play(0.5, 0.5, 0.06, 0.03, 0.05, true);
        assertTrue(result.realInputs > 0.85, "inputs " + result.realInputs);
        assertTrue(result.badFrames < result.frames * 0.03, "bad frames " + result.badFrames);
        assertTrue(result.worstError < 1, "error " + result.worstError);
    }

    @Test
    public void testPredictionWithSlowFrames() {
        VirtualGame.Player player = game.join(15);
        player.link(0.15, 0.03, 0.02);
        Driver driver = new Driver();
        drive(player, driver);
        driver.throttle = 1;
        game.run(5);
        inputs = 0;
        realInputs = 0;
        game.run(10);
        assertTrue(realInputs > inputs * 0.97, realInputs + " of " + inputs + " inputs in time");
    }

    @Test
    public void testServerSeesWhatThePlayerSaw() {
        HostedObject target = game.server.create(THING);
        // a target that is hard to hit without going back in time
        game.step = tick -> moveTo(target, (float) (10 * Math.sin(tick / 60.0)));
        VirtualGame.Player player = game.join(60);
        player.link(0.05, 0.02, 0.02);
        Driver driver = new Driver();
        drive(player, driver);
        Map<Integer, Float> seen = new HashMap<>();
        player.frame = () -> {
            RemoteObject remote = player.sync.getObject(target.getId());
            if (remote != null && player.sync.getPrediction() != null) {
                seen.put(player.sync.getPrediction().getTick(), x(remote.getValues()));
            }
        };
        java.util.function.IntConsumer inner = game.step;
        int[] checks = {0, 0};
        game.step = tick -> {
            inner.accept(tick);
            Float x = seen.get(tick);
            if (x != null) {
                double view = game.server.getViewTick(player.connection, tick);
                double error = Math.abs(x(target.getValuesAt(view, null)) - x);
                serverViewError = Math.max(serverViewError, error);
                checks[error < 0.1 ? 0 : 1]++;
            }
        };
        game.run(3);
        checks[0] = 0;
        checks[1] = 0;
        game.run(20);
        assertTrue(checks[0] > 1000 && checks[1] < checks[0] * 0.03, checks[0] + " right, "
                + checks[1] + " wrong, worst " + serverViewError);
        // a cheater can't go back further than allowed
        game.server.setMaxRewind(0.02);
        assertEquals(game.tick - 2.4, game.server.getViewTick(player.connection, game.tick), 1e-9);
    }

    @Test
    public void testDifferentProtocolsAreFound() {
        VirtualGame.Player player = game.join(60);
        player.sync.setup(new SyncSetupMessage(new SyncProtocol(60, 2).add(THING).fingerprint(), (byte) 2));
        assertThrows(IllegalStateException.class, () -> player.sync.update(1));
    }

    @Test
    public void testGarbageIsIgnored() {
        HostedObject object = game.server.create(THING);
        VirtualGame.Player player = game.join(60);
        game.step = tick -> {
            moveTo(object, 5);
            byte[] data = new byte[game.random.nextInt(40)];
            game.random.nextBytes(data);
            game.server.receive(player.connection, data);
        };
        Driver driver = new Driver();
        drive(player, driver);
        game.run(20);
        // a client that sends nonsense may break its own view, but nothing else
        VirtualGame.Player honest = game.join(60);
        game.run(1);
        assertEquals(5, x(honest.sync.getObject(object.getId()).getValues()), 0.01f);
    }
}
