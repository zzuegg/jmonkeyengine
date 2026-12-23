package org.jmonkeyengine.games.shared.world;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.post.Filter;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.Random;

/**
 * A drifting layer of fog above the ground. A map seen from above says where the fog is gone and where light warms it,
 * so a game can open and close it anywhere, and at any number of places for the same cost.
 */
public class FogBankFilter extends Filter {

    /** Says what the map holds at a place. */
    public interface Source {
        /**
         * Returns how much of the fog is gone.
         *
         * @param x the place in the world
         * @param z the place in the world
         * @return 0 for thick fog, 1 for none
         */
        float clear(float x, float z);

        /**
         * Returns how much warm light reaches the fog.
         *
         * @param x the place in the world
         * @param z the place in the world
         * @return from 0 to 1
         */
        float glow(float x, float z);
    }

    private static final int NOISE = 128;

    private final int size;
    private final float cornerX;
    private final float cornerZ;
    private final float width;
    private final ByteBuffer pixels;
    private final Texture2D map;
    private final Vector2f drift = new Vector2f();
    private final Vector2f wind = new Vector2f(.0045f, .0028f);
    private final Vector3f layer = new Vector3f(-6, 5, 3);
    private final ColorRGBA fogColor = new ColorRGBA(.30f, .36f, .46f, 1);
    private final ColorRGBA deepColor = new ColorRGBA(.12f, .15f, .23f, 1);
    private final ColorRGBA glowColor = new ColorRGBA(1.1f, .55f, .18f, 1);
    private float density = .22f;
    private float haze = .006f;
    private float distance = 160;
    private float closing;
    private int steps = 24;
    private ViewPort viewPort;

    /**
     * Creates the fog.
     *
     * @param cornerX the smallest x of the square that the map covers; all around it the fog is thick
     * @param cornerZ the smallest z of the square
     * @param width how long the sides of the square are
     * @param size how many pixels the map has along one side
     */
    public FogBankFilter(float cornerX, float cornerZ, float width, int size) {
        super("Fog bank");
        this.cornerX = cornerX;
        this.cornerZ = cornerZ;
        this.width = width;
        this.size = size;
        pixels = BufferUtils.createByteBuffer(size * size * 4);
        map = texture(size, pixels);
        map.setWrap(Texture.WrapMode.EdgeClamp);
    }

    private static Texture2D texture(int size, ByteBuffer pixels) {
        Texture2D t = new Texture2D(new Image(Image.Format.RGBA8, size, size, pixels, ColorSpace.Linear));
        t.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        t.setMagFilter(Texture.MagFilter.Bilinear);
        return t;
    }

    /**
     * Fills the map. Only needed when something changed.
     *
     * @param source is asked for the middle of every pixel
     */
    public void update(Source source) {
        pixels.clear();
        for (int j = 0; j < size; j++) {
            float z = cornerZ + (j + .5f) * width / size;
            for (int i = 0; i < size; i++) {
                float x = cornerX + (i + .5f) * width / size;
                boolean edge = i == 0 || j == 0 || i == size - 1 || j == size - 1;
                pixels.put(edge ? 0 : level(source.clear(x, z)));
                pixels.put(edge ? 0 : level(source.glow(x, z)));
                pixels.put((byte) 0).put((byte) -1);
            }
        }
        pixels.flip();
        map.getImage().setUpdateNeeded();
    }

    private static byte level(float share) {
        return (byte) Math.round(FastMath.saturate(share) * 255);
    }

    /**
     * Sets where the fog lies.
     *
     * @param bottom nothing is drawn below this height, for example the surface of the sea
     * @param top where it is half as thick
     * @param soft how far above and below the top it thins out
     */
    public void setLayer(float bottom, float top, float soft) {
        layer.set(bottom, top, soft);
    }

    /**
     * Sets how thick the fog is.
     *
     * @param density how much light one unit of it swallows, .22 is thick
     * @param haze what stays where the fog is gone
     */
    public void setDensity(float density, float haze) {
        this.density = density;
        this.haze = haze;
    }

    /**
     * Sets the colors.
     *
     * @param light the color of its bright wisps
     * @param dark the color between them
     * @param glow what is added where warm light reaches it
     */
    public void setColors(ColorRGBA light, ColorRGBA dark, ColorRGBA glow) {
        fogColor.set(light);
        deepColor.set(dark);
        glowColor.set(glow);
    }

    /**
     * Makes the fog close in on the viewer.
     *
     * @param closing from 0 to 1
     */
    public void setClosing(float closing) {
        this.closing = FastMath.saturate(closing);
    }

    /**
     * Sets how fine the fog is computed. Has to be called before the filter is used.
     *
     * @param steps samples along each ray
     */
    public void setSteps(int steps) {
        this.steps = steps;
    }

    @Override
    protected boolean isRequiresDepthTexture() {
        return true;
    }

    @Override
    protected void initFilter(AssetManager manager, RenderManager renderManager, ViewPort vp, int w, int h) {
        viewPort = vp;
        material = new Material(manager, "MatDefs/Nature/FogBank.j3md");
        material.setTexture("Map", map);
        material.setVector4("MapArea", new Vector4f(cornerX, cornerZ, 1 / width, 1 / width));
        Texture2D noise = texture(NOISE, clouds());
        noise.setWrap(Texture.WrapMode.Repeat);
        noise.setMinFilter(Texture.MinFilter.Trilinear);
        material.setTexture("Noise", noise);
        material.setInt("Steps", steps);
        material.setFloat("Distance", distance);
    }

    /** Smooth noise that can be repeated, in several sizes on top of each other. */
    private static ByteBuffer clouds() {
        float[] sum = new float[NOISE * NOISE];
        Random random = new Random(7);
        float weight = .5f;
        for (int cells = 4; cells <= 64; cells *= 2) {
            float[] grid = new float[cells * cells];
            for (int i = 0; i < grid.length; i++) {
                grid[i] = random.nextFloat();
            }
            for (int j = 0; j < NOISE; j++) {
                for (int i = 0; i < NOISE; i++) {
                    float x = (float) i * cells / NOISE;
                    float y = (float) j * cells / NOISE;
                    int x0 = (int) x;
                    int y0 = (int) y;
                    float fx = smooth(x - x0);
                    float fy = smooth(y - y0);
                    int x1 = (x0 + 1) % cells;
                    int y1 = (y0 + 1) % cells * cells;
                    y0 *= cells;
                    sum[j * NOISE + i] += weight * FastMath.interpolateLinear(fy,
                            FastMath.interpolateLinear(fx, grid[y0 + x0], grid[y0 + x1]),
                            FastMath.interpolateLinear(fx, grid[y1 + x0], grid[y1 + x1]));
                }
            }
            weight *= .5f;
        }
        ByteBuffer out = BufferUtils.createByteBuffer(sum.length * 4);
        for (float v : sum) {
            byte b = level((v - .30f) * 2.7f);
            out.put(b).put(b).put(b).put((byte) -1);
        }
        out.flip();
        return out;
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    @Override
    protected void preFrame(float tpf) {
        drift.addLocal(wind.x * tpf, wind.y * tpf);
        material.setMatrix4("ViewProjectionMatrixInverse", viewPort.getCamera().getViewProjectionMatrix().invert());
        material.setVector3("Eye", viewPort.getCamera().getLocation());
        material.setVector2("Drift", drift);
        material.setVector3("Layer", layer);
        material.setFloat("Density", density);
        material.setFloat("Haze", haze);
        material.setFloat("Closing", closing);
        material.setColor("FogColor", fogColor);
        material.setColor("DeepColor", deepColor);
        material.setColor("GlowColor", glowColor);
    }

    @Override
    protected Material getMaterial() {
        return material;
    }
}
