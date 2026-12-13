"""Deterministic recipe dependency planner for basic vanilla survival crafting.

This module plans material requirements only. It never clicks crafting or furnace GUIs.
"""
from collections import Counter
from math import ceil

CRAFTING_RECIPES = {
    "minecraft:oak_planks": (4, {"minecraft:oak_log": 1}),
    "minecraft:stick": (4, {"minecraft:oak_planks": 2}),
    "minecraft:crafting_table": (1, {"minecraft:oak_planks": 4}),
    "minecraft:wooden_pickaxe": (1, {
        "minecraft:oak_planks": 3, "minecraft:stick": 2,
    }),
    "minecraft:stone_pickaxe": (1, {
        "minecraft:cobblestone": 3, "minecraft:stick": 2,
    }),
    "minecraft:furnace": (1, {"minecraft:cobblestone": 8}),
    "minecraft:iron_pickaxe": (1, {
        "minecraft:iron_ingot": 3, "minecraft:stick": 2,
    }),
    "minecraft:shield": (1, {
        "minecraft:iron_ingot": 1, "minecraft:oak_planks": 6,
    }),
    "minecraft:bucket": (1, {"minecraft:iron_ingot": 3}),
    "minecraft:flint_and_steel": (1, {
        "minecraft:iron_ingot": 1, "minecraft:flint": 1,
    }),
}

SMELTING_RECIPES = {
    "minecraft:iron_ingot": {
        "inputs": {"minecraft:raw_iron": 1},
        "fuel": "minecraft:coal",
        "fuel_per_items": 8,
    },
    "minecraft:gold_ingot": {
        "inputs": {"minecraft:raw_gold": 1},
        "fuel": "minecraft:coal",
        "fuel_per_items": 8,
    },
    "minecraft:glass": {
        "inputs": {"minecraft:sand": 1},
        "fuel": "minecraft:coal",
        "fuel_per_items": 8,
    },
}


def _counts(inventory):
    result = Counter()
    if isinstance(inventory, dict):
        entries = inventory.items()
    elif isinstance(inventory, list):
        entries = ((entry.get("id"), entry.get("count", 0))
                   for entry in inventory if isinstance(entry, dict))
    else:
        entries = ()
    for item_id, count in entries:
        if not isinstance(item_id, str):
            continue
        try:
            amount = int(count)
        except (TypeError, ValueError):
            continue
        if amount > 0:
            result[item_id] += amount
    return result


def plan_crafting(target, amount, inventory):
    """Return ordered craft steps and missing raw materials for a target item."""
    if not isinstance(target, str) or not target.startswith("minecraft:"):
        raise ValueError("target must be a namespaced Minecraft item id")
    try:
        requested = int(amount)
    except (TypeError, ValueError):
        raise ValueError("amount must be a positive integer")
    if requested <= 0 or requested > 4096:
        raise ValueError("amount must be between 1 and 4096")

    available = _counts(inventory)
    missing = Counter()
    steps = []
    smelt_steps = []
    visiting = set()

    def ensure(item_id, quantity):
        if quantity <= 0:
            return
        used = min(available[item_id], quantity)
        available[item_id] -= used
        deficit = quantity - used
        if not deficit:
            return
        recipe = CRAFTING_RECIPES.get(item_id)
        if item_id in visiting:
            missing[item_id] += deficit
            return

        if recipe is not None:
            output_count, ingredients = recipe
            batches = ceil(deficit / output_count)
            visiting.add(item_id)
            for ingredient, ingredient_count in ingredients.items():
                ensure(ingredient, ingredient_count * batches)
            visiting.remove(item_id)
            existing_step = next((step for step in steps if step["item"] == item_id), None)
            if existing_step is None:
                steps.append({
                    "item": item_id,
                    "batches": batches,
                    "output": output_count * batches,
                    "ingredients": {
                        ingredient: ingredient_count * batches
                        for ingredient, ingredient_count in ingredients.items()
                    },
                })
            else:
                existing_step["batches"] += batches
                existing_step["output"] += output_count * batches
                for ingredient, ingredient_count in ingredients.items():
                    existing_step["ingredients"][ingredient] = (
                        existing_step["ingredients"].get(ingredient, 0)
                        + ingredient_count * batches)
            available[item_id] += output_count * batches - deficit
            return

        smelting = SMELTING_RECIPES.get(item_id)
        if smelting is None:
            missing[item_id] += deficit
            return
        batches = deficit
        visiting.add(item_id)
        for ingredient, ingredient_count in smelting["inputs"].items():
            ensure(ingredient, ingredient_count * batches)
        fuel_count = ceil(batches / smelting.get("fuel_per_items", 8))
        ensure(smelting["fuel"], fuel_count)
        ensure("minecraft:furnace", 1)
        visiting.remove(item_id)
        smelt_steps.append({
            "item": item_id,
            "batches": batches,
            "inputs": {
                ingredient: ingredient_count * batches
                for ingredient, ingredient_count in smelting["inputs"].items()
            },
            "fuel": smelting["fuel"],
            "fuel_count": fuel_count,
            "furnace_required": True,
        })
        available[item_id] += batches - deficit

    ensure(target, requested)
    return {
        "target": target,
        "requested": requested,
        "craft_steps": steps,
        "smelt_steps": smelt_steps,
        "missing_materials": [
            {"id": item_id, "count": count}
            for item_id, count in sorted(missing.items())
        ],
        "ready_to_craft": not missing,
        "execution_supported": False,
    }
