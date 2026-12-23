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
package jme3test.network;

import com.jme3.app.SimpleApplication;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.network.Client;
import com.jme3.network.HostedConnection;
import com.jme3.network.Server;
import com.jme3.network.serializing.Serializer;
import com.jme3.network.sync.AngleField;
import com.jme3.network.sync.ClientPrediction;
import com.jme3.network.sync.FlagField;
import com.jme3.network.sync.HostedObject;
import com.jme3.network.sync.IntegerField;
import com.jme3.network.sync.NumberField;
import com.jme3.network.sync.PredictedSimulation;
import com.jme3.network.sync.RemoteObject;
import com.jme3.network.sync.SyncClientService;
import com.jme3.network.sync.SyncHostedService;
import com.jme3.network.sync.SyncListener;
import com.jme3.network.sync.SyncProtocol;
import com.jme3.network.sync.SyncSchema;
import com.jme3.network.sync.SyncValues;
import com.jme3.network.sync.VectorField;
import com.jme3.network.transport.NetworkConditions;
import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.TransportStats;
import com.jme3.network.transport.UdpNetwork;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.debug.Grid;
import com.jme3.scene.debug.WireBox;
import com.jme3.scene.shape.Box;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Drives a car in a multiplayer game with a simulated bad network. The server
 * and the client run in the same window, but only talk over the network.
 *
 * <p>The solid cars are what the client shows. The green one belongs to the
 * player and is predicted, the blue ones are shown a little in the past. The
 * red outlines are where the cars are on the server at the same moment.
 *
 * <p>Drive with the arrow keys and shoot forward with the space bar. A car that
 * was hit jumps. Even though it is somewhere else on the server already, aim
 * right at what you see. Keys 1 to 5 change the network.
 */
public class TestObjectSync extends SimpleApplication {

    private static final int PORT = 5120;
    private static final int TICKS_PER_SECOND = 120;
    private static final float STEP = 1f / TICKS_PER_SECOND;

    private static final SyncSchema CAR = new SyncSchema("car");
    private static final VectorField POSITION = CAR.vector("position", 0.005f);
    private static final AngleField HEADING = CAR.angle("heading", 14);
    private static final IntegerField HITS = CAR.integer("hits");
    private static final NumberField SPEED = CAR.number("speed", 0.005f).ownerOnly();

    private static final SyncSchema INPUT = new SyncSchema("input");
    private static final NumberField THROTTLE = INPUT.number("throttle", 1 / 127f);
    private static final NumberField STEER = INPUT.number("steer", 1 / 127f);
    private static final FlagField SHOOT = INPUT.flag("shoot");

    private static final NetworkConditions[] NETWORKS = {NetworkConditions.PERFECT,
        NetworkConditions.BROADBAND, NetworkConditions.WIFI, NetworkConditions.MOBILE,
        NetworkConditions.TERRIBLE};
    private static final String[] NETWORK_NAMES = {"perfect", "broadband", "wifi", "mobile", "terrible"};

    /** How a car drives. The server and the client use the same code. */
    private static final class Car {
        final Vector3f position = new Vector3f();
        float heading;
        float speed;

        void step(float throttle, float steer) {
            speed += (throttle * 14 - speed * 1.2f) * STEP;
            heading += steer * STEP * speed * 0.3f;
            position.x += FastMath.sin(heading) * speed * STEP;
            position.z += FastMath.cos(heading) * speed * STEP;
        }

        void save(SyncValues values) {
            POSITION.set(values, position);
            HEADING.set(values, heading);
            SPEED.set(values, speed);
        }

        void load(SyncValues values) {
            POSITION.get(values, position);
            heading = HEADING.get(values);
            speed = SPEED.get(values);
        }
    }

    // the server
    private Server server;
    private SyncHostedService serverSync;
    private final List<HostedObject> serverCars = new ArrayList<>();
    private final SyncValues serverInput = new SyncValues(INPUT);
    private int tick;
    private float untilTick;
    private boolean wasShooting;

    // the client
    private Client client;
    private SyncClientService clientSync;
    private final Vector3f position = new Vector3f();
    private final Quaternion rotation = new Quaternion();
    private final Node outlines = new Node("outlines");
    private int network = 3;
    private boolean left;
    private boolean right;
    private boolean forward;
    private boolean backward;
    private boolean shoot;

    public static void main(String[] args) {
        TestObjectSync app = new TestObjectSync();
        app.setPauseOnLostFocus(false);
        app.start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setEnabled(false);
        setDisplayStatView(false);
        viewPort.setBackgroundColor(new ColorRGBA(0.12f, 0.14f, 0.18f, 1));
        DirectionalLight sun = new DirectionalLight(new Vector3f(-0.4f, -1, 0.5f).normalizeLocal());
        rootNode.addLight(sun);
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        Geometry floor = new Geometry("floor", new Grid(101, 101, 2));
        floor.setMaterial(color(new ColorRGBA(0.25f, 0.28f, 0.33f, 1)));
        floor.setLocalTranslation(-100, 0, -100);
        rootNode.attachChild(floor);
        rootNode.attachChild(outlines);

        String[] keys = {"Left", "Right", "Forward", "Backward", "Shoot"};
        int[] codes = {KeyInput.KEY_LEFT, KeyInput.KEY_RIGHT, KeyInput.KEY_UP, KeyInput.KEY_DOWN,
            KeyInput.KEY_SPACE};
        for (int i = 0; i < keys.length; i++) {
            inputManager.addMapping(keys[i], new KeyTrigger(codes[i]));
        }
        inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
            switch (name) {
                case "Left":
                    left = pressed;
                    break;
                case "Right":
                    right = pressed;
                    break;
                case "Forward":
                    forward = pressed;
                    break;
                case "Backward":
                    backward = pressed;
                    break;
                default:
                    shoot = pressed;
            }
        }, keys);
        for (int i = 0; i < NETWORKS.length; i++) {
            int index = i;
            inputManager.addMapping("network" + i, new KeyTrigger(KeyInput.KEY_1 + i));
            inputManager.addListener((ActionListener) (name, pressed, tpf) -> {
                if (pressed) {
                    setNetwork(index);
                }
            }, "network" + i);
        }

        try {
            startServer();
            startClient();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private Material color(ColorRGBA color) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color);
        return material;
    }

    /**
     * Connects again with another network.
     *
     * @param index the number of the network, from 0 (perfect) to 4 (terrible)
     */
    void setNetwork(int index) {
        network = index;
        client.close();
        for (RemoteObject car : clientSync.getObjects()) {
            ((Geometry) car.getGameObject()).removeFromParent();
        }
        try {
            startClient();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Drives the car.
     *
     * @param throttle from -1 to 1
     * @param steer from -1 (right) to 1 (left)
     * @param shoot true to shoot
     */
    void setControls(int throttle, int steer, boolean shoot) {
        forward = throttle > 0;
        backward = throttle < 0;
        left = steer > 0;
        right = steer < 0;
        this.shoot = shoot;
    }

    @Override
    public void simpleUpdate(float tpf) {
        untilTick += Math.min(tpf, 0.25f);
        while (untilTick >= STEP) {
            untilTick -= STEP;
            updateServer(++tick);
        }
        updateClient();
    }

    @Override
    public void destroy() {
        if (client != null && client.isStarted()) {
            client.close();
        }
        if (server != null && server.isRunning()) {
            server.close();
        }
        super.destroy();
    }

    // Both sides create the protocol with the same code.
    private static SyncProtocol createProtocol() {
        return new SyncProtocol(TICKS_PER_SECOND, 4).add(CAR).setInput(INPUT);
    }

    // ---- the server

    private void startServer() throws IOException {
        Serializer.initialize();
        server = UdpNetwork.createServer("sync", 1, PORT, new TransportSettings());
        serverSync = new SyncHostedService(createProtocol());
        server.getServices().addService(serverSync);
        server.start();
        for (int i = 0; i < 6; i++) {
            Car car = new Car();
            car.position.set(-10 + 4 * i, 0, 14 + 3 * i);
            car.heading = i;
            addServerCar(car);
        }
    }

    private HostedObject addServerCar(Car car) {
        HostedObject object = serverSync.create(CAR, car);
        car.save(object.getValues());
        serverCars.add(object);
        return object;
    }

    private void updateServer(int tick) {
        // each connected player gets a car
        for (HostedConnection player : server.getConnections()) {
            if (player.getAttribute("car") == null) {
                HostedObject object = addServerCar(new Car());
                object.setOwner(player);
                player.setAttribute("car", object);
            }
        }
        for (HostedObject object : new ArrayList<>(serverCars)) {
            Car car = (Car) object.getGameObject();
            HostedConnection player = object.getOwner();
            if (player == null) {
                car.step(1, FastMath.sin(tick * 0.004f + object.getId()));
            } else if (server.getConnection(player.getId()) == null) {
                object.remove();
                serverCars.remove(object);
                continue;
            } else {
                serverSync.getInput(player, tick, serverInput);
                car.step(THROTTLE.get(serverInput), STEER.get(serverInput));
                if (SHOOT.get(serverInput) && !wasShooting) {
                    shoot(player, car, tick);
                }
                wasShooting = SHOOT.get(serverInput);
            }
            car.save(object.getValues());
        }
        serverSync.update(tick);
    }

    /** Hits what the player saw in front of the car when shooting. */
    private void shoot(HostedConnection player, Car car, int tick) {
        double seen = serverSync.getViewTick(player, tick);
        Vector3f direction = new Vector3f(FastMath.sin(car.heading), 0, FastMath.cos(car.heading));
        for (HostedObject target : serverCars) {
            if (target.getOwner() == player) {
                continue;
            }
            Vector3f offset = POSITION.get(target.getValuesAt(seen, null), null).subtractLocal(car.position);
            float ahead = offset.dot(direction);
            if (ahead > 0 && offset.subtractLocal(direction.mult(ahead)).length() < 1) {
                HITS.set(target.getValues(), HITS.get(target.getValues()) + 1);
            }
        }
    }

    // ---- the client

    private void startClient() throws IOException {
        TransportSettings settings = new TransportSettings();
        settings.setSimulatedConditions(NETWORKS[network]);
        client = UdpNetwork.connectToServer("sync", 1, "localhost", PORT, settings);
        SyncClientService sync = new SyncClientService(createProtocol());
        clientSync = sync;
        client.getServices().addService(sync);
        sync.addListener(new SyncListener() {
            @Override
            public void objectAdded(RemoteObject object) {
                Geometry car = new Geometry("car", new Box(0.5f, 0.35f, 0.9f));
                Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
                material.setBoolean("UseMaterialColors", true);
                ColorRGBA color = object.isOwned() ? new ColorRGBA(0.2f, 0.8f, 0.3f, 1)
                        : new ColorRGBA(0.25f, 0.5f, 1, 1);
                material.setColor("Diffuse", color);
                material.setColor("Ambient", color);
                car.setMaterial(material);
                rootNode.attachChild(car);
                object.setGameObject(car);
                car.setUserData("hits", HITS.get(object.getValues()));
                if (object.isOwned()) {
                    sync.predict(object, new PlayerCar());
                }
            }

            @Override
            public void objectRemoved(RemoteObject object) {
                ((Geometry) object.getGameObject()).removeFromParent();
            }
        });
        client.start();
    }

    /** Tells the client how to simulate the player's own car. */
    private final class PlayerCar implements PredictedSimulation {
        private final Car car = new Car();

        @Override
        public void readInput(SyncValues input) {
            THROTTLE.set(input, (forward ? 1 : 0) - (backward ? 1 : 0));
            STEER.set(input, (left ? 1 : 0) - (right ? 1 : 0));
            SHOOT.set(input, shoot);
        }

        @Override
        public void load(SyncValues state) {
            car.load(state);
        }

        @Override
        public void save(SyncValues state) {
            car.save(state);
        }

        @Override
        public void step(SyncValues input, int tick, boolean replay) {
            car.step(THROTTLE.get(input), STEER.get(input));
        }
    }

    private void updateClient() {
        clientSync.update();
        ClientPrediction prediction = clientSync.getPrediction();
        for (RemoteObject object : clientSync.getObjects()) {
            boolean predicted = prediction != null && prediction.getObject() == object;
            SyncValues values = predicted ? prediction.getValues() : object.getValues();
            Geometry car = (Geometry) object.getGameObject();
            POSITION.get(values, position);
            rotation.fromAngleAxis(HEADING.get(values), Vector3f.UNIT_Y);
            // jumps after a hit
            float jump = car.getUserData("jump") == null ? 0 : car.<Float>getUserData("jump");
            if (HITS.get(values) != car.<Integer>getUserData("hits")) {
                car.setUserData("hits", HITS.get(values));
                jump = 1;
            }
            jump = Math.max(0, jump - timer.getTimePerFrame() * 2);
            car.setUserData("jump", jump);
            car.setLocalTranslation(position.x, 0.35f + 6 * jump * (1 - jump), position.z);
            car.setLocalRotation(rotation);
            if (predicted) {
                cam.setLocation(position.add(0, 9, -13));
                cam.lookAt(position.add(0, 0, 3), Vector3f.UNIT_Y);
            }
        }
        showServer();
        showNumbers(prediction);
    }

    private void showServer() {
        while (outlines.getQuantity() < serverCars.size()) {
            Geometry outline = new Geometry("outline", new WireBox(0.52f, 0.37f, 0.92f));
            outline.setMaterial(color(ColorRGBA.Red));
            outlines.attachChild(outline);
        }
        while (outlines.getQuantity() > serverCars.size()) {
            outlines.detachChildAt(0);
        }
        for (int i = 0; i < serverCars.size(); i++) {
            Car car = (Car) serverCars.get(i).getGameObject();
            outlines.getChild(i).setLocalTranslation(car.position.x, 0.35f, car.position.z);
            outlines.getChild(i).setLocalRotation(rotation.fromAngleAxis(car.heading, Vector3f.UNIT_Y));
        }
    }

    private void showNumbers(ClientPrediction prediction) {
        TransportStats stats = UdpNetwork.getStats(client);
        StringBuilder text = new StringBuilder();
        text.append("Network (1-5): ").append(NETWORK_NAMES[network]);
        if (stats != null) {
            text.append(String.format(", round trip %.0f ms, %.0f%% lost", stats.getRoundTripTime(),
                    clientSync.getLoss() * 100));
        }
        text.append(String.format("%nBlue cars: %.0f ms behind the server",
                (tick - clientSync.getViewTick()) * 1000 * STEP));
        if (prediction != null) {
            text.append(String.format("%nGreen car: %.0f ms ahead of the server, corrections: %d",
                    (prediction.getTick() - tick) * 1000f * STEP, prediction.getCorrections()));
        }
        text.append(String.format("%nRed outlines: the server right now"));
        fpsText.setText(text);
        fpsText.setLocalTranslation(10, settings.getHeight() - 10, 0);
    }
}
