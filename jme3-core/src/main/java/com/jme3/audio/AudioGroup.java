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
package com.jme3.audio;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Controls many sounds together, for example the music or all voices. The
 * volume of a sound is multiplied with that of its group and of the groups
 * that contain it.
 *
 * <p>Groups are known by their names, so that sounds in different files can
 * belong to the same group:
 * <pre>
 * music.setGroup(AudioGroup.get("Music"));
 * AudioGroup.get("Music").fadeVolume(0.2f, 1.5f);
 * </pre>
 *
 * Changes are heard with the next update of the audio renderer. Like audio
 * nodes, groups should only be used from the render thread.
 */
public final class AudioGroup {

    private static final Map<String, AudioGroup> groups = new ConcurrentHashMap<>();

    private final String name;
    private AudioGroup parent;
    private float volume = 1f;
    private float highFreqVolume = 1f;
    private boolean muted;
    private boolean paused;

    private float fadeStartVolume;
    private long fadeStartTime;
    private long fadeDuration; // in nanoseconds, 0 if it isn't fading

    private AudioGroup(String name) {
        this.name = name;
    }

    /**
     * Returns the group with the given name. It is created when it is needed
     * for the first time.
     *
     * @param name the name (not null)
     * @return the group, always the same one for a name
     */
    public static AudioGroup get(String name) {
        return groups.computeIfAbsent(name, AudioGroup::new);
    }

    /**
     * @return the name of the group
     */
    public String getName() {
        return name;
    }

    /**
     * @return the group that contains this one, or null
     */
    public AudioGroup getParent() {
        return parent;
    }

    /**
     * Makes this group a part of another one.
     *
     * @param parent the group that also controls the sounds of this one, or null
     * @throws IllegalArgumentException if that group is part of this one
     */
    public void setParent(AudioGroup parent) {
        for (AudioGroup group = parent; group != null; group = group.parent) {
            if (group == this) {
                throw new IllegalArgumentException("The group " + name + " can't contain itself");
            }
        }
        this.parent = parent;
    }

    /**
     * Returns the volume of this group alone.
     *
     * @return the volume, while it is fading the current one
     */
    public float getVolume() {
        if (fadeDuration > 0) {
            float progress = (float) (System.nanoTime() - fadeStartTime) / fadeDuration;
            if (progress < 1f) {
                return fadeStartVolume + (volume - fadeStartVolume) * progress;
            }
            fadeDuration = 0;
        }
        return volume;
    }

    /**
     * Alters the volume at once, also while it is fading.
     *
     * @param volume the desired volume (&ge;0, default=1)
     */
    public void setVolume(float volume) {
        fadeVolume(volume, 0f);
    }

    /**
     * Alters the volume gradually, starting from the current one. The time also
     * passes while the application is paused.
     *
     * @param volume the desired volume (&ge;0)
     * @param seconds how long it takes (&ge;0)
     */
    public void fadeVolume(float volume, float seconds) {
        if (!(volume >= 0f)) {
            throw new IllegalArgumentException("Volume cannot be negative");
        }
        if (!(seconds >= 0f)) {
            throw new IllegalArgumentException("Duration cannot be negative");
        }
        fadeStartVolume = getVolume();
        fadeStartTime = System.nanoTime();
        fadeDuration = (long) (seconds * 1e9);
        this.volume = volume;
    }

    /**
     * @return true if the sounds of the group aren't heard
     */
    public boolean isMuted() {
        return muted;
    }

    /**
     * Silences the sounds of the group. They go on, and the volume is kept.
     *
     * @param muted true to silence them, false to hear them (default=false)
     */
    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    /**
     * @return true if the sounds of the group are held
     */
    public boolean isPaused() {
        return paused;
    }

    /**
     * Holds the sounds of the group, for example those of the game while a menu
     * is open. The status of the sounds doesn't change.
     *
     * @param paused true to hold them, false to continue them (default=false)
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return the volume of high frequencies
     */
    public float getHighFreqVolume() {
        return highFreqVolume;
    }

    /**
     * Alters the volume of high frequencies. Low values make the sounds muffled,
     * as if they were heard under water. This needs the support of audio effects.
     *
     * @param highFreqVolume the desired volume (&ge;0, &le;1, default=1)
     */
    public void setHighFreqVolume(float highFreqVolume) {
        if (!(highFreqVolume >= 0f && highFreqVolume <= 1f)) {
            throw new IllegalArgumentException("High freq volume must be between 0 and 1");
        }
        this.highFreqVolume = highFreqVolume;
    }

    /**
     * Returns the volume of this group including the groups that contain it.
     *
     * @return the volume, 0 if one of them is muted
     */
    public float getTotalVolume() {
        float total = 1f;
        for (AudioGroup group = this; group != null; group = group.parent) {
            total *= group.muted ? 0f : group.getVolume();
        }
        return total;
    }

    /**
     * Returns the volume of high frequencies including the groups that contain
     * this one.
     *
     * @return the volume (&ge;0, &le;1)
     */
    public float getTotalHighFreqVolume() {
        float total = 1f;
        for (AudioGroup group = this; group != null; group = group.parent) {
            total *= group.highFreqVolume;
        }
        return total;
    }

    /**
     * @return true if this group or one that contains it is paused
     */
    public boolean isAnyPaused() {
        for (AudioGroup group = this; group != null; group = group.parent) {
            if (group.paused) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return "AudioGroup[" + name + "]";
    }
}
