"""Run with blender -b -P tools/floppy-model/build.py to rebuild the metal parts of the 90 mm diskette."""
import bpy
from pathlib import Path

# Millimetres. The front faces +Z and the shutter slides across the upper edge.
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)


def block(name, center, size):
    bpy.ops.mesh.primitive_cube_add(size=1, location=center)
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    return obj


def cut(obj, tool):
    mod = obj.modifiers.new("Opening", "BOOLEAN")
    mod.operation = "DIFFERENCE"
    mod.object = tool
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.modifier_apply(modifier=mod.name)
    bpy.data.objects.remove(tool, do_unlink=True)


def bevel(obj, width):
    mod = obj.modifiers.new("Folded edge", "BEVEL")
    mod.width = width
    mod.segments = 2
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.modifier_apply(modifier=mod.name)


for side in (-1, 1):
    plate = block("Shutter", (1.5, 31.7, side * 1.85), (48, 30, 0.38))
    cut(plate, block("Head window", (13.3, 31.0, side * 1.85), (10.8, 24.5, 2.0)))
    bevel(plate, 0.15)
block("Fold", (1.5, 46.6, 0), (48, 0.38, 3.9))
bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=12.1, depth=0.46, location=(0, -1.2, -1.85))
hub = bpy.context.object
hub.name = "Drive hub"
cut(hub, block("Spindle hole", (0, -1.2, -1.85), (4.2, 4.2, 2)))
cut(hub, block("Drive pin", (6.5, 3.2, -1.85), (4.2, 2.6, 2)))
bevel(hub, 0.14)
path = Path(__file__).resolve().parents[2] / "app/src/main/resources/models/floppy-hardware.stl"
path.parent.mkdir(parents=True, exist_ok=True)
bpy.ops.wm.stl_export(filepath=str(path), forward_axis='Y', up_axis='Z')
