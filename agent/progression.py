"""Deterministic, observation-only survival progression planner.

This module never sends game actions. It derives the next broad milestone from
inventory item IDs and the currently observed dimension.
"""
from collections import Counter

def _inventory_counts(state):
    counts = Counter()
    inventory = state.get("inventory", [])
    if not isinstance(inventory, list):
        return counts
    for item in inventory:
        if not isinstance(item, dict):
            continue
        item_id = item.get("id")
        try:
            count = int(item.get("count", 0))
        except (TypeError, ValueError):
            continue
        if isinstance(item_id, str) and count > 0:
            counts[item_id] += count
    return counts


def _require(counts, item_id, amount, label):
    present = counts[item_id]
    return {
        "id": item_id,
        "label": label,
        "required": amount,
        "present": present,
        "missing": max(0, amount - present),
    }


def plan_progression(state):
    """Return a transparent next milestone based only on observed state."""
    if not isinstance(state, dict) or not state.get("inWorld"):
        return {"stage": "waiting", "goal": "Warten auf eine Welt", "missing": [], "ready": False}

    counts = _inventory_counts(state)
    dimension = str(state.get("dimension", "minecraft:overworld"))
    food = sum(value for item_id, value in counts.items()
               if item_id in {
                   "minecraft:bread", "minecraft:cooked_beef", "minecraft:cooked_porkchop",
                   "minecraft:cooked_chicken", "minecraft:cooked_mutton", "minecraft:cooked_rabbit",
                   "minecraft:baked_potato", "minecraft:carrot", "minecraft:golden_carrot",
                   "minecraft:apple", "minecraft:golden_apple", "minecraft:beetroot",
                   "minecraft:dried_kelp", "minecraft:cooked_cod", "minecraft:cooked_salmon",
               })

    if dimension.endswith("the_nether"):
        requirements = [
            _require(counts, "minecraft:blaze_rod", 6, "Blaze-Ruten"),
            _require(counts, "minecraft:ender_pearl", 12, "Enderperlen"),
        ]
        ready = all(entry["missing"] == 0 for entry in requirements)
        return {
            "stage": "nether_resources",
            "goal": "Ressourcen für die Enderaugen sammeln",
            "missing": [entry for entry in requirements if entry["missing"]],
            "ready": ready,
        }

    if dimension.endswith("the_end"):
        return {
            "stage": "end_dimension",
            "goal": "End-Dimension erkannt; keine automatische Kampfsteuerung aktiv",
            "missing": [],
            "ready": False,
        }

    eyes = counts["minecraft:ender_eye"]
    if eyes >= 12:
        return {
            "stage": "stronghold",
            "goal": "Enderaugen vorhanden – Stronghold und Portal müssen noch lokalisiert werden",
            "missing": [],
            "ready": True,
        }

    if counts["minecraft:obsidian"] >= 10 and counts["minecraft:flint_and_steel"] >= 1:
        requirements = [
            _require(counts, "minecraft:iron_pickaxe", 1, "Eisen-Spitzhacke"),
            _require(counts, "minecraft:bread", 8, "Nahrungsreserve (Brot-Äquivalent)"),
        ]
        ready = all(entry["missing"] == 0 for entry in requirements)
        return {
            "stage": "nether_preparation",
            "goal": "Ausrüstung und Vorräte für den Nether prüfen",
            "missing": [entry for entry in requirements if entry["missing"]],
            "ready": ready,
        }

    requirements = [
        _require(counts, "minecraft:iron_pickaxe", 1, "Eisen-Spitzhacke"),
        _require(counts, "minecraft:shield", 1, "Schild"),
        _require(counts, "minecraft:bread", 8, "Nahrungsreserve (Brot-Äquivalent)"),
        _require(counts, "minecraft:obsidian", 10, "Obsidian"),
        _require(counts, "minecraft:flint_and_steel", 1, "Feuerzeug"),
    ]
    return {
        "stage": "overworld_basics",
        "goal": "Grundausrüstung und Netherportal vorbereiten",
        "missing": [entry for entry in requirements if entry["missing"]],
        "ready": all(entry["missing"] == 0 for entry in requirements),
    }
