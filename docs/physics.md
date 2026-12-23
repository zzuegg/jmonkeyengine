# Physics with Jolt

`jme3-jolt` runs [Jolt Physics](https://github.com/jrouwe/JoltPhysics) behind the same `com.jme3.bullet`
classes as `jme3-jbullet`. Existing code and saved physics objects keep working.

## Turn it on

Replace one module with the other in your `build.gradle`. Never use both:

```groovy
implementation "org.jmonkeyengine:jme3-jolt:3.10.0-SNAPSHOT" // instead of jme3-jbullet
```

Then use physics as always:

```java
public class PhysicsGame extends SimpleApplication {

    private final BulletAppState physics = new BulletAppState();

    public static void main(String[] args) {
        new PhysicsGame().start();
    }

    @Override
    public void simpleInitApp() {
        stateManager.attach(physics);
        cam.setLocation(new Vector3f(0f, 6f, 18f));
        rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1f).normalizeLocal()));

        addBox(new Vector3f(10f, 0.5f, 10f), new Vector3f(0f, -0.5f, 0f), 0f);
        for (int i = 0; i < 10; i++) {
            addBox(new Vector3f(0.5f, 0.5f, 0.5f), new Vector3f(0f, 0.5f + i, 0f), 1f);
        }
    }

    private void addBox(Vector3f halfSize, Vector3f position, float mass) {
        Geometry box = new Geometry("Box", new Box(halfSize.x, halfSize.y, halfSize.z));
        box.setMaterial(new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md"));
        box.setLocalTranslation(position);
        box.addControl(new RigidBodyControl(new BoxCollisionShape(halfSize), mass));
        rootNode.attachChild(box);
        physics.getPhysicsSpace().add(box);
    }
}
```

This example compiles with both modules. The engine's own physics examples run with Jolt like this:

```bash
./gradlew :jme3-examples:run -Pphysics=jolt
```

## Smooth motion

Physics runs 60 steps per second, and the screen may show more frames than that. Choose what is drawn between
two steps:

<!-- given: BulletAppState physics -->
```java
physics.getPhysicsSpace().setMotionSmoothing(MotionSmoothing.Interpolate);
```

`Interpolate` is the smoothest, but shows everything one step late. The default, `Extrapolate`, has no delay,
and fast objects may briefly be seen inside of what they hit.

## What to check in your game

* Balance: bodies in Jolt come to rest and fall asleep after half a second without motion. Sleeping bodies cause no
  collision events, so a trap that waits for repeated events should remember that something is on it.
* Vehicles, characters and joints: they behave similarly, but not the same. Drive, jump and climb once more, and
  tune again if needed.
* Code that uses classes of JBullet directly doesn't compile, for example `getCShape()`.

[jme3-jolt](../jme3-jolt/README.md) lists all differences and settings, and what to do for Android.

## Limits

* The native library for Android has never been tried on a device. There is none for iOS.
* Tested on Linux only. Windows and macOS libraries are included, but untested.
