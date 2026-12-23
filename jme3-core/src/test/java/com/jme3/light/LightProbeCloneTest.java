/*
 * Copyright (c) 2009-2025 jMonkeyEngine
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
package com.jme3.light;

import com.jme3.light.LightProbe.AreaType;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * A copy of a light probe must not change the original.
 */
public class LightProbeCloneTest {

    @Test
    public void copyIsIndependent() {
        for (AreaType type : AreaType.values()) {
            LightProbe probe = new LightProbe();
            probe.setAreaType(type);
            probe.setPosition(new Vector3f(1f, 2f, 3f));
            probe.getArea().setRadius(4f);
            probe.setShCoeffs(new Vector3f[]{new Vector3f(5f, 6f, 7f)});
            Node node = new Node();
            node.addLight(probe);

            LightProbe[] copies = {probe.clone(), (LightProbe) node.clone(false).getLocalLightList().get(0)};
            for (LightProbe copy : copies) {
                assertEquals(type, copy.getAreaType());
                assertEquals(new Vector3f(1f, 2f, 3f), copy.getPosition());
                assertEquals(4f, copy.getArea().getRadius());
                assertEquals(new Vector3f(5f, 6f, 7f), copy.getShCoeffs()[0]);
                assertSame(probe.getPrefilteredEnvMap(), copy.getPrefilteredEnvMap());

                copy.setPosition(new Vector3f(9f, 9f, 9f));
                copy.getArea().setRadius(8f);
                copy.getShCoeffs()[0].set(0f, 0f, 0f);
                assertEquals(new Vector3f(1f, 2f, 3f), probe.getPosition());
                assertEquals(4f, probe.getArea().getRadius());
                assertEquals(1f, probe.getArea().getUniformMatrix().m03);
                assertEquals(new Vector3f(5f, 6f, 7f), probe.getShCoeffs()[0]);
            }
        }
    }
}
