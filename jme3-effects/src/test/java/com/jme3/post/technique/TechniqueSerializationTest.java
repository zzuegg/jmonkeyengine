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
package com.jme3.post.technique;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Plane;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.SubsurfaceProfile;
import com.jme3.renderer.framegraph.technique.LocalReflections;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.texture.Image;
import com.jme3.texture.Texture3D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TechniqueSerializationTest {

    private final AssetManager assetManager = new DesktopAssetManager();

    @Test
    void settingsSurviveSavingTheGraph() {
        FftBloom fft = new FftBloom();
        fft.setIntensity(0.1f);
        fft.setResolution(512);
        fft.setRadius(0.7f);
        fft.setCoreSize(0.02f);
        fft.setStreaks(4, 0.6f, 1f);
        fft.setStabilized(false);
        MipBloom mip = new MipBloom();
        mip.setSpread(0.4f);
        ToneMapping toneMapping = new ToneMapping(ToneMapping.Curve.NEUTRAL);
        toneMapping.setExposure(-1f);
        toneMapping.setDithered(false);

        PointLight lamp = new PointLight(new Vector3f(1f, 2f, 3f));
        RayTracedShadows shadows = new RayTracedShadows(new DirectionalLight(), lamp);
        shadows.setSunAngle(2f);
        shadows.setLampRadius(0.3f);
        shadows.setIntensity(0.9f);

        RayTracedAmbientOcclusion tracedOcclusion = new RayTracedAmbientOcclusion();
        tracedOcclusion.setRadius(2f);
        tracedOcclusion.setIntensity(1.5f);

        RayTracedReflections reflections = new RayTracedReflections();
        reflections.setIntensity(0.8f);
        reflections.setMaxRoughness(0.4f);
        reflections.setMaxDistance(50f);
        ScreenSpaceReflections screenReflections = new ScreenSpaceReflections();
        screenReflections.setIntensity(0.7f);
        screenReflections.setMaxRoughness(0.3f);
        screenReflections.setMaxDistance(40f);
        screenReflections.setThickness(0.2f);
        screenReflections.setMaxSteps(48);

        TemporalAntiAliasing antiAliasing = new TemporalAntiAliasing();
        antiAliasing.setFrames(8);

        Smaa smaa = new Smaa();
        smaa.setQuality(Quality.ULTRA);
        Fxaa fxaa = new Fxaa();
        fxaa.setSmoothing(0.3f);
        SpatialUpscaling upscaling = new SpatialUpscaling();
        upscaling.setQuality(Quality.LOW);
        Sharpening sharpening = new Sharpening();
        sharpening.setStrength(0.2f);

        AutoExposure autoExposure = new AutoExposure();
        autoExposure.setLimits(-2f, 3f);
        autoExposure.setStrength(0.9f);
        autoExposure.setAdaptationTime(0.1f, 0.2f);
        autoExposure.setIgnoredParts(0.3f, 0.4f);
        autoExposure.setCenterWeight(0.6f);

        GroundTruthAmbientOcclusion occlusion = new GroundTruthAmbientOcclusion();
        occlusion.setRadius(2.5f);
        occlusion.setIntensity(1.5f);
        occlusion.setQuality(Quality.HIGH);
        occlusion.setBentNormals(true);
        occlusion.setTemporal(false);

        ScreenSpaceGlobalIllumination screenLight = new ScreenSpaceGlobalIllumination();
        screenLight.setRadius(5f);
        screenLight.setThickness(0.3f);
        screenLight.setIntensity(1.3f);

        FastAmbientOcclusion fastOcclusion = new FastAmbientOcclusion();
        fastOcclusion.setRadius(3f);
        fastOcclusion.setIntensity(1.2f);
        fastOcclusion.setAmbientShareInAlpha(true);
        fastOcclusion.setUnknownAmbientShare(0.4f);

        VolumetricLight fog = new VolumetricLight();
        fog.setColor(ColorRGBA.Blue);
        fog.setDensity(0.2f);
        fog.setHeightFog(0.3f, -4f, 7f);
        fog.setAnisotropy(-0.5f);
        fog.setDistance(60f);
        fog.setSeaLevel(-2f);
        fog.setQuality(Quality.HIGH);

        HeightFog heightFog = new HeightFog();
        heightFog.setDensity(0.4f);
        heightFog.setShafts(HeightFog.Shafts.SCREEN_SPACE);
        heightFog.setThickness(3f);

        SubsurfaceScattering scattering = new SubsurfaceScattering();
        scattering.setProfile(5, new SubsurfaceProfile(1f, 2f, 3f, 4f));
        scattering.setScale(10f);
        scattering.setSamples(20);

        DiscSubsurfaceScattering disc = new DiscSubsurfaceScattering();
        disc.setScale(5f);
        disc.setSamples(30);
        PlanarReflections mirrors = new PlanarReflections();
        mirrors.setIntensity(0.6f);
        mirrors.setMaxRoughness(0.5f);
        mirrors.setMaxMirrors(3);
        mirrors.setResolution(0.4f);
        mirrors.setFrameGraph(new FrameGraph(assetManager));

        LocalReflections localReflections = new LocalReflections();
        localReflections.setBlendDistance(0.1f);
        localReflections.setResolution(128);
        localReflections.setMaxProbes(20);
        localReflections.setCopiesPerFrame(5);

        DepthOfField depthOfField = new DepthOfField();
        depthOfField.setFocusDistance(3f);
        depthOfField.setFocusPoint(0.2f, 0.7f);
        depthOfField.setFocusTime(0.6f);
        depthOfField.setFStop(2f);
        depthOfField.setUnitsPerMeter(10f);
        depthOfField.setMaxRadius(0.05f);
        depthOfField.setBlades(6, 0.3f);
        depthOfField.setQuality(Quality.HIGH);

        MotionBlur motionBlur = new MotionBlur();
        motionBlur.setExposureTime(0.02f);
        motionBlur.setMaxLength(0.1f);
        motionBlur.setQuality(Quality.HIGH);

        FastDepthOfField fastDepthOfField = new FastDepthOfField();
        fastDepthOfField.setFStop(3f);
        FastMotionBlur fastMotionBlur = new FastMotionBlur();
        fastMotionBlur.setMaxLength(0.2f);
        LensFlares flares = new LensFlares();
        flares.setIntensity(0.3f);
        LensEffects lens = new LensEffects();
        lens.setVignette(0.1f);
        lens.setFringes(0.01f);
        lens.setGrain(0.02f);
        lens.setGrainSize(0.003f);

        ColorGrading grading = new ColorGrading();
        grading.setTemperature(4000f);
        grading.setTint(0.2f);
        grading.setContrast(1.2f);
        grading.setSaturation(0.8f);
        grading.setMiddleGray(0.1f);
        grading.setShadows(new ColorRGBA(0.5f, 0.6f, 0.7f, 1f));
        grading.setMidtones(new ColorRGBA(1.1f, 1.2f, 1.3f, 1f));
        grading.setHighlights(new ColorRGBA(2f, 1.9f, 1.8f, 1f));
        ColorLookup lookup = new ColorLookup(new Texture3D(new Image(Image.Format.RGBA16F, 2, 2, 2,
                new ArrayList<>(List.of(BufferUtils.createByteBuffer(2 * 2 * 2 * 8))), null, ColorSpace.Linear)));
        lookup.setStrength(0.4f);

        FrameGraph graph = new FrameGraph(assetManager);
        graph.setTechnique(RenderSlots.COLOR_GRADING, grading);
        graph.setTechnique(RenderSlots.FINISHING, lookup);
        graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, depthOfField, fastDepthOfField);
        graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, scattering, disc);
        graph.setTechnique(RenderSlots.LOCAL_REFLECTIONS, localReflections);
        graph.setTechnique(RenderSlots.MOTION_BLUR, motionBlur, fastMotionBlur);
        graph.setTechnique(RenderSlots.VOLUMETRICS, fog, heightFog);
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, tracedOcclusion, occlusion, fastOcclusion);
        graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, screenLight);
        graph.setTechnique(RenderSlots.REFLECTIONS, reflections, screenReflections, mirrors);
        graph.setTechnique(RenderSlots.EXPOSURE, autoExposure);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, antiAliasing, smaa, fxaa, upscaling);
        graph.setTechnique(RenderSlots.SHARPENING, sharpening);
        graph.setTechnique(RenderSlots.BLOOM, fft, mip);
        graph.setTechnique(RenderSlots.TONE_MAPPING, toneMapping);
        graph.setTechnique(RenderSlots.LENS_FLARES, flares);
        graph.setTechnique(RenderSlots.LENS_EFFECTS, lens);
        FrameGraph loaded = BinaryExporter.saveAndLoad(assetManager, graph);

        assertEquals(Quality.ULTRA, loaded.getTechnique(Smaa.class).getQuality());
        assertEquals(0.3f, loaded.getTechnique(Fxaa.class).getSmoothing());
        assertEquals(Quality.LOW, loaded.getTechnique(SpatialUpscaling.class).getQuality());
        assertEquals(0.2f, loaded.getTechnique(Sharpening.class).getStrength());
        FftBloom loadedFft = loaded.getTechnique(FftBloom.class);
        assertEquals(0.1f, loadedFft.getIntensity());
        assertEquals(512, loadedFft.getResolution());
        assertEquals(0.7f, loadedFft.getRadius());
        assertEquals(0.02f, loadedFft.getCoreSize());
        assertEquals(4, loadedFft.getStreakCount());
        assertEquals(0.6f, loadedFft.getStreakStrength());
        assertEquals(1f, loadedFft.getStreakRotation());
        assertFalse(loadedFft.isStabilized());
        assertEquals(0.4f, loaded.getTechnique(MipBloom.class).getSpread());
        RayTracedShadows loadedShadows = loaded.getTechnique(RayTracedShadows.class);
        assertEquals(2f, loadedShadows.getSunAngle());
        assertEquals(0.3f, loadedShadows.getLampRadius());
        assertEquals(0.9f, loadedShadows.getIntensity());
        assertEquals(lamp.getPosition(), ((PointLight) loadedShadows.getLights()[1]).getPosition());
        RayTracedAmbientOcclusion loadedTracedOcclusion = loaded.getTechnique(RayTracedAmbientOcclusion.class);
        assertEquals(2f, loadedTracedOcclusion.getRadius());
        assertEquals(1.5f, loadedTracedOcclusion.getIntensity());
        ScreenSpaceGlobalIllumination loadedLight = loaded.getTechnique(ScreenSpaceGlobalIllumination.class);
        assertEquals(5f, loadedLight.getRadius());
        assertEquals(0.3f, loadedLight.getThickness());
        assertEquals(1.3f, loadedLight.getIntensity());
        FastAmbientOcclusion loadedFastOcclusion = loaded.getTechnique(FastAmbientOcclusion.class);
        assertEquals(3f, loadedFastOcclusion.getRadius());
        assertEquals(1.2f, loadedFastOcclusion.getIntensity());
        assertTrue(loadedFastOcclusion.isAmbientShareInAlpha());
        assertEquals(0.4f, loadedFastOcclusion.getUnknownAmbientShare());
        RayTracedReflections loadedReflections = loaded.getTechnique(RayTracedReflections.class);
        assertEquals(0.8f, loadedReflections.getIntensity());
        assertEquals(0.4f, loadedReflections.getMaxRoughness());
        assertEquals(50f, loadedReflections.getMaxDistance());
        ScreenSpaceReflections loadedScreenReflections = loaded.getTechnique(ScreenSpaceReflections.class);
        assertEquals(0.7f, loadedScreenReflections.getIntensity());
        assertEquals(0.3f, loadedScreenReflections.getMaxRoughness());
        assertEquals(40f, loadedScreenReflections.getMaxDistance());
        assertEquals(0.2f, loadedScreenReflections.getThickness());
        assertEquals(48, loadedScreenReflections.getMaxSteps());
        ToneMapping loadedToneMapping = loaded.getTechnique(ToneMapping.class);
        assertEquals(ToneMapping.Curve.NEUTRAL, loadedToneMapping.getCurve());
        assertEquals(-1f, loadedToneMapping.getExposure());
        assertFalse(loadedToneMapping.isDithered());
        AutoExposure loadedExposure = loaded.getTechnique(AutoExposure.class);
        assertEquals(-2f, loadedExposure.getMinExposure());
        assertEquals(3f, loadedExposure.getMaxExposure());
        assertEquals(0.9f, loadedExposure.getStrength());
        assertEquals(0.1f, loadedExposure.getDarkeningTime());
        assertEquals(0.2f, loadedExposure.getBrighteningTime());
        assertEquals(0.3f, loadedExposure.getDarkestPart());
        assertEquals(0.4f, loadedExposure.getBrightestPart());
        assertEquals(0.6f, loadedExposure.getCenterWeight());
        GroundTruthAmbientOcclusion loadedOcclusion = loaded.getTechnique(GroundTruthAmbientOcclusion.class);
        assertEquals(2.5f, loadedOcclusion.getRadius());
        assertEquals(1.5f, loadedOcclusion.getIntensity());
        assertEquals(Quality.HIGH, loadedOcclusion.getQuality());
        assertTrue(loadedOcclusion.isBentNormals());
        assertFalse(loadedOcclusion.isTemporal());
        LocalReflections rooms = loaded.getTechnique(LocalReflections.class);
        assertEquals(0.1f, rooms.getBlendDistance());
        assertEquals(128, rooms.getResolution());
        assertEquals(20, rooms.getMaxProbes());
        assertEquals(5, rooms.getCopiesPerFrame());
        SubsurfaceScattering loadedScattering = loaded.getTechnique(SubsurfaceScattering.class);
        assertEquals(new Vector3f(1f, 2f, 3f), loadedScattering.getProfile(5).getDistance());
        assertEquals(4f, loadedScattering.getProfile(5).getMaxThickness());
        assertEquals(SubsurfaceProfile.wax().getDistance(),
                loadedScattering.getProfile(SubsurfaceScattering.WAX).getDistance());
        assertEquals(10f, loadedScattering.getScale());
        assertEquals(20, loadedScattering.getSamples());
        VolumetricLight loadedFog = loaded.getTechnique(VolumetricLight.class);
        assertEquals(ColorRGBA.Blue, loadedFog.getColor());
        assertEquals(0.2f, loadedFog.getDensity());
        assertEquals(0.3f, loadedFog.getHeightFogDensity());
        assertEquals(-4f, loadedFog.getHeightFogGround());
        assertEquals(7f, loadedFog.getHeightFogFalloff());
        assertEquals(-0.5f, loadedFog.getAnisotropy());
        assertEquals(60f, loadedFog.getDistance());
        assertEquals(-2f, loadedFog.getSeaLevel());
        assertEquals(Quality.HIGH, loadedFog.getQuality());
        DiscSubsurfaceScattering loadedDisc = loaded.getTechnique(DiscSubsurfaceScattering.class);
        assertEquals(5f, loadedDisc.getScale());
        assertEquals(30, loadedDisc.getSamples());
        PlanarReflections loadedMirrors = loaded.getTechnique(PlanarReflections.class);
        assertEquals(0.6f, loadedMirrors.getIntensity());
        assertEquals(0.5f, loadedMirrors.getMaxRoughness());
        assertEquals(3, loadedMirrors.getMaxMirrors());
        assertEquals(0.4f, loadedMirrors.getResolution());
        assertTrue(loadedMirrors.getFrameGraph().isDepthOutput());
        HeightFog loadedHeightFog = loaded.getTechnique(HeightFog.class);
        assertEquals(0.4f, loadedHeightFog.getDensity());
        assertEquals(HeightFog.Shafts.SCREEN_SPACE, loadedHeightFog.getShafts());
        assertEquals(3f, loadedHeightFog.getThickness());
        assertEquals(8, loaded.getTechnique(TemporalAntiAliasing.class).getFrames());
        MotionBlur loadedMotionBlur = loaded.getTechnique(MotionBlur.class);
        assertEquals(0.02f, loadedMotionBlur.getExposureTime());
        assertEquals(0.1f, loadedMotionBlur.getMaxLength());
        assertEquals(Quality.HIGH, loadedMotionBlur.getQuality());
        assertEquals(3f, loaded.getTechnique(FastDepthOfField.class).getFStop());
        assertEquals(0.2f, loaded.getTechnique(FastMotionBlur.class).getMaxLength());
        assertEquals(0.3f, loaded.getTechnique(LensFlares.class).getIntensity());
        LensEffects loadedLens = loaded.getTechnique(LensEffects.class);
        assertEquals(0.1f, loadedLens.getVignette());
        assertEquals(0.01f, loadedLens.getFringes());
        assertEquals(0.02f, loadedLens.getGrain());
        assertEquals(0.003f, loadedLens.getGrainSize());
        ColorGrading loadedGrading = loaded.getTechnique(ColorGrading.class);
        assertEquals(4000f, loadedGrading.getTemperature());
        assertEquals(0.2f, loadedGrading.getTint());
        assertEquals(1.2f, loadedGrading.getContrast());
        assertEquals(0.8f, loadedGrading.getSaturation());
        assertEquals(0.1f, loadedGrading.getMiddleGray());
        assertEquals(new ColorRGBA(0.5f, 0.6f, 0.7f, 1f), loadedGrading.getShadows());
        assertEquals(new ColorRGBA(1.1f, 1.2f, 1.3f, 1f), loadedGrading.getMidtones());
        assertEquals(new ColorRGBA(2f, 1.9f, 1.8f, 1f), loadedGrading.getHighlights());
        ColorLookup loadedLookup = loaded.getTechnique(ColorLookup.class);
        assertEquals(0.4f, loadedLookup.getStrength());
        assertEquals(2, loadedLookup.getTable().getImage().getDepth());
        DepthOfField loadedDepthOfField = loaded.getTechnique(DepthOfField.class);
        assertFalse(loadedDepthOfField.isAutoFocus());
        assertEquals(3f, loadedDepthOfField.getFocusDistance());
        assertEquals(new Vector2f(0.2f, 0.7f), loadedDepthOfField.getFocusPoint());
        assertEquals(0.6f, loadedDepthOfField.getFocusTime());
        assertEquals(2f, loadedDepthOfField.getFStop());
        assertEquals(10f, loadedDepthOfField.getUnitsPerMeter());
        assertEquals(0.05f, loadedDepthOfField.getMaxRadius());
        assertEquals(6, loadedDepthOfField.getBladeCount());
        assertEquals(0.3f, loadedDepthOfField.getBladeRotation());
        assertEquals(Quality.HIGH, loadedDepthOfField.getQuality());
    }

    @Test
    void findsMirrorPlaneAndSavesIt() {
        // A mirror with a frame that stands out, turned and moved
        Node mirror = new Node("Mirror");
        mirror.attachChild(new Geometry("Glass", new Box(1f, 2f, 0.05f)));
        Geometry frame = new Geometry("Frame", new Box(1f, 0.1f, 0.2f));
        frame.setLocalTranslation(0f, 2f, 0f);
        mirror.attachChild(frame);
        mirror.setLocalScale(2f);
        mirror.setLocalTranslation(10f, 0f, 0f);
        mirror.rotate(0f, FastMath.HALF_PI, 0f);
        FlatMirror control = new FlatMirror();
        control.setTolerance(0.02f);
        mirror.addControl(control);
        Node loaded = BinaryExporter.saveAndLoad(assetManager, mirror);
        for (Spatial copy : new Spatial[]{mirror, mirror.clone(), loaded}) {
            copy.updateGeometricState();
            FlatMirror found = copy.getControl(FlatMirror.class);
            assertEquals(0.02f, found.getTolerance());
            Plane plane = new Plane();
            assertTrue(found.findPlane(new Vector3f(20f, 0f, 0f), plane));
            assertEquals(1f, plane.getNormal().x, 1e-5f);
            assertEquals(10.1f, plane.getConstant(), 1e-4f);
            assertTrue(found.findPlane(Vector3f.ZERO, plane));
            assertEquals(-1f, plane.getNormal().x, 1e-5f);
            assertEquals(-9.9f, plane.getConstant(), 1e-4f);
        }
        // A surface has only one side.
        Geometry floor = new Geometry("Floor", new Quad(1f, 1f));
        FlatMirror front = new FlatMirror();
        floor.addControl(front);
        floor.updateGeometricState();
        assertTrue(front.findPlane(new Vector3f(0f, 0f, 1f), new Plane()));
        assertFalse(front.findPlane(new Vector3f(0f, 0f, -1f), new Plane()));
    }

    @Test
    void savesFogVolume() {
        FogVolume volume = new FogVolume("Mist", FogVolume.Shape.Sphere, new Vector3f(1f, 2f, 3f));
        volume.setColor(ColorRGBA.Red);
        volume.setDensity(-0.5f);
        volume.setSoftness(0.7f);
        volume.setLocalTranslation(4f, 5f, 6f);
        FogVolume clone = (FogVolume) volume.clone();
        FogVolume loaded = BinaryExporter.saveAndLoad(assetManager, volume);
        volume.setExtent(Vector3f.UNIT_XYZ);
        volume.setColor(ColorRGBA.Green);
        for (FogVolume copy : new FogVolume[]{clone, loaded}) {
            assertEquals(FogVolume.Shape.Sphere, copy.getShape());
            assertEquals(new Vector3f(1f, 2f, 3f), copy.getExtent());
            assertEquals(ColorRGBA.Red, copy.getColor());
            assertEquals(-0.5f, copy.getDensity());
            assertEquals(0.7f, copy.getSoftness());
            copy.updateGeometricState();
            BoundingBox bound = (BoundingBox) copy.getWorldBound();
            assertEquals(new Vector3f(4f, 5f, 6f), bound.getCenter());
            assertEquals(new Vector3f(1f, 2f, 3f), bound.getExtent(null));
        }
    }

    @Test
    void choicesForExposureToneMappingAndBloomKeepTheirSettings() {
        AverageExposure average = new AverageExposure();
        average.setLimits(-1f, 2f);
        average.setStrength(0.7f);
        CameraExposure camera = new CameraExposure();
        camera.setFStop(8f);
        camera.setExposureTime(0.5f);
        camera.setSensitivity(800f);
        camera.setNeutralValue(12f);
        ThresholdBloom bloom = new ThresholdBloom();
        bloom.setThreshold(2f);
        bloom.setSoftness(0.1f);
        bloom.setLimit(5f);
        bloom.setRadius(0.1f);
        LocalToneMapping toneMapping = new LocalToneMapping(ToneMapping.Curve.FILMIC);
        toneMapping.setShadows(1f);
        toneMapping.setHighlights(3f);
        FrameGraph graph = new FrameGraph(new DesktopAssetManager());
        graph.setTechnique(RenderSlots.EXPOSURE, average, camera);
        graph.setTechnique(RenderSlots.BLOOM, bloom);
        graph.setTechnique(RenderSlots.TONE_MAPPING, toneMapping);

        FrameGraph loaded = BinaryExporter.saveAndLoad(new DesktopAssetManager(), graph);
        AverageExposure loadedAverage = loaded.getTechnique(AverageExposure.class);
        assertEquals(-1f, loadedAverage.getMinExposure());
        assertEquals(2f, loadedAverage.getMaxExposure());
        assertEquals(0.7f, loadedAverage.getStrength());
        CameraExposure loadedCamera = loaded.getTechnique(CameraExposure.class);
        assertEquals(8f, loadedCamera.getFStop());
        assertEquals(0.5f, loadedCamera.getExposureTime());
        assertEquals(800f, loadedCamera.getSensitivity());
        assertEquals(12f, loadedCamera.getNeutralValue());
        ThresholdBloom loadedBloom = loaded.getTechnique(ThresholdBloom.class);
        assertEquals(0.5f, loadedBloom.getIntensity());
        assertEquals(2f, loadedBloom.getThreshold());
        assertEquals(0.1f, loadedBloom.getSoftness());
        assertEquals(5f, loadedBloom.getLimit());
        assertEquals(0.1f, loadedBloom.getRadius());
        LocalToneMapping loadedToneMapping = loaded.getTechnique(LocalToneMapping.class);
        assertEquals(ToneMapping.Curve.FILMIC, loadedToneMapping.getCurve());
        assertEquals(1f, loadedToneMapping.getShadows());
        assertEquals(3f, loadedToneMapping.getHighlights());
    }
}
