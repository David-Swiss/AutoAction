"""AltoClef-inspired declarative resource/task catalogue for Survival planning.

This module only converts observed deficits into explainable task suggestions.
It never performs game actions; execution remains behind AutoAction's guarded bridge.
"""
from __future__ import annotations

RESOURCE_CATALOGUE = {
    "minecraft:oak_log": {"method": "gather", "source": "oak_trees", "label": "Eichenholz sammeln"},
    "minecraft:cobblestone": {"method": "mine", "source": "stone", "label": "Bruchstein abbauen"},
    "minecraft:iron_ore": {"method": "mine", "source": "iron_ore", "label": "Eisenerz abbauen"},
    "minecraft:raw_iron": {"method": "mine", "source": "iron_ore", "label": "Rohes Eisen sammeln"},
    "minecraft:coal": {"method": "mine", "source": "coal_ore", "label": "Kohle sammeln"},
    "minecraft:food": {"method": "gather", "source": "safe_food", "label": "Nahrung beschaffen"},
    "minecraft:obsidian": {"method": "mine", "source": "obsidian", "label": "Obsidian beschaffen"},
    "minecraft:flint": {"method": "gather", "source": "gravel", "label": "Kies nach Feuerstein durchsuchen"},
    "minecraft:iron_ingot": {"method": "smelt", "source": "raw_iron", "label": "Eisen schmelzen"},
    "minecraft:stick": {"method": "craft", "source": "planks", "label": "Stöcke herstellen"},
    "minecraft:oak_planks": {"method": "craft", "source": "oak_log", "label": "Bretter herstellen"},
}

PRIORITY = {
    "minecraft:food": 10,
    "minecraft:oak_log": 20,
    "minecraft:cobblestone": 30,
    "minecraft:coal": 40,
    "minecraft:raw_iron": 50,
    "minecraft:iron_ingot": 55,
    "minecraft:flint": 60,
    "minecraft:obsidian": 70,
}


def emergency_status(state):
    """Return a stop-only safety status when observations show immediate risk."""
    if not isinstance(state, dict):
        return {"emergency": True, "reason": "Ungültige Weltbeobachtung"}
    checks = (
        (state.get("onFire") is True, "Feuer erkannt"),
        (state.get("inLava") is True or state.get("nearbyLava") is True, "Lava in der Nähe"),
        (state.get("airSupply") is not None and _at_most(state.get("airSupply"), 60), "Sauerstoff knapp"),
        (state.get("health") is not None and _at_most(state.get("health"), 6), "Gesundheit kritisch"),
    )
    for triggered, reason in checks:
        if triggered:
            return {"emergency": True, "reason": reason}
    return {"emergency": False, "reason": ""}


def _at_most(value, limit):
    try:
        return float(value) <= limit
    except (TypeError, ValueError):
        return False


def build_task_plan(state, progression):
    """Build a deterministic, bounded list of resource tasks from observed deficits."""
    emergency = emergency_status(state)
    if emergency["emergency"]:
        return {
            "status": "emergency_stop",
            "reason": emergency["reason"],
            "tasks": [],
            "execution_supported": False,
        }

    if not isinstance(progression, dict):
        progression = {}
    missing = progression.get("missing", [])
    if not isinstance(missing, list):
        missing = []

    tasks = []
    seen = set()
    for entry in missing:
        if not isinstance(entry, dict):
            continue
        item_id = entry.get("id")
        try:
            count = int(entry.get("missing", 0))
        except (TypeError, ValueError):
            continue
        if not isinstance(item_id, str) or not item_id.startswith("minecraft:") or count <= 0:
            continue
        if item_id in seen:
            continue
        seen.add(item_id)
        resource = RESOURCE_CATALOGUE.get(
            item_id,
            {"method": "acquire", "source": "observed_world", "label": "Ressource beschaffen"},
        )
        tasks.append({
            "item": item_id,
            "count": min(count, 4096),
            "method": resource["method"],
            "source": resource["source"],
            "label": resource["label"],
            "status": "planned",
        })

    tasks.sort(key=lambda task: (PRIORITY.get(task["item"], 100), task["item"]))
    return {
        "status": "ready" if tasks else "no_missing_resources",
        "reason": progression.get("goal", "Survival-Aufgabe prüfen"),
        "tasks": tasks[:12],
        "execution_supported": False,
    }
