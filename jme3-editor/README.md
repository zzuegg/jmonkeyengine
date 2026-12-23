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
because the unknown parts would be missing after the next save. Controls are not updated in the editor, so nothing
moves. Those that turn something to the camera while it is drawn still do, and the editor takes that back before it
saves.

## How it protects scenes

- Before a file is replaced, the editor reads what it is about to write, and compares all of it with the scene. If
  anything would be lost, it says what, and leaves the file as it is.
- The version before is kept beside the scene, as `.MyScene.j3o.backup`.
- If a part of a scene can't be read, such as a missing texture, the editor tells you, and only saves under another
  name. Such a scene keeps the names of missing textures, and is complete again when the files are back.
- A material from a j3m file is always loaded from that file, so it can't be changed in the scene. "Edit a copy" gives
  the object its own material.
- Linked models (`AssetLinkNode`), terrains and instanced nodes can be moved, but their insides can't be changed.

- If the editor has to stop because of an error, it saves the changes as `Rescued 1.j3o` in the asset folder.

## Limits

- Undoing a typed angle after the object was also turned with the handles can give another rotation.
- With more than 200 objects selected, the panel shows no properties. All commands still work.
- It has not been tried on a real graphics card, Windows or macOS.

## Tests

`./gradlew :jme3-editor:test` checks opening, saving and all commands. This one uses the editor with a mouse and a
keyboard, and saves pictures of every screen:

    ./gradlew :jme3-editor:editorPictures -Ppictures="build/pictures 1600 960"

Add `saves` to check that drawing a scene does not change what is saved, `first` to start without a folder, or `motion`
for frames with a moving camera.
