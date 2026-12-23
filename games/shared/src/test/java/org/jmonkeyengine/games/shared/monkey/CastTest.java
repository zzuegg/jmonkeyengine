package org.jmonkeyengine.games.shared.monkey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.Control;
import java.util.ArrayList;
import java.util.List;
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

    @Test
    void everybodyHasJaimesJointsAndClips() {
        Spatial jaime = Cast.load(assets).get("Jaime").loadModel(assets);
        assertEquals(9, Cast.load(assets).size());
        assertEquals(38, clips(jaime).size());
        for (Cast.Member m : Cast.load(assets).values()) {
            Spatial model = m.loadModel(assets);
            assertEquals(joints(jaime), joints(model), m.getName());
            assertEquals(clips(jaime), clips(model), m.getName());
            assertTrue(m.getHeight() > .5f && m.getHeight() < 2, m.getName());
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
        assertTrue(shells.size() >= 3);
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
