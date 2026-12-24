package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.input.KeyInput;
import com.jme3.renderer.RenderManager;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.system.NanoTimer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.save.Storage;
import org.jmonkeyengine.games.jaime.ui.GameUi;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/**
 * Walks through the menus with the keyboard and saves a picture of each, to review how they look.
 * Arguments: width, height, output directory, and the steps: down, up, left, right, enter, back, pause, a number of
 * frames to wait, or the name of a picture to save.
 */
public final class MenuReview extends SimpleApplication {

    private static final String STEPS = "9 title enter slots back down enter options back down down enter controls back enter "
            + "1 enter 14 card 40 playing pause paused down down enter 1 pauseoptions back back 3 resumed";
    private static final float FRAME = 1 / 15f;

    private final File out;
    private final List<String> steps;
    private final GameFlow flow;
    private final GameUi ui = new GameUi();
    private FrameBuffer target;
    private int step;
    private int wait;

    private MenuReview(File out, List<String> steps, Storage storage) {
        super();
        this.out = out;
        this.steps = steps;
        flow = new GameFlow(storage, null, options -> { });
    }

    public static void main(String[] args) throws IOException {
        File out = new File(args.length > 2 ? args[2] : "build/menus");
        out.mkdirs();
        Path folder = Files.createTempDirectory("jaime");
        Storage storage = new Storage(folder);
        Options options = new Options();
        options.quality = Quality.LOW;
        // An own choice for the picture, for example -Dstage=FOCUS "-Dchoice=Lens, quality HIGH".
        if (System.getProperty("stage") != null) {
            options.picture.put(System.getProperty("stage"), System.getProperty("choice"));
        }
        options.textScale = Float.parseFloat(System.getProperty("text", "1"));
        options.highContrast = Boolean.getBoolean("contrast");
        storage.save(options);
        Progress progress = new Progress();
        progress.setLastWorld("MangoCove");
        progress.addSeconds(4380);
        progress.getWorld("MangoCove").getLanterns().addAll(List.of("summit", "falls", "castaway", "flight"));
        progress.getWorld("MangoCove").setLanternsInWorld(9);
        storage.save(0, progress);
        List<String> steps = args.length > 3 ? List.of(args).subList(3, args.length) : List.of(STEPS.split(" "));
        MenuReview app = new MenuReview(out, steps, storage);
        AppSettings settings = new AppSettings(true);
        settings.setResolution(args.length > 1 ? Integer.parseInt(args[0]) : 1280, args.length > 1 ? Integer.parseInt(args[1]) : 720);
        settings.setAudioRenderer(null);
        settings.setGammaCorrection(true);
        settings.setFrameRate(-1);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setTimer(new NanoTimer() {
            @Override
            public float getTimePerFrame() {
                return FRAME;
            }
        });
        app.start(JmeContext.Type.OffscreenSurface, true);
    }

    @Override
    public void simpleInitApp() {
        setDisplayFps(false);
        setDisplayStatView(false);
        flyCam.setEnabled(false);
        target = new FrameBuffer(cam.getWidth(), cam.getHeight(), 1);
        target.setSrgb(true);
        target.addColorTarget(FrameBufferTarget.newTarget(Image.Format.RGBA8));
        target.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth24));
        viewPort.setOutputFrameBuffer(target);
        guiViewPort.setOutputFrameBuffer(target);
        stateManager.attach(ui);
        stateManager.attach(flow);
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (wait-- > 0) {
            return;
        }
        if (step == steps.size()) {
            stop();
            return;
        }
        String word = steps.get(step++);
        wait = 1;
        switch (word) {
            case "up" -> key(KeyInput.KEY_UP);
            case "down" -> key(KeyInput.KEY_DOWN);
            case "left" -> key(KeyInput.KEY_LEFT);
            case "right" -> key(KeyInput.KEY_RIGHT);
            case "enter" -> key(KeyInput.KEY_RETURN);
            case "back" -> key(KeyInput.KEY_ESCAPE);
            case "pause" -> flow.pause();
            default -> {
                if (Character.isDigit(word.charAt(0))) {
                    wait = Integer.parseInt(word);
                }
            }
        }
    }

    private void key(int code) {
        ui.getInput().navigate(code, true, false, false);
        ui.getInput().navigate(code, false, false, false);
        wait = 4;                                              // for animations of the buttons
    }

    @Override
    public void simpleRender(RenderManager rm) {
        if (wait != 0 || step == 0 || !Character.isLetter(steps.get(step - 1).charAt(0))
                || List.of("up", "down", "left", "right", "enter", "back", "pause").contains(steps.get(step - 1))) {
            return;
        }
        int w = cam.getWidth();
        int h = cam.getHeight();
        ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
        renderer.readFrameBufferWithFormat(target, pixels, Image.Format.RGBA8);
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                image.setRGB(x, y, (pixels.get(i) & 255) << 16 | (pixels.get(i + 1) & 255) << 8 | pixels.get(i + 2) & 255);
            }
        }
        try {
            ImageIO.write(image, "png", new File(out, steps.get(step - 1) + ".png"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
