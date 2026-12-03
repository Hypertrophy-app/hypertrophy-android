"""OBSOLETE: the 3D exercise form viewer was removed on 2026-12-03.

Nothing in the app consumes these assets any more. `ExerciseFormViewer`, the SceneView dependency,
and `android/feature/workout/src/main/assets/models/` are gone. The script is kept only as a record
of how the deleted assets were generated; do not wire it back into the build.

Generate deterministic, dependency-free exercise form GLB assets.

Every catalog exercise gets its own articulated mannequin: the joint trajectory, root framing,
equipment props and highlighted muscle roles are authored from the catalog profile, primary
muscle, equipment and cues. The six generic kinematic-profile models are kept as fallbacks for
unknown or cached cases. Everything stays local and uses only the Python standard library.
"""

from __future__ import annotations

import json
import math
import struct
from dataclasses import dataclass
from pathlib import Path
from typing import Dict, Iterable, List, Sequence, Tuple

Vec3 = Tuple[float, float, float]
Quat = Tuple[float, float, float, float]
Euler = Tuple[float, float, float]
Weights = Tuple[float, float, float, float, float]
Motion = Tuple[Euler, Euler, Weights]

REPO_ROOT = Path(__file__).resolve().parents[1]
OUTPUT_DIR = REPO_ROOT / "android" / "feature" / "workout" / "src" / "main" / "assets" / "models"

# Joint angles are authored at five poses, then sampled densely so root grounding holds between
# the authored keyframes as well as at them.
AUTHORED_TIMES: Weights = (0.0, 0.6, 1.2, 1.8, 2.4)
TIMES: Tuple[float, ...] = tuple(index * 0.15 for index in range(17))
BELL: Weights = (0.0, 0.5, 1.0, 0.5, 0.0)
REVERSE: Weights = (1.0, 0.5, 0.0, 0.5, 1.0)
DOUBLE: Weights = (0.0, 1.0, 0.0, 1.0, 0.0)
PROFILES = ("squat", "hinge", "horizontal_push", "vertical_push", "pull", "isolation")
IDENTITY: Quat = (0.0, 0.0, 0.0, 1.0)

JOINT_NAMES = (
    "pelvis",
    "torso",
    "upper_arm_L",
    "upper_arm_R",
    "forearm_L",
    "forearm_R",
    "hand_L",
    "hand_R",
    "upper_leg_L",
    "upper_leg_R",
    "shin_L",
    "shin_R",
    "foot_L",
    "foot_R",
)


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
        return self.add_accessor(flat, 5126, "VEC3", len(values), bounds=True)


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
    for part in ("torso", "pelvis", "upper_arm", "forearm", "upper_leg", "shin", "hand", "foot"):
        indices[part] = indices["target"] if part in target_parts else indices["body"]
    return result, indices


def sample_weights(weights: Weights) -> Tuple[float, ...]:
    """Interpolate authored weights across the denser animation timeline."""
    result: List[float] = []
    for time in TIMES:
        for index in range(len(AUTHORED_TIMES) - 1):
            if time <= AUTHORED_TIMES[index + 1]:
                span = AUTHORED_TIMES[index + 1] - AUTHORED_TIMES[index]
                fraction = (time - AUTHORED_TIMES[index]) / span
                result.append(
                    weights[index] * (1.0 - fraction) + weights[index + 1] * fraction
                )
                break
        else:
            result.append(weights[-1])
    return tuple(result)


def motion(rest: Euler, delta: Euler, weights: Weights = BELL) -> Motion:
    return (rest, delta, weights)


def sym(joint: str, rest: Euler, delta: Euler, weights: Weights = BELL) -> Dict[str, Motion]:
    return {
        joint + "_L": motion(rest, delta, weights),
        joint + "_R": motion(rest, delta, weights),
    }


# Generic profile trajectories are retained for the six fallback assets.
# Sign conventions: a positive X rotation leans the torso forward, while a negative X rotation
# swings a hanging arm or leg forward. The grounding pass below turns these joint angles into a
# floor-contact root height, so every pose stays planted.
PROFILE_MOTION: Dict[str, Dict[str, Motion]] = {
    "squat": {
        "torso": motion((0, 0, 0), (25, 0, 0)),
        **sym("upper_arm", (0, 0, 0), (-85, 0, 0)),
        **sym("forearm", (0, 0, 0), (10, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-85, 0, 0)),
        **sym("shin", (0, 0, 0), (130, 0, 0)),
    },
    "hinge": {
        "torso": motion((0, 0, 0), (75, 0, 0)),
        **sym("upper_arm", (0, 0, 0), (-5, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-40, 0, 0)),
        **sym("shin", (0, 0, 0), (60, 0, 0)),
    },
    "horizontal_push": {
        **sym("upper_arm", (-45, 0, 0), (-45, 0, 0)),
        **sym("forearm", (-90, 0, 0), (90, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (0, 0, 0), DOUBLE),
        **sym("shin", (85, 0, 0), (0, 0, 0), DOUBLE),
    },
    "vertical_push": {
        "torso": motion((0, 0, 0), (5, 0, 0)),
        **sym("upper_arm", (-90, 0, 0), (-80, 0, 0)),
        **sym("forearm", (-90, 0, 0), (85, 0, 0)),
    },
    "pull": {
        "torso": motion((0, 0, 0), (10, 0, 0)),
        **sym("upper_arm", (-165, 0, 0), (45, 0, 0)),
        **sym("forearm", (0, 0, 0), (-80, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-15, 0, 0)),
        **sym("shin", (0, 0, 0), (20, 0, 0)),
    },
    "isolation": {
        **sym("upper_arm", (-8, 0, 0), (0, 0, 0)),
        **sym("forearm", (0, 0, 0), (-130, 0, 0)),
    },
}

# Per-exercise overrides derived from the catalog cues. Each entry changes joint angles,
# symmetry, or timing so the animation matches the named movement rather than its profile.
STYLE_MOTION: Dict[str, Dict[str, Motion]] = {
    "back_squat": {
        "torso": motion((0, 0, 0), (20, 0, 0)),
        **sym("upper_arm", (115, 0, 0), (0, 0, 0)),
        **sym("forearm", (-105, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-88, 0, 0)),
        **sym("shin", (0, 0, 0), (132, 0, 0)),
    },
    "front_squat": {
        "torso": motion((0, 0, 0), (6, 0, 0)),
        **sym("upper_arm", (-25, 0, 0), (0, 0, 0)),
        **sym("forearm", (-135, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-92, 0, 0)),
        **sym("shin", (0, 0, 0), (138, 0, 0)),
    },
    "goblet_squat": {
        "torso": motion((0, 0, 0), (14, 0, 0)),
        **sym("upper_arm", (-30, 0, 0), (0, 0, 0)),
        **sym("forearm", (-100, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-86, 0, 0)),
        **sym("shin", (0, 0, 0), (128, 0, 0)),
    },
    "leg_press": {
        **sym("upper_arm", (-40, 0, 0), (0, 0, 0)),
        **sym("forearm", (-20, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (-70, 0, 0), (58, 0, 0)),
        **sym("shin", (92, 0, 0), (-72, 0, 0)),
    },
    "bulgarian_split_squat": {
        "torso": motion((0, 0, 0), (12, 0, 0)),
        **sym("upper_arm", (-10, 0, 0), (0, 0, 0)),
        # Rear leg (L) folds behind onto the bench; front leg (R) tracks over the foot.
        "upper_leg_L": motion((31, 0, 0), (0, 0, 0)),
        "shin_L": motion((68, 0, 0), (37, 0, 0)),
        "foot_L": motion((-60, 0, 0), (0, 0, 0)),
        "upper_leg_R": motion((-5, 0, 0), (-64, 0, 0)),
        "shin_R": motion((5, 0, 0), (64, 0, 0)),
    },
    "deadlift": {
        "torso": motion((52, 0, 0), (-52, 0, 0), REVERSE),
        **sym("upper_arm", (0, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (-76, 0, 0), (76, 0, 0), REVERSE),
        **sym("shin", (110, 0, 0), (-110, 0, 0), REVERSE),
    },
    "rdl": {
        "torso": motion((0, 0, 0), (68, 0, 0)),
        **sym("upper_arm", (-4, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-18, 0, 0)),
        **sym("shin", (0, 0, 0), (26, 0, 0)),
    },
    "hip_thrust": {
        # Shoulders stay parked on the bench while the pelvis lifts; the shins remain vertical.
        "torso": motion((-68, 0, 0), (-12, 0, 0)),
        **sym("upper_leg", (-111, 0, 0), (14, 0, 0)),
        **sym("shin", (111, 0, 0), (-14, 0, 0)),
    },
    "kettlebell_swing": {
        "torso": motion((0, 0, 0), (56, 0, 0), REVERSE),
        **sym("upper_arm", (56, 0, 0), (-116, 0, 0), REVERSE),
        **sym("upper_leg", (-36, 0, 0), (36, 0, 0), REVERSE),
        **sym("shin", (56, 0, 0), (-56, 0, 0), REVERSE),
    },
    "good_morning": {
        "torso": motion((0, 0, 0), (72, 0, 0)),
        **sym("upper_arm", (110, 0, 0), (0, 0, 0)),
        **sym("forearm", (-100, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (-12, 0, 0)),
        **sym("shin", (0, 0, 0), (18, 0, 0)),
    },
    "bench_press": {
        **sym("upper_arm", (-45, 0, 0), (-45, 0, 0)),
        **sym("forearm", (-90, 0, 0), (90, 0, 0)),
        # Tuck the knees so the feet reach the floor beside the bench.
        **sym("upper_leg", (31, 0, 0), (0, 0, 0)),
        **sym("shin", (59, 0, 0), (0, 0, 0)),
    },
    "dumbbell_bench": {
        "upper_arm_L": motion((-45, 0, -10), (-45, 0, 4)),
        "upper_arm_R": motion((-45, 0, 10), (-45, 0, -4)),
        "forearm_L": motion((-90, 0, 0), (90, 0, 0)),
        "forearm_R": motion((-90, 0, 0), (92, 0, 0)),
        **sym("upper_leg", (31, 0, 0), (0, 0, 0)),
        **sym("shin", (59, 0, 0), (0, 0, 0)),
    },
    "push_up": {
        **sym("upper_arm", (-60, 0, 0), (45, 0, 0)),
        **sym("forearm", (0, 0, 0), (-90, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (0, 0, 0)),
        **sym("shin", (0, 0, 0), (0, 0, 0)),
    },
    "incline_bench": {
        **sym("upper_arm", (-50, 0, 0), (-45, 0, 0)),
        **sym("forearm", (-90, 0, 0), (85, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (0, 0, 0)),
        **sym("shin", (80, 0, 0), (0, 0, 0)),
    },
    "dips": {
        **sym("upper_arm", (-10, 0, 0), (-5, 0, 0)),
        **sym("forearm", (0, 0, 0), (80, 0, 0)),
        **sym("upper_leg", (-8, 0, 0), (12, 0, 0)),
    },
    "overhead_press": {
        "torso": motion((0, 0, 0), (4, 0, 0)),
        **sym("upper_arm", (-100, 0, 0), (-64, 0, 0)),
        **sym("forearm", (-100, 0, 0), (90, 0, 0)),
    },
    "dumbbell_shoulder_press": {
        "torso": motion((0, 0, 0), (3, 0, 0)),
        "upper_arm_L": motion((-96, 0, -8), (-68, 0, 6)),
        "upper_arm_R": motion((-96, 0, 8), (-70, 0, -6)),
        "forearm_L": motion((-105, 0, 0), (94, 0, 0)),
        "forearm_R": motion((-105, 0, 0), (96, 0, 0)),
        **sym("upper_leg", (-72, 0, 0), (0, 0, 0)),
        **sym("shin", (72, 0, 0), (0, 0, 0)),
    },
    "lateral_raise": {
        "upper_arm_L": motion((0, 0, -5), (0, 0, -75)),
        "upper_arm_R": motion((0, 0, 5), (0, 0, 75)),
        "forearm_L": motion((0, 0, 0), (0, 0, -10)),
        "forearm_R": motion((0, 0, 0), (0, 0, 10)),
    },
    "pike_push_up": {
        "torso": motion((115, 0, 0), (0, 0, 0)),
        **sym("upper_arm", (-115, 0, 0), (15, 0, 0)),
        **sym("forearm", (0, 0, 0), (-35, 0, 0)),
        **sym("upper_leg", (30, 0, 0), (0, 0, 0)),
        **sym("shin", (-30, 0, 0), (0, 0, 0)),
    },
    "handstand_push_up": {
        **sym("upper_arm", (180, 0, 0), (-30, 0, 0)),
        **sym("forearm", (0, 0, 0), (-40, 0, 0)),
    },
    "pull_up": {
        "torso": motion((0, 0, 0), (8, 0, 0)),
        **sym("upper_arm", (-165, 0, 0), (36, 0, 0)),
        **sym("forearm", (0, 0, 0), (-76, 0, 0)),
    },
    "chin_up": {
        "torso": motion((0, 0, 0), (5, 0, 0)),
        **sym("upper_arm", (-165, 0, 0), (34, 0, 0)),
        "forearm_L": motion((0, 0, -12), (-70, 0, 4)),
        "forearm_R": motion((0, 0, 12), (-72, 0, -4)),
    },
    "barbell_row": {
        "torso": motion((0, 0, 0), (10, 0, 0)),
        **sym("upper_arm", (-45, 0, 0), (30, 0, 0)),
        **sym("forearm", (0, 0, 0), (-140, 0, 0)),
    },
    "dumbbell_row": {
        "torso": motion((0, 0, 0), (6, 0, 0)),
        "upper_arm_L": motion((-25, 0, 0), (0, 0, 0)),
        "forearm_L": motion((-15, 0, 0), (0, 0, 0)),
        "upper_arm_R": motion((-100, 0, 0), (62, 0, 0)),
        "forearm_R": motion((-20, 0, 0), (-66, 0, 0)),
    },
    "lat_pulldown": {
        "torso": motion((0, 0, 0), (6, 0, 0)),
        **sym("upper_arm", (180, 0, 0), (-200, 0, 0)),
        **sym("forearm", (0, 0, 0), (-110, 0, 0)),
        **sym("upper_leg", (-72, 0, 0), (0, 0, 0)),
        **sym("shin", (72, 0, 0), (0, 0, 0)),
    },
    "bicep_curl": {
        **sym("upper_arm", (-8, 0, 0), (0, 0, 0)),
        "forearm_L": motion((-10, 0, 0), (-122, 0, 0)),
        "forearm_R": motion((-10, 0, 0), (-128, 0, 0)),
    },
    "tricep_pushdown": {
        **sym("upper_arm", (-5, 0, 0), (0, 0, 0)),
        **sym("forearm", (-80, 0, 0), (72, 0, 0)),
    },
    "face_pull": {
        "upper_arm_L": motion((-100, 0, -18), (30, 0, 8)),
        "upper_arm_R": motion((-100, 0, 18), (30, 0, -8)),
        "forearm_L": motion((0, 0, -20), (-140, 0, 26)),
        "forearm_R": motion((0, 0, 20), (-140, 0, -26)),
    },
    "plank": {
        # Forearms flat on the mat, toes planted, body in one straight line.
        **sym("upper_arm", (-80, 0, 0), (0, 0, 0)),
        **sym("forearm", (-90, 0, 0), (0, 0, 0)),
        **sym("upper_leg", (0, 0, 0), (0, 0, 0)),
        **sym("shin", (0, 0, 0), (0, 0, 0)),
        **sym("foot", (25, 0, 0), (0, 0, 0)),
    },
    "hanging_leg_raise": {
        "torso": motion((0, 0, 0), (6, 0, 0)),
        **sym("upper_arm", (-165, 0, 0), (0, 0, 0)),
        "upper_leg_L": motion((0, 0, 0), (-82, 0, 0)),
        "upper_leg_R": motion((0, 0, 0), (-86, 0, 0)),
        "shin_L": motion((0, 0, 0), (18, 0, 0)),
        "shin_R": motion((0, 0, 0), (22, 0, 0)),
    },
}

TARGET_PARTS: Dict[str, Tuple[str, ...]] = {
    "quadriceps": ("upper_leg", "shin"),
    "hamstrings": ("upper_leg", "shin"),
    "glutes": ("pelvis", "upper_leg"),
    "chest": ("torso", "upper_arm"),
    "front_delts": ("upper_arm", "torso"),
    "side_delts": ("upper_arm", "torso"),
    "rear_delts": ("upper_arm", "torso"),
    "lats": ("torso", "forearm"),
    "biceps": ("forearm", "upper_arm"),
    "triceps": ("forearm", "upper_arm"),
    "core": ("torso", "pelvis"),
}

PROFILE_TARGETS: Dict[str, Tuple[str, ...]] = {
    "squat": ("upper_leg",),
    "hinge": ("upper_leg", "torso"),
    "horizontal_push": ("torso", "upper_arm"),
    "vertical_push": ("upper_arm", "forearm"),
    "pull": ("torso", "forearm"),
    "isolation": ("forearm", "upper_arm"),
}


@dataclass(frozen=True)
class Exercise:
    exercise_id: str
    name: str
    profile: str
    primary: str
    equipment: str
    cues: Tuple[str, ...]
    style: str
    root_rotation: Euler = (0.0, 0.0, 0.0)
    contact: str = "feet"
    contact_height: float = 0.0
    props: Tuple[str, ...] = ()


# Mirrors ExerciseCatalog exactly; cues are copied so each GLB carries the execution intent.
EXERCISES: Tuple[Exercise, ...] = (
    Exercise("ex_back_squat", "Back Squat", "squat", "quadriceps", "barbell",
             ("Brace core", "Sit back and down", "Drive through heels"), "back_squat",
             props=("rack",)),
    Exercise("ex_front_squat", "Front Squat", "squat", "quadriceps", "barbell",
             ("Elbows high", "Upright torso", "Full depth"), "front_squat",
             props=("rack",)),
    Exercise("ex_goblet_squat", "Goblet Squat", "squat", "quadriceps", "dumbbell",
             ("Hold weight at chest", "Sit between hips", "Knees track toes"), "goblet_squat"),
    Exercise("ex_leg_press", "Leg Press", "squat", "quadriceps", "machine",
             ("Feet shoulder width", "Control descent", "Do not lock knees"), "leg_press",
             root_rotation=(-55.0, 0.0, 0.0), contact="seat", contact_height=0.54,
             props=("machine",)),
    Exercise("ex_bulgarian_split_squat", "Bulgarian Split Squat", "squat", "quadriceps", "dumbbell",
             ("Rear foot elevated", "Vertical shin", "Drive up"), "bulgarian_split_squat",
             props=("bench",)),
    Exercise("ex_deadlift", "Conventional Deadlift", "hinge", "hamstrings", "barbell",
             ("Hinge at hips", "Bar close to shins", "Lock out hips"), "deadlift"),
    Exercise("ex_rdl", "Romanian Deadlift", "hinge", "hamstrings", "barbell",
             ("Soft knees", "Hinge until stretch", "Return with hips"), "rdl"),
    Exercise("ex_hip_thrust", "Hip Thrust", "hinge", "glutes", "barbell",
             ("Shoulders on bench", "Drive hips up", "Squeeze glutes"), "hip_thrust",
             props=("bench",)),
    Exercise("ex_kettlebell_swing", "Kettlebell Swing", "hinge", "glutes", "kettlebell",
             ("Hike bell back", "Explosive hip snap", "Float to chest"), "kettlebell_swing"),
    Exercise("ex_good_morning", "Good Morning", "hinge", "hamstrings", "barbell",
             ("Bar on traps", "Hinge forward", "Keep back neutral"), "good_morning",
             props=("rack",)),
    Exercise("ex_bench_press", "Barbell Bench Press", "horizontal_push", "chest", "barbell",
             ("Retract scapulae", "Lower to chest", "Press up"), "bench_press",
             root_rotation=(-90.0, 0.0, 0.0), contact="back", contact_height=0.48,
             props=("bench", "rack")),
    Exercise("ex_dumbbell_bench", "Dumbbell Bench Press", "horizontal_push", "chest", "dumbbell",
             ("Neutral wrists", "Full range", "Control descent"), "dumbbell_bench",
             root_rotation=(-90.0, 0.0, 0.0), contact="back", contact_height=0.48,
             props=("bench",)),
    Exercise("ex_push_up", "Push-Up", "horizontal_push", "chest", "bodyweight",
             ("Plank position", "Elbows 45 deg", "Full lockout"), "push_up",
             root_rotation=(60.0, 0.0, 0.0), contact="front", props=("mat",)),
    Exercise("ex_incline_bench", "Incline Bench Press", "horizontal_push", "chest", "barbell",
             ("30-45 degree bench", "Lower to upper chest", "Press"), "incline_bench",
             root_rotation=(-38.0, 0.0, 0.0), contact="back", contact_height=0.65,
             props=("incline_bench",)),
    Exercise("ex_dips", "Chest Dips", "horizontal_push", "chest", "bodyweight",
             ("Lean forward", "Lower until stretch", "Press up"), "dips",
             root_rotation=(8.0, 0.0, 0.0), contact="hands", contact_height=1.02,
             props=("parallel_bars",)),
    Exercise("ex_overhead_press", "Overhead Press", "vertical_push", "front_delts", "barbell",
             ("Brace core", "Press overhead", "Lock out"), "overhead_press"),
    Exercise("ex_dumbbell_shoulder_press", "Dumbbell Shoulder Press", "vertical_push", "front_delts", "dumbbell",
             ("Seated or standing", "Press up", "Control down"), "dumbbell_shoulder_press",
             contact="seat", contact_height=0.48, props=("bench",)),
    Exercise("ex_lateral_raise", "Lateral Raise", "isolation", "side_delts", "dumbbell",
             ("Slight elbow bend", "Raise to shoulder", "Lower slowly"), "lateral_raise"),
    Exercise("ex_pike_push_up", "Pike Push-Up", "vertical_push", "front_delts", "bodyweight",
             ("Hips high", "Head toward floor", "Press up"), "pike_push_up",
             contact="front", props=("mat",)),
    Exercise("ex_handstand_push_up", "Handstand Push-Up", "vertical_push", "front_delts", "bodyweight",
             ("Kick to wall", "Lower head", "Press"), "handstand_push_up",
             root_rotation=(180.0, 0.0, 0.0), contact="hands", props=("wall",)),
    Exercise("ex_pull_up", "Pull-Up", "pull", "lats", "bodyweight",
             ("Dead hang", "Pull chest to bar", "Lower controlled"), "pull_up",
             contact="bar", contact_height=2.12, props=("high_bar",)),
    Exercise("ex_chin_up", "Chin-Up", "pull", "lats", "bodyweight",
             ("Supinated grip", "Pull up", "Full hang"), "chin_up",
             contact="bar", contact_height=2.12, props=("high_bar",)),
    Exercise("ex_barbell_row", "Barbell Row", "pull", "lats", "barbell",
             ("Hinge forward", "Pull to torso", "Squeeze back"), "barbell_row",
             root_rotation=(45.0, 0.0, 0.0)),
    Exercise("ex_dumbbell_row", "Dumbbell Row", "pull", "lats", "dumbbell",
             ("Support on bench", "Pull elbow back", "Lower"), "dumbbell_row",
             root_rotation=(30.0, 0.0, 0.0), props=("bench",)),
    Exercise("ex_lat_pulldown", "Lat Pulldown", "pull", "lats", "machine",
             ("Grip wide", "Pull to chest", "Control up"), "lat_pulldown",
             contact="seat", contact_height=0.48, props=("cable_tower", "bench")),
    Exercise("ex_bicep_curl", "Bicep Curl", "isolation", "biceps", "dumbbell",
             ("Elbows fixed", "Curl up", "Lower slowly"), "bicep_curl"),
    Exercise("ex_tricep_pushdown", "Tricep Pushdown", "isolation", "triceps", "cable",
             ("Elbows at sides", "Push down", "Squeeze triceps"), "tricep_pushdown",
             props=("cable_tower",)),
    Exercise("ex_face_pull", "Face Pull", "pull", "rear_delts", "cable",
             ("Pull to face", "External rotate", "Squeeze"), "face_pull", props=("cable_tower",)),
    Exercise("ex_plank", "Plank", "isolation", "core", "bodyweight",
             ("Straight line", "Brace core", "Breathe"), "plank",
             root_rotation=(80.0, 0.0, 0.0), contact="front", props=("mat",)),
    Exercise("ex_hanging_leg_raise", "Hanging Leg Raise", "isolation", "core", "bodyweight",
             ("Hang from bar", "Raise legs", "Control down"), "hanging_leg_raise",
             contact="bar", contact_height=2.12, props=("high_bar",)),
)

SPECIAL_ATTACH: Dict[str, Tuple[str, str, Vec3]] = {
    "back_squat": ("torso", "barbell", (0.0, 0.40, -0.15)),
    "front_squat": ("torso", "barbell", (0.0, 0.38, 0.20)),
    "goblet_squat": ("torso", "dumbbell", (0.0, 0.30, 0.24)),
    "good_morning": ("torso", "barbell", (0.0, 0.45, -0.10)),
    "hip_thrust": ("pelvis", "barbell", (0.0, 0.0, 0.0)),
    "leg_press": ("torso", "none", (0.0, 0.0, 0.0)),
    "dumbbell_row": ("hand_R", "dumbbell", (0.0, 0.0, 0.0)),
    "kettlebell_swing": ("hand_R", "kettlebell", (-0.06, 0.0, 0.0)),
}

# Bench placement follows the contact point of each pose: a bench sits behind a seated athlete,
# under a hip thrust's shoulders, and beyond the feet for a one-arm row.
PROP_TRANSFORMS: Dict[str, Dict[str, Vec3]] = {
    "bench_press": {"bench": (0.0, 0.45, -0.25)},
    "dumbbell_bench": {"bench": (0.0, 0.45, -0.25)},
    "hip_thrust": {"bench": (0.0, 0.45, -1.05)},
    "bulgarian_split_squat": {"bench": (0.0, 0.45, -1.05)},
    "dumbbell_row": {"bench": (-0.35, 0.45, 0.65)},
    "dumbbell_shoulder_press": {"bench": (0.0, 0.45, -0.65)},
    "lat_pulldown": {"bench": (0.0, 0.45, -0.65)},
}

HAND_ITEMS: Dict[str, str] = {
    "barbell": "barbell",
    "dumbbell": "dumbbell",
    "kettlebell": "kettlebell",
    "cable": "cable_handle",
}


@dataclass(frozen=True)
class Plan:
    label: str
    profile: str
    style: str
    equipment: str
    target_parts: Tuple[str, ...]
    root_rotation: Euler
    contact: str
    contact_height: float
    pose_frames: Tuple[Dict[str, Euler], ...]
    props: Tuple[str, ...]
    extras: Dict[str, object]
    balance_root: bool = False


def motion_frames(profile: str, style: str) -> Tuple[Dict[str, Euler], ...]:
    motions = dict(PROFILE_MOTION[profile])
    motions.update(STYLE_MOTION.get(style, {}))
    frames: List[Dict[str, Euler]] = []
    for index in range(len(TIMES)):
        frame: Dict[str, Euler] = {name: (0.0, 0.0, 0.0) for name in JOINT_NAMES}
        for name, (rest, delta, weights) in motions.items():
            weight = sample_weights(weights)[index]
            frame[name] = tuple(rest[axis] + delta[axis] * weight for axis in range(3))  # type: ignore[assignment]
        frames.append(frame)
    return tuple(frames)


def profile_plan(profile: str) -> Plan:
    is_push = profile == "horizontal_push"
    rotation: Euler = (60.0, 0.0, 0.0) if is_push else (0.0, 0.0, 0.0)
    contact = "front" if is_push else "feet"
    equipment = "barbell" if profile in {"vertical_push", "pull"} else "bodyweight"
    return Plan(
        label=f"exercise_{profile} profile",
        profile=profile,
        style="profile",
        equipment=equipment,
        target_parts=PROFILE_TARGETS[profile],
        root_rotation=rotation,
        contact=contact,
        contact_height=0.0,
        pose_frames=motion_frames(profile, "push_up" if is_push else "profile"),
        props=("mat",) if is_push else (("high_bar",) if profile == "pull" else ()),
        extras={"kinematicProfile": profile.upper(), "variant": "profile_fallback"},
        balance_root=is_push,
    )


def exercise_plan(exercise: Exercise) -> Plan:
    return Plan(
        label=f"{exercise.exercise_id} {exercise.name}",
        profile=exercise.profile,
        style=exercise.style,
        equipment=exercise.equipment,
        target_parts=TARGET_PARTS[exercise.primary],
        root_rotation=exercise.root_rotation,
        contact=exercise.contact,
        contact_height=exercise.contact_height,
        pose_frames=motion_frames(exercise.profile, exercise.style),
        props=exercise.props,
        extras={
            "exerciseId": exercise.exercise_id,
            "name": exercise.name,
            "primaryMuscle": exercise.primary,
            "equipment": exercise.equipment,
            "kinematicProfile": exercise.profile.upper(),
            "cues": list(exercise.cues),
        },
        balance_root=exercise.style in {"push_up", "plank"},
    )


# Rig hierarchy used by the grounding pass. Offsets are in the parent joint's local space and
# match the node offsets authored in build_glb exactly.
SKELETON: Dict[str, Tuple[str | None, Vec3]] = {
    "root": (None, (0.0, 0.0, 0.0)),
    "pelvis": ("root", (0.0, 0.0, 0.0)),
    "torso": ("pelvis", (0.0, 0.0, 0.0)),
    "head": ("torso", (0.0, 0.56, 0.0)),
    "upper_arm_L": ("torso", (-0.22, 0.42, 0.0)),
    "upper_arm_R": ("torso", (0.22, 0.42, 0.0)),
    "forearm_L": ("upper_arm_L", (0.0, -0.30, 0.0)),
    "forearm_R": ("upper_arm_R", (0.0, -0.30, 0.0)),
    "hand_L": ("forearm_L", (0.0, -0.28, 0.0)),
    "hand_R": ("forearm_R", (0.0, -0.28, 0.0)),
    "upper_leg_L": ("pelvis", (-0.12, 0.0, 0.0)),
    "upper_leg_R": ("pelvis", (0.12, 0.0, 0.0)),
    "shin_L": ("upper_leg_L", (0.0, -0.42, 0.0)),
    "shin_R": ("upper_leg_R", (0.0, -0.42, 0.0)),
    "foot_L": ("shin_L", (0.0, -0.40, 0.04)),
    "foot_R": ("shin_R", (0.0, -0.40, 0.04)),
}

FOOT_BOTTOM_CORNERS: Tuple[Vec3, ...] = (
    (-0.06, -0.035, -0.13),
    (0.06, -0.035, -0.13),
    (-0.06, -0.035, 0.13),
    (0.06, -0.035, 0.13),
)
HAND_RADIUS = 0.055
BACK_PROBES: Tuple[Tuple[str, Vec3], ...] = (
    ("torso", (0.0, 0.23, -0.17)),
    ("pelvis", (0.0, 0.0, -0.12)),
    ("head", (0.0, 0.0, -0.12)),
)
SEAT_PROBE: Tuple[str, Vec3] = ("pelvis", (0.0, -0.09, 0.0))


def add(a: Vec3, b: Vec3) -> Vec3:
    return (a[0] + b[0], a[1] + b[1], a[2] + b[2])


def inverse_quaternion(q: Quat) -> Quat:
    return (-q[0], -q[1], -q[2], q[3])


def rotate_vector(q: Quat, v: Vec3) -> Vec3:
    x, y, z, w = q
    vx, vy, vz = v
    tx = 2.0 * (y * vz - z * vy)
    ty = 2.0 * (z * vx - x * vz)
    tz = 2.0 * (x * vy - y * vx)
    return (
        vx + w * tx + (y * tz - z * ty),
        vy + w * ty + (z * tx - x * tz),
        vz + w * tz + (x * ty - y * tx),
    )


def transformed_point(
    world_positions: Dict[str, Vec3],
    world_rotations: Dict[str, Quat],
    node: str,
    point: Vec3,
) -> Vec3:
    return add(world_positions[node], rotate_vector(world_rotations[node], point))


def measure_contact(
    world_positions: Dict[str, Vec3],
    world_rotations: Dict[str, Quat],
    contact: str,
) -> float:
    foot_heights = [
        transformed_point(world_positions, world_rotations, "foot_" + side, corner)[1]
        for side in ("L", "R")
        for corner in FOOT_BOTTOM_CORNERS
    ]
    # Hands are spheres, so their lowest point is the centre minus the radius regardless of
    # the forearm rotation. Rotating a local bottom offset made planted hands sink into the mat.
    hand_heights = [
        world_positions["hand_" + side][1] - HAND_RADIUS for side in ("L", "R")
    ]
    if contact == "feet":
        return min(foot_heights)
    if contact == "front":
        return min(foot_heights + hand_heights)
    if contact == "hands":
        return min(hand_heights)
    if contact == "bar":
        return min(world_positions["hand_L"][1], world_positions["hand_R"][1])
    if contact == "back":
        return min(
            transformed_point(world_positions, world_rotations, node, point)[1]
            for node, point in BACK_PROBES
        )
    if contact == "seat":
        return transformed_point(world_positions, world_rotations, *SEAT_PROBE)[1]
    if contact == "none":
        return 0.0
    raise ValueError("unknown contact mode: " + contact)


def solve_world(
    frame: Dict[str, Euler],
    root_rotation: Euler,
    flat_feet: bool,
    root_height: float = 0.0,
) -> Tuple[Dict[str, Quat], Dict[str, Vec3], Dict[str, Quat]]:
    local = {name: quaternion_from_euler(frame[name]) for name in JOINT_NAMES}
    local["head"] = IDENTITY
    root_q = quaternion_from_euler(root_rotation)
    world_positions: Dict[str, Vec3] = {}
    world_rotations: Dict[str, Quat] = {}

    def resolve(name: str) -> None:
        parent, offset = SKELETON[name]
        if parent is None:
            world_positions[name] = (0.0, root_height, 0.0)
            world_rotations[name] = root_q
            return
        resolve(parent)
        world_positions[name] = add(
            world_positions[parent],
            rotate_vector(world_rotations[parent], offset),
        )
        if flat_feet and name.startswith("foot_"):
            local[name] = inverse_quaternion(world_rotations[parent])
            world_rotations[name] = IDENTITY
        else:
            world_rotations[name] = multiply_quaternions(
                world_rotations[parent],
                local[name],
            )

    for joint in SKELETON:
        resolve(joint)
    return local, world_positions, world_rotations


def balanced_root_rotation(frame: Dict[str, Euler]) -> Euler | None:
    """Pick the body pitch that puts the hands and toes on the same floor plane.

    Push-ups pivot around the toes: as the elbows bend the shoulders drop, so the torso has to
    flatten instead of sinking the feet through the stage. A bisection over the X pitch finds
    the angle where the hand and foot contact heights match.
    """

    def gap(angle: float) -> float:
        _, positions, rotations = solve_world(frame, (angle, 0.0, 0.0), flat_feet=False)
        return measure_contact(positions, rotations, "hands") - measure_contact(
            positions, rotations, "feet"
        )

    low, high = 20.0, 88.0
    if gap(low) < 0.0 or gap(high) > 0.0:
        return None
    for _ in range(32):
        mid = (low + high) * 0.5
        if gap(mid) > 0.0:
            low = mid
        else:
            high = mid
    return ((low + high) * 0.5, 0.0, 0.0)


def solve_frame(
    frame: Dict[str, Euler],
    root_rotation: Euler,
    contact: str,
    contact_height: float,
    balance_root: bool = False,
) -> Tuple[Dict[str, Quat], float, Euler]:
    """Turn one authored Euler frame into local quaternions and a grounded root height.

    The rig is solved in root-local space. The lowest authored contact point is then placed on
    the requested surface, which removes the hand-tuned root heights that made models float.
    Feet are counter-rotated to stay flat for standing, seated, and bench poses.
    """
    if balance_root and contact == "front":
        balanced = balanced_root_rotation(frame)
        if balanced is not None:
            root_rotation = balanced
    local, world_positions, world_rotations = solve_world(
        frame,
        root_rotation,
        flat_feet=contact in {"feet", "back", "seat"},
    )
    contact_y = measure_contact(world_positions, world_rotations, contact)
    root_height = contact_height - contact_y
    if not math.isfinite(root_height):
        raise AssertionError("non-finite grounded root height")
    if not (-1.0 <= root_height <= 3.0):
        raise AssertionError(f"grounded root height {root_height:.3f} is outside the sane range")
    return local, root_height, root_rotation


def solve_plan(
    plan: Plan,
) -> Tuple[Tuple[Dict[str, Quat], ...], Tuple[float, ...], Tuple[Euler, ...]]:
    solved = [
        solve_frame(
            frame,
            plan.root_rotation,
            plan.contact,
            plan.contact_height,
            plan.balance_root,
        )
        for frame in plan.pose_frames
    ]
    return (
        tuple(item[0] for item in solved),
        tuple(item[1] for item in solved),
        tuple(item[2] for item in solved),
    )


def validate_grounding(
    plan: Plan,
    heights: Tuple[float, ...],
    rotations: Tuple[Euler, ...],
) -> None:
    """Check every rendered frame, including the samples between authored poses."""
    flat_feet = plan.contact in {"feet", "back", "seat"}
    for index, (height, rotation) in enumerate(zip(heights, rotations)):
        _, positions, world = solve_world(
            plan.pose_frames[index], rotation, flat_feet, root_height=height
        )
        contact_height = measure_contact(positions, world, plan.contact)
        if abs(contact_height - plan.contact_height) > 1e-4:
            raise AssertionError(
                f"{plan.label}: frame {index} contact {contact_height:.3f} "
                f"does not match {plan.contact_height:.3f}"
            )
        lowest = min(
            transformed_point(positions, world, "foot_" + side, corner)[1]
            for side in ("L", "R")
            for corner in FOOT_BOTTOM_CORNERS
        )
        lowest = min(
            lowest,
            *(positions["hand_" + side][1] - HAND_RADIUS for side in ("L", "R")),
        )
        if lowest < -0.01:
            raise AssertionError(
                f"{plan.label}: frame {index} has a contact point at {lowest:.3f}"
            )


def build_glb(plan: Plan, highlight: bool) -> bytes:
    palette, mat = materials(highlight, set(plan.target_parts))
    buffer = BufferBuilder()
    meshes = MeshBuilder(buffer)
    created: Dict[str, int] = {}

    def mesh(key: str) -> int:
        if key in created:
            return created[key]
        if key == "floor":
            result = meshes.box("stage", (1.4, 0.03, 1.4), mat["floor"])
        elif key == "torso":
            result = meshes.cylinder("torso", 0.46, 0.15, mat["torso"], up=True, radius_top=0.20, radius_bottom=0.13)
        elif key == "pelvis":
            result = meshes.box("pelvis", (0.34, 0.18, 0.24), mat["pelvis"])
        elif key == "head":
            result = meshes.sphere("head", 0.12, mat["accent"])
        elif key == "upper_arm":
            result = meshes.cylinder("upper_arm", 0.30, 0.055, mat["upper_arm"], radius_top=0.07, radius_bottom=0.05)
        elif key == "forearm":
            result = meshes.cylinder("forearm", 0.28, 0.045, mat["forearm"], radius_top=0.055, radius_bottom=0.04)
        elif key == "hand":
            result = meshes.sphere("hand", 0.055, mat["hand"])
        elif key == "upper_leg":
            result = meshes.cylinder("upper_leg", 0.42, 0.085, mat["upper_leg"], radius_top=0.11, radius_bottom=0.075)
        elif key == "shin":
            result = meshes.cylinder("shin", 0.40, 0.065, mat["shin"], radius_top=0.08, radius_bottom=0.05)
        elif key == "foot":
            result = meshes.box("foot", (0.12, 0.07, 0.26), mat["foot"])
        elif key == "bar":
            result = meshes.cylinder("bar", 1.20, 0.018, mat["equipment"])
        elif key == "plate":
            result = meshes.cylinder("plate", 0.05, 0.19, mat["equipment"])
        elif key == "dumbbell_handle":
            result = meshes.cylinder("dumbbell_handle", 0.18, 0.022, mat["equipment"])
        elif key == "dumbbell_weight":
            result = meshes.cylinder("dumbbell_weight", 0.045, 0.09, mat["equipment"])
        elif key == "kettlebell_body":
            result = meshes.sphere("kettlebell_body", 0.13, mat["equipment"])
        elif key == "kettlebell_handle":
            result = meshes.cylinder("kettlebell_handle", 0.10, 0.022, mat["equipment"])
        elif key == "cable_handle":
            result = meshes.box("cable_handle", (0.20, 0.05, 0.05), mat["equipment"])
        elif key == "upright":
            result = meshes.cylinder("upright", 1.40, 0.04, mat["equipment"], up=True)
        elif key == "bench":
            result = meshes.box("bench", (0.50, 0.06, 1.30), mat["equipment"])
        elif key == "incline_bench":
            result = meshes.box("incline_bench", (0.50, 0.06, 1.10), mat["equipment"])
        elif key == "incline_seat":
            result = meshes.box("incline_seat", (0.50, 0.06, 0.34), mat["equipment"])
        elif key == "mat":
            result = meshes.box("mat", (1.00, 0.02, 1.50), mat["equipment"])
        elif key == "parallel_bar":
            result = meshes.box("parallel_bar", (0.06, 0.06, 0.90), mat["equipment"])
        elif key == "wall":
            result = meshes.box("wall", (1.60, 2.40, 0.08), mat["equipment"])
        elif key == "machine_frame":
            result = meshes.box("machine_frame", (0.08, 1.50, 0.08), mat["equipment"])
        elif key == "machine_seat":
            result = meshes.box("machine_seat", (0.46, 0.08, 0.40), mat["equipment"])
        elif key == "machine_sled":
            result = meshes.box("machine_sled", (0.60, 0.08, 0.52), mat["equipment"])
        elif key == "cable_upright":
            result = meshes.box("cable_upright", (0.10, 2.20, 0.10), mat["equipment"])
        elif key == "cable_top":
            result = meshes.box("cable_top", (1.60, 0.10, 0.10), mat["equipment"])
        elif key == "pulley":
            result = meshes.cylinder("pulley", 0.08, 0.09, mat["equipment"])
        else:
            raise ValueError("unknown mesh key: " + key)
        created[key] = result
        return result

    nodes: List[dict] = []
    side_rotation = quaternion_from_euler((0.0, 0.0, 90.0))

    def add_node(
        name: str,
        mesh_key: str | None = None,
        translation: Vec3 = (0.0, 0.0, 0.0),
        rotation: Quat = IDENTITY,
        extras: Dict[str, object] | None = None,
    ) -> int:
        node: dict = {"name": name, "translation": list(translation), "rotation": list(rotation)}
        if mesh_key is not None:
            node["mesh"] = mesh(mesh_key)
        if extras is not None:
            node["extras"] = extras
        nodes.append(node)
        return len(nodes) - 1

    stage = add_node("stage")
    floor = add_node("floor", "floor", (0.0, -0.015, 0.0))
    nodes[stage].setdefault("children", []).append(floor)

    for prop in plan.props:
        if prop == "rack":
            for x in (-0.58, 0.58):
                upright = add_node("rack_upright", "upright", (x, 0.70, -0.30))
                nodes[stage]["children"].append(upright)
            bar = add_node("rack_bar", "bar", (0.0, 1.42, -0.30), side_rotation)
            nodes[stage]["children"].append(bar)
        elif prop == "bench":
            bench_translation = PROP_TRANSFORMS.get(plan.style, {}).get(
                "bench", (0.0, 0.45, -0.65)
            )
            nodes[stage]["children"].append(add_node("bench", "bench", bench_translation))
        elif prop == "incline_bench":
            back = add_node("incline_back", "incline_bench", (0.0, 0.62, -0.06), quaternion_from_euler((-38.0, 0.0, 0.0)))
            seat = add_node("incline_seat", "incline_seat", (0.0, 0.48, 0.38))
            nodes[stage]["children"].extend([back, seat])
        elif prop == "mat":
            # The mat is 2 cm thick; sink it half its thickness so its top aligns with the floor
            # plane used by the grounding solver.
            nodes[stage]["children"].append(add_node("mat", "mat", (0.0, -0.01, 0.0)))
        elif prop == "parallel_bars":
            for x in (-0.34, 0.34):
                nodes[stage]["children"].append(add_node("parallel_bar", "parallel_bar", (x, 1.02, 0.0)))
        elif prop == "wall":
            # Place the wall face at z = 0, where the inverted athlete's feet land.
            nodes[stage]["children"].append(add_node("wall", "wall", (0.0, 1.20, -0.04)))
        elif prop == "high_bar":
            # Hands track a narrow z band; put the bar through it instead of behind the athlete.
            nodes[stage]["children"].append(add_node("high_bar", "bar", (0.0, 2.12, 0.19), side_rotation))
        elif prop == "machine":
            for x in (-0.52, 0.52):
                nodes[stage]["children"].append(add_node("machine_frame", "machine_frame", (x, 0.75, 0.10)))
            nodes[stage]["children"].extend(
                [
                    add_node("machine_seat", "machine_seat", (0.0, 0.50, 0.10)),
                    add_node("machine_sled", "machine_sled", (0.0, 0.55, 0.62), quaternion_from_euler((-55.0, 0.0, 0.0))),
                ]
            )
        elif prop == "cable_tower":
            for x in (-0.78, 0.78):
                nodes[stage]["children"].append(add_node("cable_upright", "cable_upright", (x, 1.10, 0.30)))
            nodes[stage]["children"].append(add_node("cable_top", "cable_top", (0.0, 2.18, 0.30)))
            for x in (-0.62, 0.62):
                nodes[stage]["children"].append(add_node("pulley", "pulley", (x, 2.10, 0.30), side_rotation))
        else:
            raise ValueError("unknown prop: " + prop)

    pose_quaternions, root_heights, root_rotations = solve_plan(plan)

    root = add_node(
        "root",
        translation=(0.0, root_heights[0], 0.0),
        rotation=quaternion_from_euler(root_rotations[0]),
        extras=plan.extras,
    )
    pelvis = add_node("pelvis", "pelvis")
    nodes[root]["children"] = [pelvis]

    torso = add_node("torso", "torso")
    nodes[pelvis]["children"] = [torso]
    head = add_node("head", "head", (0.0, 0.56, 0.0))
    nodes[torso]["children"] = [head]

    node_names: Dict[str, int] = {}
    for side, x in (("L", -0.22), ("R", 0.22)):
        upper_arm = add_node("upper_arm_" + side, "upper_arm", (x, 0.42, 0.0))
        forearm = add_node("forearm_" + side, "forearm", (0.0, -0.30, 0.0))
        hand = add_node("hand_" + side, "hand", (0.0, -0.28, 0.0))
        nodes[torso]["children"].append(upper_arm)
        nodes[upper_arm]["children"] = [forearm]
        nodes[forearm]["children"] = [hand]
        node_names["upper_arm_" + side] = upper_arm
        node_names["forearm_" + side] = forearm
        node_names["hand_" + side] = hand

    for side, x in (("L", -0.12), ("R", 0.12)):
        upper_leg = add_node("upper_leg_" + side, "upper_leg", (x, 0.0, 0.0))
        shin = add_node("shin_" + side, "shin", (0.0, -0.42, 0.0))
        foot = add_node("foot_" + side, "foot", (0.0, -0.40, 0.04))
        nodes[pelvis]["children"].append(upper_leg)
        nodes[upper_leg]["children"] = [shin]
        nodes[shin]["children"] = [foot]
        node_names["upper_leg_" + side] = upper_leg
        node_names["shin_" + side] = shin
        node_names["foot_" + side] = foot
    node_names["pelvis"] = pelvis
    node_names["torso"] = torso

    def attach_item(node_name: str, item: str, translation: Vec3) -> None:
        parent = node_names[node_name]
        label = node_name + "_" + item
        if item == "none":
            return
        if item == "barbell":
            nodes[parent].setdefault("children", []).extend(
                [
                    add_node(label + "_bar", "bar", translation, side_rotation),
                    add_node(label + "_plate_L", "plate", (translation[0] - 0.50, translation[1], translation[2]), side_rotation),
                    add_node(label + "_plate_R", "plate", (translation[0] + 0.50, translation[1], translation[2]), side_rotation),
                ]
            )
        elif item == "dumbbell":
            nodes[parent].setdefault("children", []).extend(
                [
                    add_node(label + "_handle", "dumbbell_handle", translation, side_rotation),
                    add_node(label + "_weight_L", "dumbbell_weight", (translation[0] - 0.11, translation[1], translation[2]), side_rotation),
                    add_node(label + "_weight_R", "dumbbell_weight", (translation[0] + 0.11, translation[1], translation[2]), side_rotation),
                ]
            )
        elif item == "kettlebell":
            nodes[parent].setdefault("children", []).extend(
                [
                    add_node(label + "_body", "kettlebell_body", translation),
                    add_node(label + "_handle", "kettlebell_handle", (translation[0], translation[1] + 0.18, translation[2]), side_rotation),
                ]
            )
        elif item in {"cable_handle", "lat_bar"}:
            mesh_key = "cable_handle" if item == "cable_handle" else "bar"
            rotation = IDENTITY if item == "cable_handle" else side_rotation
            nodes[parent].setdefault("children", []).append(add_node(label, mesh_key, translation, rotation))

    special = SPECIAL_ATTACH.get(plan.style)
    if special is not None:
        attach_item(special[0], special[1], special[2])
    else:
        hand_item = "lat_bar" if plan.equipment == "machine" and plan.style == "lat_pulldown" else HAND_ITEMS.get(plan.equipment)
        if hand_item is not None:
            if hand_item in {"barbell", "lat_bar"}:
                # A single bar spans both hands; center it between mirrored hand nodes.
                attach_item("hand_R", hand_item, (-0.22, 0.0, 0.0))
            else:
                for side in ("L", "R"):
                    attach_item("hand_" + side, hand_item, (0.0, 0.0, 0.0))

    node_index = {node["name"]: index for index, node in enumerate(nodes)}
    input_accessor = buffer.add_float_values(TIMES)
    samplers: List[dict] = []
    channels: List[dict] = []

    def add_channel(node_name: str, path: str, output: int) -> None:
        samplers.append({"input": input_accessor, "output": output, "interpolation": "LINEAR"})
        channels.append(
            {
                "sampler": len(samplers) - 1,
                "target": {"node": node_index[node_name], "path": path},
            }
        )

    add_channel(
        "root",
        "translation",
        buffer.add_translations([(0.0, height, 0.0) for height in root_heights]),
    )
    add_channel(
        "root",
        "rotation",
        buffer.add_quaternions([quaternion_from_euler(rotation) for rotation in root_rotations]),
    )
    for name in JOINT_NAMES:
        add_channel(
            name,
            "rotation",
            buffer.add_quaternions([frame[name] for frame in pose_quaternions]),
        )

    gltf = {
        "asset": {"version": "2.0", "generator": "Hypertrophy local form model generator: " + plan.label},
        "scene": 0,
        "scenes": [{"name": "FormScene", "nodes": [stage, root], "extras": plan.extras}],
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


def validate_glb(data: bytes) -> dict:
    if len(data) < 28:
        raise AssertionError("GLB is too short")
    magic, version, length = struct.unpack_from("<III", data)
    if magic != 0x46546C67 or version != 2 or length != len(data):
        raise AssertionError("invalid GLB header")
    json_length, json_type = struct.unpack_from("<II", data, 12)
    if json_type != 0x4E4F534A or 20 + json_length > len(data):
        raise AssertionError("invalid GLB JSON chunk")
    gltf = json.loads(data[20 : 20 + json_length].decode("utf-8").rstrip())
    if gltf.get("asset", {}).get("version") != "2.0":
        raise AssertionError("glTF version is not 2.0")
    animations = gltf.get("animations", [])
    animation = next(
        (item for item in animations if item.get("name") == "FormCycle" and item.get("channels")),
        None,
    )
    if animation is None:
        raise AssertionError("missing FormCycle animation")
    translation_channels = [
        channel
        for channel in animation["channels"]
        if channel.get("target", {}).get("path") == "translation"
    ]
    if len(translation_channels) != 1:
        raise AssertionError("expected exactly one root translation channel")
    sampler = animation["samplers"][translation_channels[0]["sampler"]]
    accessor = gltf["accessors"][sampler["output"]]
    minimum = accessor.get("min")
    maximum = accessor.get("max")
    if minimum is None or maximum is None:
        raise AssertionError("root translation accessor has no bounds")
    if minimum[1] < -0.05 or maximum[1] > 2.0 or maximum[1] - minimum[1] > 1.0:
        raise AssertionError("root translation is outside the grounded range")
    binary_offset = 20 + json_length
    if binary_offset + 8 > len(data):
        raise AssertionError("missing GLB binary chunk")
    binary_length, binary_type = struct.unpack_from("<II", data, binary_offset)
    if binary_type != 0x004E4942 or binary_offset + 8 + binary_length > len(data):
        raise AssertionError("invalid GLB binary chunk")
    if not gltf.get("nodes") or not gltf.get("meshes"):
        raise AssertionError("empty model scene")
    return gltf


def main() -> None:
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    written: List[Path] = []

    for profile in PROFILES:
        plan = profile_plan(profile)
        _, heights, rotations = solve_plan(plan)
        validate_grounding(plan, heights, rotations)
        for suffix, highlight in (("", False), ("_target", True)):
            path = OUTPUT_DIR / f"exercise_{profile}{suffix}.glb"
            data = build_glb(plan, highlight)
            validate_glb(data)
            path.write_bytes(data)
            written.append(path)

    for exercise in EXERCISES:
        plan = exercise_plan(exercise)
        _, heights, rotations = solve_plan(plan)
        validate_grounding(plan, heights, rotations)
        for suffix, highlight in (("", False), ("_target", True)):
            path = OUTPUT_DIR / f"{exercise.exercise_id}{suffix}.glb"
            data = build_glb(plan, highlight)
            gltf = validate_glb(data)
            if gltf["scenes"][0]["extras"].get("exerciseId") != exercise.exercise_id:
                raise AssertionError("model metadata does not match " + exercise.exercise_id)
            path.write_bytes(data)
            written.append(path)

    ids = [exercise.exercise_id for exercise in EXERCISES]
    if len(set(ids)) != len(ids):
        raise AssertionError("duplicate exercise ids in generator catalog")
    for path in written:
        print(f"wrote {path.relative_to(REPO_ROOT).as_posix()} ({path.stat().st_size} bytes)")
    print(f"generated {len(written)} GLB assets for {len(ids)} exercises and {len(PROFILES)} fallback profiles")


if __name__ == "__main__":
    main()
