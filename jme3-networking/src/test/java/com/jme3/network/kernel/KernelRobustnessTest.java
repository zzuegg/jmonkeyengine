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
package com.jme3.network.kernel;

import com.jme3.network.kernel.tcp.SelectorKernel;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks that one bad connection doesn't stop a kernel for all others.
 */
@Timeout(30)
public class KernelRobustnessTest {

    private static InetSocketAddress freeAddress() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            return new InetSocketAddress(socket.getInetAddress(), socket.getLocalPort());
        }
    }

    private static Endpoint connect(Kernel kernel, Socket socket) throws Exception {
        socket.getOutputStream().write(42);
        Envelope envelope = kernel.read();
        while (envelope == Kernel.EVENTS_PENDING || envelope.getData()[0] != 42) {
            envelope = kernel.read();
        }
        return envelope.getSource();
    }

    @Test
    public void testFailedAccept() throws Exception {
        InetSocketAddress address = freeAddress();
        AtomicBoolean failed = new AtomicBoolean();
        SelectorKernel kernel = new SelectorKernel(address) {
            @Override
            protected SelectorThread createSelectorThread() {
                return new SelectorThread() {
                    @Override
                    protected void accept(SelectionKey key) throws IOException {
                        if (failed.compareAndSet(false, true)) {
                            throw new IOException("Too many open files (expected in this test)");
                        }
                        super.accept(key);
                    }
                };
            }
        };
        kernel.initialize();
        try (Socket socket = new Socket(address.getAddress(), address.getPort())) {
            connect(kernel, socket);
        }
        kernel.terminate();
    }

    @Test
    public void testClosingWhileSending() throws Exception {
        InetSocketAddress address = freeAddress();
        SelectorKernel kernel = new SelectorKernel(address);
        kernel.initialize();
        AtomicBoolean go = new AtomicBoolean(true);
        Thread closer = new Thread(() -> {
            while (go.get()) {
                EndpointEvent event = kernel.nextEvent();
                if (event != null && event.getType() == EndpointEvent.Type.ADD) {
                    Endpoint endpoint = event.getEndpoint();
                    for (int i = 0; i < 20; i++) {
                        endpoint.send(ByteBuffer.wrap(new byte[]{1, 2, 3}));
                    }
                    endpoint.close();
                }
            }
        });
        closer.start();
        long end = System.nanoTime() + 1_500_000_000L;
        while (System.nanoTime() < end) {
            new Socket(address.getAddress(), address.getPort()).close();
        }
        go.set(false);
        closer.join();
        try (Socket socket = new Socket(address.getAddress(), address.getPort())) {
            socket.setSoTimeout(5000);
            connect(kernel, socket).send(ByteBuffer.wrap(new byte[]{7}));
            assertEquals(7, socket.getInputStream().read());
        }
        kernel.terminate();
    }
}
