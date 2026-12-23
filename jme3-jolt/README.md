# jme3-jolt

Physics based on [Jolt Physics](https://github.com/jrouwe/JoltPhysics), as a drop-in replacement for
`jme3-jbullet`. It has the same `com.jme3.bullet` classes, so existing code and saved physics objects
keep working. Use one of the two modules, never both:

```
implementation "org.jmonkeyengine:jme3-jolt:$jmeVersion" // instead of jme3-jbullet
```

To try it, run the examples with `./gradlew :jme3-examples:run -Pphysics=jolt`.

### Android

The module includes the native libraries for Linux, Windows and macOS. The one for Android is a separate
dependency, which needs Android 13 (API level 33) or newer. Leave out the others to keep the app small:

```
implementation("org.jmonkeyengine:jme3-jolt:$jmeVersion") {
    ['Linux_ARM64', 'Windows64', 'Windows_ARM64', 'MacOSX64', 'MacOSX_ARM64'].each {
        exclude group: 'com.github.stephengold', module: "jolt-jni-$it"
    }
}
implementation "com.github.stephengold:jolt-jni-Android:8.0.0:SpRelease@aar"
```

This has not been tried on a device yet. Please report what you find.

## What is better

* It is several times faster, and uses all processors.
* Stacks of bodies come to rest, instead of trembling.
* A kinematic body, such as an animated arm, pushes what it hits. Characters push light bodies too.
* `CharacterControl` moves smoothly at every frame rate.

## What is different

* `getObjectId()` and `getVehicleId()` return a `long`. Methods that exposed classes of JBullet don't exist:
  `getCShape()`, `setCShape()`, `calculateLocalInertia()`, `getDynamicsWorld()`, `getControllerId()`, the
  `getMotor()` of the joint motors, and `getWheelInfo()`, `setWheelInfo()` and `updatePhysicsState()` of
  `VehicleWheel`.
* `PhysicsJoint.getAppliedImpulse()` is the impulse that holds the pivots together. Bullet's value depends on
  the type of joint, and is often 0.
* Some settings of Bullet's solver have no counterpart. They are kept and saved, but do nothing. Their
  Javadoc says so.
* Bodies fall asleep sooner, after half a second without motion. As in Bullet, a sleeping body causes no
  collision events.
* Objects balance until something disturbs them, where rounding errors of JBullet make them fall over.

## Settings

* `PhysicsSpace.setMotionSmoothing()`: what is drawn between two steps of the simulation. The default,
  `Extrapolate`, is what `jme3-jbullet` does. `Interpolate` is smoother when things hit each other, but one
  step late.
* `JoltRuntime.setNumThreads()`: the number of worker threads, shared by all physics spaces. The result of a
  simulation doesn't depend on it.
* `JoltRuntime.setMaxBodies()`: the capacity of new physics spaces.
* `PhysicsSpace.getPhysicsSystem()`: Jolt's own object, for features that the jMonkeyEngine classes lack.

Collision listeners cost time for every contact in the space, so only add them where they are needed.

## Development

Classes that don't touch the native engine are compiled from the sources of `jme3-jbullet`. The list of
replaced classes is in `build.gradle`. The tests of `jme3-jbullet` run with this module as well, so put a
test there unless it is about Jolt only.
