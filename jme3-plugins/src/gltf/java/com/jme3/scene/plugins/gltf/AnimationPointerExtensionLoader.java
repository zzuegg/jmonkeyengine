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
package com.jme3.scene.plugins.gltf;

import com.jme3.anim.PropertyTrack;
import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.anim.property.AnimatedProperty;
import com.jme3.anim.property.LightProperty;
import com.jme3.anim.property.MaterialProperty;
import com.jme3.anim.property.VisibilityProperty;
import com.jme3.asset.AssetLoadException;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.plugins.json.JsonArray;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads KHR_animation_pointer, which animates things other than transforms and morph weights: numbers and colors of
 * materials, visibility of nodes, and properties of lights. They become {@link PropertyTrack}s. Animated texture
 * transforms and cameras are not supported.
 */
public class AnimationPointerExtensionLoader implements ExtensionLoader {

    static final String EXTENSION_NAME = "KHR_animation_pointer";

    private static final Logger logger = Logger.getLogger(AnimationPointerExtensionLoader.class.getName());

    private static final Pattern MATERIAL = Pattern.compile("/materials/(\\d+)/(.+)");
    private static final Pattern MATERIAL_EXTENSION = Pattern.compile("extensions/([^/]+)/(.+)");
    private static final Pattern VISIBILITY = Pattern.compile("/nodes/(\\d+)/extensions/KHR_node_visibility/visible");
    private static final Pattern LIGHT = Pattern.compile("/extensions/KHR_lights_punctual/lights/(\\d+)/(.+)");

    /**
     * The material parameters for a property. The first one that the material declares is used.
     */
    private static final Map<String, List<String>> MATERIAL_PARAMS = new HashMap<>();

    static {
        MATERIAL_PARAMS.put("pbrMetallicRoughness/baseColorFactor", Arrays.asList("BaseColor", "Color"));
        MATERIAL_PARAMS.put("pbrMetallicRoughness/metallicFactor", Arrays.asList("Metallic"));
        MATERIAL_PARAMS.put("pbrMetallicRoughness/roughnessFactor", Arrays.asList("Roughness"));
        MATERIAL_PARAMS.put("normalTexture/scale", Arrays.asList("NormalScale"));
        MATERIAL_PARAMS.put("occlusionTexture/strength", Arrays.asList("AoStrength"));
        MATERIAL_PARAMS.put("emissiveFactor", Arrays.asList("Emissive", "GlowColor"));
        MATERIAL_PARAMS.put("alphaCutoff", Arrays.asList("AlphaDiscardThreshold"));
        MATERIAL_PARAMS.put("extensions/KHR_materials_emissive_strength/emissiveStrength",
                Arrays.asList("EmissiveIntensity"));
        MATERIAL_PARAMS.put("extensions/KHR_materials_pbrSpecularGlossiness/diffuseFactor",
                Arrays.asList("BaseColor"));
        MATERIAL_PARAMS.put("extensions/KHR_materials_pbrSpecularGlossiness/specularFactor",
                Arrays.asList("Specular"));
        MATERIAL_PARAMS.put("extensions/KHR_materials_pbrSpecularGlossiness/glossinessFactor",
                Arrays.asList("Glossiness"));
    }

    /**
     * An animation channel with a pointer.
     */
    static class Channel {
        final String pointer;
        final float[] times;
        final KeyframeInterpolation interpolation;
        float[] values;
        float[] inTangents;
        float[] outTangents;

        Channel(String pointer, float[] times, KeyframeInterpolation interpolation) {
            this.pointer = pointer;
            this.times = times;
            this.interpolation = interpolation;
        }

        int getComponentCount() {
            if (times.length == 0 || values.length == 0 || values.length % times.length != 0) {
                throw new AssetLoadException("The values of the animation of " + pointer + " don't match its times");
            }
            return values.length / times.length;
        }

        PropertyTrack createTrack(AnimatedProperty target) {
            PropertyTrack track = new PropertyTrack(target, times, values);
            if (interpolation == KeyframeInterpolation.CubicSpline) {
                track.setSpline(inTangents, outTangents);
            } else {
                track.setInterpolation(interpolation);
            }
            return track;
        }
    }

    @Override
    public Object handleExtension(GltfLoader loader, String parentName, JsonElement parent, JsonElement extension,
            Object input) {
        // Tracks need everything else to be loaded, so they are created afterwards.
        return input;
    }

    /**
     * Returns the pointer of the target of an animation channel, or null if it is a normal target.
     */
    static String getPointer(JsonObject target) {
        JsonObject extensions = target.getAsJsonObject("extensions");
        JsonObject extension = extensions == null ? null : extensions.getAsJsonObject(EXTENSION_NAME);
        return extension == null ? null : GltfUtils.getAsString(extension, "pointer");
    }

    void readTracks(GltfLoader loader, CustomContentManager extensions, List<Channel> channels,
            List<PropertyTrack> tracks, Set<Integer> nodes) {
        Set<String> unsupported = new TreeSet<>();
        // Several channels can animate one light.
        Map<Integer, Map<String, Channel>> lightChannels = new LinkedHashMap<>();
        for (Channel channel : channels) {
            Matcher material = MATERIAL.matcher(channel.pointer);
            Matcher visibility = VISIBILITY.matcher(channel.pointer);
            Matcher light = LIGHT.matcher(channel.pointer);
            boolean supported = true;
            if (material.matches()) {
                int index = Integer.parseInt(material.group(1));
                supported = readMaterialTrack(loader, channel, index, material.group(2), tracks, nodes);
            } else if (visibility.matches()) {
                int index = Integer.parseInt(visibility.group(1));
                for (Spatial spatial : loader.getSpatials(index)) {
                    PropertyTrack track = channel.createTrack(new VisibilityProperty(spatial));
                    // Values in between make no sense.
                    track.setInterpolation(KeyframeInterpolation.Step);
                    tracks.add(track);
                    nodes.add(index);
                }
            } else if (light.matches()) {
                lightChannels.computeIfAbsent(Integer.valueOf(light.group(1)), index -> new HashMap<>())
                        .put(light.group(2), channel);
            } else {
                supported = false;
            }
            if (!supported) {
                unsupported.add(channel.pointer);
            }
        }
        LightsPunctualExtensionLoader lights = extensions.findExtensionLoader("KHR_lights_punctual",
                LightsPunctualExtensionLoader.class);
        for (Map.Entry<Integer, Map<String, Channel>> entry : lightChannels.entrySet()) {
            int index = entry.getKey();
            if (lights == null || lights.getLightInstances(index).isEmpty()) {
                continue;
            }
            JsonObject json = loader.getDocRoot().getAsJsonObject("extensions").getAsJsonObject("KHR_lights_punctual")
                    .getAsJsonArray("lights").get(index).getAsJsonObject();
            readLightTracks(json, lights.getLightInstances(index), entry.getValue(), tracks);
            nodes.addAll(findNodes(loader, node -> {
                JsonObject extension = getExtension(node, "KHR_lights_punctual");
                return extension != null && index == GltfUtils.getAsInteger(extension, "light", -1);
            }));
        }
        if (!unsupported.isEmpty()) {
            logger.log(Level.WARNING, "These animations are not supported: {0}", unsupported);
        }
    }

    private static boolean readMaterialTrack(GltfLoader loader, Channel channel, int materialIndex, String path,
            List<PropertyTrack> tracks, Set<Integer> nodes) {
        List<String> params = MATERIAL_PARAMS.get(path);
        Matcher extension = MATERIAL_EXTENSION.matcher(path);
        if (params == null && extension.matches()) {
            params = Collections.singletonList(
                    PBRMaterialExtensionLoader.getMaterialParam(extension.group(1), extension.group(2)));
        }
        if (params == null || params.get(0) == null) {
            return false;
        }
        int componentCount = channel.getComponentCount();
        boolean supported = loader.getMaterialInstances(materialIndex).isEmpty();
        for (String param : params) {
            List<Material> materials = new ArrayList<>();
            for (Material material : loader.getMaterialInstances(materialIndex)) {
                if (!MaterialProperty.supports(material, param, componentCount)) {
                    continue;
                }
                supported = true;
                // Materials without this parameter don't use the cutoff.
                if (!param.equals("AlphaDiscardThreshold") || material.getParam(param) != null) {
                    materials.add(material);
                }
            }
            if (!materials.isEmpty()) {
                tracks.add(channel.createTrack(
                        new MaterialProperty(param, componentCount, materials.toArray(new Material[0]))));
                List<Integer> nodesWithMaterial = findNodesWithMaterial(loader, materialIndex);
                nodes.addAll(nodesWithMaterial);
                if (param.equals(PBRMaterialExtensionLoader.TRANSMISSION)) {
                    setUpGlass(loader, materials, nodesWithMaterial);
                }
            }
        }
        return supported;
    }

    /**
     * Sets up glass that may start without transmission.
     */
    private static void setUpGlass(GltfLoader loader, List<Material> materials, List<Integer> nodes) {
        materials.forEach(PBRMaterialExtensionLoader::setUpGlass);
        for (int node : nodes) {
            for (Spatial spatial : loader.getSpatials(node)) {
                spatial.depthFirstTraversal(new SceneGraphVisitorAdapter() {
                    @Override
                    public void visit(Geometry geometry) {
                        if (materials.contains(geometry.getMaterial())) {
                            geometry.setQueueBucket(Bucket.Transparent);
                        }
                    }
                });
            }
        }
    }

    private static void readLightTracks(JsonObject json, List<Light> lights, Map<String, Channel> channels,
            List<PropertyTrack> tracks) {
        Channel color = createLightColor(json, channels.get("color"), channels.get("intensity"));
        if (color != null) {
            for (Light light : lights) {
                tracks.add(color.createTrack(new LightProperty(light, LightProperty.Type.Color)));
                if (!json.has("range") && !channels.containsKey("range")) {
                    setRange(light, color);
                }
            }
        }
        addLightTracks(lights, channels.get("range"), LightProperty.Type.Range, tracks);
        addLightTracks(lights, channels.get("spot/innerConeAngle"), LightProperty.Type.InnerAngle, tracks);
        addLightTracks(lights, channels.get("spot/outerConeAngle"), LightProperty.Type.OuterAngle, tracks);
    }

    private static void addLightTracks(List<Light> lights, Channel channel, LightProperty.Type type,
            List<PropertyTrack> tracks) {
        for (Light light : lights) {
            boolean supported = light instanceof SpotLight
                    || type == LightProperty.Type.Range && light instanceof PointLight;
            if (channel != null && supported) {
                tracks.add(channel.createTrack(new LightProperty(light, type)));
            }
        }
    }

    /**
     * Combines color and intensity, because lights in the engine only have a color.
     */
    private static Channel createLightColor(JsonObject json, Channel color, Channel intensity) {
        if (color == null && intensity == null) {
            return null;
        }
        ColorRGBA fixedColor = json.has("color") ? GltfUtils.getAsColor(json, "color") : ColorRGBA.White;
        float[] rgb = {fixedColor.r, fixedColor.g, fixedColor.b};
        float[] scale = {json.has("intensity") ? json.get("intensity").getAsFloat() : 1f};
        if (color == null || intensity == null) {
            Channel source = color != null ? color : intensity;
            Channel result = new Channel(source.pointer, source.times, source.interpolation);
            result.values = multiply(color == null ? rgb : source.values, color == null ? source.values : scale);
            if (source.inTangents != null) {
                result.inTangents = multiply(color == null ? rgb : source.inTangents,
                        color == null ? source.inTangents : scale);
                result.outTangents = multiply(color == null ? rgb : source.outTangents,
                        color == null ? source.outTangents : scale);
            }
            return result;
        }

        // The product of 2 curves is a different kind of curve, so it is approximated with short lines.
        boolean step = color.interpolation == KeyframeInterpolation.Step
                && intensity.interpolation == KeyframeInterpolation.Step;
        float[] times = mergeTimes(color.times, intensity.times, step ? 1 : 8);
        // These tracks are only used to read values, so their lights don't matter.
        PropertyTrack colorTrack = color.createTrack(new LightProperty(new PointLight(), LightProperty.Type.Color));
        PropertyTrack scaleTrack = intensity.createTrack(new LightProperty(new PointLight(), LightProperty.Type.Range));
        Channel result = new Channel(color.pointer, times,
                step ? KeyframeInterpolation.Step : KeyframeInterpolation.Linear);
        result.values = new float[times.length * 3];
        for (int i = 0; i < times.length; i++) {
            colorTrack.getDataAtTime(times[i], rgb);
            scaleTrack.getDataAtTime(times[i], scale);
            System.arraycopy(multiply(rgb, scale), 0, result.values, i * 3, 3);
        }
        return result;
    }

    /**
     * Multiplies colors with intensities. One of the arrays can contain a single element for all others.
     */
    private static float[] multiply(float[] colors, float[] intensities) {
        int count = Math.max(colors.length / 3, intensities.length);
        float[] result = new float[count * 3];
        for (int i = 0; i < result.length; i++) {
            result[i] = colors[i % colors.length]
                    * LightsPunctualExtensionLoader.toCompatIntensity(intensities[i / 3 % intensities.length]);
        }
        return result;
    }

    private static float[] mergeTimes(float[] first, float[] second, int steps) {
        Set<Float> keyframes = new TreeSet<>();
        for (float time : first) {
            keyframes.add(time);
        }
        for (float time : second) {
            keyframes.add(time);
        }
        List<Float> times = new ArrayList<>();
        Float previous = null;
        for (float time : keyframes) {
            for (int i = 1; previous != null && i < steps; i++) {
                times.add(previous + (time - previous) * i / steps);
            }
            times.add(time);
            previous = time;
        }
        float[] result = new float[times.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = times.get(i);
        }
        return result;
    }

    /**
     * Sets the range of a light so that it is enough for its brightest keyframe.
     */
    private static void setRange(Light light, Channel color) {
        float maximum = 0;
        for (float value : color.values) {
            maximum = Math.max(maximum, value);
        }
        float range = LightsPunctualExtensionLoader.getCutoffDistance(ColorRGBA.White, maximum);
        if (light instanceof PointLight) {
            ((PointLight) light).setRadius(range);
        } else if (light instanceof SpotLight) {
            ((SpotLight) light).setSpotRange(range);
        }
    }

    private static List<Integer> findNodesWithMaterial(GltfLoader loader, int materialIndex) {
        JsonArray meshes = loader.getDocRoot().getAsJsonArray("meshes");
        return findNodes(loader, node -> {
            Integer mesh = GltfUtils.getAsInteger(node, "mesh");
            if (mesh == null) {
                return false;
            }
            for (JsonElement element : meshes.get(mesh).getAsJsonObject().getAsJsonArray("primitives")) {
                JsonObject primitive = element.getAsJsonObject();
                if (GltfUtils.getAsInteger(primitive, "material", -1) == materialIndex) {
                    return true;
                }
                JsonObject variants = getExtension(primitive, MaterialVariantsExtensionLoader.EXTENSION_NAME);
                JsonArray mappings = variants == null ? null : variants.getAsJsonArray("mappings");
                for (int i = 0; mappings != null && i < mappings.size(); i++) {
                    if (GltfUtils.getAsInteger(mappings.get(i).getAsJsonObject(), "material", -1) == materialIndex) {
                        return true;
                    }
                }
            }
            return false;
        });
    }

    private static JsonObject getExtension(JsonObject json, String name) {
        JsonObject extensions = json.getAsJsonObject("extensions");
        return extensions == null ? null : extensions.getAsJsonObject(name);
    }

    private static List<Integer> findNodes(GltfLoader loader, Predicate<JsonObject> condition) {
        JsonArray nodes = loader.getDocRoot().getAsJsonArray("nodes");
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < nodes.size(); i++) {
            if (condition.test(nodes.get(i).getAsJsonObject())) {
                result.add(i);
            }
        }
        return result;
    }
}
