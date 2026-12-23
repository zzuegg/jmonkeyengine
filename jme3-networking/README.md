# jme3-networking

Servers, clients, messages, remote calls and services for multiplayer games.

## Choosing a connection

| | `Network` | `UdpNetwork` |
|---|---|---|
| Uses | TCP for reliable and UDP for fast messages | one UDP port for everything |
| Encryption | no | always |
| Identity of the server, credentials of clients | no | optional |
| A lost packet delays | all reliable messages | only the messages of its channel |
| Notices a vanished player | sometimes never | after 10 seconds (adjustable) |
| Extra channels | one TCP port each | no extra ports, four delivery modes |
| Ping, loss, simulated bad networks | no | yes |

Both give you the same `Server` and `Client`, so messages, listeners and services work with either one. Both sides
must use the same kind.

```java
// Server
TransportSettings settings = new TransportSettings();
settings.setExtraChannels(DeliveryMode.UNRELIABLE_SEQUENCED);
Server server = UdpNetwork.createServer("My Game", 1, 5110, settings);
server.start();

// Client
Client client = UdpNetwork.connectToServer("My Game", 1, "example.org", 5110, new TransportSettings());
client.start();
client.send(message);      // reliable or not, as set in the message
client.send(0, position);  // the extra channel: old positions never replace new ones

float ping = UdpNetwork.getStats(client).getRoundTripTime();
```

## Finding and joining games

`GameDirectory` in `com.jme3.network.discovery` lets players host, list and join games in the local network and on the
internet, also behind home routers. [The guide](../docs/networking.md#find-and-join-games) shows how to use it.

How joining over the internet works:

1. The host publishes a signed description (Nostr event of kind 30078) and repeats it every 30 seconds. Lists drop it
   after 80. The key is new for each game.
2. A player asks STUN servers for the own public address and sends it to the host, through the relays and encrypted for
   the host's key (NIP-44, ephemeral kind 25178). For a private game, the player also proves to know the code.
3. The host answers with its addresses and the key of its server, and sends small packets to the player. They make the
   host's router let the player in.
4. The player tries all addresses at once and only accepts a server with that key.

A private game is listed under a word that is computed from its code, and its description is encrypted. Relays don't
learn which game it is.

## Keeping objects in sync

The package `com.jme3.network.sync` sends the state of moving objects to all clients. It works with `Network` and
`UdpNetwork`. `jme3test.network.TestObjectSync` in jme3-examples is a small game to try it on a simulated bad network.

Both sides describe what is sent, and how precisely:

```java
static final SyncSchema KART = new SyncSchema("kart");
static final VectorField POSITION = KART.vector("position", 0.005f);
static final AngleField HEADING = KART.angle("heading", 12);
static final VectorField VELOCITY = KART.vector("velocity", 0.005f).ownerOnly();

static final SyncSchema INPUT = new SyncSchema("input");
static final NumberField STEER = INPUT.number("steer", 1 / 127f);

// 120 simulation steps per second, an update after every 4
static SyncProtocol protocol() {
    return new SyncProtocol(120, 4).add(KART).setInput(INPUT);
}
```

The server simulates and writes the results into the objects:

```java
SyncHostedService sync = new SyncHostedService(protocol());
server.getServices().addService(sync);     // before server.start()

HostedObject kart = sync.create(KART);
kart.setOwner(connection);                 // the player who controls it

// In each step. The number of the step grows by 1.
sync.getInput(connection, tick, input);
simulate(input);
POSITION.set(kart.getValues(), position);
sync.update(tick);
```

Clients show the objects:

```java
SyncClientService sync = new SyncClientService(protocol());
client.getServices().addService(sync);     // before client.start()
sync.addListener(listener);                // told when objects appear and disappear

// In each frame
sync.update();
for (RemoteObject kart : sync.getObjects()) {
    spatial.setLocalTranslation(POSITION.get(kart.getValues(), position));
}
```

- **Traffic:** only changed fields are sent, as the difference to what the client has. Objects at rest cost nothing.
  `setLimits` caps an update, and `setFilter` decides which client gets what, and what is most urgent.
- **Smoothness:** clients show objects a little in the past, so that there is a later state to move to. The delay
  follows the network by itself. Call `teleported()` when an object must not glide to its new place.
- **Own object without delay:** `sync.predict(object, simulation)` sends the player's input, simulates the object on
  the client at once, and repeats the last steps when the server disagrees. Show the values of the returned
  `ClientPrediction` for this object. The simulation must do the same as on the server, and its state must be complete.
- **Fair shots:** players see others in the past. `getViewTick(connection, tick)` tells the server which moment a player
  saw, and `getValuesAt(moment, null)` where an object was then.
- **Single events**, such as a finished lap, are better sent as normal reliable messages.

## Security

Encryption alone doesn't tell a client whom it talks to. Give a public server an identity:

```java
// Once
ServerIdentity.generate().save(file);   // keep this file secret

// Server
settings.setIdentity(ServerIdentity.load(file));
settings.setClientVerifier((address, credentials) -> isValid(credentials) ? null : "Wrong password");

// Client, with the key from ServerIdentity.getPublicKey()
settings.setExpectedServerKey(publicKey);
settings.setCredentials(password);
```

The keys are new for each connection (ECDH with P-256), packets are encrypted with AES-128-GCM, and the server
remembers nothing about a client until the client has proven its address.

## Trying a bad network

```java
settings.setSimulatedConditions(NetworkConditions.MOBILE);
settings.setSimulatedConditions(NetworkConditions.PERFECT.withLatency(80).withJitter(20).withLoss(0.05f));
```

One side is enough. The numbers are for one direction.
