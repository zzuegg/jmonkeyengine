package org.jmonkeyengine.games.shared.monkey;

import com.google.gson.Gson;
import com.jme3.anim.SkinningControl;
import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Things that the characters hold or wear for their special abilities, and gadgets that stand in the world, read from
 * Models/Monkey/props.json.
 *
 * <pre>
 * Spatial wings = Prop.load(assetManager).get("LeafWings").attach(assetManager, model, "Jaime", "worn");
 * </pre>
 *
 * Props that move by themselves have an AnimComposer whose clips are named like the end of the ability's clip, such as
 * Flap for Ability_LanternWings_Flap.
 */
public final class Prop {
    private String name;
    private String model;
    private List<String> hides = Collections.emptyList();
    private Map<String, Map<String, Place>> places = Collections.emptyMap();

    private Prop() {
    }

    private static final class Contents {
        Prop[] props = {};
    }

    private static final class Place {
        String joint;
        float[] position;
        float[] rotation;
        float scale;
    }

    /**
     * Reads the list of props.
     *
     * @param assetManager loads the list
     * @return the props by name
     */
    public static Map<String, Prop> load(AssetManager assetManager) {
        AssetInfo info = assetManager.locateAsset(new AssetKey<>("Models/Monkey/props.json"));
        if (info == null) {
            throw new AssetNotFoundException("Models/Monkey/props.json");
        }
        try (Reader in = new InputStreamReader(info.openStream(), StandardCharsets.UTF_8)) {
            Map<String, Prop> props = new LinkedHashMap<>();
            for (Prop p : new Gson().fromJson(in, Contents.class).props) {
                props.put(p.name, p);
            }
            return Collections.unmodifiableMap(props);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The name, which is also the name of the model's file.
     *
     * @return the name, for example LeafWings
     */
    public String getName() {
        return name;
    }

    /**
     * Where the prop can go on a character.
     *
     * @param character a name from {@link Cast}
     * @return names of places, such as worn, held or up; empty if the prop is not made for this character
     */
    public Set<String> getPlaces(String character) {
        return Collections.unmodifiableSet(places.getOrDefault(character, Collections.emptyMap()).keySet());
    }

    /**
     * Loads the model for a use of your own.
     *
     * @param assetManager loads the model
     * @return a new copy
     */
    public Spatial loadModel(AssetManager assetManager) {
        return assetManager.loadModel(model);
    }

    /**
     * Loads the prop and gives it to a character. Parts of the character that it takes the place of, such as the
     * Baron's own hat, are hidden until {@link #detach}.
     *
     * @param assetManager loads the model
     * @param character the model of the character
     * @param characterName the character's name from {@link Cast}
     * @param place one of {@link #getPlaces}
     * @return the prop, which follows the character's skeleton
     */
    public Spatial attach(AssetManager assetManager, Spatial character, String characterName, String place) {
        for (String part : hides) {
            show(character, part, false);
        }
        Spatial prop = loadModel(assetManager);
        move(prop, character, characterName, place);
        return prop;
    }

    /**
     * Moves an attached prop to another place, for example a mask from the face up to the forehead.
     *
     * @param prop what {@link #attach} returned
     * @param character the model of the character
     * @param characterName the character's name from {@link Cast}
     * @param place one of {@link #getPlaces}
     */
    public void move(Spatial prop, Spatial character, String characterName, String place) {
        Place p = places.getOrDefault(characterName, Collections.emptyMap()).get(place);
        if (p == null) {
            throw new IllegalArgumentException(name + " has no place " + place + " on " + characterName);
        }
        joint(character, p.joint).attachChild(prop);
        prop.setLocalTranslation(new Vector3f(p.position[0], p.position[1], p.position[2]));
        prop.setLocalRotation(new Quaternion(p.rotation[0], p.rotation[1], p.rotation[2], p.rotation[3]));
        prop.setLocalScale(p.scale);
    }

    /**
     * Takes the prop away and shows the parts again that it had hidden.
     *
     * @param prop what {@link #attach} returned
     * @param character the model of the character
     */
    public void detach(Spatial prop, Spatial character) {
        prop.removeFromParent();
        for (String part : hides) {
            show(character, part, true);
        }
    }

    private static Node joint(Spatial character, String joint) {
        SkinningControl[] skin = new SkinningControl[1];
        character.depthFirstTraversal(s -> {
            if (s.getControl(SkinningControl.class) != null) {
                skin[0] = s.getControl(SkinningControl.class);
            }
        });
        if (skin[0] == null) {
            throw new IllegalArgumentException(character + " has no skeleton");
        }
        return skin[0].getAttachmentsNode(joint);
    }

    private static void show(Spatial character, String part, boolean shown) {
        character.depthFirstTraversal(s -> {
            if (part.equals(s.getName())) {
                s.setCullHint(shown ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
            }
        });
    }
}
