import tempfile
import unittest
from pathlib import Path
from challenge import ChallengePlanError, ChallengeRunStore, build_challenge_plan


class ChallengePlanTests(unittest.TestCase):
    def setUp(self):
        self.schematic = {"size": {"width": 8, "height": 4, "length": 8},
                          "materials": {"minecraft:iron_block": 10,
                                        "minecraft:water_bucket": 2}}

    def test_keeps_user_selected_farm_and_calculates_missing_cost(self):
        plan = build_challenge_plan("Iron Farm", self.schematic,
            {"minecraft:iron_block": 4},
            {"minecraft:iron_block": "2.5k", "minecraft:water_bucket": "100"}, "250M")
        self.assertEqual(plan["farm"], "Iron Farm")
        self.assertTrue(plan["farm_locked"])
        self.assertEqual(plan["required_materials"]["missing_total"], 8)
        self.assertEqual(plan["estimated_known_cost"], "15200.0")
        self.assertEqual(plan["balance_progress"]["progress_percent"], "25.00")
        self.assertFalse(plan["execution_supported"])

    def test_challenge_can_track_ten_billion_target(self):
        plan = build_challenge_plan("Iron Farm", self.schematic, {}, {}, "2B",
                                    target_balance="10B")
        self.assertEqual(plan["balance_progress"]["target"], "10000000000")
        self.assertEqual(plan["balance_progress"]["remaining"], "8000000000")
        self.assertEqual(plan["balance_progress"]["progress_percent"], "20.00")

    def test_unknown_prices_are_not_guessed(self):
        plan = build_challenge_plan("Melon Farm", self.schematic, {}, {}, "0")
        self.assertFalse(plan["cost_estimate_complete"])
        self.assertEqual(len(plan["unknown_price_items"]), 2)
        self.assertIsNone(plan["market_estimates"][0]["estimated_cost"])

    def test_rejects_missing_farm_or_invalid_counts(self):
        with self.assertRaises(ChallengePlanError):
            build_challenge_plan("", self.schematic)
        with self.assertRaises(ChallengePlanError):
            build_challenge_plan("Farm", {"materials": {"stone": -1}})

    def test_resumes_same_farm_run_after_restart(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "runs.sqlite3"
            first_store = ChallengeRunStore(path)
            first_id = first_store.start_or_resume_run("Iron Farm", "1000")
            first_store.record_event(first_id, "revenue", "250")
            first_store.close()

            second_store = ChallengeRunStore(path)
            resumed_id = second_store.start_or_resume_run("Iron Farm")
            other_farm_id = second_store.start_or_resume_run("Melon Farm")
            self.assertEqual(resumed_id, first_id)
            self.assertNotEqual(other_farm_id, first_id)
            self.assertEqual(second_store.get_run(resumed_id)["total_revenue"], "250")
            second_store.close()

    def test_financial_events_require_an_amount(self):
        with tempfile.TemporaryDirectory() as folder:
            store = ChallengeRunStore(Path(folder) / "runs.sqlite3")
            run_id = store.start_or_resume_run("Iron Farm")
            with self.assertRaises(ChallengePlanError):
                store.record_event(run_id, "revenue")
            with self.assertRaises(ChallengePlanError):
                store.record_event(run_id, "balance")
            store.close()

    def test_rejects_events_for_unknown_run(self):
        with tempfile.TemporaryDirectory() as folder:
            store = ChallengeRunStore(Path(folder) / "runs.sqlite3")
            with self.assertRaises(ChallengePlanError):
                store.record_event(999, "revenue", "10")
            store.close()

    def test_persists_run_balance_and_totals(self):
        with tempfile.TemporaryDirectory() as folder:
            store = ChallengeRunStore(Path(folder) / "runs.sqlite3")
            run_id = store.start_run("User Farm", "1000")
            store.record_event(run_id, "revenue", "250", {"source": "farm"})
            store.record_event(run_id, "cost", "50")
            store.record_event(run_id, "balance", "1200")
            run = store.get_run(run_id)
            self.assertEqual(run["farm"], "User Farm")
            self.assertEqual(run["latest_balance"], "1200")
            self.assertEqual(run["net_recorded"], "200")
            store.close()


if __name__ == "__main__":
    unittest.main()
