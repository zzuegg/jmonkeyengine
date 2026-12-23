# Animation and crowds

`AnimComposer` and its actions work as before. For characters that have to react to the game, there is the
animation graph: it chooses and mixes clips by itself, from a few numbers that you set.

## A character that walks, runs and jumps

```java
public class GraphGame extends SimpleApplication {

    private AnimationGraphControl animation;

    public static void main(String[] args) {
        new GraphGame().start();
    }

    @Override
    public void simpleInitApp() {
        rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -1f).normalizeLocal()));
        Spatial jaime = assetManager.loadModel("Models/Jaime/Jaime.j3o");
        AnimMigrationUtils.migrate(jaime); // only for models from before version 3.3
        rootNode.attachChild(jaime);

        BlendNode move = new BlendSpace1D("speed")
                .add(0f, "Idle").add(1f, "Walk").add(2f, "Run")
                .setSmoothingTime(0.3f);
        StateMachineNode states = new StateMachineNode()
                .addState("move", move)
                .addState("jumpStart", "JumpStart", false)
                .addState("jumpEnd", "JumpEnd", false);
        states.addTransition("move", "jumpStart", 0.15f).when("jump");
        states.addTransition("jumpStart", "jumpEnd", 0.1f); // when the clip has ended
        states.addTransition("jumpEnd", "move", 0.2f);

        animation = new AnimationGraphControl(states);
        jaime.addControl(animation);

        inputManager.addMapping("jump", new KeyTrigger(KeyInput.KEY_SPACE));
        inputManager.addListener((ActionListener) (name, isPressed, tpf) -> {
            if (isPressed) {
                animation.trigger("jump");
            }
        }, "jump");
    }

    @Override
    public void simpleUpdate(float tpf) {
        float speed = 1f + FastMath.sin(timer.getTimeInSeconds());
        animation.setParameter("speed", speed);
    }
}
```

A trigger stays set until a transition uses it. In this example, a jump that is asked for in the air starts after the
landing.

The graph takes the clips from the model's `AnimComposer`. Don't run actions of the composer at the same time.
`jme3test.model.anim.TestAnimationGraph` is a larger example.

## What the nodes do

Nodes can be put into each other in any way. Most graphs have the states inside, and corrections around them.

| Node | Use |
|---|---|
| `ClipNode` | Plays a clip |
| `BlendSpace1D`, `BlendSpace2D` | Mix clips by one or two numbers, such as speed, or speed forward and sideways. Steps stay in time |
| `StateMachineNode` | Changes smoothly between states |
| `LayerNode` | Puts one animation on top of another, for example a wave with one arm |
| `FootPlacementNode` | Puts feet on stairs and slopes |
| `LookAtNode` | Turns the head to a point |
| `LimbIkNode`, `ChainIkNode` | Bring a hand or a tail to a point |
| `SpringNode` | Lets tails, hair, ears and clothes swing |

This character waves, stands on uneven ground and has a swinging tail:

<!-- given: PoseNode states, Spatial ground, Spatial character -->
```java
PoseNode waving = new LayerNode(states, new ClipNode("Wave"))
        .setMask("shoulder.R", 1).setWeightParameter("wave").setFadeTime(0.3f);

FootPlacementNode feet = new FootPlacementNode(waving, "hips", "foot.L", "foot.R");
feet.setGroundProbe(new SceneGroundProbe(ground)); // must not contain the character

SpringNode tail = new SpringNode(feet, "tail.001");
tail.setFrequency(3f);

AnimationGraphControl animation = new AnimationGraphControl(tail);
character.addControl(animation);
animation.setParameter("wave", true);
```

The names of joints come from your model. Call `feet.setWeight(0f)` while the character is in the air.

If a ragdoll or another control changes the joints as well, add it after the graph.

## Clips of other characters

`ClipRetargeter` plays a clip on a character with other proportions. Joints with similar names are matched, the
rest you name yourself:

<!-- given: Armature source, Armature target, AnimComposer sourceComposer, AnimComposer targetComposer -->
```java
ClipRetargeter retargeter = new ClipRetargeter(source, target);
retargeter.map("mixamorig:LeftArm", "upperArm_L");
targetComposer.addAnimClip(retargeter.retarget(sourceComposer.getAnimClip("Walk")));
```

Both models have to face the same way. If they don't, tell the difference with `setSourceToTarget`. If an animation
graph is already running on the target, call its `invalidate()` after adding clips.

`KeyframeReducer` makes imported clips smaller by leaving out keys that nobody can see.

## Crowds

A `CrowdNode` draws all characters that share a model together. Each one still has its own animation:

```java
CrowdNode crowd = new CrowdNode("crowd");
rootNode.attachChild(crowd);

Spatial model = assetManager.loadModel("Models/Oto/Oto.j3o");
BakedClips clips = BakedClips.bake(model, 30f, "Walk", "push");
for (int i = 0; i < 1000; i++) {
    Spatial character = CrowdNode.cloneCharacter(model);
    character.setLocalTranslation(i % 32 * 8f, 5f, i / 32 * 8f);
    crowd.addCharacter(character);
    character.getControl(AnimComposer.class).setCurrentAction("Walk");
    crowd.setBakedClips(character, clips); // optional
}
```

Baked clips are calculated once, so the processor has almost nothing left to do for these characters. Changes
between two clips are a little less exact. Use them for characters in the distance, and pass `null` to
`setBakedClips` to go back. They follow the `AnimComposer` while it plays a single clip. Characters with an animation
graph are always calculated by the processor, and so are mixed clips.

Let the distance to the camera decide, so that nearby characters stay exact:

<!-- given: CrowdNode crowd -->
```java
crowd.setLevels(cam,
        new CrowdLevel(0f, 1, false),   // near: joints in every frame
        new CrowdLevel(20f, 2, false),  // from 20 units on: every second frame
        new CrowdLevel(50f, 4, true));  // from 50 units on: baked clips
```

Without levels, characters play their baked clips at any distance.

`jme3test.model.anim.TestCrowd` switches between the three ways of drawing.

What to know:

* It works with the materials `PBRLighting`, `Lighting` and `Unshaded`. `crowd.isInstanced(character)` tells
  whether a character is drawn with the others.
* Characters with the same material share it. To change one, give it another material.
* Call `removeCharacter` before a character becomes a ragdoll. It stays attached to the node, but is drawn by itself.

## Limits

* Characters are drawn one by one if they have morph targets, lights or material parameter overrides of their own, or a
  negative scale.
* A crowd that casts shadows draws all of its characters, also those outside the view.
