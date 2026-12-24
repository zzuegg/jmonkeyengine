"""Builds the game's models with Blender's Python module and exports them as .glb files.

Usage: python models.py <output directory> [model name ...]
Needs: pip install bpy==5.3.1 numpy

Every model is made here from scratch, so they carry the game's own license. Units are metres,
models face -Y in Blender, which is +Z in the engine. Materials only carry a name and a plain
colour: the game replaces them by Materials/<name>.j3m where that file exists.
"""
import math
import os
import random
import sys

import bpy
from mathutils import Matrix, Vector

COLOURS = {
    # name: (red, green, blue, metallic, roughness, emission)
    "Paint": (0.75, 0.05, 0.03, 0.25, 0.28, 0),
    "PaintTrim": (0.95, 0.62, 0.04, 0.1, 0.35, 0),
    "Plastic": (0.025, 0.026, 0.03, 0.0, 0.5, 0),
    "Seat": (0.10, 0.045, 0.02, 0.0, 0.6, 0),
    "Metal": (0.62, 0.62, 0.65, 1.0, 0.3, 0),
    "DarkMetal": (0.16, 0.16, 0.18, 1.0, 0.45, 0),
    "Gold": (0.95, 0.62, 0.18, 1.0, 0.25, 0),
    "Rubber": (0.022, 0.022, 0.024, 0.0, 0.85, 0),
    "Headlight": (1.0, 0.93, 0.7, 0.0, 0.2, 2.5),
    "Fur": (0.23, 0.105, 0.04, 0.0, 0.85, 0),
    "Skin": (0.80, 0.50, 0.30, 0.0, 0.6, 0),
    "Eye": (0.9, 0.9, 0.88, 0.0, 0.15, 0),
    "Pupil": (0.012, 0.009, 0.007, 0.0, 0.1, 0),
    "Cloth": (0.1, 0.25, 0.7, 0.0, 0.8, 0),
    "Crowd": (1.0, 1.0, 1.0, 0.0, 0.8, 0),
    "Varnish": (1.0, 1.0, 1.0, 0.0, 0.25, 0),
    "TrampolineCloth": (0.85, 0.12, 0.10, 0.0, 0.6, 0),
    "Bark": (0.36, 0.25, 0.15, 0.0, 0.9, 0),
    "PalmLeaf": (0.10, 0.27, 0.035, 0.0, 0.5, 0),
    "Needles": (0.045, 0.11, 0.06, 0.0, 0.75, 0),
    "Planks": (0.40, 0.26, 0.13, 0.0, 0.8, 0),
    "RoofTiles": (0.04, 0.16, 0.17, 0.0, 0.35, 0),
    "Plaster": (0.80, 0.74, 0.64, 0.0, 0.85, 0),
    "Lacquer": (0.46, 0.035, 0.022, 0.0, 0.42, 0),
    "PaperGlow": (1.0, 0.62, 0.28, 0.0, 0.8, 1.6),
    "Blossom": (0.80, 0.36, 0.44, 0.0, 0.7, 0),
    "BlossomLight": (0.95, 0.66, 0.70, 0.0, 0.7, 0),
    "KarstStone": (0.52, 0.49, 0.47, 0.0, 0.9, 0),
    "CloudPuff": (0.95, 0.92, 0.95, 0.0, 1.0, 0.2),
    "SnowCap": (0.86, 0.90, 0.97, 0.0, 0.75, 0),
    "SnowLumps": (0.86, 0.90, 0.97, 0.0, 0.75, 0),
    "Ice": (0.45, 0.72, 0.88, 0.0, 0.12, 0),
    "Leaf": (0.07, 0.22, 0.03, 0.0, 0.55, 0),
    "LeafLight": (0.20, 0.38, 0.05, 0.0, 0.55, 0),
    "Flower": (0.85, 0.08, 0.22, 0.0, 0.6, 0),
    "Basalt": (0.075, 0.066, 0.068, 0.0, 0.7, 0),
    "Magma": (1.0, 0.25, 0.02, 0.0, 1.0, 3.0),
    "Rock": (0.33, 0.30, 0.26, 0.0, 0.9, 0),
    "Coconut": (0.21, 0.11, 0.045, 0.0, 0.85, 0),
    "Banana": (0.95, 0.70, 0.05, 0.0, 0.45, 0),
    "BananaInside": (0.95, 0.88, 0.62, 0.0, 0.6, 0),
    "BananaTip": (0.10, 0.06, 0.02, 0.0, 0.8, 0),
    "Wood": (0.45, 0.27, 0.12, 0.0, 0.75, 0),
    "Bamboo": (0.62, 0.50, 0.20, 0.0, 0.45, 0),
    "Banner": (0.9, 0.35, 0.05, 0.0, 0.7, 0),
    "Checker": (0.9, 0.9, 0.9, 0.0, 0.6, 0),
    "Crystal": (0.10, 0.75, 0.80, 0.0, 0.1, 1.2),
    "FeatherRed": (0.80, 0.04, 0.03, 0.0, 0.6, 0),
    "FeatherBlue": (0.03, 0.20, 0.75, 0.0, 0.6, 0),
    "FeatherYellow": (0.95, 0.65, 0.04, 0.0, 0.6, 0),
    "TempleStone": (0.52, 0.42, 0.33, 0.0, 0.9, 0),
    "TemplePaint": (0.55, 0.10, 0.05, 0.0, 0.8, 0),
    "Fire": (1.0, 0.45, 0.08, 0.0, 1.0, 4.0),
    "DrumSkin": (0.9, 0.8, 0.6, 0.0, 0.6, 0),
    "Ruin": (0.46, 0.43, 0.35, 0.0, 0.9, 0),
    "SignPaint": (1.0, 0.62, 0.06, 0.0, 0.6, 0.8),
    "MangoSkin": (0.95, 0.42, 0.05, 0.0, 0.4, 0),
    "LanternPaper": (0.95, 0.60, 0.22, 0.0, 0.8, 0),
    "Wave": (1.0, 0.8, 0.4, 0.0, 1.0, 0),
    "Rope": (0.50, 0.38, 0.22, 0.0, 0.9, 0),
    "Bronze": (0.72, 0.42, 0.16, 1.0, 0.3, 0),
    "Mushroom": (0.62, 0.40, 0.22, 0.0, 0.8, 0),
    "GlowCap": (0.25, 0.85, 0.75, 0.0, 0.6, 2.0),
    "BarkInside": (0.45, 0.30, 0.17, 0.0, 0.9, 0),
    "WindowLight": (1.0, 0.6, 0.2, 0.0, 0.8, 2.0),
    "LampLight": (1.0, 0.6, 0.2, 0.0, 0.8, 2.0),
    "SignalLight": (0.2, 0.9, 0.3, 0.0, 0.5, 2.0),
    "StripesRed": (0.66, 0.06, 0.07, 0.0, 0.8, 0),
    "StripesBlue": (0.05, 0.22, 0.42, 0.0, 0.8, 0),
    "ClockFace": (0.95, 0.85, 0.66, 0.0, 0.6, 0.3),
    "Bulb": (1.0, 0.7, 0.35, 0.0, 0.8, 2.0),
    "Brass": (0.80, 0.52, 0.18, 1.0, 0.35, 0),
    "PaintCream": (0.90, 0.78, 0.56, 0.0, 0.5, 0),
    "PaintBlue": (0.05, 0.16, 0.34, 0.0, 0.45, 0),
    "ParcelPaper": (0.62, 0.38, 0.17, 0.0, 0.8, 0),
    "Gum": (0.95, 0.22, 0.45, 0.0, 0.18, 0),
    "EchoWood": (0.13, 0.06, 0.20, 0.0, 0.5, 0.3),
    "EchoGlow": (0.10, 0.75, 0.65, 0.0, 0.6, 1.5),
    "Beak": (0.05, 0.045, 0.04, 0.0, 0.35, 0),
}


def material(name):
    found = bpy.data.materials.get(name)
    if found:
        return found
    r, g, b, metallic, roughness, emission = COLOURS[name]
    made = bpy.data.materials.new(name)
    made.use_nodes = True
    shader = next(n for n in made.node_tree.nodes if n.type == "BSDF_PRINCIPLED")
    shader.inputs["Base Color"].default_value = (r, g, b, 1)
    shader.inputs["Metallic"].default_value = metallic
    shader.inputs["Roughness"].default_value = roughness
    if emission:
        shader.inputs["Emission Color"].default_value = (r, g, b, 1)
        shader.inputs["Emission Strength"].default_value = emission
    return made


def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.scene.render.engine = "CYCLES"
    bpy.context.scene.cycles.samples = 48
    world = bpy.data.worlds.new("World")
    bpy.context.scene.world = world


def mesh_object(name, vertices, faces, mat, uvs=None, smooth=True):
    """uvs, if given, holds one pair per vertex."""
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([tuple(v) for v in vertices], [], faces)
    mesh.validate()
    layer = mesh.uv_layers.new(name="UVMap")
    for loop in mesh.loops:
        v = mesh.vertices[loop.vertex_index]
        if uvs:
            layer.data[loop.index].uv = uvs[loop.vertex_index]
        else:
            layer.data[loop.index].uv = (v.co.x + v.co.y * 0.37, v.co.z + v.co.y * 0.61)
    mesh.materials.append(material(mat))
    for polygon in mesh.polygons:
        polygon.use_smooth = smooth
    result = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(result)
    return result


def apply(obj, kind, **settings):
    modifier = obj.modifiers.new(kind, kind)
    for key, value in settings.items():
        setattr(modifier, key, value)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.modifier_apply(modifier=modifier.name)
    return obj


def bevel(obj, width, segments=3):
    apply(obj, "BEVEL", width=width, segments=segments, limit_method="ANGLE", angle_limit=0.6)
    apply(obj, "WEIGHTED_NORMAL", keep_sharp=True)
    return obj


def place(obj, at=(0, 0, 0), turn=(0, 0, 0), scale=(1, 1, 1)):
    obj.data.transform(
        Matrix.Translation(at)
        @ Matrix.Rotation(math.radians(turn[2]), 4, "Z")
        @ Matrix.Rotation(math.radians(turn[1]), 4, "Y")
        @ Matrix.Rotation(math.radians(turn[0]), 4, "X")
        @ Matrix.Diagonal((*scale, 1)))
    if scale[0] * scale[1] * scale[2] < 0:
        obj.data.flip_normals()
    return obj


def box(size, mat, at=(0, 0, 0), turn=(0, 0, 0), round_edges=0.02):
    x, y, z = (s / 2 for s in size)
    v = [(-x, -y, -z), (x, -y, -z), (x, y, -z), (-x, y, -z),
         (-x, -y, z), (x, -y, z), (x, y, z), (-x, y, z)]
    f = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)]
    made = mesh_object("box", v, f, mat)
    if round_edges:
        bevel(made, round_edges)
    return place(made, at, turn)


def ball(radius, mat, at=(0, 0, 0), turn=(0, 0, 0), scale=(1, 1, 1), segments=24, rings=14):
    v, uv, f = [], [], []
    for r in range(rings + 1):
        a = math.pi * r / rings
        for s in range(segments + 1):
            b = 2 * math.pi * s / segments
            v.append((radius * math.sin(a) * math.cos(b), radius * math.sin(a) * math.sin(b),
                      radius * math.cos(a)))
            uv.append((s / segments * 2, r / rings))
    w = segments + 1
    for r in range(rings):
        for s in range(segments):
            quad = (r * w + s, (r + 1) * w + s, (r + 1) * w + s + 1, r * w + s + 1)
            if r == 0:
                f.append(quad[:3])
            elif r == rings - 1:
                f.append((quad[0], quad[1], quad[3]))
            else:
                f.append(quad)
    return place(mesh_object("ball", v, f, mat, uv), at, turn, scale)


def tube(points, radii, mat, segments=12, caps=True, uv_length=1.0):
    """A round tube along points, with one radius for each or one for all."""
    points = [Vector(p) for p in points]
    if not isinstance(radii, (list, tuple)):
        radii = [radii] * len(points)
    v, uv, f = [], [], []
    side = None
    along = 0
    for i, p in enumerate(points):
        ahead = points[min(i + 1, len(points) - 1)] - points[max(i - 1, 0)]
        ahead.normalize()
        if side is None:
            side = ahead.orthogonal().normalized()
        side = (side - ahead * side.dot(ahead)).normalized()
        other = ahead.cross(side)
        if i:
            along += (p - points[i - 1]).length
        for s in range(segments + 1):
            a = 2 * math.pi * s / segments
            v.append(p + (side * math.cos(a) + other * math.sin(a)) * radii[i])
            uv.append((s / segments, along * uv_length))
    w = segments + 1
    for i in range(len(points) - 1):
        for s in range(segments):
            f.append((i * w + s, i * w + s + 1, (i + 1) * w + s + 1, (i + 1) * w + s))
    if caps:
        for i, flip in ((0, True), (len(points) - 1, False)):
            start = len(v)
            v += [v[i * w + s] for s in range(segments)]
            uv += [(math.cos(2 * math.pi * s / segments) * .5 + .5,
                    math.sin(2 * math.pi * s / segments) * .5 + .5) for s in range(segments)]
            loop = list(range(start, start + segments))
            f.append(tuple(reversed(loop)) if flip else tuple(loop))
    return mesh_object("tube", v, f, mat, uv)


def star(radius, height, mat):
    """A star with five points that lies flat, raised in the middle. One point looks along y."""
    v = [Vector((0, 0, height))]
    for i in range(10):
        a, r = math.pi * (.5 + i / 5), radius * (.45 if i % 2 else 1)
        v.append(Vector((r * math.cos(a), r * math.sin(a), 0)))
    f = [(0, 1 + i, 1 + (i + 1) % 10) for i in range(10)]
    return mesh_object("star", v, f, mat, [(p.x / radius * .5 + .5, p.y / radius * .5 + .5) for p in v])


def curve(points, steps=8):
    """Smooths a list of points with a Catmull-Rom curve."""
    p = [Vector(q) for q in points]
    p = [p[0] * 2 - p[1]] + p + [p[-1] * 2 - p[-2]]
    result = []
    for i in range(1, len(p) - 2):
        for s in range(steps):
            t = s / steps
            result.append(0.5 * ((2 * p[i]) + (p[i + 1] - p[i - 1]) * t
                                 + (2 * p[i - 1] - 5 * p[i] + 4 * p[i + 1] - p[i + 2]) * t * t
                                 + (3 * p[i] - p[i - 1] - 3 * p[i + 1] + p[i + 2]) * t ** 3))
    result.append(p[-2])
    return result


def loft(sections, mat, segments=28):
    """A smooth hull through (y, centre x, centre z, half width, half height, squareness)."""
    fine = []
    for i in range(len(sections) - 1):
        a, b = sections[i], sections[i + 1]
        before = sections[max(i - 1, 0)]
        after = sections[min(i + 2, len(sections) - 1)]
        for s in range(4):
            t = s / 4
            fine.append([0.5 * (2 * q1 + (q2 - q0) * t + (2 * q0 - 5 * q1 + 4 * q2 - q3) * t * t
                                + (3 * q1 - q0 - 3 * q2 + q3) * t ** 3)
                         for q0, q1, q2, q3 in zip(before, a, b, after)])
    fine.append(list(sections[-1]))
    v, uv, f = [], [], []
    for y, cx, cz, hw, hh, square in fine:
        power = 2 / max(square, 1.0)
        for s in range(segments + 1):
            a = 2 * math.pi * s / segments
            c, d = math.cos(a), math.sin(a)
            v.append((cx + hw * math.copysign(abs(c) ** power, c), y,
                      cz + hh * math.copysign(abs(d) ** power, d)))
            uv.append((s / segments, y))
    w = segments + 1
    for i in range(len(fine) - 1):
        for s in range(segments):
            f.append((i * w + s, i * w + s + 1, (i + 1) * w + s + 1, (i + 1) * w + s))
    f.append(tuple(range(segments)))
    f.append(tuple(reversed(range((len(fine) - 1) * w, (len(fine) - 1) * w + segments))))
    made = mesh_object("loft", v, f, mat, uv)
    made.data.flip_normals()
    return made


def lathe(profile, mat, segments=32):
    """Turns a list of (radius, x) around the X axis."""
    v, uv, f = [], [], []
    for i, (radius, x) in enumerate(profile):
        for s in range(segments + 1):
            a = 2 * math.pi * s / segments
            v.append((x, radius * math.cos(a), radius * math.sin(a)))
            uv.append((s / segments * 4, i / len(profile)))
    w = segments + 1
    for i in range(len(profile) - 1):
        for s in range(segments):
            f.append((i * w + s, i * w + s + 1, (i + 1) * w + s + 1, (i + 1) * w + s))
    return mesh_object("lathe", v, f, mat, uv)


def join(name, parts, at=(0, 0, 0)):
    """Joins parts into one object whose origin is moved to the given place."""
    bpy.ops.object.select_all(action="DESELECT")
    for part in parts:
        part.select_set(True)
    bpy.context.view_layer.objects.active = parts[0]
    if len(parts) > 1:
        bpy.ops.object.join()
    made = bpy.context.view_layer.objects.active
    made.name = name
    made.data.name = name
    made.data.transform(Matrix.Translation(-Vector(at)))
    made.location = at
    return made


def bake_occlusion(objects, distance=0.6, floor=0.25):
    """Stores how much light reaches each vertex as its colour."""
    scene = bpy.context.scene
    scene.world.light_settings.distance = distance
    for obj in objects:
        colours = obj.data.color_attributes.new("Color", "FLOAT_COLOR", "POINT")
        obj.data.color_attributes.active_color = colours
        obj.data.attributes.active_color = colours
        bpy.ops.object.select_all(action="DESELECT")
        obj.select_set(True)
        bpy.context.view_layer.objects.active = obj
        bpy.ops.object.bake(type="AO", target="VERTEX_COLORS")
        for item in colours.data:
            light = floor + (1 - floor) * min(1.0, item.color[0] * 1.15)
            item.color = (light, light, light, 1)


def export(directory, name):
    path = os.path.join(directory, name + ".glb")
    for obj in bpy.data.objects:
        # The materials multiply by the vertex colour, so every mesh needs one.
        if obj.type == "MESH" and not obj.data.color_attributes:
            colours = obj.data.color_attributes.new("Color", "FLOAT_COLOR", "POINT")
            for item in colours.data:
                item.color = (1, 1, 1, 1)
            obj.data.color_attributes.active_color = colours
    bpy.ops.export_scene.gltf(
        filepath=path, export_format="GLB", export_yup=True, export_apply=True,
        export_tangents=False, export_vertex_color="ACTIVE", export_all_vertex_colors=False,
        export_active_vertex_color_when_no_material=True, export_animations=False)
    triangles = sum(len(p.vertices) - 2 for o in bpy.data.objects if o.type == "MESH"
                    for p in o.data.polygons)
    print(f"{name}: {triangles} triangles, {os.path.getsize(path) // 1024} KB")


# --- Karts --------------------------------------------------------------------------------------

def wheel(name, at, radius, width, side):
    h = width / 2
    tyre = [(radius * .62, -h * .8), (radius * .80, -h), (radius * .93, -h * .93),
            (radius * .99, -h * .68), (radius, -h * .30), (radius * .955, -h * .27),
            (radius * .955, -h * .20), (radius, -h * .17), (radius, h * .17),
            (radius * .955, h * .20), (radius * .955, h * .27), (radius, h * .30),
            (radius * .99, h * .68), (radius * .93, h * .93), (radius * .80, h),
            (radius * .62, h * .8)]
    parts = [lathe(tyre, "Rubber", 40)]
    s = side
    rim = [(radius * .64, h * .82 * s), (radius * .60, h * .92 * s), (radius * .55, h * .80 * s),
           (radius * .50, h * .35 * s)]
    dish = [(radius * .52, h * .35 * s), (radius * .25, h * .45 * s), (radius * .22, h * .75 * s),
            (radius * .10, h * .85 * s), (0.0005, h * .86 * s)]
    parts.append(lathe(rim, "PaintTrim", 32))
    parts.append(lathe(dish, "Metal", 32))
    if s < 0:
        for part in parts[1:]:
            part.data.flip_normals()
    parts.append(lathe([(0.0005, -h * .7 * s), (radius * .63, -h * .7 * s)], "Plastic", 24))
    if s < 0:
        parts[-1].data.flip_normals()
    for i in range(5):
        a = 2 * math.pi * i / 5
        spoke = box((width * .16, radius * .16, radius * .36), "PaintTrim",
                    (h * .55 * s, 0, radius * .40), round_edges=.008)
        place(spoke, turn=(math.degrees(a), 0, 0))
        parts.append(spoke)
    for part in parts:
        place(part, at)
    return join(name, parts, at)


def kart():
    body = []
    # The nose and the floor pan.
    body.append(loft([(-1.12, 0, .25, .05, .03, 2), (-1.08, 0, .26, .26, .08, 2.6),
                      (-.92, 0, .29, .36, .13, 3), (-.66, 0, .34, .36, .18, 3),
                      (-.42, 0, .36, .35, .19, 3.2), (-.22, 0, .33, .36, .14, 4),
                      (-.15, 0, .31, .36, .11, 4)], "Paint"))
    body.append(box((.74, 1.55, .07), "Plastic", (0, .12, .17), round_edges=.02))
    # A stripe over the nose, and a badge shaped like a banana.
    body.append(loft([(-1.095, 0, .275, .06, .072, 2.4), (-.92, 0, .30, .10, .127, 3),
                      (-.66, 0, .352, .11, .178, 3), (-.42, 0, .373, .11, .187, 3),
                      (-.24, 0, .345, .11, .14, 3)], "PaintTrim"))
    # Side pods.
    for s in (-1, 1):
        body.append(loft([(-.46, .50 * s, .24, .03, .03, 2), (-.42, .50 * s, .25, .11, .08, 2.6),
                          (-.2, .51 * s, .27, .145, .115, 3), (.1, .51 * s, .285, .15, .125, 3),
                          (.36, .50 * s, .28, .13, .11, 3), (.44, .49 * s, .27, .04, .04, 2)],
                         "Paint"))
        body.append(loft([(-.36, .55 * s, .275, .06, .02, 2.5), (-.2, .572 * s, .30, .10, .028, 3),
                          (.1, .575 * s, .315, .105, .030, 3), (.34, .555 * s, .30, .07, .02, 2.5)],
                         "PaintTrim"))
        # Axles and steering rods.
        body.append(tube([(.2 * s, -.72, .24), (.60 * s, -.72, .24)], .028, "DarkMetal", 10))
        body.append(tube([(.2 * s, .66, .28), (.58 * s, .66, .28)], .035, "DarkMetal", 10))
        # Headlights.
        body.append(ball(.062, "Headlight", (.235 * s, -1.0, .345), scale=(1, .8, 1),
                         segments=18, rings=10))
        body.append(tube([(.235 * s, -.86, .345), (.235 * s, -.99, .345)], [.05, .072], "Metal", 18))
        # Mudguards above the front wheels.
        arc = [(.60 * s, -.72 + .315 * math.sin(a), .24 + .315 * math.cos(a))
               for a in [math.radians(d) for d in range(-70, 56, 9)]]
        guard_v, guard_f = [], []
        for i, (gx, gy, gz) in enumerate(arc):
            half = .115 * math.sin(math.pi * (i + 1.2) / (len(arc) + 1.4)) ** .4
            guard_v += [(gx - half, gy, gz - .012), (gx, gy, gz + .018), (gx + half, gy, gz - .012)]
            if i:
                k = i * 3
                guard_f += [(k - 3, k, k + 1, k - 2), (k - 2, k + 1, k + 2, k - 1)]
        guard = mesh_object("guard", guard_v, guard_f, "Paint")
        apply(guard, "SOLIDIFY", thickness=.022, offset=0)
        apply(guard, "SUBSURF", levels=1)
        body.append(guard)
        body.append(tube([(.40 * s, -.72, .26), (.47 * s, -.72, .48), (.56 * s, -.72, .55)], .014,
                         "DarkMetal", 8))
        # Rear lights and exhausts that point up and back.
        pipe = curve([(.16 * s, .55, .34), (.24 * s, .80, .32), (.29 * s, .95, .42),
                      (.30 * s, 1.03, .62)])
        body.append(tube(pipe, [.036 + .012 * (i / len(pipe)) ** 3 for i in range(len(pipe))],
                         "Metal", 16, caps=False))
        body.append(tube([pipe[-1] - Vector((0, .02, .06)), pipe[-1] - Vector((0, .003, .004))],
                         [.03, .042], "Plastic", 16))
    # Seat: a shell with a padded back.
    body.append(loft([(-.02, 0, .28, .20, .07, 3), (.12, 0, .29, .245, .075, 3.5),
                      (.32, 0, .30, .25, .085, 3.5), (.42, 0, .32, .23, .08, 3)], "Seat"))
    back = loft([(0, 0, 0, .19, .05, 3), (.12, 0, 0, .25, .065, 3.5), (.34, 0, 0, .24, .06, 3.5),
                 (.46, 0, 0, .17, .045, 3)], "Seat")
    body.append(place(back, (0, .40, .32), (76, 0, 0)))
    shell = loft([(0, 0, 0, .23, .05, 3), (.13, 0, 0, .285, .062, 3.5), (.36, 0, 0, .275, .06, 3.5),
                  (.50, 0, 0, .20, .04, 3)], "Paint")
    body.append(place(shell, (0, .455, .30), (76, 0, 0)))
    # Engine: a block with cooling fins, a carburettor and a cap.
    body.append(box((.34, .28, .20), "DarkMetal", (0, .74, .36), round_edges=.025))
    for i in range(6):
        body.append(box((.40, .30, .014), "Metal", (0, .74, .475 + i * .03), round_edges=.004))
    body.append(box((.30, .22, .20), "DarkMetal", (0, .74, .55), round_edges=.02))
    body.append(tube([(0, .74, .64), (0, .74, .70)], [.10, .075], "Gold", 24))
    body.append(tube([(0, .74, .70), (0, .74, .72)], [.05, .03], "Metal", 16))
    # Rear wing with a slight curve, on two struts.
    wing_v, wing_f = [], []
    for i in range(13):
        x = (i / 12 - .5) * 1.24
        lift = .06 * (x / .62) ** 2
        for y, z in ((.86, .80), (.98, .845), (1.10, .915)):
            wing_v.append((x, y, z + lift))
        if i:
            k = i * 3
            wing_f += [(k - 3, k, k + 1, k - 2), (k - 2, k + 1, k + 2, k - 1)]
    wing = mesh_object("wing", wing_v, wing_f, "Paint")
    apply(wing, "SOLIDIFY", thickness=.03, offset=0)
    apply(wing, "BEVEL", width=.01, segments=2, limit_method="ANGLE")
    apply(wing, "WEIGHTED_NORMAL")
    body.append(wing)
    for s in (-1, 1):
        body.append(box((.025, .30, .20), "PaintTrim", (.625 * s, .98, .90), (12, 0, 0), .01))
        body.append(tube([(.17 * s, .82, .34), (.22 * s, .97, .845)], .02, "DarkMetal", 10))
    # Front bumper.
    body.append(tube(curve([(-.40, -.92, .22), (-.34, -1.12, .22), (0, -1.19, .22),
                            (.34, -1.12, .22), (.40, -.92, .22)]), .034, "Metal", 14))
    body.append(tube(curve([(-.36, .86, .24), (-.30, 1.02, .24), (0, 1.06, .24),
                            (.30, 1.02, .24), (.36, .86, .24)]), .030, "Metal", 14))
    # Steering column.
    body.append(tube([(0, -.45, .42), (0, -.20, .585)], .02, "DarkMetal", 10))
    for part in body:
        apply(part, "TRIANGULATE")
    main = join("Body", body)

    ring = [(.135 * math.cos(2 * math.pi * i / 32), .135 * math.sin(2 * math.pi * i / 32), 0)
            for i in range(33)]
    steering = [tube(ring, .017, "Plastic", 12, caps=False),
                ball(.035, "Gold", scale=(1, 1, .5), segments=16, rings=8)]
    for a in (90, 210, 330):
        end = (.13 * math.cos(math.radians(a)), .13 * math.sin(math.radians(a)), 0)
        steering.append(tube([(0, 0, 0), end], .011, "Metal", 8))
    hand_wheel = join("SteeringWheel", steering)
    hand_wheel.location = (0, -.20, .585)
    hand_wheel.rotation_euler = (math.radians(56), 0, 0)

    wheels = [wheel("WheelFL", (.62, -.72, .24), .24, .22, 1),
              wheel("WheelFR", (-.62, -.72, .24), .24, .22, -1),
              wheel("WheelBL", (.60, .66, .28), .28, .30, 1),
              wheel("WheelBR", (-.60, .66, .28), .28, .30, -1)]
    # Where the driver sits.
    seat = bpy.data.objects.new("DriverSeat", None)
    seat.location = (0, .18, .36)
    bpy.context.collection.objects.link(seat)
    bpy.context.view_layer.update()
    bake_occlusion([main, hand_wheel] + wheels, .35)


def blade(base, direction, up, length, width, mat, droop=.25, steps=3, fold=.25):
    """A narrow leaf with a fold along its middle."""
    d = Vector(direction).normalized()
    u = Vector(up).normalized()
    side = d.cross(u).normalized()
    u = side.cross(d)
    v, uv, f = [], [], []
    for i in range(steps + 1):
        t = i / steps
        middle = Vector(base) + d * length * t - Vector((0, 0, 1)) * droop * length * t * t
        w = width * (math.sin(math.pi * min(1, .12 + t * .88)) ** .8 if t < 1 else 0.02)
        v += [middle - side * w + u * w * fold, middle, middle + side * w + u * w * fold]
        uv += [(0, t), (.5, t), (1, t)]
        if i:
            k = i * 3
            f += [(k - 3, k - 2, k + 1, k), (k - 2, k - 1, k + 2, k + 1)]
    return v, uv, f


def leaves(blades, mat, centre=None):
    v, uv, f = [], [], []
    for bv, buv, bf in blades:
        k = len(v)
        v += bv
        uv += buv
        f += [tuple(i + k for i in face) for face in bf]
    made = mesh_object("leaves", v, f, mat, uv)
    if centre is not None:
        # Normals that point away from the crown shade the leaves as one soft volume.
        centre = Vector(centre)
        normals = []
        for vertex in made.data.vertices:
            out = (vertex.co - centre).normalized()
            own = vertex.normal if vertex.normal.dot(out) > 0 else -vertex.normal
            normals.append((out * .65 + own * .5 + Vector((0, 0, .25))).normalized())
        made.data.normals_split_custom_set_from_vertices(normals)
    return made


def palm():
    rng = random.Random(4)
    path = curve([(0, 0, -.4), (.12, 0, 1.2), (.50, .05, 3.2), (1.05, .10, 5.2), (1.5, .12, 6.9)], 7)
    radii = []
    for i in range(len(path)):
        t = i / (len(path) - 1)
        radii.append(.24 * (1 - t) ** 3 + .155 - .045 * t + (.018 if i % 2 else 0))
    top = path[-1]
    trunk = tube(path, radii, "Bark", 14, uv_length=.5)
    blades = []
    stems = []
    count = 13
    for i in range(count):
        a = 2 * math.pi * i / count + rng.uniform(-.15, .15)
        rise = [.95, .55, .15][i % 3] + rng.uniform(-.1, .1)
        out = Vector((math.cos(a), math.sin(a), 0))
        length = rng.uniform(2.7, 3.3)
        stem = []
        steps = 20
        for k in range(steps + 1):
            t = k / steps
            stem.append(top + out * length * (t - .12 * t * t)
                        + Vector((0, 0, 1)) * (rise * length * .55 * t - (1.05 + .3 * rise) * length
                                               * .55 * t * t))
        stems.append(tube(stem[::2], [.035 * (1 - k / 11) + .006 for k in range(len(stem[::2]))],
                          "LeafLight", 6))
        for k in range(3, steps + 1):
            t = k / steps
            ahead = (stem[k] - stem[k - 1]).normalized()
            side = ahead.cross(Vector((0, 0, 1))).normalized()
            size = .95 * math.sin(math.pi * (.16 + .80 * t)) ** .7 + .12
            for s in (-1, 1):
                d = side * s * (1.0 - .45 * t) + ahead * (.45 + .6 * t) + Vector((0, 0, .12))
                blades.append(blade(stem[k], d, (0, 0, 1), size * rng.uniform(.9, 1.1), .05,
                                    "PalmLeaf", droop=.42, steps=3, fold=.2))
    crown = leaves(blades, "PalmLeaf", top - Vector((0, 0, 1.2)))
    nuts = [ball(.13, "Coconut", top + Vector((.2 * math.cos(a), .2 * math.sin(a), -.16)),
                 segments=12, rings=8) for a in (0.3, 1.7, 3.1, 4.6)]
    bake_occlusion([join("Palm", [trunk, crown] + stems + nuts)], 1.5, .35)


def bush():
    rng = random.Random(8)
    blades, light = [], []
    for i in range(46):
        a = rng.uniform(0, 2 * math.pi)
        lean = rng.uniform(.15, 1.25)
        d = Vector((math.cos(a) * math.sin(lean), math.sin(a) * math.sin(lean), math.cos(lean)))
        base = Vector((math.cos(a), math.sin(a), 0)) * rng.uniform(0, .16)
        target = light if i % 4 == 0 else blades
        target.append(blade(base, d, (0, 0, 1) if lean > .3 else (1, 0, 0),
                            rng.uniform(.8, 1.35), rng.uniform(.11, .17), "Leaf", droop=.38, steps=5))
    parts = [leaves(blades, "Leaf", (0, 0, -.2)), leaves(light, "LeafLight", (0, 0, -.2))]
    for i in range(5):
        a = 2 * math.pi * i / 5 + .4
        at = Vector((math.cos(a) * .5, math.sin(a) * .5, .85 + .1 * (i % 2)))
        petals = [blade(at, (math.cos(b), math.sin(b), .7), (0, 0, 1), .16, .05, "Flower", .5, 3)
                  for b in [2 * math.pi * k / 5 for k in range(5)]]
        parts.append(leaves(petals, "Flower"))
        parts.append(ball(.028, "FeatherYellow", at + Vector((0, 0, .03)), segments=8, rings=6))
        parts.append(tube(curve([(at.x * .1, at.y * .1, 0), at * .6 + Vector((0, 0, .1)), at], 4),
                          .011, "LeafLight", 5))
    bake_occlusion([join("Bush", parts)], .8, .30)


def rock(mat="Rock"):
    from mathutils import noise
    made = ball(1, mat, segments=40, rings=26)
    cuts = random.Random(5)
    planes = []
    for _ in range(16):
        n = Vector((cuts.gauss(0, 1), cuts.gauss(0, 1), cuts.gauss(0, .8))).normalized()
        planes.append((n, cuts.uniform(.62, .86)))
    for vertex in made.data.vertices:
        p = vertex.co.copy()
        for n, d in planes:
            over = p.dot(n) - d
            if over > 0:
                p -= n * over * .92
        p *= 1 + .09 * noise.noise(p * 2.1) + .035 * noise.noise(p * 7)
        vertex.co = Vector((p.x * 1.15, p.y * .95, p.z * .85 + .30))
    made.data.update()
    bake_occlusion([join("Rock", [made])], .8, .4)


def tree():
    """A tall jungle tree with a wide crown and buttress roots."""
    rng = random.Random(12)
    trunk = tube(curve([(0, 0, -.5), (.05, 0, 2.5), (-.15, .1, 6), (.1, 0, 9.5)], 6),
                 [.62, .55, .48, .43, .40, .38, .36, .35, .34, .33, .33, .32, .32, .31, .31, .30, .29,
                  .28, .26], "Bark", 14, uv_length=.4)
    parts = [trunk]
    for i in range(6):
        a = 2 * math.pi * i / 6 + rng.uniform(-.2, .2)
        out = Vector((math.cos(a), math.sin(a), 0))
        parts.append(tube(curve([out * .25 + Vector((0, 0, 1.7)), out * .6 + Vector((0, 0, .6)),
                                 out * 1.4 + Vector((0, 0, -.25))], 4),
                          [.10, .13, .15, .16, .16, .15, .14, .12, .08], "Bark", 8, uv_length=.4))
    blades, light = [], []
    for i in range(9):
        a = 2 * math.pi * i / 8
        reach = 2.9 if i < 8 else 0
        end = Vector((math.cos(a) * reach, math.sin(a) * reach, 10.4 + (i % 3) * .7 + (i == 8) * 1.4))
        parts.append(tube(curve([(0, 0, 8.2 + (i % 3) * .4), end * .5 + Vector((0, 0, 4.4)), end], 4),
                          [.17, .15, .13, .12, .11, .10, .09, .07, .05], "Bark", 7, uv_length=.4))
        for k in range(120):
            d = Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(.2, .8))).normalized()
            at = end + Vector((d.x * 1.75, d.y * 1.75, d.z * 1.05)) * rng.uniform(.72, 1.0)
            target = light if k % 5 == 0 else blades
            tangent = d.cross(Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(0, 1))))
            target.append(blade(at, tangent + d * .4, d, rng.uniform(.5, .8), rng.uniform(.14, .2),
                                "Leaf", droop=.3, steps=2))
    parts.append(leaves(blades, "Leaf", (0, 0, 9.3)))
    parts.append(leaves(light, "LeafLight", (0, 0, 9.3)))
    bake_occlusion([join("Tree", parts)], 2.0, .30)


def arch():
    """The gate over the start line: 22 m wide, with a banner."""
    parts = []
    for s in (-1, 1):
        for dx, dy in ((0, 0), (.42, .30), (-.05, .55)):
            parts.append(tube([(11.3 * s + dx * s, dy, -.6), (11.0 * s + dx * s, dy, 3.6),
                               (10.8 * s + dx * s, dy, 7.2)], [.19, .17, .15], "Bamboo", 14, uv_length=.5))
        for z in (1.2, 3.4, 5.6):
            parts.append(tube([(11.45 * s - .55 * s, .25, z), (11.45 * s + .50 * s, .25, z + .1)], .34,
                              "Wood", 12))
    for z, y in ((6.7, .1), (5.0, .1)):
        parts.append(tube(curve([(-11.6, y, z), (0, y, z + .55), (11.6, y, z)], 12), .13, "Bamboo", 12,
                          uv_length=.5))
    v, uv, f = [], [], []
    steps = 40
    for i in range(steps + 1):
        t = i / steps
        x = -9.8 + 19.6 * t
        rise = .55 * (1 - (x / 11.6) ** 2)
        ripple = .06 * math.sin(t * 34)
        for z in (5.1, 6.6):
            v.append((x, .02 + ripple, z + rise))
            uv.append((t, (z - 5.1) / 1.5))
        if i:
            k = i * 2
            f.append((k - 2, k, k + 1, k - 1))
    banner = mesh_object("banner", v, f, "Banner", uv)
    apply(banner, "SOLIDIFY", thickness=.03, offset=0)
    parts.append(banner)
    main = join("Arch", parts)
    bake_occlusion([main], 1.0, .4)


# --- Items --------------------------------------------------------------------------------------

def peel():
    parts = []
    for i in range(4):
        a = 2 * math.pi * i / 4 + .3
        c, s = math.cos(a), math.sin(a)
        path = curve([(0, 0, .40), (.10 * c, .10 * s, .35), (.24 * c, .24 * s, .12),
                      (.44 * c, .44 * s, .03), (.62 * c, .62 * s, .10)], 5)
        v, uv, f = [], [], []
        for k, p in enumerate(path):
            t = k / (len(path) - 1)
            w = .115 * math.sin(math.pi * min(1, .10 + .84 * t)) ** .6
            side = Vector((-s, c, 0))
            ahead = (path[min(k + 1, len(path) - 1)] - path[max(k - 1, 0)]).normalized()
            up = side.cross(ahead) * -1
            for m in (-1, -.5, 0, .5, 1):
                v.append(p + side * w * m - up * w * .35 * m * m)
                uv.append((m * .5 + .5, t))
            if k:
                for m in range(4):
                    q = (k - 1) * 5 + m
                    f.append((q, q + 5, q + 6, q + 1))
        strip = mesh_object("strip", v, f, "Banana", uv)
        strip.data.materials.append(material("BananaInside"))
        apply(strip, "SOLIDIFY", thickness=.022, offset=0, material_offset=1, material_offset_rim=1)
        parts.append(strip)
    parts.append(tube([(0, 0, .36), (.01, 0, .46), (.045, 0, .56)], [.058, .04, .032], "Banana", 10))
    parts.append(tube([(.045, 0, .555), (.055, 0, .585)], [.033, .028], "BananaTip", 10))
    bake_occlusion([join("BananaPeel", parts)], .3, .4)


def coconut():
    parts = [ball(.36, "Coconut", segments=28, rings=18, scale=(1, 1, 1.06))]
    for i in range(3):
        a = 2 * math.pi * i / 3
        parts.append(ball(.055, "Pupil", (.12 * math.cos(a), -.335, .12 * math.sin(a)),
                          scale=(1, .4, 1), segments=12, rings=8))
    # Fibres around the husk.
    for i in range(9):
        a = math.pi * i / 9
        ring = [(.363 * math.cos(b) * math.cos(a), .363 * math.cos(b) * math.sin(a),
                 .385 * math.sin(b)) for b in [2 * math.pi * k / 28 for k in range(29)]]
        parts.append(tube(ring, .008, "Bark", 5, caps=False))
    bake_occlusion([join("Coconut", parts)], .3, .5)


def parrot():
    body = [ball(.17, "FeatherRed", (0, 0, 0), (-18, 0, 0), (1, 1.55, 1)),
            ball(.13, "FeatherRed", (0, -.27, .13)),
            ball(.055, "Eye", (.075, -.32, .16), scale=(.7, 1, 1), segments=14, rings=10),
            ball(.055, "Eye", (-.075, -.32, .16), scale=(.7, 1, 1), segments=14, rings=10),
            ball(.024, "Pupil", (.112, -.335, .165), segments=10, rings=8),
            ball(.024, "Pupil", (-.112, -.335, .165), segments=10, rings=8),
            tube(curve([(0, -.36, .16), (0, -.47, .15), (0, -.52, .06)], 5),
                 [.06, .056, .052, .048, .044, .040, .034, .026, .018, .012, .004], "Beak", 12)]
    for i in range(5):
        x = (i - 2) * .05
        body.append(leaves([blade((x * .5, .22, -.05), (x, .5, -.05 - abs(x)), (0, 0, 1),
                                  .55 - abs(x), .045, "", 0, 4)],
                           ("FeatherBlue", "FeatherRed", "FeatherYellow")[abs(i - 2)]))
    main = join("Body", body)
    wings = []
    for s in (-1, 1):
        rows = []
        for mat, reach, start, count in (("FeatherRed", .30, .0, 5), ("FeatherYellow", .44, .03, 7),
                                         ("FeatherBlue", .60, .05, 8)):
            row = []
            for k in range(count):
                t = k / (count - 1)
                base = ((.10 + .20 * t) * s, -.10 + .05 * t + start, .05 - start * .3)
                d = (s * (.25 + 1.0 * t), 1.0 - .85 * t, 0)
                row.append(blade(base, d, (0, 0, 1), reach * (.75 + .5 * t), .055, "", .08, 4))
            rows.append(leaves(row, mat))
        wings.append(join("WingL" if s > 0 else "WingR", rows, (.10 * s, -.05, .05)))
    bake_occlusion([main], .3, .5)


def item_box():
    """A bamboo cage around a glowing crystal."""
    h = .52
    frame = []
    for a in (-h, h):
        for b in (-h, h):
            frame.append(tube([(-h - .09, a, b), (h + .09, a, b)], .055, "Bamboo", 10, uv_length=2))
            frame.append(tube([(a, -h - .09, b), (a, h + .09, b)], .055, "Bamboo", 10, uv_length=2))
            frame.append(tube([(a, b, -h - .09), (a, b, h + .09)], .055, "Bamboo", 10, uv_length=2))
    for a in (-h, h):
        for b in (-h, h):
            for c in (-h, h):
                frame.append(ball(.085, "Wood", (a, b, c), segments=10, rings=8))
    join("Frame", frame)
    v = [(0, 0, .40), (0, 0, -.40)] + [(.25 * math.cos(math.radians(60 * i)),
                                       .25 * math.sin(math.radians(60 * i)), z)
                                      for z in (.12, -.12) for i in range(6)]
    f = []
    for i in range(6):
        j = (i + 1) % 6
        f += [(0, 2 + i, 2 + j), (1, 8 + j, 8 + i), (2 + i, 8 + i, 8 + j, 2 + j)]
    mesh_object("Crystal", v, f, "Crystal", smooth=False)


def shield():
    """A ring of broad leaves that circles a kart."""
    parts = []
    for i in range(6):
        a = 2 * math.pi * i / 6
        c, s = math.cos(a), math.sin(a)
        made = leaves([blade((1.35 * c, 1.35 * s, .1), (-.35 * s, .35 * c, 1), (c, s, 0), 1.25, .66, "",
                             -.05, 7, -.25)], "LeafLight" if i % 2 else "Leaf")
        parts.append(made)
    join("LeafShield", parts)


def chili():
    path = curve([(0, 0, .30), (0, -.02, .10), (.03, -.02, -.12), (.14, 0, -.32), (.30, 0, -.40)], 8)
    radii = [.115 * min(1, .55 + 3 * i / len(path)) * (1 - (i / (len(path) - 1)) ** 2.2) + .004
             for i in range(len(path))]
    parts = [tube(path, radii, "FeatherRed", 20),
             tube(curve([(0, 0, .28), (0, 0, .36), (-.05, 0, .47)]), [.045] * 8 + [.03] * 9, "Leaf", 10)]
    for i in range(5):
        a = 2 * math.pi * i / 5
        parts.append(leaves([blade((0, 0, .335), (math.cos(a), math.sin(a), -.35), (0, 0, 1), .13, .045,
                                   "", .2, 3)], "Leaf"))
    bake_occlusion([join("Chili", parts)], .3, .5)


def drum():
    """A jungle drum with laced skins and a lightning bolt."""
    profile = [(.24, -.30), (.30, -.24), (.335, -.10), (.34, 0), (.335, .10), (.30, .24), (.24, .30)]
    parts = [place(lathe([(r, x) for r, x in profile], "Wood", 36), turn=(0, -90, 0))]
    for z in (-.30, .30):
        parts.append(ball(.255, "BananaInside", (0, 0, z), scale=(1, 1, .16), segments=32, rings=10))
        ring = [(.265 * math.cos(2 * math.pi * i / 36), .265 * math.sin(2 * math.pi * i / 36), z * .93)
                for i in range(37)]
        parts.append(tube(ring, .026, "FeatherRed", 10, caps=False))
    for i in range(12):
        a, b = 2 * math.pi * i / 12, 2 * math.pi * (i + .5) / 12
        for c in (a, a + 2 * (b - a)):
            points = [(.268 * math.cos(c), .268 * math.sin(c), .28),
                      (.352 * math.cos(b), .352 * math.sin(b), 0)]
            if c == a:
                points.append((.268 * math.cos(a + 2 * (b - a)), .268 * math.sin(a + 2 * (b - a)), -.28))
                parts.append(tube(curve(points, 5), .009, "BananaInside", 6))
    bolt = [(.02, .19), (-.11, -.01), (-.02, -.01), (-.06, -.19), (.11, .04), (.02, .04), (.09, .19)]
    v = [(x, -.385 + .25 * x * x, z) for x, z in bolt] + [(x, -.34 + .25 * x * x, z) for x, z in bolt]
    n = len(bolt)
    f = [(0, 1, 2, 5), (0, 5, 6), (2, 3, 4), (2, 4, 5)]
    f += [(i, i + n, (i + 1) % n + n, (i + 1) % n) for i in range(n)]
    parts.append(mesh_object("bolt", v, f, "Gold", smooth=False))
    bake_occlusion([join("Drum", parts)], .3, .5)


def sign():
    """A wooden arrow on two poles, once for each direction. The front faces the driver."""
    parts = [tube([(x, .1, -.4), (x, .1, 2.6)], .07, "Bamboo", 10) for x in (-.8, .8)]
    parts += [box((2.6, .08, .42), "Wood", (0, .03, 1.45 + .44 * k), (0, 0, 0), .02) for k in range(3)]
    bake_occlusion([join("Board", parts)], .4, .5)
    for name, s in (("ArrowLeft", 1), ("ArrowRight", -1)):
        # Seen from the front, +X is on the right.
        outline = [(-1.05, 0), (-.25, .56), (-.25, .24), (1.0, .24), (1.0, -.24), (-.25, -.24), (-.25, -.56)]
        v = [(x * s, -.03, 1.89 + z) for x, z in outline]
        faces = [(0, 6, 5, 2), (0, 2, 1), (5, 4, 3, 2)]
        if s < 0:
            faces = [tuple(reversed(f)) for f in faces]
        arrow = mesh_object(name, v, [tuple(reversed(f)) for f in faces], "SignPaint", smooth=False)
        apply(arrow, "SOLIDIFY", thickness=.03, offset=1)


def column():
    """A weathered column of the sunken ruin, with moss on its top."""
    random.seed(12)
    parts = [box((1.25, 1.25, .35), "Ruin", (0, 0, .17), round_edges=.05)]
    z = .35
    for k in range(5):
        height = .62
        drum = place(lathe([(0, z), (.44, z), (.47, z + .04), (.47, z + height - .04), (.44, z + height), (0, z + height)],
                           "Ruin", 18), turn=(0, -90, 0))
        drum.data.flip_normals()
        parts.append(place(drum, (random.uniform(-.03, .03), random.uniform(-.03, .03), 0),
                           (0, 0, random.uniform(0, 60))))
        z += height
    parts.append(box((1.15, 1.15, .28), "Ruin", (0, 0, z + .14), (0, 0, 8), .05))
    parts.append(ball(.52, "LeafLight", (.08, .05, z + .27), scale=(1, .9, .18), segments=14, rings=8))
    parts.append(ball(.2, "LeafLight", (-.42, -.3, z + .05), scale=(1, 1, .9), segments=10, rings=8))
    bake_occlusion([join("Column", parts)], .5, .4)


def mango():
    """The fruit that fills the lantern."""
    fruit = ball(.27, "MangoSkin", (0, 0, 0), (0, 32, 0), (.80, .72, 1.28), 24, 16)
    for v in fruit.data.vertices:
        # A slight hook at the tip, as real mangoes have.
        v.co.x += .45 * max(0, -v.co.z) ** 1.5
    parts = [fruit, tube(curve([(.08, 0, .27), (.09, 0, .33), (.12, 0, .37)], 4), .022, "Bark", 8),
             leaves([blade((.10, 0, .33), (.9, .25, .30), (0, 0, 1), .30, .07, "", .35, 5),
                     blade((.10, 0, .33), (-.7, .5, .35), (0, 0, 1), .22, .055, "", .35, 5)], "LeafLight")]
    bake_occlusion([join("Mango", parts)], .3, .55)


def parcel():
    """A parcel in brown paper with red string, and an alarm clock on its front. The ground is at 0."""
    parts = [box((.62, .62, .52), "ParcelPaper", (0, 0, .28), round_edges=.05)]
    for turn in (0, 90):
        parts.append(place(box((.07, .645, .545), "FeatherRed", round_edges=.012), (0, 0, .28), (0, 0, turn)))
    for s in (-1, 1):
        parts.append(tube(curve([(0, 0, .55), (s * .10, .03, .68), (s * .24, .02, .66), (s * .20, 0, .57), (0, 0, .55)], 5),
                          .024, "FeatherRed", 8))
    # The clock looks at whoever drives behind.
    face = lathe([(.205, -.035), (.225, 0), (.205, .035)], "Gold", 32)
    parts.append(place(face, (0, -.335, .28), (0, 0, 90)))
    parts.append(ball(.20, "PaintCream", (0, -.355, .28), scale=(1, .14, 1), segments=28, rings=10))
    parts.append(tube([(0, -.39, .28), (0, -.39, .43)], .014, "Pupil", 6))
    parts.append(tube([(0, -.39, .28), (.09, -.39, .33)], .017, "Pupil", 6))
    for i in range(12):
        a = math.pi * i / 6
        parts.append(ball(.012, "Pupil", (.155 * math.sin(a), -.378, .28 + .155 * math.cos(a)), segments=8, rings=6))
    for s in (-1, 1):
        parts.append(ball(.075, "Gold", (s * .15, -.34, .50), scale=(1, .8, .8), segments=16, rings=10))
    bake_occlusion([join("Parcel", parts)], .3, .5)


def echo_mask():
    """A tall wooden mask with glowing eyes and mouth. It looks along -Y, and stands on the ground."""
    rows = []
    for k in range(15):
        t = k / 14
        z = 1.35 * t
        half = .40 * math.sin(math.pi * (.16 + .74 * t)) ** .7
        ring = []
        for i in range(25):
            a = math.pi * i / 24
            ring.append((half * math.cos(a), -.26 * math.sin(a) ** .8 * (.65 + .5 * math.sin(math.pi * t)), z))
        rows.append(ring)
    v = [p for r in rows for p in r]
    f = [(k * 25 + i, k * 25 + i + 1, (k + 1) * 25 + i + 1, (k + 1) * 25 + i) for k in range(14) for i in range(24)]
    shell = mesh_object("shell", v, [tuple(reversed(q)) for q in f], "EchoWood")
    apply(shell, "SOLIDIFY", thickness=.05, offset=-1)
    parts = [shell]
    parts.append(ball(.075, "EchoWood", (0, -.31, .66), scale=(1, 1.1, 2.4), segments=16, rings=12))
    for s in (-1, 1):
        parts.append(ball(.10, "EchoGlow", (s * .165, -.255, .86), (0, s * -16, s * 12), (1.15, .5, .62), 20, 12))
        parts.append(tube(curve([(s * .03, -.32, .96), (s * .16, -.31, 1.05), (s * .31, -.20, .99)], 5), .035, "EchoWood", 10))
        for i in range(3):
            parts.append(tube(curve([(s * .20, -.275 + .015 * i, .60 - .085 * i), (s * .27, -.22, .585 - .085 * i),
                                     (s * .325, -.13, .60 - .085 * i)], 4), .017, "PaintCream", 8))
        parts.append(leaves([blade((s * (.06 + .07 * i), 0, 1.28 - .03 * i), (s * (.15 + .28 * i), .1, 1), (0, -1, 0),
                                   .52 - .07 * i, .085, "", .1, 5) for i in range(4)], "FeatherRed" if s > 0 else "FeatherBlue"))
    parts.append(tube(curve([(-.17, -.235, .30), (0, -.305, .23), (.17, -.235, .30)], 6), .055, "EchoGlow", 12))
    bake_occlusion([join("EchoMask", parts)], .25, .5)


def gum():
    """A chewed lump of gum, which sticks to the kart."""
    parts = [ball(.20, "Gum", (0, 0, 0), scale=(1.15, 1, .8), segments=24, rings=14)]
    for i, (a, r) in enumerate(((20, .12), (100, .10), (165, .13), (235, .09), (300, .12))):
        c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
        parts.append(ball(r, "Gum", (.19 * c, .17 * s, -.05 + .03 * (i % 3)), segments=16, rings=10))
    bake_occlusion([join("Gum", parts)], .15, .6)


def gum_icon():
    """A stick of gum half out of its paper, for the item display."""
    parts = [box((.30, .09, .62), "Gum", (0, 0, .18), (0, 18, 0), .035),
             box((.36, .13, .46), "PaintCream", (-.09, 0, -.10), (0, 18, 0), .03),
             box((.365, .135, .12), "FeatherBlue", (-.09, 0, -.10), (0, 18, 0), .02)]
    drop = tube(curve([(.12, 0, .45), (.34, 0, .52), (.40, 0, .25), (.38, 0, .02)], 6), [.075 - .001 * i for i in range(19)], "Gum", 12)
    parts += [drop, ball(.11, "Gum", (.38, 0, -.04), scale=(1, 1, 1.25), segments=18, rings=12)]
    join("GumStick", parts)


def trophy():
    """The prize of the Mango Cup: a golden mango on a cup, 1.5 m high."""
    parts = [turned([(0, 1.0), (.34, .98), (.40, 1.02), (.42, .98), (.36, .74), (.22, .52), (.09, .42), (.07, .30),
                     (.12, .26), (.28, .22), (.30, .17)], "Gold", 40),
             turned([(.30, .18), (.36, .16), (.38, 0)], "Wood", 40)]
    for s in (-1, 1):
        parts.append(tube(curve([(s * .37, 0, .90), (s * .60, 0, .94), (s * .62, 0, .72), (s * .32, 0, .62)], 6), .035, "Gold", 10))
    fruit = ball(.27, "Gold", (0, 0, 1.20), (0, 20, 0), (.86, .80, 1.2), 28, 18)
    parts.append(fruit)
    parts.append(tube(curve([(.09, 0, 1.46), (.11, 0, 1.53), (.15, 0, 1.58)], 4), .024, "Bark", 8))
    parts.append(leaves([blade((.12, 0, 1.52), (.9, .25, .30), (0, 0, 1), .32, .08, "", .35, 5),
                         blade((.12, 0, 1.52), (-.7, .5, .35), (0, 0, 1), .24, .06, "", .35, 5)], "LeafLight"))
    bake_occlusion([join("Trophy", parts)], .4, .55)


def quick_fix():
    """Nana Orang's ramp: planks on a pair of bent springs, held by rope and good will."""
    parts = []
    for i in range(6):
        t = i / 5
        y = .95 - 1.9 * t
        parts.append(box((2.5 - .12 * (i % 3), .34, .07), "Wood", (.05 * (-1) ** i, y, .10 + .52 * t ** 1.4),
                         (-math.degrees(math.atan2(.52 * 1.4 * max(t, .05) ** .4, 1.9)), 0, 2.5 * (-1) ** i), .015))
    for s in (-1, 1):
        parts.append(tube(curve([(.85 * s, 1.15, .03), (.85 * s, .3, .12), (.85 * s, -.5, .36),
                                 (.85 * s, -1.0, .56)], 6), .05, "Bamboo", 10))
        spring = [(.85 * s + .13 * math.cos(k * .7), -.72 + .13 * math.sin(k * .7), .02 + .010 * k) for k in range(44)]
        parts.append(tube(spring, .022, "Metal", 7))
        for y, z in ((.62, .16), (-.55, .50)):
            parts.append(ball(.05, "Gold", (.85 * s, y, z), segments=10, rings=8))
    arrow = [(-.55, -.25), (0, -.75), (.55, -.25), (.55, .02), (0, -.48), (-.55, .02)]
    height = lambda y: .155 + .52 * max(0, (.95 - y) / 1.9) ** 1.4
    for shift in (0, .55):
        v = [(x, y + shift, height(y + shift)) for x, y in arrow]
        parts.append(mesh_object("arrow", v, [(0, 1, 4, 5), (1, 2, 3, 4)], "Banner", smooth=False))
        apply(parts[-1], "SOLIDIFY", thickness=.02, offset=1)
    bake_occlusion([join("QuickFix", parts)], .3, .4)


def lantern():
    """The paper lantern on the back of every kart. It hangs from its origin."""
    profile = [(.075, -.10), (.13, -.13), (.175, -.20), (.185, -.27), (.165, -.35), (.115, -.41), (.07, -.44)]
    fine = []
    for (r1, x1), (r2, x2) in zip(profile, profile[1:]):
        for k in range(4):
            t = k / 4
            fine.append((r1 + (r2 - r1) * t + .007 * math.sin(2 * math.pi * t), x1 + (x2 - x1) * t))
    fine.append(profile[-1])
    paper = place(lathe(fine, "LanternPaper", 28), turn=(0, -90, 0))
    # The profile runs along X, which now points up.
    paper.data.flip_normals()
    parts = [place(lathe([(.02, -.075), (.09, -.085), (.09, -.105), (.075, -.11)], "Gold", 24), turn=(0, -90, 0)),
             place(lathe([(.075, -.435), (.085, -.44), (.085, -.46), (.02, -.47)], "Gold", 24), turn=(0, -90, 0)),
             tube(curve([(0, 0, 0), (0, 0, -.08)], 4), .008, "Bark", 6)]
    for i in range(3):
        a = 2 * math.pi * i / 3
        parts.append(tube([(.02 * math.cos(a), .02 * math.sin(a), -.46), (.03 * math.cos(a), .03 * math.sin(a), -.60)],
                          [.008, .013], "FeatherRed", 6))
    for metal in parts[:2]:
        metal.data.flip_normals()
    bake_occlusion([join("Lantern", [paper])], .3, .9)
    join("LanternFrame", parts)


def ring():
    """A flat wave with a soft edge, for shockwaves. One metre in radius."""
    v, uv, f = [], [], []
    n = 64
    for i in range(n + 1):
        a = 2 * math.pi * i / n
        for k, (r, z) in enumerate(((.80, 0), (.90, .05), (1, .16), (1.03, .0))):
            v.append((r * math.cos(a), r * math.sin(a), z))
            uv.append((i / n * 8, k / 3))
    for i in range(n):
        for k in range(3):
            q = i * 4 + k
            f.append((q, q + 4, q + 5, q + 1))
    mesh_object("Ring", v, f, "Wave", uv)


def rhino():
    """A wooden rhino mask that sits on the nose of a charging kart."""
    parts = [loft([(-.30, 0, .10, .13, .12, 2.4), (-.18, 0, .13, .20, .17, 2.6), (.05, 0, .19, .22, .20, 2.4),
                   (.25, 0, .24, .26, .23, 2.4), (.36, 0, .25, .20, .18, 2.2)], "Rock"),
             tube(curve([(0, -.20, .26), (0, -.30, .42), (0, -.27, .62)], 8),
                  [.095 * (1 - i / 16.5) + .004 for i in range(17)], "BananaInside", 18),
             tube(curve([(0, .00, .36), (0, -.04, .44), (0, -.02, .53)], 6),
                  [.062 * (1 - i / 12.5) + .003 for i in range(13)], "BananaInside", 16)]
    for s in (-1, 1):
        parts += [ball(.045, "Eye", (.195 * s, .02, .25), scale=(.6, 1, 1), segments=14, rings=10),
                  ball(.024, "Pupil", (.218 * s, .005, .252), segments=10, rings=8),
                  ball(.03, "Pupil", (.085 * s, -.30, .14), scale=(1, .5, 1.2), segments=10, rings=8),
                  leaves([blade((.17 * s, .27, .40), (.35 * s, .15, 1), (0, -1, 0), .22, .07, "", 0, 4)],
                         "Rock")]
        for i in range(3):
            parts.append(ball(.028, "FeatherRed", ((.10 + .045 * i) * s, .10 + .07 * i, .395 - .02 * i),
                              segments=10, rings=8))
    bake_occlusion([join("Rhino", parts)], .3, .5)


# --- Drum Temple --------------------------------------------------------------------------------


def lay_stones(obj, size):
    """Gives the stone faces texture coordinates in metres divided by a size, from the side that they face."""
    mesh = obj.data
    layer = mesh.uv_layers.active.data
    for polygon in mesh.polygons:
        if not mesh.materials[polygon.material_index].name.startswith("TempleStone"):
            continue
        n = polygon.normal
        for index in polygon.loop_indices:
            c = mesh.vertices[mesh.loops[index].vertex_index].co
            if abs(n.z) > .8:
                uv = (c.x, c.y)
            elif abs(n.x) > abs(n.y):
                uv = (c.y, c.z)
            else:
                uv = (c.x, c.z)
            layer[index].uv = (uv[0] / size, uv[1] / size)


def floor_drum():
    """A giant drum set into the road, 9 m wide and 8 m long. The skin is a part of its own."""
    segments = 48
    v, uv, f = [], [], []
    for i, r in enumerate((0, .25, .5, .75, .95, 1.0)):
        for s in range(segments):
            a = 2 * math.pi * s / segments
            v.append((4.1 * r * math.cos(a), 3.6 * r * math.sin(a), .10 - .06 * r * r))
            uv.append((.5 + .5 * r * math.cos(a), .5 + .5 * r * math.sin(a)))
            if i:
                k, n = (i - 1) * segments, (s + 1) % segments
                f.append((k + s, k + segments + s, k + segments + n, k + n))
    skin = join("Skin", [mesh_object("skin", v, f, "DrumSkin", uv)])
    parts = []
    rim = [(4.12 * math.cos(2 * math.pi * i / 48), 3.62 * math.sin(2 * math.pi * i / 48), .02) for i in range(49)]
    parts.append(tube(rim, .13, "FeatherRed", 10, caps=False, uv_length=.5))
    for i in range(24):
        a = 2 * math.pi * i / 24
        parts.append(ball(.10, "Gold", (4.30 * math.cos(a), 3.80 * math.sin(a), .03), segments=10, rings=6,
                          scale=(1, 1, .6)))
    # The frame between the round drum and the square opening.
    v, f = [], []
    for s in range(segments):
        a = 2 * math.pi * s / segments
        x, y = math.cos(a), math.sin(a)
        k = 1 / max(abs(x), abs(y))
        v += [(4.12 * x, 3.62 * y, .035), (4.49 * x * k, 3.99 * y * k, .035), (4.49 * x * k, 3.99 * y * k, -.6)]
        a, b = 3 * s, 3 * ((s + 1) % segments)
        f += [(a, a + 1, b + 1, b), (a + 1, a + 2, b + 2, b + 1)]
    parts.append(mesh_object("frame", v, f, "TempleStone", [(p[0] * .3, p[1] * .3) for p in v], smooth=False))
    frame = join("Frame", parts)
    lay_stones(frame, 5)
    bake_occlusion([frame, skin], .5, .55)


def step_block(width, depth, height, z, taper=.92):
    """One step of a pyramid with leaning sides and a ledge on top."""
    w, d = width / 2, depth / 2
    v = [(-w, -d, z), (w, -d, z), (w, d, z), (-w, d, z)]
    t = [(x * taper, y * taper, z + height * .82) for x, y, _ in v]
    f = [(0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)]
    uv = [(0, 0), (width / 5, 0), (width / 5 + depth / 5, 0), (2 * width / 5 + depth / 5, 0)]
    uv += [(u, height / 5) for u, _ in uv]
    body = mesh_object("step", v + t, f, "TempleStone", uv, smooth=False)
    top = box((width * taper + .8, depth * taper + .8, height * .18), "TempleStone", (0, 0, z + height * .91),
              round_edges=.12)
    return [body, top]


def pyramid():
    """The temple: a stepped pyramid 76 m wide with stairs on two sides and a shrine with a drum on top."""
    parts, z, width = [], -14, 84
    for k in range(7):
        height = 14 if k == 0 else 6.2 - .35 * k
        parts += step_block(width, width, height, z)
        z += height
        width = width * .92 - 6.5
        if k:
            # Painted band with round reliefs below each ledge.
            reach = (width + 6.5) / 2 + .35
            for s in range(4):
                for i in range(-3, 4):
                    a = s * math.pi / 2
                    along = i * reach / 4
                    x, y = along * math.cos(a) + reach * math.sin(a), along * math.sin(a) - reach * math.cos(a)
                    parts.append(place(box((1.7, .5, 1.7), "TemplePaint", (0, 0, 0), round_edges=.1),
                                       (x, y, z - height * .5), (0, 0, math.degrees(a))))
    top = z
    for s in (0, 180):
        a = math.radians(s)
        steps = 34
        for i in range(steps):
            t = i / (steps - 1)
            out = 40 - (40 - width / 2 - 3.2) * t
            high = top * (i + 1) / steps
            y = -out
            parts.append(place(box((9, 1.6, top / steps + .8), "TempleStone", (0, 0, 0), round_edges=0),
                               (-y * math.sin(a), y * math.cos(a), high - .5), (0, 0, s)))
        for side in (-5.2, 5.2):
            points = [(side, -41, -1), (side, -width / 2 - 3, top + .4)]
            rail = tube(points, .8, "TemplePaint", 4)
            parts.append(place(rail, turn=(0, 0, s)))
    # The shrine.
    w = width * .78
    for x in (-1, 0, 1):
        for y in (-1, 1):
            parts.append(box((1.6, 1.6, 6.5), "TempleStone", (x * w * .42, y * w * .42, top + 3.2), round_edges=.15))
    parts += [place(o, (0, 0, top + 6.4)) for o in step_block(w + 3, w + 3, 3.2, 0, .8)]
    parts += [place(o, (0, 0, top + 9.6)) for o in step_block(w * .72, w * .72, 2.6, 0, .8)]
    main = join("Pyramid", parts)
    lay_stones(main, 7)
    bake_occlusion([main], 4.0, .35)
    drum_body = place(lathe([(2.2, -1.5), (2.7, -1.1), (2.9, 0), (2.7, 1.1), (2.2, 1.5)], "TemplePaint", 36))
    drum_body.data.flip_normals()
    fires = []
    for x in (-1, 1):
        for y in (-1, 1):
            fires.append(ball(1.0, "Fire", (x * width * .46, y * width * .46, top + 1.6), scale=(1, 1, 1.6),
                              segments=12, rings=8))
    join("Fires", fires)
    drum = join("Drum", [drum_body])
    drum.rotation_euler = (0, 0, math.pi / 2)
    drum.location = (0, 0, top + 3.2)


def brazier():
    """A stone post with a bowl of fire, 3.4 m high."""
    parts = [box((1.0, 1.0, .5), "TempleStone", (0, 0, .1), round_edges=.06),
             box((.66, .66, 1.7), "TempleStone", (0, 0, 1.1), round_edges=.05),
             box((.80, .80, .22), "TemplePaint", (0, 0, 1.55), round_edges=.03),
             box((.92, .92, .2), "TempleStone", (0, 0, 2.0), round_edges=.04)]
    bowl = place(lathe([(0, 0), (.35, .02), (.62, .25), (.74, .55), (.64, .52), (.3, .35), (0, .32)],
                       "DarkMetal", 24), (0, 0, 2.1), (0, -90, 0))
    bowl.data.flip_normals()
    main = join("Brazier", parts + [bowl])
    lay_stones(main, 3)
    bake_occlusion([main], .5, .4)
    flames = []
    random.seed(5)
    for i in range(7):
        a = i * 2.4
        r = 0 if i == 0 else .28
        h = 1.15 if i == 0 else random.uniform(.5, .85)
        x, y = r * math.cos(a), r * math.sin(a)
        points = [(x, y, 2.45), (x * .9 + .04, y * .9, 2.45 + h * .35), (x * .4 - .03, y * .4, 2.45 + h * .75),
                  (x * .2, y * .2, 2.45 + h)]
        flames.append(tube(curve(points, 4), [.17, .19, .21, .21, .20, .17, .14, .11, .08, .06, .04, .02, .005], "Fire", 8))
    join("Flames", flames)


def wall_block():
    """A piece of temple wall, 8 m long and 7 m high, with painted steps and a round drum sign."""
    parts = [box((8.05, 1.6, 9), "TempleStone", (0, 0, 1.5), round_edges=.08),
             box((8.2, 2.0, .7), "TempleStone", (0, 0, 6.2), round_edges=.1),
             box((8.1, 1.85, .5), "TemplePaint", (0, 0, 1.0), round_edges=.05)]
    for x in (-2.7, 0, 2.7):
        parts.append(box((1.5, 1.7, 1.1), "TempleStone", (x, 0, 7.0), round_edges=.08))
    for y in (-.84, .84):
        ring = [(1.25 * math.cos(2 * math.pi * i / 28), y, 3.6 + 1.25 * math.sin(2 * math.pi * i / 28))
                for i in range(29)]
        parts.append(tube(ring, .17, "TemplePaint", 8, caps=False))
        parts.append(ball(.45, "Gold", (0, y, 3.6), scale=(1, .35, 1), segments=16, rings=8))
        for x in (-2.7, 2.7):
            for k in range(3):
                parts.append(box((1.5 - .4 * k, .3, .5), "TempleStone", (x, y, 2.9 + .5 * k), round_edges=.04))
    main = join("Wall", parts)
    lay_stones(main, 5)
    bake_occlusion([main], .9, .35)


def crown(rng, parts, centres, blades, light, size=1.0):
    """Clouds of leaves around the ends of branches."""
    for end in centres:
        for k in range(95):
            d = Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(.25, .7))).normalized()
            at = end + Vector((d.x * 5.2, d.y * 5.2, d.z * 2.4)) * rng.uniform(.65, 1.0) * size
            tangent = d.cross(Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(0, 1))))
            (light if k % 4 == 0 else blades).append(
                blade(at, tangent + d * .4, d, rng.uniform(1.8, 2.7) * size, rng.uniform(.55, .8) * size, "Leaf",
                      droop=.3, steps=2))


def giant_trunk(rng, base, top, height, roots, segments=36):
    """A trunk with ribs that grow into roots. @return the mesh and its radius by height"""
    v, uv, f = [], [], []
    rings = 30
    phases = [rng.uniform(0, 6.28) for _ in range(4)]

    def radius(z, a):
        t = max(0.0, z) / height
        r = top + (base - top) * (1 - t) ** 2.2
        flare = math.exp(-max(0.0, z) / (base * 1.6))
        rib = .5 + .5 * math.cos(a * roots + phases[0] + .8 * math.sin(a + phases[1]))
        return r * (1 + .10 * math.sin(3 * a + phases[2] + z * .05) + (.12 + 1.1 * flare) * rib ** 2 * (.4 + .6 * flare)
                    + .05 * math.sin(7 * a + phases[3] - z * .11))
    for i in range(rings + 1):
        z = -2 + (height + 2) * (i / rings) ** 1.4
        for s in range(segments + 1):
            a = 2 * math.pi * s / segments
            r = radius(z, a)
            v.append((r * math.cos(a), r * math.sin(a), z))
            # The furrows of the bark picture run along u, and here they run upwards.
            uv.append((z * .07, round(base * 1.3) * s / segments))
    w = segments + 1
    for i in range(rings):
        for s in range(segments):
            f.append((i * w + s, i * w + s + 1, (i + 1) * w + s + 1, (i + 1) * w + s))
    return mesh_object("trunk", v, f, "Bark", uv), radius


def limbs(rng, parts, count, low, high, reach, thick, height):
    """Great branches. @return where they end"""
    ends = []
    for i in range(count):
        a = 2 * math.pi * i / count + rng.uniform(-.3, .3)
        z = low + (high - low) * ((i * 5) % count) / count
        out = Vector((math.cos(a), math.sin(a), 0))
        far = reach * rng.uniform(.7, 1.0)
        end = out * far + Vector((0, 0, z + far * rng.uniform(.25, .5)))
        parts.append(tube(curve([(0, 0, z - 2), out * far * .45 + Vector((0, 0, z + far * .1)), end], 5),
                          [thick * k for k in (1, .93, .85, .78, .7, .62, .54, .46, .38, .3, .2)], "Bark", 8, uv_length=.12))
        ends.append(end)
        side = out.cross(Vector((0, 0, 1))) * rng.choice((-1, 1))
        fork = end * .62 + side * far * .4 + Vector((0, 0, (z + 1) * .38 + rng.uniform(0, 3)))
        parts.append(tube(curve([out * far * .45 + Vector((0, 0, z + far * .1)), fork], 4),
                          [thick * k for k in (.55, .45, .36, .28, .18)], "Bark", 7, uv_length=.12))
        ends.append(fork)
    ends.append(Vector((0, 0, height + 3)))
    return ends


def giant_tree():
    """A tree of 70 m whose lowest branches are high above the bridges."""
    rng = random.Random(21)
    trunk, radius = giant_trunk(rng, 3.4, 1.5, 62, 7)
    parts, blades, light = [trunk], [], []
    ends = limbs(rng, parts, 7, 40, 58, 17, 1.0, 62)
    crown(rng, parts, ends, blades, light)
    # Bracket fungi and hanging roots.
    for i in range(7):
        a, z = rng.uniform(0, 6.28), rng.uniform(12, 34)
        parts.append(ball(1.0, "Mushroom", (radius(z, a) * math.cos(a), radius(z, a) * math.sin(a), z), scale=(1.1, 1.1, .22),
                          segments=12, rings=6))
    parts.append(leaves(blades, "Leaf", (0, 0, 50)))
    parts.append(leaves(light, "LeafLight", (0, 0, 50)))
    bake_occlusion([join("GiantTree", parts)], 6.0, .30)


def hut(parts, at, turn, size=1.0):
    """A round hut of planks with a leaf roof, on a platform with a rail."""
    made = []
    made.append(tube([(0, 0, -.35), (0, 0, 0)], 3.4, "Wood", 20, uv_length=.4))
    made.append(tube([(0, 0, 0), (0, 0, 2.5)], [2.2, 2.1], "Bamboo", 18, uv_length=.4))
    for r, z, t in ((3.2, 2.2, .42), (2.7, 2.9, .38), (2.0, 3.6, .34), (1.2, 4.3, .3)):
        blades = []
        for i in range(22):
            a = 2 * math.pi * i / 22 + z
            out = Vector((math.cos(a), math.sin(a), 0))
            blades.append(blade(out * (r - 1.6) + Vector((0, 0, z + 1.0)), out + Vector((0, 0, -.62)),
                                (0, 0, 1), 2.1, t, "PalmLeaf", droop=.12, steps=3))
        made.append(leaves(blades, "PalmLeaf"))
    for i in range(14):
        a = 2 * math.pi * i / 14
        made.append(tube([(3.2 * math.cos(a), 3.2 * math.sin(a), 0), (3.2 * math.cos(a), 3.2 * math.sin(a), 1.0)], .06,
                         "Bamboo", 6))
    made.append(tube([(3.2 * math.cos(2 * math.pi * i / 28), 3.2 * math.sin(2 * math.pi * i / 28), 1.0)
                      for i in range(29)], .07, "Bamboo", 6, caps=False))
    for a in (0, 1.3, 2.5, 3.9, 5.1):
        made.append(box((.12, .75, .95), "WindowLight", (2.17 * math.cos(a), 2.17 * math.sin(a), 1.35),
                        (0, 0, math.degrees(a)), .02))
        made.append(box((.10, .95, .12), "Wood", (2.22 * math.cos(a), 2.22 * math.sin(a), .85), (0, 0, math.degrees(a)), .02))
        made.append(box((.10, .95, .12), "Wood", (2.22 * math.cos(a), 2.22 * math.sin(a), 1.85), (0, 0, math.degrees(a)), .02))
    for part in made:
        place(part, at, (0, 0, turn), (size, size, size))
    parts += made


def village_tree():
    """A giant tree with huts, stairs around the trunk and rope bridges to its branches."""
    rng = random.Random(33)
    trunk, radius = giant_trunk(rng, 4.4, 2.2, 66, 8)
    parts, blades, light = [trunk], [], []
    crown(rng, parts, limbs(rng, parts, 8, 46, 60, 19, 1.2, 66), blades, light, 1.05)
    for a, z, size in ((10, 19, 1.1), (130, 24, 1.25), (245, 28.5, 1.0), (330, 34, 1.15)):
        t = math.radians(a)
        r = 5.6
        hut(parts, (r * math.cos(t), r * math.sin(t), z), a, size)
        for k in (-.35, .35):
            parts.append(tube([(1.8 * math.cos(t), 1.8 * math.sin(t), z - 5.5),
                               (7.6 * math.cos(t + k), 7.6 * math.sin(t + k), z - .4)], .22, "Bark", 8, uv_length=.3))
    # Stairs that wind up around the trunk.
    for i in range(78):
        a = math.radians(10 + i * 11)
        z = 10 + i * .31
        r = radius(z, a) + .8
        parts.append(box((2.0, .55, .12), "Wood", (r * math.cos(a), r * math.sin(a), z), (0, 0, math.degrees(a)), 0))
    parts.append(leaves(blades, "Leaf", (0, 0, 54)))
    parts.append(leaves(light, "LeafLight", (0, 0, 54)))
    bake_occlusion([join("VillageTree", parts)], 4.0, .35)


def hollow_tree():
    """A tree so big that the road runs through it. The road is at height 0, along Y."""
    rng = random.Random(8)
    trunk, radius = giant_trunk(rng, 25, 13, 62, 9, 96)
    trunk.data.transform(Matrix.Translation((0, 0, -20)))
    # A solid body, so that the way can be cut out.
    apply(trunk, "WELD", merge_threshold=.001)
    import bmesh
    b = bmesh.new()
    b.from_mesh(trunk.data)
    bmesh.ops.holes_fill(b, edges=[e for e in b.edges if e.is_boundary], sides=0)
    b.to_mesh(trunk.data)
    b.free()
    outline = [(-12, -4)] + [(12 * math.cos(a) * (1 + .05 * math.sin(5 * a)),
                               1.5 + 8.8 * math.sin(a) * (1 + .06 * math.cos(3 * a)))
                              for a in [math.pi - math.pi * i / 26 for i in range(27)]] + [(12, -4)]
    n = len(outline)
    rows = 13
    v, uv, f = [], [], []
    for j in range(rows):
        y = -45 + 90 * j / (rows - 1)
        for i, (x, z) in enumerate(outline):
            k = 1 + .04 * math.sin(j * 1.9 + i * .8)
            v.append((x * k, y, z * k if z > 0 else z))
            uv.append((i * .25, y * .11))
    for j in range(rows - 1):
        for i in range(n):
            a, c = j * n + i, j * n + (i + 1) % n
            f.append((a, c, c + n, a + n))
    f += [tuple(reversed(range(n))), tuple(range((rows - 1) * n, rows * n))]
    way = mesh_object("way", v, f, "BarkInside", uv)
    bpy.context.view_layer.objects.active = way
    b = bmesh.new()
    b.from_mesh(way.data)
    bmesh.ops.recalc_face_normals(b, faces=b.faces)
    b.to_mesh(way.data)
    b.free()
    apply(trunk, "BOOLEAN", object=way, operation="DIFFERENCE", solver="EXACT", material_mode="TRANSFER")
    bpy.data.objects.remove(way)
    parts, blades, light = [trunk], [], []
    ends = [Vector((e.x, e.y, e.z)) for e in limbs(rng, parts, 9, 28, 42, 36, 3.2, 42)]
    crown(rng, parts, ends, blades, light, 1.5)
    for i in range(9):
        a, z = rng.uniform(0, 6.28), rng.uniform(13, 24)
        parts.append(ball(2.0, "Mushroom", (radius(z + 20, a) * math.cos(a), radius(z + 20, a) * math.sin(a), z),
                          scale=(1.4, 1.4, .2),
                          segments=16, rings=6))
    # Glowing mushrooms along the way in.
    for i in range(26):
        s = -1 if i % 2 else 1
        y = -15 + i * 1.2
        z = rng.uniform(1.2, 5.5)
        x = 11.7 * math.sqrt(max(0, 1 - ((z - 1.5) / 9.4) ** 2))
        size = rng.uniform(.22, .5)
        parts.append(ball(size, "GlowCap", (s * x, y, z), scale=(1, 1, .5), segments=12, rings=6))
        parts.append(tube([(s * (x + .4), y, z - .5), (s * x, y, z)], size * .22, "Mushroom", 6))
    parts.append(leaves(blades, "Leaf", (0, 0, 40)))
    parts.append(leaves(light, "LeafLight", (0, 0, 40)))
    bake_occlusion([join("HollowTree", parts)], 5.0, .30)


def gong():
    """A bronze disc of 1.3 m radius that hangs 3 m below its origin, with its ropes. It faces along Y."""
    profile = [(0, .10), (.28, .09), (.36, .02), (.95, -.01), (1.05, .03), (1.22, .02), (1.30, -.05), (1.30, -.17),
               (1.24, -.17), (1.20, -.06), (1.0, -.05), (.4, -.06), (.28, .01), (0, .02)]
    disc = place(lathe(profile, "Bronze", 48), (0, 0, -3), (0, 0, 90))
    parts = [disc]
    ring = [(1.13 * math.cos(2 * math.pi * i / 40), .035, -3 + 1.13 * math.sin(2 * math.pi * i / 40)) for i in range(41)]
    parts.append(tube(ring, .05, "TemplePaint", 8, caps=False))
    for s in (-1, 1):
        parts.append(tube([(.75 * s, -.05, -1.98), (.62 * s, 0, 0)], .045, "Rope", 8, uv_length=2))
        parts.append(ball(.10, "Gold", (.75 * s, 0, -1.98), segments=10, rings=6))
    bake_occlusion([join("Gong", parts)], .3, .6)


def lamp_post():
    """A crooked post with a paper lamp, 4.4 m high. The lamp hangs towards +Z of the engine."""
    post = tube(curve([(0, 0, -.8), (.03, .02, 1.6), (0, .06, 3.3), (0, -.35, 4.2), (0, -1.1, 4.35)], 5),
                [.13] * 6 + [.12] * 5 + [.10] * 5 + [.08] * 5, "Bark", 9, uv_length=.4)
    parts = [post, tube([(0, -1.0, 4.33), (0, -1.0, 3.95)], .02, "Rope", 6)]
    for z, w in ((3.93, .26), (3.12, .2)):
        parts.append(tube([(0, -1, z - .05), (0, -1, z + .05)], w, "Wood", 14))
    bake_occlusion([join("Post", parts)], .5, .5)
    v, uv, f = [], [], []
    for i in range(13):
        t = i / 12
        r = .22 + .26 * math.sin(math.pi * (t * .86 + .07)) + .015 * math.cos(t * 12 * math.pi)
        for s in range(21):
            a = 2 * math.pi * s / 20
            v.append((r * math.cos(a), -1 + r * math.sin(a), 3.15 + .76 * t))
            uv.append((s / 20, t))
            if i and s:
                k = i * 21 + s
                f.append((k - 22, k - 21, k, k - 1))
    join("Paper", [mesh_object("paper", v, f, "LampLight", uv)])


def signal_lamp():
    """A post with a big round lamp that shows whether a bridge is open."""
    parts = [tube(curve([(0, 0, -.8), (.04, 0, 1.4), (0, 0, 3.0)], 5), .16, "Bark", 10, uv_length=.4)]
    ring = [(.72 * math.cos(2 * math.pi * i / 32), 0, 3.7 + .72 * math.sin(2 * math.pi * i / 32)) for i in range(33)]
    parts.append(tube(ring, .11, "Wood", 10, caps=False))
    parts.append(tube([(0, 0, 4.4), (0, 0, 4.75)], [.14, .05], "Gold", 10))
    bake_occlusion([join("Post", parts)], .5, .5)
    join("Lamp", [ball(.62, "SignalLight", (0, 0, 3.7), scale=(1, .45, 1), segments=28, rings=16)])


def ring_of(count, radius, z, make):
    """Calls make with the place and the angle in degrees of each of some places on a circle."""
    return [make((radius * math.cos(2 * math.pi * i / count), radius * math.sin(2 * math.pi * i / count), z),
                 360 * i / count) for i in range(count)]


def turned(profile, mat, segments=48, repeat=4, smooth=True):
    """Turns a list of (radius, z) around the vertical axis, with the texture running down the profile."""
    v, uv, f = [], [], []
    along = 0
    for i, (radius, z) in enumerate(profile):
        if i:
            along += math.dist(profile[i - 1], (radius, z))
        for s in range(segments + 1):
            a = 2 * math.pi * s / segments
            v.append((radius * math.cos(a), radius * math.sin(a), z))
            uv.append((s / segments * repeat, -along * .25))
    w = segments + 1
    for i in range(len(profile) - 1):
        for s in range(segments):
            f.append((i * w + s, (i + 1) * w + s, (i + 1) * w + s + 1, i * w + s + 1))
    return mesh_object("turned", v, f, mat, uv, smooth)


def valance(radius, z, depth, count, mat, repeat):
    """Cloth with round points that hangs from the edge of a roof, visible from both sides."""
    v, uv, f = [], [], []
    steps = count * 8
    for s in range(steps + 1):
        a = 2 * math.pi * s / steps
        low = depth * (.55 + .45 * abs(math.sin(math.pi * s / 8)))
        for k, down in enumerate((0, low)):
            v.append((radius * math.cos(a), radius * math.sin(a), z - down))
            uv.append((s / steps * repeat, down * .3))
        if s:
            k = s * 2
            f += [(k - 2, k - 1, k + 1, k), (k - 2, k, k + 1, k - 1)]
    vs, uvs, fs = [], [], []
    for face in f:
        fs.append(tuple(range(len(vs), len(vs) + 4)))
        vs += [v[i] for i in face]
        uvs += [uv[i] for i in face]
    return mesh_object("valance", vs, fs, mat, uvs, False)


def banana_boat(at, turn, mat):
    """A seat of the carousel: a banana that somebody can sit in."""
    points, radii = [], []
    for i in range(13):
        t = i / 12 * 2 - 1
        points.append((1.25 * t, 0, .62 * t * t))
        radii.append(.10 + .34 * (1 - t * t) ** .6)
    parts = [place(tube(points, radii, mat, 14), (0, 0, 0), (0, 0, 0), (1, 1.15, 1))]
    parts += [ball(.13, "BananaTip", (s * 1.27, 0, .66), segments=8, rings=6) for s in (-1, 1)]
    parts.append(place(tube([(-.3, 0, 0), (.3, 0, 0)], .3, "Seat", 12), (0, 0, .24), (0, 0, 0), (1, .9, .6)))
    return [place(p, at, (0, 0, turn)) for p in parts]


def carousel():
    """What stands in the middle of a carousel. It turns with the floor."""
    parts = [turned([(0, .55), (5.7, .55), (5.9, .5), (5.95, 0), (5.95, -.2)], "PaintBlue", 48)]
    parts.append(turned([(5.72, .56), (5.85, .60), (5.98, .52), (5.98, .40), (5.9, .36)], "Gold", 48))
    column = [(1.1, 8.4), (1.15, 7.6), (1.5, 7.1), (1.15, 6.7), (1.05, 5.2), (1.5, 4.0), (1.75, 2.0), (1.6, 1.1), (2.1, .9), (2.2, .5)]
    parts.append(turned(column, "StripesRed", 32, 8))
    for z, r in ((6.7, 1.22), (4.0, 1.56), (1.05, 1.95)):
        parts.append(turned([(r - .1, z + .12), (r + .08, z), (r - .1, z - .12)], "Gold", 32))
    for i in range(8):
        a = 2 * math.pi * i / 8
        x, y = 4.5 * math.cos(a), 4.5 * math.sin(a)
        parts.append(tube([(x, y, .5), (x, y, 7.9)], .07, "Gold", 10, uv_length=1))
        parts += banana_boat((x, y, 1.5 + .55 * (i % 2)), 45 * i + 90, "Banana")
        parts.append(ball(.16, "Gold", (x, y, .6), segments=10, rings=6))
    parts.append(turned([(.2, 11.6), (1.6, 10.6), (4.5, 9.3), (8.0, 8.3), (10.2, 7.9)], "StripesRed", 64, 16))
    parts.append(turned([(10.15, 7.86), (6, 8.1), (1.1, 8.3)], "PaintCream", 48))
    parts.append(valance(10.2, 7.95, 1.0, 32, "StripesRed", 16))
    parts.append(turned([(10.1, 8.0), (10.3, 7.93), (10.1, 7.84)], "Gold", 64))
    parts.append(ball(.55, "Gold", (0, 0, 11.9), segments=16, rings=10))
    parts.append(tube([(0, 0, 12.3), (0, 0, 13.6)], [.10, .02], "Gold", 8))
    bake_occlusion([join("Carousel", parts)], 1.6, .4)
    bulbs = ring_of(40, 10.32, 7.75, lambda at, turn: ball(.13, "Bulb", at, segments=8, rings=6))
    bulbs += ring_of(16, 1.75, 6.75, lambda at, turn: ball(.10, "Bulb", at, segments=8, rings=6))
    bulbs += ring_of(28, 6.0, .28, lambda at, turn: ball(.10, "Bulb", at, segments=8, rings=6))
    join("Bulbs", bulbs)


def flag(at, mat, length=1.5):
    x, y, z = at
    v, uv, f = [], [], []
    for i in range(9):
        t = i / 8
        for k in (1, -1):
            v.append((x + length * t, y + .12 * math.sin(t * 7) * t, z + .38 * k * (1 - t)))
            uv.append((t * .4, k * .3))
        if i:
            k = 2 * i
            f += [(k - 2, k - 1, k + 1, k)]
    back = [tuple(reversed([i + len(v) for i in q])) for q in f]
    return mesh_object("flag", v + v, f + back, mat, uv + uv)


def tent(mat):
    """A round tent, 13 m across and 11 m high. The door is towards +Z of the engine."""
    parts = [turned([(5.8, 4.2), (6.0, 2.2), (6.1, -1.0)], mat, 48, 12)]
    parts.append(turned([(.12, 9.6), (.9, 7.9), (2.4, 6.3), (4.6, 4.95), (6.8, 4.2)], mat, 48, 12))
    parts.append(valance(6.8, 4.22, .8, 24, mat, 12))
    parts.append(tube([(0, 0, 9.2), (0, 0, 11.4)], .07, "Gold", 8))
    parts.append(ball(.2, "Gold", (0, 0, 11.4), segments=12, rings=8))
    parts.append(flag((.05, 0, 10.9), "PaintTrim"))
    # The open door, dark with a warm light inside.
    door = [(1.25 * math.cos(math.pi * i / 16), 0, 2.0 + 1.1 * math.sin(math.pi * i / 16)) for i in range(17)]
    outline = [(1.25, 0, -.5)] + door + [(-1.25, 0, -.5)]
    parts.append(place(tube(outline, .11, "Gold", 8, caps=False), (0, -6.12, 0)))
    bake_occlusion([join("Tent", parts)], 1.2, .4)
    v = [(x, -6.16, z) for x, y, z in outline]
    # Seen from outside, the face looks towards -Y.
    inside = mesh_object("inside", v, [tuple(range(len(v)))], "WindowLight", [(p[0], p[2]) for p in v], False)
    if inside.data.polygons[0].normal.y > 0:
        inside.data.flip_normals()
    join("Door", [inside])
    join("Bulbs", ring_of(24, 6.86, 4.15, lambda at, turn: ball(.12, "Bulb", at, segments=8, rings=6)))


def booth():
    """A stall with an awning and prizes. Its front is towards +Z of the engine."""
    parts = [box((5.2, 2.6, 1.2), "PaintBlue", (0, 0, .5), round_edges=.05),
             box((5.5, .7, .12), "Wood", (0, -1.3, 1.15)), box((5.2, .15, 3.2), "Wood", (0, 1.3, 1.7))]
    for x in (-2.6, 2.6):
        parts += [tube([(x, y, -.4), (x, y, 3.6 + .4 * (y > 0))], .08, "Gold", 8) for y in (-1.6, 1.3)]
    v, uv, f = [], [], []
    for i in range(15):
        for k in range(4):
            y = 1.7 - k * 1.45
            v.append((-3 + 6 * i / 14, y, 4.5 - .30 * k - .09 * k * k))
            uv.append((i / 14 * 4, k * .3))
        if i:
            for k in range(3):
                b = i * 4 + k
                f.append((b - 4, b - 3, b + 1, b))
    under = [tuple(reversed([i + len(v) for i in q])) for q in f]
    roof = mesh_object("roof", v + [(x, y, z - .06) for x, y, z in v], f + under, "StripesBlue", uv + uv)
    parts.append(roof)
    prizes = ("Banana", "MangoSkin", "FeatherRed", "Banana", "FeatherBlue", "MangoSkin", "Banana")
    for shelf in range(2):
        parts.append(box((4.8, .5, .07), "Wood", (0, 1.0, 1.75 + .8 * shelf)))
        for i, mat in enumerate(prizes):
            parts.append(ball(.24, mat, (-1.95 + .65 * i, 1.0, 2.03 + .8 * shelf), scale=(1, 1, 1.05), segments=12, rings=8))
    bake_occlusion([join("Booth", parts)], .8, .35)
    join("Bulbs", [ball(.11, "Bulb", (-2.9 + 5.8 * i / 11, -2.68, 2.78), segments=8, rings=6) for i in range(12)])


def light_pole():
    """A striped pole, 6.6 m high, that carries strings of bulbs."""
    parts = [tube([(0, 0, -1), (0, 0, 6.4)], .13, "StripesRed", 12, uv_length=.8),
             tube([(0, 0, -1), (0, 0, .35)], [.30, .22], "PaintBlue", 12),
             ball(.24, "Gold", (0, 0, 6.5), segments=12, rings=8)]
    bake_occlusion([join("Pole", parts)], .4, .6)


def clock_tower():
    """A tower of 46 m with four faces. Its parts Hand0 to Hand7 turn around their own places."""
    parts = [box((9, 9, 32), "PaintCream", (0, 0, 14), round_edges=.25)]
    for x in (-4.4, 4.4):
        for y in (-4.4, 4.4):
            parts.append(box((1.1, 1.1, 32.4), "StripesRed", (x, y, 14.2), round_edges=.12))
    for z, w in ((5, 9.9), (17.5, 9.9), (30, 11.4)):
        parts.append(box((w, w, .9), "PaintBlue", (0, 0, z), round_edges=.2))
        parts.append(box((w + .3, w + .3, .22), "Gold", (0, 0, z + .5), round_edges=.05))
    v, f = [], []
    levels = [(5.6, 30.8), (4.6, 32.6), (3.2, 35.6), (1.7, 40), (.25, 45)]
    for r, z in levels:
        v += [(r, r, z), (-r, r, z), (-r, -r, z), (r, -r, z)]
    vs, uvs, fs = [], [], []
    for i in range(len(levels) - 1):
        for s in range(4):
            q = [i * 4 + s, i * 4 + (s + 1) % 4, i * 4 + 4 + (s + 1) % 4, i * 4 + 4 + s]
            fs.append(tuple(range(len(vs), len(vs) + 4)))
            vs += [v[k] for k in q]
            uvs += [(0, i), (3, i), (3, i + 1), (0, i + 1)]
    parts.append(mesh_object("roof", vs, fs, "StripesBlue", uvs, False))
    parts.append(ball(.7, "Gold", (0, 0, 45.6), segments=16, rings=10))
    parts.append(tube([(0, 0, 46), (0, 0, 49)], [.14, .03], "Gold", 8))
    faces, hands = [], []
    for side in range(4):
        turn = 90 * side
        ring = turned([(3.55, 0), (3.6, .35), (3.9, .4), (4.05, 0)], "Gold", 48)
        parts.append(place(place(ring, (0, 0, 0), (90, 0, 0)), Matrix.Rotation(math.radians(turn), 3, "Z") @ Vector((0, -4.55, 24)), (0, 0, turn)))
        v = [(3.6 * math.cos(2 * math.pi * i / 48), 0, 3.6 * math.sin(2 * math.pi * i / 48)) for i in range(48)]
        disc = mesh_object("face", v, [tuple(range(48))], "ClockFace",
                           [(.5 + .5 * x / 3.6, .5 + .5 * z / 3.6) for x, y, z in v], False)
        if disc.data.polygons[0].normal.y > 0:
            disc.data.flip_normals()
        faces.append(place(disc, Matrix.Rotation(math.radians(turn), 3, "Z") @ Vector((0, -4.72, 24)), (0, 0, turn)))
        for k, (length, width) in enumerate(((3.0, .22), (2.0, .34))):
            at = Matrix.Rotation(math.radians(turn), 3, "Z") @ Vector((0, -4.95 - .08 * k, 24))
            hand = [box((width, .08, length), "DarkMetal", (0, 0, length / 2 - .4), round_edges=.03),
                    ball(width * 1.1, "Gold", scale=(1, .4, 1), segments=12, rings=8)]
            hands.append((f"Hand{side * 2 + k}", [place(h, at, (0, 0, turn)) for h in hand], tuple(at)))
    windows = []
    for z in (9, 13):
        for side in range(4):
            for x in (-1.8, 1.8):
                at = Matrix.Rotation(math.radians(90 * side), 3, "Z") @ Vector((x, -4.52, z))
                windows.append(box((1.1, .1, 2.0), "WindowLight", at, (0, 0, 90 * side), .04))
    bake_occlusion([join("Tower", parts)], 2, .45)
    join("Faces", faces)
    join("Windows", windows)
    for name, pieces, at in hands:
        join(name, pieces, at)


def ferris_wheel():
    """A wheel of 21 m radius that stands along X. The part Wheel turns around Y."""
    middle = 24
    legs = []
    for y in (-2.6, 2.6):
        for x in (-9, 9):
            legs.append(tube([(x, y * 1.9, -3), (0, y, middle)], .42, "StripesRed", 12, uv_length=.25))
        legs.append(tube([(-5.2, y * 1.5, 9), (5.2, y * 1.5, 9)], .24, "Gold", 10))
    legs.append(tube([(0, -3.1, middle), (0, 3.1, middle)], .75, "Brass", 20))
    bake_occlusion([join("Legs", legs)], 1.5, .5)
    parts, bulbs, cabins = [], [], []
    at = lambda a, r, y: (r * math.cos(a), y, middle + r * math.sin(a))
    for y in (-1.7, 1.7):
        for r, w in ((20, .24), (17.6, .15)):
            parts.append(tube([at(2 * math.pi * i / 64, r, y) for i in range(65)], w, "PaintCream", 8, caps=False))
        for i in range(16):
            a = 2 * math.pi * i / 16
            parts.append(tube([at(a, .5, y), at(a, 20, y)], .12, "PaintCream", 6))
            parts.append(tube([at(a, 17.6, y), at(a + math.pi / 16, 20, y), at(a + math.pi / 8, 17.6, y)], .08, "Gold", 6))
        for i in range(96):
            bulbs.append(ball(.20, "Bulb", at(2 * math.pi * i / 96, 20, y * 1.17), segments=6, rings=4))
        for i in range(16):
            for k in range(1, 8):
                bulbs.append(ball(.15, "Bulb", at(2 * math.pi * i / 16, 2.3 * k, y * 1.12), segments=6, rings=4))
    mats = ("Paint", "Banana", "FeatherBlue", "MangoSkin")
    for i in range(16):
        a = 2 * math.pi * i / 16
        parts.append(tube([at(a, 20, -1.7), at(a, 20, 1.7)], .12, "Gold", 8))
        cabins.append(ball(1.35, mats[i % 4], at(a, 20.0, 0), segments=18, rings=12))
        cabins.append(place(tube([(0, -.09, 0), (0, .09, 0)], 1.42, "Gold", 20), at(a, 20.0, 0)))
    bake_occlusion([join("Wheel", parts + cabins, (0, 0, middle))], 1, .55)
    join("WheelBulbs", bulbs, (0, 0, middle))


def pendulum():
    """The weight of a clock, 13 m below its origin. It swings along X."""
    parts = [tube([(0, 0, 0), (0, 0, -11.4)], .13, "Brass", 10),
             tube([(0, -.5, 0), (0, .5, 0)], .3, "DarkMetal", 14)]
    disc = place(lathe([(0, .42), (.7, .40), (1.05, .30), (1.12, .42), (1.32, .42), (1.75, .16), (1.8, 0), (1.75, -.16),
                        (1.32, -.42), (1.12, -.42), (1.05, -.30), (.7, -.40), (0, -.42)], "Gold", 40), (0, 0, -13), (0, 0, 90))
    parts.append(disc)
    # A sleepy monkey face on both sides.
    for s in (-1, 1):
        parts.append(ball(.62, "TemplePaint", (0, s * .33, -12.9), scale=(1, .28, 1), segments=20, rings=12))
        parts.append(ball(.40, "PaintCream", (0, s * .46, -13.18), scale=(1.1, .22, .7), segments=16, rings=10))
        for x in (-1, 1):
            parts.append(ball(.17, "PaintCream", (x * .2, s * .48, -12.72), scale=(1, .3, 1), segments=12, rings=8))
            parts.append(ball(.075, "Pupil", (x * .2, s * .54, -12.72), scale=(1, .4, 1), segments=8, rings=6))
            parts.append(ball(.24, "TemplePaint", (x * .66, s * .33, -12.8), scale=(1, .3, 1), segments=12, rings=8))
    bake_occlusion([join("Pendulum", parts)], .5, .55)


def pendulum_frame():
    """A gate that a pendulum hangs from, for a road of 20 m. The beam is 14.5 m up."""
    parts = []
    for x in (-1, 1):
        for y in (-1.5, 1.5):
            parts.append(tube([(x * 10.6, y * 1.5, -3), (x * 8.6, y * .4, 14.5)], [.42, .30], "StripesBlue", 12, uv_length=.3))
        parts.append(tube([(x * 9.9, -1.25, 3.5), (x * 9.9, 1.25, 3.5)], .16, "Brass", 10))
        parts.append(tube([(x * 9.2, -.8, 9.2), (x * 9.2, .8, 9.2)], .16, "Brass", 10))
        wheel = [(1.25 * math.cos(2 * math.pi * i / 24) + x * 3.4, -.55, 14.6 + 1.25 * math.sin(2 * math.pi * i / 24)) for i in range(25)]
        parts.append(tube(wheel, .17, "Brass", 8, caps=False))
        for i in range(12):
            a = 2 * math.pi * i / 12
            parts.append(box((.3, .3, .3), "Brass", (x * 3.4 + 1.48 * math.cos(a), -.55, 14.6 + 1.48 * math.sin(a)), (0, -math.degrees(a), 0), .04))
            if i % 3 == 0:
                parts.append(tube([(x * 3.4, -.55, 14.6), (x * 3.4 + 1.2 * math.cos(a), -.55, 14.6 + 1.2 * math.sin(a))], .1, "Brass", 6))
    parts.append(box((18.6, .9, .8), "PaintBlue", (0, 0, 14.6), round_edges=.1))
    parts.append(box((19, 1.1, .16), "Gold", (0, 0, 15.05), round_edges=.03))
    bake_occlusion([join("Frame", parts)], 1, .45)
    join("Bulbs", [ball(.13, "Bulb", (-8.4 + 16.8 * i / 13, y, 14.1), segments=8, rings=6) for i in range(14) for y in (-.5, .5)])


def skirt(rng, z, radius, height, arms, droop, needles, snow):
    """One whorl of a fir: branches that hang down, with snow on them."""
    for i in range(arms):
        a = 2 * math.pi * (i + rng.uniform(-.25, .25)) / arms
        out = Vector((math.cos(a), math.sin(a), 0))
        reach = radius * rng.uniform(.85, 1.1)
        steps = 4
        side = Vector((-out.y, out.x, 0))
        for k in range(steps):
            # Twigs on both sides of the branch, shorter towards its end.
            t = (k + .6) / steps
            at = out * reach * t + Vector((0, 0, z - droop * reach * t * t + height * .12 * (1 - t)))
            length = reach * (.56 - .30 * t)
            for s in (-1, 1):
                turn = (out * (.75 + .5 * t) + side * s + Vector((0, 0, -.28))).normalized()
                needles.append(blade(at, turn, (0, 0, 1), length, length * .34, "Needles", droop=.24, steps=1, fold=-.35))
                if rng.random() < .8:
                    snow.append(blade(at + Vector((0, 0, .05)), turn, (0, 0, 1), length * rng.uniform(.62, .92),
                                      length * rng.uniform(.20, .28), "SnowCap", droop=.24, steps=1, fold=-.30))
        tip = out * reach * .62 + Vector((0, 0, z - droop * reach * .38))
        needles.append(blade(tip, out + Vector((0, 0, -droop * 1.1)), (0, 0, 1), reach * .5, reach * .13, "Needles", droop=.2, steps=1, fold=-.35))
        snow.append(blade(tip + Vector((0, 0, .05)), out + Vector((0, 0, -droop * 1.1)), (0, 0, 1), reach * .42, reach * .10, "SnowCap",
                          droop=.2, steps=1, fold=-.3))


def fir(height, radius, whorls, seed):
    """A fir under snow. The branches of each whorl cover the start of those below."""
    rng = random.Random(seed)
    needles, snow = [], []
    foot = height * .11
    for i in range(whorls):
        t = i / (whorls - 1)
        z = foot + (height * .93 - foot) * t ** .92
        size = radius * (1 - t) ** .85 + radius * .10
        skirt(rng, z, size, height / whorls, max(5, round(11 - 5 * t)), .42 + .12 * rng.random(), needles, snow)
    needles.append(blade((0, 0, height * .90), (0, 0, 1), (1, 0, 0), height * .11, radius * .07, "Needles", droop=0, steps=2))
    trunk = tube([(0, 0, -.6), (0, 0, height * .4), (0, 0, height * .93)], [height * .026, height * .019, height * .006], "Bark", 9, uv_length=.4)
    middle = (0, 0, height * .36)
    bake_occlusion([join("Fir", [trunk, leaves(needles, "Needles", middle), leaves(snow, "SnowCap", middle)])], height * .16, .38)


def snow_rock():
    """The rock of the other tracks, with snow on whatever faces up."""
    rock()
    from mathutils import noise
    stone = bpy.data.objects["Rock"]
    cover = stone.copy()
    cover.data = stone.data.copy()
    bpy.context.scene.collection.objects.link(cover)
    cover.name = "Snow"
    cover.data.materials.clear()
    cover.data.materials.append(material("SnowCap"))
    import bmesh
    b = bmesh.new()
    b.from_mesh(cover.data)
    b.normal_update()
    for vertex in b.verts:
        up = vertex.normal.z + .28 * noise.noise(vertex.co * 2.4)
        vertex.co += Vector((vertex.normal.x * .35, vertex.normal.y * .35, 1)) * (.13 * max(-.5, min(1, (up - .42) * 3)))
    b.to_mesh(cover.data)
    b.free()
    cover.data.update()


def crystal(base, lean, length, width, sides, mat):
    """One spike of ice: a prism with a slanted point."""
    d = Vector(lean).normalized()
    side = d.cross(Vector((.3, .9, .1))).normalized()
    up = d.cross(side)
    v, f = [], []
    for ring, (along, wide) in enumerate(((0, 1), (.62, .86), (1, .05))):
        for i in range(sides):
            a = 2 * math.pi * i / sides
            shift = .10 * math.cos(a) * length if ring == 1 else 0
            v.append(Vector(base) + d * (along * length + shift) + (side * math.cos(a) + up * math.sin(a)) * width * wide)
    for ring in range(2):
        for i in range(sides):
            k = (i + 1) % sides
            f.append((ring * sides + i, ring * sides + k, (ring + 1) * sides + k, (ring + 1) * sides + i))
    f.append(tuple(2 * sides + i for i in range(sides)))
    return mesh_object("crystal", v, f, mat, smooth=False)


def ice_spikes():
    """A group of ice spikes in a ring of snow."""
    rng = random.Random(31)
    parts = [crystal((0, 0, -.4), (.08, .05, 1), 3.4, .42, 6, "Ice")]
    for i in range(7):
        a = 2 * math.pi * i / 7 + rng.uniform(-.3, .3)
        out = Vector((math.cos(a), math.sin(a), 0))
        parts.append(crystal(out * rng.uniform(.25, .5) + Vector((0, 0, -.3)), out * rng.uniform(.3, .75) + Vector((0, 0, 1)),
                             rng.uniform(1.1, 2.4), rng.uniform(.16, .30), 6, "Ice"))
    spikes = join("Spikes", parts)
    drift = ball(1.0, "SnowCap", (0, 0, 0), scale=(1.15, 1.0, .34), segments=20, rings=10)
    bake_occlusion([spikes, join("Drift", [drift])], 1.2, .5)


def snow_pad(size, at, thick=.22, turn=(0, 0, 0)):
    return box((size[0], size[1], thick), "SnowCap", at, turn, thick * .45)


def cabin():
    """A log cabin with lit windows, a snowy roof and a chimney. The door faces -Y."""
    parts = []
    wide, deep, high = 6.2, 5.2, 2.9
    for k in range(9):
        z = .17 + k * .33
        for s in (-1, 1):
            parts.append(tube([(-wide / 2 - .35, s * deep / 2, z), (wide / 2 + .35, s * deep / 2, z)], .175, "Bark", 9, uv_length=.5))
            parts.append(tube([(s * wide / 2, -deep / 2 - .35, z + .16), (s * wide / 2, deep / 2 + .35, z + .16)], .175, "Bark", 9, uv_length=.5))
    ridge = high + 2.3
    for s in (-1, 1):
        # The gable, and one half of the roof.
        for k in range(6):
            t = k / 6
            parts.append(tube([(s * wide / 2, -deep / 2 * (1 - t), high + .25 + 2.0 * t), (s * wide / 2, deep / 2 * (1 - t), high + .25 + 2.0 * t)],
                              .175, "Bark", 9, uv_length=.5))
        slant = math.degrees(math.atan2(2.3, deep / 2))
        long = math.hypot(2.3, deep / 2) + .9
        middle = (0, s * (deep / 4 + .28), high + 1.0)
        parts.append(box((wide + 1.6, long, .16), "Planks", middle, (-s * slant, 0, 0), .03))
        lift = Vector((0, s * math.sin(math.radians(slant)), math.cos(math.radians(slant)))) * .24
        parts.append(box((wide + 1.75, long + .12, .36), "SnowCap", tuple(Vector(middle) + lift), (-s * slant, 0, 0), .16))
    parts.append(tube([(-wide / 2 - .9, 0, ridge + .22), (wide / 2 + .9, 0, ridge + .22)], .3, "SnowCap", 12))
    parts.append(box((.9, .9, 2.4), "Rock", (1.7, 1.0, ridge - .1), round_edges=.08))
    parts.append(box((1.1, 1.1, .3), "SnowCap", (1.7, 1.0, ridge + 1.2), round_edges=.13))
    parts.append(box((1.15, .16, 2.1), "Planks", (0, -deep / 2 - .16, 1.15), round_edges=.03))
    for x in (-1.9, 1.9):
        parts.append(box((1.25, .14, 1.15), "Wood", (x, -deep / 2 - .15, 1.75), round_edges=.03))
        parts.append(box((1.45, .34, .12), "SnowCap", (x, -deep / 2 - .28, 1.14), round_edges=.05))
    parts.append(box((wide + 1.4, 1.7, .22), "Planks", (0, -deep / 2 - 1.0, .1), round_edges=.03))
    parts.append(ball(1, "SnowCap", (-2.7, -deep / 2 - .5, -.1), scale=(1.4, 1.0, .5)))
    parts.append(ball(1, "SnowCap", (3.3, .4, -.1), scale=(1.1, 2.4, .7)))
    parts.append(ball(1, "SnowCap", (-3.4, 1.0, -.1), scale=(1.0, 2.0, .6)))
    lights = []
    for x in (-1.9, 1.9):
        for i in (-1, 1):
            for k in (-1, 1):
                lights.append(box((.48, .06, .43), "WindowLight", (x + i * .28, -deep / 2 - .24, 1.75 + k * .25), round_edges=.01))
    bake_occlusion([join("Cabin", parts)], 1.4, .35)
    join("Windows", lights)


def snow_monkey():
    """A snowman, but a monkey: three balls, round ears, a carrot of a tail and a scarf."""
    parts = [ball(1.15, "SnowCap", (0, 0, .95), scale=(1, 1, .92), segments=32, rings=20),
             ball(.82, "SnowCap", (0, 0, 2.35), segments=32, rings=20),
             ball(.66, "SnowCap", (0, -.02, 3.42), segments=32, rings=20)]
    for s in (-1, 1):
        parts.append(ball(.30, "SnowCap", (s * .72, 0, 3.55), scale=(.8, .45, 1)))
        parts.append(ball(.18, "Banner", (s * .74, -.10, 3.55), scale=(.8, .4, 1)))
        parts.append(ball(.075, "Coconut", (s * .21, -.62, 3.60)))
        arm = [(s * .7, -.1, 2.55), (s * 1.25, -.35, 2.75), (s * 1.75, -.35, 3.35)]
        parts.append(tube(curve(arm, 5), [.085, .08, .075, .07, .065, .06, .055, .05, .045, .04, .035], "Bark", 8))
        for turn in (-.35, .35):
            parts.append(tube([(s * 1.68, -.35, 3.22), (s * (1.75 + turn), -.38, 3.62)], [.04, .02], "Bark", 6))
    parts.append(ball(.36, "SnowCap", (0, -.45, 3.28), scale=(1.15, .7, .75)))
    for i in range(5):
        a = -1.0 + .5 * i
        parts.append(ball(.045, "Coconut", (.30 * math.sin(a), -.71 + .04 * abs(a), 3.24 - .10 * math.cos(a))))
    for z in (2.05, 2.4, 2.72):
        parts.append(ball(.085, "Coconut", (0, -.80 + .12 * abs(z - 2.35), z)))
    scarf = [(.62 * math.cos(2 * math.pi * i / 20), .62 * math.sin(2 * math.pi * i / 20), 2.93 + .04 * math.sin(i * 1.3)) for i in range(21)]
    parts.append(tube(scarf, .17, "FeatherRed", 10, caps=False))
    parts.append(box((.30, .10, 1.0), "FeatherRed", (.36, -.80, 2.42), (8, 0, -8), .04))
    parts.append(ball(.55, "Banana", (0, .02, 3.98), scale=(1, 1, .55)))
    parts.append(tube([(.78 * math.cos(2 * math.pi * i / 20), .78 * math.sin(2 * math.pi * i / 20), 3.86) for i in range(21)], .06, "Banana", 8, caps=False))
    bake_occlusion([join("SnowMonkey", parts)], .7, .4)


def snowball():
    """Rolled from wet snow, so it is lumpy. Its radius is 1."""
    from mathutils import noise
    made = ball(1, "SnowLumps", segments=72, rings=44)
    for vertex in made.data.vertices:
        p = vertex.co
        vertex.co = p * (1 + .055 * noise.noise(p * 2.6) + .035 * noise.noise(p * 6.5) + .015 * noise.noise(p * 15))
    made.data.update()
    # Projected from six sides, because a ball that rolls would show the poles of the usual map.
    layer = made.data.uv_layers.active
    for face in made.data.polygons:
        k = max(range(3), key=lambda i: abs(face.normal[i]))
        for corner in face.loop_indices:
            p = made.data.vertices[made.data.loops[corner].vertex_index].co
            layer.data[corner].uv = (p[(k + 1) % 3] * .5 + k * .37, p[(k + 2) % 3] * .5 + (.21 if p[k] > 0 else .68))
    bake_occlusion([join("Snowball", [made])], .35, .45)


def basalt_columns():
    """Columns with five to seven sides, side by side, highest in the middle."""
    rng = random.Random(41)
    parts = []
    for ring in range(-3, 4):
        for k in range(-3, 4):
            x, y = 1.02 * (ring + .5 * (k % 2)), .90 * k
            away = math.hypot(x, y * 1.25)
            if away > 3.0 + rng.uniform(-.5, .3):
                continue
            top = max(.35, (6.4 - 1.75 * away) * rng.uniform(.72, 1.12))
            sides = rng.choice((5, 6, 6, 7))
            turn = rng.uniform(0, 6)
            tilt = (rng.uniform(-.05, .05), rng.uniform(-.05, .05))
            v, f = [], []
            # The upper part of each column is a little turned, as if broken there.
            for z, wide, more in ((-1.2, .60, 0), (top * .55, .59, 0), (top * .55 + .03, .56, .06), (top - .10, .56, .06), (top, .47, .06)):
                for i in range(sides):
                    a = 2 * math.pi * i / sides + turn + more
                    v.append((x + tilt[0] * z + wide * math.cos(a), y + tilt[1] * z + wide * math.sin(a), z + (.10 * math.cos(a + turn) if z > top - .2 else 0)))
            for level in range(4):
                for i in range(sides):
                    j = (i + 1) % sides
                    f.append((level * sides + i, level * sides + j, (level + 1) * sides + j, (level + 1) * sides + i))
            f.append(tuple(4 * sides + i for i in range(sides)))
            parts.append(mesh_object("column", v, f, "Basalt", smooth=False))
    bake_occlusion([join("Columns", parts)], 1.6, .3)


def burnt_tree():
    """What is left of a tree: a black trunk with some branches, and embers in its cracks."""
    rng = random.Random(43)
    parts = [tube(curve([(0, 0, -.5), (.15, .05, 1.8), (-.10, .15, 3.6), (.25, .1, 5.6)], 5),
                  [.46, .38, .33, .30, .28, .26, .25, .24, .22, .20, .18, .16, .13, .10, .07, .03], "Basalt", 10)]
    for i in range(7):
        a = i * 2.4 + rng.uniform(-.3, .3)
        z = 1.9 + i * .48
        out = Vector((math.cos(a), math.sin(a), 0))
        long = rng.uniform(1.0, 2.0) * (1.25 - i * .09)
        start = Vector((.02, .1, z))
        middle = start + out * long * .55 + Vector((0, 0, .30))
        end = start + out * long + Vector((0, 0, rng.uniform(.7, 1.3)))
        parts.append(tube(curve([start, middle, end], 4), [.13, .11, .10, .085, .07, .055, .04, .03, .015], "Basalt", 7))
        side = Vector((-out.y, out.x, 0)) * rng.choice((-1, 1))
        parts.append(tube(curve([middle, middle + side * .4 + Vector((0, 0, .3)), middle + side * .6 + Vector((0, 0, .75))], 3),
                          [.06, .05, .045, .04, .03, .02, .01], "Basalt", 6))
    for i in range(6):
        a = i * 1.05
        out = Vector((math.cos(a), math.sin(a), 0))
        parts.append(tube([out * .2 + Vector((0, 0, .7)), out * .55 + Vector((0, 0, .15)), out * 1.1 + Vector((0, 0, -.3))], [.10, .13, .06], "Basalt", 7))
    bake_occlusion([join("Tree", parts)], .8, .4)
    glow = []
    for i in range(5):
        a = i * 1.7
        z = .5 + i * .62
        r = .425 - z * .045
        glow.append(tube([(r * math.cos(a) + .05, r * math.sin(a) + .04, z), (r * math.cos(a + .25) + .08, r * math.sin(a + .25) + .05, z + .32),
                          (r * math.cos(a + .1) + .08, r * math.sin(a + .1) + .06, z + .6)], [.01, .035, .01], "Magma", 5))
    join("Embers", glow)


def cinder_rock():
    """The rock of the other tracks, black."""
    rock()
    stone = bpy.data.objects["Rock"]
    stone.data.materials.clear()
    stone.data.materials.append(material("Basalt"))


def vent():
    """The mouth of a geyser, flat enough to drive over. Its radius is 1, and its height is in metres."""
    rng = random.Random(47)
    parts = []
    count = 15
    for i in range(count):
        a = 2 * math.pi * i / count
        r = rng.uniform(.72, .82)
        wide = rng.uniform(.15, .19)
        slab = box((wide * 1.9, wide * 1.5, .16), "Basalt", (r * math.cos(a), r * math.sin(a), .0), (0, rng.uniform(-6, 6), math.degrees(a) + rng.uniform(-14, 14)), .03)
        parts.append(slab)
    bake_occlusion([join("Ring", parts)], .3, .4)
    v = [(0, 0, .035)] + [(.66 * math.cos(2 * math.pi * i / 24), .66 * math.sin(2 * math.pi * i / 24), .03) for i in range(24)]
    f = [(0, 1 + i, 1 + (i + 1) % 24) for i in range(24)]
    mesh_object("Pool", v, f, "Magma").name = "Pool"


def bomb():
    """A rock from inside the volcano: black plates over something that glows. Its radius is 1."""
    import bmesh
    rng = random.Random(53)
    b = bmesh.new()
    bmesh.ops.create_icosphere(b, subdivisions=2, radius=1)
    v, f = [], []
    seeds = [Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(0, 1))).normalized() for _ in range(26)]
    groups = {}
    for face in b.faces:
        c = face.calc_center_median().normalized()
        groups.setdefault(max(range(26), key=lambda k: c.dot(seeds[k])), []).append([p.co.copy() for p in face.verts])
    for k, faces in groups.items():
        out = rng.uniform(.98, 1.10)
        for corners in faces:
            ring = [seeds[k] + (p.normalized() - seeds[k]) * .84 for p in corners]
            top = len(v)
            v += [p.normalized() * out for p in ring] + [p.normalized() * .82 for p in ring]
            f += [(top, top + 1, top + 2)] + [(top + i, top + 3 + i, top + 3 + (i + 1) % 3, top + (i + 1) % 3) for i in range(3)]
    b.free()
    plates = mesh_object("Plates", v, f, "Basalt", smooth=False)
    plates.name = "Plates"
    core = ball(.93, "Magma", segments=20, rings=12)
    core.name = "Core"


def stone_monkey():
    """The giant stone head of a monkey, half sunk in the ground. Lava shines from its eyes and mouth. It looks to -Y."""
    parts = [ball(1, "Basalt", (0, .3, 4.0), scale=(3.4, 3.0, 4.3), segments=30, rings=20)]
    for s in (-1, 1):
        parts.append(ball(1, "Basalt", (s * 3.6, .4, 4.6), scale=(1.15, .7, 1.7), segments=18, rings=12))
        parts.append(ball(1, "Basalt", (s * 1.25, -2.05, 4.9), scale=(1.15, .75, 1.05), segments=18, rings=12))
    parts.append(ball(1, "Basalt", (0, -2.1, 2.55), scale=(2.45, 1.7, 1.75), segments=26, rings=16))
    parts.append(box((4.9, 1.3, .75), "Basalt", (0, -2.25, 5.95), (18, 0, 0), .28))
    parts.append(box((1.0, .8, .75), "Basalt", (0, -3.55, 3.75), (12, 0, 0), .22))
    for k in range(5):
        # A crown of stone leaves.
        a = -.9 + .45 * k
        parts.append(box((1.0, .55, 1.9 - .35 * abs(k - 2)), "Basalt", (2.6 * math.sin(a), -.7, 7.6 + .9 * math.cos(a) - .5), (6, math.degrees(a) * .7, 0), .20))
    head = join("Head", parts)
    from mathutils import noise
    for vertex in head.data.vertices:
        p = vertex.co
        vertex.co = p + Vector((noise.noise(p * .9), noise.noise(p * .9 + Vector((7, 3, 1))), noise.noise(p * .9 + Vector((2, 9, 4))))) * .16
    head.data.update()
    holes = [ball(1, "Coconut", (s * 1.25, -2.60, 4.85), scale=(.72, .30, .66), segments=16, rings=10) for s in (-1, 1)]
    bake_occlusion([head], 1.6, .3)
    for made in holes:
        made.data.materials.clear()
        made.data.materials.append(material("Magma"))
    mouth = ball(1, "Magma", (0, -3.38, 2.0), scale=(1.55, .52, .42), segments=20, rings=12)
    glow = holes + [mouth]
    for s in (-1, 1):
        glow.append(ball(.26, "Basalt", (s * 1.12, -2.88, 4.78), scale=(1, .4, 1.1), segments=12, rings=8))
    # Two stripes of lava run down from the mouth.
    for s, long in ((-.7, 2.0), (.35, 1.6)):
        glow.append(tube(curve([(s, -3.75, 1.95), (s + .05, -3.78, 1.3), (s - .05, -3.35, .4), (s, -3.2, 1.7 - long)], 4), [.16, .17, .18, .16, .15, .15, .16, .17, .19, .20, .22, .24, .26], "Magma", 8))
    join("Glow", glow)


# --- The Cloud Monastery ------------------------------------------------------------------------

def curved_roof(half_x, half_y, height, z, top_x=.0, top_y=.0, lift=.0, mat="RoofTiles"):
    """A roof whose sides sag and whose corners rise, from a ridge or a small square down to its eaves. @return its parts"""
    parts = []
    lift = lift or height * .32
    down, across = 9, 14

    def point(k, u, t):
        x, y = top_x + (half_x - top_x) * t, top_y + (half_y - top_y) * t
        rise = height * (1 - t) ** 1.7 + lift * abs(u) ** 3.5 * t ** 2.5
        # Corners also reach a little further out.
        out = 1 + .07 * abs(u) ** 3 * t
        a, b = (u * x * out, y * out) if k % 2 == 0 else (u * y * out, x * out)
        return ((a, b, z + rise), (-b, a, z + rise), (-a, -b, z + rise), (b, -a, z + rise))[k]
    for k in range(4):
        v, uv, f = [], [], []
        wide = half_x if k % 2 == 0 else half_y
        long = math.hypot(half_y - top_y if k % 2 == 0 else half_x - top_x, height)
        for i in range(down + 1):
            t = i / down
            for j in range(across + 1):
                u = 2 * j / across - 1
                v.append(point(k, u, t))
                uv.append((u * (.15 + .85 * t) * wide / 3.0, (1 - t) * long / 2.4))
                if i and j:
                    a = i * (across + 1) + j
                    f.append((a - across - 2, a - 1, a, a - across - 1))
        parts.append(mesh_object("roof", v, f, mat, uv))
        # The edge, and the underside of painted wood.
        edge = [Vector(point(k, 2 * j / across - 1, 1)) for j in range(across + 1)]
        parts.append(tube(edge, .10 + .012 * wide, "Lacquer", 6))
        under = [(p.x, p.y, p.z - .06) for p in edge] + [(p.x * .45, p.y * .45, z - .05) for p in edge]
        n = across + 1
        parts.append(mesh_object("under", under, [(j, j + 1, j + 1 + n, j + n) for j in range(across)], "Lacquer"))
        # Ridges down to the corners, with a curl of gold.
        ridge = [Vector(point(k, 1, i / down)) + Vector((0, 0, .08)) for i in range(down + 1)]
        parts.append(tube(ridge, [.11 + .006 * wide] * (down + 1), mat, 7))
        parts.append(ball(.17 + .012 * wide, "Gold", tuple(ridge[-1] + Vector((0, 0, .12))), segments=10, rings=6))
    if top_x > 0:
        parts.append(tube([(-top_x - .2, 0, z + height + .12), (top_x + .2, 0, z + height + .12)], .22, mat, 9))
        for side in (-1, 1):
            parts.append(ball(.36, "Gold", (side * (top_x + .1), 0, z + height + .35), scale=(.6, .6, 1.2), segments=12, rings=8))
    return parts


def paper_windows(x0, x1, y, z, high, count, lights, parts, around=False):
    """Lit windows of paper behind bars, on a wall that faces along Y, or X."""
    step = (x1 - x0) / count
    for i in range(count):
        x = x0 + (i + .5) * step
        wide = step * .72
        for mat, size, out, where in (("PaperGlow", (wide, .05, high), .0, lights), ("Lacquer", (wide + .16, .06, .1), .04, parts)):
            sides = ((0,),) if mat == "PaperGlow" else ((-high / 2,), (high / 2,), (0,))
            for (dz,) in sides:
                at = (x, y + math.copysign(out, y), z + dz)
                size_now, place_now = size, at
                if around:
                    size_now, place_now = (size[1], size[0], size[2]), (at[1], at[0], at[2])
                where.append(box(size_now, mat, place_now, round_edges=0))
        for dx in (-wide / 2, -wide / 6, wide / 6, wide / 2):
            at = (x + dx, y + math.copysign(.04, y), z)
            size_now = (.06, .06, high)
            if around:
                at = (at[1], at[0], at[2])
            parts.append(box(size_now, "Lacquer", at, round_edges=0))


def pagoda():
    """A tower of four floors, 25 m high. Its door faces -Y."""
    parts, lights = [box((11, 11, 9), "KarstStone", (0, 0, -3.7), round_edges=.12), box((9.6, 9.6, .5), "KarstStone", (0, 0, 1.0), round_edges=.08)], []
    z = 1.2
    for floor in range(4):
        half = 3.7 - .55 * floor
        high = 3.5 - .3 * floor
        parts.append(box((2 * half, 2 * half, high), "Plaster", (0, 0, z + high / 2), round_edges=.03))
        for x in (-1, -.34, .34, 1):
            for y in (-1, -.34, .34, 1):
                if max(abs(x), abs(y)) == 1:
                    parts.append(tube([(x * half, y * half, z), (x * half, y * half, z + high)], .19 - .02 * floor, "Lacquer", 9))
        for s in (-1, 1):
            paper_windows(-half * .92, half * .92, s * (half + .04), z + high * .52, high * .42, 3, lights, parts)
            paper_windows(-half * .92, half * .92, s * (half + .04), z + high * .52, high * .42, 3, lights, parts, True)
        parts.append(box((2 * half + .5, 2 * half + .5, .28), "Lacquer", (0, 0, z + high), round_edges=.04))
        roof = 1.9 if floor < 3 else 3.2
        inner = half - .6 if floor < 3 else .15
        parts += curved_roof(half + 2.3 - .2 * floor, half + 2.3 - .2 * floor, roof, z + high + .1, inner, inner, .75 - .07 * floor)
        z += high + (1.5 if floor < 3 else 3.2)
    parts.append(tube([(0, 0, z - .4), (0, 0, z + 3.0)], [.12, .05], "Gold", 8))
    for k in range(5):
        parts.append(ball(.52 - .07 * k, "Gold", (0, 0, z + .3 + .5 * k), scale=(1, 1, .28), segments=16, rings=8))
    bake_occlusion([join("Pagoda", parts)], 1.6, .34)
    join("Windows", lights)


def monastery_hall():
    """A low wide hall with an open porch, 22 m wide. It faces -Y."""
    parts, lights = [box((23, 13.5, 9), "KarstStone", (0, 0, -3.6), round_edges=.12), box((8, 2.4, 3), "KarstStone", (0, -7.6, -1.05), round_edges=.08)], []
    parts.append(box((18, 8.4, 4.2), "Plaster", (0, .6, 3.0), round_edges=.03))
    for x in range(7):
        for y in (-5.0, 5.4):
            parts.append(tube([(-10 + x * 3.33, y, .9), (-10 + x * 3.33, y, 5.2)], .24, "Lacquer", 10))
            parts.append(ball(.38, "KarstStone", (-10 + x * 3.33, y, .95), scale=(1, 1, .5), segments=12, rings=6))
    for y in (-5.0, 5.4):
        parts.append(box((21, .3, .5), "Lacquer", (0, y, 4.95), round_edges=.05))
    for s in (-1, 1):
        parts.append(box((.3, 10.4, .5), "Lacquer", (s * 10, .2, 4.95), round_edges=.05))
    paper_windows(-8.6, 8.6, -3.64, 2.85, 2.7, 7, lights, parts)
    paper_windows(-8.6, 8.6, 4.84, 3.2, 1.8, 7, lights, parts)
    for piece in curved_roof(12.6, 7.8, 4.4, 5.1, 7.0, .2, 1.25):
        parts.append(place(piece, (0, .2, 0)))
    for x in (-6.6, 0, 6.6):
        lights.append(ball(.42, "PaperGlow", (x, -5.0, 4.05), scale=(1, 1, 1.15), segments=14, rings=10))
        parts.append(tube([(x, -5, 4.45), (x, -5, 4.8)], .03, "Rope", 5))
    bake_occlusion([join("Hall", parts)], 2.0, .34)
    join("Windows", lights)


def painted_gate():
    """A gate over the road, 24 m wide inside. The way through goes along Y."""
    parts = []
    for s in (-1, 1):
        for y in (-1.3, 1.3):
            parts.append(tube([(s * 12.4, y, -1.5), (s * 12.4, y, 8.2)], [.48, .42], "Lacquer", 14))
            parts.append(box((1.5, 1.5, 1.9), "KarstStone", (s * 12.4, y, -.1), round_edges=.12))
        parts.append(box((.5, 2.6, .6), "Lacquer", (s * 12.4, 0, 7.0), round_edges=.06))
    for y in (-1.3, 1.3):
        parts.append(box((27.6, .6, .8), "Lacquer", (0, y, 7.9), round_edges=.08))
        parts.append(box((25.4, .4, .5), "Lacquer", (0, y, 6.6), round_edges=.06))
        for k in range(8):
            parts.append(box((.7, .5, .5), "Gold", (-10.5 + 3 * k, y, 7.25), round_edges=.08))
    for piece in curved_roof(16.2, 3.4, 2.6, 8.4, 12.6, .15, 1.0):
        parts.append(piece)
    # A bright disc with three swirls, the sign of the wind.
    for y in (-1.75, 1.75):
        parts.append(ball(1.25, "Gold", (0, y, 7.3), scale=(1, .12, 1), segments=30, rings=14))
        for k in range(3):
            a = 2 * math.pi * k / 3
            swirl = [(.95 * (1 - i / 12) * math.cos(a + i * .30), y + math.copysign(.16, y), 7.3 + .95 * (1 - i / 12) * math.sin(a + i * .30)) for i in range(10)]
            parts.append(tube(swirl, [.13 - .009 * i for i in range(10)], "Lacquer", 7))
    bake_occlusion([join("Gate", parts)], 1.6, .36)


def bell_tower():
    """An open tower with a great bell, 13 m high. The bell swings around the X axis of its own node."""
    parts = [box((9, 9, 10), "KarstStone", (0, 0, -3.1), round_edges=.2), box((7.6, 7.6, .5), "KarstStone", (0, 0, 2.1), round_edges=.08)]
    for x in (-1, 1):
        for y in (-1, 1):
            parts.append(tube([(x * 3.1, y * 3.1, 2.2), (x * 2.75, y * 2.75, 8.4)], [.36, .30], "Lacquer", 12))
        parts.append(box((.36, 6.4, .5), "Lacquer", (x * 2.85, 0, 7.6), round_edges=.05))
        parts.append(box((6.4, .36, .5), "Lacquer", (0, x * 2.85, 7.6), round_edges=.05))
        parts.append(box((.2, 6.0, .22), "Lacquer", (x * 3.0, 0, 3.2), round_edges=.03))
    parts.append(box((6.6, .5, .6), "Lacquer", (0, 0, 7.9), round_edges=.06))
    parts += curved_roof(5.4, 5.4, 3.4, 8.3, .12, .12, 1.3)
    parts.append(ball(.5, "Gold", (0, 0, 12.0), scale=(1, 1, 1.4), segments=16, rings=10))
    bake_occlusion([join("Tower", parts)], 1.6, .36)
    profile = [(0, .25), (.55, .2), (.95, .0), (1.12, -.5), (1.18, -1.4), (1.28, -2.2), (1.5, -2.75), (1.46, -2.8), (1.2, -2.7), (1.0, -1.0), (0, -.3)]
    shell = place(lathe([(r, z) for r, z in profile], "Bronze", 40), (0, 0, 7.0), (0, -90, 0))
    bell = [shell, tube([(0, 0, 7.15), (0, 0, 7.7)], .14, "Bronze", 8)]
    for z, r in ((6.4, 1.17), (5.1, 1.27)):
        ring = [(r * math.cos(2 * math.pi * i / 32), r * math.sin(2 * math.pi * i / 32), z) for i in range(33)]
        bell.append(tube(ring, .05, "Gold", 6, caps=False))
    for k in range(12):
        a = 2 * math.pi * k / 12
        for z in (6.05, 5.7):
            bell.append(ball(.075, "Gold", (1.19 * math.cos(a), 1.19 * math.sin(a), z), segments=8, rings=5))
    made = join("Bell", bell, (0, 0, 7.7))
    bake_occlusion([made], .8, .5)


def stone_lantern():
    """A lantern of stone, 2.5 m high, with paper in its window."""
    parts = [box((1.1, 1.1, .9), "KarstStone", (0, 0, -.1), round_edges=.09),
             tube([(0, 0, .3), (0, 0, 1.3)], [.24, .20], "KarstStone", 10),
             tube([(0, 0, 1.25), (0, 0, 1.45)], [.36, .56], "KarstStone", 6)]
    for k in range(6):
        a = 2 * math.pi * (k + .5) / 6
        parts.append(tube([(.40 * math.cos(a), .40 * math.sin(a), 1.4), (.40 * math.cos(a), .40 * math.sin(a), 2.0)], .07, "KarstStone", 5))
    parts.append(tube([(0, 0, 1.98), (0, 0, 2.08), (0, 0, 2.2), (0, 0, 2.42)], [.86, .84, .46, .12], "KarstStone", 6))
    parts.append(ball(.13, "KarstStone", (0, 0, 2.5), segments=10, rings=6))
    bake_occlusion([join("Lantern", parts)], .6, .4)
    join("Light", [tube([(0, 0, 1.45), (0, 0, 1.98)], .33, "PaperGlow", 6)])


def monastery_wall():
    """A piece of garden wall, 8 m long, with a small roof."""
    parts = [box((8.05, .7, 3.4), "KarstStone", (0, 0, -1.1), round_edges=.05), box((8.02, .5, 1.9), "Plaster", (0, 0, 1.4), round_edges=0),
             box((8.05, .62, .16), "Lacquer", (0, 0, 2.3), round_edges=.02)]
    for s in (-1, 1):
        v = [(-4.02, 0, 3.0), (4.02, 0, 3.0), (4.02, s * .5, 2.62), (-4.02, s * .5, 2.62), (4.02, s * .95, 2.42), (-4.02, s * .95, 2.42)]
        faces = [(0, 3, 2, 1), (3, 5, 4, 2)] if s < 0 else [(0, 1, 2, 3), (3, 2, 4, 5)]
        faces = [tuple(reversed(f)) for f in faces]
        uv = [(0, .5), (2.68, .5), (2.68, .22), (0, .22), (2.68, 0), (0, 0)]
        parts.append(mesh_object("roof", v, faces, "RoofTiles", uv))
        parts.append(tube([(-4.02, s * .95, 2.42), (4.02, s * .95, 2.42)], .06, "Lacquer", 6))
        # A round window with a lattice.
        ring = [(.62 * math.cos(2 * math.pi * i / 24), s * .27, 1.35 + .62 * math.sin(2 * math.pi * i / 24)) for i in range(25)]
        parts.append(tube(ring, .07, "Lacquer", 6, caps=False))
        parts.append(ball(.60, "Coconut", (0, s * .25, 1.35), scale=(1, .03, 1), segments=20, rings=8))
        for k in (-.3, 0, .3):
            half = math.sqrt(.62 ** 2 - k * k)
            parts.append(box((.05, .05, 2 * half), "Lacquer", (k, s * .285, 1.35), round_edges=0))
            parts.append(box((2 * half, .05, .05), "Lacquer", (0, s * .285, 1.35 + k), round_edges=0))
    parts.append(tube([(-4.02, 0, 3.05), (4.02, 0, 3.05)], .15, "RoofTiles", 8))
    bake_occlusion([join("Wall", parts)], .8, .38)


def blossom_tree():
    """An old tree that leans, with clouds of blossom, 8 m high."""
    rng = random.Random(61)
    trunk = [(0, 0, -.6), (.15, 0, .8), (.7, .1, 2.2), (.5, .2, 3.6), (1.0, .1, 4.8)]
    path = curve(trunk, 5)
    parts = [tube(path, [.50 - .30 * (i / (len(path) - 1)) ** .8 for i in range(len(path))], "Bark", 11, uv_length=.4)]
    ends = [Vector((1.3, .2, 6.6))]
    for a, low, reach, up in ((.4, 2.4, 3.0, 2.4), (2.3, 2.9, 3.1, 2.0), (4.0, 3.3, 2.6, 2.6), (5.3, 3.8, 2.7, 2.1), (3.2, 4.4, 2.2, 2.3)):
        start = min(path, key=lambda p: abs(p.z - low))
        out = Vector((math.cos(a), math.sin(a), 0))
        end = start + out * reach + Vector((0, 0, up))
        parts.append(tube(curve([start, start + out * reach * .5 + Vector((0, 0, up * .25)), end], 5),
                          [.20 - .014 * i for i in range(11)], "Bark", 7, uv_length=.4))
        ends.append(end)
    blades, light = [], []
    for end in ends:
        for k in range(130):
            d = Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(.2, .8))).normalized()
            at = end + Vector((d.x * 1.75, d.y * 1.75, d.z * .95)) * rng.uniform(.6, 1.05)
            tangent = d.cross(Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(0, 1))))
            (light if k % 3 == 0 else blades).append(
                blade(at, tangent + d * .4, d, rng.uniform(.42, .66), rng.uniform(.17, .24), "Blossom", droop=.2, steps=2))
    parts.append(leaves(blades, "Blossom", (.9, 0, 5.4)))
    parts.append(leaves(light, "BlossomLight", (.9, 0, 5.4)))
    bake_occlusion([join("BlossomTree", parts)], 1.6, .42)


def karst_tower():
    """A tall rock that stands in the sea of clouds, 60 m high, with moss and trees on it."""
    from mathutils import noise
    rng = random.Random(67)
    v, uv, f = [], [], []
    rings, around = 34, 36

    def radius(z, a):
        t = z / 60
        base = 11.5 * (1 - .45 * t) * (1 if t < .9 else math.sqrt(max(.0, 1 - ((t - .9) / .1) ** 2)) * .92 + .08)
        ribs = noise.noise(Vector((math.cos(a) * 1.7, math.sin(a) * 1.7, z * .018))) * .45
        ledges = noise.noise(Vector((math.cos(a) * .7, math.sin(a) * .7, z * .16))) * .20
        rough = noise.noise(Vector((math.cos(a) * 5, math.sin(a) * 5, z * .30))) * .10
        return base * (1 + ribs + ledges + rough)
    for i in range(rings + 1):
        z = 60 * i / rings
        for s in range(around + 1):
            a = 2 * math.pi * s / around
            r = radius(z, a) if i < rings else .1
            v.append((r * math.cos(a), r * math.sin(a), z))
            uv.append((s / around * 5, z / 13))
            if i and s:
                k = i * (around + 1) + s
                f.append((k - around - 2, k - around - 1, k, k - 1))
    parts = [mesh_object("rock", v, f, "KarstStone", uv)]
    blades, light = [], []
    for i in range(26):
        a = rng.uniform(0, 6.28)
        z = rng.uniform(18, 53) if i > 9 else rng.uniform(54, 59)
        r = radius(z, a) * (.95 if i > 9 else rng.uniform(.1, .8))
        end = Vector((r * math.cos(a), r * math.sin(a), z + 1.2))
        for k in range(26):
            d = Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(.35, .6))).normalized()
            at = end + Vector((d.x * 2.3, d.y * 2.3, d.z * 1.4)) * rng.uniform(.6, 1)
            tangent = d.cross(Vector((rng.gauss(0, 1), rng.gauss(0, 1), rng.gauss(0, 1))))
            (light if k % 4 == 0 else blades).append(blade(at, tangent + d * .4, d, rng.uniform(1.3, 1.9), rng.uniform(.45, .6), "Leaf", droop=.3, steps=2))
    parts.append(leaves(blades, "Leaf", (0, 0, 34)))
    parts.append(leaves(light, "LeafLight", (0, 0, 34)))
    bake_occlusion([join("KarstTower", parts)], 5.0, .35)


def cloud_floor():
    """A cloud that carries karts, 1 m long and wide, whose upper side is flat at the height 0."""
    rng = random.Random(71)
    v, f, uv = [], [], []
    count = 28

    def edge(a):
        # A square with round corners and bulges.
        c, d = math.cos(a), math.sin(a)
        r = .5 / max(abs(c), abs(d)) if max(abs(c), abs(d)) > .84 else .5 / .84
        return r * (.965 + .035 * math.cos(a * 11 + 1))
    parts = []
    for i, (scale, z) in enumerate(((0, .012), (.5, .012), (.85, .008), (.97, -.004), (1.03, -.035), (.98, -.07), (.75, -.095), (0, -.10))):
        for s in range(count * 2 + 1):
            a = 2 * math.pi * s / (count * 2)
            r = edge(a) * scale
            v.append((r * math.cos(a), r * math.sin(a), z))
            uv.append((r * math.cos(a) + .5, r * math.sin(a) + .5))
            if i and s:
                k = i * (count * 2 + 1) + s
                f.append((k - count * 2 - 2, k - 1, k, k - count * 2 - 1))
    parts.append(mesh_object("cloud", v, f, "CloudPuff", uv))
    for i in range(30):
        a = 2 * math.pi * i / 30 + rng.uniform(-.08, .08)
        r = edge(a) * rng.uniform(.90, .99)
        size = rng.uniform(.055, .095)
        # Higher at both sides than where karts drive on and off.
        beside = max(0, abs(math.cos(a)) - .62) / .38
        parts.append(ball(size, "CloudPuff", (r * math.cos(a) * (1 + .04 * beside), r * math.sin(a), -.035 - size * .45 + .07 * beside),
                          scale=(1, 1, .75), segments=14, rings=9))
    for i in range(16):
        a, r = rng.uniform(0, 6.28), rng.uniform(0, .36)
        parts.append(ball(rng.uniform(.08, .14), "CloudPuff", (r * math.cos(a), r * math.sin(a), -.09), scale=(1, 1, .7), segments=14, rings=9))
    bake_occlusion([join("Cloud", parts)], .12, .72)


def sky_lantern():
    """A lantern of paper that hot air carries, 1.5 m high, with a flame under it. Its middle is the origin."""
    v, uv, f = [], [], []
    profile = [(.40, -.72), (.47, -.45), (.56, -.05), (.60, .30), (.52, .58), (.30, .74), (0, .80)]
    for i, (r, z) in enumerate(profile):
        for s in range(33):
            a = 2 * math.pi * s / 32
            rib = 1 + .035 * abs(math.cos(a * 4))
            v.append((r * rib * math.cos(a), r * rib * math.sin(a), z))
            uv.append((s / 8, i / 6))
            if i and s:
                k = i * 33 + s
                f.append((k - 34, k - 33, k, k - 1))
    join("Paper", [mesh_object("paper", v, f, "LanternPaper", uv)])
    ring = [(.41 * math.cos(2 * math.pi * i / 24), .41 * math.sin(2 * math.pi * i / 24), -.72) for i in range(25)]
    frame = [tube(ring, .025, "Wood", 6, caps=False), box((.82, .03, .03), "Wood", (0, 0, -.72), round_edges=0), box((.03, .82, .03), "Wood", (0, 0, -.72), round_edges=0)]
    for k in range(4):
        a = math.pi * k / 2 + .785
        frame.append(tube([(.48 * math.cos(a), .48 * math.sin(a), -.4), (.61 * math.cos(a), .61 * math.sin(a), .0), (.63 * math.cos(a), .63 * math.sin(a), .3)], .012, "Lacquer", 5))
    for s in (-1, 1):
        frame.append(tube([(0, s * .41, -.74), (0, s * .43, -1.1)], [.03, .055], "Lacquer", 6))
    join("Frame", frame)
    join("Flame", [ball(.10, "Fire", (0, 0, -.60), scale=(1, 1, 1.7), segments=10, rings=8)])


def streamer_pole():
    """A pole 7.5 m high for a streamer, with a ring at the top."""
    parts = [tube([(0, 0, -1.2), (0, 0, 7.4)], [.13, .075], "Lacquer", 9), ball(.17, "Gold", (0, 0, 7.5), segments=12, rings=8),
             box((.7, .7, .8), "KarstStone", (0, 0, 0), round_edges=.08), tube([(0, 0, 6.9), (0, 0, 7.05)], .13, "Gold", 9)]
    bake_occlusion([join("Pole", parts)], .5, .45)


def coloured(obj, rgb):
    """Gives a part of a model its own colour, which bake_coloured keeps. Only for materials that are white themselves."""
    colours = obj.data.color_attributes.new("Tint", "FLOAT_COLOR", "POINT")
    for item in colours.data:
        item.color = (*rgb, 1)
    return obj


def bake_coloured(objects, distance=0.6, floor=0.25):
    bake_occlusion(objects, distance, floor)
    for obj in objects:
        tints = obj.data.color_attributes["Tint"]
        colours = obj.data.color_attributes["Color"]
        for light, tint in zip(colours.data, tints.data):
            light.color = [a * b for a, b in zip(light.color, tint.color)]
        obj.data.color_attributes.remove(obj.data.color_attributes["Tint"])
        obj.data.color_attributes.active_color = obj.data.color_attributes["Color"]
        # The one that is exported.
        obj.data.color_attributes.render_color_index = obj.data.color_attributes.active_color_index


CIRCUS = ((.72, .05, .05), (.95, .66, .12), (.06, .22, .55), (.90, .82, .66), (.05, .42, .36), (.52, .16, .50))
FURS = ((.20, .10, .045), (.34, .17, .07), (.10, .065, .05), (.46, .24, .08), (.30, .25, .20))


def grand_stand():
    """Rows of benches with monkeys, 15 m wide and 6 m deep. They look towards +Z of the engine."""
    rng = random.Random(5)
    steps = [box((15, 1.25, .7 * (i + 1) + 1), "Wood", (0, .6 + 1.2 * i, .35 * (i + 1) - .5), round_edges=0) for i in range(5)]
    front = [box((15.2, .16, 1.9), "PaintBlue", (0, -.35, .4), round_edges=.03), box((15.3, .24, .14), "Gold", (0, -.35, 1.38), round_edges=.03)]
    front += [place(star(.58, .10, "Gold"), (x, -.45, .72), (90, 0, 0)) for x in range(-6, 7, 3)]
    back = [box((15.2, .2, 5.6), "StripesRed", (0, 6.4, 2.6), round_edges=0)]
    back += [tube([(x, 6.4, -1), (x, 6.4, 6.3)], .12, "Gold", 8) for x in (-7.5, 0, 7.5)]
    bake_occlusion([join("Stand", steps + front + back)], 1.2, .35)
    crowd = []
    for row in range(5):
        for seat in range(13):
            if rng.random() < .13:
                continue
            x = -6.9 + 1.15 * seat + rng.uniform(-.14, .14)
            y, z = .62 + 1.2 * row, .7 * (row + 1) + rng.uniform(-.04, .06)
            size = rng.uniform(.85, 1.15)
            fur, shirt = rng.choice(FURS), rng.choice(CIRCUS)
            turn = rng.uniform(-28, 28)
            whole = [coloured(ball(.34, "Crowd", (0, 0, .38), scale=(1, .8, 1.2), segments=6, rings=4), shirt),
                     coloured(ball(.33, "Crowd", (0, -.03, 1.0), scale=(1, .95, .95), segments=8, rings=5), fur),
                     coloured(ball(.23, "Crowd", (0, -.18, .93), scale=(1.05, .9, .85), segments=6, rings=4), (.74, .46, .27))]
            whole += [coloured(ball(.13, "Crowd", (s * .34, .02, 1.03), scale=(.6, 1, 1), segments=5, rings=3), (.66, .38, .22)) for s in (-1, 1)]
            whole += [coloured(ball(.045, "Crowd", (s * .10, -.365, 1.04), segments=4, rings=2), (.01, .01, .01)) for s in (-1, 1)]
            if rng.random() < .45:
                # Whoever cheers has both arms up.
                whole += [coloured(tube([(s * .28, 0, .55), (s * .46, -.05, .95), (s * .40, -.08, 1.36)], [.09, .075, .09], "Crowd", 5), fur) for s in (-1, 1)]
            if rng.random() < .3:
                whole.append(coloured(turned([(.02, 1.72), (.2, 1.27), (.0, 1.25)], "Crowd", 8, 1), rng.choice(CIRCUS)))
            crowd += [place(part, (x, y, z), (0, 0, turn), (size,) * 3) for part in whole]
    bake_coloured([join("Crowd", crowd)], .5, .45)


def tent_mast():
    """A striped mast, 74 m high, with crowns of bulbs and a ring from which the ropes of the tent hang."""
    parts = [turned([(.62, 74), (.72, 40), (.85, 6), (.9, 3)], "StripesRed", 24, 4),
             turned([(.95, 3.2), (1.3, 3.0), (1.35, 2.6), (1.9, .9), (2.4, .7), (2.5, -.6)], "PaintBlue", 24, 4)]
    for z, r in ((3.05, 1.42), (.85, 2.5), (13, .98), (25, .95), (50, .85)):
        parts.append(turned([(r - .3, z + .2), (r, z + .12), (r + .06, z), (r, z - .12), (r - .3, z - .2)], "Gold", 24))
    bake_occlusion([join("Mast", parts)], 1.5, .45)
    bulbs = []
    for z, r in ((3.35, 1.3), (13.3, 1.0), (25.3, 1.0)):
        bulbs += ring_of(12, r, z, lambda at, turn: ball(.15, "Bulb", at, segments=8, rings=6))
    join("Bulbs", bulbs)


def fire_hoop():
    """A hoop with a radius of 1. The game adds the flames."""
    v, uv, f = [], [], []
    for i in range(49):
        a = 2 * math.pi * i / 48
        for s in range(9):
            b = 2 * math.pi * s / 8
            r = 1.045 + .045 * math.cos(b)
            v.append((r * math.sin(a), .06 * math.sin(b), r * math.cos(a)))
            uv.append((i / 48 * 12, s / 8))
        if i:
            for s in range(8):
                k = i * 9 + s
                f.append((k - 9, k, k + 1, k - 8))
    join("Hoop", [mesh_object("ring", v, f, "Gold", uv)])


def trampoline():
    """Two metres wide and long, so that the game can stretch it. The cloth is a part of its own."""
    frame, pads = [], []
    for s in (-1, 1):
        frame += [tube([(s * .97, -.97, .10), (s * .97, .97, .10)], .05, "Gold", 8), tube([(-.97, s * .97, .10), (.97, s * .97, .10)], .05, "Gold", 8)]
        pads += [box((.16, 2.0, .05), "PaintBlue", (s * .90, 0, .15), round_edges=.02), box((1.7, .16, .05), "PaintBlue", (0, s * .90, .15), round_edges=.02)]
    bake_occlusion([join("Frame", frame + pads)], .3, .5)
    v, uv, f = [], [], []
    n = 12
    for i in range(n + 1):
        for k in range(n + 1):
            x, y = -.84 + 1.68 * i / n, -.84 + 1.68 * k / n
            deep = max(0, 1 - max(abs(x), abs(y)) / .84)
            v.append((x, y, .13 - .10 * min(1, deep * 1.6)))
            uv.append((i / n, k / n))
            if i and k:
                c = i * (n + 1) + k
                f.append((c - n - 2, c - 1, c, c - n - 1))
    join("Skin", [mesh_object("skin", v, f, "TrampolineCloth", uv)])


def circus_ball():
    """A ball of eight coloured pieces with a star at both ends. Its radius is 1."""
    v, f, uv, tint = [], [], [], []
    colours = (CIRCUS[0], CIRCUS[3], CIRCUS[2], CIRCUS[3], CIRCUS[1], CIRCUS[3], CIRCUS[4], CIRCUS[3])
    across, rings = 5, 24
    for piece in range(8):
        for r in range(rings + 1):
            a = math.pi * r / rings
            for s in range(across + 1):
                t = s / across
                b = 2 * math.pi * (piece + t) / 8
                # Seams lie a little deeper.
                deep = 1 - .018 * math.exp(-min(t, 1 - t) * math.sin(a) * 26)
                v.append((deep * math.sin(a) * math.cos(b), deep * math.sin(a) * math.sin(b), deep * math.cos(a)))
                uv.append((t, r / rings))
                tint.append(colours[piece] if .30 < a < math.pi - .30 else CIRCUS[1])
        base = piece * (rings + 1) * (across + 1)
        for r in range(rings):
            for s in range(across):
                k = base + r * (across + 1) + s
                f.append((k, k + across + 1, k + across + 2, k + 1))
    made = mesh_object("ball", v, f, "Varnish", uv)
    colours = made.data.color_attributes.new("Tint", "FLOAT_COLOR", "POINT")
    for item, colour in zip(colours.data, tint):
        item.color = (*colour, 1)
    bake_coloured([join("Ball", [made])], .3, .8)


def podium():
    """What animals stand on: a round pedestal, 2.4 m across and 1.1 m high."""
    parts = [turned([(0, 1.1), (1.02, 1.1), (1.06, 1.06)], "PaintCream", 32, 1),
             turned([(1.0, .94), (1.2, .12)], "StripesRed", 32, 8),
             turned([(1.0, 1.12), (1.1, 1.08), (1.1, .96), (1.0, .92)], "Gold", 32), turned([(1.1, .2), (1.28, .14), (1.3, -.4)], "PaintBlue", 32)]
    parts += [place(star(.24, .06, "Gold"), (1.13 * math.cos(a), 1.13 * math.sin(a), .52), (90, 0, math.degrees(a) + 90))
              for a in (2 * math.pi * (i + .5) / 8 for i in range(8))]
    bake_occlusion([join("Podium", parts)], .5, .4)


def balloons():
    """A bunch of balloons, 6 m high, tied to a small weight."""
    rng = random.Random(3)
    parts = [coloured(ball(.22, "Varnish", (0, 0, .1), segments=10, rings=6), CIRCUS[2])]
    for i in range(13):
        a = i * 2.4
        r = .24 * i ** .62
        x, y, z = r * math.cos(a), r * math.sin(a), 5.7 - .16 * r * r - .55 * r + rng.uniform(-.1, .1)
        parts.append(coloured(ball(.44, "Varnish", (x, y, z), scale=(1, 1, 1.18), segments=14, rings=9), CIRCUS[i % 6]))
        parts.append(coloured(tube([(x, y, z - .5), (x * .4, y * .4, 2.6), (0, 0, .25)], .012, "Varnish", 4, caps=False), (.8, .75, .65)))
    bake_coloured([join("Balloons", parts)], .6, .55)


def circus_wagon():
    """A wagon with bars, 5.4 m long. Its side is towards +Z of the engine."""
    parts = [box((5.4, 2.4, .35), "PaintTrim", (0, 0, 1.15), round_edges=.05), box((5.2, 2.3, .25), "Lacquer", (0, 0, 1.42), round_edges=.04),
             box((5.4, 2.4, .3), "Lacquer", (0, 0, 3.75), round_edges=.06), box((4.9, .1, 2.1), "PaintBlue", (0, 1.0, 2.6), round_edges=0)]
    for x in (-2.5, 2.5):
        parts.append(box((.28, 2.3, 2.3), "PaintTrim", (x, 0, 2.6), round_edges=.05))
    parts += [tube([(-2.2 + .44 * i, -1.1, 1.5), (-2.2 + .44 * i, -1.1, 3.65)], .035, "Gold", 6, caps=False) for i in range(11)]
    # A carved crest on the roof.
    crest = [(-2.7, 3.9), (-2.7, 4.1), (-1.9, 4.2), (-1.3, 4.75), (-.6, 4.6), (0, 5.2), (.6, 4.6), (1.3, 4.75), (1.9, 4.2), (2.7, 4.1), (2.7, 3.9)]
    for y, flip in ((-1.22, False), (-1.10, True)):
        face = mesh_object("crest", [(x, y, z) for x, z in crest], [tuple(range(len(crest)))], "Gold", [(x * .3, z * .3) for x, z in crest], False)
        if (face.data.polygons[0].normal.y > 0) != flip:
            face.data.flip_normals()
        parts.append(face)
    parts += [ball(.2, "PaintTrim", (x, -1.25, 4.25), scale=(1, .5, 1), segments=10, rings=7) for x in (-1.3, 0, 1.3)]
    for x in (-1.8, 1.8):
        for y in (-1.3, 1.3):
            rim = turned([(.62, .08), (.74, .08), (.74, -.08), (.62, -.08), (.62, .08)], "PaintTrim", 24)
            spokes = [box((1.3, .08, .07), "PaintCream", (0, 0, 0), (0, 0, 30 * k), round_edges=0) for k in range(6)]
            hub = turned([(0, .14), (.15, .12), (.17, 0), (.15, -.12), (0, -.14)], "Gold", 12)
            parts += [place(p, (x, y, .72), (90, 0, 0)) for p in [rim, hub] + spokes]
    parts.append(tube([(2.7, 0, 1.1), (4.4, 0, .5)], .07, "DarkMetal", 8))
    bake_occlusion([join("Wagon", parts)], 1.0, .35)


def star_cannon():
    """The cannon of the human cannonball, 6 m long, on two wheels. It points to +Z of the engine and up."""
    barrel = turned([(0, -1.45), (.45, -1.4), (.62, -1.15), (.72, -.6), (.80, .2), (.74, 1.4), (.72, 3.6), (.90, 3.8), (.92, 4.05), (.80, 4.15), (.62, 4.1), (.60, 1.6)], "PaintBlue", 28, 3)
    bands = [turned([(r - .1, z + .16), (r + .05, z + .1), (r + .05, z - .1), (r - .1, z - .16)], "Gold", 28) for z, r in ((-1.1, .66), (.3, .81), (2.0, .74), (3.7, .86))]
    stars = [place(star(.34, .07, "PaintTrim"), (.76 * math.cos(a), .76 * math.sin(a), z), (90, 0, math.degrees(a) + 90))
             for z in (1.1, 2.85) for a in (2 * math.pi * (i + z) / 5 for i in range(5))]
    parts = [place(p, (0, .2, 1.75), (52, 0, 0)) for p in [barrel] + bands + stars]
    for s in (-1, 1):
        parts.append(box((.18, 3.4, .5), "Lacquer", (s * .95, .5, 1.0), (-14, 0, 0), round_edges=.05))
        rim = turned([(1.05, .1), (1.25, .1), (1.25, -.1), (1.05, -.1), (1.05, .1)], "Lacquer", 28)
        spokes = [box((2.2, .11, .09), "PaintTrim", (0, 0, 0), (0, 0, 30 * k), round_edges=0) for k in range(6)]
        hub = turned([(0, .2), (.2, .16), (.24, 0), (.2, -.16), (0, -.2)], "Gold", 14)
        parts += [place(p, (s * 1.22, 0, 1.25), (0, 90, 0)) for p in [rim, hub] + spokes]
    bake_occlusion([join("Cannon", parts)], .8, .4)


MODELS = {
    "Scenery/GrandStand": grand_stand,
    "Scenery/TentMast": tent_mast,
    "Scenery/FireHoop": fire_hoop,
    "Scenery/Trampoline": trampoline,
    "Scenery/CircusBall": circus_ball,
    "Scenery/Podium": podium,
    "Scenery/Balloons": balloons,
    "Scenery/CircusWagon": circus_wagon,
    "Scenery/StarCannon": star_cannon,
    "Scenery/Pagoda": pagoda,
    "Scenery/MonasteryHall": monastery_hall,
    "Scenery/PaintedGate": painted_gate,
    "Scenery/BellTower": bell_tower,
    "Scenery/StoneLantern": stone_lantern,
    "Scenery/MonasteryWall": monastery_wall,
    "Scenery/BlossomTree": blossom_tree,
    "Scenery/KarstTower": karst_tower,
    "Scenery/CloudFloor": cloud_floor,
    "Scenery/SkyLantern": sky_lantern,
    "Scenery/StreamerPole": streamer_pole,
    "Scenery/MossRock": lambda: rock("KarstStone"),
    "Scenery/BasaltColumns": basalt_columns,
    "Scenery/BurntTree": burnt_tree,
    "Scenery/CinderRock": cinder_rock,
    "Scenery/Vent": vent,
    "Scenery/Bomb": bomb,
    "Scenery/StoneMonkey": stone_monkey,
    "Scenery/PineTall": lambda: fir(11.5, 2.9, 13, 3),
    "Scenery/PineSmall": lambda: fir(4.6, 1.7, 8, 8),
    "Scenery/SnowRock": snow_rock,
    "Scenery/IceSpikes": ice_spikes,
    "Scenery/Cabin": cabin,
    "Scenery/SnowMonkey": snow_monkey,
    "Scenery/Snowball": snowball,
    "Scenery/Carousel": carousel,
    "Scenery/TentRed": lambda: tent("StripesRed"),
    "Scenery/TentBlue": lambda: tent("StripesBlue"),
    "Scenery/Booth": booth,
    "Scenery/LightPole": light_pole,
    "Scenery/ClockTower": clock_tower,
    "Scenery/FerrisWheel": ferris_wheel,
    "Scenery/Pendulum": pendulum,
    "Scenery/PendulumFrame": pendulum_frame,
    "Scenery/GiantTree": giant_tree,
    "Scenery/VillageTree": village_tree,
    "Scenery/HollowTree": hollow_tree,
    "Scenery/Gong": gong,
    "Scenery/LampPost": lamp_post,
    "Scenery/SignalLamp": signal_lamp,
    "Scenery/FloorDrum": floor_drum,
    "Scenery/Pyramid": pyramid,
    "Scenery/Brazier": brazier,
    "Scenery/TempleWall": wall_block,
    "Karts/Kart": kart,
    "Scenery/Palm": palm,
    "Scenery/Bush": bush,
    "Scenery/Rock": rock,
    "Scenery/Tree": tree,
    "Scenery/Arch": arch,
    "Scenery/Column": column,
    "Scenery/Sign": sign,
    "Items/BananaPeel": peel,
    "Items/Coconut": coconut,
    "Items/Parrot": parrot,
    "Items/Chili": chili,
    "Items/Drum": drum,
    "Items/Rhino": rhino,
    "Items/Mango": mango,
    "Items/Trophy": trophy,
    "Items/Parcel": parcel,
    "Items/EchoMask": echo_mask,
    "Items/Gum": gum,
    "Items/GumStick": gum_icon,
    "Items/QuickFix": quick_fix,
    "Items/Lantern": lantern,
    "Items/Ring": ring,
    "Items/ItemBox": item_box,
    "Items/LeafShield": shield,
}

if __name__ == "__main__":
    out = os.path.abspath(sys.argv[1])
    for model in sys.argv[2:] or MODELS:
        reset()
        os.makedirs(os.path.join(out, os.path.dirname(model)), exist_ok=True)
        MODELS[model]()
        export(out, model)
