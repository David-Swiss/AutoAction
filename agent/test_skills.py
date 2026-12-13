import unittest

from skills import evaluate_skill_tree


class SkillTreeTests(unittest.TestCase):
    def test_survival_and_economy_unlocks_are_observation_based(self):
        state = {
            "inWorld": True,
            "dimension": "minecraft:overworld",
            "heldItem": "minecraft:iron_sword",
            "inventory": [
                {"id": "minecraft:iron_sword", "slot": 0, "count": 1},
                {"id": "minecraft:shield", "slot": 2, "count": 1},
                {"id": "minecraft:bread", "slot": 1, "count": 8, "edible": True},
            ],
            "armor": [{"id": "minecraft:iron_chestplate"}],
        }
        tree = evaluate_skill_tree(state, "economy", {"ah": "available", "shop": "available"})
        self.assertIn("survival_basics", tree["unlocked"])
        self.assertIn("field_medic", tree["unlocked"])
        self.assertIn("combat_basics", tree["unlocked"])
        self.assertIn("combat_defense", tree["unlocked"])
        self.assertIn("economist", tree["unlocked"])
        self.assertIn("trader", tree["unlocked"])

    def test_defense_requires_combat_skill_and_safe_food(self):
        state = {
            "inventory": [
                {"id": "minecraft:shield", "slot": 0, "count": 1},
                {"id": "minecraft:rotten_flesh", "slot": 1, "count": 64, "edible": True},
            ],
            "armor": [{"id": "minecraft:iron_chestplate"}],
        }
        tree = evaluate_skill_tree(state)
        self.assertNotIn("combat_basics", tree["unlocked"])
        self.assertNotIn("combat_defense", tree["unlocked"])
        self.assertNotIn("field_medic", tree["unlocked"])

    def test_unknown_features_do_not_unlock_trading(self):
        tree = evaluate_skill_tree({"inventory": [], "armor": []}, "unknown", {"ah": "unknown"})
        self.assertNotIn("economist", tree["unlocked"])
        self.assertNotIn("trader", tree["unlocked"])


if __name__ == "__main__":
    unittest.main()
