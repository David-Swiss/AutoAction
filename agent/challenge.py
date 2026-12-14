"""User-directed 1B challenge planning and local run journal.

Plans only for the farm explicitly selected by the player. No block placement,
inventory movement, server commands, purchases, or sales are executed here.
"""
from __future__ import annotations
import json
import sqlite3
import time
from decimal import Decimal
from pathlib import Path
from typing import Any

from economy import challenge_progress, parse_price
from schematic import material_plan

MAX_ITEMS = 100_000
MAX_NAME_LENGTH = 96


class ChallengePlanError(ValueError):
    """Invalid or ambiguous challenge input."""


def _clean_name(value: Any, label: str) -> str:
    if not isinstance(value, str):
        raise ChallengePlanError(f"{label} muss Text sein.")
    value = value.strip()
    if not value or len(value) > MAX_NAME_LENGTH:
        raise ChallengePlanError(f"{label} muss 1 bis {MAX_NAME_LENGTH} Zeichen enthalten.")
    return value


def _clean_counts(values: Any, label: str) -> dict[str, int]:
    if not isinstance(values, dict):
        raise ChallengePlanError(f"{label} muss eine Item-ID/Mengen-Zuordnung sein.")
    cleaned = {}
    for item, amount in values.items():
        key = _clean_name(item, f"{label}: Item-ID")
        if isinstance(amount, bool):
            raise ChallengePlanError(f"Ungültige Menge für {key}.")
        try:
            count = int(amount)
        except (TypeError, ValueError, OverflowError):
            raise ChallengePlanError(f"Ungültige Menge für {key}.") from None
        if count < 0 or count > MAX_ITEMS or str(count) != str(amount).strip():
            raise ChallengePlanError(f"Menge für {key} muss zwischen 0 und {MAX_ITEMS} liegen.")
        cleaned[key] = count
    return cleaned


def build_challenge_plan(farm_name: str, schematic: dict,
                         inventory: dict[str, int] | None = None,
                         market_prices: dict[str, Any] | None = None,
                         balance: Any = None, target_balance: Any = "1B") -> dict:
    """Plan materials and visible-price estimates for the exact user-selected farm."""
    farm = _clean_name(farm_name, "Farmname")
    if not isinstance(schematic, dict) or not isinstance(schematic.get("materials"), dict):
        raise ChallengePlanError("Die Farm-Schematic enthält keine gültige Materialliste.")
    required = _clean_counts(schematic["materials"], "Schematic")
    available = _clean_counts(inventory or {}, "Inventar")
    prices = market_prices or {}
    if not isinstance(prices, dict):
        raise ChallengePlanError("Marktpreise müssen als Item-ID/Preis-Zuordnung vorliegen.")

    materials = material_plan({"materials": required}, available)
    estimates, unknown, total = [], [], Decimal("0")
    for row in materials["materials"]:
        missing = row["missing"]
        if not missing:
            continue
        unit_price = parse_price(prices.get(row["item"]))
        if unit_price is None:
            unknown.append(row["item"])
            estimates.append({"item": row["item"], "missing": missing,
                              "visible_unit_price": None, "estimated_cost": None})
        else:
            cost = unit_price * missing
            total += cost
            estimates.append({"item": row["item"], "missing": missing,
                              "visible_unit_price": str(unit_price),
                              "estimated_cost": str(cost)})
    return {
        "farm": farm, "farm_locked": True, "schematic_size": schematic.get("size"),
        "required_materials": materials,
        "missing_materials": [r for r in materials["materials"] if r["missing"] > 0],
        "market_estimates": estimates, "estimated_known_cost": str(total),
        "unknown_price_items": unknown, "cost_estimate_complete": not unknown,
        "balance_progress": challenge_progress(balance, target_balance) if balance is not None else None,
        "next_steps": [
            "Fehlende Materialien und Mengen prüfen",
            "Unbekannte Preise manuell ergänzen",
            "Bauplan und Serverregeln vor dem Bauen bestätigen",
            "Ertrag und Kosten nach jedem Durchlauf dokumentieren",
        ],
        "execution_supported": False,
    }


class ChallengeRunStore:
    """SQLite journal for the chosen farm and player-confirmed observations."""
    def __init__(self, path: str | Path):
        self.db = sqlite3.connect(str(path))
        self.db.execute("PRAGMA foreign_keys = ON")
        self.db.execute("""CREATE TABLE IF NOT EXISTS challenge_runs (
            id INTEGER PRIMARY KEY, started_at INTEGER NOT NULL, farm_name TEXT NOT NULL,
            status TEXT NOT NULL, initial_balance TEXT, latest_balance TEXT,
            total_revenue TEXT NOT NULL DEFAULT '0', total_cost TEXT NOT NULL DEFAULT '0')""")
        self.db.execute("""CREATE TABLE IF NOT EXISTS challenge_events (
            id INTEGER PRIMARY KEY, run_id INTEGER NOT NULL REFERENCES challenge_runs(id),
            created_at INTEGER NOT NULL, event_type TEXT NOT NULL, amount TEXT, details TEXT NOT NULL)""")
        self.db.commit()

    def start_run(self, farm_name: str, balance: Any = None) -> int:
        farm = _clean_name(farm_name, "Farmname")
        parsed = parse_price(balance) if balance is not None else None
        if balance is not None and parsed is None:
            raise ChallengePlanError("Startguthaben ist ungültig.")
        cur = self.db.execute(
            "INSERT INTO challenge_runs(started_at,farm_name,status,initial_balance,latest_balance) VALUES(?,?,?,?,?)",
            (int(time.time()), farm, "planning", str(parsed) if parsed is not None else None,
             str(parsed) if parsed is not None else None))
        self.db.commit()
        return int(cur.lastrowid)

    def start_or_resume_run(self, farm_name: str, balance: Any = None) -> int:
        """Resume the latest active run for this exact farm, otherwise create one."""
        farm = _clean_name(farm_name, "Farmname")
        row = self.db.execute(
            "SELECT id FROM challenge_runs WHERE farm_name=? AND status='active' "
            "ORDER BY started_at DESC, id DESC LIMIT 1", (farm,)
        ).fetchone()
        if row is not None:
            return int(row[0])
        parsed = parse_price(balance) if balance is not None else None
        if balance is not None and parsed is None:
            raise ChallengePlanError("Startguthaben ist ungültig.")
        cursor = self.db.execute(
            "INSERT INTO challenge_runs(started_at,farm_name,status,initial_balance,latest_balance) "
            "VALUES(?,?,?,?,?)",
            (int(time.time()), farm, "active",
             str(parsed) if parsed is not None else None,
             str(parsed) if parsed is not None else None),
        )
        self.db.commit()
        return int(cursor.lastrowid)

    def record_event(self, run_id: int, event_type: str, amount: Any = None,
                     details: dict | None = None) -> None:
        if isinstance(run_id, bool) or not isinstance(run_id, int) or run_id <= 0:
            raise ChallengePlanError("Ungültige Run-ID.")
        kind = _clean_name(event_type, "Ereignistyp")
        if kind not in {"balance", "revenue", "cost", "note", "farm_output"}:
            raise ChallengePlanError("Nicht unterstützter Ereignistyp.")
        if kind in {"balance", "revenue", "cost"} and amount is None:
            raise ChallengePlanError("Für Guthaben, Einnahmen und Kosten ist ein Betrag erforderlich.")
        parsed = parse_price(amount) if amount is not None else None
        if amount is not None and parsed is None:
            raise ChallengePlanError("Ereignisbetrag ist ungültig.")
        if not isinstance(details or {}, dict):
            raise ChallengePlanError("Ereignisdetails müssen ein Objekt sein.")
        encoded = json.dumps(details or {}, ensure_ascii=False, separators=(",", ":"))
        exists = self.db.execute("SELECT 1 FROM challenge_runs WHERE id=?", (run_id,)).fetchone()
        if exists is None:
            raise ChallengePlanError("Der angegebene Challenge-Run existiert nicht.")
        self.db.execute(
            "INSERT INTO challenge_events(run_id,created_at,event_type,amount,details) VALUES(?,?,?,?,?)",
            (run_id, int(time.time()), kind, str(parsed) if parsed is not None else None, encoded))
        if kind == "balance":
            self.db.execute("UPDATE challenge_runs SET latest_balance=? WHERE id=?",
                            (str(parsed), run_id))
        elif kind in {"revenue", "cost"}:
            column = "total_revenue" if kind == "revenue" else "total_cost"
            row = self.db.execute(f"SELECT {column} FROM challenge_runs WHERE id=?", (run_id,)).fetchone()
            updated_total = Decimal(row[0]) + parsed
            self.db.execute(f"UPDATE challenge_runs SET {column}=? WHERE id=?",
                            (str(updated_total), run_id))
        self.db.commit()

    def get_run(self, run_id: int) -> dict | None:
        row = self.db.execute(
            "SELECT id,farm_name,status,initial_balance,latest_balance,total_revenue,total_cost "
            "FROM challenge_runs WHERE id=?", (run_id,)).fetchone()
        if row is None:
            return None
        result = {"id": row[0], "farm": row[1], "status": row[2],
                  "initial_balance": row[3], "latest_balance": row[4],
                  "total_revenue": row[5], "total_cost": row[6],
                  "net_recorded": str(Decimal(row[5]) - Decimal(row[6]))}
        if row[4] is not None:
            result["progress"] = challenge_progress(row[4])
        return result

    def close(self) -> None:
        self.db.close()


def main(argv=None) -> int:
    import argparse
    parser = argparse.ArgumentParser(description="AutoAction 1B Challenge – Farm-Planer")
    parser.add_argument("--farm", required=True, help="Vom Spieler festgelegter Farmname")
    parser.add_argument("--schematic", required=True, help="Sponge .schem v2/v3 Datei")
    parser.add_argument("--inventory", help="JSON-Datei mit Item-IDs und Mengen")
    parser.add_argument("--prices", help="JSON-Datei mit sichtbaren Stückpreisen")
    parser.add_argument("--balance", help="Beobachtetes Guthaben, z. B. 250M")
    parser.add_argument("--target-balance", default="1B", help="Zielguthaben, z. B. 10B")
    args = parser.parse_args(argv)
    try:
        from schematic import load_schematic
        inventory = json.loads(Path(args.inventory).read_text(encoding="utf-8")) if args.inventory else {}
        prices = json.loads(Path(args.prices).read_text(encoding="utf-8")) if args.prices else {}
        schematic = load_schematic(args.schematic)
        plan = build_challenge_plan(args.farm, schematic, inventory, prices, args.balance,
                                    target_balance=args.target_balance)
        print(json.dumps(plan, indent=2, ensure_ascii=False))
        return 0
    except (OSError, json.JSONDecodeError, ChallengePlanError, ValueError) as exc:
        parser.error(str(exc))
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
