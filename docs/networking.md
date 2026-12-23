# Networking

`Network`, messages and services work as before. New are `UdpNetwork`, a better connection, and
`com.jme3.network.sync`, which keeps moving objects in sync. You can use one without the other.

## Connect

Replace `Network` with `UdpNetwork` on both sides. Everything goes through one encrypted UDP port:

```java
Server server = UdpNetwork.createServer("My Game", 1, 5110, new TransportSettings());
server.addMessageListener((connection, message) -> System.out.println("Got " + message));
server.start();
```

```java
Client client = UdpNetwork.connectToServer("My Game", 1, "example.org", 5110, new TransportSettings());
client.addClientStateListener(new ClientStateListener() {
    @Override
    public void clientConnected(Client client) {
        System.out.println("Connected");
    }

    @Override
    public void clientDisconnected(Client client, DisconnectInfo info) {
        System.out.println("Disconnected");
    }
});
client.start();
```

Listeners are called on network threads. Use `enqueue` of your application to change the scene.

A lost packet only delays the messages of its own channel, and a player who vanished is noticed after 10
seconds.

## Send

A message is a class that both sides register, in the same order and before they connect:

```java
@Serializable
public class ChatMessage extends AbstractMessage {

    private String text;

    public ChatMessage() { // for the network
    }

    public ChatMessage(String text) {
        this.text = text;
    }

    public String getText() {
        return text;
    }

    public static void register() {
        Serializer.registerClass(ChatMessage.class);
    }
}
```

Messages are reliable unless you call `setReliable(false)`. Use that for values that are soon out of date.

## Keep objects in sync

For positions of players, vehicles and balls, don't send messages yourself. Describe what an object has, and
the engine sends the differences, moves objects smoothly on the clients, and hides the delay for the player's
own object:

<!-- import com.jme3.network.sync.RemoteObject; -->
```java
public class Karts {

    static final SyncSchema KART = new SyncSchema("kart");
    static final VectorField POSITION = KART.vector("position", 0.005f); // 5 mm
    static final AngleField HEADING = KART.angle("heading", 12);         // 12 bits

    // Both sides need the same: 60 steps per second, an update after every 3
    static SyncProtocol protocol() {
        return new SyncProtocol(60, 3).add(KART);
    }

    // Server, before server.start()
    static HostedObject createKart(Server server) {
        SyncHostedService sync = new SyncHostedService(protocol());
        server.getServices().addService(sync);
        return sync.create(KART);
    }

    // Server, after each step of the game
    static void moveKart(SyncHostedService sync, HostedObject kart, Vector3f position, int step) {
        POSITION.set(kart.getValues(), position);
        sync.update(step);
    }

    // Client, in each frame
    static void showKarts(SyncClientService sync, Spatial spatial) {
        sync.update();
        for (RemoteObject kart : sync.getObjects()) {
            spatial.setLocalTranslation(POSITION.get(kart.getValues(), new Vector3f()));
        }
    }
}
```

[jme3-networking](../jme3-networking/README.md#keeping-objects-in-sync) explains the rest: player input,
prediction, fair shots, and limits for the traffic. `jme3test.network.TestObjectSync` is a small game to try.

## Test with a bad network

On your own computer, every network is perfect. Make it worse:

```java
TransportSettings settings = new TransportSettings();
settings.setSimulatedConditions(NetworkConditions.PERFECT.withLatency(80).withJitter(20).withLoss(0.05f));
```

## Security

`UdpNetwork` always encrypts. Encryption alone doesn't prove that a client talks to your server. For a public
server, [give it an identity](../jme3-networking/README.md#security) and ship its public key with the game.

## Limits

* Tested with simulated bad networks, but never over a real internet connection, and not on Android.
* There is no search for games in the local network, no lobby, and no help for players who host behind a home
  router. The port has to be reachable.
* Unlike `Network`, `UdpNetwork` can't talk to games that use the older version.
