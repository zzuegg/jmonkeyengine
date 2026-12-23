package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.post.Filter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws water that lies on any side of a room: follows the sight of every pixel through the {@link WaterShape shapes} and
 * bends, colors and mirrors what is behind them. It works from both sides, so the camera can go under water.
 */
final class HangingWaterFilter extends Filter {

    private static final int MOST = 8;                         // as in HangingWater.frag

    private final List<WaterShape> shapes;
    private final List<WaterShape> near = new ArrayList<>();
    private final Vector4f[][] values = new Vector4f[4][MOST];
    private final Vector3f sunDirection;
    private final ColorRGBA sunColor;
    private final ColorRGBA zenith;
    private final ColorRGBA horizon;
    private final boolean reflections;
    private float time;

    /** @param shapes the water of the level; may change at any time */
    HangingWaterFilter(List<WaterShape> shapes, Vector3f sunDirection, ColorRGBA sunColor, ColorRGBA zenith, ColorRGBA horizon,
            boolean reflections) {
        super("Hanging water");
        this.shapes = shapes;
        this.sunDirection = sunDirection.normalize();
        this.sunColor = sunColor;
        this.zenith = zenith;
        this.horizon = horizon;
        this.reflections = reflections;
        for (Vector4f[] v : values) {
            for (int i = 0; i < MOST; i++) {
                v[i] = new Vector4f();
            }
        }
    }

    @Override
    protected void initFilter(AssetManager assets, RenderManager renderManager, ViewPort view, int width, int height) {
        material = new Material(assets, "MatDefs/Temple/HangingWater.j3md");
        Texture waves = assets.loadTexture(new TextureKey("Textures/Temple/Waves.png", false));
        waves.setWrap(Texture.WrapMode.Repeat);
        waves.setMinFilter(Texture.MinFilter.Trilinear);
        material.setTexture("Waves", waves);
        material.setVector3("SunDirection", sunDirection);
        material.setColor("SunColor", sunColor);
        material.setColor("Zenith", zenith);
        material.setColor("Horizon", horizon);
        if (reflections) {
            material.setBoolean("Reflections", true);
        }
    }

    @Override
    protected Material getMaterial() {
        return material;
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    @Override
    protected void preFrame(float tpf) {
        time += tpf;
    }

    @Override
    protected void postQueue(RenderQueue queue) {
        // the camera is final now, see setCamera
    }

    /** Has to be called once per picture, after the camera has moved. */
    void setCamera(Camera camera) {
        if (material == null) {
            return;
        }
        Vector3f eye = camera.getLocation();
        near.clear();
        for (WaterShape s : shapes) {
            if (s.isVisible(camera)) {
                near.add(s);
            }
        }
        near.sort(Comparator.comparingDouble(s -> s.distance(eye)));
        int count = Math.min(MOST, near.size());
        for (int i = 0; i < count; i++) {
            near.get(i).write(values, i);
        }
        material.setInt("Count", count);
        String[] names = {"Place", "Size", "Out", "Tint"};
        for (int k = 0; k < 4; k++) {
            material.setParam(names[k], VarType.Vector4Array, values[k]);
        }
        Matrix4f m = camera.getViewProjectionMatrix();
        material.setMatrix4("ViewProjection", m.clone());
        material.setMatrix4("ViewProjectionInverse", m.invert());
        material.setVector3("Eye", eye.clone());
        material.setFloat("Pixel", 2 * camera.getFrustumTop() / camera.getFrustumNear() / camera.getHeight());
        material.setFloat("Time", time);
    }
}
