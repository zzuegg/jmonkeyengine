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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.crowd.BakedClips;
import com.jme3.anim.crowd.CrowdLevel;
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Quad;
import com.jme3.system.NanoTimer;
import com.jme3.texture.Image.Format;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares motion vectors with the distance by which an object has moved in the picture.
 */
@Tag("integration")
class TestMotionVectors {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final int FRAMES = 4;

    private FrameGraph graph;

    /** Shows the motion vectors instead of the scene. */
    private static class ShowMotion extends RenderTechnique {
        private final MotionVectors motionVectors = new MotionVectors();
        private Material copy;

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            motionVectors.initialize(assetManager);
            copy = new Material(assetManager, "Common/MatDefs/Blit/Blit.j3md");
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture velocity = motionVectors.build(builder);
            FrameTexture color = builder.createTexture("Motion", TextureDesc.screen(Format.RGBA32F));
            builder.addPass("Show motion").write(color).fullscreen(copy).texture("Texture", velocity);
            builder.publish(FrameKeys.SCENE_COLOR, color);
        }

        @Override
        protected void cleanup(RenderManager renderManager) {
            motionVectors.cleanup();
        }
    }

    private static Geometry quad(SimpleApplication app) {
        Geometry geometry = new Geometry("Quad", new Quad(1f, 1f));
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", ColorRGBA.White);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(-0.5f, -0.5f, 0f);
        return geometry;
    }

    /** A quad that follows a joint. */
    private static Node skinned(SimpleApplication app) {
        Geometry geometry = quad(app);
        Mesh mesh = geometry.getMesh();
        mesh.setBuffer(VertexBuffer.Type.BoneIndex, 4, new byte[]{1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0});
        mesh.setBuffer(VertexBuffer.Type.BoneWeight, 4, new float[]{0.5f, 0.5f, 0, 0, 0.5f, 0.5f, 0, 0, 0.5f, 0.5f, 0, 0, 0.5f, 0.5f, 0, 0});
        for (VertexBuffer.Type type : new VertexBuffer.Type[]{VertexBuffer.Type.HWBoneIndex, VertexBuffer.Type.HWBoneWeight}) {
            VertexBuffer buffer = new VertexBuffer(type);
            buffer.setUsage(VertexBuffer.Usage.CpuOnly);
            mesh.setBuffer(buffer);
        }
        mesh.setMaxNumWeights(2);
        mesh.generateBindPose();
        Joint[] joints = {new Joint("Root"), new Joint("Moving")};
        joints[0].addChild(joints[1]);
        Armature armature = new Armature(joints);
        armature.saveBindPose();
        armature.saveInitialPose();
        Node node = new Node("Character");
        node.attachChild(geometry);
        node.addControl(new SkinningControl(armature));
        return node;
    }

    private static void moveJoint(Spatial character, float x, float y) {
        character.getControl(SkinningControl.class).getArmature().getJoint("Moving").setLocalTranslation(new Vector3f(x, y, 0f));
    }

    /**
     * Moves something for a few frames, and compares its motion vectors in the last one.
     *
     * @param scene creates the scene, and returns what moves it to a point in time and
     *     tells where the center of the object is then
     * @param background the expected motion of the background, or NaN to leave it out
     */
    private void check(String name, float background, Function<SimpleApplication, IntFunction<Vector3f>> scene)
            throws Exception {
        check(name, background, 1, scene);
    }

    /**
     * @param restFrames after how many frames without movement the motion vectors have to be 0
     */
    private void check(String name, float background, int restFrames,
            Function<SimpleApplication, IntFunction<Vector3f>> scene) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<IntFunction<Vector3f>> mover = new ArrayList<>();
        Vector3f[] places = new Vector3f[FRAMES];
        int runLength = FRAMES + restFrames;
        for (int run = 0; run < 2; run++) {
            RenderTechnique technique = run == 0 ? null : new ShowMotion();
            for (int i = 0; i < runLength; i++) {
                int time = i;
                steps.add(app -> {
                    if (time == 0) {
                        graph.setTechnique(RenderSlots.EFFECTS, technique);
                        // The velocity must not contain the jitter.
                        graph.setTechnique(RenderSlots.SHADOWS, technique == null ? null : new TestTemporalAntiAliasing.Shift());
                    }
                    Vector3f center = mover.get(0).apply(Math.min(time, FRAMES - 1));
                    if (time < FRAMES) {
                        places[time] = app.getCamera().getScreenCoordinates(center);
                    }
                });
            }
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            graph = new FrameGraph(app.getAssetManager());
            app.getViewPort().setPipeline(graph);
            app.getCamera().setLocation(new Vector3f(0f, 0f, 5f));
            mover.add(scene.apply(app));
        }, steps);
        HdrRenderer.Frame picture = frames.get(FRAMES - 1);
        Vector3f moved = places[FRAMES - 1].subtract(places[FRAMES - 2]);
        HdrRenderer.Frame motion = frames.get(runLength + FRAMES - 1);
        double x = 0;
        double y = 0;
        double outside = 0;
        int count = 0;
        for (int py = 0; py < HEIGHT; py++) {
            for (int px = 0; px < WIDTH; px++) {
                // Leaves out the pixels at the edges, where the shift changes what is visible.
                boolean inside = true;
                boolean empty = true;
                for (int d = 0; d < 9; d++) {
                    int nx = Math.max(0, Math.min(WIDTH - 1, px + d % 3 - 1));
                    int ny = Math.max(0, Math.min(HEIGHT - 1, py + d / 3 - 1));
                    boolean covered = picture.get(nx, ny, 0) > 0.5f;
                    inside &= covered;
                    empty &= !covered;
                }
                if (inside) {
                    x += motion.get(px, py, 0) * WIDTH;
                    y += motion.get(px, py, 1) * HEIGHT;
                    count++;
                } else if (empty) {
                    outside = Math.max(outside, Math.hypot(motion.get(px, py, 0) * WIDTH, motion.get(px, py, 1) * HEIGHT));
                }
            }
        }
        System.out.printf("%s: moved by %.2f, %.2f pixels, motion vectors %.2f, %.2f, background %.3f%n", name,
                moved.x, moved.y, x / count, y / count, outside);
        assertTrue(count > 1000, name + ": only " + count + " pixels");
        assertTrue(Math.hypot(moved.x, moved.y) > 1, name + " did not move");
        assertEquals(moved.x, x / count, 0.05, name);
        assertEquals(moved.y, y / count, 0.05, name);
        if (!Float.isNaN(background)) {
            assertEquals(background, outside, 0.01, name + " background");
        }
        HdrRenderer.Frame rest = frames.get(2 * runLength - 1);
        for (int i = 0; i < rest.rgba.length; i++) {
            if (i % 4 < 2) {
                assertEquals(0f, rest.rgba[i] * WIDTH, 0.002f, name + " at rest");
            }
        }
    }

    @Test
    void movingObject() throws Exception {
        check("object", 0f, app -> {
            Geometry geometry = quad(app);
            app.getRootNode().attachChild(geometry);
            return time -> {
                geometry.setLocalTranslation(time * 0.1f - 0.5f, time * -0.05f - 0.5f, 0f);
                return new Vector3f(time * 0.1f, time * -0.05f, 0f);
            };
        });
    }

    /**
     * An integer depth format rounds the tiny values that reversed depth has far away.
     */
    private void checkFarAway(String name, Format format, String material) throws Exception {
        check(name, 0f, app -> {
            Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.ReversedDepth), "needs reversed depth");
            graph.setReversedDepth(true);
            graph.setDepthFormat(format);
            app.getCamera().setFrustumPerspective(45f, (float) WIDTH / HEIGHT, 1f, 60000f);
            Geometry geometry = quad(app);
            if (material != null) {
                geometry.setMaterial(new Material(app.getAssetManager(), material));
                geometry.getMaterial().setVector3("Speed", Vector3f.ZERO);
            }
            geometry.setLocalScale(5000f);
            app.getRootNode().attachChild(geometry);
            return time -> {
                geometry.setLocalTranslation(time * 500f - 2500f, time * -250f - 2500f, -20000f);
                return new Vector3f(time * 500f, time * -250f, -20000f);
            };
        });
    }

    @Test
    void movingObjectFarAwayWithReversedDepth() throws Exception {
        checkFarAway("far object", Format.Depth, null);
        checkFarAway("far object, 24 bits", Format.Depth24Stencil8, null);
        checkFarAway("far object, own technique", Format.Depth, "MotionTest/Slide.j3md");
        checkFarAway("far object, own technique, 24 bits", Format.Depth24Stencil8, "MotionTest/Slide.j3md");
    }

    @Test
    void movingCamera() throws Exception {
        check("camera", 0f, app -> {
            app.getRootNode().attachChild(quad(app));
            return time -> {
                app.getCamera().setLocation(new Vector3f(time * 0.1f, time * -0.05f, 5f - time * 0.1f));
                return Vector3f.ZERO;
            };
        });
    }

    @Test
    void turningCameraAndMovingObject() throws Exception {
        check("turning camera", Float.NaN, app -> {
            Geometry geometry = quad(app);
            app.getRootNode().attachChild(geometry);
            Quaternion start = app.getCamera().getRotation().clone();
            return time -> {
                app.getCamera().setRotation(start.mult(new Quaternion().fromAngles(time * 0.01f, time * 0.02f, 0f)));
                geometry.setLocalTranslation(time * 0.05f - 0.5f, -0.5f, 0f);
                return new Vector3f(time * 0.05f, 0f, 0f);
            };
        });
    }

    @Test
    void skinnedMesh() throws Exception {
        check("skinned", 0f, app -> {
            // Another animated object comes first in the list of previous poses.
            Node other = skinned(app);
            other.setLocalTranslation(0f, 100f, 0f);
            other.setCullHint(Spatial.CullHint.Never);
            app.getRootNode().attachChild(other);
            Node character = skinned(app);
            app.getRootNode().attachChild(character);
            return time -> {
                moveJoint(other, time * -0.3f, 0f);
                moveJoint(character, time * 0.2f, time * 0.1f);
                character.setLocalTranslation(0f, time * -0.1f, 0f);
                // Half of the weight belongs to the joint that moves.
                return new Vector3f(time * 0.1f, time * -0.05f, 0f);
            };
        });
    }

    @Test
    void movingCharacterWithFrozenPose() throws Exception {
        check("frozen pose", 0f, app -> {
            Node other = skinned(app);
            other.setLocalTranslation(0f, 100f, 0f);
            other.setCullHint(Spatial.CullHint.Never);
            app.getRootNode().attachChild(other);
            Node character = skinned(app);
            app.getRootNode().attachChild(character);
            return time -> {
                moveJoint(other, time * -0.3f, 0f);
                moveJoint(character, 0.4f, 0f);
                character.setLocalTranslation(time * 0.1f, time * -0.05f, 0f);
                return new Vector3f(time * 0.1f + 0.2f, time * -0.05f, 0f);
            };
        });
    }

    /** Time only moves when it is told to. */
    private static final class Clock extends NanoTimer {
        private float seconds;

        @Override
        public float getTimeInSeconds() {
            return seconds;
        }
    }

    /**
     * The vertex shader moves the object by the time, in addition to what moves it on the CPU.
     *
     * @param create adds the object, and returns what moves it by one unit to the right and
     *     half a unit down per call argument
     */
    private void checkOwnTechnique(String name, BiFunction<SimpleApplication, Material, Consumer<Float>> create)
            throws Exception {
        check(name, 0f, app -> {
            Clock clock = new Clock();
            app.setTimer(clock);
            Material material = new Material(app.getAssetManager(), "MotionTest/Slide.j3md");
            material.setVector3("Speed", new Vector3f(0.05f, 0.08f, 0f));
            Consumer<Float> mover = create.apply(app, material);
            return time -> {
                // The time of a frame is read after the scene was updated.
                clock.seconds = time;
                mover.accept(time * 0.1f);
                return new Vector3f(time * 0.15f, time * 0.03f, 0f);
            };
        });
    }

    @Test
    void ownTechnique() throws Exception {
        checkOwnTechnique("own technique", (app, material) -> {
            Geometry geometry = quad(app);
            geometry.setMaterial(material);
            app.getRootNode().attachChild(geometry);
            return x -> geometry.setLocalTranslation(x - 0.5f, x * -0.5f - 0.5f, 0f);
        });
    }

    @Test
    void ownTechniqueWithInstances() throws Exception {
        checkOwnTechnique("own technique, instances", (app, material) -> {
            material.setBoolean("UseInstancing", true);
            InstancedNode node = new InstancedNode("Instances");
            Geometry still = quad(app);
            still.setMaterial(material);
            still.setLocalTranslation(100f, 0f, 0f);
            still.setCullHint(Spatial.CullHint.Never);
            Geometry moving = still.clone(false);
            node.attachChild(still);
            node.attachChild(moving);
            node.instance();
            app.getRootNode().attachChild(node);
            return x -> moving.setLocalTranslation(x - 0.5f, x * -0.5f - 0.5f, 0f);
        });
    }

    @Test
    void ownTechniqueInCrowds() throws Exception {
        for (CrowdNode.PaletteAccess access : new CrowdNode.PaletteAccess[]{
            CrowdNode.PaletteAccess.Auto, CrowdNode.PaletteAccess.Texture}) {
            checkOwnTechnique("own technique, crowd " + access, (app, material) -> {
                CrowdNode crowd = new CrowdNode("Crowd");
                crowd.setPaletteAccess(access);
                Node character = skinned(app);
                character.setMaterial(material);
                app.getRootNode().attachChild(crowd);
                assertTrue(crowd.addCharacter(character));
                return x -> {
                    moveJoint(character, x * 2f, x);
                    character.setLocalTranslation(0f, -x, 0f);
                };
            });
        }
    }

    @Test
    void ownTechniqueWithBones() throws Exception {
        checkOwnTechnique("own technique, bones", (app, material) -> {
            Node other = skinned(app);
            other.setLocalTranslation(0f, 100f, 0f);
            other.setCullHint(Spatial.CullHint.Never);
            app.getRootNode().attachChild(other);
            Node character = skinned(app);
            character.setMaterial(material);
            app.getRootNode().attachChild(character);
            return x -> {
                moveJoint(other, x * -3f, 0f);
                // Half of the weight belongs to the joint that moves.
                moveJoint(character, x * 2f, x);
                character.setLocalTranslation(0f, -x, 0f);
            };
        });
    }

    @Test
    void instances() throws Exception {
        check("instances", 0f, app -> {
            InstancedNode node = new InstancedNode("Instances");
            Geometry still = quad(app);
            still.getMaterial().setBoolean("UseInstancing", true);
            still.setLocalTranslation(100f, 0f, 0f);
            still.setCullHint(Spatial.CullHint.Never);
            Geometry moving = still.clone(false);
            node.attachChild(still);
            node.attachChild(moving);
            node.instance();
            app.getRootNode().attachChild(node);
            return time -> {
                moving.setLocalTranslation(time * 0.1f - 0.5f, time * -0.05f - 0.5f, 0f);
                return new Vector3f(time * 0.1f, time * -0.05f, 0f);
            };
        });
    }

    @Test
    void crowds() throws Exception {
        for (CrowdNode.PaletteAccess access : new CrowdNode.PaletteAccess[]{
            CrowdNode.PaletteAccess.Auto, CrowdNode.PaletteAccess.Texture}) {
            check("crowd " + access, 0f, app -> {
                CrowdNode crowd = new CrowdNode("Crowd");
                crowd.setPaletteAccess(access);
                Node character = skinned(app);
                app.getRootNode().attachChild(crowd);
                assertTrue(crowd.addCharacter(character));
                return time -> {
                    moveJoint(character, time * 0.2f, time * 0.1f);
                    character.setLocalTranslation(0f, time * -0.1f, 0f);
                    // Half of the weight belongs to the joint that moves.
                    return new Vector3f(time * 0.1f, time * -0.05f, 0f);
                };
            });
        }
    }

    /** The poses are updated in every second frame only, but the motion has to be the same. */
    @Test
    void crowdsWithLevels() throws Exception {
        for (CrowdNode.PaletteAccess access : new CrowdNode.PaletteAccess[]{
            CrowdNode.PaletteAccess.Auto, CrowdNode.PaletteAccess.Texture}) {
            CrowdNode crowd = new CrowdNode("Crowd");
            Node[] character = new Node[1];
            // The poses are shown late, so they come to rest late.
            check("crowd with levels " + access, 0f, 4, app -> {
                crowd.setPaletteAccess(access);
                crowd.setLevels(app.getCamera(), new CrowdLevel(0f, 2, false));
                character[0] = skinned(app);
                app.getRootNode().attachChild(crowd);
                assertTrue(crowd.addCharacter(character[0]));
                return time -> {
                    moveJoint(character[0], time * 0.2f, time * 0.1f);
                    character[0].setLocalTranslation(0f, time * -0.1f, 0f);
                    // Half of the weight belongs to the joint that moves.
                    return new Vector3f(time * 0.1f, time * -0.05f, 0f);
                };
            });
            assertEquals(2, crowd.getUpdateInterval(character[0]));
        }
    }

    @Test
    void crowdsWithBakedClips() throws Exception {
        for (CrowdNode.PaletteAccess access : new CrowdNode.PaletteAccess[]{
            CrowdNode.PaletteAccess.Auto, CrowdNode.PaletteAccess.Texture}) {
            CrowdNode crowd = new CrowdNode("Crowd");
            Node[] character = new Node[1];
            check("baked crowd " + access, 0f, app -> {
                crowd.setPaletteAccess(access);
                character[0] = skinned(app);
                Joint joint = character[0].getControl(SkinningControl.class).getArmature().getJoint("Moving");
                AnimClip clip = new AnimClip("slide");
                clip.setTracks(new AnimTrack[]{new TransformTrack(joint, new float[]{0f, 2f},
                        new Vector3f[]{Vector3f.ZERO, new Vector3f(4f, 2f, 0f)}, null, null)});
                AnimComposer composer = new AnimComposer();
                composer.addAnimClip(clip);
                composer.setCurrentAction("slide");
                composer.setGlobalSpeed(0f);
                character[0].addControl(composer);
                app.getRootNode().attachChild(crowd);
                assertTrue(crowd.addCharacter(character[0]));
                crowd.setBakedClips(character[0], BakedClips.bake(character[0], 30f));
                return time -> {
                    // After the transition that starts each clip.
                    composer.setTime(0.5 + time * 0.1);
                    character[0].setLocalTranslation(0f, time * -0.1f, 0f);
                    return new Vector3f(0.5f + time * 0.1f, 0.25f + time * -0.05f, 0f);
                };
            });
            assertTrue(crowd.isBaked(character[0]));
        }
    }
}
