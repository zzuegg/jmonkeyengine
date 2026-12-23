package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;

/** How lava looks. */
final class LavaSurface {

    private static final ColorRGBA HOT = new ColorRGBA(1, .16f, .01f, 1);
    private static final ColorRGBA COLD = new ColorRGBA(.05f, .04f, .045f, 1);

    private LavaSurface() {
    }

    static Geometry create(AssetManager assets, float halfX, float halfZ) {
        Geometry g = new Geometry("Lava", new Quad(halfX * 2, halfZ * 2));
        g.setLocalTranslation(-halfX, 0, halfZ);
        g.rotate(-FastMath.HALF_PI, 0, 0);
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setColor("Color", HOT.clone());
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.Off);
        return g;
    }

    /** @param crust from 0, liquid, to 1, solid */
    static void show(Geometry lava, float crust, float time) {
        lava.getMaterial().setColor("Color", new ColorRGBA().interpolateLocal(HOT, COLD, crust));
    }
}
