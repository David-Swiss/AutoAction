"""Read-only DonutSMP-style economy analysis for the 1B Challenge Agent.

This module ranks observed trade opportunities. It never sends commands, clicks menus,
buys items, or sells items; callers must present recommendations for player review.
"""
from decimal import Decimal, InvalidOperation
import argparse
import json
import re

TARGET_BALANCE = Decimal("1000000000")
_SUFFIXES = {"k": Decimal("1000"), "m": Decimal("1000000"), "b": Decimal("1000000000")}
_CURRENCY_RE = re.compile(r"(?i)(?:\$\s*)?([0-9][0-9.,]*\s*[kmb]?)")


def parse_price(value):
    """Parse an explicitly visible price into Decimal; return None if ambiguous/invalid."""
    if isinstance(value, bool):
        return None
    if isinstance(value, (int, float, Decimal)):
        try:
            amount = Decimal(str(value))
            return amount if amount.is_finite() and amount >= 0 else None
        except (InvalidOperation, ValueError):
            return None
    if not isinstance(value, str):
        return None
    cleaned = value.strip().replace("_", "")
    if re.search(r"(?<!\w)-\s*\d", cleaned):
        return None
    match = _CURRENCY_RE.search(cleaned)
    if not match:
        return None
    token = match.group(1).strip().lower().replace(" ", "")
    suffix = token[-1] if token[-1:] in _SUFFIXES else ""
    number = token[:-1] if suffix else token
    # Treat a lone comma/dot followed by exactly three digits as a thousands separator.
    if "," in number and "." in number:
        if number.rfind(",") > number.rfind("."):
            number = number.replace(".", "").replace(",", ".")
        else:
            number = number.replace(",", "")
    elif "," in number or "." in number:
        sep = "," if "," in number else "."
        left, right = number.rsplit(sep, 1)
        if len(right) == 3 and left.replace(sep, "").isdigit():
            number = number.replace(sep, "")
        else:
            number = number.replace(sep, ".")
    try:
        amount = Decimal(number) * _SUFFIXES.get(suffix, Decimal("1"))
    except InvalidOperation:
        return None
    return amount if amount.is_finite() and amount >= 0 else None


def trade_result(item, buy_price, sell_price, quantity=1, fee_percent=0):
    """Calculate a transparent observed buy→sell estimate without executing it."""
    buy = parse_price(buy_price)
    sell = parse_price(sell_price)
    try:
        qty = int(quantity)
        fee = Decimal(str(fee_percent))
    except (TypeError, ValueError, InvalidOperation):
        return None
    if buy is None or sell is None or qty <= 0 or qty > 1000000 or fee < 0 or fee > 100:
        return None
    cost = buy * qty
    gross = sell * qty
    fees = gross * fee / Decimal("100")
    net = gross - fees - cost
    return {
        "item": str(item)[:128],
        "quantity": qty,
        "buy_total": str(cost),
        "sell_total": str(gross),
        "fees": str(fees),
        "net_profit": str(net),
        "profit_percent": str((net / cost * 100).quantize(Decimal("0.01"))) if cost else None,
        "recommended": net > 0,
        "execution_supported": False,
    }


def rank_trades(opportunities):
    """Rank caller-supplied, observed opportunities by estimated net profit."""
    results = []
    for entry in opportunities if isinstance(opportunities, list) else []:
        if not isinstance(entry, dict):
            continue
        result = trade_result(
            entry.get("item", "unknown"),
            entry.get("buy_price"),
            entry.get("sell_price"),
            entry.get("quantity", 1),
            entry.get("fee_percent", 0),
        )
        if result is not None:
            results.append(result)
    return sorted(results, key=lambda row: Decimal(row["net_profit"]), reverse=True)


def challenge_progress(balance, target=TARGET_BALANCE):
    """Return progress to the 1B target from an explicitly observed balance."""
    current = parse_price(balance)
    goal = parse_price(target)
    if current is None or goal is None or goal <= 0:
        return None
    remaining = max(Decimal("0"), goal - current)
    percent = min(Decimal("100"), current / goal * 100)
    return {
        "balance": str(current),
        "target": str(goal),
        "remaining": str(remaining),
        "progress_percent": str(percent.quantize(Decimal("0.01"))),
        "reached": current >= goal,
    }


def target_rate_projection(balance, target=Decimal("10000000000"), days=7):
    """Calculate the average income rate required to reach a target in a time window.

    This is a mathematical target check, not an earnings forecast or guarantee.
    """
    current = parse_price(balance)
    goal = parse_price(target)
    try:
        duration_days = Decimal(str(days))
    except (InvalidOperation, ValueError):
        return None
    if current is None or goal is None or goal <= 0 or not duration_days.is_finite() or duration_days <= 0:
        return None
    remaining = max(Decimal("0"), goal - current)
    seconds = duration_days * Decimal("86400")
    per_day = remaining / duration_days
    per_hour = remaining / (duration_days * Decimal("24"))
    per_second = remaining / seconds
    return {
        "balance": str(current),
        "target": str(goal),
        "days": str(duration_days),
        "remaining": str(remaining),
        "required_per_day": str(per_day.quantize(Decimal("0.01"))),
        "required_per_hour": str(per_hour.quantize(Decimal("0.01"))),
        "required_per_second": str(per_second.quantize(Decimal("0.0001"))),
        "reached": current >= goal,
        "guaranteed": False,
    }


def main():
    parser = argparse.ArgumentParser(description="Read-only economy calculations")
    parser.add_argument("--target-rate", metavar="BALANCE",
                        help="Calculate the average rate needed to reach 10B (or --target) in --days")
    parser.add_argument("--target", default="10B")
    parser.add_argument("--days", type=float, default=7)
    args = parser.parse_args()
    if args.target_rate is None:
        parser.error("Use --target-rate BALANCE to calculate a target rate")
    result = target_rate_projection(args.target_rate, args.target, args.days)
    if result is None:
        parser.error("Invalid balance, target, or duration")
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
