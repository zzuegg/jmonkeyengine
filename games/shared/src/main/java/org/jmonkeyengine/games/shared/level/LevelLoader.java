package org.jmonkeyengine.games.shared.level;

import com.jme3.asset.AssetManager;
import com.jme3.light.PointLight;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamTexture;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.plugins.gltf.GltfModelKey;
import com.jme3.scene.plugins.gltf.UserDataLoader;
import com.jme3.texture.Texture;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jmonkeyengine.games.shared.world.InstanceCulling;

/**
 * Loads a level made by the art scripts through the asset manager.
 *
 * <p>On top of the plain glTF model it does three things:
 * <ul>
 * <li>A material called {@code Nature/Rock} becomes {@code Materials/Nature/Rock.j3m}.</li>
 * <li>A node with the extra {@code "asset"} gets that model attached. Models that stand still are drawn with
 * hardware instancing, grouped by area so that culling still works.</li>
 * <li>Extras become user data, and nodes with a {@code "kind"} are collected as markers. The kind {@code "light"}
 * also gets a point light.</li>
 * </ul>
 */
public class LevelLoader {

    /** User data that names the role of a gameplay node. */
    public static final String KIND = "kind";
    /** User data that names a model to attach. */
    public static final String ASSET = "asset";
    /** User data that is false on everything a character passes through. */
    public static final String COLLIDE = "collide";
    /** User data that is false on models that throw no shadow. */
    public static final String SHADOW = "shadow";
    /** User data that is true on models that move, which are kept out of instancing. */
    public static final String MOVES = "moves";

    /** User data that is true on models that have a light version for the distance. */
    public static final String FAR = "far";

    private static final int ANISOTROPY = 8;

    private final AssetManager assetManager;
    private final Map<String, Material> materials = new HashMap<>();
    private float areaSize = 40f;
    private boolean farModels;

    /**
     * Creates a loader.
     *
     * @param assetManager the asset manager to load everything with
     */
    public LevelLoader(AssetManager assetManager) {
        this.assetManager = assetManager;
    }

    /**
     * Sets the size of the squares that instanced models are grouped by.
     *
     * @param areaSize the edge length in world units
     */
    public void setAreaSize(float areaSize) {
        this.areaSize = areaSize;
    }

    /**
     * Also loads the light version of every model that has one, which is the file whose name ends with {@code _Far}.
     * The extra {@code "far"} of the model tells that there is one.
     * The level then needs {@link InstanceCulling}, which {@code DaylightState} sets up, or both versions are drawn.
     *
     * @param farModels true to load the light versions
     */
    public void setFarModels(boolean farModels) {
        this.farModels = farModels;
    }

    /**
     * Loads a single model, such as a palm, with its materials.
     *
     * @param name the asset name
     * @return a new instance of the model
     */
    public Node loadModel(String name) {
        GltfModelKey key = new GltfModelKey(name);
        key.setExtrasLoader(EXTRAS);
        Node model = (Node) assetManager.loadModel(key);
        applyMaterials(model, false);
        return model;
    }

    /**
     * Loads a level.
     *
     * @param name the asset name of the glTF file
     * @return the level, not yet attached to a scene
     */
    public Level load(String name) {
        Node scene = loadModel(name);
        Map<String, Node> areas = new HashMap<>();
        List<Node> markers = new ArrayList<>();
        List<Geometry> colliders = new ArrayList<>();
        List<Node> nodes = new ArrayList<>();
        scene.breadthFirstTraversal(spatial -> {
            if (spatial instanceof Node) {
                nodes.add((Node) spatial);
            } else if (collides(spatial)) {
                colliders.add((Geometry) spatial);
            }
        });
        for (Node node : nodes) {
            if (node.getUserData(KIND) != null) {
                markers.add(node);
                if ("light".equals(node.getUserData(KIND))) {
                    ColorRGBA color = new ColorRGBA(Level.number(node, "r", 1), Level.number(node, "g", 1),
                            Level.number(node, "b", 1), 1);
                    scene.addLight(new PointLight(node.getWorldTranslation(), color, Level.number(node, "radius", 10)));
                }
            }
            String asset = node.getUserData(ASSET);
            if (asset != null) {
                Node model = loadModel(asset);
                boolean both = farModels && !Boolean.TRUE.equals(node.getUserData(MOVES)) && hasFarModel(model);
                attach(node, model, both ? InstanceCulling.NEAR : 0, scene, areas, colliders);
                if (both) {
                    attach(node, loadModel(asset.replace(".gltf", "_Far.gltf")), InstanceCulling.FAR, scene, areas, colliders);
                }
            } else if (Boolean.FALSE.equals(node.getUserData(SHADOW))) {
                node.setShadowMode(ShadowMode.Receive);
            }
        }
        for (Node area : areas.values()) {
            InstancedNode instanced = (InstancedNode) area;
            instanced.instance();
            // The geometries that draw all instances have no place of their own, so nothing can bump into them.
            for (Spatial child : instanced.getChildren()) {
                if (child instanceof InstancedGeometry) {
                    child.setUserData(COLLIDE, false);
                    // All of them have the same mesh, so they are all near or all far models.
                    Integer detail = firstInstance((InstancedGeometry) child).getUserData(InstanceCulling.DETAIL);
                    child.setUserData(InstanceCulling.DETAIL, detail);
                }
            }
        }
        scene.setShadowMode(ShadowMode.CastAndReceive);
        return new Level(scene, markers, colliders);
    }

    private static boolean hasFarModel(Node model) {
        boolean[] found = new boolean[1];
        model.depthFirstTraversal(s -> found[0] |= Boolean.TRUE.equals(s.getUserData(FAR)));
        return found[0];
    }

    private static Geometry firstInstance(InstancedGeometry instanced) {
        for (Geometry geometry : instanced.getGeometries()) {
            if (geometry != null) {
                return geometry;
            }
        }
        return instanced;
    }

    private void attach(Node place, Node model, int detail, Node scene, Map<String, Node> areas,
            List<Geometry> colliders) {
        if (Boolean.TRUE.equals(place.getUserData(MOVES))) {
            place.attachChild(model);
            return;
        }
        boolean solid = !Boolean.FALSE.equals(place.getUserData(COLLIDE)) && detail != InstanceCulling.FAR;
        boolean shadow = !Boolean.FALSE.equals(place.getUserData(SHADOW));
        Vector3f at = place.getWorldTranslation();
        String area = Math.round(at.x / areaSize) + "," + Math.round(at.z / areaSize) + (shadow ? "" : ",flat");
        Node target = areas.computeIfAbsent(area, k -> {
            InstancedNode node = new InstancedNode("props " + k);
            node.setShadowMode(shadow ? ShadowMode.CastAndReceive : ShadowMode.Receive);
            scene.attachChild(node);
            return node;
        });
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                if (solid && collides(spatial)) {
                    colliders.add((Geometry) spatial);
                }
                if (detail != 0) {
                    spatial.setUserData(InstanceCulling.DETAIL, detail);
                }
            }
        });
        if (!solid) {
            model.setUserData(COLLIDE, false);
        }
        applyMaterials(model, true);
        model.setLocalTransform(place.getWorldTransform());
        target.attachChild(model);
    }

    private static boolean collides(Spatial spatial) {
        for (Spatial s = spatial; s != null; s = s.getParent()) {
            if (Boolean.FALSE.equals(s.getUserData(COLLIDE))) {
                return false;
            }
        }
        return true;
    }

    private void applyMaterials(Spatial model, boolean instanced) {
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry) {
                Geometry geometry = (Geometry) spatial;
                Material material = material(geometry.getMaterial().getName(), instanced);
                if (material != null) {
                    geometry.setMaterial(material);
                    boolean blended = material.getAdditionalRenderState().getBlendMode() != RenderState.BlendMode.Off;
                    geometry.setQueueBucket(blended ? RenderQueue.Bucket.Transparent : RenderQueue.Bucket.Opaque);
                    if (blended || material.getMaterialDef().getName().equals("Cascade")) {
                        geometry.setShadowMode(ShadowMode.Off);
                    }
                }
            }
        });
    }

    /**
     * Returns the shared material with the given short name.
     *
     * @param name the name, such as {@code Nature/Rock}
     * @param instanced true for the variant that hardware instancing needs
     * @return the material, or null if the name is not a path
     */
    public Material material(String name, boolean instanced) {
        if (name == null || name.indexOf('/') < 0) {
            return null;
        }
        return materials.computeIfAbsent(name + (instanced ? "#instanced" : ""), k -> {
            Material material = assetManager.loadMaterial("Materials/" + name + ".j3m");
            material.setName(name);
            for (MatParam param : material.getParams()) {
                if (param instanceof MatParamTexture) {
                    Texture texture = ((MatParamTexture) param).getTextureValue();
                    texture.setMinFilter(Texture.MinFilter.Trilinear);
                    texture.setAnisotropicFilter(ANISOTROPY);
                }
            }
            if (instanced) {
                material.setBoolean("UseInstancing", true);
            }
            return material;
        });
    }

    // One instance, because it is part of the asset key and so decides about cache hits.
    private static final UserDataLoader EXTRAS = new UserDataLoader();
}
