package org.jmonkeyengine.games.shared.desktop;

import com.jme3.system.AppSettings;
import com.jme3.system.JmeSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import javax.swing.JOptionPane;
import org.lwjgl.sdl.SDLMessageBox;
import org.lwjgl.system.Platform;

/**
 * Starts a game so that a player without a console finds out what went wrong: everything that is logged
 * goes to a file, too, and an error that ends the game shows a message.
 */
public final class GameStart {

    private static final Logger LOG = Logger.getLogger(GameStart.class.getName());
    private static final Logger ROOT = Logger.getLogger("");

    private static final String RENDERER = "game.renderer";

    private final String title;
    private final Path log;
    private final Runnable game;
    private final AtomicBoolean shown = new AtomicBoolean();

    private GameStart(String title, Path log, Runnable game) {
        this.title = title;
        this.log = log;
        this.game = game;
    }

    /**
     * Runs a game.
     *
     * @param title the name of the game
     * @param folder where the game keeps its files, for the log; null for no log
     * @param game starts the game
     */
    public static void run(String title, Path folder, Runnable game) {
        GameStart start = new GameStart(title, folder == null ? null : writeLog(folder), game);
        LOG.log(Level.INFO, "{0} on {1}, {2} {3}, {4}, Java {5}", new Object[] {title, System.getProperty("os.name"),
            System.getProperty("os.version"), System.getProperty("os.arch"),
            Runtime.getRuntime().availableProcessors() + " processors", System.getProperty("java.version")});
        try {
            JmeSystem.setErrorMessageHandler(start::handle);
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Errors will not be shown", e);
        }
        start.start();
    }

    private void start() {
        try {
            game.run();
        } catch (Throwable e) { // also libraries that can't be loaded
            LOG.log(Level.SEVERE, "The game could not start", e);
            show(String.valueOf(e));
        }
    }

    private void handle(String error) {
        // The usual renderer needs Direct3D 11 or Vulkan. Some older computers only have OpenGL.
        // On macOS, OpenGL is no way out, and the only thread that may open windows is busy here.
        if (error.startsWith("Failed to create display") && System.getProperty(RENDERER) == null
                && Platform.get() != Platform.MACOSX) {
            LOG.warning("Trying again with OpenGL");
            System.setProperty(RENDERER, "opengl");
            new Thread(this::start, "Second start").start();
        } else {
            show(error);
        }
    }

    /**
     * Uses another renderer than usual if the game was started with -Dgame.renderer=opengl, vulkan or angle,
     * or if the usual one does not work.
     *
     * @param settings the settings to change
     */
    public static void chooseRenderer(AppSettings settings) {
        String wanted = System.getProperty(RENDERER, "");
        switch (wanted) {
            case "":
                break;
            case "opengl":
                settings.setRenderer(AppSettings.LWJGL_OPENGL32);
                break;
            case "vulkan":
                settings.setRenderer(AppSettings.LWJGL_VULKAN);
                break;
            case "angle":
                settings.setRenderer(AppSettings.ANGLE_GLES3);
                break;
            default:
                LOG.log(Level.WARNING, "There is no renderer {0}", wanted);
        }
    }

    /** @return the file, or null if it can't be written */
    private static Path writeLog(Path folder) {
        Path file = folder.resolve("log.txt");
        try {
            Files.createDirectories(folder);
            if (Files.exists(file)) {
                // The log of a crash is still there after the next start.
                Files.move(file, folder.resolve("log-before.txt"), StandardCopyOption.REPLACE_EXISTING);
            }
            FileHandler handler = new FileHandler(file.toString().replace("%", "%%"));
            handler.setEncoding("UTF-8");
            handler.setFormatter(new SimpleFormatter());
            ROOT.addHandler(handler);
            return file;
        } catch (IOException e) {
            LOG.log(Level.WARNING, "No log is written", e);
            return null;
        }
    }

    private void show(String error) {
        if (!shown.compareAndSet(false, true)) {
            return; // what follows is mostly a consequence of the first error
        }
        String message = explain(title, error, log);
        System.err.println(message);
        try {
            if (SDLMessageBox.SDL_ShowSimpleMessageBox(SDLMessageBox.SDL_MESSAGEBOX_ERROR, title, message, 0)) {
                return;
            }
        } catch (LinkageError e) {
            LOG.log(Level.WARNING, "SDL is not available", e);
        }
        if (Platform.get() != Platform.MACOSX) { // there, Swing would wait for the thread of the game
            try {
                JOptionPane.showMessageDialog(null, message, title, JOptionPane.ERROR_MESSAGE);
            } catch (RuntimeException | LinkageError e) {
                LOG.log(Level.WARNING, "The message can't be shown", e);
            }
        }
    }

    /** Returns what a player should read about an error. */
    static String explain(String title, String error, Path log) {
        String reason;
        if (error.contains("OpenGL 3.2") || error.contains("GL context") || error.contains("GLX") || error.contains("EGL")
                || error.contains("OpenGL functionality")) {
            reason = title + " can't start, because the graphics card or its driver does not offer what the game needs:\n"
                    + "Direct3D 11 on Windows, Metal on macOS, Vulkan or OpenGL 3.2 on Linux.\n"
                    + "Installing the latest driver from the maker of the graphics card often helps.";
        } else if (error.contains("video subsystem")) {
            reason = title + " can't start, because no screen was found.";
        } else if (error.contains("Failed to create display")) {
            reason = title + " can't start, because its window could not be opened.\n"
                    + "Installing the latest driver from the maker of the graphics card often helps.";
        } else if (error.contains("UnsatisfiedLinkError") || error.contains("Failed to locate library")) {
            reason = title + " can't start, because a part of it could not be loaded.\n"
                    + "Unpack the whole download again, and check that this is the download for your computer.";
        } else if (error.contains("OutOfMemoryError")) {
            reason = title + " needs more memory than there is. Closing other programs may help.";
        } else {
            reason = title + " has to stop because of an error.";
        }
        return reason + "\n\nThe error was: " + error.strip()
                + (log == null ? "" : "\n\nMore about it is in this file:\n" + log.toAbsolutePath());
    }
}
