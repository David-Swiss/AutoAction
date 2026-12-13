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


def _plan_survival_progression(state):
    """Return a transparent next survival milestone based only on observed state."""
    if not isinstance(state, dict) or not state.get("inWorld"):
        return {"stage": "waiting", "goal": "Warten auf eine Welt", "missing": [], "ready": False}

    counts = _inventory_counts(state)
    dimension = str(state.get("dimension", "minecraft:overworld"))
    unsafe_food = {
        "minecraft:rotten_flesh", "minecraft:poisonous_potato", "minecraft:spider_eye",
        "minecraft:fermented_spider_eye", "minecraft:pufferfish", "minecraft:suspicious_stew",
        "minecraft:chorus_fruit",
    }
    food = 0
    observed_inventory = state.get("inventory", [])
    if not isinstance(observed_inventory, list):
        observed_inventory = []
    for stack in observed_inventory:
        if not isinstance(stack, dict) or not stack.get("edible", False):
            continue
        if stack.get("id") in unsafe_food:
            continue
        try:
            food += max(0, int(stack.get("count", 0)))
        except (TypeError, ValueError):
            pass

    food_requirement = {
        "id": "minecraft:any_safe_food",
        "label": "Essbare Nahrungsreserve",
        "required": 8,
        "present": food,
        "missing": max(0, 8 - food),
    }

    if dimension.endswith("the_nether"):
        effective_blaze_powder = (
            counts["minecraft:blaze_powder"] + counts["minecraft:blaze_rod"] * 2
        )
        blaze_powder_requirement = {
            "id": "minecraft:blaze_powder",
            "label": "Blazepulver (inklusive noch nicht verarbeiteter Ruten)",
            "required": 12,
            "present": effective_blaze_powder,
            "missing": max(0, 12 - effective_blaze_powder),
        }
        requirements = [
            blaze_powder_requirement,
            _require(counts, "minecraft:ender_pearl", 12, "Enderperlen"),
            food_requirement,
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
            food_requirement,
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
        food_requirement,
        _require(counts, "minecraft:obsidian", 10, "Obsidian"),
        _require(counts, "minecraft:flint_and_steel", 1, "Feuerzeug"),
    ]
    return {
        "stage": "overworld_basics",
        "goal": "Grundausrüstung und Netherportal vorbereiten",
        "missing": [entry for entry in requirements if entry["missing"]],
        "ready": all(entry["missing"] == 0 for entry in requirements),
    }



def plan_progression(state):
    """Combine survival milestones with a server-specific, evidence-based economy focus."""
    plan = _plan_survival_progression(state)
    if not isinstance(state, dict) or not state.get("inWorld"):
        return plan
    if state.get("economyMode") != "economy":
        plan["strategy"] = "survival"
        plan["economyFocus"] = "no confirmed money system"
        return plan
    features = state.get("economyFeatures", {})
    if not isinstance(features, dict):
        features = {}
    discovered = [name for name in ("ah", "shop", "baltop") if features.get(name) == "available"]
    pending = [name for name in ("ah", "shop", "baltop") if name not in features]
    if "ah" in discovered and "shop" in discovered:
        focus = "compare observed market and shop information before choosing resources to gather"
        if pending:
            focus += "; inspect remaining read-only interfaces: " + ", ".join("/" + name for name in pending)
    elif pending:
        focus = "inspect read-only server markets: " + ", ".join("/" + name for name in pending)
    elif discovered:
        focus = "use confirmed economy interfaces; do not assume unobserved prices"
    else:
        focus = "economy detected but market interfaces are unconfirmed; continue safe survival"
    plan["strategy"] = "economy"
    plan["economyFocus"] = focus
    plan["marketInterfaces"] = {name: features.get(name, "not_checked")
                                for name in ("ah", "shop", "baltop")}
    return plan
