package org.jmonkeyengine.games.shared.monkey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.Control;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class CastTest {
    private final AssetManager assets = new DesktopAssetManager(
            DesktopAssetManager.class.getResource("/com/jme3/asset/Desktop.cfg"));

    private static <T extends Control> T control(Spatial model, Class<T> type) {
        List<T> found = new ArrayList<>();
        model.depthFirstTraversal(s -> {
            if (s.getControl(type) != null) {
                found.add(s.getControl(type));
            }
        });
        assertEquals(1, found.size(), type.getSimpleName());
        return found.get(0);
    }

    private static List<String> joints(Spatial model) {
        return control(model, SkinningControl.class).getArmature().getJointList().stream().map(Joint::getName)
                .collect(Collectors.toList());
    }

    private static Set<String> clips(Spatial model) {
        return new TreeSet<>(control(model, AnimComposer.class).getAnimClipsNames());
    }

    /** Where a joint is, in the space of the model, at a fraction of a clip. */
    private static Vector3f at(Spatial model, String clip, float fraction, String joint) {
        AnimComposer composer = control(model, AnimComposer.class);
        AnimClip c = composer.getAnimClip(clip);
        ((BlendableAction) composer.action(clip)).setTransitionLength(0);
        composer.setCurrentAction(clip);
        composer.setTime(AnimComposer.DEFAULT_LAYER, c.getLength() * fraction);
        model.updateLogicalState(0);
        Armature armature = control(model, SkinningControl.class).getArmature();
        armature.update();
        return armature.getJoint(joint).getModelTransform().getTranslation().clone();
    }

    /** Only the Baron has these: he is on the ground in the finale of the platformer. */
    private static final Set<String> FINALE = Set.of("Cane_Idle", "Cane_Walk", "Laugh", "TipHat", "JumpIn", "PopOut", "Kick", "Dizzy", "Beaten", "Sulk");

    @Test
    void everybodyHasJaimesJointsAndClips() {
        Spatial jaime = Cast.load(assets).get("Jaime").loadModel(assets);
        assertEquals(9, Cast.load(assets).size());
        Set<String> shared = clips(jaime);
        shared.removeIf(c -> c.contains("Ability_"));
        assertEquals(40, shared.size());
        for (Cast.Member m : Cast.load(assets).values()) {
            Spatial model = m.loadModel(assets);
            assertEquals(joints(jaime), joints(model), m.getName());
            Set<String> clips = clips(model);
            clips.removeIf(c -> c.contains("Ability_"));
            if (m.getName().equals("BaronMandrill")) {
                assertTrue(clips.containsAll(FINALE), m.getName() + clips);
                clips.removeAll(FINALE);
            }
            assertEquals(shared, clips, m.getName());
            assertTrue(m.getHeight() > .5f && m.getHeight() < 2, m.getName());
        }
    }

    @Test
    void jaimeCanBorrowEveryAbility() {
        Set<String> jaime = clips(Cast.load(assets).get("Jaime").loadModel(assets));
        for (Cast.Member m : Cast.load(assets).values()) {
            Set<String> own = clips(m.loadModel(assets));
            assertTrue(own.stream().anyMatch(c -> c.startsWith("Kart_Ability_")), m.getName());
            own.removeIf(c -> !c.startsWith("Ability_"));
            assertFalse(own.isEmpty(), m.getName());
            assertTrue(jaime.containsAll(own), m.getName());
        }
    }

    /** Creatures load, have the clips that games count on, stand on the ground, and glow only while they are told to. */
    @Test
    void creaturesAreReadyToUse() {
        Map<String, Cast.Member> creatures = Cast.loadCreatures(assets);
        assertFalse(creatures.isEmpty());
        for (Cast.Member m : creatures.values()) {
            Spatial model = m.loadModel(assets);
            Set<String> needed = Villagers.NAMES.contains(m.getName()) ? Set.of("Idle", "Walk", "Wave", "Cheer", "Sleep") : Set.of("Idle", "Hurt", "Beaten");
            assertTrue(clips(model).containsAll(needed), m.getName() + clips(model));
            float low = 9;
            float high = 0;
            for (Geometry g : geometries(model)) {
                BoundingBox box = new BoundingBox();
                box.computeFromPoints(g.getMesh().getFloatBuffer(VertexBuffer.Type.Position));
                low = Math.min(low, box.getCenter().y - box.getYExtent());
                high = Math.max(high, box.getCenter().y + box.getYExtent());
            }
            assertEquals(0, low, .03f, m.getName());
            assertEquals(m.getHeight(), high, .01f, m.getName());
        }
        Node pinch = (Node) creatures.get("BigPinch").loadModel(assets);
        for (String shell : List.of("Shell0", "Shell1", "Shell2")) {
            assertEquals("Shell", pinch.getChild(shell).getParent().getName());
        }
        assertNotNull(control(pinch, SkinningControl.class).getAttachmentsNode("ClawR"));
        Spatial imp = creatures.get("EmberImp").loadModel(assets);
        Material skin = geometries(imp).get(0).getMaterial();
        ColorRGBA hot = ((ColorRGBA) skin.getParamValue("Emissive")).clone();
        Glow glow = new Glow(imp);
        glow.set(0);
        assertEquals(0, ((ColorRGBA) skin.getParamValue("Emissive")).r);
        glow.set(1);
        assertEquals(hot, skin.getParamValue("Emissive"));
    }

    /** A villager is one geometry, shares it with others like it, and wears what was asked for. */
    @Test
    void villagersMakeACrowd() {
        Villagers villagers = new Villagers(assets);
        for (String name : Villagers.NAMES) {
            Set<String> pictures = new TreeSet<>();
            for (Villagers.Dress dress : Villagers.Dress.values()) {
                Spatial one = villagers.create(name, dress);
                Spatial two = villagers.create(name, dress);
                assertEquals(1, geometries(one).size(), name);
                Geometry a = geometries(one).get(0);
                Geometry b = geometries(two).get(0);
                assertSame(a.getMesh(), b.getMesh(), name);
                assertSame(a.getMaterial(), b.getMaterial(), name);
                assertNotSame(control(one, AnimComposer.class), control(two, AnimComposer.class), name);
                assertTrue(one.getTriangleCount() < 7500, name + one.getTriangleCount());
                pictures.add(a.getMaterial().getTextureParam("BaseColorMap").getTextureValue().getKey().getName());
            }
            assertEquals(3, pictures.size(), name);
            assertTrue(villagers.getBakedClips(name).getClipNames().contains("Cheer"), name);
            assertTrue(Cast.loadCreatures(assets).get(name).getWalkSpeed() > .1f, name);
        }
    }

    @Test
    void propsFitTheirPlaces() {
        for (Prop p : Prop.load(assets).values()) {
            Spatial alone = p.loadModel(assets);
            assertTrue(alone.getTriangleCount() > 0, p.getName());
            for (Cast.Member m : Cast.load(assets).values()) {
                for (String place : p.getPlaces(m.getName())) {
                    Spatial model = m.loadModel(assets);
                    int before = geometries(model).size();
                    long hidden = hidden(model);
                    Spatial prop = p.attach(assets, model, m.getName(), place);
                    assertTrue(geometries(model).size() > before, p.getName());
                    assertEquals(0, hidden(prop), p.getName());
                    p.detach(prop, model);
                    assertEquals(before, geometries(model).size(), p.getName());
                    assertEquals(hidden, hidden(model), p.getName());
                }
            }
        }
        // what they wear is a part of its own, see "apart" in build.gradle
        Map.of("TopHat", "BaronMandrill", "Sack", "Bandit").forEach((name, owner) -> {
            Prop prop = Prop.load(assets).get(name);
            Spatial model = Cast.load(assets).get(owner).loadModel(assets);
            prop.attach(assets, model, owner, prop.getPlaces(owner).iterator().next());
            assertTrue(hidden(model) >= 2, name);
        });
    }

    private static long hidden(Spatial model) {
        return geometries(model).stream().filter(g -> g.getCullHint() == Spatial.CullHint.Always).count();
    }

    @Test
    void theVineRunsThroughTheHands() {
        for (Cast.Member m : Cast.load(assets).values()) {
            Spatial model = m.loadModel(assets);
            for (float t = 0; t < 1; t += .1f) {
                Vector3f left = at(model, "Climb", t, "hand_L");
                Vector3f right = at(model, "Climb", t, "hand_R");
                float nearest = Math.min(Math.abs(left.x) + Math.abs(left.z - m.getVineDistance()),
                        Math.abs(right.x) + Math.abs(right.z - m.getVineDistance()));
                assertTrue(nearest < .16f, m.getName() + " " + t + " " + left + " " + right);
            }
        }
    }

    @Test
    void everybodyHoldsTheSameSteeringWheel() {
        Spatial jaime = Cast.load(assets).get("Jaime").loadModel(assets);
        for (Cast.Member m : Cast.load(assets).values()) {
            Spatial model = m.loadModel(assets);
            for (String clip : new String[] {"Kart_Idle", "Kart_SteerL", "Kart_SteerR"}) {
                for (String hand : new String[] {"hand_L", "hand_R"}) {
                    Vector3f expected = at(jaime, clip, .99f, hand);
                    Vector3f actual = at(model, clip, .99f, hand).mult(m.getKartScale());
                    assertTrue(expected.distance(actual) < .07f, m.getName() + " " + clip + " " + hand + " " + expected + " " + actual);
                }
            }
        }
    }

    @Test
    void furIsAddedAndRemoved() {
        Spatial model = Cast.load(assets).get("Jaime").loadModel(assets);
        int before = geometries(model).size();
        Fur fur = new Fur(assets, new Camera(100, 100));
        model.addControl(fur);
        List<Geometry> shells = geometries(model).stream().filter(g -> g.getName().endsWith("Shells")).collect(Collectors.toList());
        assertFalse(shells.isEmpty());
        for (Geometry g : shells) {
            assertEquals(24, g.getMesh().getInstanceCount());
            assertNotNull(g.getMaterial().getParam("StrandMap"));
        }
        model.removeControl(fur);
        assertEquals(before, geometries(model).size());
    }

    private static List<Geometry> geometries(Spatial model) {
        List<Geometry> list = new ArrayList<>();
        model.depthFirstTraversal(s -> {
            if (s instanceof Geometry) {
                list.add((Geometry) s);
            }
        });
        return list;
    }
}
