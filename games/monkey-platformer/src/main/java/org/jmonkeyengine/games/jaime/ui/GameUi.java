package org.jmonkeyengine.games.jaime.ui;

import com.jme3.app.Application;
import com.jme3.ui.UiState;

/** The user interface with the look of this game. The screen is always about 720 units high. */
public final class GameUi extends UiState {

    private static final float HEIGHT = 720;
    private static final float MIN_WIDTH = 1000;

    @Override
    protected void initialize(Application app) {
        super.initialize(app);
        getContext().addStyleSheet("Interface/jaime.jss");
        getInput().setFocusedByClicks(false);
        fit();
    }

    @Override
    public void update(float tpf) {
        fit();
        super.update(tpf);
    }

    /** Large windows show the same with more pixels; narrow ones make everything smaller, so that it still fits. */
    private void fit() {
        var camera = getApplication().getGuiViewPort().getCamera();
        float scale = Math.max(.25f, Math.min(camera.getHeight() / HEIGHT, camera.getWidth() / MIN_WIDTH));
        if (Math.abs(scale - getScale()) > 1e-4f) {
            setScale(scale);
        }
    }
}
