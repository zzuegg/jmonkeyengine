package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerView;
import org.jmonkeyengine.games.shared.monkey.Prop;

/**
 * Draws the icon of each ability from the mask that Jaime wears for it, so that both always look the same.
 * Argument: the directory for the pictures, src/main/resources/Interface/Masks.
 */
public final class MaskIcons extends SimpleApplication {

    private static final int DRAWN = 768;
    private static final int SAVED = 128;
    private static final int OUTLINE = 22;
    private static final int INK = 0xff361c0e;                  // as in assets-src/interface.py

    private final File out;
    private FrameBuffer target;
    private int next;

    private MaskIcons(File out) {
        super();
        this.out = out;
    }

    public static void main(String[] args) {
        File out = new File(args[0]);
        out.mkdirs();
        MaskIcons app = new MaskIcons(out);
        AppSettings settings = new AppSettings(true);
        settings.setResolution(DRAWN, DRAWN);
        settings.setAudioRenderer(null);
        settings.setGammaCorrection(true);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.start(JmeContext.Type.OffscreenSurface, true);
    }

    @Override
    public void simpleInitApp() {
        setDisplayFps(false);
        setDisplayStatView(false);
        flyCam.setEnabled(false);
        target = new FrameBuffer(DRAWN, DRAWN, 1);
        target.setSrgb(true);
        target.addColorTarget(FrameBufferTarget.newTarget(Image.Format.RGBA8));
        target.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth24));
        viewPort.setOutputFrameBuffer(target);
        viewPort.setBackgroundColor(new ColorRGBA(0, 0, 0, 0));
        rootNode.addLight(new AmbientLight(new ColorRGBA(1.9f, 1.9f, 2, 1)));
        rootNode.addLight(new DirectionalLight(new Vector3f(-.4f, -.5f, -.9f).normalizeLocal(), new ColorRGBA(3.2f, 3, 2.7f, 1)));
        show();
    }

    private void show() {
        rootNode.detachAllChildren();
        Spatial mask = Prop.load(assetManager).get(PlayerView.getMask(Ability.values()[next])).loadModel(assetManager);
        if (Ability.values()[next] == Ability.LANTERN_WINGS) {
            mask.rotate(0, FastMath.PI, 0);                    // they are worn on the back
        }
        rootNode.attachChild(mask);
        rootNode.updateGeometricState();
        BoundingBox box = (BoundingBox) mask.getWorldBound();
        float half = Math.max(box.getXExtent(), box.getYExtent()) * 1.12f;
        cam.setFrustumPerspective(24, 1, .1f, 20);
        float away = half / FastMath.tan(12 * FastMath.DEG_TO_RAD);
        cam.setLocation(box.getCenter().add(0, away * .06f, away));
        cam.lookAt(box.getCenter(), Vector3f.UNIT_Y);
    }

    @Override
    public void simpleRender(RenderManager rm) {
        ByteBuffer pixels = BufferUtils.createByteBuffer(DRAWN * DRAWN * 4);
        renderer.readFrameBufferWithFormat(target, pixels, Image.Format.RGBA8);
        try {
            ImageIO.write(icon(pixels), "png", new File(out, Ability.values()[next] + ".png"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        if (++next < Ability.values().length) {
            show();
        } else {
            stop();
        }
    }

    /** Puts the dark outline of the other icons around the picture and makes it small. */
    private static BufferedImage icon(ByteBuffer pixels) {
        BufferedImage large = new BufferedImage(DRAWN, DRAWN, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = large.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(INK));
        int[] colors = new int[DRAWN * DRAWN];
        for (int y = 0; y < DRAWN; y++) {
            for (int x = 0; x < DRAWN; x++) {
                int i = ((DRAWN - 1 - y) * DRAWN + x) * 4;
                if ((pixels.get(i + 3) & 255) > 127) {
                    colors[y * DRAWN + x] = 0xff000000 | (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8 | pixels.get(i + 2) & 255;
                    if ((x + y) % 2 == 0) {
                        g.fillOval(x - OUTLINE, y - OUTLINE, 2 * OUTLINE, 2 * OUTLINE);
                    }
                }
            }
        }
        g.dispose();
        for (int i = 0; i < colors.length; i++) {
            if (colors[i] != 0) {
                large.setRGB(i % DRAWN, i / DRAWN, colors[i]);
            }
        }
        BufferedImage small = new BufferedImage(SAVED, SAVED, BufferedImage.TYPE_INT_ARGB);
        int n = DRAWN / SAVED;
        for (int y = 0; y < SAVED; y++) {
            for (int x = 0; x < SAVED; x++) {
                int[] sum = new int[4];
                for (int c : large.getRGB(x * n, y * n, n, n, null, 0, n)) {
                    int a = c >>> 24;
                    sum[0] += a;
                    sum[1] += (c >> 16 & 255) * a;
                    sum[2] += (c >> 8 & 255) * a;
                    sum[3] += (c & 255) * a;
                }
                int a = Math.max(1, sum[0]);
                small.setRGB(x, y, sum[0] / (n * n) << 24 | sum[1] / a << 16 | sum[2] / a << 8 | sum[3] / a);
            }
        }
        return small;
    }
}
