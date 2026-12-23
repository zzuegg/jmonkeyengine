/*
 * Copyright (c) 2026 jMonkeyEngine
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
package org.jmonkeyengine.quality;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * What {@link SceneRecorder} records.
 *
 * @param scenes names understood by {@link Scenes#create(String)}
 * @param modes what to record of each scene
 * @param renderer a renderer name as in {@link com.jme3.system.AppSettings#setRenderer(String)}
 * @param width the width in pixels
 * @param height the height in pixels
 * @param frames how many frames to record
 * @param warmup how many frames to draw first, for example until light probes are baked
 * @param hold how many extra frames a picture gets to settle
 * @param block how many frames make up one time measurement
 * @param framesPerSecond the speed of the scene, independent of how fast it is drawn
 * @param output the directory to write to
 */
record RecordOptions(List<String> scenes, List<SceneRecorder.Mode> modes, String renderer, int width, int height,
        int frames, int warmup, int hold, int block, int framesPerSecond, Path output) {

    RecordOptions scaled(int factor) {
        return new RecordOptions(scenes, modes, renderer, width * factor, height * factor, frames, warmup, hold,
                block, framesPerSecond, output);
    }

    RecordOptions withRenderer(String newRenderer) {
        return new RecordOptions(scenes, modes, newRenderer, width, height, frames, warmup, hold, block,
                framesPerSecond, output);
    }

    RecordOptions withModes(SceneRecorder.Mode... newModes) {
        return new RecordOptions(scenes, List.of(newModes), renderer, width, height, frames, warmup, hold, block,
                framesPerSecond, output);
    }

    RecordOptions withOutput(Path newOutput) {
        return new RecordOptions(scenes, modes, renderer, width, height, frames, warmup, hold, block,
                framesPerSecond, newOutput);
    }

    List<String> toArguments() {
        List<String> arguments = new ArrayList<>();
        arguments.add("--scenes=" + String.join(",", scenes));
        arguments.add("--modes=" + modes.stream().map(Enum::name).collect(Collectors.joining(",")));
        arguments.add("--renderer=" + renderer);
        arguments.add("--size=" + width + "x" + height);
        arguments.add("--frames=" + frames);
        arguments.add("--warmup=" + warmup);
        arguments.add("--hold=" + hold);
        arguments.add("--block=" + block);
        arguments.add("--fps=" + framesPerSecond);
        arguments.add("--out=" + output);
        return arguments;
    }
}
