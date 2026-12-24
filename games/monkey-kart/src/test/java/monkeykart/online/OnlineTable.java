package monkeykart.online;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.network.Client;
import com.jme3.network.transport.NetworkConditions;
import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.UdpNetwork;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import monkeykart.race.Kart;
import monkeykart.race.KartInput;
import monkeykart.race.Race;
import monkeykart.track.Track;
import monkeykart.track.TrackLoader;
import monkeykart.track.TrackPosition;
import monkeykart.view.Driver;

/** A host and guests around one table: they talk over a real network with simulated trouble, and drive on their own. */
final class OnlineTable implements AutoCloseable {

    /** A computer with its own pictures. */
    final class Seat {
        final OnlineGame game;
        /** How long each picture takes. */
        DoubleSupplier frames = () -> 1.0 / 60;
        /** What to look at after each picture. */
        Runnable afterFrame = () -> { };
        /** Whether the player only looks on, and the kart stays where it is. */
        boolean isIdle;
        double nextFrame;
        private double lastFrame;
        private final Vector3f point = new Vector3f();

        Seat(OnlineGame game) {
            this.game = game;
            nextFrame = now();
            lastFrame = nextFrame;
        }

        private void frame(double now) {
            if (game.race() != null) {
                game.ready();
                if (!isIdle) {
                    drive(game.race(), game.kart(), game.controls());
                }
            }
            game.update((float) (now - lastFrame));
            lastFrame = now;
            nextFrame = now + frames.getAsDouble();
            afterFrame.run();
        }

        /** Follows the middle of the road, more or less. */
        private void drive(Race race, Kart kart, KartInput controls) {
            Track track = race.track();
            TrackPosition place = kart.place;
            float look = 8f + 0.4f * Math.max(0f, kart.speed());
            track.point(place.distance + look, (kart.index % 4 - 1.5f) * 1.5f, point);
            float wanted = FastMath.atan2(point.x - kart.position.x, point.z - kart.position.z);
            float error = FastMath.normalize(kart.yaw - wanted, -FastMath.PI, FastMath.PI);
            controls.steer = FastMath.clamp(error * 3f, -1f, 1f);
            controls.throttle = 1f;
            controls.brake = Math.abs(error) > 0.6f && kart.speed() > 15f ? 1f : 0f;
            controls.useItem |= kart.item != null && kart.itemRoll <= 0f;
            controls.useAbility |= kart.lantern >= 1f && kart.abilityTime <= 0f && kart.controllable();
        }
    }

    final AssetManager assets = new DesktopAssetManager();
    final RaceHost host;
    final List<Seat> seats = new ArrayList<>();
    private final int port;

    OnlineTable(String track) throws Exception {
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        try (DatagramSocket socket = new DatagramSocket()) {
            port = socket.getLocalPort();
        }
        RaceHost.prepareNetwork();
        host = new RaceHost(UdpNetwork.createServer(OnlineGame.GAME, OnlineGame.VERSION,
                new InetSocketAddress(InetAddress.getLoopbackAddress(), port), new TransportSettings()),
                assets, "Host", Driver.JAIME, track);
        seats.add(new Seat(host));
    }

    static double now() {
        return System.nanoTime() * 1e-9;
    }

    Seat join(String name, Driver driver, NetworkConditions conditions) throws Exception {
        TransportSettings settings = new TransportSettings();
        settings.setSimulatedConditions(conditions);
        RaceGuest.prepareNetwork();
        Seat seat = new Seat(new RaceGuest(UdpNetwork.connectToServer(OnlineGame.GAME, OnlineGame.VERSION,
                "127.0.0.1", port, settings), assets, name, driver));
        seats.add(seat);
        return seat;
    }

    /** @return somebody who is connected but does not play along */
    Client connect() throws Exception {
        RaceGuest.prepareNetwork();
        Client client = UdpNetwork.connectToServer(OnlineGame.GAME, OnlineGame.VERSION, "127.0.0.1", port,
                new TransportSettings());
        client.start();
        while (!client.isConnected()) {
            Thread.sleep(5);
        }
        return client;
    }

    /** Lets everybody play until something is true. @return whether it came true in time */
    boolean play(double seconds, BooleanSupplier until) throws InterruptedException {
        double end = now() + seconds;
        while (now() < end) {
            Seat next = seats.get(0);
            for (Seat seat : seats) {
                if (seat.nextFrame < next.nextFrame) {
                    next = seat;
                }
            }
            double wait = next.nextFrame - now();
            if (wait > 0.0005) {
                Thread.sleep((long) (wait * 1000), (int) (wait * 1e9 % 1e6));
            }
            next.frame(now());
            if (until.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }

    void play(double seconds) throws InterruptedException {
        play(seconds, () -> false);
    }

    @Override
    public void close() {
        for (Seat seat : seats) {
            seat.game.close();
        }
    }
}
