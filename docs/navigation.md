# Navigation

`jme3-navigation` finds out where characters can walk in a level, and how they get from one place to another. It
builds a navigation mesh: a simple surface over everything that can be walked on, made from the triangles of the scene
and from terrain. The work is done by [recast4j](https://github.com/recast4j/recast4j), the Java version of Recast and
Detour, which many games and engines use.

## Turn it on

```groovy
implementation "org.jmonkeyengine:jme3-navigation:3.10.0-SNAPSHOT"
```

Build the navigation mesh once the level is loaded, then ask it for paths:

```java
public class PathGame extends SimpleApplication {

    public static void main(String[] args) {
        new PathGame().start();
    }

    @Override
    public void simpleInitApp() {
        cam.setLocation(new Vector3f(0f, 25f, 20f));
        cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1f).normalizeLocal()));

        Node level = new Node("Level");
        addBox(level, new Vector3f(-15f, -1f, -15f), new Vector3f(15f, 0f, 15f)); // floor
        addBox(level, new Vector3f(-15f, 0f, -0.5f), new Vector3f(8f, 2f, 0.5f)); // wall
        rootNode.attachChild(level);

        NavMeshBuilder builder = new NavMeshBuilder(new NavMeshSettings(0.4f, 1.8f)); // radius, height
        builder.addScene(level);
        NavMesh navMesh = builder.build();
        rootNode.attachChild(new NavMeshView(assetManager, navMesh)); // shows it

        NavPath path = navMesh.findPath(new Vector3f(-10f, 0f, -10f), new Vector3f(-10f, 0f, 10f));
        for (NavPath.Waypoint corner : path.getWaypoints()) {
            System.out.println(corner.getPosition());
        }
    }

    private void addBox(Node level, Vector3f min, Vector3f max) {
        Geometry box = new Geometry("Box", new Box(min, max));
        box.setMaterial(new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md"));
        level.attachChild(box);
    }
}
```

The ground is blue where characters can walk. If a place is missing, it is too narrow, too low, too steep or behind a step
that is too high. `NavMeshSettings` has all of these limits. Characters of very different size need a navigation mesh
each.

Try it with a larger level:

```bash
./gradlew :jme3-examples:runExamples -Pexample=jme3test.navigation.TestNavMesh
./gradlew :jme3-examples:runExamples -Pexample=jme3test.navigation.TestNavCrowd
```

## What counts

Everything made of triangles counts, also if it is invisible, except for animated characters, particles, the sky and the
GUI. All terrains work: `TerrainQuad` and `StreamingTerrain` count with full detail, wherever the camera is. For an
endless terrain, choose a part with `build(BoundingBox)`.

Tell what a part of the scene is with `NavArea`. This is stored in the user data of the spatial, so it is saved with it:

<!-- given: Spatial curtain, Spatial table, Spatial swamp -->
```java
NavArea.set(curtain, NavArea.IGNORED);    // characters walk through it
NavArea.set(table, NavArea.NOT_WALKABLE); // characters walk around it, never on it
NavArea.set(swamp, 2);                    // a kind of ground of your own, from 2 to 62
```

Everything below a spatial has the same area. For a part of space instead of a spatial, for example
below the surface of a lake, add a `NavVolume`:

<!-- given: NavMeshBuilder builder, Vector3f min, Vector3f max -->
```java
builder.addVolume(new NavVolume(new BoundingBox(min, max), 3));
```

For a world that isn't in the scene graph, such as one made of blocks, implement `NavMeshSource`.

## Characters with preferences

A `NavFilter` says what each kind of ground costs, and what is forbidden:

<!-- given: NavMesh navMesh, Vector3f start, Vector3f goal -->
```java
NavFilter goblin = new NavFilter();
goblin.setCost(2, 4f);        // walks around the swamp, unless that is more than 4 times as long
goblin.setAllowed(3, false);  // can't swim

NavPath path = navMesh.findPath(start, goal, goblin);
if (path == null) {
    System.out.println("The start or the goal is not on the navigation mesh");
} else if (!path.isComplete()) {
    System.out.println("There is no way. The path ends near the goal");
}
```

A cost is at least 1. To make roads attractive, raise the cost of everything else.

## Jumps, ladders, teleporters

A `NavLink` connects two places that can't be reached by walking:

<!-- given: NavMeshBuilder builder, Vector3f bottom, Vector3f top -->
```java
NavLink ladder = new NavLink("ladder", bottom, top);
ladder.setArea(4); // so that filters can forbid it, or make it slow
builder.addLink(ladder);

NavMesh navMesh = builder.build();
if (!navMesh.isConnected(ladder)) {
    System.out.println("One end is too far from the ground");
}
navMesh.setLinkEnabled(ladder, false); // pull it up, at any time
```

Links can also be added and removed later, with `NavMesh.addLink` and `NavMesh.removeLink`.

`Waypoint.getLink()` tells which corners of a path start a link. `setTwoWay(false)` is for a
jump that can't be done back. In a `NavMeshView`, closed and unconnected links are red.

## Worlds that change

`NavigationState` keeps the navigation mesh up to date while the game runs. Background threads build only the tiles that
changed, so it takes some frames until a change can be seen:

<!-- given: Node level, Spatial door, Vector3f start, Vector3f goal -->
```java
NavigationState navigation = new NavigationState(new NavMeshSettings());
navigation.addScene(level);      // doesn't move
navigation.addObstacle(door);    // may move, turn, grow or shrink at any time
stateManager.attach(navigation);
navigation.finishUpdates();      // waits, for example behind a loading screen

NavPath path = navigation.getNavMesh().findPath(start, goal);
```

Keep obstacles out of the scenes that you add, or else their first place stays blocked. For example, give them a node of
their own. `addScene` can be called at any time to add another part of the level, or to read one again that you have
changed, and `removeScene` takes it out.

An endless `StreamingTerrain` needs a range. The navigation mesh then follows the players that you add, or else the camera:

<!-- given: NavigationState navigation, com.jme3.terrain.streaming.StreamingTerrain terrain, Spatial player, BoundingBox crater -->
```java
navigation.addScene(terrain);
navigation.setRange(200f);
navigation.addCenter(player);

navigation.invalidate(crater);   // after the terrain was edited there
```

To start with a navigation mesh that you saved, name what it was built from: `new NavigationState(navMesh, level)`.
Then only changes are built. Add volumes and sources again, because it doesn't know them.

## Characters that walk by themselves

Add a `NavAgent` to a character and send it somewhere. Many agents avoid each other, keep to the right when they meet,
and wait for each other at ladders:

<!-- given: NavigationState navigation, Node character, Vector3f goal -->
```java
NavAgent agent = new NavAgent(navigation);
agent.setMaxSpeed(3f);
agent.setLinkMotion("ladder", NavLinkMotion.CLIMB); // or JUMP, STRAIGHT, or your own
character.addControl(agent);

agent.moveTo(goal);          // at any time, also every frame to follow something
agent.addListener(new NavAgentListener() {
    @Override
    public void arrived(NavAgent who, boolean atGoal) {
        System.out.println(atGoal ? "Here I am" : "There is no way");
    }
});
```

* The origin of the character should be at its feet, and it should look along its positive Z axis. If it doesn't, put it
  into a node.
* Choose animations with `getVelocity()` and `getLink()`. `TestNavCrowd` in the examples shows how.
* The heights of the navigation mesh are not exact. To put the feet exactly on the ground, override
  `NavAgent.moveSpatial`.
* Physics can move the character instead: call `setMovingSpatial(false)` and give `getVelocity()` to it.
* If a crowd gets stuck, for example when two groups meet in a narrow door, agents squeeze past each other after some
  seconds, and in the end they walk through each other. Give important characters a higher `setWeight`.
* With a `MultiThreadingAppState`, the crowd uses all processor cores. The result is the same.

## More questions to ask

<!-- given: NavMesh navMesh, Vector3f position, Vector3f target -->
```java
Vector3f ground = navMesh.findNearest(position, 5f);              // null if there is none within 5 units
Vector3f wall = navMesh.raycast(position, target, null);          // null if the straight way is free
Vector3f somewhere = navMesh.findRandomPoint(position, 20f, null); // to wander around
```

All methods of `NavMesh` can be called from any thread.

## Save it

Building a large level can take many seconds. Do it once and save the result with the level. A `NavMesh` is
stored like any other object, for example in a j3o file:

<!-- given: NavMesh navMesh, java.io.File file -->
```java
BinaryExporter.getInstance().save(navMesh, file); // once, in a tool

NavMesh loaded = (NavMesh) assetManager.loadAsset("Scenes/Level1-navigation.j3o");
```

## Limits

* The corners of a path are on the ground, but the straight line between two of them can pass above or below it, for
  example across a hill. Take the height of a character from the ground.
* Objects are hollow. The floor inside a closed building or a large box counts as walkable, although no path leads there.
* Heights are rounded to steps of `NavMeshSettings.getCellHeight()`, and on steep slopes they are a bit too high.
* Positions are floats. Beyond some 10,000 units from the origin, small characters get inexact edges.
* Not tried on Android and iOS yet.
