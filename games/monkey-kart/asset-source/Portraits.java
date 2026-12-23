import com.jme3.anim.AnimComposer;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Spatial;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.FrameBuffer;
import com.jme3.util.BufferUtils;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.monkey.Cast;

/** Makes the pictures of the drivers for the menus. Usage: java -cp (game) Portraits.java (folder) */
public class Portraits extends SimpleApplication {

    private static final int SIZE = 1024;
    private final File folder;
    private int next;
    private Spatial shown;
    private int wait;

    Portraits(File folder) {
        super(new AppState[0]);
        this.folder = folder;
    }

    public static void main(String[] args) {
        Portraits app = new Portraits(new File(args[0]));
        AppSettings settings = new AppSettings(true);
        settings.setResolution(SIZE, SIZE);
        settings.setGammaCorrection(true);
        settings.setAudioRenderer(null);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.start(JmeContext.Type.Display);
    }

    @Override
    public void simpleInitApp() {
        light(new Vector3f(-0.5f, -0.6f, -1f), 2.6f);
        light(new Vector3f(1f, 0.1f, -0.5f), 1.0f);
        light(new Vector3f(0.4f, -0.5f, 1f), 2.0f);
        rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.35f)));
    }

    private void light(Vector3f direction, float strength) {
        rootNode.addLight(new DirectionalLight(direction.normalizeLocal(), ColorRGBA.White.mult(strength)));
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (shown != null) {
            return;
        }
        if (next == Driver.values().length) {
            stop();
            return;
        }
        Driver driver = Driver.values()[next];
        shown = Cast.load(assetManager).get(driver.character).loadModel(assetManager);
        shown.depthFirstTraversal(spatial -> {
            AnimComposer composer = spatial.getControl(AnimComposer.class);
            if (composer != null) {
                composer.setCurrentAction("Kart_Idle");
            }
        });
        // Bounds of skinned parts are not exact enough for a camera this close.
        shown.setCullHint(Spatial.CullHint.Never);
        rootNode.attachChild(shown);
        ColorRGBA paint = driver.paint();
        viewPort.setBackgroundColor(new ColorRGBA(paint).interpolateLocal(ColorRGBA.White, 0.05f));
        wait = 4;
    }

    @Override
    public void simpleRender(RenderManager rm) {
        if (shown == null) {
            return;
        }
        Spatial[] head = new Spatial[1];
        com.jme3.anim.SkinningControl[] skin = new com.jme3.anim.SkinningControl[1];
        shown.depthFirstTraversal(spatial -> {
            if (spatial.getControl(com.jme3.anim.SkinningControl.class) != null) {
                skin[0] = spatial.getControl(com.jme3.anim.SkinningControl.class);
                head[0] = spatial;
            }
        });
        Vector3f face = skin[0].getArmature().getJoint("head").getModelTransform().getTranslation().clone();
        head[0].localToWorld(face, face);
        // Smaller characters are seen from closer.
        float closeness = 0.48f + 0.46f * face.y;
        face.y += 0.21f * closeness;
        cam.setFrustumPerspective(24f, 1f, 0.1f, 50f);
        cam.setLocation(face.add(new Vector3f(0.55f, 0.1f, 1.85f).multLocal(closeness)));
        cam.lookAt(face, Vector3f.UNIT_Y);
        if (--wait > 0) {
            return;
        }
        ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        renderer.readFrameBuffer((FrameBuffer) null, pixels);
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int i = ((SIZE - 1 - y) * SIZE + x) * 4;
                image.setRGB(x, y, (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8
                        | pixels.get(i + 2) & 255);
            }
        }
        BufferedImage small = image;
        for (int size = SIZE / 2; size >= 256; size /= 2) {
            BufferedImage half = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = half.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(small, 0, 0, size, size, null);
            graphics.dispose();
            small = half;
        }
        try {
            ImageIO.write(small, "jpg", new File(folder, Driver.values()[next].name() + ".jpg"));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        shown.removeFromParent();
        shown = null;
        next++;
    }
}
