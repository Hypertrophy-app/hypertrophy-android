"""Generate deterministic, dependency-free exercise form GLB assets.

The models are intentionally low-poly articulated mannequins. They are authored
with the Python standard library, committed to the repository, and rendered
locally by SceneView. No external asset, paid service, or network call is used.
"""

from __future__ import annotations

import json
import math
import struct
from pathlib import Path
from typing import Dict, Iterable, List, Sequence, Tuple

Vec3 = Tuple[float, float, float]
Quat = Tuple[float, float, float, float]
Euler = Tuple[float, float, float]

OUTPUT_DIR = Path(__file__).resolve().parents[1] / "android" / "feature" / "workout" / "src" / "main" / "assets" / "models"

TIMES = [0.0, 0.6, 1.2, 1.8, 2.4]


def radians(degrees: float) -> float:
    return degrees * math.pi / 180.0


def normalize(values: Sequence[float]) -> Tuple[float, ...]:
    length = math.sqrt(sum(value * value for value in values)) or 1.0
    return tuple(value / length for value in values)  # type: ignore[return-value]


def multiply_quaternions(a: Quat, b: Quat) -> Quat:
    x = a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1]
    y = a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0]
    z = a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3]
    w = a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
    return normalize((x, y, z, w))  # type: ignore[return-value]


def quaternion_from_euler(degrees: Euler) -> Quat:
    rx, ry, rz = (radians(value) * 0.5 for value in degrees)
    sx, cx = math.sin(rx), math.cos(rx)
    sy, cy = math.sin(ry), math.cos(ry)
    sz, cz = math.sin(rz), math.cos(rz)
    qx: Quat = (sx, 0.0, 0.0, cx)
    qy: Quat = (0.0, sy, 0.0, cy)
    qz: Quat = (0.0, 0.0, sz, cz)
    return multiply_quaternions(qx, multiply_quaternions(qy, qz))


class BufferBuilder:
    def __init__(self) -> None:
        self.blob = bytearray()
        self.buffer_views: List[dict] = []
        self.accessors: List[dict] = []

    def _add_view(self, data: bytes, target: int | None = None) -> int:
        while len(self.blob) % 4:
            self.blob.append(0)
        offset = len(self.blob)
        view: dict = {"buffer": 0, "byteOffset": offset, "byteLength": len(data)}
        if target is not None:
            view["target"] = target
        self.buffer_views.append(view)
        self.blob.extend(data)
        while len(self.blob) % 4:
            self.blob.append(0)
        return len(self.buffer_views) - 1

    def add_accessor(
        self,
        values: Iterable[float],
        component_type: int,
        accessor_type: str,
        count: int,
        target: int | None = None,
        bounds: bool = False,
    ) -> int:
        fmt = "f" if component_type == 5126 else "H"
        data = struct.pack("<" + fmt * len(values), *values)
        accessor: dict = {
            "bufferView": self._add_view(data, target),
            "componentType": component_type,
            "count": count,
            "type": accessor_type,
        }
        if bounds:
            components = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[accessor_type]
            points = [tuple(values[i : i + components]) for i in range(0, len(values), components)]
            accessor["min"] = [min(point[i] for point in points) for i in range(components)]
            accessor["max"] = [max(point[i] for point in points) for i in range(components)]
        self.accessors.append(accessor)
        return len(self.accessors) - 1

    def add_positions(self, positions: Sequence[Vec3]) -> int:
        flat = [component for position in positions for component in position]
        return self.add_accessor(flat, 5126, "VEC3", len(positions), 34962, bounds=True)

    def add_normals(self, normals: Sequence[Vec3]) -> int:
        flat = [component for normal in normals for component in normal]
        return self.add_accessor(flat, 5126, "VEC3", len(normals), 34962)

    def add_indices(self, indices: Sequence[int]) -> int:
        return self.add_accessor(indices, 5123, "SCALAR", len(indices), 34963)

    def add_float_values(self, values: Sequence[float]) -> int:
        return self.add_accessor(values, 5126, "SCALAR", len(values), bounds=True)

    def add_quaternions(self, values: Sequence[Quat]) -> int:
        flat = [component for value in values for component in value]
        return self.add_accessor(flat, 5126, "VEC4", len(values))

    def add_translations(self, values: Sequence[Vec3]) -> int:
        flat = [component for value in values for component in value]
        return self.add_accessor(flat, 5126, "VEC3", len(values))


class MeshBuilder:
    def __init__(self, buffer: BufferBuilder) -> None:
        self.buffer = buffer
        self.meshes: List[dict] = []

    def _add_mesh(self, name: str, positions: List[Vec3], normals: List[Vec3], indices: List[int], material: int) -> int:
        primitive = {
            "attributes": {
                "POSITION": self.buffer.add_positions(positions),
                "NORMAL": self.buffer.add_normals(normals),
            },
            "indices": self.buffer.add_indices(indices),
            "material": material,
        }
        self.meshes.append({"name": name, "primitives": [primitive]})
        return len(self.meshes) - 1

    def cylinder(
        self,
        name: str,
        length: float,
        radius: float,
        material: int,
        up: bool = False,
        radius_top: float | None = None,
        radius_bottom: float | None = None,
        segments: int = 12,
    ) -> int:
        top_radius = radius if radius_top is None else radius_top
        bottom_radius = radius if radius_bottom is None else radius_bottom
        direction = 1.0 if up else -1.0
        positions: List[Vec3] = []
        normals: List[Vec3] = []
        indices: List[int] = []

        for index in range(segments):
            angle_a = 2.0 * math.pi * index / segments
            angle_b = 2.0 * math.pi * (index + 1) / segments
            slope = (top_radius - bottom_radius) / length
            normal_a = normalize((math.cos(angle_a), slope, math.sin(angle_a)))
            normal_b = normalize((math.cos(angle_b), slope, math.sin(angle_b)))
            base = len(positions)
            positions.extend(
                [
                    (top_radius * math.cos(angle_a), 0.0, top_radius * math.sin(angle_a)),
                    (bottom_radius * math.cos(angle_a), direction * length, bottom_radius * math.sin(angle_a)),
                    (top_radius * math.cos(angle_b), 0.0, top_radius * math.sin(angle_b)),
                    (bottom_radius * math.cos(angle_b), direction * length, bottom_radius * math.sin(angle_b)),
                ]
            )
            normals.extend([normal_a, normal_a, normal_b, normal_b])
            indices.extend([base, base + 1, base + 3, base, base + 3, base + 2])

        for y, cap_radius, normal, reverse in (
            (0.0, top_radius, (0.0, direction, 0.0), False),
            (direction * length, bottom_radius, (0.0, -direction, 0.0), True),
        ):
            center = len(positions)
            positions.append((0.0, y, 0.0))
            normals.append(normal)
            ring_start = len(positions)
            for index in range(segments):
                angle = 2.0 * math.pi * index / segments
                positions.append((cap_radius * math.cos(angle), y, cap_radius * math.sin(angle)))
                normals.append(normal)
            for index in range(segments):
                current = ring_start + index
                following = ring_start + (index + 1) % segments
                if reverse:
                    indices.extend([center, following, current])
                else:
                    indices.extend([center, current, following])

        return self._add_mesh(name, positions, normals, indices, material)

    def sphere(self, name: str, radius: float, material: int, rings: int = 8, segments: int = 12) -> int:
        positions: List[Vec3] = []
        normals: List[Vec3] = []
        indices: List[int] = []
        for ring in range(rings + 1):
            phi = math.pi * ring / rings
            y = math.cos(phi) * radius
            ring_radius = math.sin(phi) * radius
            for segment in range(segments + 1):
                theta = 2.0 * math.pi * segment / segments
                point = (ring_radius * math.cos(theta), y, ring_radius * math.sin(theta))
                positions.append(point)
                normals.append(normalize(point))
        for ring in range(rings):
            for segment in range(segments):
                a = ring * (segments + 1) + segment
                b = a + segments + 1
                indices.extend([a, b, a + 1, b, b + 1, a + 1])
        return self._add_mesh(name, positions, normals, indices, material)

    def box(self, name: str, size: Vec3, material: int) -> int:
        sx, sy, sz = (value * 0.5 for value in size)
        corners: List[Vec3] = [
            (-sx, -sy, -sz),
            (sx, -sy, -sz),
            (sx, sy, -sz),
            (-sx, sy, -sz),
            (-sx, -sy, sz),
            (sx, -sy, sz),
            (sx, sy, sz),
            (-sx, sy, sz),
        ]
        faces = [
            ([0, 1, 2, 3], (0.0, 0.0, -1.0)),
            ([5, 4, 7, 6], (0.0, 0.0, 1.0)),
            ([4, 0, 3, 7], (-1.0, 0.0, 0.0)),
            ([1, 5, 6, 2], (1.0, 0.0, 0.0)),
            ([3, 2, 6, 7], (0.0, 1.0, 0.0)),
            ([4, 5, 1, 0], (0.0, -1.0, 0.0)),
        ]
        positions: List[Vec3] = []
        normals: List[Vec3] = []
        indices: List[int] = []
        for face, normal in faces:
            base = len(positions)
            positions.extend(corners[index] for index in face)
            normals.extend([normal] * 4)
            indices.extend([base, base + 1, base + 2, base, base + 2, base + 3])
        return self._add_mesh(name, positions, normals, indices, material)


def materials(highlight: bool, target_parts: set[str]) -> Tuple[List[dict], Dict[str, int]]:
    def material(name: str, color: Vec3, emissive: Vec3 = (0.0, 0.0, 0.0)) -> int:
        index = len(result)
        result.append(
            {
                "name": name,
                "doubleSided": True,
                "pbrMetallicRoughness": {
                    "baseColorFactor": [*color, 1.0],
                    "metallicFactor": 0.0,
                    "roughnessFactor": 0.72,
                },
                "emissiveFactor": list(emissive),
            }
        )
        return index

    result: List[dict] = []
    indices = {
        "body": material("Phoenix Ash", (0.74, 0.75, 0.80)),
        "accent": material("Phoenix Ember", (1.0, 0.42, 0.10), (0.23, 0.06, 0.01)),
        "equipment": material("Phoenix Iron", (0.13, 0.14, 0.17)),
        "floor": material("Phoenix Stage", (0.18, 0.18, 0.22)),
    }
    if highlight:
        indices["target"] = material("Phoenix Crimson Target", (0.85, 0.12, 0.21), (0.36, 0.02, 0.06))
    else:
        indices["target"] = indices["body"]
    for part in ("torso", "upper_arm", "forearm", "upper_leg"):
        indices[part] = indices["target"] if part in target_parts else indices["body"]
    return result, indices


def pose(profile: str, index: int) -> Dict[str, Euler]:
    zero: Euler = (0.0, 0.0, 0.0)
    base = {
        "root": zero,
        "pelvis": zero,
        "torso": zero,
        "upper_arm_L": zero,
        "upper_arm_R": zero,
        "forearm_L": zero,
        "forearm_R": zero,
        "upper_leg_L": zero,
        "upper_leg_R": zero,
        "shin_L": zero,
        "shin_R": zero,
    }

    def set_symmetric(key: str, value: Euler) -> None:
        base[key + "_L"] = value
        base[key + "_R"] = value

    if profile == "squat":
        base["root"] = (0.0, 0.0, 0.0)
        base["torso"] = ([0.0, -15.0, -25.0, -15.0, 0.0][index], 0.0, 0.0)
        set_symmetric("upper_arm", ([0.0, -70.0, -85.0, -70.0, 0.0][index], 0.0, 0.0))
        set_symmetric("forearm", ([0.0, 10.0, 10.0, 10.0, 0.0][index], 0.0, 0.0))
        set_symmetric("upper_leg", ([0.0, -45.0, -85.0, -45.0, 0.0][index], 0.0, 0.0))
        set_symmetric("shin", ([0.0, 75.0, 130.0, 75.0, 0.0][index], 0.0, 0.0))
    elif profile == "hinge":
        base["pelvis"] = ([0.0, -10.0, -15.0, -10.0, 0.0][index], 0.0, 0.0)
        base["torso"] = ([0.0, -55.0, -75.0, -55.0, 0.0][index], 0.0, 0.0)
        set_symmetric("upper_arm", ([0.0, -5.0, -5.0, -5.0, 0.0][index], 0.0, 0.0))
        set_symmetric("upper_leg", ([0.0, -25.0, -40.0, -25.0, 0.0][index], 0.0, 0.0))
        set_symmetric("shin", ([0.0, 40.0, 60.0, 40.0, 0.0][index], 0.0, 0.0))
    elif profile == "horizontal_push":
        base["root"] = (78.0, 0.0, 0.0)
        set_symmetric("upper_arm", (-75.0, 0.0, 0.0))
        set_symmetric("forearm", ([0.0, 45.0, 0.0, 45.0, 0.0][index], 0.0, 0.0))
        set_symmetric("upper_leg", (-5.0, 0.0, 0.0))
        set_symmetric("shin", (5.0, 0.0, 0.0))
    elif profile == "vertical_push":
        base["torso"] = ([0.0, -5.0, -5.0, -5.0, 0.0][index], 0.0, 0.0)
        set_symmetric("upper_arm", ([-90.0, -130.0, -165.0, -130.0, -90.0][index], 0.0, 0.0))
        set_symmetric("forearm", ([-85.0, -120.0, -10.0, -120.0, -85.0][index], 0.0, 0.0))
    elif profile == "pull":
        base["torso"] = ([0.0, -5.0, -10.0, -5.0, 0.0][index], 0.0, 0.0)
        set_symmetric("upper_arm", ([-165.0, -150.0, -120.0, -150.0, -165.0][index], 0.0, 0.0))
        set_symmetric("forearm", ([-10.0, -40.0, -90.0, -40.0, -10.0][index], 0.0, 0.0))
        set_symmetric("upper_leg", ([0.0, -10.0, -15.0, -10.0, 0.0][index], 0.0, 0.0))
        set_symmetric("shin", ([0.0, 15.0, 20.0, 15.0, 0.0][index], 0.0, 0.0))
    elif profile == "isolation":
        set_symmetric("upper_arm", (-10.0, 0.0, 0.0))
        set_symmetric("forearm", ([0.0, -60.0, -130.0, -60.0, 0.0][index], 0.0, 0.0))
    return base


def root_height(profile: str, index: int) -> float:
    if profile == "squat":
        return [0.95, 0.82, 0.68, 0.82, 0.95][index]
    if profile == "hinge":
        return [0.92, 0.86, 0.80, 0.86, 0.92][index]
    if profile == "horizontal_push":
        return [0.42, 0.32, 0.42, 0.32, 0.42][index]
    if profile == "pull":
        return [1.00, 1.08, 1.14, 1.08, 1.00][index]
    return 0.95


def target_parts_for(profile: str) -> set[str]:
    return {
        "squat": {"upper_leg"},
        "hinge": {"upper_leg", "torso"},
        "horizontal_push": {"torso", "upper_arm"},
        "vertical_push": {"upper_arm", "forearm"},
        "pull": {"torso", "forearm"},
        "isolation": {"forearm", "upper_arm"},
    }[profile]


def build_glb(profile: str, highlight: bool) -> bytes:
    target_parts = target_parts_for(profile)
    palette, mat = materials(highlight, target_parts)
    buffer = BufferBuilder()
    meshes = MeshBuilder(buffer)

    mesh_indices = {
        "floor": meshes.box("stage", (1.4, 0.03, 1.4), mat["floor"]),
        "torso": meshes.cylinder("torso", 0.46, 0.15, mat.get("torso", mat["body"]), up=True, radius_top=0.20, radius_bottom=0.13),
        "head": meshes.sphere("head", 0.12, mat["accent"]),
        "upper_arm": meshes.cylinder("upper_arm", 0.30, 0.055, mat["upper_arm"], radius_top=0.07, radius_bottom=0.05),
        "forearm": meshes.cylinder("forearm", 0.28, 0.045, mat["forearm"], radius_top=0.055, radius_bottom=0.04),
        "hand": meshes.sphere("hand", 0.055, mat["body"]),
        "upper_leg": meshes.cylinder("upper_leg", 0.42, 0.085, mat["upper_leg"], radius_top=0.11, radius_bottom=0.075),
        "shin": meshes.cylinder("shin", 0.40, 0.065, mat["body"], radius_top=0.08, radius_bottom=0.05),
        "foot": meshes.box("foot", (0.12, 0.07, 0.26), mat["equipment"]),
        "bar": meshes.cylinder("bar", 1.20, 0.018, mat["equipment"]),
    }

    nodes: List[dict] = []

    def add_node(name: str, mesh: int | None = None, translation: Vec3 = (0.0, 0.0, 0.0), rotation: Quat = (0.0, 0.0, 0.0, 1.0)) -> int:
        node: dict = {"name": name, "translation": list(translation), "rotation": list(rotation)}
        if mesh is not None:
            node["mesh"] = mesh
        nodes.append(node)
        return len(nodes) - 1

    stage = add_node("stage")
    floor = add_node("floor", mesh_indices["floor"])
    nodes[stage].setdefault("children", []).append(floor)
    if profile in {"pull", "vertical_push"}:
        bar = add_node("bar", mesh_indices["bar"], (0.0, 2.02, 0.0), quaternion_from_euler((0.0, 0.0, 90.0)))
        nodes[stage]["children"].append(bar)

    root = add_node("root", translation=(0.0, root_height(profile, 0), 0.0))
    pelvis = add_node("pelvis")
    nodes[root]["children"] = [pelvis]

    torso = add_node("torso", mesh_indices["torso"])
    nodes[pelvis]["children"] = [torso]
    head = add_node("head", mesh_indices["head"], (0.0, 0.56, 0.0))
    nodes[torso]["children"] = [head]

    for side, x in (("L", -0.22), ("R", 0.22)):
        upper_arm = add_node("upper_arm_" + side, mesh_indices["upper_arm"], (x, 0.42, 0.0))
        forearm = add_node("forearm_" + side, mesh_indices["forearm"], (0.0, -0.30, 0.0))
        hand = add_node("hand_" + side, mesh_indices["hand"], (0.0, -0.28, 0.0))
        nodes[torso]["children"].append(upper_arm)
        nodes[upper_arm]["children"] = [forearm]
        nodes[forearm]["children"] = [hand]

    for side, x in (("L", -0.12), ("R", 0.12)):
        upper_leg = add_node("upper_leg_" + side, mesh_indices["upper_leg"], (x, 0.0, 0.0))
        shin = add_node("shin_" + side, mesh_indices["shin"], (0.0, -0.42, 0.0))
        foot = add_node("foot_" + side, mesh_indices["foot"], (0.0, -0.40, 0.04))
        nodes[pelvis]["children"].append(upper_leg)
        nodes[upper_leg]["children"] = [shin]
        nodes[shin]["children"] = [foot]

    node_index = {node["name"]: index for index, node in enumerate(nodes)}
    input_accessor = buffer.add_float_values(TIMES)
    samplers: List[dict] = []
    channels: List[dict] = []

    animated_nodes = [
        "root",
        "pelvis",
        "torso",
        "upper_arm_L",
        "upper_arm_R",
        "forearm_L",
        "forearm_R",
        "upper_leg_L",
        "upper_leg_R",
        "shin_L",
        "shin_R",
    ]

    root_translations = [(0.0, root_height(profile, index), 0.0) for index in range(len(TIMES))]
    translation_output = buffer.add_translations(root_translations)
    sampler = len(samplers)
    samplers.append({"input": input_accessor, "output": translation_output, "interpolation": "LINEAR"})
    channels.append({"sampler": sampler, "target": {"node": node_index["root"], "path": "translation"}})

    for name in animated_nodes:
        rotations = [quaternion_from_euler(pose(profile, index)[name]) for index in range(len(TIMES))]
        output = buffer.add_quaternions(rotations)
        sampler = len(samplers)
        samplers.append({"input": input_accessor, "output": output, "interpolation": "LINEAR"})
        channels.append({"sampler": sampler, "target": {"node": node_index[name], "path": "rotation"}})

    gltf = {
        "asset": {"version": "2.0", "generator": "Hypertrophy local form model generator"},
        "scene": 0,
        "scenes": [{"name": "FormScene", "nodes": [stage, root]}],
        "nodes": nodes,
        "meshes": meshes.meshes,
        "materials": palette,
        "animations": [{"name": "FormCycle", "samplers": samplers, "channels": channels}],
        "buffers": [{"byteLength": len(buffer.blob)}],
        "bufferViews": buffer.buffer_views,
        "accessors": buffer.accessors,
    }

    json_chunk = json.dumps(gltf, separators=(",", ":"), ensure_ascii=True).encode("utf-8")
    json_chunk += b" " * ((4 - len(json_chunk) % 4) % 4)
    binary_chunk = bytes(buffer.blob)
    binary_chunk += b"\x00" * ((4 - len(binary_chunk) % 4) % 4)
    total_length = 12 + 8 + len(json_chunk) + 8 + len(binary_chunk)
    header = struct.pack("<III", 0x46546C67, 2, total_length)
    json_header = struct.pack("<II", len(json_chunk), 0x4E4F534A)
    binary_header = struct.pack("<II", len(binary_chunk), 0x004E4942)
    return header + json_header + json_chunk + binary_header + binary_chunk


def main() -> None:
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    profiles = ["squat", "hinge", "horizontal_push", "vertical_push", "pull", "isolation"]
    for profile in profiles:
        for suffix, highlight in (("", False), ("_target", True)):
            path = OUTPUT_DIR / f"exercise_{profile}{suffix}.glb"
            path.write_bytes(build_glb(profile, highlight))
            print(f"wrote {path.relative_to(OUTPUT_DIR.parents[4])} ({path.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
