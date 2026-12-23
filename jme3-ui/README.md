# jme3-ui

A user interface toolkit for games and for editor applications. Panels are
ordinary spatials, so they work on the screen and anywhere in a 3D scene, and any
other spatial can take part in clicks, hovering, dragging and actions.

```java
UiState ui = new UiState();
stateManager.attach(ui);
// Once the state has been initialized:
Button start = new Button("Start");
start.onClick(e -> startGame());
ui.getScreen().add(new Label("Hello").addClass("title"), start);
```

## Packages

| Package | Content |
|---|---|
| `com.jme3.ui` | `UiState`, `UiRoot` (a panel), `UiElement`, `Painter` for custom drawing |
| `com.jme3.ui.event` | Events, `Interaction` for any spatial, `UiAction` with shortcuts |
| `com.jme3.ui.style` | Style sheets and properties |
| `com.jme3.ui.widget` | Buttons, text fields, lists, trees, tables, menus, windows, tabs... |
| `com.jme3.ui.game` | Radial menu, inventory, markers over the world, map, subtitles, key settings |
| `com.jme3.ui.chart` | Charts, heat maps and frame profiles |
| `com.jme3.ui.editor` | Docking, properties, assets, timelines, node graphs, undo, 3D views and gizmos |
| `com.jme3.ui.font` | Fonts from `.ttf` and `.otf` files, sharp at any size |

## Styles

Style sheets (`.jss`) use a subset of CSS and are loaded by the asset manager.
`Interface/Styles/default.jss` is the default look. Put another sheet on top to
change its variables or anything else:

```css
root { --accent: #f0a63c; --radius: 14px; }
.skill { size: 64px; transition: scale 0.12s ease-out; &:hover { scale: 1.08; } }
```

```java
ui.getContext().addStyleSheet("Interface/Ui/game.jss");
```

Colors are sRGB, with or without gamma correction. Single elements can be styled
in code: `element.css("padding: 8px")` or `element.set(Styles.GAP, ...)`.

## In the 3D world

```java
UiRoot sign = new UiRoot(ui.getContext(), 260, 170);
sign.setPixelsPerUnit(0);      // no pixel grid, because it moves in 3D
sign.setLocalScale(0.01f);     // a hundred units are one meter
sign.setQueueBucket(Bucket.Transparent);
rootNode.attachChild(sign);

Interaction.of(door)
        .onState("hover", on -> highlight(door, on))
        .onClick(e -> open(door));
```

`UiState` listens to the root node of a `SimpleApplication`. Add other scenes with
`UiInput.addScene`.

## Input

* Text comes from the operating system, input methods included. `UiState` asks for it only while
  a text field has the keyboard, and the game does not get the keys that type.
* A gamepad moves the focus while a dialog or menu is open, or something has the focus.
  `UiState.setGamepadNavigation(false)` keeps it for the game.
* `UiInput.addModal` puts a dialog in front: only it gets events, and Escape calls its second
  parameter. `Window.openModal` does this.
* Clicks give the keyboard to what was clicked. `UiInput.setFocusedByClicks(false)` limits that to
  text fields, for games whose keys must keep working.
* `UiInput.setPointerRay` replaces the mouse with a ray, for example of a VR controller.

## For everybody

Four settings of the `UiContext` (`uiState.getContext()`) help people who see, hear or react differently. They can be changed
at any time:

| To help with this | Use |
|---|---|
| Small texts | `setTextScale(1.5f)`. Style sheets use the unit `sp` for sizes that have to grow with the texts |
| Weak contrast | `setHighContrast(true)`, which puts `Interface/Styles/high-contrast.jss` on top of all style sheets |
| Motion that makes people sick | `setReducedMotion(true)` shows changes at once |
| Not seeing the screen | `setNarrator(new Narrator(new SystemSpeech()))` speaks what has the focus or is below the pointer |

The narrator finds the names of most widgets by itself: from their text, the label before them or their tooltip. Give a
name to everything else, also to objects of the game: `Interaction.of(chest).setSpokenName("Chest").setSpokenRole("container")`.
Own widgets override `getSpokenValue`. `Narrator.say` tells what happens elsewhere, and `setTranslator` changes the
English words such as "button". Call `SystemSpeech.close` at the end of the game. Implement `Speech` to use another voice, or a program that reads the screen.

## Games

| To do this | Use |
|---|---|
| Choose one of a few things quickly, also with a stick | `RadialMenu` |
| Carry and sort things | `ItemGrid` |
| Show names and goals above things in the world | `WorldMarkers` |
| Show where the player is | `Minimap` |
| Show what is said | `Subtitles` |
| Let the player change keys | `KeyField`, and `KeyCap` to show one |
| Type with a gamepad | `OnScreenKeyboard` |

## Editors

| To do this | Use |
|---|---|
| Panels that the user arranges, also in windows | `DockPane`, whose layout is saved as text |
| Show and change a scene | `SceneView`, `SceneSelector`, `TransformGizmo`, `ViewGizmo` |
| Fly through a scene | `SceneView`: hold the right button and use W A S D, Q and E |
| Try the game's own 3D panels and clickable objects | `SceneView.setInput`, with the input of their `UiContext` |
| Text with several looks, links, icons and keys in it | `RichText`, also letter by letter with `typeOut`, and in `Subtitles` |
| Edit scripts and shaders | `CodeEditor` with a `Syntax`; `mark` shows messages of a compiler |
| Enter dates and times | `DateField`, `TimeField`, `DateTimeField`, `CalendarView`, and `PropertyPanel.date` and `time` |
| Take only sensible values | `TextInput.setCheck`, `NumberField` (which also calculates), `RangeSlider`, `TagField`, `Dropdown.setSearchable` |
| Share what is selected | `Selection` |
| Show and reorder the scene graph | `TreeView` with a `SceneMover` |
| Change properties of one or several objects | `PropertyPanel` |
| Choose assets | `AssetLibrary`, `AssetBrowser`, `AssetField` |
| Edit many things of the same kind | `Table`, whose columns can be moved, hidden, pinned and edited, and whose rows can be grouped (`Table.groupBy`) |
| Connect things | `NodeGraph` |
| Show numbers | `Chart` (with an axis on the right for `addRight`), `PieChart`, `HeatMap` |
| Find out why a frame is slow | `PerformancePanel`, `ProfilePanel` |
| Animate | `Timeline`, `Curve` with `CurveEditor`, `Gradient` with `GradientField` |
| Undo | `History`, which all of these take |
| Ask, tell and choose files | `MessageBox`, `Notifications`, `StatusBar`, `FileDialog` |
| Offer actions | `MenuBar`, `Menu` and `Toolbar`, all with the same `UiAction` |

## Examples

`jme3test.ui` in jme3-examples: `TestUiGame`, `TestUiWidgets` and `TestUiEditor`.
Run one with `./gradlew :jme3-examples:runExamples -Pexample=jme3test.ui.TestUiEditor`.

## Limits

* `overflow: hidden` does not cut tilted elements and other spatials inside of it.
* Touch input relies on the simulated mouse.
* Lists place rows exactly up to 16 million units, for example 600,000 rows of 26 units.
* Elements can't be cloned or saved. Take panels off a spatial before it is.
* Lines of Indic scripts are not reordered yet.
