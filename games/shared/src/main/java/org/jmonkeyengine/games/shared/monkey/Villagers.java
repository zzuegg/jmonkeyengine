package org.jmonkeyengine.games.shared.monkey;

import com.jme3.anim.crowd.BakedClips;
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.scene.Geometry;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.texture.Texture;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The people of the harbor, the fair and the city. All of them have the clips Idle, Walk, Wave, Cheer and Sleep, and each
 * is a single geometry, so in a {@link CrowdNode} everybody of one shape and dress is drawn at once:
 *
 * <pre>
 * Villagers villagers = new Villagers(assetManager);
 * Spatial skipper = villagers.create("VillagerSkipper", Villagers.Dress.HARBOR);
 * crowd.addCharacter(skipper);
 * crowd.setBakedClips(skipper, villagers.getBakedClips("VillagerSkipper"));   // when there are hundreds
 * skipper.getControl(AnimComposer.class).setCurrentAction("Wave");
 * </pre>
 *
 * <p>The beats of Wave and Cheer are half a second long. {@link Cast.Member#getWalkSpeed()} tells how fast to move them.
 */
public final class Villagers {
    /** The names of the shapes, as in {@link Cast#loadCreatures(AssetManager)}. */
    public static final List<String> NAMES = List.of("VillagerSkipper", "VillagerLamplighter", "VillagerGranny", "VillagerKid");

    /** Sets of colors. */
    public enum Dress {
        /** Oilskin yellow and navy. */
        HARBOR,
        /** Pink, teal and purple. */
        FAIR,
        /** Slate, ochre and olive. */
        CITY
    }

    private final AssetManager assetManager;
    private final Map<String, Cast.Member> creatures;
    private final Map<String, Spatial> models = new HashMap<>();
    private final Map<String, BakedClips> baked = new HashMap<>();

    /**
     * Keeps one model of each shape and dress that was asked for.
     *
     * @param assetManager loads the models
     */
    public Villagers(AssetManager assetManager) {
        this.assetManager = assetManager;
        creatures = Cast.loadCreatures(assetManager);
    }

    /**
     * Creates a villager that shares its mesh and material with all others of the same shape and dress.
     *
     * @param name one of {@link #NAMES}
     * @param dress the colors
     * @return a new villager, standing on the origin and facing +Z
     */
    public Spatial create(String name, Dress dress) {
        return CrowdNode.cloneCharacter(models.computeIfAbsent(name + dress, k -> load(name, dress)));
    }

    /**
     * All clips of a shape in the form that a {@link CrowdNode} plays without work for the CPU. The dress makes no difference.
     *
     * @param name one of {@link #NAMES}
     * @return the clips, always the same instance for a name
     */
    public BakedClips getBakedClips(String name) {
        return baked.computeIfAbsent(name, k -> BakedClips.bake(member(name).loadModel(assetManager), 30));
    }

    private Cast.Member member(String name) {
        if (!NAMES.contains(name)) {
            throw new IllegalArgumentException(name + " is not one of " + NAMES);
        }
        return creatures.get(name);
    }

    private Spatial load(String name, Dress dress) {
        Spatial model = member(name).loadModel(assetManager);
        model.depthFirstTraversal(new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry g) {
                Material material = g.getMaterial().clone();
                Texture old = material.getTextureParam("BaseColorMap").getTextureValue();
                TextureKey was = (TextureKey) old.getKey();
                TextureKey key = new TextureKey(was.getFolder() + "villagers_" + dress.name().toLowerCase(Locale.ROOT) + ".png", was.isFlipY());
                key.setGenerateMips(was.isGenerateMips());
                Texture texture = assetManager.loadTexture(key);
                texture.setMinFilter(old.getMinFilter());
                texture.setMagFilter(old.getMagFilter());
                texture.setWrap(Texture.WrapMode.Repeat);
                texture.getImage().setColorSpace(old.getImage().getColorSpace());
                material.setTexture("BaseColorMap", texture);
                g.setMaterial(material);
            }
        });
        return model;
    }
}
