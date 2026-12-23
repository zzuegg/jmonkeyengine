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

import com.jme3.network.Client;
import java.util.concurrent.CountDownLatch;

/**
 * Joining a game, which takes some seconds. A game that draws its menu
 * meanwhile asks {@link #isDone()} in each frame.
 */
public final class JoinAttempt {

    /** Does the work, and can be interrupted. */
    interface Work {
        Client join() throws JoinException, InterruptedException;
    }

    private final CountDownLatch done = new CountDownLatch(1);
    private final Thread thread;
    private Client client;
    private JoinException failure;
    private boolean canceled;

    JoinAttempt(Work work) {
        thread = new Thread(() -> run(work), "Joining a game");
        thread.setDaemon(true);
        thread.start();
    }

    private void run(Work work) {
        Client result = null;
        JoinException problem = null;
        try {
            result = work.join();
        } catch (JoinException e) {
            problem = e;
        } catch (InterruptedException e) {
            problem = canceled(e);
        } catch (RuntimeException e) {
            problem = new JoinException(JoinException.Reason.UNREACHABLE, "Joining failed: " + e, e);
        }
        synchronized (this) {
            if (canceled) {
                failure = canceled(problem);
                close(result);
            } else {
                client = result;
                failure = problem;
            }
        }
        done.countDown();
    }

    private static JoinException canceled(Throwable cause) {
        return new JoinException(JoinException.Reason.CANCELED, "Joining was canceled", cause);
    }

    private static void close(Client client) {
        if (client != null) {
            // also works if it was never started
            com.jme3.network.transport.UdpNetwork.abandon(client);
        }
    }

    /**
     * Returns whether it has worked or failed.
     *
     * @return true if {@link #getClient()} doesn't wait anymore
     */
    public boolean isDone() {
        return done.getCount() == 0;
    }

    /**
     * Waits for the result.
     *
     * @return the connected client. Add services and listeners to it, then
     * start it. It belongs to the caller, who also closes it.
     * @throws JoinException if the game could not be joined
     * @throws InterruptedException if the waiting thread is interrupted
     */
    public Client getClient() throws JoinException, InterruptedException {
        done.await();
        synchronized (this) {
            if (failure != null) {
                throw failure;
            }
            return client;
        }
    }

    /**
     * Stops it. A client that nobody has started is closed.
     */
    public synchronized void cancel() {
        if (!canceled) {
            canceled = true;
            thread.interrupt();
            if (client != null && !client.isStarted()) {
                close(client);
                client = null;
                failure = canceled(null);
            }
        }
    }
}
