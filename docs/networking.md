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

`connectToServer` waits until the server answers, up to 10 seconds, and throws an `IOException` if it doesn't.
Call it on a
thread of its own, so that the game doesn't freeze.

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
the engine sends only the differences and moves the objects smoothly on the clients.

Both sides share the description:

```java
public class Karts {

    public static final SyncSchema KART = new SyncSchema("kart");
    public static final VectorField POSITION = KART.vector("position", 0.005f); // 5 mm
    public static final AngleField HEADING = KART.angle("heading", 12);         // 12 bits

    public static SyncProtocol createProtocol() {
        return new SyncProtocol(60, 3).add(KART); // 60 steps per second, an update after every 3
    }
}
```

The server creates the objects, and writes their new state after each step of the game:

<!-- import guide.karts.Karts; given: Server server, Vector3f position, float heading, int step -->
```java
SyncHostedService sync = new SyncHostedService(Karts.createProtocol());
server.getServices().addService(sync); // before server.start()
HostedObject kart = sync.create(Karts.KART);

// After each step. The number of the step grows by 1 every time.
Karts.POSITION.set(kart.getValues(), position);
Karts.HEADING.set(kart.getValues(), heading);
sync.update(step);
```

A client shows them. `RemoteObject` is the class in `com.jme3.network.sync`:

<!-- import guide.karts.Karts; import com.jme3.network.sync.RemoteObject; given: Client client, Spatial model -->
```java
SyncClientService sync = new SyncClientService(Karts.createProtocol());
client.getServices().addService(sync); // before client.start()
Map<RemoteObject, Spatial> spatials = new HashMap<>();
sync.addListener(new SyncListener() {
    @Override
    public void objectAdded(RemoteObject object) {
        Spatial spatial = model.clone();
        rootNode.attachChild(spatial);
        spatials.put(object, spatial);
    }

    @Override
    public void objectRemoved(RemoteObject object) {
        spatials.remove(object).removeFromParent();
    }
});

// In each frame
sync.update();
for (RemoteObject kart : sync.getObjects()) {
    Spatial spatial = spatials.get(kart);
    spatial.setLocalTranslation(Karts.POSITION.get(kart.getValues(), new Vector3f()));
    float heading = Karts.HEADING.get(kart.getValues());
    spatial.setLocalRotation(new Quaternion().fromAngleAxis(heading, Vector3f.UNIT_Y));
}
```

Call all methods of a service on one thread, usually the main thread.

This way, players see everything a little late, also their own kart. `SyncProtocol.setInput` and
`SyncClientService.predict` remove that delay for the object that a player controls.

[jme3-networking](../jme3-networking/README.md#keeping-objects-in-sync) explains them, and also
 fair shots, and limits for the traffic. `jme3test.network.TestObjectSync` is a small game to try.

## Test with a bad network

On your own computer, every network is perfect. Make it worse:

```java
TransportSettings settings = new TransportSettings();
settings.setSimulatedConditions(NetworkConditions.PERFECT.withLatency(80).withJitter(20).withLoss(0.05f));
Client client = UdpNetwork.connectToServer("My Game", 1, "localhost", 5110, settings);
```

The numbers are for one direction. Set them on one side only, or they count twice.

## Security

`UdpNetwork` always encrypts. Encryption alone doesn't prove that a client talks to your server. For a public
server, [give it an identity](../jme3-networking/README.md#security) and ship its public key with the game.

## Limits

* Tested with simulated bad networks, but never over a real internet connection, and not on Android.
* There is no search for games in the local network, no lobby, and no help for players who host behind a home
  router. The port has to be reachable.
* Unlike `Network`, `UdpNetwork` can't talk to games that use the older version.
