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
package jme3test.post;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.ColorGrading;
import com.jme3.post.technique.ColorLookup;
import com.jme3.post.technique.DepthOfField;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.MotionBlur;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;

/**
 * Shows a street at night through the lens of a camera. What is in the center of the picture
 * is in focus.
 */
public class TestCameraEffects extends SimpleApplication implements ActionListener {

    private static final float[] F_STOPS = {0.25f, 0.5f, 1f, 2f};
    private static final int[] BLADES = {0, 5, 6, 8};

    private FrameGraph graph;
    private DepthOfField depthOfField;
    private MotionBlur motionBlur;
    private final ColorGrading grading = new ColorGrading();
    private ColorLookup lookup;
    private boolean warm;
    private NightStreet street;
    private BitmapText text;
    private int fStop = 1;
    private int blades;

    public static void main(String[] args) {
        new TestCameraEffects().start();
    }

    @Override
    public void simpleInitApp() {
        depthOfField = new DepthOfField();
        depthOfField.setFStop(F_STOPS[fStop]);
        motionBlur = new MotionBlur();
        lookup = new ColorLookup(assetManager.loadTexture("jme3test/post/Moonlight.cube"));
        lookup.setStrength(0f);
        graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, depthOfField);
        graph.setTechnique(RenderSlots.MOTION_BLUR, motionBlur);
        graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
        graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        graph.setTechnique(RenderSlots.FINISHING, lookup);
        viewPort.setPipeline(graph);

        viewPort.setBackgroundColor(NightStreet.SKY_COLOR);
        street = new NightStreet(assetManager);
        rootNode.attachChild(street);
        flyCam.setMoveSpeed(4f);
        cam.setFrustumPerspective(40f, (float) cam.getWidth() / cam.getHeight(), 0.1f, 200f);
        cam.setLocation(new Vector3f(-0.5f, 1.35f, 3.6f));
        cam.lookAt(new Vector3f(0f, 1.3f, 0f), Vector3f.UNIT_Y);

        text = new BitmapText(guiFont);
        text.setLocalTranslation(10f, cam.getHeight() - 10f, 0f);
        guiNode.attachChild(text);
        inputManager.addMapping("depthOfField", new KeyTrigger(KeyInput.KEY_1));
        inputManager.addMapping("fStop", new KeyTrigger(KeyInput.KEY_2));
        inputManager.addMapping("blades", new KeyTrigger(KeyInput.KEY_3));
        inputManager.addMapping("autoFocus", new KeyTrigger(KeyInput.KEY_4));
        inputManager.addMapping("motionBlur", new KeyTrigger(KeyInput.KEY_5));
        inputManager.addMapping("exposureTime", new KeyTrigger(KeyInput.KEY_6));
        inputManager.addMapping("grading", new KeyTrigger(KeyInput.KEY_7));
        inputManager.addMapping("lookup", new KeyTrigger(KeyInput.KEY_8));
        inputManager.addListener(this, "depthOfField", "fStop", "blades", "autoFocus", "motionBlur", "exposureTime",
                "grading", "lookup");
        updateText();
    }

    @Override
    public void onAction(String name, boolean isPressed, float tpf) {
        if (!isPressed) {
            return;
        }
        switch (name) {
            case "depthOfField":
                depthOfField.setEnabled(!depthOfField.isEnabled());
                break;
            case "fStop":
                fStop = (fStop + 1) % F_STOPS.length;
                depthOfField.setFStop(F_STOPS[fStop]);
                break;
            case "blades":
                blades = (blades + 1) % BLADES.length;
                depthOfField.setBlades(BLADES[blades], 0.3f);
                break;
            case "motionBlur":
                motionBlur.setEnabled(!motionBlur.isEnabled());
                break;
            case "exposureTime":
                motionBlur.setExposureTime(motionBlur.getExposureTime() < 0.02f ? 0.02f : 0.005f);
                break;
            case "grading":
                warm = !warm;
                grading.setTemperature(warm ? 8500f : ColorGrading.NEUTRAL_TEMPERATURE);
                grading.setContrast(warm ? 1.15f : 1f);
                grading.setSaturation(warm ? 1.1f : 1f);
                grading.setShadows(warm ? new ColorRGBA(0.8f, 1f, 1.25f, 1f) : ColorRGBA.White);
                break;
            case "lookup":
                lookup.setStrength(1f - lookup.getStrength());
                break;
            default:
                boolean automatic = !depthOfField.isAutoFocus();
                depthOfField.setFocusDistance(10f);
                depthOfField.setAutoFocus(automatic);
                break;
        }
        updateText();
    }

    private void updateText() {
        text.setText("1: depth of field (" + (depthOfField.isEnabled() ? "on" : "off") + ")\n"
                + "2: aperture (f/" + depthOfField.getFStop() + ")\n"
                + "3: aperture blades (" + (depthOfField.getBladeCount() == 0 ? "round" : depthOfField.getBladeCount())
                + ")\n"
                + "4: focus (" + (depthOfField.isAutoFocus() ? "center of the picture" : "10 m") + ")\n"
                + "5: motion blur (" + (motionBlur.isEnabled() ? "on" : "off") + ")\n"
                + "6: exposure time (" + motionBlur.getExposureTime() + " s)\n"
                + "7: color grading (" + (warm ? "warm light, blue shadows" : "off") + ")\n"
                + "8: color table (" + (lookup.getStrength() > 0f ? "moonlight" : "off") + ")");
    }

    @Override
    public void simpleUpdate(float tpf) {
        street.update(tpf);
    }
}
