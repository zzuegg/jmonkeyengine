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
package com.jme3.water.ocean;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Triangle;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class HullVolumeTest {

    /**
     * An open box of planks, 2 wide, 1 high and 6 long
     */
    private static Node createBoat() {
        Node boat = new Node("boat");
        addPlank(boat, 0f, 0.05f, 0f, 1f, 0.05f, 3f);
        addPlank(boat, -0.95f, 0.5f, 0f, 0.05f, 0.5f, 3f);
        addPlank(boat, 0.95f, 0.5f, 0f, 0.05f, 0.5f, 3f);
        addPlank(boat, 0f, 0.5f, -2.95f, 1f, 0.5f, 0.05f);
        addPlank(boat, 0f, 0.5f, 2.95f, 1f, 0.5f, 0.05f);
        return boat;
    }

    private static void addPlank(Node boat, float x, float y, float z, float dx, float dy, float dz) {
        Geometry plank = new Geometry("plank", new Box(dx, dy, dz));
        plank.setLocalTranslation(x, y, z);
        boat.attachChild(plank);
    }

    /**
     * Returns the volume of a closed mesh, positive if its triangles face outward.
     */
    private static float volumeOf(Mesh mesh) {
        float sum = 0f;
        Triangle triangle = new Triangle();
        for (int i = 0; i < mesh.getTriangleCount(); i++) {
            mesh.getTriangle(i, triangle);
            sum += triangle.get1().dot(triangle.get2().cross(triangle.get3())) / 6f;
        }
        return sum;
    }

    /**
     * The sum of all areas times their directions is 0 for a closed mesh.
     */
    private static void verifyClosed(Mesh mesh) {
        Vector3f sum = new Vector3f();
        Triangle triangle = new Triangle();
        for (int i = 0; i < mesh.getTriangleCount(); i++) {
            mesh.getTriangle(i, triangle);
            Vector3f side = triangle.get2().subtract(triangle.get1());
            sum.addLocal(side.cross(triangle.get3().subtract(triangle.get1())));
        }
        Assertions.assertEquals(0f, sum.length(), 1e-3f);
    }

    private static void verifyBounds(Geometry volume, Vector3f min, Vector3f max, float plank) {
        BoundingBox box = (BoundingBox) volume.getMesh().getBound();
        Vector3f actualMin = box.getMin(null);
        Vector3f actualMax = box.getMax(null);
        for (int axis = 0; axis < 3; axis++) {
            // Inside the outer side of the planks and outside the inner side
            Assertions.assertTrue(actualMin.get(axis) >= min.get(axis) - 1e-4f
                    && actualMin.get(axis) < min.get(axis) + plank, "min " + actualMin);
            Assertions.assertTrue(actualMax.get(axis) <= max.get(axis) + 1e-4f
                    && actualMax.get(axis) > max.get(axis) - plank, "max " + actualMax);
        }
    }

    @Test
    public void fillsTheHull() {
        Node boat = createBoat();
        Geometry volume = HullVolume.attachTo(boat);
        Assertions.assertSame(boat, volume.getParent());
        verifyClosed(volume.getMesh());
        verifyBounds(volume, new Vector3f(-1f, 0f, -3f), new Vector3f(1f, 1f, 3f), 0.1f);
        Assertions.assertEquals(12f, volumeOf(volume.getMesh()), 0.6f);
    }

    @Test
    public void followsTheTransformsInsideTheModel() {
        Node hull = createBoat();
        hull.setLocalRotation(new Quaternion().fromAngles(0f, FastMath.HALF_PI, 0f));
        hull.setLocalScale(2f);
        hull.setLocalTranslation(10f, 0f, 0f);
        Node boat = new Node("model");
        boat.attachChild(hull);
        // The place of the boat itself makes no difference.
        boat.setLocalTranslation(5f, 5f, 5f);
        Geometry volume = HullVolume.attachTo(boat);
        verifyClosed(volume.getMesh());
        verifyBounds(volume, new Vector3f(4f, 0f, -2f), new Vector3f(16f, 2f, 2f), 0.2f);
        Assertions.assertEquals(96f, volumeOf(volume.getMesh()), 5f);
    }

    @Test
    public void endsAtTheTop() {
        Node boat = createBoat();
        addPlank(boat, 0f, 3f, 0f, 4f, 1f, 0.1f);
        Geometry volume = HullVolume.attachTo(boat, 1f);
        verifyClosed(volume.getMesh());
        verifyBounds(volume, new Vector3f(-1f, 0f, -3f), new Vector3f(1f, 1f, 3f), 0.1f);
    }

    @Test
    public void rejectsWhatHasNoHull() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> HullVolume.attachTo(new Node("empty")));
        Assertions.assertThrows(IllegalArgumentException.class, () -> HullVolume.attachTo(createBoat(), -1f));
    }
}
