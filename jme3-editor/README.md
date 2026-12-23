# Scene editor

Opens j3o scenes and models, and glTF, GLB, OBJ and Ogre `.scene` models, and saves j3o scenes. It is made with
[jme3-ui](../jme3-ui/README.md) and shows scenes with the lighting of the frame graph. Games do not need this module.

    ./gradlew :jme3-editor:run --args="path/to/assets Scenes/MyScene.j3o"

Both arguments can be left out. The editor then opens the asset folder that it used last. Everything is loaded through
the asset manager, so choose the folder that is the root of your assets, for example `src/main/resources`.

## Use

- Drag models from the asset browser into the view, or double-click one to open it. Drop a j3m file on an object to
  give it that material.
- `W` moves, `E` turns and `R` scales what is selected. `F` shows it, `P` selects its parent.
- `Ctrl+Z` undoes and `Ctrl+Shift+Z` does it again. `Ctrl+D` duplicates, `Ctrl+G` groups, `Delete` deletes.
- Hold the right mouse button and drag to look around, or fly with `W`, `A`, `S`, `D`. The middle button pans, and the
  wheel comes closer.
- Scenes without lights are shown with a studio light that is not saved. "View / Modern lighting" switches shadows,
  ambient occlusion and bloom off.

## Own classes

Scenes with controls or other classes of a game need these classes. Add the jar with
"File / Add classes of the game...", or start with `--classes path/to/game.jar`. Without them the scene is not opened,
because the unknown parts would be missing after the next save. Controls do not run in the editor.

## How it protects scenes

- Before a file is replaced, the editor reads what it is about to write, and compares all of it with the scene. If
  anything would be lost, it says what, and leaves the file as it is.
- The version before is kept beside the scene, as `.MyScene.j3o.backup`.
- If a part of a scene can't be read, such as a missing texture, the editor tells you, and only saves under another
  name.
- A material from a j3m file is always loaded from that file, so it can't be changed in the scene. "Edit a copy" gives
  the object its own material.
- Linked models (`AssetLinkNode`) and terrains can be moved, but their insides can't be changed.

## Tests

`./gradlew :jme3-editor:test` checks opening, saving and all commands. This one uses the editor with a mouse and a
keyboard, and saves pictures of every screen:

    ./gradlew :jme3-editor:editorPictures -Ppictures="build/pictures 1600 960"

Add `saves` to check that drawing a scene does not change what is saved, or `motion` for frames with a moving camera.
