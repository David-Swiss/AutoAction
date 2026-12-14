"""Conservative parser for explicitly visible leaderboard rows.

It never invents rank positions or player balances. A row is accepted only when
its text contains an explicit rank and a parseable balance.
"""
import re
from economy import parse_price

_RANK = re.compile(r"(?i)(?:#|rank\\s*:?\\s*|platz\\s*:?\\s*|position\\s*:?\\s*)(\\d{1,4})")
_BALANCE = re.compile(r"(?i)(?:[$€£]\\s*\\d[\\d.,]*\\s*[kmb]?|\\d[\\d.,]*\\s*[kmb]\\s*(?:coins?)?|\\d[\\d.,]*\\s*coins?)")


def parse_leaderboard_rows(items):
    """Parse rows with explicit rank + balance from observed item name/lore text."""
    if not isinstance(items, list):
        return []
    rows = []
    seen = set()
    for item in items[:128]:
        if not isinstance(item, dict):
            continue
        name = str(item.get("name", "")).strip()
        lore = item.get("lore", [])
        if not isinstance(lore, list):
            lore = []
        text_parts = [name] + [str(line) for line in lore[:12]]
        combined = " | ".join(part for part in text_parts if part)
        rank_match = _RANK.search(combined)
        if not rank_match:
            continue
        rank = int(rank_match.group(1))
        if not 1 <= rank <= 1000:
            continue
        balance_text = next((match.group(0) for part in text_parts
                             for match in [_BALANCE.search(part)] if match), None)
        balance = parse_price(balance_text) if balance_text else None
        # Keep only a clearly named entry with a real, visible balance.
        player = re.sub(r"(?i)^(?:#?\\d+\\s*[-:.)]?\\s*)", "", name).strip()
        player = player[:64]
        if not player or balance is None or rank in seen:
            continue
        seen.add(rank)
        rows.append({"rank": rank, "player": player,
                     "balance": str(balance), "balance_text": balance_text})
    return sorted(rows, key=lambda row: row["rank"])


def leaderboard_summary(items):
    rows = parse_leaderboard_rows(items)
    return {
        "visible_ranked_entries": len(rows),
        "highest_visible_rank": max((row["rank"] for row in rows), default=None),
        "top_1000_complete": len({row["rank"] for row in rows}) >= 1000
            and all(any(row["rank"] == rank for row in rows) for rank in range(1, 1001)),
        "entries": rows,
        "source": "visible_menu_items_only",
    }
