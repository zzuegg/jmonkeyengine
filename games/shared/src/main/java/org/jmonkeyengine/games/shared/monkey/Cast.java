package org.jmonkeyengine.games.shared.monkey;

import com.google.gson.Gson;
import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.bounding.BoundingBox;
import com.jme3.math.ColorRGBA;
import com.jme3.scene.Geometry;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The characters that the games share, read from Models/Monkey/cast.json, and the creatures that get in their way, from
 * Models/Creatures/creatures.json. All characters have the same joints and the same clips; Idle and Victory are different
 * for each. Every creature has its own clips, but always Idle, Hurt and Beaten.
 */
public final class Cast {
    private Cast() {
    }

    /**
     * Reads the list of characters.
     *
     * @param assetManager loads the list
     * @return the characters by name, in the order of the list
     */
    public static Map<String, Member> load(AssetManager assetManager) {
        return load(assetManager, "Models/Monkey/cast.json");
    }

    /**
     * Reads the list of creatures.
     *
     * @param assetManager loads the list
     * @return the creatures by name, for example EmberImp
     */
    public static Map<String, Member> loadCreatures(AssetManager assetManager) {
        return load(assetManager, "Models/Creatures/creatures.json");
    }

    private static Map<String, Member> load(AssetManager assetManager, String file) {
        AssetInfo info = assetManager.locateAsset(new AssetKey<>(file));
        if (info == null) {
            throw new AssetNotFoundException(file);
        }
        try (Reader in = new InputStreamReader(info.openStream(), StandardCharsets.UTF_8)) {
            Map<String, Member> members = new LinkedHashMap<>();
            for (Member m : new Gson().fromJson(in, Contents.class).cast) {
                members.put(m.name, m);
            }
            return Collections.unmodifiableMap(members);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final class Contents {
        Member[] cast = {};
    }

    /** One character or creature. */
    public static final class Member {
        private static final float REACH = 1.4f;

        private String name;
        private String title;
        private String model;
        private String color;
        private float height;
        private float radius;
        private float kartScale;
        private float clipSpeed;
        private float vineDistance;
        private float walkSpeed;

        private Member() {
        }

        /**
         * Loads the model. Add a {@link Fur} control to give it fur.
         *
         * @param assetManager loads the model
         * @return a new copy, standing on the origin and facing +Z
         */
        public Spatial loadModel(AssetManager assetManager) {
            Spatial loaded = assetManager.loadModel(model);
            // Culling goes by the pose at rest. A part that an animation moves far away, such as a raised claw, would
            // vanish at the edge of the screen, so every part counts as big as the whole
            // model with its limbs stretched out.
            loaded.updateGeometricState();
            BoundingBox whole = (BoundingBox) loaded.getWorldBound().clone();
            whole.setXExtent(whole.getXExtent() * REACH);
            whole.setYExtent(whole.getYExtent() * REACH);
            whole.setZExtent(whole.getZExtent() * REACH);
            loaded.depthFirstTraversal(new SceneGraphVisitorAdapter() {
                @Override
                public void visit(Geometry g) {
                    g.setModelBound(whole.clone());
                }
            });
            return loaded;
        }

        /**
         * The short name, which is also the name of the folder.
         *
         * @return the name, for example BaronMandrill
         */
        public String getName() {
            return name;
        }

        /**
         * The name to show to the player.
         *
         * @return the name, for example Baron Mandrill
         */
        public String getTitle() {
            return title;
        }

        /**
         * The height with hair and hat.
         *
         * @return metres
         */
        public float getHeight() {
            return height;
        }

        /**
         * A radius for a collision capsule.
         *
         * @return metres
         */
        public float getRadius() {
            return radius;
        }

        /**
         * The scale at which the character fits a kart made for Jaime. At this scale the seat, the wheel and the pedals
         * are in the same place in every clip whose name starts with Kart_.
         *
         * @return a factor for the model's local scale
         */
        public float getKartScale() {
            return kartScale;
        }

        /**
         * How far in front of the character a vine has to be for the hands to close around it in Climb and ClimbIdle.
         *
         * @return metres
         */
        public float getVineDistance() {
            return vineDistance;
        }

        /**
         * How fast to play walking and running, compared to Jaime at the same speed relative to the length of the legs.
         *
         * @return a factor for the speed of the clip
         */
        public float getClipSpeed() {
            return clipSpeed;
        }

        /**
         * The speed at which the feet do not slide in the clip Walk, played at its own speed.
         *
         * @return metres per second, or 0 where nobody measured it
         */
        public float getWalkSpeed() {
            return walkSpeed;
        }

        /**
         * A color that stands for the character in menus and on maps.
         *
         * @return a new color
         */
        public ColorRGBA getColor() {
            int rgb = Integer.parseInt(color.substring(1), 16);
            return new ColorRGBA().setAsSrgb((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1);
        }
    }
}
