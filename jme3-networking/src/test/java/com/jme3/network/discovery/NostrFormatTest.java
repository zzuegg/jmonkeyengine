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

import com.jme3.network.transport.UdpSideChannel;
import java.net.InetSocketAddress;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares signatures and encryption with values from other implementations
 * (libsecp256k1 and OpenSSL), and checks how wrong input is treated.
 */
public class NostrFormatTest {

    /** Secret key, public key, random bytes, message, signature. */
    private static final String[][] SIGNATURES = {
        // the first one is also in the text of BIP-340
        {"0000000000000000000000000000000000000000000000000000000000000003",
            "f9308a019258c31049344f85f89d5229b531c845836f99b08601f113bce036f9",
            "0000000000000000000000000000000000000000000000000000000000000000",
            "0000000000000000000000000000000000000000000000000000000000000000",
            "e907831f80848d1069a5371b402410364bdf1c5f8307b0084c55f1ce2dca8215"
            + "25f66a4a85ea8b71e482a74f382d2ce5ebeee8fdb2172f477df4900d310536c0"},
        {"a29c5a284c9ef7521829cf1079b080e9d74a1c10fcab6a4243d33656debe4c1e",
            "4a9c34ed3c9b2bdc9c19258822b9836c9f389448b838a6e8410dcee9344a7a41",
            "d79648e856e8f9a2f58c95f0ce4b39c15bffad5c2dfb8bb820b6119cba8ff887",
            "96ae5b05f280a68ced93b6b28cb0d1b358e6baab485565b9f49028d557d79a8a",
            "ec92a939037904a0178110292a3b342c413e59fe573661b7c1858b1cbf303998"
            + "462d9db6b550d903b3ab3e42818b1766542179b8a1648d5bfc6aa4a5f508e679"},
        {"0e6451e15c705c15f173541b4438a25cf76312d4eeb3c2246879bf00b3cf8ed1",
            "74c5774d0afe862a19bc2093757fc0069fdd78631ecc2ec62cd01a33d272b1bb",
            "3abf129a3097ad96b442d6d1bdef4850c3f465442eb300c337a648a6c0dbdd73",
            "fc95f5c2c451859afe80d40aa39dfb9249f40c3ee37d961445c806f58c7cf212",
            "e981e9979e96be0c5b470befe870913dc9168500ae12b9d61cc6cf4ea224048f"
            + "d964be1679ce3d16a9ef945f0e5e18e34355d3e2e1ad5da46d40edde6c2a670a"},
        {"7dfa894f9296fcf33c08409990ac970dedb3b843120181e9376107dbdaf6c5f3",
            "e7422367c72cc454640a1f2f960cf03590b335448ed7166dac3b05d21175f244",
            "c86497ee219b01dd92f19f4954f4fea94ed9182375882b200daadb23cff9193f",
            "3e70384495e04c5d5ed352226d1637c2248f1d3ccc4405dd2ea1fafab4bf1c46",
            "b9cd3ce2b7f23343a6e5c4332675826dcae0cb72c584565eb58ce4e1a6b13588"
            + "32c50ba0da674a0ba59a04b676f155d9c49aedff8604203e97663d3f003cdd21"}
    };

    private static byte[] hex(String text) {
        return NostrEvent.fromHex(text);
    }

    @Test
    public void testSignatures() {
        for (String[] values : SIGNATURES) {
            byte[] publicKey = hex(values[1]);
            byte[] message = hex(values[3]);
            byte[] signature = hex(values[4]);
            assertEquals(values[1], NostrEvent.toHex(Secp256k1.publicKey(hex(values[0]))));
            assertEquals(values[4], NostrEvent.toHex(Secp256k1.sign(hex(values[0]), message, hex(values[2]))));
            assertTrue(Secp256k1.verify(publicKey, message, signature));
            for (int i = 0; i < 64; i += 7) {
                byte[] wrong = signature.clone();
                wrong[i] ^= 1;
                assertFalse(Secp256k1.verify(publicKey, message, wrong));
            }
            byte[] otherMessage = message.clone();
            otherMessage[31] ^= 1;
            assertFalse(Secp256k1.verify(publicKey, otherMessage, signature));
        }
    }

    @Test
    public void testWrongKeysAndSignatures() {
        byte[] message = new byte[32];
        byte[] signature = hex(SIGNATURES[0][4]);
        // not on the curve (from the text of BIP-340), and larger than the field
        String[] wrongKeys = {"eefdea4cdb677750a420fee807eacf21eb9898ae79b9768766e4faa04a2d4a34",
            "fffffffffffffffffffffffffffffffffffffffffffffffffffffffefffffc30",
            "0000000000000000000000000000000000000000000000000000000000000000"};
        for (String key : wrongKeys) {
            assertFalse(Secp256k1.verify(hex(key), message, signature), key);
            assertThrows(IllegalArgumentException.class, () -> Secp256k1.agree(hex(SIGNATURES[1][0]), hex(key)));
        }
        byte[] key = hex(SIGNATURES[0][1]);
        assertFalse(Secp256k1.verify(key, message, new byte[64]));
        byte[] large = new byte[64];
        Arrays.fill(large, (byte) 0xff);
        assertFalse(Secp256k1.verify(key, message, large));
        assertFalse(Secp256k1.verify(key, message, new byte[63]));
        for (int i = 0; i < 20; i++) {
            NostrKey one = new NostrKey();
            NostrKey two = new NostrKey();
            assertArrayEquals(one.conversationWith(two.publicKeyHex), two.conversationWith(one.publicKeyHex));
            assertTrue(Secp256k1.verify(hex(one.publicKeyHex), message, one.sign(message)));
            assertFalse(Secp256k1.verify(hex(two.publicKeyHex), message, one.sign(message)));
        }
    }

    @Test
    public void testEncryption() {
        byte[] key = Nip44.conversationKey(
                hex("0000000000000000000000000000000000000000000000000000000000000001"),
                hex("c6047f9441ed7d6d3045406e95c07cd85c778e4b8cef3ca7abac09b95c709ee5"));
        assertEquals("c41c775356fd92eadc63ff5a0dc1da211b268cbea22316767095b2871ea1412d", NostrEvent.toHex(key));
        String payload = "AgAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAABee0G5VSK0/9YypIObAtDKfYEAjD35uVkHyB0"
                + "F4DwrcNaCXlCWZKaArsGrY6M9wnuTMxWfp1RTN9Xga8no+kF5Vsb";
        assertEquals(payload, Nip44.encrypt(key, "a",
                hex("0000000000000000000000000000000000000000000000000000000000000001")));
        assertEquals("a", Nip44.decrypt(key, payload));

        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 9; i++) {
            text.append("Affenrennen \ud83d\udc12 \"Lagune\"\n");
        }
        key = Nip44.conversationKey(
                hex("964d947086207882914478bee8c75b4309ae2b122e3fe87ac7ecf5a5370fc41b"),
                hex("9cdcdfd1221857cc6c880e273e081305d4c7cbbb75858a7bfa5f4f2608f4a2f7"));
        assertEquals("9b2662f92983225666041e50086213af9d1f6999ab2aefc526a07f41ccbec0bc", NostrEvent.toHex(key));
        payload = "AhT69rIA2vCZ26Xu7DNiT1Ekv8XwTYI4jlKSeBD2ELC8BdDYz+FeAMMKWAjl/yO/frAbRE1Ttw0+ka1DSwpHaUR2nqxs2VCIL"
                + "JRRCsM6D9RRlq2mLr6EUYyxdmfefGCPIUj8/9qx0FMT8NsP9x9wwVgwpbIpOn69ry/z6dy/jgKySI+cDuKXREy+2HR3PA5INKk"
                + "Hy0N1DwqnDBF7svY2hrFhHdQh6skwRcMrWKhmDqVoQuK52lzONRPI/Id07A/HbKN0jzutiArbJG2OypoRala9liOiZXHWLf53N"
                + "HySqLZGMLVVsUGuHD3Z0gLQbBjymCC9phXv0YEHrk/n0IoVFmBMz3WpJueLbN5OnlHQ/6aXY3ck+TJWeyHvj9mU636n7nYPAMy"
                + "oSQ/sHxr/lZR61n4CSuSWTeZ3grkiMv7oU4s3gSA=";
        assertEquals(payload, Nip44.encrypt(key, text.toString(),
                hex("14faf6b200daf099dba5eeec33624f5124bfc5f04d82388e52927810f610b0bc")));
        assertEquals(text.toString(), Nip44.decrypt(key, payload));

        byte[] wrongKey = key.clone();
        wrongKey[0] ^= 1;
        String good = payload;
        assertThrows(IllegalArgumentException.class, () -> Nip44.decrypt(wrongKey, good));
        byte[] rightKey = key;
        for (int i = 0; i < good.length() - 2; i += 13) {
            char[] changed = good.toCharArray();
            changed[i] = changed[i] == 'B' ? 'C' : 'B';
            assertThrows(IllegalArgumentException.class, () -> Nip44.decrypt(rightKey, new String(changed)));
            String cut = good.substring(0, i);
            assertThrows(IllegalArgumentException.class, () -> Nip44.decrypt(rightKey, cut));
        }
        for (int size : new int[]{1, 2, 31, 32, 33, 64, 65, 255, 256, 257, 1000, 5000, 40000}) {
            String long1 = String.join("", Collections.nCopies(size, "x"));
            assertEquals(long1, Nip44.decrypt(key, Nip44.encrypt(key, long1)));
        }
    }

    @Test
    public void testJson() {
        Map<String, Object> map = Json.parseObject(
                " {\"a\" : [1, -2.5, true ,false,null], \"b\\u00e4\\n\\\"\\/\" : {\"c\":\"\\ud83d\\udc12\"} , \"d\":[]}\n");
        assertEquals(Arrays.asList(1L, -2.5, true, false, null), Json.list(map.get("a")));
        assertEquals("\ud83d\udc12", Json.object(map.get("b\u00e4\n\"/")).get("c"));
        assertEquals(map, Json.parseObject(Json.write(map)));
        String[] wrong = {"", "{", "[1,]", "[1 2]", "{\"a\"}", "{\"a\":1,}", "\"a", "\"\\x\"", "\"\\u12g4\"", "tru",
            "1a", "[1]]", "{a:1}", "-", "nullx", "[\"a\":1]",
            String.join("", Collections.nCopies(100_000, "[")), "\"\\", "1e", "--1"};
        for (String text : wrong) {
            assertThrows(IllegalArgumentException.class, () -> Json.parse(text),
                    text.substring(0, Math.min(20, text.length())));
        }
    }

    @Test
    public void testEvents() {
        NostrKey key = new NostrKey();
        NostrEvent event = NostrEvent.create(key, 1_700_000_000, 1, Arrays.asList(Arrays.asList("t", "a\"b"),
                Arrays.asList("p", "c", "d")), "line\nbreak \u2028 \ud83d\udc12 \\ \t / \u0001");
        assertTrue(event.isValid());
        NostrEvent copy = NostrEvent.parse(Json.parseObject(Json.write(event.toMap())));
        assertTrue(copy.isValid());
        assertEquals("a\"b", copy.getTag("t"));
        assertNull(copy.getTag("x"));

        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("content", "other");
        changes.put("created_at", 1_700_000_001L);
        changes.put("kind", 2L);
        changes.put("tags", Collections.emptyList());
        changes.put("pubkey", new NostrKey().publicKeyHex);
        changes.put("id", String.join("", Collections.nCopies(64, "0")));
        changes.put("sig", String.join("", Collections.nCopies(128, "0")));
        changes.forEach((name, value) -> {
            Map<String, Object> map = new LinkedHashMap<>(event.toMap());
            map.put(name, value);
            assertFalse(NostrEvent.parse(map).isValid(), name);
            map.put(name, 1.5);
            assertThrows(IllegalArgumentException.class, () -> NostrEvent.parse(map), name);
            map.remove(name);
            assertThrows(IllegalArgumentException.class, () -> NostrEvent.parse(map), name);
        });
    }

    @Test
    public void testAddresses() {
        for (String text : new String[]{"1.2.3.4:5", "[2001:db8:0:0:0:0:0:1]:65535"}) {
            assertEquals(text, PublicAddress.format(PublicAddress.parse(text)));
        }
        assertEquals(new InetSocketAddress("127.0.0.1", 80), PublicAddress.parse("127.0.0.1:80"));
        // names would be looked up, which tells others about this computer
        for (String text : new String[]{"example.com:80", "1.2.3.4", "1.2.3:80", "1.2.3.4:", "1.2.3.4:99999",
            "[abc]:1", "[::1", ":80", "", "1.2.3.400:80", "::1:80", "[1:2]:3"}) {
            assertThrows(IllegalArgumentException.class, () -> PublicAddress.parse(text), text);
        }
    }

    @Test
    public void testAddressesOfStrangers() {
        byte[][] request = new byte[1][];
        PublicAddress known = new PublicAddress(new UdpSideChannel() {
            @Override
            public int getPort() {
                return 5000;
            }

            @Override
            public void send(byte[] data, InetSocketAddress target) {
                request[0] = data;
            }

            @Override
            public void setReceiver(Receiver receiver) {
            }
        }, Collections.singletonList("127.0.0.1:3478"));
        assertTrue(known.choose(Arrays.asList("192.168.1.1:80", "10.0.0.1:80", "127.0.0.1:80", "224.0.0.1:80",
                "255.255.255.255:80", "0.0.0.0:80", "169.254.1.1:80", "100.100.1.1:80", "[fd00::1]:80", "[::1]:80", "4.4.4.4:0"), true)
                .isEmpty());
        assertEquals("[/9.8.7.6:5, /9.8.7.6:6, /9.8.7.6:7, /4.4.4.4:1]", known.choose(
                Arrays.asList("9.8.7.6:5", "9.8.7.6:6", "9.8.7.6:7", "9.8.7.6:8", "4.4.4.4:1"), true).toString());

        // without a STUN server, both are in the same network, or in a closed one
        PublicAddress inside = new PublicAddress(new UdpSideChannel() {
            @Override
            public int getPort() {
                return 5000;
            }

            @Override
            public void send(byte[] data, InetSocketAddress target) {
            }

            @Override
            public void setReceiver(Receiver receiver) {
            }
        }, Collections.emptyList());
        assertEquals("[/192.168.1.1:80, /100.100.1.1:80]", inside.choose(
                Arrays.asList("192.168.1.1:80", "100.100.1.1:80", "127.0.0.1:1"), true).toString());

        // now 9.8.7.6 becomes the own address
        known.resolve();
        known.ask();
        byte[] answer = Arrays.copyOf(request[0], 32);
        answer[0] = 1;
        answer[1] = 1;
        answer[3] = 12;
        System.arraycopy(new byte[]{0, 1, 0, 8, 0, 1, 1, 2, 9, 8, 7, 6}, 0, answer, 20, 12);
        InetSocketAddress server = new InetSocketAddress("127.0.0.1", 3478);
        for (int size = 0; size < 32; size++) {
            known.receive(Arrays.copyOf(answer, size), server);
        }
        known.receive(answer, new InetSocketAddress("127.0.0.1", 3479));
        assertFalse(known.isKnown());
        known.receive(answer, server);
        assertEquals("[/9.8.7.6:258]", known.get().toString());
        // a neighbor's address in the local network counts, but only for the player and only then
        assertEquals("[/192.168.1.2:80, /9.8.7.6:5]",
                known.choose(Arrays.asList("192.168.1.2:80", "9.8.7.6:5"), true).toString());
        assertEquals("[/9.8.7.6:5]", known.choose(Arrays.asList("192.168.1.2:80", "9.8.7.6:5"), false).toString());
        assertEquals("[/9.8.7.7:5]", known.choose(Arrays.asList("192.168.1.2:80", "9.8.7.7:5"), true).toString());
    }

    @Test
    public void testGameInfo() {
        GameInfo info = new GameInfo("  Race\n\u202eof the\u0000 monkeys ", 3, 8).with("track", "Drum Temple");
        assertFalse(info.getTitle().contains("\n"));
        assertFalse(info.getTitle().contains("\u202e"));
        GameInfo copy = GameInfo.parse(Json.parseObject(Json.write(info.toMap())));
        assertEquals(info.getTitle(), copy.getTitle());
        assertEquals(3, copy.getPlayers());
        assertEquals(8, copy.getMaxPlayers());
        assertEquals("Drum Temple", copy.get("track"));
        assertFalse(copy.isFull());
        assertTrue(new GameInfo("a", 8, 8).isFull());

        // what strangers send must not break a menu
        Map<String, Object> strange = Json.parseObject(Json.write(info.toMap()));
        strange.replaceAll((name, value) -> value instanceof String
                ? String.join("", Collections.nCopies(100_000, "W")) : value);
        try {
            assertTrue(GameInfo.parse(strange).getTitle().length() < 200);
        } catch (IllegalArgumentException e) {
            // refusing it is just as good
        }
        for (String text : new String[]{"{}", "[]", "{\"title\":5}"}) {
            assertThrows(IllegalArgumentException.class, () -> GameInfo.parse(Json.parseObject(text)), text);
        }
    }

    @Test
    public void testCodes() {
        GameCode code = GameCode.create("topic");
        assertTrue(code.text.matches("[A-Z2-9]{4}-[A-Z2-9]{4}"), code.text);
        GameCode typed = GameCode.parse(" " + code.text.toLowerCase().replace('-', ' ') + " ", "topic");
        assertEquals(code.room, typed.room);
        assertArrayEquals(code.key, typed.key);
        assertNotEquals(code.room, GameCode.parse(code.text, "other topic").room);
        assertFalse(code.room.contains(code.text.substring(0, 4)));
        assertNull(GameCode.parse("ABC", "topic"));
        assertNull(GameCode.parse("", "topic"));
        String one = new NostrKey().publicKeyHex;
        String two = new NostrKey().publicKeyHex;
        assertEquals(code.proof(one, two), typed.proof(one, two));
        assertNotEquals(code.proof(one, two), code.proof(two, one));
        assertEquals(32, code.key.length);
    }
}
