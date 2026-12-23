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
package com.jme3.material;

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.CloneableSmartAsset;
import com.jme3.asset.ReloadableAsset;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.light.LightList;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.TextureUnitException;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.shader.*;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.shader.slang.SlangKey;
import com.jme3.shader.slang.SlangProgramMissingException;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureImage;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.ListMap;
import com.jme3.util.SafeArrayList;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * <code>Material</code> describes the rendering style for a given
 * {@link Geometry}.
 * <p>A material is essentially a list of {@link MatParam parameters},
 * those parameters map to uniforms which are defined in a shader.
 * Setting the parameters can modify the behavior of a
 * shader.
 * </p>
 *
 * @author Kirill Vainer
 */
public class Material implements CloneableSmartAsset, ReloadableAsset, Cloneable, Savable {

    // Version #2: Fixed issue with RenderState.apply*** flags not getting exported
    public static final int SAVABLE_VERSION = 2;
    private static final Logger logger = Logger.getLogger(Material.class.getName());

    private AssetKey<?> key;
    private String name;
    private MaterialDef def;
    /**
     * The version of the definition that this material is adapted to
     */
    private int defVersion;
    private ListMap<String, MatParam> paramValues = new ListMap<>();
    private Technique technique;
    private HashMap<String, Technique> techniques = new HashMap<>();
    private RenderState additionalState = null;
    private final RenderState mergedRenderState = new RenderState();
    private boolean transparent = false;
    private boolean receivesShadows = false;
    private int sortingId = -1;
    /**
     * The shader that has the parameters of this material, as they were when
     * {@link Shader#getParameterChangeCount()} returned appliedChangeCount. Null
     * if a parameter has changed since then, or if overrides were applied that
     * can change without notice.
     */
    private Shader appliedShader;
    private int appliedChangeCount;
    private int appliedParamCount;
    /**
     * The overrides that were applied, each followed by its value
     */
    private ArrayList<Object> appliedOverrides = new ArrayList<>();

    /**
     * Manages and tracks texture and buffer binding units for rendering.
     * Used internally by the Material class.
     */
    public static class BindUnits {
        /** The current texture unit counter. */
        public int textureUnit = 0;
        /** The current buffer unit counter. */
        public int bufferUnit = 0;
    }
    private BindUnits bindUnits = new BindUnits();

    private static final LightList NO_LIGHTS = new LightList(new Node());
    private static final SafeArrayList<MatParamOverride> NO_OVERRIDES = new SafeArrayList<>(MatParamOverride.class);

    /**
     * Constructs a new Material instance based on a provided MaterialDef.
     * The material's parameters will be initialized with default values from the definition.
     *
     * @param def The material definition to use (cannot be null).
     * @throws IllegalArgumentException if def is null.
     */
    public Material(MaterialDef def) {
        if (def == null) {
            throw new IllegalArgumentException("Material definition cannot be null");
        }
        this.def = def;
        this.defVersion = def.getVersion();

        // Load default values from definition (if any)
        for (MatParam param : def.getMaterialParams()) {
            if (param.getValue() != null) {
                setParam(param.getName(), param.getVarType(), param.getValue());
            }
        }
    }

    /**
     * Constructs a new Material by loading its MaterialDef from the asset manager.
     *
     * @param assetManager The asset manager to load the MaterialDef from.
     * @param defName      The asset path of the .j3md file.
     */
    public Material(AssetManager assetManager, String defName) {
        this(assetManager.loadAsset(new AssetKey<MaterialDef>(defName)));
    }

    /**
     * For serialization only. Do not use.
     */
    public Material() {
    }

    /**
     * Returns the asset key name of the asset from which this material was loaded.
     * <p>This value will be null unless this material was loaded from a .j3m file.</p>
     *
     * @return Asset key name of the .j3m file, or null if not loaded from a file.
     */
    public String getAssetName() {
        return key != null ? key.getName() : null;
    }

    /**
     * Returns the user-defined name of the material.
     * This name is distinct from the asset name and may be null or not unique.
     *
     * @return The name of the material, or null.
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the user-defined name of the material.
     * The name is not the same as the asset name.
     * It can be null, and there is no guarantee of its uniqueness.
     *
     * @param name The name of the material.
     */
    public void setName(String name) {
        this.name = name;
    }

    @Override
    public void setKey(AssetKey key) {
        this.key = key;
    }

    @Override
    public AssetKey getKey() {
        return key;
    }

    /**
     * Returns the sorting ID or sorting index for this material.
     *
     * <p>The sorting ID is used internally by the system to sort rendering
     * of geometries. It sorted to reduce shader switches, if the shaders
     * are equal, then it is sorted by textures.
     *
     * @return The sorting ID used for sorting geometries for rendering.
     */
    public int getSortId() {
        if (sortingId == -1 && technique != null) {
            sortingId = technique.getSortId() << 16;
            int texturesSortId = 17;
            for (int i = 0; i < paramValues.size(); i++) {
                MatParam param = paramValues.getValue(i);
                if (!param.getVarType().isTextureType()) {
                    continue;
                }
                Texture texture = (Texture) param.getValue();
                if (texture == null) {
                    continue;
                }
                Image image = texture.getImage();
                if (image == null) {
                    continue;
                }
                int textureId = image.getId();
                if (textureId == -1) {
                    textureId = 0;
                }
                texturesSortId = texturesSortId * 23 + textureId;
            }
            sortingId |= texturesSortId & 0xFFFF;
        }
        return sortingId;
    }

    /**
     * Clones this material. The result is returned.
     */
    @Override
    public Material clone() {
        try {
            Material mat = (Material) super.clone();

            if (additionalState != null) {
                mat.additionalState = additionalState.clone();
            }
            mat.technique = null;
            mat.techniques = new HashMap<String, Technique>();

            mat.paramValues = new ListMap<String, MatParam>();
            for (int i = 0; i < paramValues.size(); i++) {
                Map.Entry<String, MatParam> entry = paramValues.getEntry(i);
                mat.putParam(entry.getKey(), entry.getValue().clone());
            }

            mat.sortingId = -1;
            mat.appliedShader = null;
            mat.appliedOverrides = new ArrayList<>();
            
            return mat;
        } catch (CloneNotSupportedException ex) {
            throw new AssertionError(ex);
        }
    }

    /**
     * Compares two materials for content equality.
     * This methods compare definition, parameters, additional render states.
     * Since materials are mutable objects, implementing equals() properly is not possible,
     * hence the name contentEquals().
     *
     * @param otherObj the material to compare to this material
     * @return true if the materials are equal.
     */
    public boolean contentEquals(Object otherObj) {
        if (!(otherObj instanceof Material)) {
            return false;
        }

        Material other = (Material) otherObj;

        // Early exit if the material are the same object
        if (this == other) {
            return true;
        }

        // Check material definition
        if (this.getMaterialDef() != other.getMaterialDef()) {
            return false;
        }

        // Early exit if the size of the params is different
        if (this.paramValues.size() != other.paramValues.size()) {
            return false;
        }

        // Checking technique
        if (this.technique != null || other.technique != null) {
            // Techniques are considered equal if their names are the same
            // E.g. if user chose custom technique for one material but
            // uses default technique for other material, the materials
            // are not equal.
            String thisDefName = this.technique != null
                    ? this.technique.getDef().getName()
                    : TechniqueDef.DEFAULT_TECHNIQUE_NAME;

            String otherDefName = other.technique != null
                    ? other.technique.getDef().getName()
                    : TechniqueDef.DEFAULT_TECHNIQUE_NAME;

            if (!thisDefName.equals(otherDefName)) {
                return false;
            }
        }

        // Comparing parameters
        for (String paramKey : paramValues.keySet()) {
            MatParam thisParam = this.getParam(paramKey);
            MatParam otherParam = other.getParam(paramKey);

            // This param does not exist in compared mat
            if (otherParam == null) {
                return false;
            }

            if (!otherParam.equals(thisParam)) {
                return false;
            }
        }

        // Comparing additional render states
        if (additionalState == null) {
            if (other.additionalState != null) {
                return false;
            }
        } else {
            if (!additionalState.equals(other.additionalState)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Works like {@link Object#hashCode() } except it may change together with the material as the material is mutable by definition.
     * 
     * @return value for use in hashing
     */
    public int contentHashCode() {
        int hash = 7;
        hash = 29 * hash + (this.def != null ? this.def.hashCode() : 0);
        hash = 29 * hash + (this.paramValues != null ? this.paramValues.hashCode() : 0);
        hash = 29 * hash + (this.technique != null ? this.technique.getDef().getName().hashCode() : 0);
        hash = 29 * hash + (this.additionalState != null ? this.additionalState.contentHashCode() : 0);
        return hash;
    }

    /**
     * Returns the currently active technique.
     * <p>
     * The technique is selected automatically by the {@link RenderManager}
     * based on system capabilities. Users may select their own
     * technique by using
     * {@link #selectTechnique(java.lang.String, com.jme3.renderer.RenderManager) }.
     *
     * @return the currently active technique.
     *
     * @see #selectTechnique(java.lang.String, com.jme3.renderer.RenderManager)
     */
    public Technique getActiveTechnique() {
        return technique;
    }

    /**
     * Check if the transparent value marker is set on this material.
     * @return True if the transparent value marker is set on this material.
     * @see #setTransparent(boolean)
     */
    public boolean isTransparent() {
        return transparent;
    }

    /**
     * Set the transparent value marker.
     *
     * <p>This value is merely a marker, by itself it does nothing.
     * Generally model loaders will use this marker to indicate further
     * up that the material is transparent and therefore any geometries
     * using it should be put into the {@link Bucket#Transparent transparent
     * bucket}.
     *
     * @param transparent the transparent value marker.
     */
    public void setTransparent(boolean transparent) {
        this.transparent = transparent;
    }

    /**
     * Check if the material should receive shadows or not.
     *
     * @return True if the material should receive shadows.
     *
     * @see Material#setReceivesShadows(boolean)
     */
    public boolean isReceivesShadows() {
        return receivesShadows;
    }

    /**
     * Set if the material should receive shadows or not.
     *
     * <p>This value is merely a marker, by itself it does nothing.
     * Generally model loaders will use this marker to indicate
     * the material should receive shadows and therefore any
     * geometries using it should have {@link com.jme3.renderer.queue.RenderQueue.ShadowMode#Receive} set
     * on them.
     *
     * @param receivesShadows if the material should receive shadows or not.
     */
    public void setReceivesShadows(boolean receivesShadows) {
        this.receivesShadows = receivesShadows;
    }

    /**
     * Acquire the additional {@link RenderState render state} to apply
     * for this material.
     *
     * <p>The first call to this method will create an additional render
     * state which can be modified by the user to apply any render
     * states in addition to the ones used by the renderer. Only render
     * states which are modified in the additional render state will be applied.
     *
     * @return The additional render state.
     */
    public RenderState getAdditionalRenderState() {
        if (additionalState == null) {
            additionalState = RenderState.ADDITIONAL.clone();
        }
        return additionalState;
    }

    /**
     * Get the material definition (.j3md file info) that <code>this</code>
     * material is implementing.
     *
     * @return the material definition this material implements.
     */
    public MaterialDef getMaterialDef() {
        return def;
    }

    /**
     * Returns the parameter set on this material with the given name,
     * returns <code>null</code> if the parameter is not set.
     *
     * @param name The parameter name to look up.
     * @return The MatParam if set, or null if not set.
     */
    public MatParam getParam(String name) {
        return paramValues.get(name);
    }

    /**
     * Returns the current parameter's value.
     *
     * @param <T> the expected type of the parameter value
     * @param name the parameter name to look up.
     * @return current value or null if the parameter wasn't set.
     */
    @SuppressWarnings("unchecked")
    public <T> T getParamValue(final String name) {
        final MatParam param = paramValues.get(name);
        return param == null ? null : (T) param.getValue();
    }

    /**
     * Returns the texture parameter set on this material with the given name,
     * returns <code>null</code> if the parameter is not set.
     *
     * @param name The parameter name to look up.
     * @return The MatParamTexture if set, or null if not set.
     */
    public MatParamTexture getTextureParam(String name) {
        MatParam param = paramValues.get(name);
        if (param instanceof MatParamTexture) {
            return (MatParamTexture) param;
        }
        return null;
    }
    
    /**
     * Returns a collection of all parameters set on this material.
     *
     * @return a collection of all parameters set on this material.
     *
     * @see #setParam(java.lang.String, com.jme3.shader.VarType, java.lang.Object)
     */
    public Collection<MatParam> getParams() {
        return paramValues.values();
    }

    /**
     * Returns the ListMap of all parameters set on this material.
     *
     * @return a ListMap of all parameters set on this material.
     *
     * @see #setParam(java.lang.String, com.jme3.shader.VarType, java.lang.Object)
     */
    public ListMap<String, MatParam> getParamsMap() {
        return paramValues;
    }

    private void putParam(String name, MatParam param) {
        param.setOwner(this);
        paramValues.put(name, param);
        parameterChanged();
    }

    /**
     * Must be called whenever a parameter was added or removed, or has a new value.
     */
    void parameterChanged() {
        appliedShader = null;
    }

    /**
     * Check if setting the parameter given the type and name is allowed.
     * @param type The type that the "set" function is designed to set
     * @param name The name of the parameter
     */
    private void checkSetParam(VarType type, String name) {
        MatParam paramDef = def.getMaterialParam(name);
        if (paramDef == null) {
            throw new IllegalArgumentException("Material parameter is not defined: " + name);
        }
        if (type != null && paramDef.getVarType() != type) {
            logger.log(Level.WARNING, "Material parameter being set: {0} with "
                    + "type {1} doesn''t match definition types {2}", new Object[]{name, type.name(), paramDef.getVarType()});
        }
    }

    /**
     * Pass a parameter to the material shader.
     *
     * @param name the name of the parameter defined in the material definition (.j3md)
     * @param type the type of the parameter {@link VarType}
     * @param value the value of the parameter
     */
    public void setParam(String name, VarType type, Object value) {
        checkSetParam(type, name);

        if (type.isTextureType()) {
            setTextureParam(name, type, (Texture)value);
        } else {
            MatParam val = getParam(name);
            if (val == null) {
                putParam(name, new MatParam(type, def.getMaterialParam(name), value));
            } else {
                val.setValue(value);
            }

            if (technique != null) {
                technique.notifyParamChanged(name, type, value);
            }
            if (type.isImageType()) {
                // recompute sort id
                sortingId = -1;
            }
        }
    }

    /**
     * Pass a parameter to the material shader.
     *
     * @param name the name of the parameter defined in the material definition (j3md)
     * @param value the value of the parameter
     */
    public void setParam(String name, Object value) {
        MatParam p = getMaterialDef().getMaterialParam(name);
        setParam(name, p.getVarType(), value);
    }

    /**
     * Clear a parameter from this material. The parameter must exist
     * @param name the name of the parameter to clear
     */
    public void clearParam(String name) {
        checkSetParam(null, name);
        MatParam matParam = getParam(name);
        if (matParam == null) {
            return;
        }

        paramValues.remove(name);
        parameterChanged();
        if (matParam instanceof MatParamTexture) {
            sortingId = -1;
        }
        if (technique != null) {
            technique.notifyParamChanged(name, null, null);
        }
    }

    /**
     * Set a texture parameter.
     *
     * @param name The name of the parameter
     * @param type The variable type {@link VarType}
     * @param value The texture value of the parameter.
     *
     * @throws IllegalArgumentException is value is null
     */
    public void setTextureParam(String name, VarType type, Texture value) {
        if (value == null) {
            throw new IllegalArgumentException();
        }

        checkSetParam(type, name);
        MatParamTexture param = getTextureParam(name);

        checkTextureParamColorSpace(name, value);
        ColorSpace colorSpace = value.getImage() != null ? value.getImage().getColorSpace() : null;

        if (param == null) {
            param = new MatParamTexture(type, def.getMaterialParam(name), value, colorSpace);
            putParam(name, param);
        } else {
            param.setTextureValue(value);
            param.setColorSpace(colorSpace);
        }

        if (technique != null) {
            technique.notifyParamChanged(name, type, value);
        }

        // need to recompute sort ID
        sortingId = -1;
    }

    private void checkTextureParamColorSpace(String name, Texture value) {
        MatParamTexture paramDef = (MatParamTexture) def.getMaterialParam(name);
        if (paramDef.getColorSpace() != null && paramDef.getColorSpace() != value.getImage().getColorSpace()) {
            value.getImage().setColorSpace(paramDef.getColorSpace());
            if (logger.isLoggable(Level.FINE)) {
                logger.log(Level.FINE, "Material parameter {0} needs a {1} texture, "
                                + "texture {2} was switched to {3} color space.",
                        new Object[]{name, paramDef.getColorSpace().toString(),
                                value.getName(),
                                value.getImage().getColorSpace().name()});
            }
        } else if (paramDef.getColorSpace() == null && value.getName() != null && value.getImage().getColorSpace() == ColorSpace.Linear) {
            logger.log(Level.WARNING,
                    "The texture {0} has linear color space, but the material "
                            + "parameter {2} specifies no color space requirement, this may "
                            + "lead to unexpected behavior.\nCheck if the image "
                            + "was not set to another material parameter with a linear "
                            + "color space, or that you did not set the ColorSpace to "
                            + "Linear using texture.getImage.setColorSpace().",
                    new Object[]{value.getName(), value.getImage().getColorSpace().name(), name});
        }
    }

    /**
     * Pass a texture to the material shader.
     *
     * @param name  the name of the texture defined in the material definition
     *              (.j3md) (e.g. Texture for Lighting.j3md)
     * @param value the Texture object previously loaded by the asset manager
     */
    public void setTexture(String name, Texture value) {
        if (value == null) {
            // clear it
            clearParam(name);
            return;
        }

        VarType paramType = null;
        switch (value.getType()) {
            case TwoDimensional:
                paramType = VarType.Texture2D;
                break;
            case TwoDimensionalArray:
                paramType = VarType.TextureArray;
                break;
            case ThreeDimensional:
                paramType = VarType.Texture3D;
                break;
            case CubeMap:
                paramType = VarType.TextureCubeMap;
                break;
            default:
                throw new UnsupportedOperationException("Unknown texture type: " + value.getType());
        }

        setTextureParam(name, paramType, value);
    }

    /**
     * Pass a Matrix4f to the material shader.
     *
     * @param name the name of the matrix defined in the material definition (j3md)
     * @param value the Matrix4f object
     */
    public void setMatrix4(String name, Matrix4f value) {
        setParam(name, VarType.Matrix4, value);
    }

    /**
     * Pass a boolean to the material shader.
     *
     * @param name the name of the boolean defined in the material definition (j3md)
     * @param value the boolean value
     */
    public void setBoolean(String name, boolean value) {
        setParam(name, VarType.Boolean, value);
    }

    /**
     * Pass a float to the material shader.
     *
     * @param name the name of the float defined in the material definition (j3md)
     * @param value the float value
     */
    public void setFloat(String name, float value) {
        setParam(name, VarType.Float, value);
    }

    /**
     * Pass a float to the material shader.  This version avoids auto-boxing
     * if the value is already a Float.
     *
     * @param name the name of the float defined in the material definition (j3md)
     * @param value the float value
     */
    public void setFloat(String name, Float value) {
        setParam(name, VarType.Float, value);
    }

    /**
     * Pass an int to the material shader.
     *
     * @param name the name of the int defined in the material definition (j3md)
     * @param value the int value
     */
    public void setInt(String name, int value) {
        setParam(name, VarType.Int, value);
    }

    /**
     * Pass a Color to the material shader.
     *
     * @param name the name of the color defined in the material definition (j3md)
     * @param value the ColorRGBA value
     */
    public void setColor(String name, ColorRGBA value) {
        setParam(name, VarType.Vector4, value);
    }

    /**
     * Pass a uniform buffer object to the material shader.
     *
     * @param name  the name of the buffer object defined in the material definition (j3md).
     * @param value the buffer object.
     */
    public void setUniformBufferObject(final String name, final BufferObject value) {
        setParam(name, VarType.UniformBufferObject, value);
    }

    /**
     * Pass a shader storage buffer object to the material shader.
     *
     * @param name  the name of the buffer object defined in the material definition (j3md).
     * @param value the buffer object.
     */
    public void setShaderStorageBufferObject(final String name, final BufferObject value) {
        setParam(name, VarType.ShaderStorageBufferObject, value);
    }

    /**
     * Pass a Vector2f to the material shader.
     *
     * @param name the name of the Vector2f defined in the material definition (j3md)
     * @param value the Vector2f value
     */
    public void setVector2(String name, Vector2f value) {
        setParam(name, VarType.Vector2, value);
    }

    /**
     * Pass a Vector3f to the material shader.
     *
     * @param name the name of the Vector3f defined in the material definition (j3md)
     * @param value the Vector3f value
     */
    public void setVector3(String name, Vector3f value) {
        setParam(name, VarType.Vector3, value);
    }

    /**
     * Pass a Vector4f to the material shader.
     *
     * @param name the name of the Vector4f defined in the material definition (j3md)
     * @param value the Vector4f value
     */
    public void setVector4(String name, Vector4f value) {
        setParam(name, VarType.Vector4, value);
    }

    /**
     * Select the technique to use for rendering this material.
     * <p>
     * Any candidate technique for selection (either default or named)
     * must be verified to be compatible with the system, for that, the
     * <code>renderManager</code> is queried for capabilities.
     *
     * @param name The name of the technique to select, pass
     * {@link TechniqueDef#DEFAULT_TECHNIQUE_NAME} to select one of the default
     * techniques.
     * @param renderManager The {@link RenderManager render manager}
     * to query for capabilities.
     *
     * @throws IllegalArgumentException If no technique exists with the given
     * name.
     * @throws UnsupportedOperationException If no candidate technique supports
     * the system capabilities.
     */
    public void selectTechnique(String name, final RenderManager renderManager) {
        if (defVersion != def.getVersion()) {
            adaptToDefinition();
        }
        // check if already created
        Technique tech = techniques.get(name);
        // When choosing technique, we choose one that
        // supports all the caps.
        if (tech == null) {
            List<TechniqueDef> techDefs = def.getTechniqueDefs(name);
            if (techDefs == null || techDefs.isEmpty()) {
                throw new IllegalArgumentException(
                        String.format("The requested technique %s is not available on material %s", name, def.getName()));
            }

            TechniqueDef bestDef = findTechniqueDef(techDefs, renderManager, true);
            if (bestDef == null) {
                TechniqueDef lastTech = techDefs.get(techDefs.size() - 1);
                throw new UnsupportedOperationException(
                        String.format("No technique '%s' on material "
                                + "'%s' is supported by the video hardware. "
                                + "The capabilities %s are required.",
                                name, def.getName(), lastTech.getRequiredCaps()));
            }
            tech = new Technique(this, bestDef);
            techniques.put(name, tech);
            if (logger.isLoggable(Level.FINE)) {
                logger.log(Level.FINE, this.getMaterialDef().getName() + " selected technique def " + tech.getDef());
            }
        } else if (technique == tech) {
            // attempting to switch to an already
            // active technique.
            return;
        }

        technique = tech;
        tech.notifyTechniqueSwitched();

        // shader was changed
        sortingId = -1;
    }

    /**
     * Finds the technique with the greatest weight that the renderer supports.
     *
     * @return the technique, or null if none is supported
     */
    private TechniqueDef findTechniqueDef(List<TechniqueDef> techDefs, RenderManager renderManager,
            boolean allowSlang) {
        EnumSet<Caps> rendererCaps = renderManager.getRenderer().getCaps();
        TechniqueDef result = null;
        float weight = 0;
        for (TechniqueDef techDef : techDefs) {
            if (!allowSlang && techDef.isUsingSlang()) {
                continue;
            }
            float techWeight = techDef.getWeight()
                    + (techDef.getLightMode() == renderManager.getPreferredLightMode() ? 10f : 0);
            if (techWeight > weight && techDef.isSupported(def.getAssetManager(), rendererCaps)) {
                result = techDef;
                weight = techWeight;
            }
        }
        return result;
    }

    /**
     * Replaces the current technique by one without Slang shaders, because
     * there is no compiler and a program was not precompiled.
     */
    private void replaceSlangTechnique(RenderManager renderManager, SlangProgramMissingException reason) {
        SlangKey.updateSupport(renderManager.getRenderer().getCaps());
        String name = technique.getDef().getName();
        TechniqueDef other = findTechniqueDef(def.getTechniqueDefs(name), renderManager, false);
        if (other == null) {
            throw reason;
        }
        logger.log(Level.WARNING, "{0} uses its other shaders. {1}",
                new Object[]{def.getAssetName(), reason.getMessage()});
        technique = new Technique(this, other);
        techniques.put(name, technique);
        technique.notifyTechniqueSwitched();
        sortingId = -1;
    }

    /**
     * Selects the current technique again after the definition was replaced.
     */
    private void reselectTechnique(RenderManager renderManager) {
        String techniqueName = technique == null ? TechniqueDef.DEFAULT_TECHNIQUE_NAME : technique.getDef().getName();
        adaptToDefinition();
        selectTechnique(techniqueName, renderManager);
    }

    /**
     * Takes over the changes in the definition since this material was last
     * adapted to it. Values that differ from the old default are kept.
     */
    private void adaptToDefinition() {
        Set<String> paramNames = new HashSet<>(paramValues.keySet());
        for (MatParam paramDef : def.getMaterialParams()) {
            paramNames.add(paramDef.getName());
        }
        for (String paramName : paramNames) {
            MatParam param = paramValues.get(paramName);
            MatParam paramDef = def.getMaterialParam(paramName);
            if (param != null && paramDef != null && param.getVarType() != paramDef.getVarType()) {
                paramValues.remove(paramName);
                param = null;
            }
            Object value = param == null ? null : param.getValue();
            if (Objects.equals(value, def.getPreviousDefault(defVersion, paramName))) {
                if (paramDef != null && paramDef.getValue() != null) {
                    setParam(paramName, paramDef.getVarType(), paramDef.getValue());
                } else {
                    paramValues.remove(paramName);
                }
            }
        }
        defVersion = def.getVersion();
        forgetTechniques();
    }

    private void forgetTechniques() {
        technique = null;
        techniques.clear();
        sortingId = -1;
        parameterChanged();
    }

    /**
     * Takes over the changes in a material file. Must not be called directly, see
     * {@link AssetManager#setHotReload(boolean)}.
     */
    @Override
    public void reloadFrom(Object previous, Object reloaded, RenderManager renderManager) {
        Material oldMaterial = (Material) previous;
        Material newMaterial = (Material) reloaded;
        // Otherwise a changed default would look like a change by the application.
        if (oldMaterial.defVersion != oldMaterial.def.getVersion()) {
            oldMaterial.adaptToDefinition();
        }
        String techniqueName = technique == null ? null : technique.getDef().getName();
        if (defVersion != def.getVersion()) {
            adaptToDefinition();
        }

        ListMap<String, MatParam> newValues = new ListMap<>();
        Set<String> paramNames = new LinkedHashSet<>(paramValues.keySet());
        paramNames.addAll(newMaterial.paramValues.keySet());
        for (String paramName : paramNames) {
            MatParam param = paramValues.get(paramName);
            if (Objects.equals(param, oldMaterial.paramValues.get(paramName))) {
                // not changed by the application
                param = newMaterial.paramValues.get(paramName);
                param = param == null ? null : param.clone();
            }
            if (param != null) {
                newValues.put(paramName, param);
            }
        }
        MaterialDef newDef = def == oldMaterial.def ? newMaterial.def : def;
        if (renderManager != null) {
            // Finds errors in the shaders before they are used
            Renderer renderer = renderManager.getRenderer();
            String usedTechnique = techniqueName == null ? TechniqueDef.DEFAULT_TECHNIQUE_NAME : techniqueName;
            List<TechniqueDef> techniqueDefs = newDef.getTechniqueDefs(usedTechnique);
            if (techniqueDefs != null) {
                for (TechniqueDef techniqueDef : techniqueDefs) {
                    techniqueDef.prepareShaders(newValues.values(), techniqueDefs, newDef.getAssetManager(), renderer);
                }
            }
        }

        paramValues = newValues;
        for (int i = 0; i < paramValues.size(); i++) {
            paramValues.getValue(i).setOwner(this);
        }
        def = newDef;
        defVersion = def.getVersion();
        if (Objects.equals(additionalState, oldMaterial.additionalState)) {
            additionalState = newMaterial.additionalState == null ? null : newMaterial.additionalState.clone();
        }
        if (transparent == oldMaterial.transparent) {
            transparent = newMaterial.transparent;
        }
        if (receivesShadows == oldMaterial.receivesShadows) {
            receivesShadows = newMaterial.receivesShadows;
        }
        if (Objects.equals(name, oldMaterial.name)) {
            name = newMaterial.name;
        }
        forgetTechniques();
        if (techniqueName != null && renderManager != null && def.getTechniqueDefs(techniqueName) != null) {
            selectTechnique(techniqueName, renderManager);
        }
    }

    private void applyOverrides(Renderer renderer, Shader shader, SafeArrayList<MatParamOverride> overrides, BindUnits bindUnits) {
        for (MatParamOverride override : overrides.getArray()) {
            VarType type = override.getVarType();

            MatParam paramDef = def.getMaterialParam(override.getName());

            if (paramDef == null || paramDef.getVarType() != type || !override.isEnabled()) {
                continue;
            }

            Uniform uniform = shader.getUniform(override.getUniformName());

            if (override.getValue() != null) {
                updateShaderMaterialParameter(renderer, type, shader, override, bindUnits, true);
            } else {
                uniform.clearValue();
            }
        }
    }

    private void updateShaderMaterialParameter(Renderer renderer, VarType type, Shader shader, MatParam param, BindUnits unit, boolean override) {
        if (type == VarType.UniformBufferObject || type == VarType.ShaderStorageBufferObject) {
            ShaderBufferBlock bufferBlock = shader.getBufferBlock(param.getPrefixedName());
            BufferObject bufferObject = (BufferObject) param.getValue();

            ShaderBufferBlock.BufferType btype;
            if (type == VarType.ShaderStorageBufferObject) {
                btype = ShaderBufferBlock.BufferType.ShaderStorageBufferObject;
                bufferBlock.setBufferObject(btype, bufferObject);
                renderer.setShaderStorageBufferObject(unit.bufferUnit, bufferObject); // TODO: probably not needed
            } else {
                btype = ShaderBufferBlock.BufferType.UniformBufferObject;
                bufferBlock.setBufferObject(btype, bufferObject);
                renderer.setUniformBufferObject(unit.bufferUnit, bufferObject); // TODO: probably not needed
            }
            unit.bufferUnit++;
        } else {
            Uniform uniform = shader.getUniform(param.getUniformName());
            if (!override && uniform.isSetByCurrentMaterial())
                return;

            if (type.isTextureType() || type.isImageType()) {
                try {
                    if (type.isTextureType()) {
                        renderer.setTexture(unit.textureUnit, (Texture) param.getValue());
                    } else {
                        renderer.setTextureImage(unit.textureUnit, (TextureImage) param.getValue());
                    }
                } catch (TextureUnitException ex) {
                    int numTexParams = unit.textureUnit + 1;
                    String message = "Too many texture parameters (" + numTexParams + ") assigned\n to " + this.toString();
                    throw new IllegalStateException(message);
                }
                uniform.setValue(VarType.Int, unit.textureUnit);
                unit.textureUnit++;
            } else {
                uniform.setValue(type, param.getValue());
            }
        }
    }

    /**
     * Counts the textures of this material that will be bound if the given
     * overrides contain textures. Without such overrides, the result is 0.
     */
    private int countTextures(SafeArrayList<MatParamOverride> worldOverrides,
            SafeArrayList<MatParamOverride> forcedOverrides) {
        if (!hasTexture(worldOverrides) && !hasTexture(forcedOverrides)) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < paramValues.size(); i++) {
            MatParam param = paramValues.getValue(i);
            if (isTexture(param) && !isReplaced(param, worldOverrides) && !isReplaced(param, forcedOverrides)) {
                count++;
            }
        }
        return count;
    }

    private static boolean isTexture(MatParam param) {
        return param.getVarType().isTextureType() || param.getVarType().isImageType();
    }

    private static boolean hasTexture(SafeArrayList<MatParamOverride> overrides) {
        if (overrides != null) {
            for (MatParamOverride override : overrides.getArray()) {
                if (override.isEnabled() && override.getValue() != null && isTexture(override)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isReplaced(MatParam param, SafeArrayList<MatParamOverride> overrides) {
        if (overrides != null) {
            for (MatParamOverride override : overrides.getArray()) {
                if (override.isEnabled() && override.getValue() != null
                        && override.getVarType() == param.getVarType()
                        && override.getName().equals(param.getName())) {
                    return true;
                }
            }
        }
        return false;
    }

    private BindUnits updateShaderMaterialParameters(Renderer renderer, Shader shader,
                 SafeArrayList<MatParamOverride> worldOverrides, SafeArrayList<MatParamOverride> forcedOverrides) {

        // Overrides are applied first, but their textures go behind those of
        // the material. Samplers without a texture read from unit 0, and OpenGL ES
        // refuses to draw if samplers of different types use the same unit.
        bindUnits.textureUnit = countTextures(worldOverrides, forcedOverrides);
        bindUnits.bufferUnit = 0;

        if (worldOverrides != null) {
            applyOverrides(renderer, shader, worldOverrides, bindUnits);
        }
        if (forcedOverrides != null) {
            applyOverrides(renderer, shader, forcedOverrides, bindUnits);
        }
        int numTextureUnits = bindUnits.textureUnit;
        bindUnits.textureUnit = 0;

        for (int i = 0; i < paramValues.size(); i++) {
            MatParam param = paramValues.getValue(i);
            VarType type = param.getVarType();
            updateShaderMaterialParameter(renderer, type, shader, param, bindUnits, false);
        }
        bindUnits.textureUnit = Math.max(bindUnits.textureUnit, numTextureUnits);

        // TODO: HACKY HACK remove this when texture unit is handled by the uniform.
        return bindUnits;
    }

    /**
     * Sets the uniforms of the shader to the parameters of this material and
     * the overrides, and all others to their default value.
     */
    private BindUnits applyParameters(Renderer renderer, Shader shader,
            SafeArrayList<MatParamOverride> worldOverrides, SafeArrayList<MatParamOverride> forcedOverrides) {
        boolean remember = true;
        int count = countAppliedOverrides(worldOverrides, 0);
        count = countAppliedOverrides(forcedOverrides, count);
        if (count != appliedOverrides.size() || !updateAppliedParameters(renderer, shader)) {
            appliedShader = null;
            appliedOverrides.clear();
            remember = ownsAllParameters() && rememberOverrides(worldOverrides) && rememberOverrides(forcedOverrides);
            clearUniformsSetByCurrent(shader);
            updateShaderMaterialParameters(renderer, shader, worldOverrides, forcedOverrides);
            resetUniformsNotSetByCurrent(shader);
        }
        appliedShader = remember ? shader : null;
        appliedChangeCount = shader.getParameterChangeCount();
        appliedParamCount = paramValues.size();
        return bindUnits;
    }

    /**
     * Tests whether this material notices all changes of its parameters. It
     * doesn't if the application has added one to the map directly.
     */
    private boolean ownsAllParameters() {
        for (int i = 0; i < paramValues.size(); i++) {
            if (paramValues.getValue(i).getOwner() != this) {
                return false;
            }
        }
        return true;
    }

    /**
     * Compares the overrides with those that were applied to the last object.
     *
     * @param overrides the overrides, or null
     * @param start where to start in appliedOverrides, or -1 if there was a difference
     * @return the end in appliedOverrides, or -1 if there is a difference
     */
    private int countAppliedOverrides(SafeArrayList<MatParamOverride> overrides, int start) {
        if (overrides == null || start < 0) {
            return start;
        }
        int index = start;
        for (MatParamOverride override : overrides.getArray()) {
            if (override.isEnabled()) {
                if (index >= appliedOverrides.size() || appliedOverrides.get(index) != override
                        || !Objects.equals(appliedOverrides.get(index + 1), override.getValue())) {
                    return -1;
                }
                index += 2;
            }
        }
        return index;
    }

    /**
     * Adds to appliedOverrides.
     *
     * @param overrides the overrides, or null
     * @return false if a value can change without notice
     */
    private boolean rememberOverrides(SafeArrayList<MatParamOverride> overrides) {
        if (overrides != null) {
            for (MatParamOverride override : overrides.getArray()) {
                if (override.isEnabled()) {
                    if (!isNumber(override.getVarType())) {
                        return false;
                    }
                    appliedOverrides.add(override);
                    appliedOverrides.add(override.getValue());
                }
            }
        }
        return true;
    }

    /**
     * Tests for the types whose values can't be changed in place.
     */
    private static boolean isNumber(VarType type) {
        return type == VarType.Float || type == VarType.Int || type == VarType.Boolean;
    }

    /**
     * Updates the uniforms if the shader still has the parameters of this
     * material from the last object. Then only those must be set that can
     * change without notice: applications change vectors, colors, matrices and
     * arrays in place, and textures and buffers must be bound again.
     *
     * @return false if all parameters must be set
     */
    private boolean updateAppliedParameters(Renderer renderer, Shader shader) {
        if (shader != appliedShader || shader.getParameterChangeCount() != appliedChangeCount
                || paramValues.size() != appliedParamCount || !ownsAllParameters()) {
            return false;
        }
        bindUnits.textureUnit = 0;
        bindUnits.bufferUnit = 0;
        for (int i = 0; i < paramValues.size(); i++) {
            MatParam param = paramValues.getValue(i);
            VarType type = param.getVarType();
            if (!isNumber(type)) {
                updateShaderMaterialParameter(renderer, type, shader, param, bindUnits, true);
            }
        }
        return true;
    }

    /**
     * Runs the compute shader of the current technique, with the parameters of
     * this material. World parameters that depend on an object are undefined.
     *
     * @param renderManager the render manager (not null)
     * @param groupsX the number of work groups along X
     * @param groupsY the number of work groups along Y
     * @param groupsZ the number of work groups along Z
     * @see Renderer#dispatchCompute(Shader, int, int, int)
     */
    public void dispatchCompute(RenderManager renderManager, int groupsX, int groupsY, int groupsZ) {
        Shader shader = prepareShader(renderManager);
        renderManager.getRenderer().dispatchCompute(shader, groupsX, groupsY, groupsZ);
    }

    /**
     * Runs the ray generation shader of the current technique once for each
     * element of a grid, with the parameters of this material. World parameters
     * that depend on an object are undefined.
     *
     * @param renderManager the render manager (not null)
     * @param width the size of the grid along X
     * @param height the size of the grid along Y
     * @param depth the size of the grid along Z
     * @see Renderer#traceRays(Shader, int, int, int)
     */
    public void traceRays(RenderManager renderManager, int width, int height, int depth) {
        Shader shader = prepareShader(renderManager);
        renderManager.getRenderer().traceRays(shader, width, height, depth);
    }

    /**
     * Runs the compute shader of the current technique, with the number of work
     * groups taken from a buffer.
     *
     * @param renderManager the render manager (not null)
     * @param arguments the buffer that holds the number of work groups (not null)
     * @param offset where it starts in the buffer, in bytes
     * @see Renderer#dispatchComputeIndirect(Shader, BufferObject, int)
     */
    public void dispatchComputeIndirect(RenderManager renderManager, BufferObject arguments, int offset) {
        Shader shader = prepareShader(renderManager);
        renderManager.getRenderer().dispatchComputeIndirect(shader, arguments, offset);
    }

    /**
     * Draws with this material, with the number of vertices taken from a buffer.
     * World parameters that depend on an object are undefined.
     *
     * @param renderManager the render manager (not null)
     * @param mode how the vertices form primitives (not null)
     * @param indices a buffer of 32-bit indices, or null
     * @param arguments the buffer that holds the arguments (not null)
     * @param offset where they start in the buffer, in bytes
     * @see Renderer#drawIndirect(Mesh.Mode, BufferObject, BufferObject, int)
     */
    public void drawIndirect(RenderManager renderManager, Mesh.Mode mode, BufferObject indices,
            BufferObject arguments, int offset) {
        Shader shader = prepareShader(renderManager);
        Renderer renderer = renderManager.getRenderer();
        updateRenderState(null, renderManager, renderer, technique.getDef());
        renderer.setShader(shader);
        renderer.drawIndirect(mode, indices, arguments, offset);
    }

    /**
     * Draws with this material, whose current technique must have a mesh
     * shader, with the number of work groups taken from a buffer. World
     * parameters that depend on an object are undefined.
     *
     * @param renderManager the render manager (not null)
     * @param arguments the buffer that holds the number of work groups (not null)
     * @param offset where it starts in the buffer, in bytes
     * @see Renderer#drawMeshTasksIndirect(BufferObject, int)
     */
    public void drawMeshTasksIndirect(RenderManager renderManager, BufferObject arguments, int offset) {
        Shader shader = prepareShader(renderManager);
        Renderer renderer = renderManager.getRenderer();
        updateRenderState(null, renderManager, renderer, technique.getDef());
        renderer.setShader(shader);
        renderer.drawMeshTasksIndirect(arguments, offset);
    }

    /** Selects the shader and sets its parameters, for use without a geometry. */
    private Shader prepareShader(RenderManager renderManager) {
        if (defVersion != def.getVersion()) {
            reselectTechnique(renderManager);
        }
        if (technique == null) {
            selectTechnique(TechniqueDef.DEFAULT_TECHNIQUE_NAME, renderManager);
        }
        Renderer renderer = renderManager.getRenderer();
        SafeArrayList<MatParamOverride> overrides = renderManager.getForcedMatParams();
        Shader shader;
        try {
            shader = technique.makeCurrent(renderManager, null, overrides, NO_LIGHTS, renderer.getCaps());
        } catch (SlangProgramMissingException ex) {
            replaceSlangTechnique(renderManager, ex);
            return prepareShader(renderManager);
        }
        renderManager.updateUniformBindings(shader);
        applyParameters(renderer, shader, NO_OVERRIDES, overrides);
        return shader;
    }

    private void updateRenderState(Geometry geometry, RenderManager renderManager, Renderer renderer, TechniqueDef techniqueDef) {
        RenderState finalRenderState;
        if (renderManager.getForcedRenderState() != null) {
            finalRenderState = mergedRenderState.copyFrom(renderManager.getForcedRenderState());
            if (!finalRenderState.isApplyCullMode() && additionalState != null
                    && additionalState.isApplyCullMode()) {
                // The forced state doesn't say which sides to draw, so draw the visible ones.
                finalRenderState.setFaceCullMode(additionalState.getFaceCullMode());
            }
        } else if (techniqueDef.getRenderState() != null) {
            finalRenderState = mergedRenderState.copyFrom(RenderState.DEFAULT);
            finalRenderState = techniqueDef.getRenderState().copyMergedTo(additionalState, finalRenderState);
        } else {
            finalRenderState = mergedRenderState.copyFrom(RenderState.DEFAULT);
            finalRenderState = RenderState.DEFAULT.copyMergedTo(additionalState, finalRenderState);
        }
        // test if the face cull mode should be flipped before render
        if (geometry != null && finalRenderState.isFaceCullFlippable() && isNormalsBackward(geometry.getWorldScale())) {
            if (finalRenderState != mergedRenderState) {
                finalRenderState = mergedRenderState.copyFrom(finalRenderState);
            }
            finalRenderState.flipFaceCull();
        }
        renderer.applyRenderState(finalRenderState);
    }

    /**
     * Returns true if the geometry world scale indicates that normals will be backward.
     *
     * @param scalar The geometry's world scale vector.
     * @return true if the normals are effectively backward; false otherwise.
     */
    private boolean isNormalsBackward(Vector3f scalar) {
        // count number of negative scalar vector components
        int n = 0;
        if (scalar.x < 0) n++;
        if (scalar.y < 0) n++;
        if (scalar.z < 0) n++;
        // An odd number of negative components means the normal vectors
        // are backward to what they should be.
        return n == 1 || n == 3;
    }
    
    /**
     * Preloads this material for the given render manager.
     * <p>
     * Preloading the material can ensure that when the material is first
     * used for rendering, there won't be any delay since the material has
     * been already been setup for rendering.
     *
     * @param renderManager The render manager to preload for
     * @param geometry to determine the applicable parameter overrides, if any
     */
    public void preload(RenderManager renderManager, Geometry geometry) {
        if (defVersion != def.getVersion()) {
            reselectTechnique(renderManager);
        }
        if (technique == null) {
            selectTechnique(TechniqueDef.DEFAULT_TECHNIQUE_NAME, renderManager);
        }
        TechniqueDef techniqueDef = technique.getDef();
        Renderer renderer = renderManager.getRenderer();
        EnumSet<Caps> rendererCaps = renderer.getCaps();

        if (techniqueDef.isNoRender()) {
            return;
        }
        // Get world overrides
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();

        Shader shader;
        try {
            shader = technique.makeCurrent(renderManager, overrides, null, null, rendererCaps);
        } catch (SlangProgramMissingException ex) {
            replaceSlangTechnique(renderManager, ex);
            preload(renderManager, geometry);
            return;
        }
        updateShaderMaterialParameters(renderer, shader, overrides, null);
        renderManager.getRenderer().setShader(shader);
    }

    private void clearUniformsSetByCurrent(Shader shader) {
        ListMap<String, Uniform> uniforms = shader.getUniformMap();
        int size = uniforms.size();
        for (int i = 0; i < size; i++) {
            Uniform u = uniforms.getValue(i);
            u.clearSetByCurrentMaterial();
        }
    }

    private void resetUniformsNotSetByCurrent(Shader shader) {
        ListMap<String, Uniform> uniforms = shader.getUniformMap();
        int size = uniforms.size();
        for (int i = 0; i < size; i++) {
            Uniform u = uniforms.getValue(i);
            if (!u.isSetByCurrentMaterial()) {
                if (u.getName().charAt(0) != 'g') {
                    // Don't reset world globals!
                    // The benefits gained from this are very minimal
                    // and cause lots of matrix -> FloatBuffer conversions.
                    u.clearValue();
                }
            }
        }
    }

    /**
     * Called by {@link RenderManager} to render the geometry by
     * using this material.
     * <p>
     * The material is rendered as follows:
     * <ul>
     * <li>Determine which technique to use to render the material -
     * either what the user selected via
     * {@link #selectTechnique(java.lang.String, com.jme3.renderer.RenderManager)
     * Material.selectTechnique()},
     * or the first default technique that the renderer supports
     * (based on the technique's {@link TechniqueDef#getRequiredCaps() requested rendering capabilities})<ul>
     * <li>If the technique has been changed since the last frame, then it is notified via
     * {@link Technique#makeCurrent(com.jme3.renderer.RenderManager, com.jme3.util.SafeArrayList, com.jme3.util.SafeArrayList, com.jme3.light.LightList, java.util.EnumSet)
     * Technique.makeCurrent()}.
     * If the technique wants to use a shader to render the model, it should load it at this part -
     * the shader should have all the proper defines as declared in the technique definition,
     * including those that are bound to material parameters.
     * The technique can re-use the shader from the last frame if
     * no changes to the defines occurred.</li></ul>
     * <li>Set the {@link RenderState} to use for rendering. The render states are
     * applied in this order (later RenderStates override earlier RenderStates):<ol>
     * <li>{@link TechniqueDef#getRenderState() Technique Definition's RenderState}
     * - i.e. specific RenderState that is required for the shader.</li>
     * <li>{@link #getAdditionalRenderState() Material Instance Additional RenderState}
     * - i.e. ad-hoc RenderState set per model</li>
     * <li>{@link RenderManager#getForcedRenderState() RenderManager's Forced RenderState}
     * - i.e. RenderState requested by a {@link com.jme3.post.SceneProcessor} or
     * post-processing filter.</li></ol>
     * <li>If the technique uses a shader, then the uniforms of the shader must be updated.<ul>
     * <li>Uniforms bound to material parameters are updated based on the current material parameter values.</li>
     * <li>Uniforms bound to world parameters are updated from the RenderManager.
     * Internally {@link UniformBindingManager} is used for this task.</li>
     * <li>Uniforms bound to textures will cause the texture to be uploaded as necessary.
     * The uniform is set to the texture unit where the texture is bound.</li></ul>
     * <li>If the technique uses a shader, the model is then rendered according
     * to the lighting mode specified on the technique definition.<ul>
     * <li>{@link LightMode#SinglePass single pass light mode} fills the shader's light uniform arrays
     * with the first 4 lights and renders the model once.</li>
     * <li>{@link LightMode#MultiPass multi pass light mode} light mode renders the model multiple times,
     * for the first light it is rendered opaque, on subsequent lights it is
     * rendered with additive blending and depth writing disabled. The blending is
     * additive without alpha for opaque materials and
     * {@link BlendMode#AlphaAdditive alpha-additive} for those that blend.</li>
     * </ul>
     * <li>For techniques that do not use shaders,
     * fixed function OpenGL is used to render the model (see {@link com.jme3.renderer.opengl.GLRenderer} interface):<ul>
     * <li>OpenGL state that is bound to material parameters is updated. </li>
     * <li>The texture set on the material is uploaded and bound.
     * Currently only 1 texture is supported for fixed function techniques.</li>
     * <li>If the technique uses lighting, then OpenGL lighting state is updated
     * based on the light list on the geometry, otherwise OpenGL lighting is disabled.</li>
     * <li>The mesh is uploaded and rendered.</li>
     * </ul>
     * </ul>
     *
     * @param geometry The geometry to render
     * @param lights Presorted and filtered light list to use for rendering
     * @param renderManager The render manager requesting the rendering
     */
    public void render(Geometry geometry, LightList lights, RenderManager renderManager) {
        if (defVersion != def.getVersion()) {
            reselectTechnique(renderManager);
        }
        if (technique == null) {
            selectTechnique(TechniqueDef.DEFAULT_TECHNIQUE_NAME, renderManager);
        }
        
        TechniqueDef techniqueDef = technique.getDef();
        Renderer renderer = renderManager.getRenderer();
        EnumSet<Caps> rendererCaps = renderer.getCaps();
        
        if (techniqueDef.isNoRender()) {
            return;
        }

        // Apply render state
        updateRenderState(geometry, renderManager, renderer, techniqueDef);

        // Get world overrides
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();

        // Select shader to use
        Shader shader;
        try {
            shader = technique.makeCurrent(renderManager, overrides, renderManager.getForcedMatParams(), lights, rendererCaps);
        } catch (SlangProgramMissingException ex) {
            replaceSlangTechnique(renderManager, ex);
            render(geometry, lights, renderManager);
            return;
        }
        
        // Set uniform bindings
        renderManager.updateUniformBindings(shader);
        
        // Set material parameters
        BindUnits units = applyParameters(renderer, shader, overrides, renderManager.getForcedMatParams());

        // Delegate rendering to the technique
        technique.render(renderManager, shader, geometry, lights, units);
    }

    /**
     * Called by {@link RenderManager} to render the geometry by
     * using this material.
     *
     * Note that this version of the render method
     * does not perform light filtering.
     *
     * @param geom The geometry to render
     * @param rm The render manager requesting the rendering
     */
    public void render(Geometry geom, RenderManager rm) {
        render(geom, geom.getWorldLightList(), rm);
    }

    @Override
    public String toString() {
        return "Material[name=" + name +
                ", def=" + (def != null ? def.getName() : null) +
                ", tech=" + (technique != null && technique.getDef() != null ? technique.getDef().getName() : null) +
                "]";
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(def.getAssetName(), "material_def", null);
        oc.write(additionalState, "render_state", null);
        oc.write(transparent, "is_transparent", false);
        oc.write(receivesShadows, "receives_shadows", false);
        oc.write(name, "name", null);
        oc.writeStringSavableMap(paramValues, "parameters", null);
    }
    
    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);

        name = ic.readString("name", null);
        additionalState = (RenderState) ic.readSavable("render_state", null);
        transparent = ic.readBoolean("is_transparent", false);
        receivesShadows = ic.readBoolean("receives_shadows", false);

        // Load the material def
        String defName = ic.readString("material_def", null);
        HashMap<String, MatParam> params = (HashMap<String, MatParam>) ic.readStringSavableMap("parameters", null);

        boolean enableVertexColor = false;
        boolean separateTexCoord = false;
        boolean applyDefaultValues = false;
        boolean guessRenderStateApply = false;

        int ver = ic.getSavableVersion(Material.class);
        if (ver < 1) {
            applyDefaultValues = true;
        }
        if (ver < 2) {
            guessRenderStateApply = true;
        }
        if (im.getFormatVersion() == 0) {
            // Enable compatibility with old models
            if (defName.equalsIgnoreCase("Common/MatDefs/Misc/VertexColor.j3md")) {
                // Using VertexColor, switch to Unshaded and set VertexColor=true
                enableVertexColor = true;
                defName = "Common/MatDefs/Misc/Unshaded.j3md";
            } else if (defName.equalsIgnoreCase("Common/MatDefs/Misc/SimpleTextured.j3md")
                    || defName.equalsIgnoreCase("Common/MatDefs/Misc/SolidColor.j3md")) {
                // Using SimpleTextured/SolidColor, just switch to Unshaded
                defName = "Common/MatDefs/Misc/Unshaded.j3md";
            } else if (defName.equalsIgnoreCase("Common/MatDefs/Misc/WireColor.j3md")) {
                // Using WireColor, set wireframe render state = true and use Unshaded
                getAdditionalRenderState().setWireframe(true);
                defName = "Common/MatDefs/Misc/Unshaded.j3md";
            } else if (defName.equalsIgnoreCase("Common/MatDefs/Misc/Unshaded.j3md")) {
                // Uses unshaded, ensure that the proper param is set
                MatParam value = params.get("SeperateTexCoord");
                if (value != null && ((Boolean) value.getValue()) == true) {
                    params.remove("SeperateTexCoord");
                    separateTexCoord = true;
                }
            }
            assert applyDefaultValues && guessRenderStateApply;
        }

        def = im.getAssetManager().loadAsset(new AssetKey<MaterialDef>(defName));
        defVersion = def.getVersion();
        paramValues = new ListMap<String, MatParam>();

        // load the textures and update nextTexUnit
        for (Map.Entry<String, MatParam> entry : params.entrySet()) {
            MatParam param = entry.getValue();
            if (param instanceof MatParamTexture) {
                MatParamTexture texVal = (MatParamTexture) param;
                // the texture failed to load for this param
                // do not add to param values
                if (texVal.getTextureValue() == null || texVal.getTextureValue().getImage() == null) {
                    continue;
                }
                checkTextureParamColorSpace(texVal.getName(), texVal.getTextureValue());
            }

            if (im.getFormatVersion() == 0 && param.getName().startsWith("m_")) {
                // Ancient version of jME3 ...
                param.setName(param.getName().substring(2));
            }

            if (def.getMaterialParam(param.getName()) == null) {
                logger.log(Level.WARNING, "The material parameter is not defined: {0}. Ignoring..",
                                          param.getName());
            } else {
                checkSetParam(param.getVarType(), param.getName());
                putParam(param.getName(), param);
            }
        }

        if (applyDefaultValues) {
            // compatibility with old versions where default vars were not available
            for (MatParam param : def.getMaterialParams()) {
                if (param.getValue() != null && paramValues.get(param.getName()) == null) {
                    setParam(param.getName(), param.getVarType(), param.getValue());
                }
            }
        }
        if (guessRenderStateApply && additionalState != null) {
            // Try to guess values of "apply" render state based on defaults
            // if value != default then set apply to true
            additionalState.applyPolyOffset = additionalState.offsetEnabled;
            additionalState.applyBlendMode = additionalState.blendMode != BlendMode.Off;
            additionalState.applyColorWrite = !additionalState.colorWrite;
            additionalState.applyCullMode = additionalState.cullMode != FaceCullMode.Back;
            additionalState.applyDepthTest = !additionalState.depthTest;
            additionalState.applyDepthWrite = !additionalState.depthWrite;
            additionalState.applyStencilTest = additionalState.stencilTest;
            additionalState.applyWireFrame = additionalState.wireframe;
        }
        if (enableVertexColor) {
            setBoolean("VertexColor", true);
        }
        if (separateTexCoord) {
            setBoolean("SeparateTexCoord", true);
        }
    }
}
