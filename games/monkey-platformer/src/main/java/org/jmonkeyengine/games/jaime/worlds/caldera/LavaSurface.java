package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Texture;

/** How lava looks. */
final class LavaSurface {

    private LavaSurface() {
    }

    /** A lake around the origin of its node. */
    static Geometry create(AssetManager assets, float halfX, float halfZ) {
        Geometry g = new Geometry("Lava", new Quad(halfX * 2, halfZ * 2));
        g.setLocalTranslation(-halfX, 0, halfZ);
        g.rotate(-FastMath.HALF_PI, 0, 0);
        g.setMaterial(material(assets));
        g.setShadowMode(ShadowMode.Off);
        return g;
    }

    /** A sheet that hangs down from the origin of its node, across X. */
    static Geometry curtain(AssetManager assets, float halfZ, float fall, float x) {
        Geometry g = new Geometry("Curtain", new Quad(halfZ * 2, fall));
        g.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Y));
        g.setLocalTranslation(x, -fall, halfZ);
        Material m = material(assets);
        m.setBoolean("Falling", true);
        m.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        g.setMaterial(m);
        g.setShadowMode(ShadowMode.Off);
        return g;
    }

    private static Material material(AssetManager assets) {
        Material m = assets.loadMaterial("Materials/Caldera/Lava.j3m");
        Texture noise = m.getTextureParam("Noise").getTextureValue();
        noise.setMinFilter(Texture.MinFilter.Trilinear);
        noise.setAnisotropicFilter(8);
        return m;
    }

    /**
     * @param crust from 0, liquid, to 1, solid
     * @param swell the glow of the heart, from 0 to 1
     */
    static void show(Geometry lava, float crust, float swell) {
        lava.getMaterial().setFloat("Crust", crust);
        lava.getMaterial().setFloat("Heat", .72f + .55f * swell);
    }
}
