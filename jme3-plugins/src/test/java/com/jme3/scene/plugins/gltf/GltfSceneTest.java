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
package com.jme3.scene.plugins.gltf;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.Armature;
import com.jme3.anim.MorphTrack;
import com.jme3.anim.SkinningControl;
import com.jme3.asset.AssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.Light;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.JmeSystem;
import com.jme3.texture.Image;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.util.BufferUtils;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests how the glTF loader reads scenes and nodes, using small models that are defined in the tests.
 */
public class GltfSceneTest {

    private AssetManager assetManager;

    @BeforeEach
    public void init() {
        assetManager = JmeSystem.newAssetManager(GltfSceneTest.class.getResource("/com/jme3/asset/Desktop.cfg"));
    }

    /**
     * The asset manager reuses a loader for several files. Each file must get its own lights.
     */
    @Test
    public void readsLightsOfEachFile() {
        assertLightColor(ColorRGBA.Red, load(lightScene("1,0,0")));
        assertLightColor(ColorRGBA.Green, load(lightScene("0,1,0")));
    }

    /**
     * Only the default scene is visible, also if the file contains scenes without nodes.
     */
    @Test
    public void showsDefaultSceneAfterEmptyScene() {
        Spatial scenes = load("\"scene\":1,\"scenes\":[{\"name\":\"empty\"},{\"name\":\"a\",\"nodes\":[0]},"
                + "{\"name\":\"b\",\"nodes\":[1]}],\"nodes\":[{},{}]");
        Assertions.assertEquals(Spatial.CullHint.Inherit, ((Node) scenes).getChild("a").getLocalCullHint());
        Assertions.assertEquals(Spatial.CullHint.Always, ((Node) scenes).getChild("b").getLocalCullHint());
    }

    /**
     * A file may contain only scenes without nodes.
     */
    @Test
    public void loadsEmptyScene() {
        Spatial scene = load("\"scene\":0,\"scenes\":[{\"name\":\"empty\"}]");
        Assertions.assertEquals(0, scene.getVertexCount());
    }

    /**
     * An animation can move the joints of a skin together with a node below one of them.
     */
    @Test
    public void animatesNodeBelowJoint() {
        String channel = "{\"sampler\":0,\"target\":{\"path\":\"translation\",\"node\":";
        Node scene = (Node) load("\"scene\":0,\"scenes\":[{\"nodes\":[0,1]}],\"nodes\":[{\"skin\":0,\"mesh\":0},"
                + "{\"name\":\"joint\",\"children\":[2]},{\"children\":[3]},"
                + "{\"name\":\"attached\"}],"
                + "\"skins\":[{\"joints\":[1]}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}],"
                + "\"animations\":[{\"name\":\"move\",\"channels\":[" + channel + "1}}," + channel + "3}}],"
                + "\"samplers\":[{\"input\":1,\"output\":0}]}],"
                + "\"accessors\":[{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"},"
                + "{\"componentType\":5126,\"count\":3,\"type\":\"SCALAR\"}]");
        AnimComposer[] composer = new AnimComposer[1];
        scene.depthFirstTraversal(spatial -> {
            if (spatial.getControl(AnimComposer.class) != null) {
                composer[0] = spatial.getControl(AnimComposer.class);
            }
        });
        Assertions.assertEquals(2, composer[0].getAnimClip("move").getTracks().length);
        Assertions.assertNotNull(composer[0].getSpatial().getControl(SkinningControl.class));
        Assertions.assertNotNull(scene.getChild("attached"));
    }

    /**
     * Joints place a skinned mesh relative to the nodes above the skeleton. The node of the mesh has no influence.
     */
    @Test
    public void placesSkinnedMeshByItsJoints() {
        Spatial scene = load(skinnedScene("{\"rotation\":[0,0.7071068,0,0.7071068],\"children\":[1,2]},"
                + "{\"translation\":[7,8,9],\"mesh\":0,\"skin\":0},"
                + "{\"translation\":[1,0,0],\"scale\":[2,2,2],\"children\":[3]},{\"translation\":[0,1,0]}", "[3]"));
        assertSkinOrigins(scene, new Vector3f(0, 2, -1));
    }

    /**
     * The joints of a skin can be below different nodes.
     */
    @Test
    public void placesJointsWithDifferentParents() {
        String nodes = "{\"children\":[1,2,3]},{\"mesh\":0,\"skin\":0},{\"translation\":[1,0,0]},"
                + "{\"translation\":[0,5,0],\"children\":[4]},{\"translation\":[0,0,2]}";
        assertSkinOrigins(load(skinnedScene(nodes, "[2,4]")), new Vector3f(1, 0, 0));
        assertSkinOrigins(load(skinnedScene(nodes, "[4,2]")), new Vector3f(0, 5, 2));
    }

    /**
     * The model must not be attached to a node that only the loader uses.
     */
    @Test
    public void hasNoParent() {
        Assertions.assertNull(load("\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{}]").getParent());
    }

    /**
     * A node can be a joint of several skins, whose meshes are at different places.
     */
    @Test
    public void sharesJointsBetweenSkins() {
        String nodes = "{\"children\":[1,3,4]},{\"translation\":[5,0,0],\"children\":[2]},{\"mesh\":0,\"skin\":0},"
                + "{\"mesh\":0,\"skin\":1},{\"translation\":[0,2,0],\"children\":[5,6]},{},{\"translation\":[1,0,0]}";
        assertSkinOrigins(load(skinnedScene(nodes, "[5,6]", "[5]")), new Vector3f(0, 2, 0), new Vector3f(0, 2, 0));
        // The second mesh is closer to the root, so it comes first.
        assertSkinOrigins(load(skinnedScene(nodes, "[5,6]", "[6,5]")), new Vector3f(1, 2, 0), new Vector3f(0, 2, 0));
    }

    /**
     * Joints of one skin can be below a joint of another skin, or below other nodes that are below a joint.
     */
    @Test
    public void placesNestedSkeletons() {
        assertSkinOrigins(load(skinnedScene("{\"children\":[1,2,3]},{\"mesh\":0,\"skin\":0},{\"mesh\":0,\"skin\":1},"
                + "{\"translation\":[1,0,0],\"children\":[4]},{\"translation\":[0,2,0],\"children\":[5]},"
                + "{\"translation\":[0,0,3]}", "[3]", "[5]")), new Vector3f(1, 0, 0), new Vector3f(1, 2, 3));
        assertSkinOrigins(load(skinnedScene("{\"children\":[1,2]},{\"mesh\":0,\"skin\":0},"
                + "{\"translation\":[1,0,0],\"children\":[3]},{\"translation\":[0,2,0],\"children\":[4]},"
                + "{\"translation\":[0,0,3]}", "[4,2]")), new Vector3f(1, 2, 3));
    }

    /**
     * A joint does not move a skinned mesh as a whole.
     */
    @Test
    public void placesSkinnedMeshBelowJoint() {
        assertSkinOrigins(load(skinnedScene("{\"children\":[1]},{\"translation\":[0,1,0],\"children\":[2]},"
                + "{\"translation\":[7,8,9],\"mesh\":0,\"skin\":0}", "[1]")), new Vector3f(0, 1, 0));
        String nodes = "{\"children\":[1,3]},{\"translation\":[0,1,0],\"children\":[2]},"
                + "{\"translation\":[7,8,9],\"mesh\":0,\"skin\":%d},{\"translation\":[2,0,0]}";
        assertSkinOrigins(load(skinnedScene(String.format(nodes, 1), "[1]", "[3]")), new Vector3f(2, 0, 0));
        assertSkinOrigins(load(skinnedScene(String.format(nodes, 0), "[3]", "[1]")), new Vector3f(2, 0, 0));
    }

    /**
     * Animations of the nodes above a skeleton also move its meshes, and those of the node of the mesh don't.
     */
    @Test
    public void animatesNodesAboveSkeleton() {
        // Node 2 is above joint 3.
        String nodes = "{\"children\":[1,2]},{\"mesh\":0,\"skin\":0},{\"translation\":[1,0,0],\"children\":[3]},"
                + "{\"translation\":[0,0,2]}";
        assertSkinOrigins(animate(nodes, new int[]{2}, "[3]"), new Vector3f(0, 3, 2));
        assertSkinOrigins(animate(nodes, new int[]{2, 3}, "[3]"), new Vector3f(0, 6, 0));
        assertSkinOrigins(animate(nodes, new int[]{1, 3}, "[3]"), new Vector3f(1, 3, 0));
    }

    /**
     * An animation can move several skins together, and a joint that belongs to more than one of them.
     */
    @Test
    public void animatesSeveralSkins() {
        String nodes = "{\"children\":[1,2,3,4]},{\"mesh\":0,\"skin\":0},{\"mesh\":0,\"skin\":1},"
                + "{\"translation\":[1,0,0]},{\"translation\":[2,0,0],\"children\":[5]},{\"translation\":[0,0,1]}";
        assertSkinOrigins(animate(nodes, new int[]{3, 4}, "[3]", "[5,4]"), new Vector3f(0, 3, 0),
                new Vector3f(0, 3, 1));
        assertSkinOrigins(animate(nodes, new int[]{4}, "[4]", "[5,4]"), new Vector3f(0, 3, 0),
                new Vector3f(0, 3, 1));
        assertSkinOrigins(animate(nodes, new int[]{4}, "[3]", "[5]"), new Vector3f(1, 0, 0),
                new Vector3f(0, 3, 1));
    }

    /**
     * Loads and plays an animation that moves nodes to (0,3,0).
     */
    private Spatial animate(String nodes, int[] animatedNodes, String... joints) {
        StringBuilder channels = new StringBuilder();
        for (int node : animatedNodes) {
            channels.append(channels.length() == 0 ? "" : ",").append("{\"sampler\":0,\"target\":"
                    + "{\"path\":\"translation\",\"node\":").append(node).append("}}");
        }
        return playAnimation(skinnedScene(nodes, joints), channels.toString());
    }

    /**
     * Loads and plays an animation. Its sampler 0 has the vector (0,3,0) and sampler 1 has the number 0.
     */
    private Spatial playAnimation(String scene, String channels) {
        Spatial loaded = loadAnimation(scene, "{\"name\":\"move\"," + samplers(channels) + "}");
        // Joints and controls must also stay connected in copies.
        Spatial model = BinaryExporter.saveAndLoad(assetManager, loaded).clone();
        List<AnimComposer> composers = new ArrayList<>();
        model.depthFirstTraversal(spatial -> {
            AnimComposer composer = spatial.getControl(AnimComposer.class);
            if (composer != null && composer.getAnimClip("move") != null) {
                composers.add(composer);
            }
        });
        Assertions.assertEquals(1, composers.size());
        composers.get(0).setCurrentAction("move");
        model.updateLogicalState(1f);
        model.updateLogicalState(1f);
        model.updateGeometricState();
        return model;
    }

    private Spatial loadAnimation(String scene, String animations) {
        return load(scene.substring(0, scene.length() - 1)
                + ",{\"bufferView\":0,\"componentType\":5126,\"count\":1,\"type\":\"SCALAR\"},"
                + "{\"bufferView\":1,\"componentType\":5126,\"count\":1,\"type\":\"VEC3\"}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteLength\":4},{\"buffer\":0,\"byteOffset\":4,\"byteLength\":12}],"
                + "\"buffers\":[{\"byteLength\":16,\"uri\":\"data:application/octet-stream;base64,"
                + "AAAAAAAAAAAAAEBAAAAAAA==\"}],\"animations\":[" + animations + "]");
    }

    private static String samplers(String channels) {
        return "\"channels\":[" + channels
                + "],\"samplers\":[{\"input\":3,\"output\":4},{\"input\":3,\"output\":3}]";
    }

    private static String move(int node) {
        return "{\"sampler\":0,\"target\":{\"path\":\"translation\",\"node\":" + node + "}}";
    }

    private static final String MESH_BELOW_JOINT = "{\"children\":[1]},{\"children\":[2]},"
            + "{\"mesh\":0,\"skin\":0,\"extensions\":{\"KHR_node_visibility\":{\"visible\":true}}}";

    /**
     * The geometries of a skinned mesh can't stay below a joint, but its other animations still have to work.
     */
    @Test
    public void animatesWeightsAndVisibilityOfSkinnedMeshBelowJoint() {
        String morphScene = skinnedScene(MESH_BELOW_JOINT, "[1]").replace("\"WEIGHTS_0\":2}",
                "\"WEIGHTS_0\":2},\"targets\":[{\"POSITION\":0}]");
        Spatial model = playAnimation(morphScene,
                move(1) + ",{\"sampler\":1,\"target\":{\"path\":\"weights\",\"node\":2}}");
        long morphTracks = Arrays.stream(findComposer(model).getAnimClip("move").getTracks())
                .filter(track -> track instanceof MorphTrack).count();
        Assertions.assertEquals(1, morphTracks);

        String hide = move(1) + ",{\"sampler\":1,\"target\":{\"path\":\"pointer\",\"extensions\":"
                + "{\"KHR_animation_pointer\":{\"pointer\":\"/nodes/2/extensions/KHR_node_visibility/visible\"}}}}";
        model = playAnimation(skinnedScene(MESH_BELOW_JOINT, "[1]"), hide);
        assertSkinOrigins(model, new Vector3f(0, 3, 0));
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                Assertions.assertEquals(Spatial.CullHint.Always, spatial.getCullHint());
            }
        });
    }

    private static AnimComposer findComposer(Spatial model) {
        List<AnimComposer> composers = new ArrayList<>();
        model.depthFirstTraversal(spatial -> {
            if (spatial.getControl(AnimComposer.class) != null) {
                composers.add(spatial.getControl(AnimComposer.class));
            }
        });
        Assertions.assertEquals(1, composers.size());
        return composers.get(0);
    }

    /**
     * Animations can have the same name, for example one for each character.
     */
    @Test
    public void keepsAnimationsWithSameName() {
        String nodes = "{\"children\":[1,2,3,4]},{\"mesh\":0,\"skin\":0},{\"mesh\":0,\"skin\":1},{},{}";
        Spatial model = loadAnimation(skinnedScene(nodes, "[3]", "[4]"), "{\"name\":\"idle\"," + samplers(move(3))
                + "},{\"name\":\"idle\"," + samplers(move(4)) + "}");
        Assertions.assertEquals(new HashSet<>(Arrays.asList("idle", "idle_1")),
                new HashSet<>(findComposer(model).getAnimClipsNames()));
    }

    /**
     * A skeleton that is in no scene must not take the animation of other nodes with it.
     */
    @Test
    public void ignoresSkeletonOutsideOfScene() {
        String nodes = "{\"children\":[1,2]},{\"name\":\"box\"},{},{}";
        Node model = (Node) playAnimation(skinnedScene(nodes, "[3]"), move(1) + "," + move(3));
        Assertions.assertEquals(new Vector3f(0, 3, 0), model.getChild("box").getWorldTranslation());
    }

    /**
     * Mirrored nodes don't influence a skinned mesh, unless they are above its joints.
     */
    @Test
    public void placesSkinnedMeshOnMirroredNode() {
        assertSkinOrigins(load(skinnedScene("{\"scale\":[-1,1,1],\"children\":[1,2]},{\"mesh\":0,\"skin\":0},"
                + "{\"translation\":[1,0,0]}", "[2]")), new Vector3f(-1, 0, 0));
        assertSkinOrigins(load(skinnedScene("{\"children\":[1,2]},{\"scale\":[-1,1,1],\"mesh\":0,\"skin\":0},"
                + "{\"translation\":[1,0,0]}", "[2]")), new Vector3f(1, 0, 0));
        assertSkinOrigins(load(skinnedScene("{\"children\":[1,2]},{\"scale\":[0,0,0],\"mesh\":0,\"skin\":0},"
                + "{\"translation\":[1,0,0]}", "[2]")), new Vector3f(1, 0, 0));
    }

    /**
     * If scenes share a node, its animations and lights must work in the default scene.
     */
    @Test
    public void prefersDefaultSceneForSharedNodes() {
        String scene = "\"scene\":1,\"scenes\":[{\"nodes\":[0]},{\"nodes\":[0]}],\"nodes\":[{\"name\":\"lamp\","
                + "\"extensions\":{\"KHR_lights_punctual\":{\"light\":0}}}],\"extensions\":{\"KHR_lights_punctual\":"
                + "{\"lights\":[{\"type\":\"point\"}]}},\"accessors\":[{},{},{}]";
        Node model = (Node) playAnimation(scene, move(0));
        Node defaultScene = (Node) model.getChild(1);
        Assertions.assertNotEquals(Spatial.CullHint.Always, defaultScene.getCullHint());
        Assertions.assertEquals(new Vector3f(0, 3, 0), defaultScene.getChild("lamp").getWorldTranslation());
        Assertions.assertTrue(model.getLocalLightList().get(0).isEnabled());
    }

    /**
     * An animation can move only nodes below several joints, but none of the joints.
     */
    @Test
    @Timeout(10)
    public void animatesOnlyNodesBelowJoints() {
        String channel = "{\"sampler\":0,\"target\":{\"path\":\"translation\",\"node\":";
        Node scene = (Node) load("\"scene\":0,\"scenes\":[{\"nodes\":[0,1]}],\"nodes\":[{\"skin\":0,\"mesh\":0},"
                + "{\"name\":\"joint\",\"children\":[2,3]},{\"name\":\"attached1\"},"
                + "{\"name\":\"joint2\",\"children\":[4]},{\"name\":\"attached2\"}],"
                + "\"skins\":[{\"joints\":[1,3]}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}],"
                + "\"animations\":[{\"name\":\"move\",\"channels\":[" + channel + "2}}," + channel + "4}}],"
                + "\"samplers\":[{\"input\":1,\"output\":0}]}],"
                + "\"accessors\":[{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"},"
                + "{\"componentType\":5126,\"count\":3,\"type\":\"SCALAR\"}]");
        List<AnimComposer> composers = new ArrayList<>();
        scene.depthFirstTraversal(spatial -> {
            if (spatial.getControl(AnimComposer.class) != null) {
                composers.add(spatial.getControl(AnimComposer.class));
            }
        });
        Assertions.assertEquals(1, composers.size());
        Assertions.assertNotNull(composers.get(0).getAnimClip("move"));
        Assertions.assertNotNull(scene.getChild("attached1"));
        Assertions.assertNotNull(scene.getChild("attached2"));
    }

    /**
     * Skins whose meshes have the same parent don't influence each other.
     */
    @Test
    public void separatesSkinsWithCommonParent() {
        Spatial scene = load(skinnedScene("{\"children\":[1,2,3,4,5]},{\"mesh\":0,\"skin\":0},"
                + "{\"translation\":[7,8,9],\"mesh\":0,\"skin\":1},{\"mesh\":0,\"skin\":0},"
                + "{\"translation\":[1,0,0]},{\"translation\":[2,0,0]}", "[4]", "[5]"));
        assertSkinOrigins(scene, new Vector3f(1, 0, 0), new Vector3f(2, 0, 0), new Vector3f(1, 0, 0));
    }

    private static String skinnedScene(String nodes, String... joints) {
        StringBuilder skins = new StringBuilder();
        for (String skinJoints : joints) {
            skins.append(skins.length() == 0 ? "" : ",").append("{\"joints\":").append(skinJoints).append('}');
        }
        return "\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[" + nodes + "],\"skins\":[" + skins + "],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"JOINTS_0\":1,\"WEIGHTS_0\":2}}]}],"
                + "\"accessors\":[{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"},"
                + "{\"componentType\":5121,\"count\":3,\"type\":\"VEC4\"},"
                + "{\"componentType\":5126,\"count\":3,\"type\":\"VEC4\"}]";
    }

    /**
     * Checks where the first joint of its skin moves the origin of each mesh.
     */
    private static void assertSkinOrigins(Spatial scene, Vector3f... expected) {
        List<Vector3f> origins = new ArrayList<>();
        scene.breadthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                int count = 0;
                for (Spatial ancestor = spatial; ancestor != null; ancestor = ancestor.getParent()) {
                    for (int i = 0; i < ancestor.getNumControls(); i++) {
                        if (ancestor.getControl(i) instanceof SkinningControl) {
                            Armature armature = ((SkinningControl) ancestor.getControl(i)).getArmature();
                            armature.update();
                            Vector3f origin = armature.computeSkinningMatrices()[0].mult(Vector3f.ZERO);
                            origins.add(spatial.localToWorld(origin, null));
                            count++;
                        }
                    }
                }
                Assertions.assertEquals(1, count);
            }
        });
        Assertions.assertEquals(expected.length, origins.size());
        for (int i = 0; i < expected.length; i++) {
            Assertions.assertTrue(expected[i].isSimilar(origins.get(i), 1e-4f), origins.toString());
        }
    }

    /**
     * A lit mesh without normals gets flat ones, so each triangle needs its own vertices.
     */
    @Test
    public void createsFlatNormals() {
        List<Mesh> meshes = new ArrayList<>();
        load(foldedStrip("{}")).depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                meshes.add(((Geometry) spatial).getMesh());
            }
        });
        Mesh mesh = meshes.get(0);
        Assertions.assertEquals(Mesh.Mode.Triangles, mesh.getMode());
        Assertions.assertEquals(6, mesh.getVertexCount());
        Assertions.assertEquals(2, mesh.getTriangleCount());
        Vector3f[] normals = BufferUtils.getVector3Array(mesh.getFloatBuffer(VertexBuffer.Type.Normal));
        Vector3f[] offsets = BufferUtils.getVector3Array(
                mesh.getMorphTargets()[0].getBuffer(VertexBuffer.Type.Position));
        Vector3f folded = new Vector3f(1, 1, 1).normalizeLocal();
        for (int i = 0; i < 3; i++) {
            Assertions.assertTrue(normals[i].isSimilar(Vector3f.UNIT_Z, 1e-6f), normals[i].toString());
            Assertions.assertTrue(normals[i + 3].isSimilar(folded, 1e-6f), normals[i + 3].toString());
        }
        // The second triangle has the vertices 2, 1 and 3.
        Assertions.assertArrayEquals(new Vector3f[]{Vector3f.ZERO, Vector3f.ZERO, Vector3f.UNIT_Z,
            Vector3f.UNIT_Z, Vector3f.ZERO, new Vector3f(0, 0, 2)}, offsets);
    }

    /**
     * Unlit materials don't need normals, so the mesh stays as small as it is.
     */
    @Test
    public void keepsUnlitMeshWithoutNormals() {
        load(foldedStrip("{\"extensions\":{\"KHR_materials_unlit\":{}}}")).depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                Mesh mesh = ((Geometry) spatial).getMesh();
                Assertions.assertEquals(4, mesh.getVertexCount());
                Assertions.assertNull(mesh.getBuffer(VertexBuffer.Type.Normal));
            }
        });
    }

    /**
     * Two triangles as an indexed strip, with a morph target.
     */
    private static String foldedStrip(String material) {
        return "\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],\"materials\":[" + material + "],"
                + "\"meshes\":[{\"primitives\":[{\"mode\":5,\"attributes\":{\"POSITION\":0},\"indices\":2,"
                + "\"material\":0,\"targets\":[{\"POSITION\":1}]}]}],"
                + "\"accessors\":[{\"bufferView\":0,\"componentType\":5126,\"count\":4,\"type\":\"VEC3\"},"
                + "{\"bufferView\":1,\"componentType\":5126,\"count\":4,\"type\":\"VEC3\"},"
                + "{\"bufferView\":2,\"componentType\":5121,\"count\":4,\"type\":\"SCALAR\"}],"
                + "\"bufferViews\":[{\"buffer\":0,\"byteLength\":48},"
                + "{\"buffer\":0,\"byteOffset\":48,\"byteLength\":48},"
                + "{\"buffer\":0,\"byteOffset\":96,\"byteLength\":4}],"
                + "\"buffers\":[{\"byteLength\":100,\"uri\":\"data:application/octet-stream;base64,"
                + "AAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAAAAAAAAgD8AAAAAAACAPwAAgD8AAIC/AAAA"
                + "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAIA/AAAAAAAAAAAAAABAAAECAw==\"}]";
    }

    /**
     * Colors are in sRGB and other textures are linear, also if they use the same image.
     */
    @Test
    public void readsTexturesInTheRightColorSpace() {
        String image = "data:image/png;base64,"
                + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        Spatial scene = load("\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0},\"material\":0},"
                + "{\"attributes\":{\"POSITION\":0},\"material\":0}]}],"
                + "\"images\":[{\"uri\":\"" + image + "\"},{\"uri\":\"" + image + "\"}],"
                + "\"textures\":[{\"source\":0},{\"source\":1}],"
                + "\"materials\":[{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0},"
                + "\"metallicRoughnessTexture\":{\"index\":0}},\"occlusionTexture\":{\"index\":1}}],"
                + "\"accessors\":[{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"}]");
        scene.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                Material material = ((Geometry) spatial).getMaterial();
                Assertions.assertEquals(ColorSpace.sRGB, getColorSpace(material, "BaseColorMap"));
                Assertions.assertEquals(ColorSpace.Linear, getColorSpace(material, "MetallicRoughnessMap"));
                Assertions.assertEquals(ColorSpace.Linear, getColorSpace(material, "LightMap"));
            }
        });
    }

    /**
     * Gray images and images with 16 bits per channel also contain sRGB colors.
     */
    @Test
    public void readsColorsInUnusualFormats() {
        Image gray = loadBaseColor("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAAAAAA6fptVAAAACklEQVR4nGNo"
                + "AAAAggCBd81ytgAAAABJRU5ErkJggg==");
        Assertions.assertEquals(ColorSpace.sRGB, gray.getColorSpace());

        Image deep = loadBaseColor("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABEAYAAABPhRjKAAAAC0lEQVR4nGNo"
                + "gAIAEgkEAbbL+QwAAAAASUVORK5CYII=");
        Assertions.assertEquals(ColorSpace.Linear, deep.getColorSpace());
        ColorRGBA color = ImageRaster.create(deep).getPixel(0, 0);
        Assertions.assertEquals(0.216f, color.r, 0.001f);
        Assertions.assertEquals(0.216f, color.b, 0.001f);
        Assertions.assertEquals(0.502f, color.a, 0.001f);
    }

    private Image loadBaseColor(String png) {
        Image[] result = new Image[1];
        load("\"scene\":0,\"scenes\":[{\"nodes\":[0]}],\"nodes\":[{\"mesh\":0}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0},\"material\":0}]}],"
                + "\"images\":[{\"uri\":\"data:image/png;base64," + png + "\"}],\"textures\":[{\"source\":0}],"
                + "\"materials\":[{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0}},"
                + "\"occlusionTexture\":{\"index\":0}}],"
                + "\"accessors\":[{\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"}]")
                .depthFirstTraversal(spatial -> {
                    if (spatial instanceof Geometry) {
                        Material material = ((Geometry) spatial).getMaterial();
                        result[0] = material.getTextureParam("BaseColorMap").getTextureValue().getImage();
                        // The same image contains data that is not in sRGB.
                        Image occlusion = material.getTextureParam("LightMap").getTextureValue().getImage();
                        Assertions.assertEquals(ColorSpace.Linear, occlusion.getColorSpace());
                        Assertions.assertEquals(0.502f, ImageRaster.create(occlusion).getPixel(0, 0).r, 0.001f);
                    }
                });
        return result[0];
    }

    private static ColorSpace getColorSpace(Material material, String name) {
        return material.getTextureParam(name).getTextureValue().getImage().getColorSpace();
    }

    private static String lightScene(String color) {
        return "\"scene\":0,\"scenes\":[{\"nodes\":[0]}],"
                + "\"nodes\":[{\"extensions\":{\"KHR_lights_punctual\":{\"light\":0}}}],"
                + "\"extensions\":{\"KHR_lights_punctual\":{\"lights\":[{\"type\":\"point\",\"color\":[" + color
                + "]}]}}";
    }

    private static void assertLightColor(ColorRGBA expected, Spatial scene) {
        List<Light> lights = new ArrayList<>();
        scene.depthFirstTraversal(spatial -> spatial.getLocalLightList().forEach(lights::add));
        Assertions.assertEquals(1, lights.size());
        ColorRGBA color = lights.get(0).getColor();
        float max = Math.max(color.r, Math.max(color.g, color.b));
        Assertions.assertEquals(expected, new ColorRGBA(color.r / max, color.g / max, color.b / max, 1));
    }

    private Spatial load(String content) {
        String json = "{\"asset\":{\"version\":\"2.0\"}," + content + "}";
        return (Spatial) assetManager.loadAssetFromStream(new GltfModelKey("test.gltf"),
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }
}
