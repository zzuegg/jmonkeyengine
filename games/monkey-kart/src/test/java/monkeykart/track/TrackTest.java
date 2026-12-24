package monkeykart.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.Vector3f;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import monkeykart.MonkeyKart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TrackTest {

    public static Track load(String name) {
        AssetManager assets = new DesktopAssetManager();
        assets.registerLocator("/", ClasspathLocator.class);
        assets.registerLoader(TrackLoader.class, "track");
        return assertInstanceOf(Track.class, assets.loadAsset("Tracks/" + name + ".track"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void placesSurviveTheRoundTripThroughTheWorld(String name) {
        Track track = load(name);
        Vector3f point = new Vector3f();
        TrackPosition place = new TrackPosition();
        for (float d = 0f; d < track.length(); d += 3.7f) {
            float edge = track.barrier(d) - 0.5f;
            for (float side = -edge; side <= edge; side += edge / 3f) {
                track.point(d, side, point);
                track.locate(point, d + 5f, place);
                assertEquals(0f, track.ahead(d, place.distance), 0.15f, "distance at " + d + ", " + side);
                assertEquals(side, place.side, 0.1f, "side at " + d);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void bendsAreWiderThanTheRoad(String name) {
        Track track = load(name);
        for (float d = 0f; d < track.length(); d += 1f) {
            float radius = 1f / Math.max(1e-5f, Math.abs(track.curvature(d)));
            assertTrue(radius > track.barrier(d) * 1.25f, "bend of " + radius + " m at " + d / track.length());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void sideRoadsLeaveAndJoinTheMainRoad(String name) {
        Track track = load(name);
        Vector3f point = new Vector3f();
        Vector3f main = new Vector3f();
        TrackPosition place = new TrackPosition();
        for (int r = 1; r <= track.sideRoadCount(); r++) {
            float start = track.at(r, 0f);
            float length = track.sideRoadLength(r - 1);
            assertEquals(r, track.roadAt(start + 1f));
            assertEquals(0, track.roadAt(track.wrap(start + length + 5f)), "runs on into the main road");
            assertEquals(0, track.roadAt(track.wrap(start - 5f)));
            for (float s = 1f; s < length - 1f; s += 2.3f) {
                track.point(start + s, 1.5f, point);
                track.locate(point, start + Math.min(s + 4f, length - 0.5f), place);
                assertEquals(start + s, place.distance, 0.15f);
                assertEquals(1.5f, place.side, 0.1f);
                float radius = 1f / Math.max(1e-5f, Math.abs(track.curvature(start + s)));
                assertTrue(radius > track.barrier(start + s) * 1.25f, "bend of " + radius + " m at " + s / length);
                // Where both roads overlap, they have the same height.
                track.locate(point, track.mainDistance(start + s), 60f, place);
                if (Math.abs(place.side) < track.halfWidth(place.distance)) {
                    main.set(point).setY(track.roadHeight(place.distance, place.side));
                    assertEquals(main.y, point.y, 0.12f, "height at " + s);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void placesChangeRoadsOnlyWhereTheyAreOpen(String name) {
        Track track = load(name);
        Vector3f point = new Vector3f();
        for (int r = 1; r <= track.sideRoadCount(); r++) {
            float middle = track.at(r, 0.15f);
            track.point(middle, 0f, point);
            TrackPosition place = new TrackPosition();
            track.locate(point, track.mainDistance(middle), 100f, place);
            assertEquals(false, track.changeRoad(point, place, 0));
            assertTrue(track.changeRoad(point, place, 1 << r - 1));
            assertEquals(r, track.roadAt(place.distance));
            // Back on the asphalt of the main road.
            float join = track.mainDistance(track.at(r, 1f));
            track.point(join, 0f, point);
            place.distance = track.at(r, 0.995f);
            assertTrue(track.changeRoad(point, place, 1 << r - 1));
            assertEquals(0, track.roadAt(place.distance));
        }
    }

    /** Drives straight across a fork and a join in every direction. */
    @ParameterizedTest
    @ValueSource(strings = {"LagoonLoop", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera", "CloudMonastery", "BigTop"})
    void noInvisibleWallsBetweenRoads(String name) {
        Track track = load(name);
        Vector3f point = new Vector3f();
        TrackPosition place = new TrackPosition();
        TrackPosition main = new TrackPosition();
        for (int r = 1; r <= track.sideRoadCount(); r++) {
            float length = track.sideRoadLength(r - 1);
            for (float s = 1f; s < length - 1f; s += 1.7f) {
                float distance = track.at(r, 0f) + s;
                for (int sign = -1; sign <= 1; sign += 2) {
                    // Steps from the middle of the side road outwards, as long as the main road goes on there.
                    place.distance = distance;
                    for (float side = 0f; side < 30f; side += 0.25f) {
                        track.point(distance, sign * side, point);
                        track.locate(point, place.distance, place);
                        track.changeRoad(point, place, 1 << r - 1);
                        track.locate(point, track.mainDistance(distance), 40f, main);
                        boolean outside = Math.abs(main.side) > track.barrier(main.distance) - 1f;
                        if (outside && side > track.barrier(distance) - 2f) {
                            break;
                        }
                        assertTrue(Math.abs(place.side) <= track.barrier(place.distance) - 0.9f,
                                "wall " + side + " m beside the side road at " + s + " of " + length);
                    }
                }
            }
        }
    }

    @Test
    void fingerprintFollowsTheShape() {
        assertEquals(load("LagoonLoop").fingerprint(), load("LagoonLoop").fingerprint());
    }

    @Test
    void everyTrackHasItsOwnMusic() {
        List<String> songs = MonkeyKart.tracks().stream().map(name -> load(name).definition().theme.music)
                .collect(Collectors.toList());
        assertEquals(songs.size(), new HashSet<>(songs).size());
    }
}
