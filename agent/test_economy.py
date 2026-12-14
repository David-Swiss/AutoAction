import unittest
from decimal import Decimal

from economy import challenge_progress, parse_price, rank_trades, trade_result


class EconomyPlannerTests(unittest.TestCase):
    def test_parse_common_currency_formats(self):
        self.assertEqual(parse_price("$1,250"), Decimal("1250"))
        self.assertEqual(parse_price("1.25M Coins"), Decimal("1250000.00"))
        self.assertEqual(parse_price("2,5k"), Decimal("2500.0"))
        self.assertEqual(parse_price("250 Coins"), Decimal("250"))

    def test_rejects_missing_or_negative_price(self):
        self.assertIsNone(parse_price("unknown"))
        self.assertIsNone(parse_price("-500"))
        self.assertIsNone(parse_price("Balance: -500 coins"))
        self.assertIsNone(parse_price(True))
        self.assertIsNone(parse_price(None))

    def test_trade_profit_accounts_for_fees(self):
        result = trade_result("iron", "$100", "$140", quantity=10, fee_percent=5)
        self.assertEqual(Decimal(result["net_profit"]), Decimal("330"))
        self.assertTrue(result["recommended"])
        self.assertFalse(result["execution_supported"])

    def test_unprofitable_trade_is_not_recommended(self):
        result = trade_result("stone", "100", "90")
        self.assertFalse(result["recommended"])
        self.assertEqual(Decimal(result["net_profit"]), Decimal("-10"))

    def test_rank_uses_net_profit(self):
        rows = rank_trades([
            {"item": "A", "buy_price": "100", "sell_price": "120"},
            {"item": "B", "buy_price": "100", "sell_price": "150"},
        ])
        self.assertEqual([row["item"] for row in rows], ["B", "A"])

    def test_challenge_progress(self):
        result = challenge_progress("250M")
        self.assertEqual(result["progress_percent"], "25.00")
        self.assertEqual(Decimal(result["remaining"]), Decimal("750000000"))
        self.assertFalse(result["reached"])

    def test_challenge_caps_at_100_percent(self):
        self.assertTrue(challenge_progress("1.2B")["reached"])
        self.assertEqual(challenge_progress("1.2B")["progress_percent"], "100.00")


if __name__ == "__main__":
    unittest.main()
