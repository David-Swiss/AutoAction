"""Transparent survival/economy skill tree derived from observed game state.

Nodes are advisory unlocks; they never grant items or assume unseen progress.
"""

SKILL_NODES = {
    "survival_basics": {
        "label": "Survival-Grundlagen",
        "requires": [],
        "description": "Grundlegende Welt- und Inventarverwaltung",
    },
    "field_medic": {
        "label": "Versorgung",
        "requires": ["survival_basics"],
        "description": "Nahrungsreserve und sichere Heilpausen priorisieren",
    },
    "miner": {
        "label": "Bergbau",
        "requires": ["survival_basics"],
        "description": "Werkzeugwahl und Erz-Ressourcenplanung",
    },
    "combat_basics": {
        "label": "Mob-Kampf",
        "requires": ["survival_basics"],
        "description": "Feindliche Mobs erkennen, anvisieren und mit passender Waffe abwehren",
    },
    "combat_defense": {
        "label": "Verteidigung",
        "requires": ["combat_basics"],
        "description": "Schild, Rüstung und Rückzug gegen feindliche Mobs",
    },
    "economist": {
        "label": "Wirtschaft",
        "requires": ["survival_basics"],
        "description": "Kontostand, Auktionen und Shops untersuchen",
    },
    "trader": {
        "label": "Handel",
        "requires": ["economist"],
        "description": "Verkaufs- und Einkaufsangebote vergleichen",
    },
    "nether_explorer": {
        "label": "Nether-Erkundung",
        "requires": ["miner", "field_medic"],
        "description": "Nether-Ressourcen und sichere Reise vorbereiten",
    },
    "end_explorer": {
        "label": "End-Erkundung",
        "requires": ["nether_explorer", "combat_defense"],
        "description": "End-Progression vorbereiten",
    },
}


def evaluate_skill_tree(state, economy_mode="unknown", economy_features=None):
    """Return unlocked nodes and unmet requirements using only observed facts."""
    state = state if isinstance(state, dict) else {}
    inventory = state.get("inventory", [])
    ids = {entry.get("id") for entry in inventory if isinstance(entry, dict)}
    unlocked = {"survival_basics"}
    safe_food = 0
    for entry in inventory:
        if not isinstance(entry, dict) or not entry.get("edible"):
            continue
        try:
            safe_food += max(0, int(entry.get("count", 0)))
        except (TypeError, ValueError):
            continue
    if safe_food >= 8:
        unlocked.add("field_medic")
    if "minecraft:iron_pickaxe" in ids or "minecraft:diamond_pickaxe" in ids:
        unlocked.add("miner")
    armor = state.get("armor", [])
    has_armor = any(isinstance(entry, dict) and entry.get("id", "minecraft:air") != "minecraft:air"
                    for entry in armor)
    held = str(state.get("heldItem", ""))
    hotbar_weapons = any(
        isinstance(entry, dict) and int(entry.get("slot", 99)) < 9
        and any(weapon in str(entry.get("id", "")) for weapon in ("_sword", "_axe", "trident", "bow"))
        for entry in inventory
    )
    if hotbar_weapons or any(weapon in held for weapon in ("_sword", "_axe", "trident", "bow")):
        unlocked.add("combat_basics")
    if "minecraft:shield" in ids and has_armor:
        unlocked.add("combat_defense")
    if economy_mode == "economy":
        unlocked.add("economist")
    features = economy_features if isinstance(economy_features, dict) else {}
    if features.get("ah") == "available" and features.get("shop") == "available":
        unlocked.add("trader")
    if str(state.get("dimension", "")).endswith("the_nether"):
        if "miner" in unlocked and "field_medic" in unlocked:
            unlocked.add("nether_explorer")
    if str(state.get("dimension", "")).endswith("the_end"):
        if "nether_explorer" in unlocked and "combat_defense" in unlocked:
            unlocked.add("end_explorer")
    # Nodes whose prerequisites are not met are explicitly shown as locked.
    result = []
    for node_id, node in SKILL_NODES.items():
        missing = [required for required in node["requires"] if required not in unlocked]
        result.append({
            "id": node_id,
            "label": node["label"],
            "description": node["description"],
            "unlocked": node_id in unlocked,
            "missing": missing,
        })
    return {"unlocked": sorted(unlocked), "nodes": result}
