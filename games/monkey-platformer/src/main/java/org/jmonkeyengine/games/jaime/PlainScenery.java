package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.SceneProcessor;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;

/** Sun, sky and shadows for levels that bring none of their own, like the playground. */
public final class PlainScenery {

    private PlainScenery() {
    }

    /** @return the shadows, to be removed from the view when the level ends */
    public static SceneProcessor add(AssetManager assets, Node scene, ViewPort view) {
        DirectionalLight sun = new DirectionalLight(new Vector3f(-.45f, -.8f, .4f).normalizeLocal(), new ColorRGBA(1, .93f, .80f, 1).mult(2.6f));
        scene.addLight(sun);
        Sphere ball = new Sphere(24, 32, 300, false, true);
        FloatBuffer p = ball.getFloatBuffer(VertexBuffer.Type.Position);
        float[] colors = new float[ball.getVertexCount() * 4];
        ColorRGBA low = new ColorRGBA(.62f, .80f, .92f, 1);
        ColorRGBA high = new ColorRGBA(.10f, .30f, .68f, 1);
        ColorRGBA ground = new ColorRGBA(.30f, .33f, .28f, 1);
        for (int i = 0; i < ball.getVertexCount(); i++) {
            // the sphere's poles are on Z; it is turned upright below
            float h = p.get(i * 3 + 2) / 300;
            ColorRGBA c = h < 0 ? new ColorRGBA(low).interpolateLocal(ground, Math.min(1, -h * 8))
                    : new ColorRGBA(low).interpolateLocal(high, (float) Math.pow(h, .6));
            c.toArray(null);
            colors[i * 4] = c.r;
            colors[i * 4 + 1] = c.g;
            colors[i * 4 + 2] = c.b;
            colors[i * 4 + 3] = 1;
        }
        ball.setBuffer(VertexBuffer.Type.Color, 4, BufferUtils.createFloatBuffer(colors));
        Geometry sky = new Geometry("Sky", ball);
        sky.rotate(-com.jme3.math.FastMath.HALF_PI, 0, 0);
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setBoolean("VertexColor", true);
        sky.setMaterial(m);
        sky.setQueueBucket(RenderQueue.Bucket.Sky);
        sky.setCullHint(com.jme3.scene.Spatial.CullHint.Never);
        sky.setShadowMode(RenderQueue.ShadowMode.Off);
        sky.setUserData("collide", false);
        scene.attachChild(sky);
        EnvironmentProbeControl probe = new EnvironmentProbeControl(assets, 128);
        scene.addControl(probe);
        probe.tag(sky);

        DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assets, 2048, 3);
        shadows.setLight(sun);
        shadows.setLambda(.6f);
        shadows.setShadowZExtend(60);
        shadows.setShadowZFadeLength(10);
        shadows.setShadowIntensity(.55f);
        shadows.setEdgeFilteringMode(EdgeFilteringMode.PCFPOISSON);
        view.addProcessor(shadows);
        return shadows;
    }
}
