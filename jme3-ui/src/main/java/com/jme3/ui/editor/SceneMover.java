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
package com.jme3.ui.editor;

import com.jme3.math.Transform;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.widget.TreeView;
import java.util.ArrayList;
import java.util.List;

/**
 * Moves parts of a scene to other nodes when the user drags them in a tree.
 * They stay where they are in the world.
 */
public class SceneMover implements TreeView.Mover<Spatial> {

    private final History history;

    /** Where a spatial was before. */
    private static final class Place {
        private final Spatial spatial;
        private final Node parent;
        private final int index;
        private final Transform transform;

        private Place(Spatial spatial) {
            this.spatial = spatial;
            parent = spatial.getParent();
            index = parent.getChildIndex(spatial);
            transform = spatial.getLocalTransform().clone();
        }

        private void restore() {
            parent.attachChildAt(spatial, Math.min(index, parent.getQuantity()));
            spatial.setLocalTransform(transform);
        }
    }

    /**
     * Creates a mover.
     *
     * @param history remembers the changes, or null
     */
    public SceneMover(History history) {
        this.history = history;
    }

    @Override
    public boolean isOrdered() {
        return true;
    }

    @Override
    public boolean canMove(Spatial item, Spatial parent) {
        return item.getParent() != null && parent instanceof Node && !(parent instanceof UiElement);
    }

    @Override
    public void move(Spatial item, Spatial parent) {
        move(List.of(item), parent, -1);
    }

    @Override
    public void move(List<Spatial> items, Spatial parent, int index) {
        List<Spatial> moved = new ArrayList<>(items);
        List<Place> places = new ArrayList<>();
        moved.forEach(s -> places.add(new Place(s)));
        Runnable redo = () -> attach(moved, (Node) parent, index);
        Runnable undo = () -> {
            // The last one first, so that the places of the others are right again.
            moved.forEach(Spatial::removeFromParent);
            places.stream().sorted((a, b) -> Integer.compare(a.index, b.index)).forEach(Place::restore);
        };
        if (history == null) {
            redo.run();
        } else {
            history.run("move in tree", redo, undo);
        }
    }

    private static void attach(List<Spatial> items, Node parent, int index) {
        int at = index < 0 ? parent.getQuantity() : index;
        for (Spatial s : items) {
            // Taking an earlier child out moves all later ones up.
            at -= s.getParent() == parent && parent.getChildIndex(s) < at ? 1 : 0;
        }
        List<Transform> worlds = new ArrayList<>();
        items.forEach(s -> worlds.add(s.getWorldTransform().clone()));
        items.forEach(Spatial::removeFromParent);
        for (int i = 0; i < items.size(); i++) {
            Spatial s = items.get(i);
            parent.attachChildAt(s, at + i);
            Transform world = worlds.get(i);
            s.setLocalTranslation(parent.worldToLocal(world.getTranslation(), null));
            s.setLocalRotation(parent.getWorldRotation().inverse().mult(world.getRotation()));
            s.setLocalScale(world.getScale().divide(parent.getWorldScale()));
        }
    }
}
