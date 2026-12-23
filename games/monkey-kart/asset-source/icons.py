"""Photographs the item models for the race display, on a clear background.

Usage: python icons.py <resources directory> [icon ...]
Needs: pip install bpy==5.3.1 pillow
"""
import math
import os
import sys

import bpy
from mathutils import Vector
from PIL import Image, ImageFilter

# name: (model, view angle in degrees, height of the camera)
ICONS = {
    "BANANA_PEEL": ("BananaPeel", -70, .35),
    "COCONUT": ("Coconut", -75, .30),
    "PARROT": ("Parrot", -60, .25),
    "CHILI": ("Chili", -90, .10),
    "LEAF_SHIELD": ("LeafShield", -90, .55),
    "THUNDER_DRUM": ("Drum", -90, .45),
    "ECHO_MASK": ("EchoMask", -72, .10),
    "STICKY_GUM": ("GumStick", -80, .15),
    "TICKING_PARCEL": ("Parcel", -62, .45),
    "GOLDEN_MANGO": ("Mango", -80, .15),
    "RHINO_CHARGE": ("Rhino", -62, .22),
}


def photograph(resources, name, model, angle, height):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=f"{resources}/Models/Items/{model}.glb")
    scene = bpy.context.scene
    for wing, turn in (("WingL", -58), ("WingR", 58)):
        if wing in bpy.data.objects:
            # Raised, so that the bird fills the picture.
            bpy.data.objects[wing].rotation_mode = "XYZ"
            bpy.data.objects[wing].rotation_euler = (0, math.radians(turn), 0)
    bpy.context.view_layer.update()
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 48
    scene.cycles.use_denoising = True
    scene.render.film_transparent = True
    scene.render.resolution_x = scene.render.resolution_y = 512
    scene.view_settings.view_transform = "Standard"
    world = bpy.data.worlds.new("World")
    scene.world = world
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs[0].default_value = (.75, .85, 1, 1)
    world.node_tree.nodes["Background"].inputs[1].default_value = .9
    corners = [o.matrix_world @ Vector(c) for o in bpy.data.objects if o.type == "MESH" for c in o.bound_box]
    low = Vector([min(c[i] for c in corners) for i in range(3)])
    high = Vector([max(c[i] for c in corners) for i in range(3)])
    middle = (low + high) / 2
    light = bpy.data.objects.new("Sun", bpy.data.lights.new("Sun", "SUN"))
    light.data.energy = 2.6
    light.data.angle = .2
    light.rotation_euler = (math.radians(48), 0, math.radians(angle + 90 - 35))
    scene.collection.objects.link(light)
    camera = bpy.data.objects.new("Camera", bpy.data.cameras.new("Camera"))
    camera.data.type = "ORTHO"
    a = math.radians(angle)
    away = Vector((math.cos(a), math.sin(a), height)).normalized()
    camera.location = middle + away * 10
    camera.rotation_euler = (-away).to_track_quat("-Z", "Y").to_euler()
    scene.collection.objects.link(camera)
    scene.camera = camera
    bpy.context.view_layer.update()
    inverse = camera.matrix_world.inverted()
    seen = [inverse @ (o.matrix_world @ v.co) for o in bpy.data.objects if o.type == "MESH"
            for v in o.data.vertices]
    xs, ys = [p.x for p in seen], [p.y for p in seen]
    offset = Vector(((max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2, 0))
    camera.location += camera.matrix_world.to_3x3() @ offset
    camera.data.ortho_scale = max(max(xs) - min(xs), max(ys) - min(ys)) * 1.16
    scene.render.filepath = f"/tmp/icon_{name}.png"
    bpy.ops.render.render(write_still=True)

    picture = Image.open(scene.render.filepath).convert("RGBA")
    if name.startswith("GOLDEN"):
        # Between orange and yellow, unlike the fruit on the road.
        red, green, blue, alpha = picture.split()
        picture = Image.merge("RGBA", (red.point(lambda v: min(255, int(v * 1.12))),
                                       green.point(lambda v: min(255, int(v * 1.28))), blue, alpha))
    # A dark outline keeps the icon readable on any background.
    outline = picture.getchannel("A").filter(ImageFilter.MaxFilter(15)).filter(ImageFilter.GaussianBlur(2))
    result = Image.new("RGBA", picture.size, (38, 20, 10, 0))
    result.putalpha(outline)
    result.alpha_composite(picture)
    os.makedirs(f"{resources}/Interface/Items", exist_ok=True)
    result.resize((192, 192), Image.LANCZOS).save(f"{resources}/Interface/Items/{name}.png")


if __name__ == "__main__":
    for icon in sys.argv[2:] or ICONS:
        photograph(sys.argv[1], icon, *ICONS[icon])
