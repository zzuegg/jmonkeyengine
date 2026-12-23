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
