package org.jmonkeyengine.games.shared.world;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.system.NullRenderer;
import java.util.EnumSet;
import java.util.Map;
import org.jmonkeyengine.games.shared.world.PictureSettings.Choice;
import org.junit.jupiter.api.Test;

class PictureSettingsTest {

    private static final WorldGraph.Look LOOK = new WorldGraph.Look(0.04f, 0f, 0.5f, false);
    private static final Choice SMAA = new Choice("SMAA", Quality.HIGH);

    @Test
    void levelsUseVersionsThatExist() {
        for (DaylightState.Quality level : DaylightState.Quality.values()) {
            PictureSettings settings = new PictureSettings(level);
            for (PictureStage stage : PictureStage.values()) {
                assertTrue(stage.versions().contains(settings.get(stage).version()), level + ", " + stage);
                assertFalse(settings.isOwn(stage));
            }
        }
    }

    @Test
    void everyVersionButOffHasATechnique() {
        TechniqueCatalog catalog = new TechniqueCatalog();
        for (PictureStage stage : EnumSet.complementOf(EnumSet.of(PictureStage.SIZE))) {
            for (String version : stage.versions()) {
                assertEquals(version.equals(PictureStage.OFF), stage.find(version) == null, stage + ", " + version);
            }
            assertTrue(stage.versions().size() <= catalog.getChoices(stage.slot()).size() + 1);
        }
    }

    @Test
    void ownChoicesComeBack() {
        PictureSettings settings = new PictureSettings(DaylightState.Quality.HIGH).with(PictureStage.EDGES, SMAA)
                .with(PictureStage.GLOW, new Choice("Lens with streaks", Quality.LOW));
        PictureSettings read = PictureSettings.read(DaylightState.Quality.HIGH, settings.write());
        assertEquals(settings, read);
        assertEquals(SMAA, read.get(PictureStage.EDGES));
        assertEquals(SMAA, read.withLevel(DaylightState.Quality.LOW).get(PictureStage.EDGES));
    }

    @Test
    void whatTheLevelHasIsNoOwnChoice() {
        PictureSettings usual = new PictureSettings(DaylightState.Quality.HIGH);
        Choice before = usual.get(PictureStage.EDGES);
        PictureSettings changed = usual.with(PictureStage.EDGES, SMAA);
        assertTrue(changed.isOwn(PictureStage.EDGES));
        assertFalse(usual.hasOwn(), "settings must not change");
        assertEquals(usual, changed.with(PictureStage.EDGES, before));
        // The quality of something that is off does not matter.
        assertFalse(usual.with(PictureStage.HAZE, new Choice(PictureStage.OFF, Quality.ULTRA)).hasOwn());
    }

    @Test
    void unknownValuesAreLeftOut() {
        PictureSettings read = PictureSettings.read(DaylightState.Quality.MEDIUM, Map.of("EDGES", "SMAA, quality HIGH",
                "GLOW", "Soft, quality BEST", "HAZE", "Purple, quality LOW", "SMELL", "Soft, quality LOW", "FILM", ""));
        assertEquals(new PictureSettings(DaylightState.Quality.MEDIUM).with(PictureStage.EDGES, SMAA), read);
    }

    @Test
    void everyVersionCanBeChangedInUse() {
        PictureSettings usual = new PictureSettings(DaylightState.Quality.HIGH);
        FrameGraph graph = WorldGraph.create(new DesktopAssetManager(true), new NullRenderer(), new DirectionalLight(), usual, LOOK);
        assertNotNull(graph);
        RenderTechnique occlusion = graph.getTechnique(RenderSlots.AMBIENT_OCCLUSION);
        assertTrue(occlusion instanceof GroundTruthAmbientOcclusion);
        for (PictureStage stage : EnumSet.complementOf(EnumSet.of(PictureStage.SIZE, PictureStage.OCCLUSION))) {
            for (String version : stage.versions()) {
                PictureSettings other = usual.with(stage, new Choice(version, Quality.LOW));
                assertDoesNotThrow(() -> WorldGraph.change(graph, usual, other, LOOK), stage + ", " + version);
                RenderTechnique technique = graph.getTechnique(stage.slot());
                if (version.equals(PictureStage.OFF)) {
                    assertNull(technique);
                } else {
                    assertSame(stage.find(version).create().getClass(), technique.getClass());
                }
                WorldGraph.change(graph, other, usual, LOOK);
            }
        }
        assertSame(occlusion, graph.getTechnique(RenderSlots.AMBIENT_OCCLUSION), "other stages keep their techniques");
        WorldGraph.change(graph, usual, usual.with(PictureStage.SIZE, new Choice(PictureStage.HALF, Quality.MEDIUM)), LOOK);
        assertEquals(0.5f, graph.getRenderScale());
    }
}
