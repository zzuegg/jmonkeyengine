package org.jmonkeyengine.games.shared.world;

import com.jme3.asset.AssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.texture.FrameBuffer;

/**
 * Sun shadows that take away sunlight only. The engine's shadow filter darkens the whole pixel, which makes shaded
 * sides nearly black. Materials in MatDefs/Nature write the share of ambient light into the alpha channel, and this
 * filter leaves that share alone. Other materials write an alpha of 1 and get a fixed share.
 *
 * <p>Needs a frame buffer format with an alpha channel, see
 * {@link com.jme3.post.FilterPostProcessor#setFrameBufferFormat}.
 */
public class SunShadowFilter extends Filter {

    private final SunShadowRenderer renderer;
    private final Matrix4f inverse = new Matrix4f();
    private final Vector4f row = new Vector4f();
    private final ColorRGBA shadeColor = new ColorRGBA(1f, 1f, 1f, 1f);
    private ViewPort viewPort;

    /**
     * Creates the filter.
     *
     * @param assetManager loads the shaders
     * @param mapSize the edge length of each shadow map in pixels
     * @param splits the number of shadow maps, 1 to 4
     */
    public SunShadowFilter(AssetManager assetManager, int mapSize, int splits) {
        super("Sun shadows");
        renderer = new SunShadowRenderer(assetManager, mapSize, splits);
        renderer.setRenderBackFacesShadows(true);
        renderer.setEdgeFilteringMode(EdgeFilteringMode.PCFPOISSON);
        renderer.setEnabledStabilization(true);
        renderer.setShadowIntensity(1f);
    }

    /**
     * Sets the light that casts the shadows.
     *
     * @param light the sun
     */
    public void setLight(DirectionalLight light) {
        renderer.setLight(light);
    }

    /**
     * Returns the renderer of the shadow maps, to adjust distances and softness.
     *
     * @return the renderer
     */
    public DirectionalLightShadowRenderer getRenderer() {
        return renderer;
    }

    /**
     * Sets the color that shade takes on. The filter only knows how much of a pixel's light comes from the sky, not
     * its color. White, the usual value, keeps the color of the lit surface; a blue one fits a low, warm sun. Has to be
     * called before the filter is initialized.
     *
     * @param color the color, multiplied with that of the surface
     */
    public void setShadeColor(ColorRGBA color) {
        shadeColor.set(color);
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
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        viewPort = vp;
        material = new Material(manager, "MatDefs/Nature/SunShadow.j3md");
        material.setColor("ShadeColor", shadeColor);
        renderer.start(material);
        renderer.initialize(renderManager, vp);
    }

    @Override
    protected void cleanUpFilter(com.jme3.renderer.Renderer r) {
        renderer.cleanup();
    }

    @Override
    protected void preFrame(float tpf) {
        renderer.preFrame(tpf);
        Matrix4f m = viewPort.getCamera().getViewProjectionMatrix();
        material.setMatrix4("ViewProjectionMatrixInverse", inverse.set(m).invertLocal());
        material.setVector4("ViewProjectionMatrixRow2", row.set(m.m20, m.m21, m.m22, m.m23));
    }

    @Override
    protected void postQueue(RenderQueue queue) {
        renderer.postQueue(queue);
        if (renderer.isIdle()) {
            material.setTexture("ShadowMap0", null);
        }
    }

    @Override
    protected void postFrame(RenderManager renderManager, ViewPort vp, FrameBuffer previous, FrameBuffer scene) {
        if (!renderer.isIdle()) {
            renderer.update();
        }
    }

    private static class SunShadowRenderer extends DirectionalLightShadowRenderer {

        SunShadowRenderer(AssetManager assetManager, int mapSize, int splits) {
            super(assetManager, mapSize, splits);
        }

        void start(Material material) {
            needsfallBackMaterial = true;
            setPostShadowMaterial(material);
        }

        boolean isIdle() {
            return skipPostPass;
        }

        void update() {
            setPostShadowParams();
        }
    }
}
