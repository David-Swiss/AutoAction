import unittest

from progression import plan_progression


class ProgressionPlannerTests(unittest.TestCase):
    def test_economy_mode_changes_strategy_without_inventing_prices(self):
        state = {"inWorld": True, "dimension": "minecraft:overworld", "inventory": [],
                 "economyMode": "economy", "economyFeatures": {"ah": "available", "shop": "available"}}
        plan = plan_progression(state)
        self.assertEqual(plan["strategy"], "economy")
        self.assertIn("compare observed market", plan["economyFocus"])
        self.assertEqual(plan["marketInterfaces"]["shop"], "available")

    def test_no_economy_keeps_survival_strategy(self):
        state = {"inWorld": True, "dimension": "minecraft:overworld", "inventory": [],
                 "economyMode": "no_economy"}
        self.assertEqual(plan_progression(state)["strategy"], "survival")

    def test_waits_until_player_is_in_world(self):
        self.assertEqual(
            plan_progression({})["stage"],
            "waiting",
        )

    def test_overworld_plan_uses_observed_food_items(self):
        state = {
            "inWorld": True,
            "dimension": "minecraft:overworld",
            "inventory": [
                {"id": "minecraft:iron_pickaxe", "count": 1},
                {"id": "minecraft:shield", "count": 1},
                {"id": "minecraft:cooked_beef", "count": 8, "edible": True},
                {"id": "minecraft:rotten_flesh", "count": 64, "edible": True},
                {"id": "minecraft:obsidian", "count": 10},
                {"id": "minecraft:flint_and_steel", "count": 1},
            ],
        }
        plan = plan_progression(state)
        self.assertEqual(plan["stage"], "nether_preparation")
        self.assertTrue(plan["ready"])
        self.assertEqual(plan["missing"], [])

    def test_nether_plan_reports_missing_progression_resources(self):
        state = {
            "inWorld": True,
            "dimension": "minecraft:the_nether",
            "inventory": [
                {"id": "minecraft:blaze_rod", "count": 2},
                {"id": "minecraft:ender_pearl", "count": 5},
                {"id": "minecraft:bread", "count": 8, "edible": True},
            ],
        }
        plan = plan_progression(state)
        self.assertEqual(plan["stage"], "nether_resources")
        missing = {entry["id"]: entry["missing"] for entry in plan["missing"]}
        self.assertEqual(missing["minecraft:blaze_powder"], 8)
        self.assertEqual(missing["minecraft:ender_pearl"], 7)

    def test_stronghold_stage_requires_twelve_eyes(self):
        state = {
            "inWorld": True,
            "dimension": "minecraft:overworld",
            "inventory": [{"id": "minecraft:ender_eye", "count": 12}],
        }
        self.assertEqual(plan_progression(state)["stage"], "stronghold")

    def test_malformed_inventory_is_safe(self):
        state = {"inWorld": True, "dimension": "minecraft:overworld", "inventory": None}
        plan = plan_progression(state)
        self.assertEqual(plan["stage"], "overworld_basics")
        self.assertFalse(plan["ready"])


if __name__ == "__main__":
    unittest.main()
