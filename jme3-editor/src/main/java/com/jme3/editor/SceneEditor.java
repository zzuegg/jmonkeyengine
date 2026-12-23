/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.editor;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.renderer.RenderManager;
import com.jme3.system.AppSettings;
import com.jme3.ui.UiState;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * An editor for the scenes of a game. It opens j3o files and all models that
 * the engine can load, and saves them as j3o files.
 *
 * <p>Start it with {@code ./gradlew :jme3-editor:run --args="path/to/assets"}.
 */
public class SceneEditor extends SimpleApplication {

    private static final List<String> MISSING_FOLDERS = new ArrayList<>();
    private static final String FOLDER_KEY = "assetFolder";

    private final List<Path> folders;
    private final String scene;
    private final List<Path> jars;
    private EditorWindow window;

    /**
     * Creates the editor.
     *
     * @param folders the folders with the assets of the game, or none to ask
     * @param scene the name of the scene to open, or null
     * @param jars the jars with the classes that the scenes need
     */
    SceneEditor(List<Path> folders, String scene, List<Path> jars) {
        // No statistics, and no camera of its own.
        super(new AppState[0]);
        this.folders = folders;
        this.scene = scene;
        this.jars = jars;
    }

    /**
     * Starts the editor.
     *
     * @param args the folder with the assets, or several with the separator of
     *     the class path between them, then the name of a scene.
     *     Both can be left out. Before them, {@code --classes game.jar} adds
     *     the classes of the game, as often as needed
     */
    public static void main(String[] args) {
        List<Path> jars = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            if ("--classes".equals(args[i]) && i + 1 < args.length) {
                i++;
                jars.add(Path.of(args[i]));
            } else {
                names.add(args[i]);
            }
        }
        List<Path> folders = names.isEmpty() ? lastFolders() : new ArrayList<>();
        if (!names.isEmpty()) {
            for (String name : names.get(0).split(Pattern.quote(File.pathSeparator))) {
                Path folder = Path.of(name).toAbsolutePath().normalize();
                if (!Files.isDirectory(folder)) {
                    System.err.println("There is no folder " + folder);
                    System.exit(1);
                }
                folders.add(folder);
            }
        }
        SceneEditor editor = new SceneEditor(folders, names.size() > 1 ? names.get(1) : null, jars);
        editor.setSettings(makeSettings(1600, 960));
        editor.setShowSettings(false);
        editor.start();
    }

    static AppSettings makeSettings(int width, int height) {
        AppSettings settings = new AppSettings(true);
        settings.setTitle("Scene editor");
        settings.setResolution(width, height);
        settings.setResizable(true);
        settings.setVSync(true);
        settings.setGammaCorrection(true);
        settings.setAudioRenderer(null);
        return settings;
    }

    /** Returns the folders that could not be opened again, for example because a drive is not connected. */
    static List<String> getMissingFolders() {
        return MISSING_FOLDERS;
    }

    private static List<Path> lastFolders() {
        List<Path> result = new ArrayList<>();
        for (String last : preferences().get(FOLDER_KEY, "").split(Pattern.quote(File.pathSeparator))) {
            if (last.isEmpty()) {
                continue;
            }
            if (Files.isDirectory(Path.of(last))) {
                result.add(Path.of(last));
            } else {
                MISSING_FOLDERS.add(last);
            }
        }
        return result;
    }

    /** Opens these folders the next time. */
    static void rememberFolders(List<Path> folders) {
        String all = folders.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator));
        if (all.length() <= Preferences.MAX_VALUE_LENGTH) {
            preferences().put(FOLDER_KEY, all);
        }
    }

    private static Preferences preferences() {
        return Preferences.userRoot().node("com/jme3/editor");
    }

    @Override
    public void simpleInitApp() {
        inputManager.deleteMapping(INPUT_MAPPING_EXIT);
        // The scene is only drawn into its panel.
        viewPort.setEnabled(false);
        stateManager.attach(new UiState() {
            @Override
            protected void onEnable() {
                super.onEnable();
                if (window == null) {
                    window = new EditorWindow(SceneEditor.this, this);
                    window.start(folders, scene, jars);
                }
            }
        });
    }

    @Override
    public void simpleUpdate(float tpf) {
        if (window != null) {
            window.update(tpf);
        }
    }

    @Override
    public void simpleRender(RenderManager rm) {
        if (window != null) {
            window.getDocument().afterDrawing();
        }
    }

    @Override
    public void handleError(String message, Throwable error) {
        if (window != null) {
            window.rescue();
        }
        super.handleError(message, error);
    }

    /** Returns the window, for tests. */
    EditorWindow getWindow() {
        return window;
    }

    @Override
    public void requestClose(boolean esc) {
        if (window == null) {
            super.requestClose(esc);
        } else {
            enqueue(window::quit);
        }
    }
}
