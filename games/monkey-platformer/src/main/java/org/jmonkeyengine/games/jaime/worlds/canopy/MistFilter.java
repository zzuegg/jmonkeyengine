package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.Texture;

/**
 * The air of Canopy City: a sea of fog far below, haze between the trees that glows towards the sun, and close haze that
 * makes a room as deep as a valley while Jaime is tiny.
 */
final class MistFilter extends Filter {

    private final Vector3f sun;
    private ViewPort viewPort;
    private float closeness;
    private float time;

    /** @param sun the direction that sunlight travels */
    MistFilter(Vector3f sun) {
        super("Mist");
        this.sun = sun.normalize();
    }

    /** Sets how much of the close haze there is, from 0 to 1. */
    void setCloseness(float closeness) {
        this.closeness = closeness;
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    @Override
    protected void initFilter(AssetManager assets, RenderManager renderManager, ViewPort vp, int w, int h) {
        viewPort = vp;
        material = new Material(assets, "MatDefs/Canopy/Mist.j3md");
        Texture noise = assets.loadTexture("Textures/Nature/CloudNoise.png");
        noise.setWrap(Texture.WrapMode.Repeat);
        noise.setMinFilter(Texture.MinFilter.Trilinear);
        material.setTexture("Noise", noise);
        material.setVector3("Sun", sun);
    }

    @Override
    protected void preFrame(float tpf) {
        time += tpf;
        material.setMatrix4("ViewProjectionMatrixInverse", viewPort.getCamera().getViewProjectionMatrix().invert());
        material.setVector3("Eye", viewPort.getCamera().getLocation());
        material.setFloat("Moment", time);
        material.setFloat("Closeness", closeness);
    }

    @Override
    protected Material getMaterial() {
        return material;
    }
}
