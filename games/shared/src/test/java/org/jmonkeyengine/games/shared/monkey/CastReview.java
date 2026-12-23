package org.jmonkeyengine.games.shared.monkey;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.shadow.DirectionalLightShadowFilter;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.util.SkyFactory;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Renders the characters without a window, to a contact sheet or to numbered frames.
 *
 * <pre>CastReview out.png [-size 400] [-columns 6] [-assets dir] [-frames] shot ...</pre>
 *
 * A shot is {@code Name[+Name...]:clip:time:yaw:distance[:height][:options]}: the characters side by side, the time in
 * the clip as a fraction, the angle of the camera around them in degrees (0 is the front) and its distance and aim
 * height in metres. Options are separated by commas: nofur shows the cheap version, cold turns off what glows, hide=Name hides a node, mist=.5 thins out mist, vine adds a vine at the distance for
 * climbing, and Prop@place gives the character a prop, with the prop's own clip of the same name running along. A shot
 * whose name is that of a prop shows it alone. Creatures work like characters.
 */
public final class CastReview extends SimpleApplication {
    /** The offscreen surface holds linear colors. */
    private static final int[] SRGB = new int[256];

    static {
        for (int i = 0; i < 256; i++) {
            double c = i / 255.0;
            SRGB[i] = (int) Math.round(255 * (c <= .0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1 / 2.4) - .055));
        }
    }

    private final List<String[]> shots = new ArrayList<>();
    private final Map<String, Node> models = new HashMap<>();
    private String output;
    private String assets;
    private int columns = 6;
    private boolean frames;
    private BufferedImage sheet;
    private Geometry vine;
    private final List<Runnable> undo = new ArrayList<>();
    private int frame = -4;

    private CastReview() {
        super((com.jme3.app.state.AppState[]) null);
    }

    /**
     * Starts the review.
     *
     * @param args see the class
     */
    public static void main(String[] args) {
        CastReview app = new CastReview();
        int size = 400;
        app.output = args[0];
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "-size" -> size = Integer.parseInt(args[++i]);
                case "-columns" -> app.columns = Integer.parseInt(args[++i]);
                case "-assets" -> app.assets = args[++i];
                case "-frames" -> app.frames = true;
                default -> app.shots.add(args[i].split(":"));
            }
        }
        AppSettings settings = new AppSettings(true);
        settings.setResolution(size, size);
        settings.setGammaCorrection(true);
        settings.setSamples(4);
        settings.setAudioRenderer(null);
        settings.setFrameRate(-1);
        settings.setVSync(false);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.start(JmeContext.Type.OffscreenSurface);
    }

    @Override
    public void simpleInitApp() {
        if (assets != null) {
            assetManager.registerLocator(assets, FileLocator.class);
        }
        Vector3f sunDirection = new Vector3f(-.55f, -.75f, -.6f).normalizeLocal();
        Spatial sky = SkyFactory.createSky(assetManager, skyTexture(), SkyFactory.EnvMapType.EquirectMap);
        rootNode.attachChild(sky);
        EnvironmentProbeControl.tagGlobal(sky);
        rootNode.addControl(new EnvironmentProbeControl(assetManager, 128));
        DirectionalLight sun = new DirectionalLight(sunDirection, new ColorRGBA(1, .94f, .84f, 1).mult(2.0f));
        rootNode.addLight(sun);

        Geometry ground = new Geometry("Ground", new Box(30, .1f, 30));
        ground.setLocalTranslation(0, -.1f, 0);
        Material m = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
        m.setColor("BaseColor", new ColorRGBA(.23f, .33f, .16f, 1));
        m.setFloat("Roughness", .9f);
        m.setFloat("Metallic", 0f);
        ground.setMaterial(m);
        ground.setShadowMode(RenderQueue.ShadowMode.Receive);
        rootNode.attachChild(ground);

        vine = new Geometry("Vine", new Box(.012f, 1, .012f));
        vine.setMaterial(m);
        vine.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);

        FilterPostProcessor post = new FilterPostProcessor(assetManager);
        post.setNumSamples(4);
        DirectionalLightShadowFilter shadows = new DirectionalLightShadowFilter(assetManager, 2048, 1);
        shadows.setLight(sun);
        shadows.setShadowIntensity(.55f);
        shadows.setEdgeFilteringMode(EdgeFilteringMode.PCF4);
        shadows.setShadowZExtend(25);
        post.addFilter(shadows);
        viewPort.addProcessor(post);
        cam.setFrustumPerspective(30, 1, .05f, 60);
    }

    private static Texture2D skyTexture() {
        int w = 64;
        int h = 128;
        ByteBuffer b = BufferUtils.createByteBuffer(w * h * 4);
        for (int y = 0; y < h; y++) {
            float up = (y + .5f) / h * 2 - 1;
            float[] c = up > 0 ? new float[] {.90f - .42f * up, .95f - .25f * up, 1 - .02f * up} : new float[] {.62f, .64f, .50f};
            for (int x = 0; x < w; x++) {
                for (float v : c) {
                    b.put((byte) (v * 255));
                }
                b.put((byte) 255);
            }
        }
        b.flip();
        return new Texture2D(new Image(Image.Format.RGBA8, w, h, b, null, ColorSpace.sRGB));
    }

    private Node model(String name, boolean fur) {
        return models.computeIfAbsent(name + fur, k -> {
            Node n = new Node(name);
            Cast.Member member = Cast.load(assetManager).get(name);
            if (member == null) {
                member = Cast.loadCreatures(assetManager).get(name);
            }
            if (member == null) {
                Spatial prop = Prop.load(assetManager).get(name).loadModel(assetManager);
                n.attachChild(prop);
                n.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
                return n;
            }
            n.attachChild(member.loadModel(assetManager));
            n.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
            if (fur) {
                n.addControl(new Fur(assetManager, cam));
                n.addControl(new Mist(assetManager));
            }
            return n;
        });
    }

    private static AnimComposer composer(Spatial s) {
        AnimComposer[] found = new AnimComposer[1];
        s.depthFirstTraversal(x -> {
            if (x.getControl(AnimComposer.class) != null) {
                found[0] = x.getControl(AnimComposer.class);
            }
        });
        return found[0];
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (frame < 0) {
            pose(shots.get(0));
        } else {
            pose(shots.get(frame));
        }
    }

    private static void show(AnimComposer c, String clip, float fraction) {
        c.setGlobalSpeed(0);
        ((BlendableAction) c.action(clip)).setTransitionLength(0);
        c.setCurrentAction(clip);
        c.setTime(AnimComposer.DEFAULT_LAYER, fraction * c.getAnimClip(clip).getLength() * .9999f);
    }

    private void pose(String[] shot) {
        for (Node n : models.values()) {
            n.removeFromParent();
        }
        String options = shot.length > 6 ? shot[6] : "";
        String[] names = shot[0].split("\\+");
        float x = -(names.length - 1) * .5f;
        for (String name : names) {
            Node n = model(name, !options.contains("nofur"));
            n.setLocalTranslation(-x * 1.25f, 0, 0);
            x++;
            for (Runnable r : undo) {
                r.run();
            }
            undo.clear();
            float fraction = Float.parseFloat(shot[2]);
            if (composer(n) != null && composer(n).getAnimClip(shot[1]) != null) {
                show(composer(n), shot[1], fraction);
            }
            for (String option : options.split(",")) {
                if (option.startsWith("mist=")) {
                    n.getControl(Mist.class).setDensity(Float.parseFloat(option.substring(5)));
                    undo.add(() -> n.getControl(Mist.class).setDensity(1));
                }
                if (option.startsWith("hide=")) {
                    Spatial part = n.getChild(option.substring(5));
                    part.setCullHint(Spatial.CullHint.Always);
                    undo.add(() -> part.setCullHint(Spatial.CullHint.Inherit));
                }
                String[] at = option.split("@");
                if (at.length == 2) {
                    Prop prop = Prop.load(assetManager).get(at[0]);
                    Spatial s = prop.attach(assetManager, n, name, at[1]);
                    s.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
                    undo.add(() -> prop.detach(s, n));
                    String clip = shot[1].substring(shot[1].lastIndexOf('_') + 1);
                    if (composer(s) != null && composer(s).getAnimClip(clip) != null) {
                        show(composer(s), clip, fraction);
                    }
                }
            }
            if (options.contains("cold")) {
                Glow glow = new Glow(n);
                glow.set(0);
                undo.add(() -> glow.set(1));
            }
            rootNode.attachChild(n);
            vine.removeFromParent();
            if (options.contains("vine")) {
                vine.setLocalTranslation(n.getLocalTranslation().add(0, 1, Cast.load(assetManager).get(name).getVineDistance()));
                rootNode.attachChild(vine);
            }
        }
        float yaw = Float.parseFloat(shot[3]) * FastMath.DEG_TO_RAD;
        float distance = Float.parseFloat(shot[4]);
        float height = shot.length > 5 ? Float.parseFloat(shot[5]) : .65f;
        Vector3f aim = new Vector3f(0, height, 0);
        cam.setLocation(aim.add(new Quaternion().fromAngles(-.12f, yaw, 0).mult(new Vector3f(0, 0, distance))));
        cam.lookAt(aim, Vector3f.UNIT_Y);
    }

    @Override
    public void simpleRender(RenderManager rm) {
        if (frame >= 0) {
            int w = settings.getWidth();
            ByteBuffer b = BufferUtils.createByteBuffer(w * w * 4);
            renderer.readFrameBuffer(null, b);
            BufferedImage im = new BufferedImage(w, w, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < w; y++) {
                for (int x = 0; x < w; x++) {
                    int i = ((w - 1 - y) * w + x) * 4;
                    im.setRGB(x, y, SRGB[b.get(i) & 255] << 16 | SRGB[b.get(i + 1) & 255] << 8 | SRGB[b.get(i + 2) & 255]);
                }
            }
            save(im, w);
            if (frame == shots.size() - 1) {
                stop();
                return;
            }
        }
        frame++;
    }

    private void save(BufferedImage im, int w) {
        try {
            if (frames) {
                ImageIO.write(im, "png", new File(output.replace(".png", String.format("%03d.png", frame))));
                return;
            }
            int rows = (shots.size() + columns - 1) / columns;
            if (sheet == null) {
                sheet = new BufferedImage(w * Math.min(columns, shots.size()), w * rows, BufferedImage.TYPE_INT_RGB);
            }
            Graphics2D g = sheet.createGraphics();
            int x = frame % columns * w;
            int y = frame / columns * w;
            g.drawImage(im, x, y, null);
            g.setColor(Color.WHITE);
            g.drawString(shots.get(frame)[0] + " " + shots.get(frame)[1] + " " + shots.get(frame)[2], x + 5, y + 14);
            g.dispose();
            if (frame == shots.size() - 1) {
                ImageIO.write(sheet, "png", new File(output));
            }
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
