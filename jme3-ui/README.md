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
| `com.jme3.ui.chart` | Charts and a performance panel |
| `com.jme3.ui.editor` | Docking, properties, node graphs, undo, 3D views and gizmos |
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
sign.setPixelsPerUnit(0);      // depends on the distance to the camera
sign.setLocalScale(0.01f);     // a hundred units are one meter
sign.setQueueBucket(Bucket.Transparent);
rootNode.attachChild(sign);

Interaction.of(door)
        .onState("hover", on -> highlight(door, on))
        .onClick(e -> open(door));
```

`UiState` listens to the root node of a `SimpleApplication`. Add other scenes with
`UiInput.addScene`.

## Examples

`jme3test.ui` in jme3-examples: `TestUiGame`, `TestUiWidgets` and `TestUiEditor`.
Run one with `./gradlew :jme3-examples:runExamples -Pexample=jme3test.ui.TestUiEditor`.

## Limits

* `overflow: hidden` does not cut tilted elements and other spatials inside of it.
* Touch input relies on the simulated mouse.
* Lines of Indic scripts are not reordered yet.
