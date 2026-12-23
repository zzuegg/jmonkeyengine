package monkeykart.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.math.Vector3f;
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
    @ValueSource(strings = {"LagoonLoop"})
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
    @ValueSource(strings = {"LagoonLoop"})
    void bendsAreWiderThanTheRoad(String name) {
        Track track = load(name);
        for (float d = 0f; d < track.length(); d += 1f) {
            float radius = 1f / Math.max(1e-5f, Math.abs(track.curvature(d)));
            assertTrue(radius > track.barrier(d) * 1.25f, "bend of " + radius + " m at " + d / track.length());
        }
    }
}
