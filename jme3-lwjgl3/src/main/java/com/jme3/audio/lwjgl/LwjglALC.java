/*
 * Copyright (c) 2009-2012 jMonkeyEngine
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
import org.lwjgl.openal.*;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The LWJGL implementation of {@link com.jme3.audio.openal.ALC}.
 */
public class LwjglALC implements com.jme3.audio.openal.ALC {

    private static final Logger logger = Logger.getLogger(LwjglALC.class.getName());

    /**
     * How often the default device was changed. There is only one callback for
     * all devices, which OpenAL calls from a thread of its own.
     */
    private static final AtomicInteger numDeviceChanges = new AtomicInteger();
    private static SOFTSystemEventProc deviceCallback;

    /**
     * The device id.
     */
    private volatile long device;

    /**
     * The context id.
     */
    private volatile long context;

    private volatile HeadphoneMode headphoneMode = HeadphoneMode.Auto;
    private boolean supportHrtf;
    private boolean supportReopen;
    private int handledDeviceChanges;
    private int lastDeviceChanges;

    @Override
    public void createALC() {
        handledDeviceChanges = numDeviceChanges.get();
        lastDeviceChanges = handledDeviceChanges;
        device = ALC10.alcOpenDevice((ByteBuffer) null);
        if (device == 0) {
            throw new IllegalStateException("No audio device could be opened.");
        }
        try {
            ALCCapabilities deviceCaps = ALC.createCapabilities(device);
            supportHrtf = deviceCaps.ALC_SOFT_HRTF;
            supportReopen = deviceCaps.ALC_SOFT_reopen_device;
            context = ALC10.alcCreateContext(device, getAttributes());
            if (context == 0 || !ALC10.alcMakeContextCurrent(context)) {
                throw new IllegalStateException("The audio device does not provide a context.");
            }
            AL.createCapabilities(deviceCaps);
            // This isn't supported before a device was opened.
            listenForDeviceChanges();
        } catch (RuntimeException ex) {
            destroyALC();
            throw ex;
        }
    }

    private static synchronized void listenForDeviceChanges() {
        if (deviceCallback != null || !ALC10.alcIsExtensionPresent(0, "ALC_SOFT_system_events")) {
            return;
        }

        int event = SOFTSystemEvents.ALC_EVENT_TYPE_DEFAULT_DEVICE_CHANGED_SOFT;
        if (SOFTSystemEvents.alcEventIsSupportedSOFT(event, SOFTSystemEvents.ALC_PLAYBACK_DEVICE_SOFT)
                == SOFTSystemEvents.ALC_EVENT_SUPPORTED_SOFT) {
            deviceCallback = SOFTSystemEventProc.create((type, deviceType, changed, length, message, param) -> {
                if (type == event && deviceType == SOFTSystemEvents.ALC_PLAYBACK_DEVICE_SOFT) {
                    numDeviceChanges.incrementAndGet();
                }
            });
            SOFTSystemEvents.alcEventCallbackSOFT(deviceCallback, 0);
            SOFTSystemEvents.alcEventControlSOFT(new int[]{event}, true);
        }
    }

    /**
     * Returns the attributes for the context, or null if there are none.
     */
    private int[] getAttributes() {
        if (!supportHrtf) {
            return null;
        }

        int hrtf;
        switch (headphoneMode) {
            case On:
                hrtf = ALC10.ALC_TRUE;
                break;
            case Off:
                hrtf = ALC10.ALC_FALSE;
                break;
            default:
                hrtf = SOFTHRTF.ALC_DONT_CARE_SOFT;
                break;
        }
        return new int[]{SOFTHRTF.ALC_HRTF_SOFT, hrtf, 0};
    }

    @Override
    public void setHeadphoneMode(HeadphoneMode mode) {
        headphoneMode = mode;
        if (context != 0 && supportHrtf && !SOFTHRTF.alcResetDeviceSOFT(device, getAttributes())) {
            logger.log(Level.WARNING, "The audio device does not accept the headphone mode {0}.", mode);
        }
    }

    @Override
    public boolean isRenderingForHeadphones() {
        return context != 0 && supportHrtf
                && ALC10.alcGetInteger(device, SOFTHRTF.ALC_HRTF_SOFT) == ALC10.ALC_TRUE;
    }

    @Override
    public boolean followDefaultDevice() {
        int changes = numDeviceChanges.get();
        boolean finished = changes == lastDeviceChanges;
        lastDeviceChanges = changes;
        // Several changes can follow each other, for example when headphones are connected.
        if (changes == handledDeviceChanges || !finished) {
            return false;
        }

        handledDeviceChanges = changes;
        if (context != 0 && supportReopen) {
            if (SOFTReopenDevice.alcReopenDeviceSOFT(device, (ByteBuffer) null, getAttributes())) {
                logger.log(Level.INFO, "Audio continues on the new default device: {0}",
                        ALC10.alcGetString(device, ALC11.ALC_ALL_DEVICES_SPECIFIER));
                return true;
            }
            // If the old device was removed, the renderer finds out and starts again.
            logger.warning("The new default audio device can't be used.");
        }
        return false;
    }

    @Override
    public void destroyALC() {
        if (context != 0) {
            ALC10.alcDestroyContext(context);
            context = 0;
        }

        if (device != 0) {
            ALC10.alcCloseDevice(device);
            device = 0;
        }
    }

    @Override
    public boolean isCreated() {
        return context != 0;
    }

    @Override
    public String alcGetString(final int parameter) {
        return ALC10.alcGetString(device, parameter);
    }

    @Override
    public boolean alcIsExtensionPresent(final String extension) {
        return ALC10.alcIsExtensionPresent(device, extension);
    }

    @Override
    public void alcGetInteger(final int param, final IntBuffer buffer, final int size) {
        if (buffer.position() != 0) {
            throw new AssertionError();
        }
        if (buffer.limit() != size) {
            throw new AssertionError();
        }
        ALC10.alcGetIntegerv(device, param, buffer);
    }

    @Override
    public void alcDevicePauseSOFT() {
        SOFTPauseDevice.alcDevicePauseSOFT(device);
    }

    @Override
    public void alcDeviceResumeSOFT() {
        SOFTPauseDevice.alcDeviceResumeSOFT(device);
    }
}
