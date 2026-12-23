/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.asset;

import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.TextureUnitException;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * The GPU data of one loaded asset, sent to the GPU in small steps.
 */
final class AssetUpload {

    /**
     * Holds Texture, VertexBuffer and Geometry. A geometry stands for the shader
     * of its material.
     */
    private final ArrayDeque<Object> steps = new ArrayDeque<>();
    private final int total;

    private AssetUpload(Object asset) {
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        collect(asset, visited);
        total = steps.size();
    }

    /**
     * Finds everything in an asset that has to be uploaded. Called on the
     * loading thread.
     *
     * @return the upload, or null if there is nothing to upload
     */
    static AssetUpload create(Object asset) {
        AssetUpload upload = new AssetUpload(asset);
        return upload.total == 0 ? null : upload;
    }

    private void collect(Object asset, Set<Object> visited) {
        if (asset instanceof Texture) {
            addTexture((Texture) asset, visited);
        } else if (asset instanceof Material) {
            addMaterial((Material) asset, visited);
        } else if (asset instanceof Mesh) {
            addMesh((Mesh) asset, visited);
        } else if (asset instanceof Spatial) {
            ((Spatial) asset).depthFirstTraversal(spatial -> {
                if (spatial instanceof Geometry) {
                    addGeometry((Geometry) spatial, visited);
                }
            });
        }
    }

    private void addTexture(Texture texture, Set<Object> visited) {
        Image image = texture.getImage();
        if (image != null && image.isUpdateNeeded() && size(image) > 0L && visited.add(image)) {
            steps.add(texture);
        }
    }

    private void addMaterial(Material material, Set<Object> visited) {
        if (!visited.add(material)) {
            return;
        }
        for (MatParam param : material.getParams()) {
            if (param.getValue() instanceof Texture) {
                addTexture((Texture) param.getValue(), visited);
            }
        }
    }

    private void addMesh(Mesh mesh, Set<Object> visited) {
        if (!visited.add(mesh) || mesh.getVertexCount() == 0 || mesh.getTriangleCount() == 0) {
            return;
        }
        for (VertexBuffer buffer : mesh.getBufferList()) {
            addBuffer(buffer, visited);
        }
        for (int i = 0; i < mesh.getNumLodLevels(); i++) {
            addBuffer(mesh.getLodLevel(i), visited);
        }
    }

    private void addBuffer(VertexBuffer buffer, Set<Object> visited) {
        if (buffer.getData() != null && buffer.getUsage() != VertexBuffer.Usage.CpuOnly
                && buffer.isUpdateNeeded() && visited.add(buffer)) {
            steps.add(buffer);
        }
    }

    private void addGeometry(Geometry geometry, Set<Object> visited) {
        if (geometry.getMesh() != null) {
            addMesh(geometry.getMesh(), visited);
        }
        Material material = geometry.getMaterial();
        if (material != null) {
            boolean isNew = !visited.contains(material);
            addMaterial(material, visited);
            if (isNew && canPreloadShader(material)) {
                // Comes after the textures, because preloading a material
                // also uploads its textures.
                steps.add(geometry);
            }
        }
    }

    /**
     * Some shaders depend on the lights in the scene. They can't be prepared
     * before the asset is part of the scene.
     */
    private static boolean canPreloadShader(Material material) {
        if (material.getMaterialDef() == null) {
            return false;
        }
        List<TechniqueDef> techniques
                = material.getMaterialDef().getTechniqueDefs(TechniqueDef.DEFAULT_TECHNIQUE_NAME);
        if (techniques == null || techniques.isEmpty()) {
            return false;
        }
        for (TechniqueDef technique : techniques) {
            switch (technique.getLightMode()) {
                case Disable:
                case SinglePass:
                case MultiPass:
                    break;
                default:
                    return false;
            }
        }
        return true;
    }

    float getProgress() {
        synchronized (steps) {
            return 1f - (float) steps.size() / total;
        }
    }

    /**
     * @return true if everything has been uploaded
     */
    boolean isFinished() {
        synchronized (steps) {
            return steps.isEmpty();
        }
    }

    /**
     * Uploads the next texture or buffer, or prepares the next shader. Must be
     * called on the application thread.
     *
     * @return the number of bytes that were uploaded
     */
    long uploadNext(RenderManager renderManager) {
        Object step;
        synchronized (steps) {
            step = steps.poll();
        }
        if (step instanceof Texture) {
            Texture texture = (Texture) step;
            Image image = texture.getImage();
            // It may be in use already, e.g. by another copy of the model
            if (image == null || !image.isUpdateNeeded()) {
                return 0L;
            }
            long size = size(image);
            try {
                renderManager.getRenderer().setTexture(0, texture);
            } catch (TextureUnitException ex) {
                // There always is a first texture unit
                throw new IllegalStateException(ex);
            }
            return size;
        } else if (step instanceof VertexBuffer) {
            VertexBuffer buffer = (VertexBuffer) step;
            Buffer data = buffer.getData();
            if (data == null || !buffer.isUpdateNeeded()) {
                return 0L;
            }
            renderManager.getRenderer().updateBufferData(buffer);
            return (long) data.limit() * buffer.getFormat().getComponentSize();
        } else if (step instanceof Geometry) {
            Geometry geometry = (Geometry) step;
            if (geometry.getMaterial() != null) {
                geometry.getMaterial().preload(renderManager, geometry);
            }
        }
        return 0L;
    }

    private static long size(Image image) {
        long size = 0L;
        if (image.getData() != null) {
            for (ByteBuffer data : image.getData()) {
                if (data != null) {
                    size += data.limit();
                }
            }
        }
        return size;
    }
}
