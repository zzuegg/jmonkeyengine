/*
 * Copyright (c) 2009-2024 jMonkeyEngine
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

import static com.jme3.scene.plugins.gltf.GltfMaterialData.*;
import static com.jme3.scene.plugins.gltf.GltfUtils.assertNotNull;
import static com.jme3.scene.plugins.gltf.GltfUtils.findCommonAncestor;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAdapterForMaterial;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsBoolean;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsColor;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsFloat;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsInt;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsInteger;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsString;
import static com.jme3.scene.plugins.gltf.GltfUtils.getIndex;
import static com.jme3.scene.plugins.gltf.GltfUtils.getMagFilter;
import static com.jme3.scene.plugins.gltf.GltfUtils.getMeshMode;
import static com.jme3.scene.plugins.gltf.GltfUtils.getMinFilter;
import static com.jme3.scene.plugins.gltf.GltfUtils.getNumberOfComponents;
import static com.jme3.scene.plugins.gltf.GltfUtils.getVertexBufferFormat;
import static com.jme3.scene.plugins.gltf.GltfUtils.getVertexBufferType;
import static com.jme3.scene.plugins.gltf.GltfUtils.getWrapMode;
import static com.jme3.scene.plugins.gltf.GltfUtils.padBuffer;
import static com.jme3.scene.plugins.gltf.GltfUtils.parse;
import static com.jme3.scene.plugins.gltf.GltfUtils.populateBuffer;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.MorphControl;
import com.jme3.anim.MorphTrack;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetLoader;
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.plugins.json.JsonArray;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import com.jme3.plugins.json.JsonPrimitive;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.CameraNode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.control.CameraControl;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.scene.mesh.MorphTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferInputStream;
import com.jme3.util.BufferUtils;
import com.jme3.util.IntMap;
import com.jme3.util.SafeArrayList;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;

/**
 * GLTF 2.0 loader Created by Nehon on 07/08/2017.
 */
public class GltfLoader implements AssetLoader {

    private static final Logger logger = Logger.getLogger(GltfLoader.class.getName());

    // Data cache for already parsed JME objects
    private final Map<String, Object[]> dataCache = new HashMap<>();
    // Buffer views that don't exist in the JSON. Their indices follow those of the JSON.
    private final List<BufferViewData> generatedBufferViews = new ArrayList<>();
    // The color space of the first use of each image, and copies for uses with the other color space
    private final Map<Image, ColorSpace> imageColorSpaces = new IdentityHashMap<>();
    private final Map<Image, Image> convertedImages = new IdentityHashMap<>();
    private final Map<Texture2D, Texture2D> convertedTextures = new IdentityHashMap<>();
    private JsonArray scenes;
    private JsonArray nodes;
    private JsonArray meshes;
    private JsonArray accessors;
    private JsonArray bufferViews;
    private JsonArray buffers;
    private JsonArray materials;
    private JsonArray textures;
    private JsonArray images;
    private JsonArray samplers;
    private JsonArray animations;
    private JsonArray skins;
    private JsonArray cameras;

    private Material defaultMat;
    private AssetInfo info;
    private JsonObject docRoot;
    private Node rootNode;

    private final FloatArrayPopulator floatArrayPopulator = new FloatArrayPopulator();
    private final Vector3fArrayPopulator vector3fArrayPopulator = new Vector3fArrayPopulator();
    private final QuaternionArrayPopulator quaternionArrayPopulator = new QuaternionArrayPopulator();
    private final Matrix4fArrayPopulator matrix4fArrayPopulator = new Matrix4fArrayPopulator();
    @Deprecated private final Map<String, MaterialAdapter> defaultMaterialAdapters = new HashMap<>();
    private final CustomContentManager customContentManager = new CustomContentManager();
    private boolean useNormalsFlag = false;

    Map<SkinData, List<Spatial>> skinnedSpatials = new LinkedHashMap<>();
    // The nodes above the skeletons
    private final Map<Joint, Spatial> jointParents = new IdentityHashMap<>();
    private final IntMap<SkinBuffers> skinBuffers = new IntMap<>();

    private static SafeArrayList<GltfMaterialFactory> materialFactoryList = new SafeArrayList<>(GltfMaterialFactory.class);

    static {
        materialFactoryList.add(new UnshadedMaterialFactory());
        materialFactoryList.add(new PBRLightingMaterialFactory());
    }

    public GltfLoader() {
        defaultMaterialAdapters.put("pbrMetallicRoughness", new PBRMetalRoughMaterialAdapter());
    }

    @Override
    public Object load(AssetInfo assetInfo) throws IOException {
        return loadFromStream(assetInfo, assetInfo.openStream());
    }

    protected Object loadFromStream(AssetInfo assetInfo, InputStream stream) throws IOException {
        try {
            info = assetInfo;
            skinnedSpatials.clear();
            rootNode = new Node();

            if (defaultMat == null) {
                defaultMat = new Material(assetInfo.getManager(), "Common/MatDefs/Light/PBRLighting.j3md");
                defaultMat.setColor("BaseColor", ColorRGBA.White);
                defaultMat.setFloat("Metallic", 0f);
                defaultMat.setFloat("Roughness", 1f);
            }

            docRoot = parse(stream);

            JsonObject asset = docRoot.getAsJsonObject().get("asset").getAsJsonObject();
            getAsString(asset, "generator");
            String version = getAsString(asset, "version");
            String minVersion = getAsString(asset, "minVersion");
            if (!isSupported(version, minVersion)) {
                logger.log(Level.SEVERE, "Gltf Loader doesn''t support this gltf version: {0}{1}",
                        new Object[] { version, minVersion != null ? ("/" + minVersion) : "" });
            }

            scenes = docRoot.getAsJsonArray("scenes");
            nodes = docRoot.getAsJsonArray("nodes");
            meshes = docRoot.getAsJsonArray("meshes");
            accessors = docRoot.getAsJsonArray("accessors");
            bufferViews = docRoot.getAsJsonArray("bufferViews");
            buffers = docRoot.getAsJsonArray("buffers");
            materials = docRoot.getAsJsonArray("materials");
            textures = docRoot.getAsJsonArray("textures");
            images = docRoot.getAsJsonArray("images");
            samplers = docRoot.getAsJsonArray("samplers");
            animations = docRoot.getAsJsonArray("animations");
            skins = docRoot.getAsJsonArray("skins");
            cameras = docRoot.getAsJsonArray("cameras");

            customContentManager.init(this);

            readSkins();
            readCameras();

            JsonPrimitive defaultScene = docRoot.getAsJsonPrimitive("scene");

            readScenes(defaultScene, rootNode);

            rootNode = customContentManager.readExtensionAndExtras("root", docRoot, rootNode);

            // Loading animations
            if (animations != null) {
                for (int i = 0; i < animations.size(); i++) {
                    readAnimation(i);
                }
            }

            setupControls();

            // only one scene, let's not return the root.
            if (rootNode.getChildren().size() == 1) {
                Node child = (Node) rootNode.getChild(0);
                // Migrate lights that were in the parent to the child.
                rootNode.getLocalLightList().forEach(child::addLight);
                rootNode = child;
            }
            // no name for the scene... let's set the file name.
            if (rootNode.getName() == null) {
                rootNode.setName(assetInfo.getKey().getName());
            }
            return rootNode;
        } catch (Exception e) {
            throw new AssetLoadException("An error occurred loading " + assetInfo.getKey().getName(), e);
        } finally {
            stream.close();
            dataCache.clear();
            generatedBufferViews.clear();
            imageColorSpaces.clear();
            convertedImages.clear();
            convertedTextures.clear();
            skinBuffers.clear();
            skinnedSpatials.clear();
            jointParents.clear();
            info = null;
            docRoot = null;
            rootNode = null;
            defaultMat = null;
            accessors = null;
            bufferViews = null;
            buffers = null;
            scenes = null;
            nodes = null;
            meshes = null;
            materials = null;
            textures = null;
            images = null;
            samplers = null;
            animations = null;
            skins = null;
            cameras = null;
            useNormalsFlag = false;
        }
    }

    private void setDefaultParams(Material mat) {
        mat.setColor("BaseColor", ColorRGBA.White);
        mat.setFloat("Metallic", 0f);
        mat.setFloat("Roughness", 1f);
    }

    private boolean isSupported(String version, String minVersion) {
        return "2.0".equals(version);
    }

    public void readScenes(JsonPrimitive defaultScene, Node rootNode) throws IOException {
        if (scenes == null) {
            // no scene... let's handle this later...
            throw new AssetLoadException("Gltf files with no scene is not yet supported");
        }

        int defaultSceneIndex = defaultScene != null ? defaultScene.getAsInt() : 0;
        Spatial activeScene = null;
        for (int i = 0; i < scenes.size(); i++) {
            JsonElement scene = scenes.get(i);
            Node sceneNode = new Node();
            // Specs say that only the default scene should be rendered.
            // If there are several scenes, they are attached to the rootScene, but they are culled.
            sceneNode.setCullHint(Spatial.CullHint.Always);

            sceneNode.setName(getAsString(scene.getAsJsonObject(), "name"));
            // If the scene is empty, ignore it.
            if (!scene.getAsJsonObject().has("nodes")) {
                continue;
            }
            JsonArray sceneNodes = scene.getAsJsonObject().getAsJsonArray("nodes");
            sceneNode = customContentManager.readExtensionAndExtras("scene", scene, sceneNode);
            rootNode.attachChild(sceneNode);
            if (activeScene == null || i == defaultSceneIndex) {
                activeScene = sceneNode;
            }
            for (JsonElement node : sceneNodes) {
                readChild(sceneNode, node);
            }
        }

        // Setting the default scene cul hint to inherit.
        if (activeScene != null) {
            activeScene.setCullHint(Spatial.CullHint.Inherit);
        }
    }

    public Object readNode(int nodeIndex) throws IOException {
        Object obj = fetchFromCache("nodes", nodeIndex, Object.class);
        if (obj != null) {
            if (obj instanceof JointWrapper) {
                // the node can be a previously loaded bone, let's return it
                return obj;
            } else {
                // If a spatial is referenced several times, it may be attached to different parents,
                // and it's not possible in JME, so we have to clone it.
                return ((Spatial) obj).clone();
            }
        }
        Spatial spatial;
        JsonObject nodeData = nodes.get(nodeIndex).getAsJsonObject();
        JsonArray children = nodeData.getAsJsonArray("children");
        Integer meshIndex = getAsInteger(nodeData, "mesh");
        if (meshIndex != null) {
            assertNotNull(meshes, "Can't find any mesh data, yet a node references a mesh");

            // there is a mesh in this node, however gltf
            // can split meshes in primitives (some kind of sub meshes),
            // We don't have this in JME, so we have to make one Mesh and one Geometry for each primitive.
            Geometry[] primitives = readMeshPrimitives(meshIndex);

            Node node = new Node();
            for (Geometry primitive : primitives) {
                node.attachChild(primitive);
            }

            node.setName(readMeshName(meshIndex));

            spatial = new Node();
            ((Node) spatial).attachChild(node);

        } else {
            // no mesh, we have a node. Can be a camera node or a regular node.
            Integer camIndex = getAsInteger(nodeData, "camera");
            if (camIndex != null) {
                Camera cam = fetchFromCache("cameras", camIndex, Camera.class);
                CameraNode node = new CameraNode(null, cam);
                node.setControlDir(CameraControl.ControlDirection.SpatialToCamera);
                spatial = node;
            } else {
                Node node = new Node();
                spatial = node;
            }
        }

        Integer skinIndex = getAsInteger(nodeData, "skin");
        if (skinIndex != null) {
            SkinData skinData = fetchFromCache("skins", skinIndex, SkinData.class);
            if (skinData != null) {
                List<Spatial> spatials = skinnedSpatials.get(skinData);
                spatials.add(spatial);
                skinData.meshNodes.add((Node) spatial);
                skinData.used = true;
            }
        }

        spatial.setLocalTransform(readTransforms(nodeData));

        if (spatial.getName() == null) {
            spatial.setName(getAsString(nodeData.getAsJsonObject(), "name"));
        }

        spatial = customContentManager.readExtensionAndExtras("node", nodeData, spatial);

        addToCache("nodes", nodeIndex, spatial, nodes.size());
        return spatial;
    }

    private void readChild(Spatial parent, JsonElement nodeIndex) throws IOException {
        Object loaded = readNode(nodeIndex.getAsInt());
        if (loaded instanceof Spatial) {
            Spatial spatial = ((Spatial) loaded);
            ((Node) parent).attachChild(spatial);
            JsonObject nodeElem = nodes.get(nodeIndex.getAsInt()).getAsJsonObject();
            JsonArray children = nodeElem.getAsJsonArray("children");
            if (children != null) {
                for (JsonElement child : children) {
                    readChild(spatial, child);
                }
            }
        } else if (loaded instanceof JointWrapper) {
            // parent is the Armature Node, we have to apply its transforms to the root bone's animation data
            JointWrapper bw = (JointWrapper) loaded;
            bw.isRoot = true;
            jointParents.put(bw.joint, parent);
        }
    }

    public Transform readTransforms(JsonObject nodeData) {
        Transform transform = new Transform();
        JsonArray matrix = nodeData.getAsJsonArray("matrix");
        if (matrix != null) {
            // transforms are given as a mat4
            float[] tmpArray = new float[16];
            for (int i = 0; i < tmpArray.length; i++) {
                tmpArray[i] = matrix.get(i).getAsFloat();
            }
            // creates a row-major matrix from column-major data
            Matrix4f mat = new Matrix4f(tmpArray);
            transform.fromTransformMatrix(mat);
            return transform;
        }
        // no matrix transforms: no transforms or transforms given as translation/rotation/scale
        JsonArray translation = nodeData.getAsJsonArray("translation");
        if (translation != null) {
            transform.setTranslation(translation.get(0).getAsFloat(), translation.get(1).getAsFloat(),
                    translation.get(2).getAsFloat());
        }
        JsonArray rotation = nodeData.getAsJsonArray("rotation");
        if (rotation != null) {
            transform.setRotation(new Quaternion(rotation.get(0).getAsFloat(), rotation.get(1).getAsFloat(),
                    rotation.get(2).getAsFloat(), rotation.get(3).getAsFloat()));
        }
        JsonArray scale = nodeData.getAsJsonArray("scale");
        if (scale != null) {
            transform.setScale(scale.get(0).getAsFloat(), scale.get(1).getAsFloat(),
                    scale.get(2).getAsFloat());
        }

        return transform;
    }

    public Geometry[] readMeshPrimitives(int meshIndex) throws IOException {
        Geometry[] geomArray = (Geometry[]) fetchFromCache("meshes", meshIndex, Object.class);
        if (geomArray == null) {
            JsonObject meshData = meshes.get(meshIndex).getAsJsonObject();
            JsonArray primitives = meshData.getAsJsonArray("primitives");
            assertNotNull(primitives, "Can't find any primitives in mesh " + meshIndex);
            String name = getAsString(meshData, "name");

            geomArray = new Geometry[primitives.size()];
            int index = 0;
            for (JsonElement primitive : primitives) {
                JsonObject meshObject = primitive.getAsJsonObject();
                Mesh mesh = new Mesh();
                addToCache("mesh", 0, mesh, 1);
                Integer mode = getAsInteger(meshObject, "mode");
                mesh.setMode(getMeshMode(mode));
                Integer indices = getAsInteger(meshObject, "indices");
                if (indices != null) {
                    mesh.setBuffer(
                            readAccessorData(indices, new VertexBufferPopulator(VertexBuffer.Type.Index)));
                }
                JsonObject attributes = meshObject.getAsJsonObject("attributes");
                assertNotNull(attributes, "No attributes defined for mesh " + mesh);

                boolean useVertexColors = false;

                skinBuffers.clear();

                for (Map.Entry<String, JsonElement> entry : attributes.entrySet()) {
                    // special case for joints and weights buffer.
                    // If there are more than 4 bones per vertex, there might be several of them
                    // we need to read them all and to keep only the 4 that have the most weight on the
                    // vertex.
                    String bufferType = entry.getKey();
                    if (bufferType.startsWith("JOINTS")) {
                        SkinBuffers buffs = getSkinBuffers(bufferType);
                        SkinBuffers buffer = readAccessorData(entry.getValue().getAsInt(),
                                new JointArrayPopulator());
                        buffs.joints = buffer.joints;
                        buffs.componentSize = buffer.componentSize;
                    } else if (bufferType.startsWith("WEIGHTS")) {
                        SkinBuffers buffs = getSkinBuffers(bufferType);
                        buffs.weights = readAccessorData(entry.getValue().getAsInt(),
                                new FloatArrayPopulator());
                    } else {
                        VertexBuffer vb = readAccessorData(entry.getValue().getAsInt(),
                                new VertexBufferPopulator(getVertexBufferType(bufferType)));
                        if (vb != null) {
                            mesh.setBuffer(vb);
                        }
                    }
                    // if the color buffer is used, we will need to enable vertex colors on the material
                    if (bufferType.startsWith("COLOR")) {
                        useVertexColors = true;
                    }
                }
                postProcessSkinning(mesh);

                // Read morph target names
                LinkedList<String> targetNames = new LinkedList<>();
                if (meshData.has("extras") && meshData.getAsJsonObject("extras").has("targetNames")) {
                    JsonArray targetNamesJson = meshData.getAsJsonObject("extras")
                            .getAsJsonArray("targetNames");
                    for (JsonElement target : targetNamesJson) {
                        targetNames.add(target.getAsString());
                    }
                }

                // Read morph targets
                JsonArray targets = meshObject.getAsJsonArray("targets");
                if (targets != null) {
                    for (JsonElement target : targets) {
                        MorphTarget morphTarget = new MorphTarget();
                        if (targetNames.size() > 0) {
                            morphTarget.setName(targetNames.pop());
                        }
                        for (Map.Entry<String, JsonElement> entry : target.getAsJsonObject().entrySet()) {
                            String bufferType = entry.getKey();
                            VertexBuffer.Type type = getVertexBufferType(bufferType);
                            VertexBuffer vb = readAccessorData(entry.getValue().getAsInt(),
                                    new VertexBufferPopulator(type));
                            if (vb != null) {
                                morphTarget.setBuffer(type, (FloatBuffer) vb.getData());
                            }
                        }
                        mesh.addMorphTarget(morphTarget);
                    }
                }

                // Read mesh extras
                mesh = customContentManager.readExtensionAndExtras("primitive", meshObject, mesh);
                if (mesh.getBuffer(VertexBuffer.Type.Normal) == null && !isUnlit(meshObject)) {
                    GltfUtils.generateFlatNormals(mesh);
                }
                Geometry geom = new Geometry(null, mesh);
                // Materials can transform the texture coordinates of the mesh, so variants need the original.
                Mesh variantMesh = hasVariants(meshObject) ? GltfUtils.copyTextureCoordinates(mesh) : null;

                Integer materialIndex = getAsInteger(meshObject, "material");
                if (materialIndex == null) {
                    // Create a new default material
                    Material material = defaultMat.clone();
                    material.setBoolean("UseVertexColor", useVertexColors);
                    geom.setMaterial(material);

                } else {
                    Material material = readMaterial(geom, materialIndex, useVertexColors);
                    geom.setMaterial(material);
                    BlendMode blendMode = material.getAdditionalRenderState().getBlendMode();
                    if (blendMode == BlendMode.Alpha || blendMode == BlendMode.AlphaAdditive) {
                        // Alpha blending is enabled for this material. Let's place the geom in the
                        // transparent bucket.
                        geom.setQueueBucket(RenderQueue.Bucket.Transparent);
                    }
                }
                customContentManager.readMaterialVariants(meshObject, geom, variantMesh, useVertexColors);

                geom.setName(name + "_" + index);

                geom.updateModelBound();
                geomArray[index] = geom;
                index++;
            }

            geomArray = customContentManager.readExtensionAndExtras("mesh", meshData, geomArray);

            addToCache("meshes", meshIndex, geomArray, meshes.size());
        }
        // cloning the geoms.
        Geometry[] geoms = new Geometry[geomArray.length];
        for (int i = 0; i < geoms.length; i++) {
            geoms[i] = geomArray[i].clone(false);
        }
        return geoms;
    }

    private static boolean hasVariants(JsonObject primitive) {
        JsonObject extensions = primitive.getAsJsonObject("extensions");
        return extensions != null && extensions.has(MaterialVariantsExtensionLoader.EXTENSION_NAME);
    }

    private boolean isUnlit(JsonObject primitive) {
        Integer materialIndex = getAsInteger(primitive, "material");
        if (materialIndex == null || materials == null || hasVariants(primitive)) {
            // A variant may be lit.
            return false;
        }
        JsonObject extensions = materials.get(materialIndex).getAsJsonObject().getAsJsonObject("extensions");
        return extensions != null && extensions.has(UnlitExtensionLoader.EXTENSION_NAME);
    }

    SkinBuffers getSkinBuffers(String bufferType) {
        int bufIndex = getIndex(bufferType);
        SkinBuffers buffs = skinBuffers.get(bufIndex);
        if (buffs == null) {
            buffs = new SkinBuffers();
            skinBuffers.put(bufIndex, buffs);
        }
        return buffs;
    }

    /**
     * Perform the post-processing on the given mesh that is required for the skinning to work properly, after
     * the mesh information was read from the glTF input.
     * 
     * Many details are unspecified here. But this is what had originally been done after reading the skinning
     * information for a mesh primitive. Now it is also called after any Draco-encoded data was decoded (which
     * may have updated the skinning data with the Draco-decoded data).
     * 
     * @param mesh
     *            The mesh
     */
    void postProcessSkinning(Mesh mesh) {
        GltfUtils.handleSkinningBuffers(mesh, skinBuffers);
        if (mesh.getBuffer(VertexBuffer.Type.BoneIndex) != null) {
            // the mesh has some skinning, let's create needed buffers for HW skinning
            // creating empty buffers for HW skinning
            // the buffers will be set up if ever used.
            // setting usage to cpuOnly so that the buffer is not sent empty to the GPU
            ensureBuffer(mesh, VertexBuffer.Type.HWBoneIndex, VertexBuffer.Usage.CpuOnly);
            ensureBuffer(mesh, VertexBuffer.Type.HWBoneWeight, VertexBuffer.Usage.CpuOnly);
            mesh.generateBindPose();
        }
    }

    /**
     * Ensure that the given mesh has a buffer with the given type.
     * 
     * If it does not yet have a buffer with the given type, then
     * a new buffer with the given type and usage is created and
     * assigned to the mesh.
     * 
     * @param mesh The mesh
     * @param type The type
     * @param usage The usage
     */
    private static void ensureBuffer(Mesh mesh, VertexBuffer.Type type, Usage usage) {
        if (mesh.getBuffer(type) != null) {
            return;
        }
        VertexBuffer vb = new VertexBuffer(type);
        vb.setUsage(usage);
        mesh.setBuffer(vb);
    }

    private <R> R readAccessorData(int accessorIndex, Populator<R> populator) throws IOException {
        assertNotNull(accessors, "No accessor attribute in the gltf file");

        JsonObject accessor = accessors.get(accessorIndex).getAsJsonObject();
        Integer bufferViewIndex = getAsInteger(accessor, "bufferView");
        int byteOffset = getAsInteger(accessor, "byteOffset", 0);
        Integer componentType = getAsInteger(accessor, "componentType");
        assertNotNull(componentType, "No component type defined for accessor " + accessorIndex);
        Integer count = getAsInteger(accessor, "count");
        assertNotNull(count, "No count attribute defined for accessor " + accessorIndex);
        String type = getAsString(accessor, "type");
        assertNotNull(type, "No type attribute defined for accessor " + accessorIndex);

        boolean normalized = getAsBoolean(accessor, "normalized", false);

        // TODO min / max...don't know what to do about them.

        JsonObject sparse = accessor.getAsJsonObject("sparse");
        if (sparse != null) {
            // From here on, the accessor reads from a tightly packed copy that has the sparse values applied.
            ByteBuffer elements = readSparseElements(sparse, bufferViewIndex, byteOffset, count,
                    getNumberOfComponents(type), getVertexBufferFormat(componentType));
            bufferViewIndex = addGeneratedBufferView(elements);
            byteOffset = 0;
        }

        R data = populator.populate(bufferViewIndex, componentType, type, count, byteOffset, normalized);
        data = customContentManager.readExtensionAndExtras("accessor", accessor, data);
        return data;
    }

    Vector3f[] readVectors(int accessorIndex) throws IOException {
        return readAccessorData(accessorIndex, vector3fArrayPopulator);
    }

    Quaternion[] readRotations(int accessorIndex) throws IOException {
        return readAccessorData(accessorIndex, quaternionArrayPopulator);
    }

    public Object readBuffer(Integer bufferViewIndex, int byteOffset, int count, Object store,
            int numComponents, VertexBuffer.Format format) throws IOException {
        BufferViewData bufferView = readBufferView(bufferViewIndex);

        if (store == null) {
            store = BufferUtils.createByteBuffer(bufferView.byteLength);
        }

        if (count == -1) {
            count = bufferView.byteLength;
        }

        populateBuffer(store, bufferView.data, count, byteOffset + bufferView.byteOffset, bufferView.byteStride,
                numComponents, format);

        return store;
    }

    public Buffer viewBuffer(Integer bufferViewIndex, int byteOffset, int count, int numComponents,
            VertexBuffer.Format originalFormat, VertexBuffer.Format targetFormat) throws IOException {
        BufferViewData bufferView = readBufferView(bufferViewIndex);

        if (count == -1) {
            count = bufferView.byteLength;
        }

        return GltfUtils.getBufferView(bufferView.data, byteOffset + bufferView.byteOffset, count,
                bufferView.byteStride, numComponents, originalFormat, targetFormat);

    }

    /**
     * Resolves a buffer view to the data it refers to, decompressing it if necessary.
     *
     * @param index the index of a buffer view from the glTF JSON, or one that was returned by
     *     {@link #addGeneratedBufferView(ByteBuffer)}
     * @return the data and layout of the buffer view
     */
    private BufferViewData readBufferView(int index) throws IOException {
        int jsonCount = bufferViews == null ? 0 : bufferViews.size();
        if (index >= jsonCount && index < jsonCount + generatedBufferViews.size()) {
            return generatedBufferViews.get(index - jsonCount);
        }

        JsonObject bufferView = getBufferView(index);
        int byteStride = getAsInteger(bufferView, "byteStride", 0);

        BufferViewData decoded = fetchFromCache("decodedBufferViews", index, BufferViewData.class);
        if (decoded == null) {
            ByteBuffer data = customContentManager.readCompressedBufferView(bufferView);
            if (data != null) {
                data = customContentManager.readExtensionAndExtras("bufferView", bufferView, data);
                decoded = new BufferViewData(data, 0, data.limit(), byteStride);
                addToCache("decodedBufferViews", index, decoded, jsonCount);
            }
        }
        if (decoded != null) {
            return decoded;
        }

        Integer bufferIndex = getAsInteger(bufferView, "buffer");
        assertNotNull(bufferIndex, "No buffer defined for bufferView " + index);
        int byteOffset = getAsInteger(bufferView, "byteOffset", 0);
        Integer byteLength = getAsInteger(bufferView, "byteLength");
        assertNotNull(byteLength, "No byte length defined for bufferView " + index);

        // target defines ELEMENT_ARRAY_BUFFER or ARRAY_BUFFER,
        // but we already know that since we know we load the index buffer or any other...
        // Not sure it's useful for us, but I guess it's useful when you map data directly to the GPU.
        // int target = getAsInteger(bufferView, "target", 0);

        ByteBuffer data = readData(bufferIndex);
        data = customContentManager.readExtensionAndExtras("bufferView", bufferView, data);

        if (!(data instanceof ByteBuffer)) {
            throw new IOException("Buffer data is not a NIO Buffer");
        }
        return new BufferViewData(data, byteOffset, byteLength, byteStride);
    }

    /**
     * Makes data that was produced while loading available as a tightly packed buffer view.
     *
     * @param data the content of the buffer view
     * @return an index that can be used like the index of a buffer view from the glTF JSON
     */
    private int addGeneratedBufferView(ByteBuffer data) {
        generatedBufferViews.add(new BufferViewData(data, 0, data.limit(), 0));
        int jsonCount = bufferViews == null ? 0 : bufferViews.size();
        return jsonCount + generatedBufferViews.size() - 1;
    }

    /**
     * Reads the elements of a sparse accessor.
     *
     * @param sparse the "sparse" object of the accessor
     * @param baseBufferView the buffer view with the initial elements, or null to start with zeros
     * @param baseOffset the byte offset of the accessor in the base buffer view
     * @param count the number of elements of the accessor
     * @param numComponents the number of components per element
     * @param format the format of the components
     * @return the tightly packed elements
     */
    private ByteBuffer readSparseElements(JsonObject sparse, Integer baseBufferView, int baseOffset, int count,
            int numComponents, VertexBuffer.Format format) throws IOException {
        int elementSize = numComponents * format.getComponentSize();
        ByteBuffer elements = BufferUtils.createByteBuffer(count * elementSize);
        elements.order(ByteOrder.LITTLE_ENDIAN);
        if (baseBufferView != null) {
            copyElements(readBufferView(baseBufferView), baseOffset, count, elementSize, elements, null);
        }

        int sparseCount = getAsInt(sparse, "sparse accessor", "count");
        JsonObject indices = sparse.getAsJsonObject("indices");
        JsonObject values = sparse.getAsJsonObject("values");
        assertNotNull(indices, "No indices defined for sparse accessor");
        assertNotNull(values, "No values defined for sparse accessor");

        int indicesView = getAsInt(indices, "sparse accessor indices", "bufferView");
        int indicesOffset = getAsInteger(indices, "byteOffset", 0);
        VertexBuffer.Format indexFormat = getVertexBufferFormat(
                getAsInt(indices, "sparse accessor indices", "componentType"));
        IndexBuffer targets = IndexBuffer.wrapIndexBuffer(
                viewBuffer(indicesView, indicesOffset, sparseCount, 1, indexFormat, indexFormat));
        for (int i = 0; i < sparseCount; i++) {
            validateIndex("sparse accessor element", targets.get(i), count);
        }

        int valuesView = getAsInt(values, "sparse accessor values", "bufferView");
        int valuesOffset = getAsInteger(values, "byteOffset", 0);
        copyElements(readBufferView(valuesView), valuesOffset, sparseCount, elementSize, elements, targets);
        return elements;
    }

    private static void copyElements(BufferViewData source, int sourceOffset, int count, int elementSize,
            ByteBuffer target, IndexBuffer targetIndices) {
        ByteBuffer data = GltfUtils.asReadableByteBuffer(source.data);
        int start = source.byteOffset + sourceOffset;
        int stride = Math.max(elementSize, source.byteStride);
        for (int i = 0; i < count; i++) {
            int from = start + i * stride;
            int to = (targetIndices == null ? i : targetIndices.get(i)) * elementSize;
            for (int k = 0; k < elementSize; k++) {
                target.put(to + k, data.get(from + k));
            }
        }
    }

    /**
     * Returns the JSON object that represents the buffer view with the specified index in the glTF JSON.
     * 
     * @param index
     *            The buffer view index
     * @return The buffer view as a JSON object
     * @throws AssetLoadException
     *             If the index is negative or not smaller than the number of buffer views in the glTF JSON
     */
    JsonObject getBufferView(int index) {
        assertNotNull(bufferViews, "No buffer views when trying to access buffer view with index " + index);
        validateIndex("bufferView", index, bufferViews.size());
        JsonObject bufferView = bufferViews.get(index).getAsJsonObject();
        return bufferView;
    }

    /**
     * Returns the JSON object that represents the accessor with the specified index in the glTF JSON.
     * 
     * @param index
     *            The accessor index
     * @return The accessor as a JSON object
     * @throws AssetLoadException
     *             If the index is negative or not smaller than the number of accessors in the glTF JSON
     */
    JsonObject getAccessor(int index) {
        assertNotNull(accessors, "No accessors when trying to access accessor with index " + index);
        validateIndex("accessor", index, accessors.size());
        JsonObject accessor = accessors.get(index).getAsJsonObject();
        return accessor;
    }

    /**
     * Ensure that the given index is valid for the specified size, and throw an exception of this is not the
     * case.
     * 
     * @param name
     *            The name of the index
     * @param index
     *            The index
     * @param size
     *            The size
     * @throws AssetLoadException
     *             If the index is negative or not smaller than the size
     */
    private static void validateIndex(String name, int index, int size) {
        if (index < 0 || index >= size) {
            throw new AssetLoadException(
                    "The " + name + " index must be positive and smaller than " + size + ", but is " + index);
        }
    }

    public ByteBuffer readData(int bufferIndex) throws IOException {
        assertNotNull(buffers, "No buffer defined");
        validateIndex("buffer", bufferIndex, buffers.size());

        JsonObject buffer = buffers.get(bufferIndex).getAsJsonObject();
        String uri = getAsString(buffer, "uri");
        Integer bufferLength = getAsInteger(buffer, "byteLength");
        assertNotNull(bufferLength, "No byteLength defined for buffer " + bufferIndex);
        ByteBuffer data = (ByteBuffer) fetchFromCache("buffers", bufferIndex, Object.class);
        if (data != null) {
            return data;
        }
        data = getBytes(bufferIndex, uri, bufferLength);

        data = customContentManager.readExtensionAndExtras("buffer", buffer, data);

        addToCache("buffers", bufferIndex, data, buffers.size());
        return data;
    }

    protected ByteBuffer getBytes(int bufferIndex, String uri, Integer bufferLength) throws IOException {
        ByteBuffer data;
        if (uri != null) {
            if (uri.startsWith("data:")) {
                // base 64 embed data
                data = BufferUtils
                        .createByteBuffer(Base64.getDecoder().decode(uri.substring(uri.indexOf(",") + 1)));
            } else {
                // external file let's load it
                String decoded = decodeUri(uri);
                if (!decoded.endsWith(".bin")) {
                    throw new AssetLoadException(
                            "Cannot load " + decoded + ", a .bin extension is required.");
                }

                BinDataKey key = new BinDataKey(info.getKey().getFolder() + decoded);
                try (InputStream input = (InputStream) info.getManager().loadAsset(key)) {
                    data = BufferUtils.createByteBuffer(bufferLength);
                    GltfUtils.readToByteBuffer(input, data, bufferLength);
                }

            }
        } else {
            // no URI, this should not happen in a gltf file, only in glb files.
            throw new AssetLoadException("Buffer " + bufferIndex + " has no uri");
        }
        return data;
    }

    /**
     * Reads a material for a geometry, and generates tangents for the geometry if the material needs them.
     */
    Material readMaterial(Geometry geom, int materialIndex, boolean usesVertexColors) throws IOException {
        useNormalsFlag = false;
        Material material = readMaterial(materialIndex, usesVertexColors);
        if (useNormalsFlag && geom.getMesh().getBuffer(VertexBuffer.Type.Tangent) == null) {
            // No tangent buffer, but there is a normal map, we have to generate them using
            // MikktSpace
            MikktspaceTangentGenerator.generate(geom);
        }
        return material;
    }

    /**
     * Requests tangents for the mesh whose material is being read.
     */
    void requireTangents() {
        useNormalsFlag = true;
    }

    public Material readMaterial(int materialIndex, boolean usesVertexColors) throws IOException {
        // Fallback to the old material adapter system, if the legacy flag is set.
        if (GltfUtils.isMaterialAdaptersEnabled(info)) {
            return readMaterialUsingMaterialAdapters(materialIndex, usesVertexColors);
        }

        assertNotNull(materials, "There is no material defined yet a mesh references one");
        JsonObject materialJson = materials.get(materialIndex).getAsJsonObject();

        GltfMaterialData gltfMaterialData = readStandardMaterialParameters(materialJson);
        gltfMaterialData.setHasVertexColors(usesVertexColors);
        gltfMaterialData = customContentManager.readExtensionAndExtras("material", materialJson, gltfMaterialData);
        return createMaterial(gltfMaterialData, materialIndex);
    }

    protected GltfMaterialData readStandardMaterialParameters(JsonObject materialJson) throws IOException {
        GltfMaterialData gltfMaterialData = new GltfMaterialData();
        gltfMaterialData.setGltfParam(MATERIAL_NAME_PARAM, getAsString(materialJson, "name"));

        JsonObject pbrMetallicRoughnessJson = materialJson.getAsJsonObject("pbrMetallicRoughness");
        if (pbrMetallicRoughnessJson != null) {
            gltfMaterialData.setGltfParam(BASE_COLOR_PARAM, getAsColor(pbrMetallicRoughnessJson, "baseColorFactor"));
            gltfMaterialData.setGltfParam(BASE_COLOR_TEXTURE_PARAM, readTexture(pbrMetallicRoughnessJson.getAsJsonObject("baseColorTexture"), ColorSpace.sRGB));
            gltfMaterialData.setGltfParam(METALLIC_FACTOR_PARAM, getAsFloat(pbrMetallicRoughnessJson, "metallicFactor"));
            gltfMaterialData.setGltfParam(ROUGHNESS_FACTOR_PARAM, getAsFloat(pbrMetallicRoughnessJson, "roughnessFactor"));
            gltfMaterialData.setGltfParam(METALLIC_ROUGHNESS_TEXTURE_PARAM, readTexture(pbrMetallicRoughnessJson.getAsJsonObject("metallicRoughnessTexture"), ColorSpace.Linear));
        }

        JsonObject normalTextureJson = materialJson.getAsJsonObject("normalTexture");
        if (normalTextureJson != null) {
            gltfMaterialData.setGltfParam(NORMAL_TEXTURE_PARAM, readTexture(normalTextureJson, ColorSpace.Linear));
            gltfMaterialData.setGltfParam(NORMAL_SCALE_PARAM, getAsFloat(normalTextureJson, "scale"));
            useNormalsFlag = true;
        }

        JsonObject occlusionTextureJson = materialJson.getAsJsonObject("occlusionTexture");
        if (occlusionTextureJson != null) {
            gltfMaterialData.setGltfParam(OCCLUSION_TEXTURE_PARAM, readTexture(occlusionTextureJson, ColorSpace.Linear));
            gltfMaterialData.setGltfParam(OCCLUSION_TEXTURE_STRENGTH_PARAM, getAsFloat(occlusionTextureJson, "strength"));
        }

        gltfMaterialData.setGltfParam(EMISSIVE_TEXTURE_PARAM, readTexture(materialJson.getAsJsonObject("emissiveTexture"), ColorSpace.sRGB));
        gltfMaterialData.setGltfParam(EMISSIVE_COLOR_PARAM, getAsColor(materialJson, "emissiveFactor"));

        String alphaMode = getAsString(materialJson, "alphaMode");
        gltfMaterialData.setGltfParam(ALPHA_MODE_PARAM, alphaMode);
        if ("MASK".equals(alphaMode)) {
            gltfMaterialData.setGltfParam(ALPHA_CUTOFF_PARAM, getAsFloat(materialJson, "alphaCutoff"));
        }

        gltfMaterialData.setGltfParam(DOUBLE_SIDED_PARAM, getAsBoolean(materialJson, "doubleSided"));

        return gltfMaterialData;
    }

    protected Material createMaterial(GltfMaterialData gltfMaterialData, int materialIndex) {
        for (GltfMaterialFactory gltfMaterialFactory : materialFactoryList) {
            if (gltfMaterialFactory.accepts(info.getKey(), gltfMaterialData)) {
                return gltfMaterialFactory.createMaterial(info.getManager(), info.getKey(), gltfMaterialData);
            }
        }

        logger.log(Level.WARNING, "Couldn't find any matching GltfMaterialFactory for material " + materialIndex);
        useNormalsFlag = false;
        return defaultMat;
    }

    @Deprecated
    protected Material readMaterialUsingMaterialAdapters(int materialIndex, boolean usesVertexColors) throws IOException {
        assertNotNull(materials, "There is no material defined yet a mesh references one");

        JsonObject matData = materials.get(materialIndex).getAsJsonObject();
        JsonObject pbrMat = matData.getAsJsonObject("pbrMetallicRoughness");

        MaterialAdapter adapter = null;

        if (pbrMat != null) {
            adapter = getAdapterForMaterial(info, "pbrMetallicRoughness");
            if (adapter == null) {
                adapter = defaultMaterialAdapters.get("pbrMetallicRoughness");
            }
            adapter.init(info.getManager());
        }

        adapter = customContentManager.readExtensionAndExtras("material", matData, adapter);

        if (adapter == null) {
            logger.log(Level.WARNING,
                    "Couldn't find any matching material definition for material " + materialIndex);
            adapter = defaultMaterialAdapters.get("pbrMetallicRoughness");
            adapter.init(info.getManager());
            setDefaultParams(adapter.getMaterial());
        }

        Integer metallicRoughnessIndex = null;
        if (pbrMat != null) {
            adapter.setParam("baseColorFactor", getAsColor(pbrMat, "baseColorFactor", ColorRGBA.White));
            adapter.setParam("metallicFactor", getAsFloat(pbrMat, "metallicFactor", 1f));
            adapter.setParam("roughnessFactor", getAsFloat(pbrMat, "roughnessFactor", 1f));
            adapter.setParam("baseColorTexture", readTexture(pbrMat.getAsJsonObject("baseColorTexture")));
            adapter.setParam("metallicRoughnessTexture",
                    readTexture(pbrMat.getAsJsonObject("metallicRoughnessTexture")));
            JsonObject metallicRoughnessJson = pbrMat.getAsJsonObject("metallicRoughnessTexture");
            metallicRoughnessIndex = metallicRoughnessJson != null ? getAsInteger(metallicRoughnessJson,
                    "index") : null;
        }

        adapter.getMaterial().setName(getAsString(matData, "name"));
        adapter.setParam("emissiveFactor", getAsColor(matData, "emissiveFactor", ColorRGBA.Black));
        String alphaMode = getAsString(matData, "alphaMode");
        adapter.setParam("alphaMode", alphaMode);
        if (alphaMode != null && alphaMode.equals("MASK")) {
            adapter.setParam("alphaCutoff", getAsFloat(matData, "alphaCutoff"));
        }
        adapter.setParam("doubleSided", getAsBoolean(matData, "doubleSided"));
        Texture2D normal = readTexture(matData.getAsJsonObject("normalTexture"));
        adapter.setParam("normalTexture", normal);
        if (normal != null) {
            useNormalsFlag = true;

            JsonObject normalTexture = matData.getAsJsonObject("normalTexture");
            Float normalScale = getAsFloat(normalTexture, "scale");
            if (normalScale != null) {
                adapter.setParam("normalScale", normalScale);
            }
        }
        JsonObject occlusionJson = matData.getAsJsonObject("occlusionTexture");
        Integer occlusionIndex = occlusionJson != null ? getAsInteger(occlusionJson, "index") : null;
        if (occlusionIndex != null && occlusionIndex.equals(metallicRoughnessIndex)) {
            adapter.getMaterial().setBoolean("AoPackedInMRMap", true);
        } else {
            adapter.setParam("occlusionTexture", readTexture(matData.getAsJsonObject("occlusionTexture")));
        }

        Float occlusionStrength = occlusionJson != null ? getAsFloat(occlusionJson, "strength") : null;
        if (occlusionStrength != null) {
            adapter.setParam("occlusionStrength", occlusionStrength);
        }

        adapter.setParam("emissiveTexture", readTexture(matData.getAsJsonObject("emissiveTexture")));

        adapter.setParam("usesVertexColors", usesVertexColors);

        return adapter.getMaterial();
    }

    public void readCameras() throws IOException {
        if (cameras == null) {
            return;
        }
        for (int i = 0; i < cameras.size(); i++) {
            // Can't access resolution here... actually it's a shame we can't access settings from anywhere.
            // users will have to call resize on the camera.
            Camera cam = new Camera(1, 1);

            JsonObject camObj = cameras.get(i).getAsJsonObject();
            String type = getAsString(camObj, "type");
            assertNotNull(type, "No type defined for camera");
            JsonObject camData = camObj.getAsJsonObject(type);
            if (type.equals("perspective")) {
                float aspectRatio = getAsFloat(camData, "aspectRatio", 1f);
                Float yfov = getAsFloat(camData, "yfov");
                assertNotNull(yfov, "No yfov for perspective camera");
                Float zNear = getAsFloat(camData, "znear");
                assertNotNull(zNear, "No znear for perspective camera");
                Float zFar = getAsFloat(camData, "zfar", zNear * 1000f);

                cam.setFrustumPerspective(yfov * FastMath.RAD_TO_DEG, aspectRatio, zNear, zFar);
                cam = customContentManager.readExtensionAndExtras("camera.perspective", camData, cam);

            } else {
                Float xmag = getAsFloat(camData, "xmag");
                assertNotNull(xmag, "No xmag for orthographic camera");
                Float ymag = getAsFloat(camData, "ymag");
                assertNotNull(ymag, "No ymag for orthographic camera");
                Float zNear = getAsFloat(camData, "znear");
                assertNotNull(zNear, "No znear for orthographic camera");
                Float zFar = getAsFloat(camData, "zfar", zNear * 1000f);
                assertNotNull(zFar, "No zfar for orthographic camera");

                cam.setParallelProjection(true);
                cam.setFrustum(zNear, zFar, -xmag, xmag, ymag, -ymag);

                cam = customContentManager.readExtensionAndExtras("camera.orthographic", camData, cam);
            }
            cam = customContentManager.readExtensionAndExtras("camera", camObj, cam);
            addToCache("cameras", i, cam, cameras.size());
        }
    }

    /**
     * Reads a texture that contains colors (sRGB) or other data (linear). If the file uses the same image for both,
     * the second use gets a copy, because an image can only have one color space. Colors also get a copy if the format
     * of the image can't store them in sRGB.
     */
    Texture2D readTexture(JsonObject textureInfo, ColorSpace colorSpace) throws IOException {
        Texture2D texture = readTexture(textureInfo);
        if (texture == null || texture.getImage() == null) {
            return texture;
        }
        Image image = texture.getImage();
        boolean convert = colorSpace == ColorSpace.sRGB && !GltfUtils.supportsSrgb(image.getFormat());
        if (!convert) {
            ColorSpace firstColorSpace = imageColorSpaces.putIfAbsent(image, colorSpace);
            if (firstColorSpace == null) {
                image.setColorSpace(colorSpace);
            }
            if (firstColorSpace == null || firstColorSpace == colorSpace) {
                return texture;
            }
        }
        // All copies of an image have the same color space, because the original is used for the other one.
        Texture2D copy = convertedTextures.get(texture);
        if (copy == null) {
            Image imageCopy = convertedImages.get(image);
            if (imageCopy == null) {
                if (convert) {
                    imageCopy = GltfUtils.convertSrgbImage(image);
                } else {
                    imageCopy = image.clone();
                    imageCopy.setColorSpace(colorSpace);
                }
                convertedImages.put(image, imageCopy);
            }
            copy = (Texture2D) texture.clone();
            copy.setImage(imageCopy);
            // Without a key, the copy is saved with the model. Otherwise the original would be loaded instead.
            copy.setName(texture.getName());
            copy.setKey(null);
            convertedTextures.put(texture, copy);
        }
        return copy;
    }

    protected Texture2D getAsTexture2D(JsonObject jsonObject, String textureName) throws IOException {
        return readTexture(jsonObject.getAsJsonObject(textureName));
    }

    public Texture2D readTexture(JsonObject texture) throws IOException {
        return readTexture(texture, false);
    }

    public Texture2D readTexture(JsonObject texture, boolean flip) throws IOException {
        if (texture == null) {
            return null;
        }
        Integer textureIndex = getAsInteger(texture, "index");
        assertNotNull(textureIndex, "Texture has no index");
        assertNotNull(textures, "There are no textures, yet one is referenced by a material");

        Texture2D texture2d = fetchFromCache("textures", textureIndex, Texture2D.class);
        if (texture2d != null) {
            // The extensions belong to this reference to the texture, and may modify the current mesh.
            return customContentManager.readExtensionAndExtras("texture", texture, texture2d);
        }

        JsonObject textureData = textures.get(textureIndex).getAsJsonObject();
        
        Integer sourceIndex = getAsInteger(textureData, "source");

        sourceIndex = this.customContentManager.readExtensionAndExtras("texture_source", textureData, sourceIndex);
        assertNotNull(sourceIndex, "Texture has no source");


        Integer samplerIndex = getAsInteger(textureData, "sampler");
        assertNotNull(sourceIndex, "Texture has no source");

        texture2d = readImage(sourceIndex, flip);

        if (samplerIndex != null) {
            texture2d = readSampler(samplerIndex, texture2d);
        } else {
            texture2d.setWrap(Texture.WrapMode.Repeat);
        }

        addToCache("textures", textureIndex, texture2d, textures.size());

        return customContentManager.readExtensionAndExtras("texture", texture, texture2d);
    }

    public Texture2D readImage(int sourceIndex, boolean flip) throws IOException {
        if (images == null) {
            throw new AssetLoadException("No image defined");
        }

        JsonObject image = images.get(sourceIndex).getAsJsonObject();
        String uri = getAsString(image, "uri");
        Integer bufferView = getAsInteger(image, "bufferView");
        String mimeType = getAsString(image, "mimeType");
        Texture2D result;
        if (uri == null) {
            assertNotNull(bufferView, "Image " + sourceIndex + " should either have an uri or a bufferView");
            assertNotNull(mimeType, "Image " + sourceIndex + " should have a mimeType");
            ByteBuffer data = (ByteBuffer) viewBuffer(bufferView, 0, -1, 1, VertexBuffer.Format.Byte,
                    VertexBuffer.Format.Byte);

            String extension = mimeType.split("/")[1];
            TextureKey key = createTextureKey("image" + sourceIndex + "." + extension, flip);
            try (BufferedInputStream bis = new BufferedInputStream(new BufferInputStream(data))) {
                result = (Texture2D) info.getManager().loadAssetFromStream(key, bis);
            }
        } else if (uri.startsWith("data:")) {
            // base64 encoded image
            String[] uriInfo = uri.split(",");
            ByteBuffer data = BufferUtils.createByteBuffer(Base64.getDecoder().decode(uriInfo[1]));
            String headerInfo = uriInfo[0].split(";")[0];
            String extension = headerInfo.split("/")[1];
            TextureKey key = createTextureKey("image" + sourceIndex + "." + extension, flip);
            try (BufferedInputStream bis = new BufferedInputStream(new BufferInputStream(data))) {
                result = (Texture2D) info.getManager().loadAssetFromStream(key, bis);
            }
        } else {
            // external file image
            String decoded = decodeUri(uri);
            TextureKey key = createTextureKey(info.getKey().getFolder() + decoded, flip);
            key.setStreamed(info.getKey() instanceof GltfModelKey
                    && ((GltfModelKey) info.getKey()).isStreamTextures());
            Texture tex = info.getManager().loadTexture(key);
            result = (Texture2D) tex;
        }
        return result;
    }

    private static TextureKey createTextureKey(String name, boolean flip) {
        TextureKey key = new TextureKey(name, flip);
        // Renderers can't create missing mipmaps for compressed textures, but the loader can.
        key.setGenerateMips("ktx2".equalsIgnoreCase(key.getExtension()));
        return key;
    }

    public void readAnimation(int animationIndex) throws IOException {
        JsonObject animation = animations.get(animationIndex).getAsJsonObject();
        JsonArray channels = animation.getAsJsonArray("channels");
        JsonArray samplers = animation.getAsJsonArray("samplers");
        String name = getAsString(animation, "name");
        assertNotNull(channels, "No channels for animation " + name);
        assertNotNull(samplers, "No samplers for animation " + name);

        // temp data storage of track data
        TrackData[] tracks = new TrackData[nodes.size()];
        boolean hasMorphTrack = false;

        for (JsonElement channel : channels) {
            JsonObject target = channel.getAsJsonObject().getAsJsonObject("target");

            Integer targetNode = getAsInteger(target, "node");
            String targetPath = getAsString(target, "path");
            if (targetNode == null) {
                // no target node for the channel, specs say to ignore the channel.
                continue;
            }
            assertNotNull(targetPath, "No target path for channel");
            //
            // if (targetPath.equals("weights")) {
            // // Morph animation, not implemented in JME, let's warn the user and skip the channel
            // logger.log(Level.WARNING,
            // "Morph animation is not supported by JME yet, skipping animation track");
            // continue;
            // }

            TrackData trackData = tracks[targetNode];
            if (trackData == null) {
                trackData = new TrackData();
                tracks[targetNode] = trackData;
            }

            Integer samplerIndex = getAsInteger(channel.getAsJsonObject(), "sampler");
            assertNotNull(samplerIndex, "No animation sampler provided for channel");
            JsonObject sampler = samplers.get(samplerIndex).getAsJsonObject();
            Integer timeIndex = getAsInteger(sampler, "input");
            assertNotNull(timeIndex, "No input accessor Provided for animation sampler");
            Integer dataIndex = getAsInteger(sampler, "output");
            assertNotNull(dataIndex, "No output accessor Provided for animation sampler");

            String interpolation = getAsString(sampler, "interpolation");
            KeyframeInterpolation mode = KeyframeInterpolation.Linear;
            if ("STEP".equals(interpolation)) {
                mode = KeyframeInterpolation.Step;
            } else if ("CUBICSPLINE".equals(interpolation)) {
                mode = KeyframeInterpolation.CubicSpline;
            } else if (interpolation != null && !interpolation.equals("LINEAR")) {
                logger.log(Level.WARNING, "Unknown animation interpolation {0}, using LINEAR instead", interpolation);
            }
            boolean cubicSpline = mode == KeyframeInterpolation.CubicSpline;

            trackData = customContentManager.readExtensionAndExtras("animation.sampler", sampler, trackData);

            float[] times = fetchFromCache("accessors", timeIndex, float[].class);
            if (times == null) {
                times = readAccessorData(timeIndex, floatArrayPopulator);
                addToCache("accessors", timeIndex, times, accessors.size());
            }

            if (targetPath.equals("translation")) {
                trackData.timeArrays.add(new TrackData.TimeData(times, TrackData.Type.Translation, mode));
                Vector3f[] translations = readAccessorData(dataIndex, vector3fArrayPopulator);
                if (cubicSpline) {
                    trackData.translationInTangents = getCubicSplinePart(translations, 0);
                    trackData.translationOutTangents = getCubicSplinePart(translations, 2);
                    translations = getCubicSplinePart(translations, 1);
                }
                trackData.translations = translations;
            } else if (targetPath.equals("scale")) {
                trackData.timeArrays.add(new TrackData.TimeData(times, TrackData.Type.Scale, mode));
                Vector3f[] scales = readAccessorData(dataIndex, vector3fArrayPopulator);
                if (cubicSpline) {
                    trackData.scaleInTangents = getCubicSplinePart(scales, 0);
                    trackData.scaleOutTangents = getCubicSplinePart(scales, 2);
                    scales = getCubicSplinePart(scales, 1);
                }
                trackData.scales = scales;
            } else if (targetPath.equals("rotation")) {
                trackData.timeArrays.add(new TrackData.TimeData(times, TrackData.Type.Rotation, mode));
                Quaternion[] rotations = readAccessorData(dataIndex, quaternionArrayPopulator);
                if (cubicSpline) {
                    trackData.rotationInTangents = getCubicSplinePart(rotations, 0);
                    trackData.rotationOutTangents = getCubicSplinePart(rotations, 2);
                    rotations = getCubicSplinePart(rotations, 1);
                }
                trackData.rotations = rotations;
            } else {
                trackData.timeArrays.add(new TrackData.TimeData(times, TrackData.Type.Morph, mode));
                float[] weights = readAccessorData(dataIndex, floatArrayPopulator);
                if (cubicSpline) {
                    trackData.weightInTangents = getCubicSplinePart(weights, times.length, 0);
                    trackData.weightOutTangents = getCubicSplinePart(weights, times.length, 2);
                    weights = getCubicSplinePart(weights, times.length, 1);
                }
                trackData.weights = weights;
                hasMorphTrack = true;
            }
            tracks[targetNode] = customContentManager.readExtensionAndExtras("channel", channel, trackData);
        }

        if (name == null) {
            name = "anim_" + animationIndex;
        }

        List<Spatial> spatials = new ArrayList<>();
        AnimClip anim = new AnimClip(name);
        List<AnimTrack> aTracks = new ArrayList<>();
        int skinIndex = -1;

        List<Joint> usedJoints = new ArrayList<>();
        for (int i = 0; i < tracks.length; i++) {
            TrackData trackData = tracks[i];
            if (trackData == null || trackData.timeArrays.isEmpty()) {
                continue;
            }
            trackData.update();
            Object node = fetchFromCache("nodes", i, Object.class);
            if (node instanceof Spatial) {
                Spatial s = (Spatial) node;
                spatials.add(s);
                if (trackData.rotations != null || trackData.translations != null
                        || trackData.scales != null) {
                    aTracks.add(toTransformTrack(trackData, s));
                }
                if (trackData.weights != null) {
                    if (s instanceof Node) {
                        s.depthFirstTraversal((Spatial spatial) -> {
                            if (spatial instanceof Geometry) {
                                aTracks.add(toMorphTrack(trackData, spatial));
                            }
                        });
                    } else if (s instanceof Geometry) {
                        aTracks.add(toMorphTrack(trackData, s));
                    }
                }
            } else if (node instanceof JointWrapper) {
                JointWrapper jw = (JointWrapper) node;
                usedJoints.add(jw.joint);

                if (skinIndex == -1) {
                    skinIndex = jw.skinIndex;
                } else {
                    // Check if all joints affected by this animation are from the same skin,
                    // the track will be skipped.
                    if (skinIndex != jw.skinIndex) {
                        logger.log(Level.WARNING, "Animation " + animationIndex + " (" + name
                                + ") applies to joints that are not from the same skin: skin " + skinIndex
                                + ", joint " + jw.joint.getName() + " from skin " + jw.skinIndex);
                        continue;
                    }
                }

                aTracks.add(toTransformTrack(trackData, jw.joint));
            }
        }

        if (skinIndex == -1 && spatials.size() > 1) {
            // Nodes below joints are not part of the scene yet. They will be below the spatial of their skin.
            skinIndex = findSkinOfAttachedSpatials(spatials);
        }

        // Check each bone to see if its local pose is different from its bind pose.
        // If it is, we ensure that the bone has an animation track,
        // else the JME way of applying anim transforms will apply the bind pose to those bones,
        // instead of the local pose that is supposed to be the default
        if (skinIndex != -1) {
            SkinData skin = fetchFromCache("skins", skinIndex, SkinData.class);
            for (Joint joint : skin.joints) {
                if (!usedJoints.contains(joint)) {
                    // create a track
                    float[] times = new float[] { 0 };

                    Vector3f[] translations = new Vector3f[] { joint.getLocalTranslation() };
                    Quaternion[] rotations = new Quaternion[] { joint.getLocalRotation() };
                    Vector3f[] scales = new Vector3f[] { joint.getLocalScale() };
                    TransformTrack track = new TransformTrack(joint, times, translations, rotations, scales);
                    aTracks.add(track);
                }
            }
        }

        anim.setTracks(aTracks.toArray(new AnimTrack[aTracks.size()]));
        anim = customContentManager.readExtensionAndExtras("animations", animation, anim);

        if (skinIndex != -1) {
            // we have an armature animation.
            SkinData skin = fetchFromCache("skins", skinIndex, SkinData.class);
            skin.animComposer.addAnimClip(anim);
        }

        if (!spatials.isEmpty()) {
            if (skinIndex != -1) {
                // there are some spatial or morph tracks in this bone animation... or the other way around.
                // Let's add the spatials to the skinnedSpatials.
                SkinData skin = fetchFromCache("skins", skinIndex, SkinData.class);
                List<Spatial> spat = skinnedSpatials.get(skin);
                spat.addAll(spatials);
                // the animControl will be added in the setupControls();
                if (hasMorphTrack && skin.morphControl == null) {
                    skin.morphControl = new MorphControl();
                }
            } else {
                // Spatial animation
                Spatial spatial = null;
                if (spatials.size() == 1) {
                    spatial = spatials.get(0);
                } else {
                    spatial = findCommonAncestor(spatials);
                }

                AnimComposer composer = spatial.getControl(AnimComposer.class);
                if (composer == null) {
                    composer = new AnimComposer();
                    spatial.addControl(composer);
                }
                composer.addAnimClip(anim);
                if (hasMorphTrack && spatial.getControl(MorphControl.class) == null) {
                    spatial.addControl(new MorphControl());
                }
            }
        }
    }

    /**
     * @return the index of a skin that has one of the spatials below its joints, or -1 if there is none
     */
    private int findSkinOfAttachedSpatials(List<Spatial> spatials) {
        Set<Spatial> roots = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Spatial spatial : spatials) {
            Spatial root = spatial;
            while (root.getParent() != null) {
                root = root.getParent();
            }
            roots.add(root);
        }
        for (int i = 0; i < nodes.size(); i++) {
            JointWrapper wrapper = fetchFromCache("nodes", i, JointWrapper.class);
            if (wrapper != null && !Collections.disjoint(roots, wrapper.attachedSpatials)) {
                return wrapper.skinIndex;
            }
        }
        return -1;
    }

    public Texture2D readSampler(int samplerIndex, Texture2D texture) throws IOException {
        if (samplers == null) {
            throw new AssetLoadException("No samplers defined");
        }
        JsonObject sampler = samplers.get(samplerIndex).getAsJsonObject();
        Texture.MagFilter magFilter = getMagFilter(getAsInteger(sampler, "magFilter"));
        Texture.MinFilter minFilter = getMinFilter(getAsInteger(sampler, "minFilter"));
        Texture.WrapMode wrapS = getWrapMode(getAsInteger(sampler, "wrapS"));
        Texture.WrapMode wrapT = getWrapMode(getAsInteger(sampler, "wrapT"));

        if (magFilter != null) {
            texture.setMagFilter(magFilter);
        }
        if (minFilter != null) {
            texture.setMinFilter(minFilter);
        }
        texture.setWrap(Texture.WrapAxis.S, wrapS);
        texture.setWrap(Texture.WrapAxis.T, wrapT);

        texture = customContentManager.readExtensionAndExtras("texture.sampler", sampler, texture);

        return texture;
    }

    public void readSkins() throws IOException {
        if (skins == null) {
            // no skins, no bone animation.
            return;
        }
        List<JsonArray> allJoints = new ArrayList<>();
        for (int index = 0; index < skins.size(); index++) {
            JsonObject skin = skins.get(index).getAsJsonObject();

            // Note that the "skeleton" index is intentionally ignored.
            // It's not mandatory and exporters tend to mix up how it should be used
            // because the specs are not clear.
            // Anyway we have other means to detect both armature structures and root bones.

            JsonArray jsonJoints = skin.getAsJsonArray("joints");
            assertNotNull(jsonJoints, "No joints defined for skin");
            int idx = allJoints.indexOf(jsonJoints);
            if (idx >= 0) {
                // skin already exists let's just set it in the cache
                SkinData sd = fetchFromCache("skins", idx, SkinData.class);
                addToCache("skins", index, sd, nodes.size());
                continue;
            } else {
                allJoints.add(jsonJoints);
            }

            // These inverse bind matrices, once inverted again,
            // will give us the real bind pose of the bones (in model space),
            // since the skeleton is not guaranteed to be exported in bind pose.
            Integer matricesIndex = getAsInteger(skin, "inverseBindMatrices");
            Matrix4f[] inverseBindMatrices = null;
            if (matricesIndex != null) {
                inverseBindMatrices = readAccessorData(matricesIndex, matrix4fArrayPopulator);
            } else {
                inverseBindMatrices = new Matrix4f[jsonJoints.size()];
                for (int i = 0; i < inverseBindMatrices.length; i++) {
                    inverseBindMatrices[i] = new Matrix4f();
                }
            }

            Joint[] joints = new Joint[jsonJoints.size()];
            for (int i = 0; i < jsonJoints.size(); i++) {
                int boneIndex = jsonJoints.get(i).getAsInt();
                Matrix4f inverseModelBindMatrix = inverseBindMatrices[i];
                joints[i] = readNodeAsBone(boneIndex, i, index, inverseModelBindMatrix);
            }

            for (int i = 0; i < jsonJoints.size(); i++) {
                findChildren(jsonJoints.get(i).getAsInt());
            }

            Armature armature = new Armature(joints);
            armature = customContentManager.readExtensionAndExtras("skin", skin, armature);
            SkinData skinData = new SkinData();
            skinData.joints = joints;
            skinData.skinningControl = new SkinningControl(armature);
            skinData.animComposer = new AnimComposer();
            addToCache("skins", index, skinData, nodes.size());
            skinnedSpatials.put(skinData, new ArrayList<Spatial>());

            armature.update();
            armature.saveInitialPose();
        }
    }

    public Joint readNodeAsBone(int nodeIndex, int jointIndex, int skinIndex, Matrix4f inverseModelBindMatrix)
            throws IOException {
        JointWrapper jointWrapper = fetchFromCache("nodes", nodeIndex, JointWrapper.class);
        if (jointWrapper != null) {
            return jointWrapper.joint;
        }
        JsonObject nodeData = nodes.get(nodeIndex).getAsJsonObject();
        String name = getAsString(nodeData, "name");
        if (name == null) {
            name = "Joint_" + nodeIndex;
        }
        Joint joint = new Joint(name);
        Transform boneTransforms = null;
        boneTransforms = readTransforms(nodeData);
        joint.setLocalTransform(boneTransforms);
        joint.setInverseModelBindMatrix(inverseModelBindMatrix);

        addToCache("nodes", nodeIndex, new JointWrapper(joint, jointIndex, skinIndex), nodes.size());

        return joint;
    }

    private void findChildren(int nodeIndex) throws IOException {
        JointWrapper jw = fetchFromCache("nodes", nodeIndex, JointWrapper.class);
        if (jw == null) {
            logger.log(Level.WARNING, "No JointWrapper found for nodeIndex={0}.", nodeIndex);
            return;
        }

        JsonObject nodeData = nodes.get(nodeIndex).getAsJsonObject();
        JsonArray children = nodeData.getAsJsonArray("children");

        if (children != null) {
            for (JsonElement child : children) {
                int childIndex = child.getAsInt();
                if (jw.children.contains(childIndex)) {
                    // bone already has the child in its children
                    continue;
                }
                JointWrapper cjw = fetchFromCache("nodes", childIndex, JointWrapper.class);
                if (cjw != null) {
                    jw.joint.addChild(cjw.joint);
                    jw.children.add(childIndex);
                } else {
                    // The child might be a Node
                    // Creating a dummy node to read the subgraph
                    Node n = new Node();
                    readChild(n, child);
                    Spatial s = n.getChild(0);
                    // removing the spatial from the dummy node,
                    // it will be attached to the attachment node of the bone
                    s.removeFromParent();
                    jw.attachedSpatials.add(s);
                }
            }
        }
    }

    private void setupControls() {
        for (SkinData skinData : skinnedSpatials.keySet()) {
            List<Spatial> spatials = skinnedSpatials.get(skinData);
            if (spatials.isEmpty()) {
                continue;
            }
            // Nodes that are attached to a joint are not part of the scene yet. They will be below this skin.
            List<Spatial> attached = new ArrayList<>();
            for (Spatial candidate : spatials) {
                if (candidate == rootNode || candidate.hasAncestor(rootNode)) {
                    attached.add(candidate);
                }
            }
            Spatial spatial = attached.isEmpty() ? null : findCommonAncestor(attached);
            if (spatial == null) {
                spatial = rootNode;
            }
            alignSkin(skinData, (Node) spatial);
            // if (spatial != skinData.parent) {
            // skinData.rootBoneTransformOffset = spatial.getWorldTransform().invert();
            // if (skinData.parent != null) {
            // skinData.rootBoneTransformOffset.combineWithParent(skinData.parent.getWorldTransform());
            // }
            // }
            if (skinData.animComposer != null && skinData.animComposer.getSpatial() == null) {
                spatial.addControl(skinData.animComposer);
            }
            if (containsOtherSkin(skinData, (Node) spatial)) {
                // A SkinningControl applies to all skinned meshes below its spatial, so this one has to be added
                // to the meshes themselves. They have the same world transform as the spatial.
                SkinningControl control = skinData.skinningControl;
                for (Node meshNode : skinData.meshNodes) {
                    meshNode.getChild(0).addControl(control);
                    control = new SkinningControl(control.getArmature());
                }
            } else {
                spatial.addControl(skinData.skinningControl);
            }
            if (skinData.morphControl != null) {
                spatial.addControl(skinData.morphControl);
            }
        }

        for (int i = 0; nodes != null && i < nodes.size(); i++) {
            JointWrapper bw = fetchFromCache("nodes", i, JointWrapper.class);
            if (bw == null || bw.attachedSpatials.isEmpty()) {
                continue;
            }
            String jointName = bw.joint.getName();
            SkinData skinData = fetchFromCache("skins", bw.skinIndex, SkinData.class);
            SkinningControl skinControl = skinData.skinningControl;
            if (skinControl.getSpatial() == null) {
                logger.log(Level.WARNING,
                        "No skinned Spatial for joint \"{0}\" -- will skin the model's root node!",
                        jointName);
                rootNode.addControl(skinControl);
            }
            Node attachmentNode = skinControl.getAttachmentsNode(jointName);
            for (Spatial attachedSpatial : bw.attachedSpatials) {
                attachmentNode.attachChild(attachedSpatial);
            }
        }
    }

    private boolean containsOtherSkin(SkinData skinData, Node spatial) {
        for (SkinData other : skinnedSpatials.keySet()) {
            if (other != skinData) {
                for (Node meshNode : other.meshNodes) {
                    if (meshNode == spatial || meshNode.hasAncestor(spatial)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * A skinned mesh is placed only by its joints, and not by the node that contains it. In the engine, the
     * transforms of the joints start at the spatial of the SkinningControl, and the mesh is placed like any other.
     * This makes up for the transforms of the nodes in between.
     *
     * @param skinData the skin
     * @param spatial the spatial that will get the SkinningControl
     */
    private void alignSkin(SkinData skinData, Node spatial) {
        Transform toSpatial = spatial.getWorldTransform().invert();
        for (Node meshNode : skinData.meshNodes) {
            if (meshNode != spatial && meshNode.hasAncestor(spatial) && meshNode.getQuantity() > 0) {
                Transform offset = spatial.getWorldTransform().clone();
                offset.combineWithParent(meshNode.getWorldTransform().invert());
                if (!isIdentity(offset)) {
                    // The loader puts the geometries of the mesh into a node of their own.
                    meshNode.getChild(0).setLocalTransform(offset);
                }
            }
        }

        Armature armature = skinData.skinningControl.getArmature();
        // Additional joints that never move take the place of the nodes above the skeleton. They are the last ones,
        // so the indices of the other joints stay the same.
        Map<Spatial, Joint> bases = new LinkedHashMap<>();
        for (Joint root : armature.getRoots()) {
            Spatial parent = jointParents.get(root);
            if (parent == null || parent == spatial || !parent.hasAncestor(rootNode)) {
                continue;
            }
            Joint base = bases.get(parent);
            if (base == null) {
                Transform offset = parent.getWorldTransform().clone();
                offset.combineWithParent(toSpatial);
                if (isIdentity(offset)) {
                    continue;
                }
                base = new Joint(parent.getName() != null ? parent.getName() : "SkeletonBase");
                base.setLocalTransform(offset);
                base.setInverseModelBindMatrix(new Matrix4f());
                bases.put(parent, base);
            }
            base.addChild(root);
        }
        if (bases.isEmpty()) {
            return;
        }
        List<Joint> joints = new ArrayList<>(armature.getJointList());
        joints.addAll(bases.values());
        Armature aligned = new Armature(joints.toArray(new Joint[0]));
        aligned.update();
        aligned.saveInitialPose();
        skinData.skinningControl = new SkinningControl(aligned);

        for (AnimClip clip : skinData.animComposer.getAnimClips()) {
            List<AnimTrack> tracks = new ArrayList<>(Arrays.asList(clip.getTracks()));
            for (Joint base : bases.values()) {
                tracks.add(new TransformTrack(base, new float[] {0},
                        new Vector3f[] {base.getLocalTranslation()}, new Quaternion[] {base.getLocalRotation()},
                        new Vector3f[] {base.getLocalScale()}));
            }
            clip.setTracks(tracks.toArray(new AnimTrack[0]));
        }
    }

    private static boolean isIdentity(Transform transform) {
        return transform.getTranslation().isSimilar(Vector3f.ZERO, 1e-5f)
                && Math.abs(transform.getRotation().dot(Quaternion.IDENTITY)) > 1 - 1e-7f
                && transform.getScale().isSimilar(Vector3f.UNIT_XYZ, 1e-5f);
    }

    private String readMeshName(int meshIndex) {
        JsonObject meshData = meshes.get(meshIndex).getAsJsonObject();
        return getAsString(meshData, "name");
    }

    private MorphTrack toMorphTrack(TrackData data, Spatial spatial) {
        Geometry g = (Geometry) spatial;
        int nbMorph = g.getMesh().getMorphTargets().length;
        MorphTrack track = new MorphTrack(g, data.times, data.weights, nbMorph);
        KeyframeInterpolation interpolation = data.getInterpolation(TrackData.Type.Morph);
        if (interpolation == KeyframeInterpolation.CubicSpline) {
            track.setSpline(data.weightInTangents, data.weightOutTangents);
        } else {
            track.setInterpolation(interpolation);
        }
        return track;
    }

    private TransformTrack toTransformTrack(TrackData data, HasLocalTransform target) {
        TransformTrack track = new TransformTrack(target, data.times, data.translations, data.rotations,
                data.scales);

        KeyframeInterpolation interpolation = data.getInterpolation(TrackData.Type.Translation);
        if (interpolation == KeyframeInterpolation.CubicSpline) {
            track.setTranslationSpline(data.translationInTangents, data.translationOutTangents);
        } else {
            track.setTranslationInterpolation(interpolation);
        }
        interpolation = data.getInterpolation(TrackData.Type.Rotation);
        if (interpolation == KeyframeInterpolation.CubicSpline) {
            track.setRotationSpline(data.rotationInTangents, data.rotationOutTangents);
        } else {
            track.setRotationInterpolation(interpolation);
        }
        interpolation = data.getInterpolation(TrackData.Type.Scale);
        if (interpolation == KeyframeInterpolation.CubicSpline) {
            track.setScaleSpline(data.scaleInTangents, data.scaleOutTangents);
        } else {
            track.setScaleInterpolation(interpolation);
        }
        return track;
    }

    /**
     * Extracts one part of the in-tangent, value, out-tangent triplets in the
     * output of a cubic spline animation sampler.
     *
     * @param part 0 for the in-tangents, 1 for the values, 2 for the out-tangents
     */
    private <T> T[] getCubicSplinePart(T[] data, int part) {
        if (data == null) {
            throw new AssetLoadException("No output data defined for cubic spline animation sampler");
        }
        if (data.length % 3 != 0) {
            throw new AssetLoadException("Cubic spline animation sampler output does not contain tangent/value triplets");
        }
        T[] values = Arrays.copyOf(data, data.length / 3);
        for (int i = 0; i < values.length; i++) {
            values[i] = data[i * 3 + part];
        }
        return values;
    }

    private float[] getCubicSplinePart(float[] data, int timesLength, int part) {
        if (data == null) {
            throw new AssetLoadException("No output data defined for cubic spline animation sampler");
        }
        if (timesLength <= 0 || data.length % timesLength != 0 || (data.length / timesLength) % 3 != 0) {
            throw new AssetLoadException("Cubic spline animation sampler output does not match input times");
        }
        int valuesPerTime = data.length / timesLength / 3;
        float[] values = new float[timesLength * valuesPerTime];
        for (int i = 0; i < timesLength; i++) {
            System.arraycopy(data, (i * 3 + part) * valuesPerTime, values, i * valuesPerTime, valuesPerTime);
        }
        return values;
    }

    public <T> T fetchFromCache(String name, int index, Class<T> type) {
        Object[] data = dataCache.get(name);
        if (data == null) {
            return null;
        }
        try {
            T ret = type.cast(data[index]);
            return ret;
        } catch (ClassCastException e) {
            return null;
        }
    }

    public void addToCache(String name, int index, Object object, int maxLength) {
        Object[] data = dataCache.get(name);
        if (data == null) {
            data = new Object[maxLength];
            dataCache.put(name, data);
        }
        data[index] = object;
    }

    public AssetInfo getInfo() {
        return info;
    }

    public JsonObject getDocRoot() {
        return docRoot;
    }

    public Node getRootNode() {
        return rootNode;
    }

    private String decodeUri(String uri) {
        try {
            return URLDecoder.decode(uri, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return uri; // This would mean that UTF-8 is unsupported on the platform.
        }
    }

    public static class WeightData {
        float value;
        short index;
        int componentSize;

        public WeightData(float value, short index, int componentSize) {
            this.value = value;
            this.index = index;
            this.componentSize = componentSize;
        }
    }

    private class JointWrapper {
        Joint joint;
        int jointIndex;
        int skinIndex;
        boolean isRoot = false;
        List<Spatial> attachedSpatials = new ArrayList<>();
        List<Integer> children = new ArrayList<>();

        public JointWrapper(Joint joint, int jointIndex, int skinIndex) {
            this.joint = joint;
            this.jointIndex = jointIndex;
            this.skinIndex = skinIndex;
        }
    }

    private class SkinData {
        SkinningControl skinningControl;
        MorphControl morphControl;
        AnimComposer animComposer;
        Spatial spatial;
        Transform rootBoneTransformOffset;
        Joint[] joints;
        // The nodes whose meshes use this skin
        final List<Node> meshNodes = new ArrayList<>();
        boolean used = false;
    }

    /**
     * The data and layout of a buffer view.
     */
    private static class BufferViewData {
        final ByteBuffer data;
        final int byteOffset;
        final int byteLength;
        final int byteStride;

        BufferViewData(ByteBuffer data, int byteOffset, int byteLength, int byteStride) {
            this.data = data;
            this.byteOffset = byteOffset;
            this.byteLength = byteLength;
            this.byteStride = byteStride;
        }
    }

    static class SkinBuffers {
        short[] joints;
        float[] weights;
        int componentSize;

        SkinBuffers(short[] joints, int componentSize) {
            this.joints = joints;
            this.componentSize = componentSize;
        }

        SkinBuffers() {
        }
    }

    private interface Populator<T> {
        T populate(Integer bufferViewIndex, int componentType, String type, int count, int byteOffset,
                boolean normalized) throws IOException;
    }

    private class VertexBufferPopulator implements Populator<VertexBuffer> {
        VertexBuffer.Type bufferType;

        public VertexBufferPopulator(VertexBuffer.Type bufferType) {
            this.bufferType = bufferType;
        }

        @Override
        public VertexBuffer populate(Integer bufferViewIndex, int componentType, String type, int count,
                int byteOffset, boolean normalized) throws IOException {
            if (bufferType == null) {
                logger.log(Level.WARNING,
                        "could not assign data to any VertexBuffer type for buffer view {0}",
                        bufferViewIndex);
                return null;
            }

            VertexBuffer vb = new VertexBuffer(bufferType);
            VertexBuffer.Format format = getVertexBufferFormat(componentType);
            VertexBuffer.Format originalFormat = format;
            // Vertex attributes can be packed into integers. The engine expects them as floats,
            // so they are unpacked, either to [-1, 1] ("normalized") or to the value of the integer.
            boolean unpack = bufferType != VertexBuffer.Type.Index && format != VertexBuffer.Format.Float;
            if (unpack) {
                format = VertexBuffer.Format.Float;
            }
            int numComponents = getNumberOfComponents(type);

            int bufferSize = numComponents * count;
            Buffer buff;
            if (bufferViewIndex == null) {
                buff = VertexBuffer.createBuffer(format, numComponents, count);
                // no referenced buffer, specs says to pad the buffer with zeros.
                padBuffer(buff, bufferSize);
            } else if (unpack && !normalized) {
                buff = GltfUtils.toFloatBuffer(viewBuffer(bufferViewIndex, byteOffset, count, numComponents,
                        originalFormat, originalFormat), originalFormat);
            } else {
                buff = (Buffer) viewBuffer(bufferViewIndex, byteOffset, count, numComponents, originalFormat,
                        format);
            }

            if (bufferType == VertexBuffer.Type.Index) {
                numComponents = 3;
            }
            vb.setupData(VertexBuffer.Usage.Dynamic, numComponents, format, buff);

            return vb;
        }
    }

    private class FloatArrayPopulator implements Populator<float[]> {

        @Override
        public float[] populate(Integer bufferViewIndex, int componentType, String type, int count,
                int byteOffset, boolean normalized) throws IOException {
            int numComponents = getNumberOfComponents(type);
            int dataSize = numComponents * count;
            float[] data = new float[dataSize];

            if (bufferViewIndex == null) {
                // no referenced buffer, specs say to pad the data with zeros.
                padBuffer(data, dataSize);
            } else {
                readBuffer(bufferViewIndex, byteOffset, count, data, numComponents,
                        getVertexBufferFormat(componentType));
            }

            return data;
        }
    }
    //
    // private class FloatGridPopulator implements Populator<float[]> {
    //
    // @Override
    // public float[][] populate(Integer bufferViewIndex, int componentType, String type, int count,
    // int byteOffset, boolean normalized) throws IOException {
    //
    // int numComponents = getNumberOfComponents(type);
    // int dataSize = numComponents * count;
    // float[] data = new float[dataSize];
    //
    // if (bufferViewIndex == null) {
    // // no referenced buffer, specs say to pad the data with zeros.
    // padBuffer(data, dataSize);
    // } else {
    // readBuffer(bufferViewIndex, byteOffset, count, data, numComponents,
    // getVertexBufferFormat(componentType));
    // }
    //
    // return data;
    // }
    //
    // }

    private class Vector3fArrayPopulator implements Populator<Vector3f[]> {

        @Override
        public Vector3f[] populate(Integer bufferViewIndex, int componentType, String type, int count,
                int byteOffset, boolean normalized) throws IOException {
            int numComponents = getNumberOfComponents(type);
            Vector3f[] data = new Vector3f[count];

            if (bufferViewIndex == null) {
                // no referenced buffer, specs say to pad the data with zeros.
                padBuffer(data, count);
            } else {
                readBuffer(bufferViewIndex, byteOffset, count, data, numComponents,
                        getVertexBufferFormat(componentType));
            }
            return data;
        }
    }

    private class QuaternionArrayPopulator implements Populator<Quaternion[]> {

        @Override
        public Quaternion[] populate(Integer bufferViewIndex, int componentType, String type, int count,
                int byteOffset, boolean normalized) throws IOException {
            int numComponents = getNumberOfComponents(type);
            Quaternion[] data = new Quaternion[count];

            if (bufferViewIndex == null) {
                // no referenced buffer, specs say to pad the data with zeros.
                padBuffer(data, count);
            } else {
                readBuffer(bufferViewIndex, byteOffset, count, data, numComponents,
                        getVertexBufferFormat(componentType));
            }

            return data;
        }
    }

    private class Matrix4fArrayPopulator implements Populator<Matrix4f[]> {

        @Override
        public Matrix4f[] populate(Integer bufferViewIndex, int componentType, String type, int count,
                int byteOffset, boolean normalized) throws IOException {
            int numComponents = getNumberOfComponents(type);
            Matrix4f[] data = new Matrix4f[count];

            if (bufferViewIndex == null) {
                // no referenced buffer, specs says to pad the data with zeros.
                padBuffer(data, count);
            } else {
                readBuffer(bufferViewIndex, byteOffset, count, data, numComponents,
                        getVertexBufferFormat(componentType));
            }

            return data;
        }
    }

    private class JointArrayPopulator implements Populator<SkinBuffers> {

        @Override
        public SkinBuffers populate(Integer bufferViewIndex, int componentType, String type, int count,
                int byteOffset, boolean normalized) throws IOException {
            int numComponents = getNumberOfComponents(type);

            // can be bytes or shorts.
            VertexBuffer.Format format = VertexBuffer.Format.UnsignedByte;
            if (componentType == 5123) {
                format = VertexBuffer.Format.UnsignedShort;
            }

            int dataSize = numComponents * count;
            short[] data = new short[dataSize];

            if (bufferViewIndex == null) {
                // no referenced buffer, specs say to pad the data with zeros.
                padBuffer(data, dataSize);
            } else {
                readBuffer(bufferViewIndex, byteOffset, count, data, numComponents, format);
            }

            return new SkinBuffers(data, format.getComponentSize());
        }
    }

    public static void registerExtension(String name, Class<? extends ExtensionLoader> ext) {
        CustomContentManager.defaultExtensionLoaders.put(name, ext);
    }

    public static void unregisterExtension(String name) {
        CustomContentManager.defaultExtensionLoaders.remove(name);
    }

    /**
     * Sets the default extras loader used when no loader is specified in the GltfModelKey.
     * 
     * @param loader
     *            the default extras loader.
     */
    public static void registerDefaultExtrasLoader(Class<? extends ExtrasLoader> loader) {
        CustomContentManager.defaultExtraLoaderClass = loader;
    }

    /**
     * Unregisters the default extras loader.
     */
    public static void unregisterDefaultExtrasLoader() {
        CustomContentManager.defaultExtraLoaderClass = UserDataLoader.class;
    }

    /**
     * Registers a new material factory and places it before all existing factories.<br/>
     * The ordering of these factories defines their priority. When a new material needs to be created,
     * the loader searches for the first material factory that accepts the given material data.
     *
     * @param materialFactory The {@link GltfMaterialFactory} to register.
     */
    public static void registerMaterialFactoryFirst(GltfMaterialFactory materialFactory) {
        unregisterMaterialFactory(materialFactory.getClass());
        materialFactoryList.add(0, materialFactory);
    }

    /**
     * Registers a new material factory and places it behind all existing factories.<br/>
     * The ordering of these factories defines their priority. When a new material needs to be created,
     * the loader searches for the first material factory that accepts the given material data.
     *
     * @param materialFactory The {@link GltfMaterialFactory} to register.
     */
    public static void registerMaterialFactoryLast(GltfMaterialFactory materialFactory) {
        unregisterMaterialFactory(materialFactory.getClass());
        materialFactoryList.add(materialFactory);
    }

    /**
     * Unregisters a material factory by its class.
     *
     * @param materialFactoryClass The class of the {@link GltfMaterialFactory} to unregister.
     */
    public static void unregisterMaterialFactory(Class<? extends GltfMaterialFactory> materialFactoryClass) {
        materialFactoryList.removeIf(materialFactoryClass::isInstance);
    }

    /**
     * Unregisters all material factories.
     */
    public static void unregisterAllMaterialFactories() {
        materialFactoryList.clear();
    }
}
