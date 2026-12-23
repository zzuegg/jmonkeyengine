package org.jmonkeyengine.games.shared.level;

import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** A loaded level: what is drawn, what is solid, and where gameplay objects go. */
public class Level {

    private final Node scene;
    private final List<Node> markers;
    private final List<Geometry> colliders;

    Level(Node scene, List<Node> markers, List<Geometry> colliders) {
        this.scene = scene;
        this.markers = Collections.unmodifiableList(markers);
        this.colliders = Collections.unmodifiableList(colliders);
    }

    /**
     * Returns the node to attach to the scene.
     *
     * @return the scene of the level
     */
    public Node getScene() {
        return scene;
    }

    /**
     * Returns all gameplay nodes. Their user data holds "kind" and the values that belong to it.
     *
     * @return an unmodifiable list
     */
    public List<Node> getMarkers() {
        return markers;
    }

    /**
     * Returns the gameplay nodes of one kind, in file order.
     *
     * @param kind for example "mango"
     * @return a new list, empty if there are none
     */
    public List<Node> getMarkers(String kind) {
        return markers.stream().filter(n -> kind.equals(n.getUserData(LevelLoader.KIND))).collect(Collectors.toList());
    }

    /**
     * Returns the solid, unmoving geometries. Use their mesh with their world transform. Models on moving platforms
     * are children of their marker instead.
     *
     * @return an unmodifiable list
     */
    public List<Geometry> getColliders() {
        return colliders;
    }

    /**
     * Reads a number from the user data of a marker.
     *
     * @param marker the gameplay node
     * @param key the name of the value
     * @param fallback the result if the marker has no such value
     * @return the value
     */
    public static float number(Node marker, String key, float fallback) {
        Object value = marker.getUserData(key);
        return value instanceof Number ? ((Number) value).floatValue() : fallback;
    }
}
