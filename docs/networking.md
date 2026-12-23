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

## Find and join games

If players host games themselves, nobody should have to type an address. `GameDirectory` in
`com.jme3.network.discovery` lists open games, in the local network and on the internet, and joins them. It
needs no server of your own.

```java
GameDirectory directory = new GameDirectory(new DirectorySettings("My Game", 1)
        .addRelay("wss://relay.example.com")
        .addStunServer("stun.example.com:3478"));
```

The player who hosts starts a server on any free port and says who can find it:

<!-- given: GameDirectory directory -->
```java
Server server = UdpNetwork.createServer("My Game", 1, 0, new TransportSettings());
server.start();
GameInfo info = new GameInfo("Fun race", 1, 8).with("track", "Drum Temple"); // 1 of 8 players
HostedGame hosted = directory.host(server, info, Visibility.PUBLIC);

hosted.setInfo(new GameInfo("Fun race", 2, 8)); // a player has joined
String problem = hosted.getProblem();           // null, or why players may not get in
hosted.close();                                 // nobody else can join, the server goes on
```

The others choose from the list:

<!-- given: GameDirectory directory -->
```java
directory.startSearch();

// In each frame of the menu
List<GameListing> games = directory.getGames();

// After a click
JoinAttempt attempt = directory.join(games.get(0)); // or join("K7QF-2MXA") for a private game

// In each frame, until it is done
if (attempt.isDone()) {
    try {
        Client client = attempt.getClient(); // add listeners and services, then start it
        client.start();
    } catch (JoinException e) {
        System.out.println(e.getReason() + ": " + e.getMessage()); // FULL, NOT_FOUND, UNREACHABLE...
    }
}
```

`getClient` also throws an `InterruptedException`, because it waits if the attempt isn't done. When the
program ends, close first the server and then the directory, so that the router closes its port.

| Visibility | Who finds the game |
|---|---|
| `LOCAL` | players in the same local network, nothing goes to the internet |
| `PRIVATE` | players who type the code from `HostedGame.getCode()`, also in the local network |
| `PUBLIC` | everybody |

**Quick match.** Players who don't want to choose press one button, and `QuickMatch` brings them together. It joins
somebody who waits. If nobody is there, it hosts a game after about three seconds, and if two players do that at once,
one of them moves to the other:

<!-- given: GameDirectory directory -->
```java
// The opener starts a server. It is only called if this player has to host.
QuickMatch match = directory.quickMatch(() -> {
    Server server = UdpNetwork.createServer("My Game", 1, 0, new TransportSettings());
    server.start();
    return server;
}, new GameInfo("Quick race", 1, 8));

// In each frame
switch (match.update()) {
    case SEARCHING:
        break;
    case HOST:                                    // perhaps still alone
        Server server = match.getServer();
        break;
    case GUEST:                                   // close the own server, if there was one
        Client client = match.getClient();        // start it once, as above
        break;
    case FAILED:
        System.out.println(match.getFailure());
        break;
}

// When the round begins, or nobody came within a minute
match.settle();
```

The role changes from `HOST` to `GUEST` only while nobody has joined. If the host leaves before `settle()`, the search
starts again. `reopen()` lets a host be found again between two rounds. A quick match only joins games of other quick
matches with the same version, in the local network and on the internet.

**Servers in the middle.** Relays of the open [Nostr](https://github.com/nostr-protocol/nips) network carry the list
and help two players to connect. STUN servers tell players their own public address. After that, players talk
directly, and the relays never see the game. The engine contains no addresses, because you should choose servers
whose operators agree, or run your own; there are free programs for both. Name two or three relays, one that works is
enough. Without relays, only the local network is searched.

**What others learn.** A public listing contains the texts of `GameInfo`, but no address. Everybody who joins learns the
host's internet address, and the host learns theirs, as with every direct connection. A player who claims to be behind
the same router also gets the host's address in the local network. Relays and STUN servers
see the addresses of those who use them. So let the player choose before you host a public game or start a quick match. The texts in the list
come from strangers: show them as text only.

**Routers at home.** Most let players connect directly. A strict router, common with mobile providers, uses
another port for each target. Then the other side needs a port that is open, and the host's router is asked for one with
UPnP or NAT-PMP. If that doesn't work either, joining fails with `UNREACHABLE` after about ten seconds.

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
* Finding games was tested with a real relay program and simulated home routers, but not with public relays.
* If both players have strict routers and none opens a port, they can't play together. Nothing passes the game on for
  them.
* There is no lobby and no protection against senseless entries in a public list.
* The local search uses IPv4. Android apps need a multicast lock to hear it.
* Unlike `Network`, `UdpNetwork` can't talk to games that use the older version.
