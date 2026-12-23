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
package com.jme3.material;

import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.shader.Shader;
import com.jme3.shader.Uniform;
import com.jme3.shader.VarType;
import com.jme3.system.NullRenderer;
import com.jme3.system.TestUtil;
import com.jme3.system.Timer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Uniforms that already have the right value are not set again for the next
 * object. These tests draw a scene twice: once as usual, and once with a
 * renderer that forgets all uniforms before each object. The shaders must get
 * the same values.
 */
public class RememberedUniformsTest {

    private static final String LIGHTING = "Common/MatDefs/Light/Lighting.j3md";
    private static final String PBR = "Common/MatDefs/Light/PBRLighting.j3md";

    /**
     * Records the uniforms of each draw call.
     */
    private static class Recorder extends NullRenderer {

        private final List<Map<String, String>> draws = new ArrayList<>();
        private Shader shader;

        @Override
        public void setShader(Shader shader) {
            this.shader = shader;
        }

        @Override
        public void renderMesh(Mesh mesh, int lod, int count, VertexBuffer[] instanceData) {
            Map<String, String> values = new TreeMap<>();
            for (Uniform uniform : shader.getUniformMap().values()) {
                String value = describe(uniform);
                if (value.matches(".*([1-9]|true).*")) { // zero is the same as never set
                    values.put(uniform.getName(), value);
                }
            }
            draws.add(values);
        }

        private static String describe(Uniform uniform) {
            FloatBuffer data = uniform.getMultiData();
            if (data == null) {
                Object value = uniform.getValue();
                return String.valueOf(value);
            }
            float[] array = new float[data.limit()];
            data.duplicate().get(array);
            for (int i = 0; i < array.length; i++) {
                array[i] += 0f; // no negative zero
            }
            return Arrays.toString(array);
        }
    }

    private static class FixedTimer extends Timer {

        @Override
        public long getTime() {
            return 3L;
        }

        @Override
        public long getResolution() {
            return 1L;
        }

        @Override
        public float getFrameRate() {
            return 50f;
        }

        @Override
        public float getTimePerFrame() {
            return 0.02f;
        }

        @Override
        public void update() {
        }

        @Override
        public void reset() {
        }
    }

    /**
     * What the tests change between two objects
     */
    private static class Scene {

        final boolean forget;
        final Recorder renderer = new Recorder();
        final RenderManager[] renderManagers = {new RenderManager(renderer), new RenderManager(renderer)};
        final Node root = new Node("Root");
        final Material[] materials = new Material[2];
        final Geometry[] geometries = new Geometry[3];
        final AmbientLight ambient = new AmbientLight(new ColorRGBA(0.1f, 0.1f, 0.2f, 1f));
        final DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -2f, -3f).normalizeLocal());
        final PointLight lamp = new PointLight(new Vector3f(1f, 2f, 3f), ColorRGBA.Yellow.clone(), 50f);
        final SpotLight spot = new SpotLight();
        final MatParamOverride override = new MatParamOverride(VarType.Float, "AlphaDiscardThreshold", 0.25f);

        Scene(String materialDef, LightMode lightMode, boolean forget) {
            this.forget = forget;
            for (int i = 0; i < renderManagers.length; i++) {
                renderManagers[i].setTimer(new FixedTimer());
                renderManagers[i].setPreferredLightMode(lightMode);
                renderManagers[i].setSinglePassLightBatchSize(2);
                Camera camera = new Camera(640, 480);
                camera.setFrustumPerspective(45f + i, 1.3f, 0.1f + i, 1000f);
                camera.setLocation(new Vector3f(i, 0f, 20f));
                camera.lookAt(new Vector3f(0f, i, 0f), Vector3f.UNIT_Y);
                camera.update();
                renderManagers[i].setCamera(camera, false);
            }
            Material material = new Material(TestUtil.createAssetManager(), materialDef);
            for (int i = 0; i < materials.length; i++) {
                materials[i] = material.clone();
            }
            for (int i = 0; i < geometries.length; i++) {
                geometries[i] = new Geometry("Box " + i, new Box(1f, 1f, 1f));
                geometries[i].setLocalTranslation(i, 0f, -i);
                geometries[i].setMaterial(materials[i / 2]);
                root.attachChild(geometries[i]);
            }
            root.addLight(ambient);
            root.addLight(sun);
            root.addLight(lamp);
            root.addLight(spot);
        }

        void draw(int geometry) {
            draw(0, geometry);
        }

        void draw(int renderManager, int index) {
            root.updateGeometricState();
            Geometry geometry = geometries[index];
            Technique technique = geometry.getMaterial().getActiveTechnique();
            if (forget && renderer.shader != null) {
                forget(renderer.shader);
            }
            if (forget && technique == null) {
                geometry.getMaterial().preload(renderManagers[renderManager], geometry);
                forget(renderer.shader);
            }
            renderManagers[renderManager].renderGeometry(geometry);
        }

        private void forget(Shader shader) {
            for (Uniform uniform : shader.getUniformMap().values()) {
                uniform.clearValue();
            }
            shader.resetLocations();
        }

        Map<String, String> last() {
            return renderer.draws.get(renderer.draws.size() - 1);
        }
    }

    private interface Steps {

        void run(Scene scene);
    }

    /**
     * Runs the steps with and without memory.
     *
     * @return the scene with memory
     */
    private static Scene compare(String materialDef, LightMode lightMode, Steps steps) {
        Scene usual = new Scene(materialDef, lightMode, false);
        steps.run(usual);
        Scene forgetful = new Scene(materialDef, lightMode, true);
        steps.run(forgetful);
        assertTrue(usual.renderer.draws.size() > 1);
        assertEquals(forgetful.renderer.draws.size(), usual.renderer.draws.size());
        for (int i = 0; i < usual.renderer.draws.size(); i++) {
            assertEquals(forgetful.renderer.draws.get(i), usual.renderer.draws.get(i), "draw call " + i);
        }
        return usual;
    }

    private static Scene compare(Steps steps) {
        return compare(LIGHTING, LightMode.SinglePass, steps);
    }

    @Test
    public void testTwoCamerasInOneFrame() {
        Scene scene = compare(s -> {
            s.draw(0, 0);
            s.draw(1, 0);
            s.draw(0, 1);
            s.draw(0, 0);
            Camera other = s.renderManagers[1].getCurrentCamera();
            s.renderManagers[0].setCamera(other, false);
            s.draw(0, 0);
        });
        List<Map<String, String>> draws = scene.renderer.draws;
        int passes = draws.size() / 5;
        assertNotEquals(draws.get(0).get("g_LightData"), draws.get(passes).get("g_LightData"));
        assertEquals(draws.get(0), draws.get(3 * passes));
        assertEquals(draws.get(passes), draws.get(4 * passes));
    }

    @Test
    public void testTwoMaterialsWithOneShader() {
        Scene scene = compare(s -> {
            s.materials[0].setFloat("Shininess", 5f);
            s.materials[1].setFloat("Shininess", 9f);
            s.materials[1].setFloat("ParallaxHeight", 0.5f);
            for (int i : new int[] {0, 1, 2, 0, 2, 2, 1}) {
                s.draw(i);
            }
        });
        assertEquals("5.0", scene.last().get("m_Shininess"));
        assertEquals("0.05", scene.last().get("m_ParallaxHeight")); // the default
    }

    @Test
    public void testParameterIsChanged() {
        Scene scene = compare(s -> {
            s.materials[0].setFloat("Shininess", 5f);
            s.draw(0);
            s.materials[0].setFloat("Shininess", 6f);
            s.draw(0);
            s.materials[0].getParam("Shininess").setValue(7f);
            s.draw(1);
        });
        assertEquals("7.0", scene.last().get("m_Shininess"));
    }

    @Test
    public void testParameterIsPutIntoTheMap() {
        Scene scene = compare(s -> {
            s.materials[0].setFloat("Shininess", 5f);
            s.draw(0);
            MatParam param = new MatParam(VarType.Float, "Shininess", 8f);
            s.materials[0].getParamsMap().put("Shininess", param);
            s.draw(0);
            param.setValue(9f);
            s.draw(0);
        });
        assertEquals("9.0", scene.last().get("m_Shininess"));
    }

    @Test
    public void testParameterIsPutBackIntoTheMap() {
        Scene scene = compare(s -> {
            s.materials[0].setFloat("Shininess", 5f);
            s.draw(0);
            MatParam original = s.materials[0].getParam("Shininess");
            s.materials[0].getParamsMap().put("Shininess", new MatParam(VarType.Float, "Shininess", 8f));
            s.draw(0);
            s.materials[0].getParamsMap().put("Shininess", original);
            s.draw(0);
        });
        assertEquals("5.0", scene.last().get("m_Shininess"));
    }

    @Test
    public void testDefineIsAddedAfterTheFirstUse() {
        Scene scene = new Scene(LIGHTING, LightMode.SinglePass, false);
        scene.draw(0);
        Shader shader = scene.renderer.shader;
        TechniqueDef def = scene.materials[0].getActiveTechnique().getDef();
        def.addShaderUnmappedDefine("ADDED_LATER", VarType.Boolean);
        scene.materials[1] = scene.materials[0].clone();
        scene.geometries[2].setMaterial(scene.materials[1]);
        scene.draw(2);
        Shader newShader = scene.renderer.shader;
        assertNotSame(shader, newShader);
        scene.draw(0);
        assertSame(shader, scene.renderer.shader);
        scene.draw(2);
        assertSame(newShader, scene.renderer.shader);
    }

    @Test
    public void testParameterIsCleared() {
        Scene scene = compare(s -> {
            s.materials[0].setFloat("Shininess", 5f);
            s.draw(0);
            s.materials[0].clearParam("Shininess"); // has a default in the definition
            s.materials[0].setFloat("ParallaxHeight", 0.5f);
            s.draw(0);
            s.materials[0].clearParam("ParallaxHeight");
            s.draw(1);
        });
        assertNull(scene.last().get("m_Shininess"));
        assertNull(scene.last().get("m_ParallaxHeight"));
    }

    @Test
    public void testValueIsChangedInPlace() {
        Scene scene = compare(s -> {
            ColorRGBA color = new ColorRGBA(1f, 0f, 0f, 1f);
            Vector3f vector = new Vector3f(1f, 2f, 3f);
            s.materials[0].setColor("Diffuse", color);
            s.materials[0].setVector3("FresnelParams", vector);
            s.draw(0);
            color.set(0f, 1f, 0f, 1f);
            vector.set(3f, 2f, 1f);
            s.draw(0);
            color.set(0f, 0f, 1f, 1f);
            s.materials[0].setColor("Diffuse", color);
            vector.set(4f, 5f, 6f);
            s.materials[0].setVector3("FresnelParams", vector);
            s.draw(1);
        });
        assertEquals(new ColorRGBA(0f, 0f, 1f, 1f).toString(), scene.last().get("m_Diffuse"));
        assertEquals(new Vector3f(4f, 5f, 6f).toString(), scene.last().get("m_FresnelParams"));
    }

    @Test
    public void testUniformIsWrittenBetweenObjects() {
        compare(s -> {
            s.materials[0].setFloat("Shininess", 5f);
            s.draw(0);
            Shader shader = s.renderer.shader;
            shader.getUniform("m_Shininess").setValue(VarType.Float, 1f);
            shader.getUniform("m_ParallaxHeight").setValue(VarType.Float, 2f);
            shader.getUniform("g_LightData").setVector4InArray(1f, 2f, 3f, 4f, 0);
            shader.getUniform("g_ViewMatrix").setValue(VarType.Matrix4, new Matrix4f());
            shader.getUniform("g_CameraPosition").clearValue();
            s.draw(1);
        });
    }

    @Test
    public void testOverrides() {
        Scene scene = compare(s -> {
            s.materials[0].setFloat("AlphaDiscardThreshold", 0.5f);
            s.draw(0);
            s.geometries[1].addMatParamOverride(s.override);
            s.draw(1);
            s.draw(0);
            s.renderManagers[0].addForcedMatParam(new MatParamOverride(VarType.Float, "Shininess", 3f));
            s.draw(0);
            s.renderManagers[0].addForcedMatParam(new MatParamOverride(VarType.Float, "Shininess", null));
            s.draw(0);
            s.renderManagers[0].getForcedMatParams().clear();
            s.draw(0);
            s.override.setValue(0.75f);
            s.draw(1);
            s.override.setEnabled(false);
            s.draw(1);
            s.override.setEnabled(true);
            s.draw(1);
            MatParamOverride color = new MatParamOverride(VarType.Vector4, "Diffuse", new ColorRGBA(1f, 0f, 0f, 1f));
            s.geometries[1].addMatParamOverride(color);
            s.draw(1);
            ((ColorRGBA) color.getValue()).g = 1f;
            s.draw(1);
        });
        assertEquals(ColorRGBA.Yellow.toString(), scene.last().get("m_Diffuse"));
        assertEquals("0.75", scene.last().get("m_AlphaDiscardThreshold"));
    }

    @Test
    public void testLightsAreChangedInPlace() {
        for (LightMode mode : new LightMode[] {LightMode.SinglePass, LightMode.MultiPass}) {
            changeLights(LIGHTING, mode);
        }
        changeLights(PBR, LightMode.SinglePass);
    }

    private void changeLights(String materialDef, LightMode mode) {
        Scene scene = compare(materialDef, mode, s -> {
            s.draw(0);
            s.draw(1);
            s.sun.getColor().set(0.5f, 0.4f, 0.3f, 1f);
            s.draw(1);
            s.lamp.getPosition().set(-1f, 0f, 1f);
            s.draw(1);
            s.lamp.setRadius(30f);
            s.draw(1);
            s.spot.setSpotOuterAngle(0.6f);
            s.spot.getDirection().set(Vector3f.UNIT_X);
            s.draw(1);
            s.ambient.getColor().set(ColorRGBA.Red);
            s.draw(1);
            s.root.removeLight(s.sun);
            s.draw(1);
            s.lamp.setEnabled(false);
            s.draw(1);
        });
        assertTrue(scene.renderer.draws.size() > 9, "several passes for each object");
    }

    /**
     * The renderer does this when the window is created again and when the
     * sources of a shader have changed.
     */
    @Test
    public void testShaderIsCreatedAgain() {
        compare(s -> {
            s.draw(0);
            Shader shader = s.renderer.shader;
            shader.resetObject();
            for (Uniform uniform : shader.getUniformMap().values()) {
                assertTrue(uniform.isUpdateNeeded());
                if (uniform.getName().equals("g_ViewMatrix") || uniform.getName().equals("g_LightData")) {
                    uniform.setLocation(-1); // the first program doesn't use it, so the value is ignored
                }
            }
            s.materials[0].setFloat("Shininess", 7f);
            s.sun.setColor(ColorRGBA.Red);
            if (!s.forget) {
                s.draw(1);
                s.renderer.draws.remove(s.renderer.draws.size() - 1);
                s.renderer.draws.remove(s.renderer.draws.size() - 1);
            }
            shader.resetObject();
            s.draw(1);
        });
    }

    @Test
    public void testNewShaderAfterDefinesChanged() {
        compare(s -> {
            s.draw(0);
            s.materials[0].setBoolean("VertexLighting", true);
            s.draw(0);
            s.materials[0].setBoolean("VertexLighting", false);
            s.draw(0);
            s.draw(2);
            s.renderManagers[0].setSinglePassLightBatchSize(4);
            s.draw(0);
            s.renderManagers[0].setSinglePassLightBatchSize(2);
            s.draw(0);
        });
    }

    @Test
    public void testShaderIsNotTouchedWithoutChanges() {
        Scene scene = new Scene(LIGHTING, LightMode.SinglePass, false);
        scene.root.removeLight(scene.spot); // so that one pass is enough
        scene.draw(0);
        Shader shader = scene.renderer.shader;
        int lights = shader.getUniform("g_LightData").getChangeCount();
        int parameters = shader.getParameterChangeCount();
        shader.getUniform("m_Shininess").clearSetByCurrentMaterial();
        scene.draw(1);
        assertEquals(parameters, shader.getParameterChangeCount());
        assertEquals(lights, shader.getUniform("g_LightData").getChangeCount());
        assertFalse(shader.getUniform("m_Shininess").isSetByCurrentMaterial());
    }

    /**
     * Mixes many changes, to find combinations that the other tests don't have.
     */
    @Test
    public void testRandomChanges() {
        for (int seed = 0; seed < 20; seed++) {
            for (LightMode mode : new LightMode[] {LightMode.SinglePass, LightMode.MultiPass}) {
                int s = seed;
                compare(LIGHTING, mode, scene -> changeRandomly(scene, new Random(s)));
            }
            int s = seed;
            compare(PBR, LightMode.SinglePass, scene -> changeRandomly(scene, new Random(s)));
        }
    }

    private static void changeRandomly(Scene scene, Random random) {
        boolean pbr = scene.materials[0].getMaterialDef().getMaterialParam("Metallic") != null;
        String floatName = pbr ? "Metallic" : "Shininess";
        String colorName = pbr ? "BaseColor" : "Diffuse";
        for (int i = 0; i < 100; i++) {
            Material material = scene.materials[random.nextInt(2)];
            float value = random.nextInt(4);
            switch (random.nextInt(16)) {
                case 0:
                    material.setFloat(floatName, value);
                    break;
                case 1:
                    material.clearParam(floatName);
                    break;
                case 2:
                    material.setColor(colorName, new ColorRGBA(value, 0f, 0f, 1f));
                    break;
                case 3:
                    MatParam color = material.getParam(colorName);
                    if (color != null) {
                        ((ColorRGBA) color.getValue()).g = value;
                    }
                    break;
                case 4:
                    material.clearParam(colorName);
                    break;
                case 5:
                    scene.renderManagers[random.nextInt(2)].addForcedMatParam(
                            new MatParamOverride(VarType.Float, floatName, value));
                    break;
                case 6:
                    scene.renderManagers[random.nextInt(2)].getForcedMatParams().clear();
                    break;
                case 7:
                    scene.geometries[random.nextInt(3)].addMatParamOverride(scene.override);
                    break;
                case 8:
                    scene.geometries[random.nextInt(3)].clearMatParamOverrides();
                    break;
                case 9:
                    scene.lamp.getPosition().x = value;
                    break;
                case 10:
                    scene.sun.setEnabled(value > 1f);
                    break;
                case 11:
                    RenderManager renderManager = scene.renderManagers[random.nextInt(2)];
                    renderManager.getCurrentCamera().setLocation(new Vector3f(value, 0f, 20f));
                    renderManager.getCurrentCamera().update();
                    renderManager.setCamera(renderManager.getCurrentCamera(), false);
                    break;
                default:
                    break;
            }
            scene.draw(random.nextInt(2), random.nextInt(3));
        }
    }
}
