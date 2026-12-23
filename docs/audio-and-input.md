# Audio and input

## Volume settings

Put sounds into groups, and change the group:

```java
AudioNode music = new AudioNode(assetManager, "Sound/Environment/Nature.ogg", AudioData.DataType.Stream);
music.setPositional(false);
music.setGroup(AudioGroup.get("Music"));
music.play();

AudioGroup.get("Music").setVolume(0.5f);           // a slider in the settings
AudioGroup.get("Music").fadeVolume(0.2f, 1.5f);    // quieter while someone speaks
AudioGroup.get("Effects").setPaused(true);        // the pause menu
AudioGroup.get("Effects").setHighFreqVolume(0.2f); // muffled, under water
```

Fading changes the volume of the group, so fade back to the player's own setting afterwards. Muffling needs a sound
system that supports audio effects.

A group exists as soon as you ask for its name. Groups can be inside other groups with `setParent`. The name of
the group is saved with the sound in `.j3o` files.

## Sounds in the world

<!-- given: AudioNode fire, AudioNode footsteps, Node walls -->
```java
fire.addControl(new AudioOcclusionControl(listener, walls)); // muffled behind walls
fire.setPriority(10);                                       // heard before others
audioRenderer.setHeadphoneMode(HeadphoneMode.On);            // tells front from back
```

Usually 64 sounds can be heard at once. If more are playing, those with the highest priority are heard, and
among them the loudest. The others go on silently, and come back when there is room.

A sound in the world has to be a mono file, or `play()` throws an exception. For stereo files, call
`setPositional(false)`, as for the music above.

Use few and simple meshes for the walls. Offer headphone mode as a setting: with speakers it sounds wrong.

## Jump to a time

`setTimeOffset` also works while a sound is playing, for WAV and OGG, and for streams:

```java
AudioNode track = new AudioNode(assetManager, "Sound/Environment/Nature.ogg", AudioData.DataType.Stream);
track.setPositional(false);
track.play();
track.setTimeOffset(12f);
```

The exception is a stream that was loaded with an `AudioKey` whose `streamCache` is off.

## Text input

Key events don't tell what somebody types: think of accents, or Chinese. Ask for text instead:

```java
inputManager.addRawInputListener(new RawInputListenerAdapter() {
    @Override
    public void onTextInput(TextInputEvent event) {
        System.out.println("Typed: " + event.getText());
    }
});
inputManager.startTextInput(); // when a text field gets the keyboard
inputManager.stopTextInput();  // when it loses it
```

Key events still arrive meanwhile. Turn off the controls of your game while somebody types, or a W in a name also
makes the character walk.

`inputManager.getClipboardText()` and `setClipboardText` copy and paste. The text fields of
[jme3-ui](../jme3-ui/README.md) do all of this for you.

## Menus with a gamepad

The engine can turn a D-pad, a stick and buttons into simple steps:

```java
inputManager.setNavigationEventsEnabled(true);
inputManager.addRawInputListener(new RawInputListenerAdapter() {
    @Override
    public void onNavigation(NavigationEvent event) {
        if (event.isPressed() && event.getAction() == NavigationEvent.Action.ACCEPT) {
            System.out.println("Chosen");
            event.setConsumed(); // the game doesn't get this button
        }
    }
}, 100); // a higher priority gets events first
```

## Small things

* `event.getModifiers()` tells which of Shift, Ctrl, Alt and the Windows or Command key were held, as bits of
  `KeyModifiers`.
* `MouseMotionEvent.getScrollY()` counts notches of the wheel, also parts of one. Up is positive.
* `inputManager.setCursorShape(CursorShape.TEXT)` shows a cursor of the operating system. It needs LWJGL 3.
* Unplugged gamepads release what they held, and `getJoysticks()` follows what is connected.

## Limits

* Tested on Linux with simulated gamepads and sound devices. A real gamepad, a real input method and real
  headphones are untested, and so are Windows, macOS and Android.
