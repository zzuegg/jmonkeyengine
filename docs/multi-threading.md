# Multi-threading

By default, everything is updated on one thread, in the usual order. One line spreads the update of the scene
over all processor cores:

```java
stateManager.attach(new MultiThreadingAppState());
```

From then on, world transforms, bounds, lights and the engine's own animation controls are computed in
parallel. Your own controls and app states stay on the main thread until you allow more. Updating and
drawing still happen one after the other, so nothing changes in `simpleUpdate` or in your scene processors.

It pays off for scenes with thousands of objects or many animated characters. Measure it in your game: small
scenes gain nothing.

## Controls

A control may run in parallel if its `update` only touches its own spatial and what is below it:

```java
public class SpinControl extends AbstractControl implements ParallelControl {

    @Override
    public boolean canUpdateInParallel() {
        return getClass() == SpinControl.class; // a subclass may do anything
    }

    @Override
    protected void controlUpdate(float tpf) {
        spatial.rotate(0f, tpf, 0f);
    }

    @Override
    protected void controlRender(RenderManager renderManager, ViewPort viewPort) {
    }
}
```

It must not touch other parts of the scene, and it can't detach its own spatial. Run the game with assertions
(`java -ea`) during development: changes to other parts of the scene are then reported as errors.

A class that extends `Node` or `Geometry` and overrides an update method also stays on the main thread. If the
method follows the same rules, mark the class with `@ParallelUpdateSafe`.

## App states

A `ParallelAppState` declares what it reads and writes. States that don't get in each other's way run at the
same time, if they were attached one after the other:

```java
public class WeatherState extends BaseAppState implements ParallelAppState {

    private float windSpeed;

    @Override
    public void declareAccess(AppStateAccess access) {
        access.reads(AppStateAccess.SCENE);
        // Another state that uses getWindSpeed() declares access.reads(WeatherState.class).
    }

    @Override
    public void update(float tpf) {
        windSpeed += tpf; // the expensive part, on any thread
    }

    @Override
    public void applyUpdate(float tpf) {
        // Back on the main thread. Change the scene here.
    }

    public float getWindSpeed() {
        return windSpeed;
    }

    @Override
    protected void initialize(Application app) {
    }

    @Override
    protected void cleanup(Application app) {
    }

    @Override
    protected void onEnable() {
    }

    @Override
    protected void onDisable() {
    }
}
```

Every state writes to itself without saying so.

## Your own work

Share the engine's threads instead of starting more. The call returns when all of the work is done:

<!-- given: float[] heights -->
```java
ParallelExecutor executor = stateManager.getState(MultiThreadingAppState.class).getExecutor();
executor.parallelFor(heights.length, 256, (from, to) -> {
    for (int i = from; i < to; i++) {
        heights[i] = FastMath.sin(i * 0.01f);
    }
});
```

The executor exists once the state is initialized. It is meant for work that has to be finished within the
frame. Don't use it for reading files: [load assets in the background](assets.md#load-in-the-background)
instead.

## Limits

* Only the scenes that the main view port has when the state is enabled are updated in parallel. Give others the same
  executor with `Node.setUpdateExecutor`.
* Controls of unrelated spatials may run in another order than before.
* Drawing itself still uses one thread.
