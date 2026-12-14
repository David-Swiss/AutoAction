"""Deterministic placement planning for Sponge schematics.

This module only plans one safe, verifiable placement at a time. The Minecraft
bridge must still perform the interaction and report the resulting world state.
"""
from __future__ import annotations

from collections import Counter
from typing import Any

DIRECTIONS = (
    ((0, -1, 0), "up"),
    ((0, 1, 0), "down"),
    ((0, 0, -1), "south"),
    ((0, 0, 1), "north"),
    ((-1, 0, 0), "east"),
    ((1, 0, 0), "west"),
)
AIR_IDS = {"minecraft:air", "minecraft:cave_air", "minecraft:void_air"}


def _position(x: Any, y: Any, z: Any) -> tuple[int, int, int]:
    values = []
    for value in (x, y, z):
        if isinstance(value, bool):
            raise ValueError("Koordinaten müssen ganze Zahlen sein")
        number = int(value)
        if number != value:
            raise ValueError("Koordinaten müssen ganze Zahlen sein")
        values.append(number)
    return tuple(values)


def _block_id(state: str) -> str:
    return str(state).split("[", 1)[0]


def absolute_blocks(schematic: dict, origin: tuple[int, int, int]) -> list[dict]:
    """Translate relative schematic coordinates to absolute world coordinates."""
    ox, oy, oz = _position(*origin)
    result = []
    for block in schematic.get("blocks", []):
        x, y, z = _position(block["x"], block["y"], block["z"])
        state = block.get("state")
        if not isinstance(state, str) or ":" not in state:
            raise ValueError("Schematic enthält einen ungültigen Blockzustand")
        result.append({"x": ox + x, "y": oy + y, "z": oz + z,
                       "state": state, "item": _block_id(state)})
    return result


def next_placement(schematic: dict, origin: tuple[int, int, int],
                   observed_blocks: dict[tuple[int, int, int], str],
                   inventory: dict[str, int], completed: set[tuple[int, int, int]] | None = None) -> dict | None:
    """Return the next supported block placement, or None when none is safe.

    observed_blocks maps absolute positions to block registry IDs. A target must
    be observed as air (or not yet observed), have a known solid support face,
    and have the required block item available. Unknown world positions are
    never treated as support.
    """
    completed = completed or set()
    targets = absolute_blocks(schematic, origin)
    target_positions = {(b["x"], b["y"], b["z"]) for b in targets}
    placed = set(completed)
    for block in sorted(targets, key=lambda b: (b["y"], b["z"], b["x"])):
        pos = (block["x"], block["y"], block["z"])
        if pos in placed:
            continue
        current = observed_blocks.get(pos)
        if current is not None and current not in AIR_IDS:
            # Already occupied: never overwrite a non-air block automatically.
            continue
        if int(inventory.get(block["item"], 0) or 0) <= 0:
            continue
        for (dx, dy, dz), face in DIRECTIONS:
            support_pos = (pos[0] + dx, pos[1] + dy, pos[2] + dz)
            support_id = observed_blocks.get(support_pos)
            if support_id and support_id not in AIR_IDS:
                return {
                    "position": list(pos), "state": block["state"],
                    "item": block["item"], "support_position": list(support_pos),
                    "support_face": face,
                    "remaining_blocks": len(targets) - len(placed),
                }
            if support_pos in placed and support_pos in target_positions:
                return {
                    "position": list(pos), "state": block["state"],
                    "item": block["item"], "support_position": list(support_pos),
                    "support_face": face,
                    "remaining_blocks": len(targets) - len(placed),
                }
    return None


def reconcile_progress(schematic: dict, origin: tuple[int, int, int],
                       observed_blocks: dict[tuple[int, int, int], str]) -> dict:
    """Count exact base-block matches, mismatches and unobserved target positions."""
    targets = absolute_blocks(schematic, origin)
    matched = mismatched = unknown = 0
    for block in targets:
        pos = (block["x"], block["y"], block["z"])
        actual = observed_blocks.get(pos)
        if actual is None:
            unknown += 1
        elif actual == _block_id(block["state"]):
            matched += 1
        else:
            mismatched += 1
    total = len(targets)
    return {"total": total, "matched": matched, "mismatched": mismatched,
            "unknown": unknown, "remaining": total - matched,
            "percent": round(100 * matched / total, 2) if total else 100.0}


def required_inventory(schematic: dict) -> dict[str, int]:
    """Return exact base block item counts, preserving all schematic states separately."""
    return dict(Counter(_block_id(block["state"]) for block in schematic.get("blocks", [])))
