package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.List;
import monkeykart.race.Race;

/** The lava of a track, which rises with the race, and embers that fly over it. */
final class EmberView {

    private static final int EMBERS = 90;
    private static final float RISE_SPEED = 1.1f;

    private final Race race;
    private final TrackView track;
    private final Weather embers;

    EmberView(AssetManager assets, Node world, Race race, TrackView track) {
        this.race = race;
        this.track = track;
        Material material = new Material(assets, "MatDefs/Snowfall.j3md");
        material.setColor("Color", new ColorRGBA(1f, 0.34f, 0.05f, 0.9f));
        material.setFloat("Size", 0.022f);
        Blending.glow(material);
        embers = new Weather("Embers", world, Weather.flakes(EMBERS, 19L), material, -RISE_SPEED);
    }

    void update() {
        track.showLava(race.lavaHeight());
    }

    /** @param cameras where the pictures are taken from */
    void surround(float tpf, List<Vector3f> cameras) {
        embers.update(tpf, cameras);
    }
}
