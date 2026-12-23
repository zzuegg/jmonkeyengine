/*
 * Copyright (c) 2009-2025 jMonkeyEngine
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
package com.jme3.audio.openal;

import com.jme3.audio.AudioBuffer;
import com.jme3.audio.AudioData;
import com.jme3.audio.AudioGroup;
import com.jme3.audio.AudioParam;
import com.jme3.audio.AudioRenderer;
import com.jme3.audio.AudioSource;
import com.jme3.audio.AudioSource.Status;
import static com.jme3.audio.openal.AL.*;

import com.jme3.audio.AudioStream;
import com.jme3.audio.BandPassFilter;
import com.jme3.audio.Environment;
import com.jme3.audio.Filter;
import com.jme3.audio.HeadphoneMode;
import com.jme3.audio.HighPassFilter;
import com.jme3.audio.Listener;
import com.jme3.audio.ListenerParam;
import com.jme3.audio.LowPassFilter;
import com.jme3.math.Vector3f;
import com.jme3.util.BufferUtils;
import com.jme3.util.NativeObjectManager;
import com.jme3.util.TempVars;

import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * ALAudioRenderer is the backend implementation for OpenAL audio rendering.
 */
public class ALAudioRenderer implements AudioRenderer, Runnable {

    private static final Logger logger = Logger.getLogger(ALAudioRenderer.class.getName());

    private static final String THREAD_NAME = "jME3 Audio Decoder";

    private final NativeObjectManager objManager = new NativeObjectManager();
    // The buffers of all streams, which NativeObjectManager can't manage
    // because each stream has several.
    private final Set<StreamBuffers> streamBuffers = new HashSet<>();
    private final ReferenceQueue<AudioStream> unusedStreams = new ReferenceQueue<>();
    // When multiplied by STREAMING_BUFFER_COUNT, will equal 44100 * 2 * 2
    // which is exactly 1 second of audio.
    private static final int BUFFER_SIZE = 35280;
    private static final int STREAMING_BUFFER_COUNT = 5;
    private static final int MAX_NUM_CHANNELS = 64;

    // Buffers for OpenAL calls
    private IntBuffer ib = BufferUtils.createIntBuffer(1); // Reused for single int operations
    private final FloatBuffer fb = BufferUtils.createVector3Buffer(2); // For listener orientation
    private final ByteBuffer nativeBuf = BufferUtils.createByteBuffer(BUFFER_SIZE); // For streaming data
    private final byte[] arrayBuf = new byte[BUFFER_SIZE]; // Intermediate array buffer for streaming
    private final byte[] decoderBuf = new byte[BUFFER_SIZE]; // The same for the decoder thread

    // Channel management
    private int[] channels; // OpenAL source IDs
    private AudioSource[] channelSources; // jME source associated with each channel
    private StreamQueue[] streamQueues; // Queued buffers of each channel that plays a stream
    private float[] playbackTimes; // Last known playback time of each channel, in seconds
    private ChannelMix[] channelMixes; // How the source of each channel is changed by its surroundings
    private int nextChannelIndex = 0; // Next available channel index
    private final ArrayDeque<Integer> freeChannels = new ArrayDeque<>(); // Pool of freed channels

    // Listener and environment
    private Listener listener;
    private Environment environment;
    private int reverbFx = -1; // EFX reverb effect ID
    private int reverbFxSlot = -1; // EFX effect slot ID

    // State and capabilities
    private boolean audioDisabled = false;
    private boolean supportEfx = false;
    // Filters that have to be attached again to all sources which use them.
    private final List<Filter> changedFilters = new ArrayList<>();
    private final ChannelMix candidateMix = new ChannelMix(); // Used to compare sounds
    private boolean supportPauseDevice = false;
    private boolean supportDisconnect = false;
    private boolean devicePaused = false;
    private boolean supportDirectChannels = false;
    // Whether the sound is rendered for headphones, which stereo sounds don't need.
    private boolean renderingForHeadphones = false;
    private static final int AL_DIRECT_CHANNELS_SOFT = 0x1033;

    // Sounds that are playing or paused without a channel, because all of them
    // are needed for more important ones or because the device is lost.
    private final List<VirtualSound> virtualSounds = new ArrayList<>();
    // Whether the device was lost and has to be opened again.
    private boolean deviceLost;
    private int updatesUntilRestart;
    private boolean restartFailed;
    // Whether there is a new device on which the sounds can continue.
    private boolean deviceReopened;
    private static final int RESTART_INTERVAL = 20; // Number of updates, 1 second

    // Update thread
    private static final float UPDATE_RATE = 0.05f; // Update streaming sources every 50ms
    private final Thread decoderThread = new Thread(this, THREAD_NAME);
    private volatile boolean stopDecoderThread = false;
    private final Object decoderSignal = new Object();
    private boolean decoderNeeded; // Whether a stream needs more data now, guarded by decoderSignal
    private final Object threadLock = new Object(); // Lock for thread safety

    // OpenAL API interfaces
    private final AL al;
    private final ALC alc;
    private final EFX efx;

    /**
     * Creates a new ALAudioRenderer instance.
     *
     * @param al  The OpenAL interface.
     * @param alc The OpenAL Context interface.
     * @param efx The OpenAL Effects Extension interface.
     */
    public ALAudioRenderer(AL al, ALC alc, EFX efx) {
        this.al = al;
        this.alc = alc;
        this.efx = efx;
    }

    /**
     * Opens the audio device and creates the context.
     *
     * @param failureLevel How to log that this isn't possible.
     * @return True if there is a context.
     */
    private boolean createContext(Level failureLevel) {
        try {
            if (!alc.isCreated()) {
                alc.createALC();
            }
        } catch (Exception ex) {
            logger.log(failureLevel, "Failed to load audio library (OpenAL). Audio will be disabled.", ex);
            return false;
        }
        // The native implementations don't throw exceptions.
        return alc.isCreated();
    }

    /**
     * Creates the OpenAL objects that belong to the context.
     */
    private void initOpenAL() {
        enumerateAvailableChannels();

        printAudioRendererInfo();

        // Check for specific ALC extensions
        supportPauseDevice = alc.alcIsExtensionPresent("ALC_SOFT_pause_device");
        if (!supportPauseDevice) {
            logger.log(Level.WARNING, "Pausing audio device not supported (ALC_SOFT_pause_device).");
        }
        supportDisconnect = alc.alcIsExtensionPresent("ALC_EXT_disconnect");
        if (!supportDisconnect) {
            logger.log(Level.INFO, "Device disconnect detection not supported (ALC_EXT_disconnect).");
        }

        supportDirectChannels = (" " + al.alGetString(AL_EXTENSIONS) + " ").contains(" AL_SOFT_direct_channels ");
        renderingForHeadphones = alc.isRenderingForHeadphones();

        initEfx();
    }

    private void printAudioRendererInfo() {
        final String deviceName = alc.alcGetString(ALC.ALC_DEVICE_SPECIFIER);

        logger.log(Level.INFO, "Audio Renderer Information\n"
                        + " * Device: {0}\n"
                        + " * Vendor: {1}\n"
                        + " * Renderer: {2}\n"
                        + " * Version: {3}\n"
                        + " * Supported channels: {4}\n"
                        + " * ALC extensions: {5}\n"
                        + " * AL extensions: {6}",
                new Object[] {
                        deviceName,
                        al.alGetString(AL_VENDOR),
                        al.alGetString(AL_RENDERER),
                        al.alGetString(AL_VERSION),
                        channels.length,
                        alc.alcGetString(ALC.ALC_EXTENSIONS),
                        al.alGetString(AL_EXTENSIONS)
                });
    }

    /**
     * Generates OpenAL sources to determine the maximum number supported.
     */
    private void enumerateAvailableChannels() {
        // Find maximum # of sources supported by this implementation
        ArrayList<Integer> channelList = new ArrayList<>();
        for (int i = 0; i < MAX_NUM_CHANNELS; i++) {
            int sourceId = al.alGenSources();
            if (al.alGetError() != 0) {
                break;
            } else {
                channelList.add(sourceId);
            }
        }

        channels = new int[channelList.size()];
        for (int i = 0; i < channels.length; i++) {
            channels[i] = channelList.get(i);
        }

        ib = BufferUtils.createIntBuffer(channels.length);
        channelSources = new AudioSource[channels.length];
        streamQueues = new StreamQueue[channels.length];
        playbackTimes = new float[channels.length];
        channelMixes = new ChannelMix[channels.length];
        for (int i = 0; i < channels.length; i++) {
            channelMixes[i] = new ChannelMix();
        }
    }

    /**
     * Initializes the EFX extension if supported.
     */
    private void initEfx() {
        supportEfx = alc.alcIsExtensionPresent("ALC_EXT_EFX");
        if (supportEfx) {
            ib.clear().limit(1);
            alc.alcGetInteger(EFX.ALC_EFX_MAJOR_VERSION, ib, 1);
            int majorVersion = ib.get(0);

            ib.clear().limit(1);
            alc.alcGetInteger(EFX.ALC_EFX_MINOR_VERSION, ib, 1);
            int minorVersion = ib.get(0);
            logger.log(Level.INFO, "Audio effect extension version: {0}.{1}", new Object[]{majorVersion, minorVersion});

            ib.clear().limit(1);
            alc.alcGetInteger(EFX.ALC_MAX_AUXILIARY_SENDS, ib, 1);
            int maxAuxSends = ib.get(0);
            logger.log(Level.INFO, "Audio max auxiliary sends: {0}", maxAuxSends);

            // 1. Create reverb effect slot
            ib.clear().limit(1);
            efx.alGenAuxiliaryEffectSlots(1, ib);
            reverbFxSlot = ib.get(0);

            // 2. Create reverb effect
            ib.clear().limit(1);
            efx.alGenEffects(1, ib);
            reverbFx = ib.get(0);

            // 3. Configure effect type
            efx.alEffecti(reverbFx, EFX.AL_EFFECT_TYPE, EFX.AL_EFFECT_REVERB);

            // 4. attach reverb effect to effect slot
            efx.alAuxiliaryEffectSloti(reverbFxSlot, EFX.AL_EFFECTSLOT_EFFECT, reverbFx);

        } else {
            logger.log(Level.WARNING, "OpenAL EFX not available! Audio effects won't work.");
        }
    }

    /**
     * Destroys the OpenAL context, deleting sources, buffers, filters, and effects.
     */
    private void destroyOpenAL() {
        if (audioDisabled) {
            return; // Nothing to destroy if context wasn't created
        }

        // Stops channels and detaches buffers/filters
        for (int i = 0; i < channelSources.length; i++) {
            if (channelSources[i] != null) {
                clearChannel(i);
            }
        }

        // delete channel-based sources
        ib.clear();
        ib.put(channels);
        ib.flip();
        al.alDeleteSources(channels.length, ib);

        // Delete audio buffers and filters managed by NativeObjectManager
        objManager.deleteAllObjects(this);

        for (StreamBuffers buffers : streamBuffers) {
            deleteStreamBuffers(buffers);
            AudioStream stream = buffers.get();
            if (stream != null) {
                stream.resetObject();
            }
        }
        streamBuffers.clear();

        // Delete EFX objects if they were created
        if (supportEfx) {
            for (ChannelMix mix : channelMixes) {
                deleteFilter(mix.dryFilter);
                deleteFilter(mix.reverbFilter);
            }
            if (reverbFx != -1) {
                ib.clear().limit(1);
                ib.put(0, reverbFx);
                efx.alDeleteEffects(1, ib);
                reverbFx = -1;
            }

            if (reverbFxSlot != -1) {
                ib.clear().limit(1);
                ib.put(0, reverbFxSlot);
                efx.alDeleteAuxiliaryEffectSlots(1, ib);
                reverbFxSlot = -1;
            }
        }

        channels = null; // Force re-enumeration
        channelSources = null;
        streamQueues = null;
        playbackTimes = null;
        freeChannels.clear();
        nextChannelIndex = 0;

        alc.destroyALC();
        logger.info("OpenAL context destroyed.");
    }

    /**
     * Initializes the OpenAL context, enumerates channels, checks capabilities,
     * and starts the audio decoder thread.
     */
    @Override
    public void initialize() {
        if (decoderThread.isAlive()) {
            throw new IllegalStateException("Initialize already called");
        }

        // Initialize OpenAL context.
        if (!createContext(Level.SEVERE)) {
            audioDisabled = true;
            logger.warning("Audio Disabled. Cannot start decoder thread.");
            return;
        }
        initOpenAL();

        // Initialize decoder thread.
        // Set high priority to avoid buffer starvation.
        decoderThread.setDaemon(true);
        decoderThread.setPriority(Thread.NORM_PRIORITY + 1);
        decoderThread.start();
    }

    /**
     * Checks if the audio thread has terminated unexpectedly.
     * @throws IllegalStateException if the decoding thread is terminated.
     */
    private void checkDead() {
        if (decoderThread.getState() == Thread.State.TERMINATED) {
            throw new IllegalStateException("Decoding thread is terminated");
        }
    }

    /**
     * Main loop for the audio decoder thread. Updates streaming sources.
     */
    @Override
    public void run() {
        long updateRateNanos = (long) (UPDATE_RATE * 1_000_000_000);
        boolean openDevice;
        mainloop:
        while (true) {
            long startTime = System.nanoTime();

            if (Thread.interrupted() || stopDecoderThread) {
                logger.fine("Audio decoder thread interrupted, exiting.");
                break;
            }

            synchronized (threadLock) {
                openDevice = checkDevice();
                updateInDecoderThread(UPDATE_RATE);
            }
            if (openDevice) {
                reopenDevice();
            }
            if (alc.followDefaultDevice()) {
                synchronized (threadLock) {
                    updateDirectChannels();
                }
            }
            decodeStreams();

            // Sleep to maintain the desired update rate
            try {
                waitUntil(startTime + updateRateNanos);
            } catch (InterruptedException ex) {
                logger.fine("Audio decoder thread interrupted during sleep, exiting.");
                break mainloop;
            }
        }
        logger.fine("Audio decoder thread finished.");
    }

    /**
     * Waits until the given time or until a stream needs data.
     */
    private void waitUntil(long nanoTime) throws InterruptedException {
        synchronized (decoderSignal) {
            long remaining;
            while (!decoderNeeded && (remaining = nanoTime - System.nanoTime()) > 0) {
                decoderSignal.wait(remaining / 1_000_000L + 1);
            }
            decoderNeeded = false;
        }
    }

    /**
     * Shuts down the audio decoder thread and destroys the OpenAL context.
     */
    @Override
    public void cleanup() {
        // kill audio thread
        if (decoderThread.isAlive()) {
            stopDecoderThread = true;
            decoderThread.interrupt();
            try {
                decoderThread.join();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt(); // Re-interrupt thread
                logger.log(Level.WARNING, "Interrupted while waiting for audio thread to finish.", ex);
            }
        }

        // Destroy OpenAL context
        destroyOpenAL();
        if (deviceReopened) {
            alc.destroyALC();
            deviceReopened = false;
        }
    }

    /**
     * Updates an OpenAL filter object based on the jME Filter properties.
     * Generates the AL filter ID if necessary.
     * @param f The Filter object.
     */
    private void updateFilter(Filter f) {
        int id = f.getId();
        if (id == -1) {
            // Generate OpenAL filter ID
            ib.clear().limit(1);
            efx.alGenFilters(1, ib);
            id = ib.get(0);
            f.setId(id);

            objManager.registerObject(f);
        }

        if (f instanceof LowPassFilter) {
            LowPassFilter lowPass = (LowPassFilter) f;
            efx.alFilteri(id, EFX.AL_FILTER_TYPE, EFX.AL_FILTER_LOWPASS);
            efx.alFilterf(id, EFX.AL_LOWPASS_GAIN, lowPass.getVolume());
            efx.alFilterf(id, EFX.AL_LOWPASS_GAINHF, lowPass.getHighFreqVolume());

        } else if (f instanceof HighPassFilter) {
            HighPassFilter highPass = (HighPassFilter) f;
            efx.alFilteri(id, EFX.AL_FILTER_TYPE, EFX.AL_FILTER_HIGHPASS);
            efx.alFilterf(id, EFX.AL_HIGHPASS_GAIN, highPass.getVolume());
            efx.alFilterf(id, EFX.AL_HIGHPASS_GAINLF, highPass.getLowFreqVolume());

        } else if (f instanceof BandPassFilter) {
            BandPassFilter bandPass = (BandPassFilter) f;
            efx.alFilteri(id, EFX.AL_FILTER_TYPE, EFX.AL_FILTER_BANDPASS);
            efx.alFilterf(id, EFX.AL_BANDPASS_GAIN, bandPass.getVolume());
            efx.alFilterf(id, EFX.AL_BANDPASS_GAINHF, bandPass.getHighFreqVolume());
            efx.alFilterf(id, EFX.AL_BANDPASS_GAINLF, bandPass.getLowFreqVolume());

        } else {
            throw new UnsupportedOperationException("Unsupported filter type: " + f.getClass().getName());
        }

        f.clearUpdateNeeded();
    }

    /**
     * Gets the current playback time (in seconds) for a source.
     * For streams, includes the time represented by already processed buffers.
     * @param src The audio source.
     * @return The playback time in seconds, or 0 if not playing or invalid.
     */
    @Override
    public float getSourcePlaybackTime(AudioSource src) {
        checkDead();
        synchronized (threadLock) {
            VirtualSound virtual = findVirtualSound(src);
            if (virtual != null) {
                return virtual.time;
            }
            if (audioDisabled) {
                return 0;
            }

            if (src.getChannel() < 0) {
                return 0; // Not playing or invalid state
            }

            return getChannelPlaybackTime(src.getChannel(), src.getAudioData());
        }
    }

    private float getChannelPlaybackTime(int index, AudioData data) {
        if (data == null) {
            return 0; // No audio data
        }
        int byteOffset = al.alGetSourcei(channels[index], AL_BYTE_OFFSET);
        StreamQueue queue = streamQueues[index];
        int playbackOffsetBytes = queue == null ? byteOffset : queue.getPosition(byteOffset);

        int bytesPerSecond = getBytesPerSecond(data);
        if (bytesPerSecond <= 0) {
            logger.warning("Invalid bytesPerSecond calculated for source. Cannot get playback time.");
            return 0; // Avoid division by zero
        }

        return (float) playbackOffsetBytes / bytesPerSecond;
    }

    /**
     * E.g. for 44100 source with 2 channels and 16 bits per sample:
     * (44100 * 2 * 16 / 8) = 176400
     */
    private static int getBytesPerSecond(AudioData data) {
        return data.getSampleRate() * data.getChannels() * data.getBitsPerSample() / 8;
    }

    /**
     * Updates a specific parameter for an audio source on its assigned channel.
     * @param src The audio source.
     * @param param The parameter to update.
     */
    @Override
    public void updateSourceParam(AudioSource src, AudioParam param) {
        checkDead();
        synchronized (threadLock) {
            VirtualSound virtual = findVirtualSound(src);
            if (virtual != null && param == AudioParam.TimeOffset) {
                virtual.time = src.getTimeOffset();
            }
            if (virtual != null || audioDisabled) {
                // It gets the current parameters together with a channel.
                return;
            }

            int channel = src.getChannel();
            // Parameter updates only make sense if the source is associated with a channel
            // and hasn't been stopped (which would set channel to -1).
            if (channel < 0) {
                // This can happen due to race conditions if a source stops playing
                // right as a parameter update is requested from another thread.
                if (logger.isLoggable(Level.FINE)) {
                    logger.log(Level.FINE, "Ignoring parameter update for source {0} as it's not validly associated with channel {1}.",
                            new Object[]{src, channel});
                }
                return;
            }

            int sourceId = channels[channel];

            switch (param) {
                case Position:
                    if (src.isPositional()) {
                        Vector3f pos = src.getPosition();
                        al.alSource3f(sourceId, AL_POSITION, pos.x, pos.y, pos.z);
                    }
                    break;

                case Velocity:
                    if (src.isPositional()) {
                        Vector3f vel = src.getVelocity();
                        al.alSource3f(sourceId, AL_VELOCITY, vel.x, vel.y, vel.z);
                    }
                    break;

                case MaxDistance:
                    if (src.isPositional()) {
                        al.alSourcef(sourceId, AL_MAX_DISTANCE, src.getMaxDistance());
                    }
                    break;

                case RefDistance:
                    if (src.isPositional()) {
                        al.alSourcef(sourceId, AL_REFERENCE_DISTANCE, src.getRefDistance());
                    }
                    break;

                case IsPositional:
                    applySourcePositionalState(channel, src);
                    break;

                case Direction:
                    if (src.isDirectional()) {
                        Vector3f dir = src.getDirection();
                        al.alSource3f(sourceId, AL_DIRECTION, dir.x, dir.y, dir.z);
                    }
                    break;

                case InnerAngle:
                    if (src.isDirectional()) {
                        al.alSourcef(sourceId, AL_CONE_INNER_ANGLE, src.getInnerAngle());
                    }
                    break;

                case OuterAngle:
                    if (src.isDirectional()) {
                        al.alSourcef(sourceId, AL_CONE_OUTER_ANGLE, src.getOuterAngle());
                    }
                    break;

                case IsDirectional:
                    applySourceDirectionalState(sourceId, src);
                    break;

                case DryFilter:
                    applySourceDryFilter(channel, src);
                    break;

                case ReverbFilter:
                    if (src.isPositional()) {
                        applySourceReverbFilter(channel, src);
                    }
                    break;

                case ReverbEnabled:
                    if (supportEfx && src.isPositional()) {
                        if (!src.isReverbEnabled()) {
                            al.alSource3i(sourceId, EFX.AL_AUXILIARY_SEND_FILTER, 0, 0, EFX.AL_FILTER_NULL);
                        } else {
                            applySourceReverbFilter(channel, src);
                        }
                    }
                    break;

                case Looping:
                    applySourceLooping(sourceId, src, false);
                    break;

                case Volume:
                    applySourceVolume(channel, src);
                    break;

                case Pitch:
                    al.alSourcef(sourceId, AL_PITCH, src.getPitch());
                    break;

                case TimeOffset:
                    applyTimeOffset(channel, src);
                    break;

                default:
                    logger.log(Level.WARNING, "Unhandled source parameter update: {0}", param);
                    break;
            }
        }
    }

    /**
     * Applies all parameters from the AudioSource to a channel.
     * Used when initially playing a source or instance.
     *
     * @param index        The channel.
     * @param src          The jME AudioSource.
     * @param forceNonLoop If true, looping will be disabled regardless of source setting (used for instances).
     */
    private void setSourceParams(int index, AudioSource src, boolean forceNonLoop) {
        int sourceId = channels[index];
        channelMixes[index].update(src);

        applySourceVolume(index, src);
        al.alSourcef(sourceId, AL_PITCH, src.getPitch());
        if (src.getAudioData() instanceof AudioBuffer) {
            // Streams are already at their time offset.
            al.alSourcef(sourceId, AL_SEC_OFFSET, src.getTimeOffset());
        }

        applySourceLooping(sourceId, src, forceNonLoop);
        applySourceDirectChannels(sourceId, src);
        applySourcePositionalState(index, src);
        applySourceDirectionalState(sourceId, src);
        applySourceDryFilter(index, src);
    }

    // --- Source Parameter Helper Methods ---

    /**
     * Applies the filters that were changed since they were attached.
     */
    private void applyChangedFilters() {
        if (!supportEfx) {
            return;
        }

        for (AudioSource src : channelSources) {
            if (src != null) {
                addIfChanged(src.getDryFilter());
                addIfChanged(src.getReverbFilter());
            }
        }
        if (changedFilters.isEmpty()) {
            return;
        }

        // Several sources can have the same filter, and OpenAL copies it to each of them.
        for (int i = 0; i < channels.length; i++) {
            AudioSource src = channelSources[i];
            if (src == null) {
                continue;
            }
            if (changedFilters.contains(src.getDryFilter())) {
                applySourceDryFilter(i, src);
            }
            if (src.isPositional() && src.isReverbEnabled() && changedFilters.contains(src.getReverbFilter())) {
                applySourceReverbFilter(i, src);
            }
        }
        changedFilters.clear();
    }

    private void addIfChanged(Filter filter) {
        if (filter != null && filter.isUpdateNeeded() && !changedFilters.contains(filter)) {
            changedFilters.add(filter);
        }
    }

    /**
     * Stereo music is made for both ears already. It shouldn't sound as if it
     * came from speakers in front of the listener.
     */
    private void applySourceDirectChannels(int sourceId, AudioSource src) {
        if (supportDirectChannels) {
            boolean direct = renderingForHeadphones && src.getAudioData().getChannels() == 2;
            al.alSourcei(sourceId, AL_DIRECT_CHANNELS_SOFT, direct ? AL_TRUE : AL_FALSE);
        }
    }

    @Override
    public void setHeadphoneMode(HeadphoneMode mode) {
        synchronized (threadLock) {
            alc.setHeadphoneMode(mode);
            updateDirectChannels();
        }
    }

    private void updateDirectChannels() {
        if (audioDisabled || channels == null) {
            return;
        }

        renderingForHeadphones = alc.isRenderingForHeadphones();
        for (int i = 0; i < channels.length; i++) {
            if (channelSources[i] != null) {
                applySourceDirectChannels(channels[i], channelSources[i]);
            }
        }
    }

    @Override
    public boolean isRenderingForHeadphones() {
        synchronized (threadLock) {
            return !audioDisabled && channels != null && alc.isRenderingForHeadphones();
        }
    }

    private void applySourceVolume(int index, AudioSource src) {
        al.alSourcef(channels[index], AL_GAIN, getMixedVolume(index, src));
    }

    private float getMixedVolume(int index, AudioSource src) {
        ChannelMix mix = channelMixes[index];
        float volume = src.getVolume() * mix.volume;
        // Otherwise the filter does it, and only for the direct sound.
        return supportEfx ? volume : volume * mix.getDryVolume();
    }

    /**
     * Applies what changed in the group of a source and between it and the listener.
     */
    private void updateMix(int index, AudioSource src) {
        ChannelMix mix = channelMixes[index];
        if (mix.update(src)) {
            applySourceVolume(index, src);
            applySourceDryFilter(index, src);
            if (src.isPositional() && src.isReverbEnabled()) {
                applySourceReverbFilter(index, src);
            }
        }
    }

    private void applySourceDryFilter(int index, AudioSource src) {
        if (supportEfx) {
            ChannelMix mix = channelMixes[index];
            int filterId = getMixedFilter(src.getDryFilter(), mix.dryFilter,
                    mix.getDryVolume(), mix.getDryHighFreqVolume());
            // NOTE: must re-attach filter for changes to apply.
            al.alSourcei(channels[index], EFX.AL_DIRECT_FILTER, filterId);
        }
    }

    private void applySourceReverbFilter(int index, AudioSource src) {
        if (supportEfx) {
            ChannelMix mix = channelMixes[index];
            int filterId = getMixedFilter(src.getReverbFilter(), mix.reverbFilter,
                    mix.getReverbVolume(), mix.getReverbHighFreqVolume());
            al.alSource3i(channels[index], EFX.AL_AUXILIARY_SEND_FILTER, reverbFxSlot, 0, filterId);
        }
    }

    /**
     * Combines the filter of a source with other changes of its sound.
     *
     * @param filter         The filter of the source, or null.
     * @param mixed          The filter to use if there is something to combine.
     * @param volume         How much to reduce the volume.
     * @param highFreqVolume How much to reduce high frequencies in addition.
     * @return The ID of the OpenAL filter.
     */
    private int getMixedFilter(Filter filter, BandPassFilter mixed, float volume, float highFreqVolume) {
        if (filter != null && filter.isUpdateNeeded()) {
            // Other sources with this filter need it again, too.
            addIfChanged(filter);
            updateFilter(filter);
        }
        if (volume == 1f && highFreqVolume == 1f) {
            return filter == null ? EFX.AL_FILTER_NULL : filter.getId();
        }

        float lowFreqVolume = 1f;
        if (filter instanceof LowPassFilter) {
            volume *= ((LowPassFilter) filter).getVolume();
            highFreqVolume *= ((LowPassFilter) filter).getHighFreqVolume();
        } else if (filter instanceof HighPassFilter) {
            volume *= ((HighPassFilter) filter).getVolume();
            lowFreqVolume = ((HighPassFilter) filter).getLowFreqVolume();
        } else if (filter instanceof BandPassFilter) {
            volume *= ((BandPassFilter) filter).getVolume();
            highFreqVolume *= ((BandPassFilter) filter).getHighFreqVolume();
            lowFreqVolume = ((BandPassFilter) filter).getLowFreqVolume();
        }
        mixed.setVolume(volume);
        mixed.setHighFreqVolume(highFreqVolume);
        mixed.setLowFreqVolume(lowFreqVolume);
        updateFilter(mixed);
        return mixed.getId();
    }

    private void applySourceLooping(int sourceId, AudioSource src, boolean forceNonLoop) {
        boolean looping = !forceNonLoop && src.isLooping();
        // Streams handle looping internally by rewinding, not via AL_LOOPING.
        if (src.getAudioData() instanceof AudioStream) {
            looping = false;
        }
        al.alSourcei(sourceId, AL_LOOPING, looping ? AL_TRUE : AL_FALSE);
    }

    /** Sets AL_SOURCE_RELATIVE and applies position/velocity/distance accordingly */
    private void applySourcePositionalState(int index, AudioSource src) {
        int sourceId = channels[index];
        if (src.isPositional()) {
            // Play in world space: absolute position/velocity
            Vector3f pos = src.getPosition();
            Vector3f vel = src.getVelocity();
            al.alSource3f(sourceId, AL_POSITION, pos.x, pos.y, pos.z);
            al.alSource3f(sourceId, AL_VELOCITY, vel.x, vel.y, vel.z);
            al.alSourcef(sourceId, AL_REFERENCE_DISTANCE, src.getRefDistance());
            al.alSourcef(sourceId, AL_MAX_DISTANCE, src.getMaxDistance());
            al.alSourcei(sourceId, AL_SOURCE_RELATIVE, AL_FALSE);

            if (supportEfx) {
                if (!src.isReverbEnabled()) {
                    al.alSource3i(sourceId, EFX.AL_AUXILIARY_SEND_FILTER, 0, 0, EFX.AL_FILTER_NULL);
                } else {
                    applySourceReverbFilter(index, src);
                }
            }
        } else {
            // Play in headspace: relative to listener, fixed position/velocity
            al.alSource3f(sourceId, AL_POSITION, 0, 0, 0);
            al.alSource3f(sourceId, AL_VELOCITY, 0, 0, 0);
            al.alSourcei(sourceId, AL_SOURCE_RELATIVE, AL_TRUE);

            // Disable reverb send for non-positional sounds
            if (supportEfx) {
                al.alSource3i(sourceId, EFX.AL_AUXILIARY_SEND_FILTER, 0, 0, EFX.AL_FILTER_NULL);
            }
        }
    }

    /** Sets cone angles/gain based on whether the source is directional */
    private void applySourceDirectionalState(int sourceId, AudioSource src) {
        if (src.isDirectional()) {
            Vector3f dir = src.getDirection();
            al.alSource3f(sourceId, AL_DIRECTION, dir.x, dir.y, dir.z);
            al.alSourcef(sourceId, AL_CONE_INNER_ANGLE, src.getInnerAngle());
            al.alSourcef(sourceId, AL_CONE_OUTER_ANGLE, src.getOuterAngle());
            al.alSourcef(sourceId, AL_CONE_OUTER_GAIN, 0);
        } else {
            // Omnidirectional: 360 degree cone, full gain
            al.alSourcef(sourceId, AL_CONE_INNER_ANGLE, 360f);
            al.alSourcef(sourceId, AL_CONE_OUTER_ANGLE, 360f);
            al.alSourcef(sourceId, AL_CONE_OUTER_GAIN, 1f);
        }
    }

    /**
     * Updates a specific parameter for the listener.
     *
     * @param listener The listener object.
     * @param param    The parameter to update.
     */
    @Override
    public void updateListenerParam(Listener listener, ListenerParam param) {
        checkDead();
        // Check if this listener is the active one
        if (this.listener != listener) {
            logger.warning("updateListenerParam called on inactive listener.");
            return;
        }

        synchronized (threadLock) {
            if (audioDisabled) {
                return;
            }

            switch (param) {
                case Position:
                    applyListenerPosition(listener);
                    break;
                case Rotation:
                    applyListenerRotation(listener);
                    break;
                case Velocity:
                    applyListenerVelocity(listener);
                    break;
                case Volume:
                    applyListenerVolume(listener);
                    break;
                default:
                    logger.log(Level.WARNING, "Unhandled listener parameter: {0}", param);
                    break;
            }
        }
    }

    /**
     * Applies all parameters from the listener object to OpenAL.
     * @param listener The listener object.
     */
    private void setListenerParams(Listener listener) {
        applyListenerPosition(listener);
        applyListenerRotation(listener);
        applyListenerVelocity(listener);
        applyListenerVolume(listener);
    }

    // --- Listener Parameter Helper Methods ---

    private void applyListenerPosition(Listener listener) {
        Vector3f pos = listener.getLocation();
        al.alListener3f(AL_POSITION, pos.x, pos.y, pos.z);
    }

    private void applyListenerRotation(Listener listener) {
        TempVars vars = TempVars.get();
        Vector3f dir = listener.getDirection(vars.vect1);
        Vector3f up = listener.getUp(vars.vect2);
        // Use the shared FloatBuffer fb
        fb.rewind();
        fb.put(dir.x).put(dir.y).put(dir.z);
        fb.put(up.x).put(up.y).put(up.z);
        fb.flip();
        al.alListener(AL_ORIENTATION, fb);
        vars.release();
    }

    private void applyListenerVelocity(Listener listener) {
        Vector3f vel = listener.getVelocity();
        al.alListener3f(AL_VELOCITY, vel.x, vel.y, vel.z);
    }

    private void applyListenerVolume(Listener listener) {
        al.alListenerf(AL_GAIN, listener.getVolume());
    }

    private int newChannel() {
        if (!freeChannels.isEmpty()) {
            return freeChannels.removeFirst();
        } else if (nextChannelIndex < channels.length) {
            return nextChannelIndex++;
        } else {
            return -1;
        }
    }

    private void freeChannel(int index) {
        if (index == nextChannelIndex - 1) {
            nextChannelIndex--;
        } else {
            freeChannels.add(index);
        }
    }

    /**
     * Configures the global reverb effect based on the Environment settings.
     * @param env The Environment object.
     */
    @Override
    public void setEnvironment(Environment env) {
        checkDead();
        synchronized (threadLock) {
            this.environment = env;
            if (audioDisabled || !supportEfx) {
                return;
            }

            // Apply reverb properties from the Environment object
            efx.alEffectf(reverbFx, EFX.AL_REVERB_DENSITY, env.getDensity());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_DIFFUSION, env.getDiffusion());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_GAIN, env.getGain());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_GAINHF, env.getGainHf());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_DECAY_TIME, env.getDecayTime());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_DECAY_HFRATIO, env.getDecayHFRatio());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_REFLECTIONS_GAIN, env.getReflectGain());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_REFLECTIONS_DELAY, env.getReflectDelay());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_LATE_REVERB_GAIN, env.getLateReverbGain());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_LATE_REVERB_DELAY, env.getLateReverbDelay());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_AIR_ABSORPTION_GAINHF, env.getAirAbsorbGainHf());
            efx.alEffectf(reverbFx, EFX.AL_REVERB_ROOM_ROLLOFF_FACTOR, env.getRoomRolloffFactor());
            efx.alEffecti(reverbFx, EFX.AL_REVERB_DECAY_HFLIMIT, env.isDecayHfLimit() ? AL_TRUE : AL_FALSE);

            // (Re)attach the configured reverb effect to the slot
            efx.alAuxiliaryEffectSloti(reverbFxSlot, EFX.AL_EFFECTSLOT_EFFECT, reverbFx);
        }
    }

    /**
     * Reads the next part of a stream. Unlike everything else, the decoder
     * thread does this without holding the lock, because it takes long enough
     * to delay a frame.
     *
     * @param queue  The queue for which the part is meant.
     * @param target Where to store it.
     * @return The number of bytes, 0 at the end of the stream or if the queue isn't used anymore.
     */
    private static int readNextPart(StreamQueue queue, byte[] target) {
        AudioStream stream = queue.stream;
        synchronized (stream) {
            if (queue.closed) {
                return 0;
            }

            queue.nextPosition = stream.getUnqueuedBufferBytes();
            int size = readUntilFull(stream, target);
            if (size == 0 && queue.src.isLooping() && stream.isSeekable()) {
                stream.setTime(0);
                queue.nextPosition = 0;
                size = readUntilFull(stream, target);
            }
            stream.setUnqueuedBufferBytes(queue.nextPosition + size);
            return size;
        }
    }

    private static int readUntilFull(AudioStream stream, byte[] target) {
        int totalBytesRead = 0;
        while (totalBytesRead < target.length) {
            int bytesRead = stream.readSamples(target, totalBytesRead, target.length - totalBytesRead);
            if (bytesRead <= 0) {
                break;
            }
            totalBytesRead += bytesRead;
        }
        return totalBytesRead;
    }

    /**
     * Queues the part of a stream that was read last.
     *
     * @param queue The queue, which has an unused buffer.
     * @param data  The part.
     * @param size  Its size in bytes.
     */
    private void queueNextPart(StreamQueue queue, byte[] data, int size) {
        nativeBuf.clear();
        nativeBuf.put(data, 0, size);
        nativeBuf.flip();

        int bufferId = queue.unusedBuffers.remove();
        al.alBufferData(bufferId, getOpenALFormat(queue.stream), nativeBuf, size, queue.stream.getSampleRate());

        ib.clear().limit(1);
        ib.put(0, bufferId);
        al.alSourceQueueBuffers(queue.sourceId, 1, ib);
        queue.add(size);
    }

    /**
     * Removes the buffers that were played from the queue of a stream.
     */
    private void unqueuePlayedBuffers(StreamQueue queue) {
        int processed = al.alGetSourcei(queue.sourceId, AL_BUFFERS_PROCESSED);
        for (int i = 0; i < processed; i++) {
            ib.clear().limit(1);
            al.alSourceUnqueueBuffers(queue.sourceId, 1, ib);
            queue.remove(ib.get(0));
        }
    }

    /**
     * Fills the unused buffers of all streams, those of the stream that would
     * run out first at the beginning. Called from the decoder thread without the lock.
     */
    private void decodeStreams() {
        Set<StreamQueue> finished = new HashSet<>();
        while (!stopDecoderThread) {
            StreamQueue queue;
            synchronized (threadLock) {
                queue = findShortestQueue(finished);
                if (queue == null) {
                    return;
                }
                queue.decoding = true;
            }

            int size = 0;
            try {
                size = readNextPart(queue, decoderBuf);
            } catch (RuntimeException ex) {
                logger.log(Level.WARNING, "Can't read the stream of " + queue.src, ex);
            }

            synchronized (threadLock) {
                queue.decoding = false;
                if (size == 0) {
                    finished.add(queue);
                } else if (!queue.closed) {
                    continueStream(queue, size);
                }
            }
        }
    }

    private StreamQueue findShortestQueue(Set<StreamQueue> finished) {
        if (audioDisabled) {
            return null;
        }

        StreamQueue shortest = null;
        for (StreamQueue queue : streamQueues) {
            if (queue != null && !queue.unusedBuffers.isEmpty() && !finished.contains(queue)
                    && (shortest == null || queue.unusedBuffers.size() > shortest.unusedBuffers.size())) {
                shortest = queue;
            }
        }
        return shortest;
    }

    private void continueStream(StreamQueue queue, int size) {
        boolean starved = queue.src.getStatus() == Status.Playing
                && convertStatus(al.alGetSourcei(queue.sourceId, AL_SOURCE_STATE)) == Status.Stopped;
        if (starved) {
            // They would be played again.
            unqueuePlayedBuffers(queue);
        }
        queueNextPart(queue, decoderBuf, size);
        if (starved) {
            logger.log(Level.WARNING, "Buffer starvation detected for stream {0}. Restarting playback.", queue.src);
            al.alSourcePlay(queue.sourceId);
        }
    }

    /**
     * Queues the beginning of a stream. The decoder thread adds the rest.
     */
    private void attachStreamToSource(StreamQueue queue) {
        AudioStream stream = queue.stream;
        int size = readNextPart(queue, arrayBuf);
        if (size == 0 && stream.isSeekable()) {
            // Typically, it finished playing on its own.
            stream.setTime(0);
            size = readNextPart(queue, arrayBuf);
        }

        if (size == 0) {
            if (!stream.isSeekable()) {
                throw new IllegalStateException("No data could be read from the stream."
                        + " It can only be played once, unless it is loaded with the streamCache option"
                        + " set to true.");
            }
            // The sound is empty, so it ends with the next update.
            logger.log(Level.WARNING, "There is nothing to play in the stream of {0}", queue.src);
            return;
        }
        queueNextPart(queue, arrayBuf, size);
        wakeDecoderThread();
    }

    private void wakeDecoderThread() {
        synchronized (decoderSignal) {
            decoderNeeded = true;
            decoderSignal.notifyAll();
        }
    }

    private void attachBufferToSource(int sourceId, AudioBuffer buffer) {
        al.alSourcei(sourceId, AL_BUFFER, buffer.getId());
    }

    private void attachAudioToSource(int index, AudioSource src) {
        AudioData data = src.getAudioData();
        int sourceId = channels[index];
        if (data instanceof AudioBuffer) {
            attachBufferToSource(sourceId, (AudioBuffer) data);
        } else if (data instanceof AudioStream) {
            streamQueues[index] = new StreamQueue(sourceId, src, (AudioStream) data);
            attachStreamToSource(streamQueues[index]);
            playbackTimes[index] = getChannelPlaybackTime(index, data);
        } else {
            throw new UnsupportedOperationException();
        }
    }

    /**
     * Stops the AL source on the channel, detaches buffers and filters,
     * and clears the jME source association. Does NOT free the channel index itself.
     *
     * @param index The channel index to clear.
     */
    private void clearChannel(int index) {
        // make room at this channel
        if (channelSources[index] != null) {
            AudioSource src = channelSources[index];

            int sourceId = channels[index];
            al.alSourceStop(sourceId);

            // For streaming sources, this will clear all queued buffers.
            al.alSourcei(sourceId, AL_BUFFER, 0);

            if (supportEfx) {
                // detach direct filter
                al.alSourcei(sourceId, EFX.AL_DIRECT_FILTER, EFX.AL_FILTER_NULL);

                if (src.isPositional() && src.isReverbEnabled()) {
                    // Detach auxiliary send filter (reverb)
                    al.alSource3i(sourceId, EFX.AL_AUXILIARY_SEND_FILTER, 0, 0, EFX.AL_FILTER_NULL);
                }
            }

            channelSources[index] = null;
            closeStreamQueue(index);
            playbackTimes[index] = 0;
        }
    }

    private void closeStreamQueue(int index) {
        if (streamQueues[index] != null) {
            streamQueues[index].closed = true;
            streamQueues[index] = null;
        }
    }

    private AudioSource.Status convertStatus(int openALState) {
        switch (openALState) {
            case AL_INITIAL:
            case AL_STOPPED:
                return Status.Stopped;
            case AL_PAUSED:
                return Status.Paused;
            case AL_PLAYING:
                return Status.Playing;
            default:
                throw new UnsupportedOperationException("Unrecognized OpenAL state: " + openALState);
        }
    }

    @Override
    public void update(float tpf) {
        synchronized (threadLock) {
            updateInRenderThread(tpf);
        }
    }

    /**
     * Checks the device connection status and closes the device if it is disconnected.
     * Called periodically from the decoder thread.
     *
     * @return True if it is time to open another device.
     */
    private boolean checkDevice() {
        if (deviceLost) {
            updatesUntilRestart--;
            return !deviceReopened && updatesUntilRestart <= 0;
        }

        if (isDeviceDisconnected()) {
            logger.log(Level.WARNING, "Audio device disconnected! Attempting to restart audio renderer...");
            deviceLost = true;
            collectActiveSounds();
            destroyOpenAL();
            audioDisabled = true;
            restartFailed = false;
            return true;
        }

        if (supportDisconnect && !audioDisabled) {
            // The position in a sound is lost together with the device.
            for (int i = 0; i < channels.length; i++) {
                if (channelSources[i] != null) {
                    updatePlaybackTime(i);
                }
            }
        }
        return false;
    }

    private void updatePlaybackTime(int index) {
        float time = getChannelPlaybackTime(index, channelSources[index].getAudioData());
        // OpenAL stops the sources of a lost device, maybe just now, and then they have no position.
        if (convertStatus(al.alGetSourcei(channels[index], AL_SOURCE_STATE)) != Status.Stopped) {
            playbackTimes[index] = time;
        }
    }

    /**
     * Checks if the audio device has been disconnected.
     * Requires ALC_EXT_disconnect extension.
     * @return True if disconnected, false otherwise or if not supported.
     */
    private boolean isDeviceDisconnected() {
        if (audioDisabled || !supportDisconnect) {
            return false;
        }

        ib.clear().limit(1);
        alc.alcGetInteger(ALC.ALC_CONNECTED, ib, 1);
        // Returns 1 if connected, 0 if disconnected.
        return ib.get(0) == 0;
    }

    private void collectActiveSounds() {
        for (int i = 0; i < channels.length; i++) {
            AudioSource src = channelSources[i];
            if (src != null) {
                updatePlaybackTime(i);
                int readPosition = streamQueues[i] == null ? 0 : streamQueues[i].end;
                // The status remains, since the sound will continue.
                virtualSounds.add(new VirtualSound(src, i != src.getChannel(), playbackTimes[i], readPosition));
            }
        }
    }

    /**
     * Opens a device after the previous one was lost. Called from the decoder
     * thread without the lock, because the render thread shouldn't have to
     * wait for it.
     */
    private void reopenDevice() {
        boolean opened = createContext(restartFailed ? Level.FINE : Level.WARNING);
        synchronized (threadLock) {
            deviceReopened = opened;
            if (!opened) {
                restartFailed = true;
                updatesUntilRestart = RESTART_INTERVAL;
            }
        }
    }

    /**
     * Uses the new device, on which the sounds get channels again. Called from
     * the render thread, which owns the positions of the sounds.
     */
    private void restartAudioRenderer() {
        deviceReopened = false;
        deviceLost = false;
        audioDisabled = false;
        initOpenAL();

        if (devicePaused && supportPauseDevice) {
            alc.alcDevicePauseSOFT();
        }
        if (listener != null) {
            setListenerParams(listener);
        }
        if (environment != null) {
            setEnvironment(environment);
        }

        for (VirtualSound sound : virtualSounds) {
            if (!sound.instance) {
                bindToChannel(sound.src, -1);
            }
        }
        // Those that were paused get a channel when they are resumed.
        logger.info("Audio renderer restarted.");
    }

    /**
     * Changes the channel of a sound that is playing or paused.
     */
    private static void bindToChannel(AudioSource src, int index) {
        Status status = src.getStatus();
        src.setStatus(Status.Stopped); // The channel can't be changed otherwise.
        src.setChannel(index);
        src.setStatus(status);
    }

    /**
     * Gives the channels to the sounds that are the most important ones now.
     */
    private void continueVirtualSounds() {
        while (!virtualSounds.isEmpty()) {
            VirtualSound best = null;
            for (VirtualSound sound : virtualSounds) {
                if (!isPaused(sound.src, sound.instance)
                        && (best == null || isMoreImportant(sound.src, best.src, 1f))) {
                    best = sound;
                }
            }
            if (best == null || !continueVirtualSound(best)) {
                return;
            }
        }
    }

    /**
     * Gives a channel to a sound that is playing without one.
     *
     * @return False if there is no channel for it.
     */
    private boolean continueVirtualSound(VirtualSound sound) {
        int index = findChannel(sound.src);
        if (index == -1) {
            return false;
        }

        virtualSounds.remove(sound);
        try {
            continueSound(sound, index);
        } catch (RuntimeException ex) {
            logger.log(Level.WARNING, "Can't continue " + sound.src, ex);
        }
        return true;
    }

    /**
     * Finds a channel for a sound, if necessary that of a less important sound.
     *
     * @return The channel, which plays nothing, or -1.
     */
    private int findChannel(AudioSource src) {
        int index = newChannel();
        if (index != -1) {
            return index;
        }

        for (int i = 0; i < channels.length; i++) {
            AudioSource other = channelSources[i];
            // A stream would have to look for its position again.
            if (other.getAudioData() instanceof AudioStream) {
                continue;
            }
            if (isPaused(other, i != other.getChannel())) {
                // It doesn't need the channel until it is resumed.
                releaseChannel(i);
                return i;
            }
            if (index == -1 || isMoreImportant(channelSources[index], other, 1f)) {
                index = i;
            }
        }
        // Without the factor, sounds of about the same volume would alternate.
        if (index == -1 || !isMoreImportant(src, channelSources[index], 1.2f)) {
            return -1;
        }

        releaseChannel(index);
        return index;
    }

    /**
     * Takes a sound from its channel. It continues without it.
     */
    private void releaseChannel(int index) {
        AudioSource src = channelSources[index];
        boolean instance = index != src.getChannel();
        boolean finished = convertStatus(al.alGetSourcei(channels[index], AL_SOURCE_STATE)) == Status.Stopped;
        float time = getChannelPlaybackTime(index, src.getAudioData());
        if (isDeviceDisconnected()) {
            // This stopped all sources, which then have no position.
            finished = false;
            time = playbackTimes[index];
        }
        clearChannel(index);

        if (!instance) {
            bindToChannel(src, -1);
        }
        if (!finished) {
            virtualSounds.add(new VirtualSound(src, instance, time, 0));
        } else if (!instance) {
            src.setStatus(Status.Stopped);
        }
    }

    private boolean isMoreImportant(AudioSource a, AudioSource b, float gainFactor) {
        if (a.getPriority() != b.getPriority()) {
            return a.getPriority() > b.getPriority();
        }
        return getGain(a) > getGain(b) * gainFactor;
    }

    /**
     * Whether a sound is held, by itself or together with its group.
     */
    private static boolean isPaused(AudioSource src, boolean instance) {
        return !instance && src.getStatus() == Status.Paused
                || src.getGroup() != null && src.getGroup().isAnyPaused();
    }

    /**
     * Estimates how loud a sound is for the listener.
     */
    private float getGain(AudioSource src) {
        candidateMix.update(src);
        float gain = src.getVolume() * candidateMix.volume * candidateMix.getDryVolume();
        if (src.isPositional() && listener != null) {
            // The default distance model of OpenAL.
            float distance = src.getPosition().distance(listener.getLocation());
            distance = Math.max(src.getRefDistance(), Math.min(distance, src.getMaxDistance()));
            if (distance > 0) {
                gain *= src.getRefDistance() / distance;
            }
        }
        return gain;
    }

    /**
     * Continues a sound at its current time.
     *
     * @param sound The sound.
     * @param index A channel that plays nothing.
     */
    private void continueSound(VirtualSound sound, int index) {
        AudioSource src = sound.src;
        if (!sound.instance) {
            // Unless it can continue.
            src.setStatus(Status.Stopped);
        }

        AudioData data = src.getAudioData();
        int sourceId = channels[index];
        channelSources[index] = src;
        try {
            if (data.isUpdateNeeded()) {
                updateAudioData(data);
            }

            boolean finished = false;
            if (data instanceof AudioStream) {
                finished = !seekStream((AudioStream) data, sound, src.isLooping());
            }
            if (finished) {
                clearChannel(index);
                freeChannel(index);
                return;
            }

            setSourceParams(index, src, sound.instance);
            attachAudioToSource(index, src);
            if (data instanceof AudioBuffer) {
                al.alSourcef(sourceId, AL_SEC_OFFSET, sound.time);
                playbackTimes[index] = sound.time;
            }
        } catch (RuntimeException | Error ex) {
            clearChannel(index);
            freeChannel(index);
            throw ex;
        }

        startSource(index, src, isPaused(src, true));
        if (!sound.instance) {
            src.setChannel(index);
            src.setStatus(Status.Playing);
        }
    }

    private void startSource(int index, AudioSource src, boolean paused) {
        int sourceId = channels[index];
        if (paused) {
            // Only a playing source can be paused.
            al.alSourcef(sourceId, AL_GAIN, 0);
        }
        al.alSourcePlay(sourceId);
        if (paused) {
            al.alSourcePause(sourceId);
            applySourceVolume(index, src);
        }
    }

    /**
     * Moves a playing or paused sound to its time offset.
     */
    private void applyTimeOffset(int index, AudioSource src) {
        AudioData data = src.getAudioData();
        float time = src.getTimeOffset();
        if (data.getDuration() > 0 && time >= data.getDuration()) {
            time = 0; // As when it is played from there.
        }

        int sourceId = channels[index];
        if (data instanceof AudioBuffer) {
            boolean finished = convertStatus(al.alGetSourcei(sourceId, AL_SOURCE_STATE)) == Status.Stopped;
            al.alSourcef(sourceId, AL_SEC_OFFSET, time);
            if (finished) {
                // It reached its end since the last update.
                startSource(index, src, isPaused(src, false));
            }
        } else {
            // Without this, the buffers in the queue would be heard first.
            closeStreamQueue(index);
            al.alSourceStop(sourceId);
            al.alSourcei(sourceId, AL_BUFFER, 0);
            ((AudioStream) data).setTime(time);
            try {
                attachAudioToSource(index, src);
            } catch (RuntimeException | Error ex) {
                src.setStatus(Status.Stopped);
                src.setChannel(-1);
                clearChannel(index);
                freeChannel(index);
                throw ex;
            }
            startSource(index, src, isPaused(src, false));
        }
        playbackTimes[index] = time;
    }

    /**
     * Moves a stream back to where it was interrupted. If it can't do that,
     * the part that was queued on the lost device is skipped. Does nothing if
     * the stream was moved since then.
     *
     * @return False if there is nothing left to play.
     */
    private boolean seekStream(AudioStream stream, VirtualSound sound, boolean looping) {
        if (stream.getUnqueuedBufferBytes() != sound.readPosition) {
            return true;
        }

        try {
            stream.setTime(sound.time);
            return true;
        } catch (UnsupportedOperationException | IllegalStateException ex) {
            return !stream.isEOF() || (looping && stream.isSeekable());
        }
    }

    /**
     * Continues the sounds without a channel, and ends those that are over.
     */
    private void updateVirtualSounds(float tpf) {
        for (Iterator<VirtualSound> it = virtualSounds.iterator(); it.hasNext();) {
            VirtualSound sound = it.next();
            AudioSource src = sound.src;
            AudioData data = src.getAudioData();
            if (devicePaused || isPaused(src, sound.instance)) {
                continue;
            }

            sound.time += tpf * src.getPitch();
            // The duration of some streams isn't known.
            if (data != null && (data.getDuration() <= 0 || sound.time < data.getDuration())) {
                continue;
            }
            if (data != null && !sound.instance && src.isLooping()) {
                sound.time %= data.getDuration();
                continue;
            }

            it.remove();
            if (!sound.instance) {
                src.setStatus(Status.Stopped);
                src.setChannel(-1);
                if (data instanceof AudioStream && ((AudioStream) data).isSeekable()) {
                    ((AudioStream) data).setTime(0);
                }
            }
        }
    }

    /**
     * Starts a sound without a channel.
     */
    private void addVirtualSound(AudioSource src, boolean instance) {
        float time = src.getTimeOffset();
        int readPosition = 0;
        AudioData data = src.getAudioData();
        if (data instanceof AudioStream) {
            // Streams start from wherever they are.
            AudioStream stream = (AudioStream) data;
            if (stream.isEOF() && stream.isSeekable()) {
                stream.setTime(0);
            }
            readPosition = stream.getUnqueuedBufferBytes();
            time = (float) readPosition / getBytesPerSecond(stream);
        }
        if (data.getDuration() > 0 && time >= data.getDuration()) {
            time = 0;
        }
        virtualSounds.add(new VirtualSound(src, instance, time, readPosition));
    }

    private VirtualSound findVirtualSound(AudioSource src) {
        for (VirtualSound sound : virtualSounds) {
            if (sound.src == src && !sound.instance) {
                return sound;
            }
        }
        return null;
    }

    /**
     * Internal update logic called from the render thread within the lock.
     * Checks source statuses and reclaims finished channels.
     *
     * @param tpf Time per frame, by which the sounds without a channel continue.
     */
    public void updateInRenderThread(float tpf) {
        updateVirtualSounds(tpf);
        if (deviceReopened) {
            restartAudioRenderer();
        }
        if (audioDisabled) {
            return;
        }

        applyChangedFilters();

        for (int i = 0; i < channels.length; i++) {
            AudioSource src = channelSources[i];

            if (src == null) {
                continue; // No source on this channel
            }

            int sourceId = channels[i];
            boolean boundSource = i == src.getChannel();
            boolean reclaimChannel = false;

            // Get OpenAL status for the source
            int openALState = al.alGetSourcei(sourceId, AL_SOURCE_STATE);
            Status openALStatus = convertStatus(openALState);

            if (openALStatus == Status.Stopped && isDeviceDisconnected()) {
                // The sounds didn't finish. They will continue on another device.
                return;
            }

            // --- Handle Instanced Playback (Not bound to a specific channel) ---
            if (!boundSource) {
                if (openALStatus == Status.Stopped) {
                    // Instanced audio (non-looping buffer) finished playing. Reclaim channel.
                    if (logger.isLoggable(Level.FINE)) {
                        logger.log(Level.FINE, "Reclaiming channel {0} from finished instance.", i);
                    }
                    clearChannel(i); // Stop source, detach buffer/filter
                    freeChannel(i);  // Add channel back to the free pool
                } else {
                    updateMix(i, src);
                    updatePaused(sourceId, openALStatus, isPaused(src, true));
                }
                continue;
            }

            // --- Handle Bound Playback (Normal play/pause/stop) ---
            Status jmeStatus = src.getStatus();

            if (openALStatus == Status.Stopped && jmeStatus != Status.Stopped) {
                // Source stopped playing unexpectedly (finished or starved)
                if (src.getAudioData() instanceof AudioStream) {
                    AudioStream stream = (AudioStream) src.getAudioData();

                    if (stream.isEOF() && !streamQueues[i].decoding
                            && !(src.isLooping() && stream.isSeekable())) {
                        // Stream reached EOF and can't continue.
                        if (logger.isLoggable(Level.FINE)) {
                            logger.log(Level.FINE, "Stream source on channel {0} finished.", i);
                        }
                        reclaimChannel = true;
                    } else {
                        // Stream still has data or is looping, but stopped.
                        // This indicates buffer starvation. The decoder thread will handle restarting it.
                        if (logger.isLoggable(Level.FINE)) {
                            logger.log(Level.FINE, "Stream source on channel {0} likely starved.", i);
                        }
                        // Don't reclaim channel here, let decoder thread refill and restart.
                    }
                } else {
                    // Buffer finished playing.
                    if (src.isLooping()) {
                        // This is unexpected for looping buffers unless the device was disconnected/reset.
                        logger.log(Level.WARNING, "Looping buffer source on channel {0} stopped unexpectedly.", i);
                    }  else {
                        // Non-looping buffer finished normally.
                        if (logger.isLoggable(Level.FINE)) {
                            logger.log(Level.FINE, "Buffer source on channel {0} finished.", i);
                        }
                    }

                    reclaimChannel = true;
                }

                if (reclaimChannel) {
                    if (logger.isLoggable(Level.FINE)) {
                        logger.log(Level.FINE, "Reclaiming channel {0} from finished source.", i);
                    }
                    src.setStatus(Status.Stopped);
                    src.setChannel(-1);
                    clearChannel(i); // Stop AL source, detach buffers/filters
                    freeChannel(i);  // Add channel back to the free pool
                }
            } else if (jmeStatus == Status.Stopped) {
                // Something else than this renderer changed the status.
                src.setChannel(-1);
                clearChannel(i);
                freeChannel(i);
            } else {
                updateMix(i, src);
                updatePaused(sourceId, openALStatus, isPaused(src, false));
            }
        }

        continueVirtualSounds();
    }

    /**
     * Holds or continues a source, for example because its group was paused.
     */
    private void updatePaused(int sourceId, Status openALStatus, boolean paused) {
        if (paused && openALStatus == Status.Playing) {
            al.alSourcePause(sourceId);
        } else if (!paused && openALStatus == Status.Paused) {
            al.alSourcePlay(sourceId);
        }
    }

    /**
     * Internal update logic called from the decoder thread within the lock.
     * Finds streaming buffers which can be filled again. Deletes unused objects.
     *
     * @param tpf Time per frame (currently unused).
     */
    public void updateInDecoderThread(float tpf) {
        if (audioDisabled) {
            return;
        }

        for (StreamQueue queue : streamQueues) {
            if (queue != null) {
                unqueuePlayedBuffers(queue);
            }
        }

        // Delete any unused objects (buffers, filters) that are no longer referenced.
        objManager.deleteUnused(this);

        Reference<? extends AudioStream> unused;
        while ((unused = unusedStreams.poll()) != null) {
            if (streamBuffers.remove(unused)) {
                deleteStreamBuffers((StreamBuffers) unused);
            }
        }
    }

    private void deleteStreamBuffers(StreamBuffers buffers) {
        ib.clear();
        ib.put(buffers.ids).flip();
        al.alDeleteBuffers(buffers.ids.length, ib);
    }

    @Override
    public void setListener(Listener listener) {
        checkDead();
        synchronized (threadLock) {
            if (this.listener != null) {
                // previous listener no longer associated with current renderer
                this.listener.setRenderer(null);
            }

            this.listener = listener;

            if (this.listener != null) {
                this.listener.setRenderer(this);
                if (!audioDisabled) {
                    setListenerParams(listener);
                }
            } else {
                logger.info("Listener set to null.");
            }
        }
    }

    /**
     * Pauses all audio playback by pausing the OpenAL device context.
     * Requires ALC_SOFT_pause_device extension.
     * @throws UnsupportedOperationException if the extension is not supported.
     */
    @Override
    public void pauseAll() {
        if (!supportPauseDevice) {
            throw new UnsupportedOperationException(
                    "Pausing the audio device is not supported by the current OpenAL driver" +
                            " (requires ALC_SOFT_pause_device).");
        }

        synchronized (threadLock) {
            devicePaused = true;
            if (!audioDisabled) {
                alc.alcDevicePauseSOFT();
            }
        }
        logger.info("Audio device paused.");
    }

    /**
     * Resumes all audio playback by resuming the OpenAL device context.
     * Requires ALC_SOFT_pause_device extension.
     * @throws UnsupportedOperationException if the extension is not supported.
     */
    @Override
    public void resumeAll() {
        if (!supportPauseDevice) {
            throw new UnsupportedOperationException(
                    "Resuming the audio device is not supported by the current OpenAL driver" +
                            " (requires ALC_SOFT_pause_device).");
        }

        synchronized (threadLock) {
            devicePaused = false;
            if (!audioDisabled) {
                alc.alcDeviceResumeSOFT();
            }
        }
        logger.info("Audio device resumed.");
    }

    /**
     * Plays an audio source as a one-shot instance (non-looping buffer).
     * A free channel is allocated temporarily.
     * @param src The audio source to play.
     */
    @Override
    public void playSourceInstance(AudioSource node) {
        checkDead();
        synchronized (threadLock) {
            if (audioDisabled) {
                return;
            }

            AudioData audioData = node.getAudioData();
            if (audioData == null) {
                logger.log(Level.WARNING, "playSourceInstance called on source with null AudioData: {0}", node);
                return;
            }
            if (audioData instanceof AudioStream) {
                throw new UnsupportedOperationException(
                        "Cannot play instances of audio streams. Use play() instead.");
            }

            if (audioData.isUpdateNeeded()) {
                updateAudioData(audioData);
            }

            AudioSource src = new SoundInstance(node);

            // Allocate a temporary channel
            int index = findChannel(src);
            if (index == -1) {
                // It is heard when a channel gets free in time.
                addVirtualSound(src, true);
                return;
            }

            // Ensure channel is clean before use
            int sourceId = channels[index];
            clearChannel(index);

            channelSources[index] = src;
            try {
                // Set parameters for this specific instance (force non-looping)
                setSourceParams(index, src, true);
                attachAudioToSource(index, src);
                playbackTimes[index] = src.getTimeOffset();
            } catch (RuntimeException | Error ex) {
                clearChannel(index);
                freeChannel(index);
                throw ex;
            }

            startSource(index, src, isPaused(src, true));
        }
    }

    /**
     * Plays an audio source, allocating a persistent channel for it.
     * Handles both buffers and streams. Can be paused and stopped.
     * @param src The audio source to play.
     */
    @Override
    public void playSource(AudioSource src) {
        checkDead();
        synchronized (threadLock) {
            if (audioDisabled && !deviceLost) {
                return;
            }

            if (src.getStatus() == Status.Playing) {
                // Already playing, do nothing.
                return;
            }

            VirtualSound virtual = findVirtualSound(src);
            if (virtual != null) {
                src.setStatus(Status.Playing);
                if (!deviceLost) {
                    continueVirtualSound(virtual);
                }
                return;
            }

            if (src.getStatus() == Status.Stopped) {

                AudioData audioData = src.getAudioData();
                if (audioData == null) {
                    logger.log(Level.WARNING, "playSource called on source with null AudioData: {0}", src);
                    return;
                }

                int index = deviceLost ? -1 : findChannel(src);
                if (index == -1) {
                    addVirtualSound(src, false);
                    src.setStatus(Status.Playing);
                    return;
                }

                // Ensure channel is clean before use
                int sourceId = channels[index];
                clearChannel(index);
                src.setChannel(index);
                channelSources[index] = src;

                try {
                    if (audioData.isUpdateNeeded()) {
                        updateAudioData(audioData);
                    }

                    // Set all source parameters and attach the audio data
                    setSourceParams(index, src, false);
                    attachAudioToSource(index, src);
                    if (audioData instanceof AudioBuffer) {
                        playbackTimes[index] = src.getTimeOffset();
                    }
                } catch (RuntimeException | Error ex) {
                    src.setChannel(-1);
                    clearChannel(index);
                    freeChannel(index);
                    throw ex;
                }
            }

            boolean resumed = src.getStatus() == Status.Paused;
            src.setStatus(Status.Playing); // Update JME status
            if (!isPaused(src, false)) {
                al.alSourcePlay(channels[src.getChannel()]);
            } else if (!resumed) {
                startSource(src.getChannel(), src, true);
            }
        }
    }

    /**
     * Pauses a playing audio source.
     * @param src The audio source to pause.
     */
    @Override
    public void pauseSource(AudioSource src) {
        checkDead();
        synchronized (threadLock) {
            if (findVirtualSound(src) != null) {
                src.setStatus(Status.Paused);
                return;
            }
            if (audioDisabled) {
                return;
            }

            AudioData audioData = src.getAudioData();
            if (audioData == null) {
                logger.log(Level.WARNING, "pauseSource called on source with null AudioData: {0}", src);
                return;
            }

            if (src.getStatus() == Status.Playing) {
                assert src.getChannel() != -1;

                int sourceId = channels[src.getChannel()];
                al.alSourcePause(sourceId);
                src.setStatus(Status.Paused); // Update JME status
            }
        }
    }

    /**
     * Stops a playing or paused audio source, releasing its channel.
     * For streams, resets or closes the stream.
     * @param src The audio source to stop.
     */
    @Override
    public void stopSource(AudioSource src) {
        synchronized (threadLock) {
            VirtualSound virtual = findVirtualSound(src);
            if (virtual != null) {
                virtualSounds.remove(virtual);
                src.setStatus(Status.Stopped);
                src.setChannel(-1);
                resetStream(src.getAudioData());
            }
            if (virtual != null || audioDisabled) {
                return;
            }

            AudioData audioData = src.getAudioData();
            if (audioData == null) {
                logger.log(Level.WARNING, "stopSource called on source with null AudioData: {0}", src);
                return;
            }

            if (src.getStatus() != Status.Stopped) {
                int channel = src.getChannel();
                assert channel != -1; // if it's not stopped, must have id

                src.setStatus(Status.Stopped);
                src.setChannel(-1);
                clearChannel(channel);
                freeChannel(channel);

                resetStream(audioData);
            }
        }
    }

    private static void resetStream(AudioData data) {
        if (data instanceof AudioStream) {
            // If the stream is seekable, rewind it to the beginning.
            // Otherwise (non-seekable), close it, as it might be invalid now.
            AudioStream stream = (AudioStream) data;
            if (stream.isSeekable()) {
                stream.setTime(0);
            } else {
                stream.close();
            }
        }
    }

    /**
     * Gets the corresponding OpenAL format enum for the audio data properties.
     * @param audioData The AudioData.
     * @return The OpenAL format enum.
     * @throws UnsupportedOperationException if the format is not supported.
     */
    private int getOpenALFormat(AudioData audioData) {

        int channels = audioData.getChannels();
        int bitsPerSample = audioData.getBitsPerSample();

        if (channels == 1) {
            if (bitsPerSample == 8) {
                return AL_FORMAT_MONO8;
            } else if (bitsPerSample == 16) {
                return AL_FORMAT_MONO16;
            }
        } else if (channels == 2) {
            if (bitsPerSample == 8) {
                return AL_FORMAT_STEREO8;
            } else if (bitsPerSample == 16) {
                return AL_FORMAT_STEREO16;
            }
        }

        throw new UnsupportedOperationException("Unsupported audio format: "
                + channels + " channels, " + bitsPerSample + " bits per sample.");
    }

    /**
     * Uploads buffer data to OpenAL. Generates buffer ID if needed.
     * @param ab The AudioBuffer.
     */
    private void updateAudioBuffer(AudioBuffer ab) {
        int id = ab.getId();
        if (ab.getId() == -1) {
            ib.clear().limit(1);
            al.alGenBuffers(1, ib);
            id = ib.get(0);
            ab.setId(id);

            // Register for automatic cleanup if unused
            objManager.registerObject(ab);
        }

        // From the start to the limit, which is what getDuration() counts too.
        // A file can end within a sample, which OpenAL doesn't accept.
        ByteBuffer data = ab.getData().duplicate();
        int frameSize = ab.getChannels() * ab.getBitsPerSample() / 8;
        data.rewind();
        data.limit(data.limit() - data.limit() % frameSize);
        int format = getOpenALFormat(ab);
        int sampleRate = ab.getSampleRate();

        al.alBufferData(id, format, data, data.limit(), sampleRate);
        ab.clearUpdateNeeded();
    }

    /**
     * Prepares OpenAL buffers for an AudioStream. Generates buffer IDs.
     * Does not fill buffers with data yet.
     * @param as The AudioStream.
     */
    private void updateAudioStream(AudioStream as) {
        // Delete old buffers if they exist (e.g., re-initializing stream)
        if (as.getIds() != null) {
            deleteAudioData(as);
        }

        int[] ids = new int[STREAMING_BUFFER_COUNT];
        ib.clear().limit(STREAMING_BUFFER_COUNT);

        al.alGenBuffers(STREAMING_BUFFER_COUNT, ib);

        ib.rewind();
        ib.get(ids);

        as.setIds(ids);
        streamBuffers.add(new StreamBuffers(as, ids, unusedStreams));
        as.clearUpdateNeeded();
    }

    private void updateAudioData(AudioData audioData) {
        if (audioData instanceof AudioBuffer) {
            updateAudioBuffer((AudioBuffer) audioData);
        } else if (audioData instanceof AudioStream) {
            updateAudioStream((AudioStream) audioData);
        }
    }

    /**
     * Deletes the OpenAL filter object associated with the Filter.
     * @param filter The Filter object.
     */
    @Override
    public void deleteFilter(Filter filter) {
        int id = filter.getId();
        if (id != -1) {
            ib.clear().limit(1);
            ib.put(id).flip();
            efx.alDeleteFilters(1, ib);
            filter.resetObject();
        }
    }

    /**
     * Deletes the OpenAL objects associated with the AudioData.
     * @param audioData The AudioData to delete.
     */
    @Override
    public void deleteAudioData(AudioData audioData) {
        synchronized (threadLock) {
            if (audioDisabled) {
                return;
            }

            if (audioData instanceof AudioBuffer) {
                AudioBuffer ab = (AudioBuffer) audioData;
                int id = ab.getId();
                if (id != -1) {
                    ib.put(0, id);
                    ib.clear().limit(1);
                    al.alDeleteBuffers(1, ib);
                    ab.resetObject(); // Mark as deleted on JME side
                }
            } else if (audioData instanceof AudioStream) {
                AudioStream as = (AudioStream) audioData;
                int[] ids = as.getIds();
                if (ids != null) {
                    ib.clear();
                    ib.put(ids).flip();
                    al.alDeleteBuffers(ids.length, ib);
                    streamBuffers.removeIf(buffers -> buffers.ids == ids);
                    as.resetObject(); // Mark as deleted on JME side
                }
            }
        }
    }

    /**
     * A sound that is playing or paused, but which has no channel.
     */
    private static class VirtualSound {

        private final AudioSource src;
        /** Whether it was started by playSourceInstance(). */
        private final boolean instance;
        /** The playback time in seconds. */
        private float time;
        /** Up to where a stream was read, in bytes. */
        private final int readPosition;

        VirtualSound(AudioSource src, boolean instance, float time, int readPosition) {
            this.src = src;
            this.instance = instance;
            this.time = time;
            this.readPosition = readPosition;
        }
    }

    /**
     * Keeps the parameters that a source has when an instance of it is
     * started, because later changes don't affect the instance. Only its group
     * and its filters can still change it.
     */
    private static class SoundInstance implements AudioSource {

        private final String name;
        private final AudioData data;
        private final Filter dryFilter;
        private final Filter reverbFilter;
        private final AudioGroup group;
        private final int priority;
        private final float occlusion;
        private final float volume;
        private final float pitch;
        private final float timeOffset;
        private final Vector3f position;
        private final Vector3f velocity;
        private final Vector3f direction;
        private final boolean positional;
        private final boolean directional;
        private final boolean reverbEnabled;
        private final float maxDistance;
        private final float refDistance;
        private final float innerAngle;
        private final float outerAngle;

        SoundInstance(AudioSource src) {
            name = src.toString();
            data = src.getAudioData();
            dryFilter = src.getDryFilter();
            reverbFilter = src.getReverbFilter();
            group = src.getGroup();
            priority = src.getPriority();
            occlusion = src.getOcclusion();
            volume = src.getVolume();
            pitch = src.getPitch();
            timeOffset = src.getTimeOffset();
            position = src.getPosition().clone();
            velocity = src.getVelocity().clone();
            direction = src.getDirection().clone();
            positional = src.isPositional();
            directional = src.isDirectional();
            reverbEnabled = src.isReverbEnabled();
            maxDistance = src.getMaxDistance();
            refDistance = src.getRefDistance();
            innerAngle = src.getInnerAngle();
            outerAngle = src.getOuterAngle();
        }

        @Override
        public void setChannel(int channel) {
        }

        @Override
        public int getChannel() {
            return -1;
        }

        @Override
        public Filter getDryFilter() {
            return dryFilter;
        }

        @Override
        public AudioData getAudioData() {
            return data;
        }

        @Override
        public void setStatus(Status status) {
        }

        @Override
        public Status getStatus() {
            return Status.Playing;
        }

        @Override
        public boolean isLooping() {
            return false;
        }

        @Override
        public float getPitch() {
            return pitch;
        }

        @Override
        public float getVolume() {
            return volume;
        }

        @Override
        public float getTimeOffset() {
            return timeOffset;
        }

        @Override
        public float getPlaybackTime() {
            return 0f;
        }

        @Override
        public Vector3f getPosition() {
            return position;
        }

        @Override
        public Vector3f getVelocity() {
            return velocity;
        }

        @Override
        public boolean isReverbEnabled() {
            return reverbEnabled;
        }

        @Override
        public Filter getReverbFilter() {
            return reverbFilter;
        }

        @Override
        public float getMaxDistance() {
            return maxDistance;
        }

        @Override
        public float getRefDistance() {
            return refDistance;
        }

        @Override
        public boolean isDirectional() {
            return directional;
        }

        @Override
        public Vector3f getDirection() {
            return direction;
        }

        @Override
        public float getInnerAngle() {
            return innerAngle;
        }

        @Override
        public float getOuterAngle() {
            return outerAngle;
        }

        @Override
        public boolean isPositional() {
            return positional;
        }

        @Override
        public int getPriority() {
            return priority;
        }

        @Override
        public AudioGroup getGroup() {
            return group;
        }

        @Override
        public float getOcclusion() {
            return occlusion;
        }

        @Override
        public String toString() {
            return "instance of " + name;
        }
    }

    /**
     * How a sound is changed by its group and by what is between it and the
     * listener, in addition to its own parameters.
     */
    private static class ChannelMix {

        private float volume = 1f;
        private float highFreqVolume = 1f;
        private float occlusion;
        private final BandPassFilter dryFilter = new BandPassFilter();
        private final BandPassFilter reverbFilter = new BandPassFilter();

        /**
         * @return True if something changed.
         */
        boolean update(AudioSource src) {
            AudioGroup group = src.getGroup();
            float newVolume = group == null ? 1f : group.getTotalVolume();
            float newHighFreqVolume = group == null ? 1f : group.getTotalHighFreqVolume();
            float newOcclusion = src.isPositional() ? src.getOcclusion() : 0f;
            if (newVolume == volume && newHighFreqVolume == highFreqVolume && newOcclusion == occlusion) {
                return false;
            }

            volume = newVolume;
            highFreqVolume = newHighFreqVolume;
            occlusion = newOcclusion;
            return true;
        }

        // Walls absorb high frequencies most. The reverberation finds other ways to the listener.

        float getDryVolume() {
            return 1f - 0.7f * occlusion;
        }

        float getDryHighFreqVolume() {
            return highFreqVolume * (1f - 0.97f * occlusion);
        }

        float getReverbVolume() {
            return 1f - 0.3f * occlusion;
        }

        float getReverbHighFreqVolume() {
            return highFreqVolume * (1f - 0.5f * occlusion);
        }
    }

    /**
     * The OpenAL buffers of a stream, which outlive it until they are deleted.
     */
    private static class StreamBuffers extends WeakReference<AudioStream> {

        private final int[] ids;

        StreamBuffers(AudioStream stream, int[] ids, ReferenceQueue<AudioStream> unusedStreams) {
            super(stream, unusedStreams);
            this.ids = ids;
        }
    }

    /**
     * Knows which part of a stream the queued buffers of a source hold. Their
     * sizes differ, and they can come from before and after a rewind.
     */
    private static class StreamQueue {

        private final int sourceId;
        private final AudioSource src;
        private final AudioStream stream;
        private final ArrayDeque<Integer> unusedBuffers = new ArrayDeque<>();
        /** Where the part begins that was read last, in bytes. */
        private int nextPosition;
        /** Whether the decoder thread is reading a part which isn't in the queue yet. */
        private boolean decoding;
        /** Whether the source plays something else now. */
        private volatile boolean closed;
        // Alternates the position of a buffer in the stream and its size, both in bytes.
        private final ArrayDeque<Integer> buffers = new ArrayDeque<>();
        /** The position in the stream at the end of the last buffer. */
        private int end;

        StreamQueue(int sourceId, AudioSource src, AudioStream stream) {
            this.sourceId = sourceId;
            this.src = src;
            this.stream = stream;
            for (int id : stream.getIds()) {
                unusedBuffers.add(id);
            }
        }

        void add(int size) {
            buffers.add(nextPosition);
            buffers.add(size);
            end = nextPosition + size;
        }

        void remove(int bufferId) {
            buffers.remove();
            buffers.remove();
            unusedBuffers.add(bufferId);
        }

        /**
         * Converts an offset in the queue to a position in the stream.
         */
        int getPosition(int offset) {
            Iterator<Integer> it = buffers.iterator();
            while (it.hasNext()) {
                int start = it.next();
                int size = it.next();
                if (offset < size) {
                    return start + offset;
                }
                offset -= size;
            }
            return end;
        }
    }
}
