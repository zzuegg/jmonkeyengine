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
package com.jme3.audio.lwjgl;

import com.jme3.audio.HeadphoneMode;
import com.jme3.audio.openal.ALC;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.SOFTHRTF;
import org.lwjgl.openal.SOFTLoopback;

/**
 * Renders the sound into memory instead of playing it on a device, so that
 * tests can check it. The sound only advances when it is rendered.
 */
class LoopbackALC implements ALC {

    static final int SAMPLE_RATE = 48000;

    private long device;
    private long context;
    /** What to report for ALC_CONNECTED. */
    volatile boolean connected = true;
    /** Whether there is a device to open. */
    volatile boolean available = true;
    /** How often a context was created. */
    volatile int numCreated;
    /** How long it takes to open the device, in milliseconds. */
    volatile long openTime;
    volatile boolean paused;
    private boolean headphones;

    @Override
    public void createALC() {
        try {
            Thread.sleep(openTime);
        } catch (InterruptedException ex) {
            // Some implementations ignore it, too.
        }
        openDevice();
    }

    private synchronized void openDevice() {
        if (!available) {
            throw new IllegalStateException("There is no device.");
        }
        device = SOFTLoopback.alcLoopbackOpenDeviceSOFT((ByteBuffer) null);
        ALCCapabilities caps = org.lwjgl.openal.ALC.createCapabilities(device);
        context = ALC10.alcCreateContext(device, getAttributes());
        ALC10.alcMakeContextCurrent(context);
        AL.createCapabilities(caps);
        connected = true;
        paused = false;
        numCreated++;
    }

    private int[] getAttributes() {
        return new int[]{
            SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT,
            SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_FLOAT_SOFT,
            ALC10.ALC_FREQUENCY, SAMPLE_RATE,
            SOFTHRTF.ALC_HRTF_SOFT, headphones ? ALC10.ALC_TRUE : ALC10.ALC_FALSE,
            0};
    }

    @Override
    public synchronized void setHeadphoneMode(HeadphoneMode mode) {
        headphones = mode == HeadphoneMode.On;
        SOFTHRTF.alcResetDeviceSOFT(device, getAttributes());
    }

    @Override
    public synchronized boolean isRenderingForHeadphones() {
        return ALC10.alcGetInteger(device, SOFTHRTF.ALC_HRTF_SOFT) == ALC10.ALC_TRUE;
    }

    /**
     * Renders the next part of the sound.
     *
     * @param seconds the length
     * @return stereo samples, left and right alternating
     */
    synchronized float[] render(float seconds) {
        int frames = Math.round(seconds * SAMPLE_RATE);
        float[] samples = new float[frames * 2];
        SOFTLoopback.alcRenderSamplesSOFT(device, samples, frames);
        return samples;
    }

    @Override
    public synchronized void destroyALC() {
        ALC10.alcMakeContextCurrent(0);
        ALC10.alcDestroyContext(context);
        ALC10.alcCloseDevice(device);
        context = 0;
        device = 0;
    }

    @Override
    public boolean isCreated() {
        return context != 0;
    }

    @Override
    public String alcGetString(int parameter) {
        return ALC10.alcGetString(device, parameter);
    }

    @Override
    public boolean alcIsExtensionPresent(String extension) {
        return "ALC_EXT_disconnect".equals(extension) || ALC10.alcIsExtensionPresent(device, extension);
    }

    @Override
    public void alcGetInteger(int param, IntBuffer buffer, int size) {
        if (param == ALC.ALC_CONNECTED) {
            buffer.put(0, connected ? 1 : 0);
        } else {
            ALC10.alcGetIntegerv(device, param, buffer);
        }
    }

    @Override
    public void alcDevicePauseSOFT() {
        paused = true;
    }

    @Override
    public void alcDeviceResumeSOFT() {
        paused = false;
    }
}
