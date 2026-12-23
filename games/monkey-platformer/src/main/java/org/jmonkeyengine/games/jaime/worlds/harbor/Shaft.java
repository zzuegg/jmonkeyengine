package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;

/** A beam of light in the air: one strip that always turns its flat side to the camera, bright in the middle. */
final class Shaft {

    private static final int STEPS = 8;
    private static final int ACROSS = 6;

    private final Geometry geometry;
    private final Material material;

    Shaft(AssetManager assets, float narrow, float wide) {
        int n = (STEPS + 1) * (ACROSS + 1);
        float[] pos = new float[n * 3];
        float[] color = new float[n * 4];
        int[] index = new int[STEPS * ACROSS * 6];
        int k = 0;
        for (int i = 0; i <= STEPS; i++) {
            float along = i / (float) STEPS;
            for (int j = 0; j <= ACROSS; j++) {
                float side = 2f * j / ACROSS - 1;
                pos[k * 3] = side * (narrow + (wide - narrow) * along);
                pos[k * 3 + 2] = along;
                float bright = (1 - side * side) * (1 - side * side) * (1 - along) * Math.min(1, i);
                color[k * 4] = color[k * 4 + 1] = color[k * 4 + 2] = bright;
                color[k * 4 + 3] = 1;
                k++;
            }
        }
        k = 0;
        for (int i = 0; i < STEPS; i++) {
            for (int j = 0; j < ACROSS; j++) {
                int a = i * (ACROSS + 1) + j;
                int b = a + ACROSS + 1;
                for (int v : new int[] {a, a + 1, b + 1, a, b + 1, b}) {
                    index[k++] = v;
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, pos);
        mesh.setBuffer(VertexBuffer.Type.Color, 4, color);
        mesh.setBuffer(VertexBuffer.Type.Index, 3, index);
        mesh.updateBound();
        geometry = new Geometry("Shaft", mesh);
        material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setBoolean("VertexColor", true);
        material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Additive);
        material.getAdditionalRenderState().setDepthWrite(false);
        material.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        geometry.setMaterial(material);
        geometry.setQueueBucket(RenderQueue.Bucket.Transparent);
        geometry.setShadowMode(RenderQueue.ShadowMode.Off);
        geometry.setCullHint(Spatial.CullHint.Always);
    }

    Geometry getGeometry() {
        return geometry;
    }

    /** Shows it from one place in a direction. Its parent has to be at the origin of the world. */
    void show(Vector3f from, Vector3f direction, float length, ColorRGBA color, Vector3f camera) {
        boolean visible = length > .1f && color.r > .001f;
        geometry.setCullHint(visible ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        if (!visible) {
            return;
        }
        Vector3f side = direction.cross(camera.subtract(from));
        if (side.lengthSquared() < FastMath.FLT_EPSILON) {
            side.set(Vector3f.UNIT_X);
        }
        side.normalizeLocal();
        geometry.setLocalTranslation(from);
        geometry.setLocalRotation(new Quaternion().fromAxes(side, direction.cross(side), direction));
        geometry.setLocalScale(1, 1, length);
        material.setColor("Color", color);
    }
}
