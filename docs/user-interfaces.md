# User interfaces

`jme3-ui` builds everything from a health bar to an editor: buttons, lists, windows, charts, gizmos and more than fifty
other widgets. Panels are spatials. They work on the screen and in the 3D world, and every other spatial can be clicked
like a button.

This guide shows how to start. The [README of the module](../jme3-ui/README.md) lists what there is.

## Add it to your game

```groovy
def jmeVersion = '3.10.0-SNAPSHOT'
dependencies {
    implementation "org.jmonkeyengine:jme3-ui:$jmeVersion"
}
```

It needs no native library, and works next to the GUI node, Nifty and Lemur.

## A first menu

```java
public class MenuGame extends SimpleApplication {

    public static void main(String[] args) {
        new MenuGame().start();
    }

    @Override
    public void simpleInitApp() {
        flyCam.setDragToRotate(true); // or the mouse is not visible
        stateManager.attachAll(new UiState(), new MenuState());
    }

    private static class MenuState extends BaseAppState {

        private UiElement menu;

        @Override
        protected void initialize(Application app) {
            UiState ui = getState(UiState.class);
            ui.getContext().addStyleSheet("Interface/menu.jss");

            Label volume = new Label("Volume");
            Slider slider = new Slider(0f, 1f, 1f);
            slider.onChange(value -> app.getListener().setVolume(value));
            menu = new UiElement().id("menu").add(
                    new Label("My game").addClass("title"),
                    new Button("Play").addClass("primary").onClick(e -> setEnabled(false)),
                    volume, slider,
                    new Button("Quit").onClick(e -> app.stop()));

            // Escape no longer ends the game, but shows the menu.
            app.getInputManager().deleteMapping(SimpleApplication.INPUT_MAPPING_EXIT);
            ui.getInput().addAction(new UiAction("Menu", () -> setEnabled(!isEnabled())).shortcut("escape"));
        }

        @Override
        protected void onEnable() {
            getState(UiState.class).getScreen().add(menu);
        }

        @Override
        protected void onDisable() {
            menu.removeFromParent();
        }

        @Override
        protected void cleanup(Application app) {
        }
    }
}
```

`UiState` has to be initialized before you create widgets. That is why the menu is an app state of its own, attached
after it.

The look comes from a style sheet. This is `Interface/menu.jss` in your assets:

```css
root { --accent: #f0a63c; --on-accent: #24140a; --radius: 14px; }

#menu {
    position: absolute;
    left: 60px;
    top: 60px;
    width: 300px;
    gap: 12px;
    padding: 24px;
    border-radius: 18px;
    background: var(--surface);
}

.title { font-size: 36px; }
```

* It is a part of CSS: selectors by type, `.class`, `#id` and `:state`, flexible boxes and grids, variables, shadows and
  transitions.
* `Interface/Styles/default.jss` is the default look, and starts with the variables that you can change.
* A mistake in a style sheet is an error when it is loaded. For the start and end of a row, write `start` and `end`.
* `ui.setScale(1.5f)` makes everything larger. Text stays sharp.

## Show the state of the game

Elements keep what you set. Change them when something happens, and not in every frame:

<!-- given: UiState ui, Spatial enemy, Runnable castSpell -->
```java
ProgressBar health = new ProgressBar(1f);
ui.getScreen().add(new UiElement().css("position: absolute; left: 20px; top: 20px; width: 220px").add(health));
health.setValue(0.6f);

// A name that follows something in the world
WorldMarkers markers = new WorldMarkers(cam);
ui.getScreen().add(markers);
markers.follow(enemy, 2f, new Label("Goblin"));

// One action for a button and a key
UiAction spell = new UiAction("Magic", castSpell).shortcut("q");
ui.getInput().addAction(spell);
ui.getScreen().add(new Button(spell).css("position: absolute; right: 20px; bottom: 20px"));

// A question that has to be answered first
new MessageBox(MessageKind.QUESTION, "Quit?", "What is not saved is lost.")
        .option("Quit", this::stop).dangerous().cancel("Stay").openModal(ui.getScreen());
```

Games also get a radial menu, an inventory, a map, subtitles, fields to change keys, and a keyboard for gamepads. See
[Games](../jme3-ui/README.md#games).

## In the 3D world

Any spatial can take part, without a panel:

<!-- given: Spatial door, Runnable openDoor -->
```java
Interaction.of(door)
        .onState("hover", on -> door.setLocalScale(on ? 1.05f : 1f))
        .onClick(e -> openDoor.run());
```

And a panel can stand anywhere:

<!-- given: UiState ui -->
```java
UiRoot sign = new UiRoot(ui.getContext(), 260, 120);
sign.add(new Label("Pull the lever"), new Button("Pull"));
sign.setPixelsPerUnit(0);  // it moves, so don't align it to pixels
sign.setLocalScale(0.01f); // a hundred units are one meter
sign.setQueueBucket(RenderQueue.Bucket.Transparent);
rootNode.attachChild(sign);
```

`UiState` listens to the root node of a `SimpleApplication`. Add other scenes with `ui.addScene(scene, viewPort)`.

## Input

* While a text field has the keyboard, the game does not get the keys that type.
* A click on a button takes the keyboard focus. If the keys of your game must keep working, call
  `ui.getInput().setFocusedByClicks(false)`.
* A gamepad moves the focus while a dialog or popup is open, or when something has the focus. To let a gamepad use a
  menu of your own from the start, make it a `Window` and show it with `openModal`.

[Audio and input](audio-and-input.md) has more about input.

## Tools and editors

The package `com.jme3.ui.editor` has what an editor needs: panels that can be docked, a view of a scene, gizmos to move
things, properties, and undo. This is a small one. `level` must be attached to the root node, which updates it:

<!-- given: UiState ui, Node level -->
```java
History history = new History();
Selection<Spatial> selection = new Selection<>();
SceneView view = new SceneView(renderManager, level, 4);
TransformGizmo gizmo = new TransformGizmo(view.getCamera());
gizmo.setHistory(history);
view.add(new SceneSelector(view, selection), gizmo);
PropertyPanel properties = new PropertyPanel().setHistory(history);
selection.onChange(items -> {
    gizmo.setTargets(items);
    properties.clear();
    properties.spatials(items);
});

DockPane dock = new DockPane();
dock.css("flex: 1");
dock.dock("Scene", view, DockPane.Side.CENTER, 1f);
dock.dock("Properties", properties.scrolling(), DockPane.Side.RIGHT, 0.3f);
ui.getScreen().add(dock);
ui.getInput().addAction(history.getUndoAction());
ui.getInput().addAction(history.getRedoAction());
```

`ui.getScreen().add(new PerformancePanel(this))` shows how long frames take, in any game.

## Examples

| Example | Shows |
|---|---|
| `jme3test.ui.TestUiGame` | A game with a style of its own, and panels and lanterns to click in the world |
| `jme3test.ui.TestUiWidgets` | All widgets |
| `jme3test.ui.TestUiEditor` | An editor for scenes |

## Limits

* Panels can't be cloned or saved. Take them off a spatial before you save it.
* `overflow: hidden` does not cut tilted elements.
* Touch input arrives as mouse input, so there are no gestures with several fingers.
* Nobody has tried it with a real gamepad or an input method, for example for Chinese, yet.

## The scene editor

[jme3-editor](../jme3-editor/README.md) opens and saves j3o scenes. It is an application made only with this toolkit, so
its source also shows how panels, menus, gizmos, an asset browser and undo work together.
