import unittest

from recipes import plan_crafting


class RecipePlannerTests(unittest.TestCase):
    def test_plans_dependency_chain_for_wooden_pickaxe(self):
        plan = plan_crafting("minecraft:wooden_pickaxe", 1, [
            {"id": "minecraft:oak_log", "count": 2},
        ])
        self.assertTrue(plan["ready_to_craft"])
        self.assertEqual(
            [step["item"] for step in plan["craft_steps"]],
            ["minecraft:oak_planks", "minecraft:stick", "minecraft:wooden_pickaxe"],
        )

    def test_reports_iron_ingot_smelt_requirement(self):
        plan = plan_crafting("minecraft:iron_pickaxe", 1, {
            "minecraft:stick": 2,
            "minecraft:raw_iron": 3,
            "minecraft:coal": 1,
            "minecraft:cobblestone": 8,
        })
        self.assertTrue(plan["ready_to_craft"])
        self.assertEqual(plan["smelt_steps"][0]["item"], "minecraft:iron_ingot")
        self.assertEqual(plan["smelt_steps"][0]["batches"], 3)
        self.assertEqual(plan["smelt_steps"][0]["fuel_count"], 1)

    def test_uses_existing_inventory_before_planning(self):
        plan = plan_crafting("minecraft:crafting_table", 1, {
            "minecraft:oak_planks": 4,
        })
        self.assertTrue(plan["ready_to_craft"])
        self.assertEqual(len(plan["craft_steps"]), 1)
        self.assertEqual(plan["craft_steps"][0]["item"], "minecraft:crafting_table")

    def test_unknown_material_is_reported_without_guessing(self):
        plan = plan_crafting("minecraft:diamond_sword", 1, {})
        self.assertFalse(plan["ready_to_craft"])
        self.assertEqual(
            plan["missing_materials"],
            [{"id": "minecraft:diamond_sword", "count": 1}],
        )

    def test_rejects_invalid_amount(self):
        with self.assertRaises(ValueError):
            plan_crafting("minecraft:stick", 0, {})


if __name__ == "__main__":
    unittest.main()
