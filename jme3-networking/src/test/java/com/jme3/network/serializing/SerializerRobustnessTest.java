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
package com.jme3.network.serializing;

import com.jme3.network.AbstractMessage;
import com.jme3.network.Message;
import com.jme3.network.base.protocol.SerializerMessageProtocol;
import com.jme3.network.message.GZIPCompressedMessage;
import com.jme3.network.message.SerializerRegistrationsMessage;
import com.jme3.network.message.ZIPCompressedMessage;
import com.jme3.network.serializing.serializers.ArraySerializer;
import com.jme3.network.serializing.serializers.StringSerializer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.BufferOverflowException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that damaged or malicious data fails with an ordinary exception, and
 * that unusual but valid data survives a round trip.
 */
public class SerializerRobustnessTest {

    private final SerializerMessageProtocol protocol = new SerializerMessageProtocol();
    private static boolean constructed;

    @BeforeEach
    public void setUp() {
        Serializer.initialize();
        Serializer.registerClass(DataMessage.class);
    }

    @AfterEach
    public void tearDown() {
        Serializer.initialize();
    }

    private Message roundTrip(Message message) {
        ByteBuffer buffer = protocol.toByteBuffer(message, null);
        buffer.getShort();
        return protocol.toMessage(buffer);
    }

    private ByteBuffer start(Class<?> type) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(64);
        Serializer.writeClass(buffer, type);
        return buffer;
    }

    @Test
    public void testHugeArrayLength() throws IOException {
        Serializer.registerClass(long[].class, new ArraySerializer());
        ByteBuffer buffer = start(long[].class);
        buffer.put((byte) 1).putInt(Integer.MAX_VALUE).flip();
        assertThrows(IOException.class, () -> Serializer.readClassAndObject(buffer));
    }

    @Test
    public void testHugeNestedArrayLength() throws IOException {
        Serializer.registerClass(long[][].class, new ArraySerializer());
        ByteBuffer buffer = start(long[][].class);
        buffer.put((byte) 2).putInt(100_000_000).putInt(0).flip();
        assertThrows(IOException.class, () -> Serializer.readClassAndObject(buffer));
    }

    @Test
    public void testHugeCollectionLength() throws IOException {
        // Abstract classes take the path that sizes a list up front.
        ByteBuffer buffer = start(java.util.AbstractList.class);
        buffer.putInt(Integer.MAX_VALUE).put((byte) 0).flip();
        assertThrows(BufferUnderflowException.class, () -> Serializer.readClassAndObject(buffer));
    }

    @Test
    public void testHugeStringLength() throws IOException {
        ByteBuffer buffer = start(String.class);
        buffer.put((byte) 3).putInt(Integer.MAX_VALUE).flip();
        assertThrows(IOException.class, () -> Serializer.readClassAndObject(buffer));
    }

    @Test
    public void testDeepNesting() throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(SerializerMessageProtocol.MAX_MESSAGE_SIZE);
        while (buffer.remaining() > 8) {
            Serializer.writeClass(buffer, ArrayList.class);
            buffer.putInt(1).put((byte) 0);
        }
        buffer.flip();
        assertThrows(RuntimeException.class, () -> protocol.toMessage(buffer));
    }

    @Test
    public void testCompressedMessageLimit() throws IOException {
        ByteArrayOutputStream gzip = new ByteArrayOutputStream();
        try (OutputStream out = new GZIPOutputStream(gzip)) {
            writeZeros(out);
        }
        ByteBuffer gzipData = ByteBuffer.wrap(gzip.toByteArray());
        Serializer gzipSerializer = Serializer.getExactSerializer(GZIPCompressedMessage.class);
        IOException e = assertThrows(IOException.class,
                () -> gzipSerializer.readObject(gzipData, GZIPCompressedMessage.class));
        assertTrue(e.getMessage().contains("too large"), e.getMessage());

        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(zip)) {
            out.putNextEntry(new ZipEntry("zip"));
            writeZeros(out);
            out.closeEntry();
        }
        ByteBuffer zipData = ByteBuffer.wrap(zip.toByteArray());
        Serializer zipSerializer = Serializer.getExactSerializer(ZIPCompressedMessage.class);
        e = assertThrows(IOException.class,
                () -> zipSerializer.readObject(zipData, ZIPCompressedMessage.class));
        assertTrue(e.getMessage().contains("too large"), e.getMessage());
    }

    private static void writeZeros(OutputStream out) throws IOException {
        byte[] block = new byte[65536];
        for (int i = 0; i < 64; i++) {
            out.write(block);
        }
    }

    @Test
    public void testCompressedMessagesStillWork() {
        DataMessage message = new DataMessage();
        message.text = "x".repeat(100_000);
        GZIPCompressedMessage gzip = (GZIPCompressedMessage) roundTrip(new GZIPCompressedMessage(message));
        assertEquals(message.text, ((DataMessage) gzip.getMessage()).text);
        ZIPCompressedMessage zip = (ZIPCompressedMessage) roundTrip(new ZIPCompressedMessage(message));
        assertEquals(message.text, ((DataMessage) zip.getMessage()).text);
    }

    @Test
    public void testTooLongStringIsReported() {
        ByteBuffer buffer = ByteBuffer.allocate(10);
        assertThrows(BufferOverflowException.class,
                () -> StringSerializer.writeString("much longer than ten bytes", buffer));
    }

    @Test
    public void testNullElements() {
        DataMessage message = new DataMessage();
        message.list = new ArrayList<>(Arrays.asList(null, "a", null, 3));
        message.map = new HashMap<>();
        message.map.put("empty", null);
        message.map.put(null, 5);
        DataMessage result = (DataMessage) roundTrip(message);
        assertEquals(message.list, result.list);
        assertEquals(message.map, result.map);
        assertNull(result.text);
    }

    @Test
    public void testArraysStillWork() {
        DataMessage message = new DataMessage();
        message.grid = new float[][]{{1, 2, 3}, {4, 5, 6}};
        message.names = new String[]{"a", null, ""};
        DataMessage result = (DataMessage) roundTrip(message);
        assertArrayEquals(message.grid, result.grid);
        assertArrayEquals(message.names, result.names);
    }

    @Test
    public void testOneLongRow() throws IOException {
        Serializer.registerClass(byte[][].class, new ArraySerializer());
        byte[][] rows = new byte[200][1];
        rows[7] = new byte[10_000];
        rows[7][9_999] = 5;
        ByteBuffer buffer = ByteBuffer.allocate(SerializerMessageProtocol.MAX_MESSAGE_SIZE);
        Serializer.writeClassAndObject(buffer, rows);
        buffer.flip();
        assertEquals(5, ((byte[][]) Serializer.readClassAndObject(buffer))[7][9_999]);

        ByteBuffer large = ByteBuffer.allocate(300_000);
        byte[][] tooLarge = new byte[10_000][];
        Arrays.fill(tooLarge, new byte[0]);
        tooLarge[0] = new byte[200_000];
        assertThrows(IOException.class, () -> Serializer.writeClassAndObject(large, tooLarge));
    }

    @Test
    public void testRegistrationOnlyCreatesSerializers() throws Exception {
        SerializerRegistrationsMessage.Registration registration
                = new SerializerRegistrationsMessage.Registration();
        set(registration, "id", (short) 500);
        set(registration, "className", DataMessage.class.getName());
        set(registration, "serializerClassName", NotASerializer.class.getName());
        assertThrows(RuntimeException.class, registration::register);
        assertFalse(constructed);
    }

    private static void set(Object target, String field, Object value) throws Exception {
        java.lang.reflect.Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    /** Has a visible side effect when a server tricks the client into creating it. */
    public static class NotASerializer {
        public NotASerializer() {
            constructed = true;
        }
    }

    @Serializable
    public static class DataMessage extends AbstractMessage {
        private String text;
        private List<Object> list;
        private Map<Object, Object> map;
        private float[][] grid;
        private String[] names;
    }
}
