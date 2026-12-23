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

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.TransformTrack;
import com.jme3.asset.AssetManager;
import com.jme3.light.PointLight;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.system.JmeSystem;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that playing moves a copy, and never the scene. */
public class ScenePlayerTest {

    private static final AssetManager ASSET_MANAGER
            = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());

    private final SceneDocument document = new SceneDocument();
    private final ScenePlayer player = new ScenePlayer(document, new SceneFiles(ASSET_MANAGER));
    private Node root;
    private Node door;

    @BeforeEach
    void setUp() {
        root = new Node("Scene");
        root.attachChild(new Node("Other"));
        Node house = new Node("House");
        door = new Node("Door");
        house.attachChild(door);
        root.attachChild(house);
        AnimClip open = new AnimClip("open");
        open.setTracks(new AnimTrack<?>[]{new TransformTrack(door, new float[]{0, 2},
                new Vector3f[]{new Vector3f(), new Vector3f(4, 0, 0)}, null, null)});
        AnimComposer composer = new AnimComposer();
        composer.addAnimClip(open);
        house.addControl(composer);
        root.getChild("Other").addControl(new EditorPictures.RotateControl());
        document.open(root, "scene.j3o", List.of(), null);
    }

    private Spatial shown(String name) {
        return ((Node) document.getStage().getChild("Scene")).getChild(name);
    }

    @Test
    void aClipMovesOnlyTheCopyOfItsModel() throws Exception {
        Spatial animated = ScenePlayer.findAnimated(door);
        assertEquals("House", animated.getName());
        assertSame(animated, ScenePlayer.findAnimated(root));
        assertEquals(List.of("open"), ScenePlayer.clipsOf(animated));
        assertNull(ScenePlayer.findAnimated(root.getChild("Other")));

        player.playClip(animated, "open");
        assertEquals(2, player.getLength(), 1e-6);
        for (int i = 0; i < 10; i++) {
            player.update(0.1f, null, null);
        }
        assertEquals(2, shown("Door").getLocalTranslation().x, 1e-4f);
        assertTrue(shown("Other").getLocalRotation().isIdentity());
        assertEquals(0, door.getLocalTranslation().x);

        player.setTime(0.5);
        player.update(0.1f, null, null);
        assertTrue(player.isPaused());
        assertEquals(1, shown("Door").getLocalTranslation().x, 1e-4f);

        player.stop();
        assertSame(door, shown("Door"));
        assertFalse(document.isModified());
    }

    @Test
    void aClipThatDoesNotRepeatStopsAtItsEnd() throws Exception {
        player.setRepeating(false);
        player.playClip(door.getParent(), "open");
        for (int i = 0; i < 25; i++) {
            player.update(0.1f, null, null);
        }
        assertTrue(player.isPaused());
        assertEquals(2, player.getTime(), 1e-6);
        assertEquals(4, shown("Door").getLocalTranslation().x, 1e-3f);
        player.setPaused(false);
        player.update(0.1f, null, null);
        assertEquals(0.2f, shown("Door").getLocalTranslation().x, 1e-3f);
    }

    @Test
    void playingTheSceneRunsItsControls() throws Exception {
        player.playScene();
        player.update(0.1f, null, null);
        assertFalse(shown("Other").getLocalRotation().isIdentity());
        assertEquals(new Quaternion(), root.getChild("Other").getLocalRotation());
        // Controls can put things beside the scene and light it.
        document.getStage().attachChild(new Node("Bullet"));
        document.getStage().addLight(new PointLight());
        document.update();
        assertEquals(1, document.getLights().size());
        player.stop();
        assertEquals(List.of(root), document.getStage().getChildren());
        assertEquals(0, document.getStage().getLocalLightList().size());
        player.playScene();
        // Opening another scene ends it.
        document.open(new Node("Next"), "next.j3o", List.of(), null);
        player.stop();
        assertEquals(1, document.getStage().getChildren().stream().filter(s -> "Next".equals(s.getName())).count());
    }
}
