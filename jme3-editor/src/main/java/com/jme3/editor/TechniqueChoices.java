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
package com.jme3.editor;

import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderTechnique;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which techniques a frame graph had at one moment, with the fallbacks, in the
 * same order. A frame graph itself only tells which ones are running, and that
 * is not enough to bring all of them back after undo.
 */
final class TechniqueChoices {

    private final FrameGraph graph;
    /** The first technique of a choice is wanted, the others follow if the hardware can't do it. */
    private final Map<RenderSlot, List<RenderTechnique[]>> slots;
    private final Map<RenderTechnique, Boolean> enabled = new IdentityHashMap<>();

    /** Remembers the techniques of a frame graph, without those of the editor. */
    TechniqueChoices(FrameGraph graph) {
        this.graph = graph;
        slots = read(graph);
        for (List<RenderTechnique[]> choices : slots.values()) {
            for (RenderTechnique[] choice : choices) {
                for (RenderTechnique technique : choice) {
                    enabled.put(technique, technique.isEnabled());
                }
            }
        }
    }

    private static Map<RenderSlot, List<RenderTechnique[]>> read(FrameGraph graph) {
        Map<String, Object> fields;
        try {
            // What it writes is the only complete description.
            fields = SceneComparison.record(graph);
        } catch (IOException ex) {
            throw new IllegalStateException("The lighting can't be read", ex);
        }
        Map<RenderSlot, List<RenderTechnique[]>> result = new LinkedHashMap<>();
        List<RenderSlot> order = graph.getSlots();
        for (int i = 0; i < order.size(); i++) {
            List<RenderTechnique[]> choices = new ArrayList<>();
            int size = (Integer) fields.get("slot" + i + "Size");
            for (int j = 0; j < size; j++) {
                RenderTechnique[] choice = (RenderTechnique[]) fields.get("slot" + i + "Choice" + j);
                if (!(choice[0] instanceof GridTechnique)) {
                    choices.add(choice.clone());
                }
            }
            result.put(order.get(i), choices);
        }
        return result;
    }

    /** Returns the techniques that are wanted, without the fallbacks. */
    List<RenderTechnique> getWanted() {
        List<RenderTechnique> result = new ArrayList<>();
        slots.values().forEach(choices -> choices.forEach(choice -> result.add(choice[0])));
        return result;
    }

    /** Returns the technique that is wanted in a slot, or null. */
    RenderTechnique getWanted(RenderSlot slot) {
        List<RenderTechnique[]> choices = slots.get(slot);
        return choices == null || choices.isEmpty() ? null : choices.get(0)[0];
    }

    /** Returns the fallback that a computer uses for a technique that it can't show, or null if it has none. */
    RenderTechnique getReplacement(RenderTechnique technique, Renderer renderer) {
        return getFallbacks(technique).stream().filter(other -> other.isSupported(renderer)).findFirst().orElse(null);
    }

    /** Returns the fallbacks of a technique. */
    List<RenderTechnique> getFallbacks(RenderTechnique technique) {
        for (List<RenderTechnique[]> choices : slots.values()) {
            for (RenderTechnique[] choice : choices) {
                if (choice[0] == technique) {
                    return Arrays.asList(choice).subList(1, choice.length);
                }
            }
        }
        return List.of();
    }

    /** Returns all techniques that are wanted in a slot. */
    List<RenderTechnique> getAllWanted(RenderSlot slot) {
        List<RenderTechnique> result = new ArrayList<>();
        slots.getOrDefault(slot, List.of()).forEach(choice -> result.add(choice[0]));
        return result;
    }

    /**
     * Puts a technique where others have been. Only {@link #restore()} shows it.
     *
     * @param old those that go. What else is in the slot stays, in the same order
     * @param next the technique and then its fallbacks, or empty for none
     */
    void replace(RenderSlot slot, List<RenderTechnique> old, List<RenderTechnique> next) {
        List<RenderTechnique[]> choices = slots.computeIfAbsent(slot, key -> new ArrayList<>());
        int place = choices.size();
        for (int i = choices.size() - 1; i >= 0; i--) {
            RenderTechnique[] choice = choices.get(i);
            if (old.stream().anyMatch(technique -> technique == choice[0])) {
                choices.remove(i);
                Arrays.asList(choice).forEach(enabled::remove);
                place = i;
            }
        }
        if (!next.isEmpty()) {
            choices.add(place, next.toArray(new RenderTechnique[0]));
            next.forEach(technique -> enabled.put(technique, technique.isEnabled()));
        }
    }

    /** Puts a technique in front of the others of a slot. Only {@link #restore()} shows it. */
    void addFirst(RenderSlot slot, RenderTechnique technique) {
        slots.computeIfAbsent(slot, key -> new ArrayList<>()).add(0, new RenderTechnique[] {technique});
        enabled.put(technique, technique.isEnabled());
    }

    /** Gives the frame graph the same techniques again. Slots that have not changed go on without an interruption. */
    void restore() {
        Map<RenderSlot, List<RenderTechnique[]>> now = read(graph);
        List<RenderSlot> changed = new ArrayList<>();
        slots.forEach((slot, choices) -> {
            if (!same(choices, now.get(slot))) {
                changed.add(slot);
                graph.setTechnique(slot, null);
            }
        });
        // Only now, because a technique can have been in another slot.
        for (RenderSlot slot : changed) {
            for (RenderTechnique[] choice : slots.get(slot)) {
                graph.addTechnique(slot, choice[0], Arrays.copyOfRange(choice, 1, choice.length));
            }
        }
        enabled.forEach(RenderTechnique::setEnabled);
    }

    /** Tells whether both have the same techniques in the same state. */
    boolean isSame(TechniqueChoices other) {
        if (other == null || other.graph != graph || !other.slots.keySet().equals(slots.keySet())
                || !other.enabled.equals(enabled)) {
            return false;
        }
        return slots.entrySet().stream().allMatch(slot -> same(slot.getValue(), other.slots.get(slot.getKey())));
    }

    private static boolean same(List<RenderTechnique[]> first, List<RenderTechnique[]> second) {
        if (second == null || first.size() != second.size()) {
            return false;
        }
        for (int i = 0; i < first.size(); i++) {
            // Techniques are only equal to themselves.
            if (!Arrays.equals(first.get(i), second.get(i))) {
                return false;
            }
        }
        return true;
    }
}
