package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.CenterQuad;
import org.jmonkeyengine.games.jaime.Effects;

/** Light in the floor, as a six-sided ring. */
final class Glow {

    static final ColorRGBA EMBER = new ColorRGBA(1, .34f, .05f, 1);
    static final ColorRGBA RIGHT = new ColorRGBA(.12f, .9f, .42f, 1);

    private final Geometry geometry;

    Glow(AssetManager assets, float radius) {
        geometry = new Geometry("Glow", new CenterQuad(radius * 2, radius * 2));
        geometry.rotate(-FastMath.HALF_PI, 0, 0);
        Material m = new Material(assets, "MatDefs/Caldera/Rune.j3md");
        m.setColor("Color", EMBER.clone());
        Effects.addLight(m);
        geometry.setMaterial(m);
        geometry.setQueueBucket(RenderQueue.Bucket.Transparent);
        geometry.setShadowMode(ShadowMode.Off);
    }

    Geometry geometry() {
        return geometry;
    }

    void show(ColorRGBA color, float strength) {
        geometry.getMaterial().setColor("Color", color);
        geometry.getMaterial().setFloat("Strength", strength);
    }
}
