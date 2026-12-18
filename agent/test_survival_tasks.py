import unittest

from survival_tasks import build_task_plan, emergency_status


class SurvivalTaskPlannerTests(unittest.TestCase):
    def test_orders_food_before_portal_materials(self):
        plan = build_task_plan({"health": 20, "airSupply": 300}, {
            "goal": "Nether vorbereiten",
            "missing": [
                {"id": "minecraft:obsidian", "missing": 10},
                {"id": "minecraft:food", "missing": 8},
                {"id": "minecraft:oak_log", "missing": 3},
            ],
        })
        self.assertEqual(plan["status"], "ready")
        self.assertEqual(
            [task["item"] for task in plan["tasks"]],
            ["minecraft:food", "minecraft:oak_log", "minecraft:obsidian"],
        )
        self.assertFalse(plan["execution_supported"])

    def test_emergency_state_suppresses_normal_tasks(self):
        plan = build_task_plan({"onFire": True}, {
            "missing": [{"id": "minecraft:oak_log", "missing": 4}],
        })
        self.assertEqual(plan["status"], "emergency_stop")
        self.assertEqual(plan["tasks"], [])

    def test_invalid_or_negative_requirements_are_ignored(self):
        plan = build_task_plan({}, {
            "missing": [
                {"id": "minecraft:oak_log", "missing": -1},
                {"id": "not_namespaced", "missing": 3},
                None,
            ],
        })
        self.assertEqual(plan["tasks"], [])
        self.assertEqual(plan["status"], "no_missing_resources")

    def test_duplicate_requirements_are_not_duplicated(self):
        plan = build_task_plan({}, {
            "missing": [
                {"id": "minecraft:coal", "missing": 2},
                {"id": "minecraft:coal", "missing": 5},
            ],
        })
        self.assertEqual(len(plan["tasks"]), 1)
        self.assertEqual(plan["tasks"][0]["count"], 2)

    def test_bad_air_observation_does_not_crash(self):
        self.assertFalse(emergency_status({"airSupply": "unknown"})["emergency"])


if __name__ == "__main__":
    unittest.main()
