#!/usr/bin/env python3
"""AutoAction local agent: guarded decision loop with durable, local experience memory.

The agent uses guarded movement and hostile-mob combat inputs exposed by AgentBridge.
Economy commands are limited to read-only discovery; it does not buy auction/shop items.
"""
import argparse
import json
import os
import random
import re
import socket
import sqlite3
import time
import urllib.error
import urllib.request
from pathlib import Path
from progression import plan_progression
from pathfinding import plan_local_path, keys_for_step
from recipes import plan_crafting
from skills import evaluate_skill_tree
from challenge import ChallengeRunStore, build_challenge_plan
from economy import parse_price, target_rate_projection
from leaderboard import leaderboard_summary
from schematic import load_schematic

ALLOWED_KEYS = {"forward", "back", "left", "right", "jump", "sneak", "sprint", "use"}
BRIDGE_HOST = "127.0.0.1"
BRIDGE_PORT = 38761
MAX_ACTION_TICKS = 4
MAX_HEALTH_FOR_MOVEMENT = 6.0
MIN_AIR_SUPPLY = 60
KNOWLEDGE_FILE = Path(__file__).with_name("knowledge.json")


def request_bridge(token, payload, timeout=2.0):
    data = {"token": token, **payload}
    encoded = (json.dumps(data, separators=(",", ":")) + "\n").encode("utf-8")
    with socket.create_connection((BRIDGE_HOST, BRIDGE_PORT), timeout=timeout) as sock:
        sock.settimeout(timeout)
        sock.sendall(encoded)
        response = bytearray()
        while len(response) <= 8192:
            chunk = sock.recv(4096)
            if not chunk:
                break
            response.extend(chunk)
            if response.endswith(b"\n"):
                break
    if not response:
        return {"ok": False, "error": "empty_response"}
    try:
        parsed = json.loads(response.decode("utf-8").strip())
    except (UnicodeDecodeError, json.JSONDecodeError):
        return {"ok": False, "error": "invalid_response"}
    return parsed if isinstance(parsed, dict) else {"ok": False, "error": "invalid_response"}


def container_click_payload(state, slot, button=0):
    """Build a bounded click request for the currently observed container only."""
    menu = state.get("menu", {}) if isinstance(state, dict) else {}
    if not isinstance(menu, dict) or not menu.get("open"):
        raise ValueError("No container screen is currently open")
    try:
        container_id = int(menu.get("containerId", -1))
        slot_index = int(slot)
        mouse_button = int(button)
    except (TypeError, ValueError):
        raise ValueError("Invalid container click parameters")
    slots = menu.get("slots", [])
    if (container_id < 0 or not isinstance(slots, list) or not 0 <= slot_index < len(slots)
            or slot_index >= 128 or mouse_button not in (0, 1)):
        raise ValueError("Container slot or button is outside the allowed range")
    return {"type": "click_slot", "containerId": container_id,
            "slot": slot_index, "button": mouse_button}


def click_container_slot(token, state, slot, button=0):
    """Queue one ordinary left/right pickup click in the currently open menu."""
    return request_bridge(token, container_click_payload(state, slot, button))



def is_sell_menu(state):
    """Require a clearly named sell GUI so ordinary chests/shops are never auto-emptied."""
    menu = state.get("menu", {}) if isinstance(state, dict) else {}
    if not isinstance(menu, dict) or not menu.get("open"):
        return False
    title = str(menu.get("title", "")).lower()
    return any(term in title for term in ("sell", "verkauf", "verkaufen"))


DEFAULT_SELLABLE_ITEMS = {
    # Farm outputs only. Ores/ingots, food reserves, tools and building materials
    # require an explicit per-run allowlist and are never sold by default.
    "minecraft:pumpkin", "minecraft:melon", "minecraft:melon_slice",
    "minecraft:sugar_cane", "minecraft:cactus", "minecraft:bamboo",
    "minecraft:kelp", "minecraft:dried_kelp",
}


def sell_menu_transfer_plan(state, allowed_items=None):
    """Move only explicitly approved commodity stacks into an observed sell menu.

    Building blocks, tools, armor, food reserves and unknown items are never sold
    by default. Pass a deliberate item-ID allowlist to extend the commodity set.
    """
    menu = state.get("menu", {}) if isinstance(state, dict) else {}
    if not is_sell_menu(state):
        return []
    slots = menu.get("slots", [])
    if not isinstance(slots, list) or len(slots) < 63:
        return []
    container_size = len(slots) - 36
    if container_size < 27 or container_size % 9 != 0:
        return []
    targets = [
        row * 9 + col
        for row in range(1, max(1, container_size // 9 - 1))
        for col in range(2, 7)
        if row * 9 + col < container_size
    ]
    empty_targets = [i for i in targets if slots[i].get("item") in (None, "", "minecraft:air")]
    if not empty_targets:
        return []
    approved = DEFAULT_SELLABLE_ITEMS if allowed_items is None else set(allowed_items)
    if not all(isinstance(item, str) and item.startswith("minecraft:") for item in approved):
        raise ValueError("allowed_items must contain namespaced Minecraft item IDs")
    sources = []
    for i in range(container_size, min(container_size + 36, len(slots))):
        item = slots[i].get("item", "minecraft:air")
        if not item or item == "minecraft:air" or item not in approved:
            continue
        # Keep equipment and commonly used tools rather than accidentally selling them.
        if any(part in item for part in (
            "_sword", "_axe", "_pickaxe", "_shovel", "_hoe", "_helmet",
            "_chestplate", "_leggings", "_boots", "elytra", "shield",
            "totem_of_undying", "bow", "crossbow", "trident", "fishing_rod",
            "shears", "flint_and_steel", "diamond", "emerald", "netherite",
            "ancient_debris", "enchanted_book", "shulker_box", "ender_chest",
            "beacon", "dragon_egg", "nether_star"
        )):
            continue
        sources.append(i)
    return [(source, target) for source, target in zip(sources, empty_targets)]


def execute_sell_menu(token, state, delay=0.3):
    """Move eligible stacks to center slots, then close the container (ESC equivalent)."""
    menu = state.get("menu", {})
    plan = sell_menu_transfer_plan(state)
    if not menu.get("open") or not plan:
        return {"ok": False, "moved": 0, "error": "no_supported_sell_menu_or_items"}
    moved = 0
    # Bind every planned source slot to the exact item observed when the plan was made.
    # A changing inventory must never turn a safe farm-product plan into an unsafe transfer.
    initial_slots = menu.get("slots", [])
    planned_items = {source: initial_slots[source].get("item", "minecraft:air")
                     for source, _ in plan if source < len(initial_slots)}
    for source, target in plan:
        fresh = request_bridge(token, {"type": "observe"})
        current = fresh.get("state", {})
        current_menu = current.get("menu", {})
        if not current_menu.get("open") or current_menu.get("containerId") != menu.get("containerId"):
            return {"ok": False, "moved": moved, "error": "menu_changed"}
        current_slots = current_menu.get("slots", [])
        if source >= len(current_slots) or target >= len(current_slots):
            return {"ok": False, "moved": moved, "error": "menu_slots_changed"}
        expected_item = planned_items.get(source)
        current_item = current_slots[source].get("item", "minecraft:air")
        if expected_item not in DEFAULT_SELLABLE_ITEMS:
            return {"ok": False, "moved": moved, "error": "planned_item_not_allowlisted"}
        if current_item != expected_item:
            return {"ok": False, "moved": moved, "error": "source_item_changed"}
        if not expected_item or expected_item == "minecraft:air":
            continue
        for slot in (source, target):
            result = click_container_slot(token, current, slot)
            if not result.get("ok"):
                return {"ok": False, "moved": moved, "error": result.get("error", "click_failed")}
            time.sleep(max(0.2, min(1.0, delay)))
            fresh = request_bridge(token, {"type": "observe"})
            current = fresh.get("state", {})
        verified_menu = current.get("menu", {})
        verified_slots = verified_menu.get("slots", []) if verified_menu.get("open") else []
        if (not verified_menu.get("open")
                or verified_menu.get("containerId") != menu.get("containerId")
                or source >= len(verified_slots) or target >= len(verified_slots)
                or verified_slots[source].get("item") != "minecraft:air"
                or verified_slots[target].get("item") != expected_item):
            return {"ok": False, "moved": moved, "error": "transfer_not_verified_menu_left_open"}
        moved += 1
    result = request_bridge(token, {"type": "close_container", "containerId": menu.get("containerId")})
    if not result.get("ok"):
        return {"ok": False, "moved": moved, "error": result.get("error", "close_failed")}
    return {"ok": True, "moved": moved, "closed": True}

def load_knowledge():
    try:
        data = json.loads(KNOWLEDGE_FILE.read_text(encoding="utf-8"))
        return data if isinstance(data, dict) else {}
    except (OSError, json.JSONDecodeError):
        return {}


class ExperienceMemory:
    """Small local SQLite journal; it stores observations, not personal data."""
    def __init__(self, path):
        self.path = str(path)
        self.db = sqlite3.connect(self.path)
        self.db.execute("""
            CREATE TABLE IF NOT EXISTS experiences (
                id INTEGER PRIMARY KEY,
                created_at INTEGER NOT NULL,
                dimension TEXT NOT NULL,
                x REAL, y REAL, z REAL, health REAL,
                action TEXT NOT NULL,
                outcome TEXT NOT NULL
            )
        """)
        self.db.execute("""
            CREATE TABLE IF NOT EXISTS agent_state (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """)
        self.db.execute("""
            CREATE TABLE IF NOT EXISTS waypoints (
                name TEXT PRIMARY KEY,
                dimension TEXT NOT NULL,
                x REAL NOT NULL, y REAL NOT NULL, z REAL NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """)
        self.db.execute("""
            CREATE TABLE IF NOT EXISTS failures (
                id INTEGER PRIMARY KEY,
                created_at INTEGER NOT NULL,
                dimension TEXT NOT NULL,
                action TEXT NOT NULL,
                reason TEXT NOT NULL
            )
        """)
        self.db.execute("""
            CREATE TABLE IF NOT EXISTS server_economy (
                server_id TEXT PRIMARY KEY,
                mode TEXT NOT NULL,
                balance_message TEXT NOT NULL,
                checked_at INTEGER NOT NULL
            )
        """)
        self.db.execute("""
            CREATE TABLE IF NOT EXISTS server_features (
                server_id TEXT NOT NULL,
                feature TEXT NOT NULL,
                status TEXT NOT NULL,
                details TEXT NOT NULL,
                checked_at INTEGER NOT NULL,
                PRIMARY KEY(server_id, feature)
            )
        """)
        self.db.commit()

    def record(self, state, action, outcome):
        self.db.execute(
            "INSERT INTO experiences(created_at,dimension,x,y,z,health,action,outcome) VALUES(?,?,?,?,?,?,?,?)",
            (int(time.time()), str(state.get("dimension", "unknown")),
             state.get("x"), state.get("y"), state.get("z"), state.get("health"),
             json.dumps(action, separators=(",", ":")), outcome))
        self.db.commit()

    def summary(self, dimension, limit=8):
        rows = self.db.execute(
            "SELECT action,outcome FROM experiences WHERE dimension=? ORDER BY id DESC LIMIT ?",
            (str(dimension), limit)).fetchall()
        return [{"action": json.loads(a), "outcome": outcome} for a, outcome in rows]

    def save_task(self, task):
        """Persist the active high-level task so a restart can resume it."""
        encoded = json.dumps(task, separators=(",", ":"), ensure_ascii=False)
        self.db.execute(
            "INSERT INTO agent_state(key,value,updated_at) VALUES('active_task',?,?) "
            "ON CONFLICT(key) DO UPDATE SET value=excluded.value, updated_at=excluded.updated_at",
            (encoded, int(time.time())))
        self.db.commit()

    def load_task(self):
        row = self.db.execute(
            "SELECT value FROM agent_state WHERE key='active_task'").fetchone()
        if row is None:
            return None
        try:
            value = json.loads(row[0])
        except (TypeError, json.JSONDecodeError):
            return None
        return value if isinstance(value, dict) else None

    def clear_task(self):
        self.db.execute("DELETE FROM agent_state WHERE key='active_task'")
        self.db.commit()

    def record_observation(self, state):
        """Persist the latest observed state for session recovery and diagnostics."""
        encoded = json.dumps(state, separators=(",", ":"), ensure_ascii=False)
        self.db.execute(
            "INSERT INTO agent_state(key,value,updated_at) VALUES('last_observation',?,?) "
            "ON CONFLICT(key) DO UPDATE SET value=excluded.value, updated_at=excluded.updated_at",
            (encoded, int(time.time())))
        self.db.commit()

    def load_last_observation(self):
        row = self.db.execute(
            "SELECT value FROM agent_state WHERE key='last_observation'").fetchone()
        if row is None:
            return None
        try:
            value = json.loads(row[0])
        except (TypeError, json.JSONDecodeError):
            return None
        return value if isinstance(value, dict) else None

    def save_waypoint(self, name, dimension, x, y, z):
        """Upsert a named, dimension-aware waypoint without touching existing experience data."""
        clean_name = str(name).strip()
        if not clean_name or len(clean_name) > 64:
            raise ValueError("Waypoint name must contain 1 to 64 characters")
        if str(dimension) == "current":
            observation = self.load_last_observation() or {}
            dimension = observation.get("dimension", "unknown")
        self.db.execute(
            "INSERT INTO waypoints(name,dimension,x,y,z,updated_at) VALUES(?,?,?,?,?,?) "
            "ON CONFLICT(name) DO UPDATE SET dimension=excluded.dimension,x=excluded.x,"
            "y=excluded.y,z=excluded.z,updated_at=excluded.updated_at",
            (clean_name, str(dimension), float(x), float(y), float(z), int(time.time())))
        self.db.commit()

    def list_waypoints(self, dimension=None):
        if dimension is None:
            rows = self.db.execute(
                "SELECT name,dimension,x,y,z FROM waypoints ORDER BY name").fetchall()
        else:
            rows = self.db.execute(
                "SELECT name,dimension,x,y,z FROM waypoints WHERE dimension=? ORDER BY name",
                (str(dimension),)).fetchall()
        return [{"name": name, "dimension": dim, "x": x, "y": y, "z": z}
                for name, dim, x, y, z in rows]

    def record_failure(self, state, action, reason):
        """Record a suspected failure; it does not infer a cause beyond the supplied reason."""
        self.db.execute(
            "INSERT INTO failures(created_at,dimension,action,reason) VALUES(?,?,?,?)",
            (int(time.time()), str(state.get("dimension", "unknown")),
             json.dumps(action, separators=(",", ":")), str(reason)[:160]))
        self.db.commit()

    def failure_summary(self, dimension, limit=8):
        rows = self.db.execute(
            "SELECT action,reason FROM failures WHERE dimension=? ORDER BY id DESC LIMIT ?",
            (str(dimension), max(1, min(50, int(limit))))).fetchall()
        return [{"action": json.loads(action), "reason": reason} for action, reason in rows]

    def get_server_economy(self, server_id):
        row = self.db.execute(
            "SELECT mode,balance_message FROM server_economy WHERE server_id=?",
            (str(server_id),)).fetchone()
        return {"mode": row[0], "message": row[1]} if row else None

    def save_server_economy(self, server_id, mode, message):
        self.db.execute(
            "INSERT INTO server_economy(server_id,mode,balance_message,checked_at) VALUES(?,?,?,?) "
            "ON CONFLICT(server_id) DO UPDATE SET mode=excluded.mode,balance_message=excluded.balance_message,checked_at=excluded.checked_at",
            (str(server_id), str(mode), str(message)[:300], int(time.time())))
        self.db.commit()

    def get_server_feature(self, server_id, feature):
        row = self.db.execute(
            "SELECT status,details FROM server_features WHERE server_id=? AND feature=?",
            (str(server_id), str(feature))).fetchone()
        if not row:
            return None
        try:
            details = json.loads(row[1])
        except (TypeError, json.JSONDecodeError):
            details = {}
        return {"status": row[0], "details": details}

    def save_server_feature(self, server_id, feature, status, details):
        self.db.execute(
            "INSERT INTO server_features(server_id,feature,status,details,checked_at) VALUES(?,?,?,?,?) "
            "ON CONFLICT(server_id,feature) DO UPDATE SET status=excluded.status,"
            "details=excluded.details,checked_at=excluded.checked_at",
            (str(server_id), str(feature), str(status),
             json.dumps(details, ensure_ascii=False, separators=(",", ":"))[:32000], int(time.time())))
        self.db.commit()

    def server_feature_statuses(self, server_id):
        rows = self.db.execute(
            "SELECT feature,status FROM server_features WHERE server_id=?", (str(server_id),)).fetchall()
        return {feature: status for feature, status in rows}

    def close(self):
        self.db.close()


def validate_decision(value):
    if not isinstance(value, dict):
        return {"keys": [], "ticks": 1}
    raw_keys = value.get("keys", [])
    if not isinstance(raw_keys, list):
        raw_keys = []
    keys = []
    for key in raw_keys:
        if isinstance(key, str) and key in ALLOWED_KEYS and key not in keys:
            keys.append(key)
    # Never combine opposing directions.
    if "forward" in keys and "back" in keys:
        keys = [k for k in keys if k not in {"forward", "back"}]
    if "left" in keys and "right" in keys:
        keys = [k for k in keys if k not in {"left", "right"}]
    try:
        ticks = int(value.get("ticks", 1))
    except (TypeError, ValueError):
        ticks = 1
    return {"keys": keys, "ticks": max(1, min(MAX_ACTION_TICKS, ticks))}


def safe_fallback(state, previous_position=None):
    """Conservative fallback: stop when uncertain or in a potentially unsafe state."""
    try:
        health = float(state.get("health", 20))
        hunger = int(state.get("hunger", 20))
    except (TypeError, ValueError):
        return {"keys": [], "ticks": 1}
    if (health <= MAX_HEALTH_FOR_MOVEMENT or hunger <= 6
            or not state.get("onGround", False) or state.get("onFire", False)
            or state.get("playerNearby", False)):
        return {"keys": [], "ticks": 1}
    try:
        if int(state.get("airSupply", 300)) <= MIN_AIR_SUPPLY:
            return {"keys": [], "ticks": 1}
    except (TypeError, ValueError):
        return {"keys": [], "ticks": 1}
    pos = tuple(round(float(state.get(k, 0)), 1) for k in ("x", "y", "z"))
    if previous_position == pos:
        return {"keys": [], "ticks": 1}
    return {"keys": ["forward"], "ticks": 1}

def ask_local_model(ollama_url, model, state, knowledge, memories):
    system = (
        "Du bist der vorsichtige Bewegungsplaner einer Minecraft-Client-Mod. "
        "Du darfst ausschließlich kurze Bewegungsentscheidungen treffen. "
        "Keine Angriffe, kein Minen, keine Items, kein Crafting, kein Chat und keine Befehle. "
        "Nutze nearbyBlocks als relative Blockkarte: dx/dy/dz beziehen sich auf den Spieler. "
        "Gehe nicht in Lava, Flüssigkeiten, Feuer, feste Hindernisse oder unerkundete Abgründe. "
        "Ein kleiner Scan beweist niemals, dass ein längerer Weg sicher ist. "
        "Erfinde keine Weltinformationen. Bei Unsicherheit oder Gefahr: anhalten."
    )
    context = {
        "beobachtung": state,
        "spielwissen": knowledge.get("movement_safety", {}),
        "erfahrungen_dieser_dimension": memories,
        "ausgabeformat": {"keys": ["forward"], "ticks": 1},
        "erlaubte_tasten": sorted(ALLOWED_KEYS),
        "regeln": [
            "Prüfe nearbyBlocks vor jeder Bewegungsentscheidung; dx/dy/dz sind relative Positionen.",
            "Vermeide Lava, Feuer, Flüssigkeiten und erkennbare feste Hindernisse.",
            "Die lokale Blockkarte ist begrenzt; plane niemals einen langen Weg daraus.",
            "Nur keys und ticks zurückgeben.",
            "Maximal 4 Ticks pro Entscheidung.",
            "Bei niedriger Gesundheit, fehlendem Boden oder Unsicherheit anhalten.",
            "Bei Feuer, knappem Sauerstoff oder Spielern in unmittelbarer Nähe anhalten.",
            "Keine gegensätzlichen Richtungen gleichzeitig."
        ]
    }
    body = json.dumps({
        "model": model, "stream": False, "format": "json",
        "messages": [
            {"role": "system", "content": system},
            {"role": "user", "content": json.dumps(context, ensure_ascii=False)}
        ],
        "options": {"temperature": 0.15}
    }).encode("utf-8")
    req = urllib.request.Request(
        ollama_url.rstrip("/") + "/api/chat", data=body,
        headers={"Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(req, timeout=20) as response:
        result = json.loads(response.read().decode("utf-8"))
    content = result.get("message", {}).get("content", "{}")
    return validate_decision(json.loads(content))


def classify_economy_message(message):
    text = str(message or "").lower()
    if not text:
        return "unknown"
    money_terms = ("$", "€", "£", "coins", "coin", "balance", "geld", "money", "wallet", "kontostand")
    if any(term in text for term in money_terms) and re.search(r"\d", text):
        return "economy"
    no_economy_terms = ("unknown command", "unknown or incomplete", "incomplete command",
                        "unbekannter befehl", "befehl unbekannt", "command not found",
                        "you don't have permission", "keine berechtigung",
                        "not a valid command", "command does not exist")
    if any(term in text for term in no_economy_terms):
        return "no_economy"
    return "unknown"



def extract_price_text(lore_lines):
    """Return a visible currency/coin snippet without guessing a numeric value."""
    if not isinstance(lore_lines, list):
        return None
    pattern = re.compile(r"(?i)(?:[$€£]\s*\d[\d.,]*|\d[\d.,]*\s*(?:coins?|geld|[$€£]))")
    for line in lore_lines:
        match = pattern.search(str(line))
        if match:
            return match.group(0)[:48]
    return None


def market_prices_from_snapshot(details):
    """Extract conservative per-item prices from the last visibly observed AH snapshot."""
    if not isinstance(details, dict):
        return {}
    items = details.get("sampleItems", [])
    if not isinstance(items, list):
        return {}
    prices = {}
    for item in items:
        if not isinstance(item, dict):
            continue
        item_id = item.get("id")
        if not isinstance(item_id, str) or not item_id or item_id == "minecraft:air":
            continue
        price = parse_price(item.get("priceText"))
        if price is None:
            continue
        # Multiple visible listings: use the lowest observed ask, never an inferred price.
        if item_id not in prices or price < prices[item_id]:
            prices[item_id] = price
    return prices


def inspect_economy_command(token, server_id, command, memory, timeout=4.0):
    """Probe a read-only economy command and summarize its GUI without purchasing."""
    previous = request_bridge(token, {"type": "observe"}).get("state", {})
    previous_message = str(previous.get("balanceMessage", ""))
    queued = request_bridge(token, {"type": "server_command", "command": command})
    if not queued.get("ok"):
        result = {"status": "unknown", "details": {"error": queued.get("error", "command_rejected")}}
        memory.save_server_feature(server_id, command, result["status"], result["details"])
        return result
    deadline = time.monotonic() + max(1.0, min(8.0, timeout))
    details = {}
    status = "unknown"
    while time.monotonic() < deadline:
        time.sleep(0.4)
        observed = request_bridge(token, {"type": "observe"}).get("state", {})
        menu = observed.get("menu", {})
        if isinstance(menu, dict) and menu.get("open"):
            slots = menu.get("slots", [])
            items = []
            for slot in slots if isinstance(slots, list) else []:
                item_id = str(slot.get("item", "minecraft:air"))
                if item_id != "minecraft:air":
                    lore = slot.get("lore", []) if isinstance(slot.get("lore", []), list) else []
                    items.append({"slot": slot.get("slot"), "id": item_id,
                                  "name": str(slot.get("name", ""))[:80],
                                  "lore": [str(line)[:120] for line in lore[:8]],
                                  "priceText": extract_price_text(lore)})
                if len(items) >= 128:
                    break
            details = {"title": str(menu.get("title", ""))[:120], "menuType": str(menu.get("type", "")),
                       "sampleItems": items}
            if command == "baltop":
                details["leaderboard"] = leaderboard_summary(items)
            status = "available"
            request_bridge(token, {"type": "close_container", "containerId": menu.get("containerId")})
            time.sleep(0.5)
            break
        message = str(observed.get("balanceMessage", ""))
        if message and message != previous_message:
            details = {"response": message[:300]}
            lowered = message.lower()
            if any(term in lowered for term in ("unknown command", "unbekannter befehl", "command not found",
                                                  "not a valid command", "keine berechtigung")):
                status = "unavailable"
            else:
                status = "unknown"
            break
    memory.save_server_feature(server_id, command, status, details)
    return {"status": status, "details": details}


def mob_combat_decision(state, unlocked_skills):
    """Attack only nearby hostile Minecraft mobs; never target players or passive mobs."""
    if not state.get("mobCombatEnabled", False) or "combat_basics" not in set(unlocked_skills or []):
        return None
    if (state.get("playerNearby") or state.get("onFire") or not state.get("onGround", False)
            or float(state.get("health", 0) or 0) <= 8
            or int(state.get("hunger", 0) or 0) <= 6
            or int(state.get("airSupply", 300) or 0) <= MIN_AIR_SUPPLY):
        return None
    held = str(state.get("heldItem", ""))
    if not any(part in held for part in ("_sword", "_axe", "trident")):
        return None
    targets = state.get("nearbyEntities", [])
    candidates = [entity for entity in targets if isinstance(entity, dict)
                  and entity.get("kind") == "hostile" and entity.get("alive")
                  and 0 < float(entity.get("distance", 999)) <= 4.0]
    if not candidates:
        return None
    target = min(candidates, key=lambda entity: float(entity.get("distance", 999)))
    hostiles = [entity for entity in targets if isinstance(entity, dict)
                and entity.get("kind") == "hostile" and entity.get("alive")
                and 0 < float(entity.get("distance", 999)) <= 6.0]
    # Raise the shield when pressured by several mobs or when health is falling.
    if state.get("offhandItem") == "minecraft:shield" and (
            len(hostiles) >= 2 or float(state.get("health", 20)) <= 12):
        return {"keys": ["use"], "ticks": 2, "target": "defensive_block"}
    # Do not continue using a nearly broken weapon.
    selected_slot = state.get("selectedSlot", -1)
    for stack in state.get("inventory", []):
        if isinstance(stack, dict) and stack.get("slot") == selected_slot:
            if stack.get("damageable") and float(stack.get("durabilityPercent", 100)) <= 10:
                return None
    import math
    dx = float(target.get("x", 0)) - float(state.get("x", 0))
    dy = float(target.get("y", 0)) + 1.0 - (float(state.get("y", 0)) + 1.62)
    dz = float(target.get("z", 0)) - float(state.get("z", 0))
    horizontal = math.sqrt(dx * dx + dz * dz)
    yaw = math.degrees(math.atan2(dz, dx)) - 90.0
    pitch = -math.degrees(math.atan2(dy, max(horizontal, 0.001)))
    return {"keys": ["attack"], "ticks": 2, "yaw": yaw, "pitch": pitch,
            "target": str(target.get("id", "hostile"))}


def position_of(state):
    try:
        return tuple(round(float(state[k]), 2) for k in ("x", "y", "z"))
    except (KeyError, TypeError, ValueError):
        return None



def aggregate_inventory(inventory):
    """Aggregate observed inventory stacks by registry item ID."""
    if not isinstance(inventory, list):
        return {}
    totals = {}
    for stack in inventory:
        if not isinstance(stack, dict):
            continue
        item_id, count = stack.get("id"), stack.get("count")
        if not isinstance(item_id, str) or not item_id or isinstance(count, bool):
            continue
        try:
            count = int(count)
        except (TypeError, ValueError, OverflowError):
            continue
        if count <= 0 or count > 100_000:
            continue
        totals[item_id] = min(100_000, totals.get(item_id, 0) + count)
    return totals

def challenge_plan_signature(plan):
    """Compact signature to log only meaningful challenge-plan changes."""
    return (
        plan.get("farm"),
        tuple((row.get("item"), row.get("required"), row.get("available"), row.get("missing"))
              for row in plan.get("required_materials", {}).get("materials", [])),
        plan.get("balance_progress", {}).get("progress_percent")
        if isinstance(plan.get("balance_progress"), dict) else None,
    )
def main():
    parser = argparse.ArgumentParser(description="AutoAction local AI agent")
    parser.add_argument("--token-file", required=True)
    parser.add_argument("--model", default=os.environ.get("AUTOACTION_MODEL", "qwen2.5:3b"))
    parser.add_argument("--ollama-url", default="http://127.0.0.1:11434")
    parser.add_argument("--interval", type=float, default=1.0)
    parser.add_argument("--goal", nargs=3, type=float, metavar=("X", "Y", "Z"),
                        help="World coordinates for local A* navigation (saved for restart)")
    parser.add_argument("--clear-task", action="store_true",
                        help="Forget the saved navigation task")
    parser.add_argument("--save-waypoint", nargs=4, metavar=("NAME", "X", "Y", "Z"),
                        help="Save a named waypoint in the local SQLite memory")
    parser.add_argument("--list-waypoints", action="store_true",
                        help="List saved waypoints")
    parser.add_argument("--plan-craft", nargs=2, metavar=("ITEM_ID", "COUNT"),
                        help="Print a deterministic recipe/material plan; does not execute crafting")
    parser.add_argument("--memory-file", default=None)
    parser.add_argument("--auto-sell", action="store_true", help="Auto-sell items when a chest-style sell menu is opened")
    parser.add_argument("--challenge-farm", help="Farm name fixed by the player for read-only balance/material monitoring")
    parser.add_argument("--challenge-schematic", help="Sponge .schem v2/v3 file for the selected farm")
    parser.add_argument("--challenge-db", default=None, help="SQLite file for the local economy challenge journal")
    parser.add_argument("--challenge-target", default="10B",
                        help="Balance target for the selected farm challenge (default: 10B)")
    args = parser.parse_args()
    if bool(args.challenge_farm) != bool(args.challenge_schematic):
        parser.error("--challenge-farm and --challenge-schematic must be used together")

    token_path = Path(args.token_file).expanduser()
    token = token_path.read_text(encoding="utf-8").strip()
    if not token:
        raise SystemExit("Die AutoAction-Token-Datei ist leer.")
    memory_path = Path(args.memory_file).expanduser() if args.memory_file else token_path.with_name("autoaction-agent-memory.sqlite")
    memory = ExperienceMemory(memory_path)
    challenge_store = None
    challenge_run_id = None
    challenge_schematic = None
    challenge_last_signature = None
    if args.challenge_farm:
        try:
            challenge_schematic = load_schematic(args.challenge_schematic)
            challenge_db = Path(args.challenge_db).expanduser() if args.challenge_db else token_path.with_name("autoaction-challenge.sqlite")
            challenge_store = ChallengeRunStore(challenge_db)
            challenge_run_id = challenge_store.start_or_resume_run(args.challenge_farm)
            print(f"[Challenge {args.challenge_target}] Monitor gestartet. Festgelegte Farm: {args.challenge_farm}")
            print(f"[Challenge] Schematic: {args.challenge_schematic} | Journal: {challenge_db}")
            print("[Challenge] Nur Beobachtung und Planung; keine Käufe, Verkäufe oder Bauaktionen.")
        except (OSError, ValueError) as exc:
            memory.close()
            if challenge_store:
                challenge_store.close()
            raise SystemExit(f"Challenge konnte nicht gestartet werden: {exc}")
    if args.save_waypoint:
        name, x, y, z = args.save_waypoint
        memory.save_waypoint(name, "current", float(x), float(y), float(z))
        print("Waypoint gespeichert:", name, x, y, z)
    if args.list_waypoints:
        for waypoint in memory.list_waypoints():
            print("Waypoint:", waypoint)
        if not memory.list_waypoints():
            print("Keine gespeicherten Waypoints.")
        memory.close()
        return
    if args.plan_craft:
        item_id, count = args.plan_craft
        try:
            last_state = memory.load_last_observation() or {}
            plan = plan_crafting(item_id, count, last_state.get("inventory", []))
        except ValueError as exc:
            memory.close()
            raise SystemExit(str(exc))
        print(json.dumps(plan, ensure_ascii=False, indent=2))
        memory.close()
        return
    if args.clear_task:
        memory.clear_task()
    if args.goal:
        memory.save_task({"type": "navigate", "goal": [float(v) for v in args.goal]})
    saved_task = memory.load_task()
    active_goal = None
    if isinstance(saved_task, dict) and saved_task.get("type") == "navigate":
        raw_goal = saved_task.get("goal")
        if isinstance(raw_goal, list) and len(raw_goal) == 3:
            try:
                active_goal = tuple(float(v) for v in raw_goal)
            except (TypeError, ValueError):
                active_goal = None
    knowledge = load_knowledge()
    previous_position = None
    previous_state = None
    previous_action = {"keys": [], "ticks": 1}
    last_model_error = 0.0
    last_progress_signature = None
    pending_balance_server = None
    pending_balance_since = 0.0
    pending_balance_previous_message = ""
    last_skill_status = ""
    last_economy_status = ""

    print("AutoAction Agent gestartet. STRG+C beendet ihn.")
    print("Lokale Erfahrungsdaten:", memory_path)
    if active_goal:
        print("Gespeicherte A*-Aufgabe fortsetzen. Ziel:", active_goal)
    else:
        print("Keine gespeicherte Navigationsaufgabe. Der Agent verwendet den lokalen Bewegungsplaner.")
    try:
        while True:
            try:
                observation = request_bridge(token, {"type": "observe"})
            except OSError as exc:
                print("Warte auf Minecraft-Bridge:", exc)
                time.sleep(2)
                continue
            if not observation.get("ok"):
                print("Bridge:", observation.get("error", "unbekannter Fehler"))
                time.sleep(2)
                continue
            state = observation.get("state", {})
            if isinstance(state, dict) and state.get("inWorld"):
                memory.record_observation(state)
            if state.get("autoSellEnabled", False) and is_sell_menu(state):
                print("[AutoSell]", execute_sell_menu(token, state))
                time.sleep(max(0.5, min(5.0, args.interval)))
                continue
            if not state.get("inWorld"):
                previous_state = None
                previous_position = None
                pending_balance_server = None
                time.sleep(1)
                continue

            server_id = str(state.get("serverId") or state.get("dimension", "unknown"))
            economy_assistant_enabled = bool(state.get("economyAssistantEnabled", False))
            if economy_assistant_enabled:
                profile = memory.get_server_economy(server_id)
                if profile is None:
                    now = time.monotonic()
                    if pending_balance_server != server_id:
                        request_bridge(token, {"type": "check_balance"})
                        pending_balance_server = server_id
                        pending_balance_since = now
                        pending_balance_previous_message = str(state.get("balanceMessage", ""))
                        print(f"[Wirtschaft] Economy Assistant aktiv; /bal wird auf {server_id} geprüft.")
                    message = str(state.get("balanceMessage", ""))
                    mode = classify_economy_message(message) if message and message != pending_balance_previous_message else "unknown"
                    if mode == "unknown" and now - pending_balance_since < 12:
                        time.sleep(1)
                        continue
                    memory.save_server_economy(server_id, mode, message)
                    profile = {"mode": mode, "message": message}
                    print(f"[Wirtschaft] Modus für {server_id}: {mode} | Antwort: {message or 'keine eindeutige Antwort'}")
                    pending_balance_server = None
                feature_status = memory.server_feature_statuses(server_id)
                for command in ("ah", "shop", "baltop"):
                    if command not in feature_status:
                        result = inspect_economy_command(token, server_id, command, memory)
                        feature_status[command] = result["status"]
                        print(f"[Economy] /{command}: {result['status']} {result['details']}")
                if profile["mode"] != "economy" and any(
                        feature_status.get(command) == "available" for command in ("ah", "shop")):
                    memory.save_server_economy(server_id, "economy", profile["message"])
                    profile = {"mode": "economy", "message": profile["message"]}
            else:
                # No balance or market commands are sent while the Economy Assistant is off.
                profile = {"mode": "disabled", "message": ""}
                feature_status = {}
                pending_balance_server = None

            state["economyMode"] = profile["mode"]
            state["economyBalanceMessage"] = profile["message"]
            state["economyFeatures"] = feature_status
            if challenge_store is not None and challenge_schematic is not None:
                observed_balance = state.get("balanceMessage") or profile.get("message") or ""
                parsed_balance = parse_price(observed_balance)
                previous_run = challenge_store.get_run(challenge_run_id)
                if parsed_balance is not None and (
                        previous_run is None or previous_run.get("latest_balance") != str(parsed_balance)):
                    challenge_store.record_event(challenge_run_id, "balance", observed_balance,
                                                  {"source": "visible_balance_message"})
                inventory = aggregate_inventory(state.get("inventory", []))
                ah_snapshot = memory.get_server_feature(server_id, "ah")
                observed_prices = market_prices_from_snapshot(
                    ah_snapshot.get("details", {}) if ah_snapshot and ah_snapshot.get("status") == "available" else {})
                challenge_plan = build_challenge_plan(
                    args.challenge_farm, challenge_schematic, inventory,
                    market_prices=observed_prices,
                    balance=observed_balance if parsed_balance is not None else None,
                    target_balance=args.challenge_target)
                signature = challenge_plan_signature(challenge_plan)
                if signature != challenge_last_signature:
                    missing = challenge_plan["missing_materials"]
                    missing_text = ", ".join(
                        f'{row["item"]}: {row["missing"]}' for row in missing[:12]
                    ) or "keine fehlenden Materialien erkannt"
                    progress = challenge_plan.get("balance_progress") or {}
                    percent = progress.get("progress_percent", "unbekannt")
                    target_rate = (target_rate_projection(
                        observed_balance, args.challenge_target, 7)
                        if parsed_balance is not None else None)
                    print(f'[Challenge {args.challenge_target}] {args.challenge_farm} | '
                          f'Fehlend: {missing_text} | Fortschritt: {percent}%')
                    if target_rate:
                        print(f'[{args.challenge_target}/7T] Erforderlich: '
                              f'{target_rate["required_per_day"]} Coins/Tag '
                              f'({target_rate["required_per_hour"]}/h); keine Einnahmenprognose.')
                    else:
                        print('[Challenge] Kontostand nicht eindeutig lesbar; Zielrate bleibt offen.')
                    challenge_last_signature = signature
            economy_status = (f'Modus: {profile["mode"]} | AH: {feature_status.get("ah", "offen")} '
                              f'| Shop: {feature_status.get("shop", "offen")} '
                              f'| Baltop: {feature_status.get("baltop", "offen")}')
            if economy_status != last_economy_status:
                request_bridge(token, {"type": "economy_status", "summary": economy_status[:160]})
                last_economy_status = economy_status

            skill_tree = evaluate_skill_tree(state, profile["mode"], feature_status)
            state["unlockedSkills"] = skill_tree["unlocked"]
            if state.get("skillTreeEnabled", False):
                labels = [node["label"] for node in skill_tree["nodes"] if node["unlocked"]]
                skill_status = f'{len(labels)} aktiv: ' + ", ".join(labels[:5])
            else:
                skill_status = "Skill Tree deaktiviert"
            if skill_status != last_skill_status:
                request_bridge(token, {"type": "skill_status", "summary": skill_status[:160]})
                last_skill_status = skill_status
            progression = plan_progression(state)
            progress_signature = (
                profile["mode"],
                progression["stage"],
                tuple((entry["id"], entry["missing"]) for entry in progression["missing"]),
                progression["ready"],
                tuple(skill_tree["unlocked"]),
                tuple(sorted(feature_status.items())),
                bool(state.get("skillTreeEnabled", False)),
                bool(state.get("mobCombatEnabled", False)),
                bool(state.get("economyAssistantEnabled", False)),
            )
            if progress_signature != last_progress_signature:
                missing_text = ", ".join(
                    f'{entry["label"]}: {entry["missing"]} fehlen'
                    for entry in progression["missing"]
                ) or "keine fehlenden Inventar-Voraussetzungen erkannt"
                print(f'[Fortschritt] {progression["goal"]} | {missing_text} | Strategie: {progression.get("strategy", "survival")} | Fokus: {progression.get("economyFocus", "-")}')
                if state.get("skillTreeEnabled", False):
                    print("[Skill-Tree] Freigeschaltet:", ", ".join(skill_tree["unlocked"]))
                last_progress_signature = progress_signature

            current_position = position_of(state)
            if previous_state is not None:
                moved = (current_position is not None and previous_position is not None
                         and current_position != previous_position)
                outcome = "movement_observed" if moved else "no_movement_observed"
                memory.record(previous_state, previous_action, outcome)
                if previous_action.get("keys") and not moved:
                    memory.record_failure(previous_state, previous_action,
                                          "no_movement_observed; possible obstruction or blocked action")

            decision = mob_combat_decision(state, skill_tree["unlocked"]) or {"keys": [], "ticks": 1}
            if decision.get("target"):
                pass
            elif not state.get("autoWalkEnabled", False):
                decision = {"keys": [], "ticks": 1}
            elif active_goal:
                local_path = plan_local_path(state, active_goal)
                if len(local_path) >= 2:
                    decision = {"keys": keys_for_step(state, local_path[1]), "ticks": 4}
                else:
                    decision = {"keys": [], "ticks": 1}
            else:
                try:
                    memories = memory.summary(state.get("dimension", "unknown"))
                    decision = ask_local_model(args.ollama_url, args.model, state, knowledge, memories)
                    last_model_error = 0.0
                except (OSError, ValueError, KeyError, TypeError, urllib.error.URLError) as exc:
                    now = time.monotonic()
                    if now - last_model_error > 10:
                        print("Lokales Modell nicht verfügbar; Agent hält an:", exc)
                        last_model_error = now
                    decision = {"keys": [], "ticks": 1}

            try:
                health = float(state.get("health", 0))
            except (TypeError, ValueError):
                health = 0
            try:
                hunger = int(state.get("hunger", 20))
            except (TypeError, ValueError):
                hunger = 0
            if (health <= MAX_HEALTH_FOR_MOVEMENT or hunger <= 6
                    or not state.get("onGround", False) or state.get("onFire", False)
                    or state.get("playerNearby", False)):
                decision = {"keys": [], "ticks": 1}
            try:
                if int(state.get("airSupply", 300)) <= MIN_AIR_SUPPLY:
                    decision = {"keys": [], "ticks": 1}
            except (TypeError, ValueError):
                decision = {"keys": [], "ticks": 1}

            action_name = decision.get("target") or (" + ".join(decision.get("keys", [])) if decision.get("keys") else "Warten / Beobachten")
            if decision.get("target"):
                reason = "Feindliches Mob-Ziel in Reichweite; Zieltyp, Abstand und Ausrüstung geprüft."
            elif profile["mode"] == "economy":
                reason = progression.get("economyFocus", "Bestätigte Economy-Daten prüfen.")
            else:
                reason = "Survival-Fortschritt prüfen: " + progression.get("goal", "Situation beobachten.")
            dashboard_status = {
                "mode": profile["mode"],
                "step": (f"Challenge {args.challenge_target}: {args.challenge_farm}" if challenge_store is not None else progression.get("goal", "Welt beobachten")),
                "action": action_name,
                "reason": (f"Farm-Plan überwachen; Inventar prüfen. {reason}" if challenge_store is not None else reason),
                "balance": profile.get("message") or state.get("balanceMessage") or "Noch nicht verfügbar",
                "ah": feature_status.get("ah", "not_checked"),
                "shop": feature_status.get("shop", "not_checked"),
                "baltop": feature_status.get("baltop", "not_checked"),
                "leaderboard": (memory.get_server_feature(server_id, "baltop") or {}).get("details", {}).get("leaderboard", {}),
            }
            try:
                request_bridge(token, {"type": "agent_status", "status": dashboard_status})
            except OSError:
                pass

            action_payload = {"type": "action", "keys": decision["keys"], "ticks": decision["ticks"]}
            if "yaw" in decision and "pitch" in decision:
                action_payload.update({"yaw": decision["yaw"], "pitch": decision["pitch"]})
            result = request_bridge(token, action_payload)
            if result.get("ok"):
                print("KI:", decision["keys"] or ["STOP"], "|", decision["ticks"], "Ticks",
                      "| Ziel:", decision.get("target", "-"))
                previous_action = decision
                previous_state = state
                previous_position = current_position
            else:
                print("Aktion abgelehnt:", result.get("error", "unbekannt"))
                previous_state = None
            time.sleep(max(0.5, min(5.0, args.interval)))
    except KeyboardInterrupt:
        print("\nAgent wird gestoppt.")
    finally:
        try:
            request_bridge(token, {"type": "action", "keys": [], "ticks": 1})
        except OSError:
            pass
        memory.close()
        if challenge_store is not None:
            challenge_store.close()


if __name__ == "__main__":
    main()
