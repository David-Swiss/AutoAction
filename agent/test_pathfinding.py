import unittest

from pathfinding import keys_for_step, plan_local_path


def make_state(radius=8):
    blocks = []
    for x in range(-radius, radius + 1):
        for z in range(-radius, radius + 1):
            blocks.append({"dx": x, "dy": -1, "dz": z, "solid": True})
            blocks.append({"dx": x, "dy": 0, "dz": z, "solid": False, "fluid": False})
            blocks.append({"dx": x, "dy": 1, "dz": z, "solid": False, "fluid": False})
    return {
        "x": 0, "y": 64, "z": 0, "yaw": 0,
        "nearbyBlocks": blocks,
    }


class LocalAStarTests(unittest.TestCase):
    def test_path_moves_toward_world_goal(self):
        state = make_state()
        path = plan_local_path(state, (20, 64, 0))
        self.assertGreaterEqual(len(path), 2)
        self.assertGreater(path[-1][0], 0)

    def test_path_avoids_hazard_and_missing_space(self):
        state = make_state()
        for block in state["nearbyBlocks"]:
            if block["dx"] == 1 and block["dz"] == 0 and block["dy"] == 0:
                block["hazard"] = True
        path = plan_local_path(state, (20, 64, 0))
        self.assertTrue(path)
        self.assertNotEqual(path[1], (1, 0, 0))

    def test_missing_floor_is_not_walkable(self):
        state = make_state()
        state["nearbyBlocks"] = [
            block for block in state["nearbyBlocks"]
            if not (block["dx"] == 1 and block["dz"] == 0 and block["dy"] == -1)
        ]
        path = plan_local_path(state, (20, 64, 0))
        self.assertTrue(path)
        self.assertNotEqual(path[1], (1, 0, 0))

    def test_path_avoids_hazardous_or_fluid_support_blocks(self):
        for hazard in ({"hazard": True}, {"fluid": True}):
            state = make_state()
            for block in state["nearbyBlocks"]:
                if block["dx"] == 1 and block["dz"] == 0 and block["dy"] == -1:
                    block.update(hazard)
            path = plan_local_path(state, (20, 64, 0))
            self.assertTrue(path)
            self.assertNotEqual(path[1], (1, 0, 0))

    def test_keys_respect_player_yaw(self):
        self.assertEqual(keys_for_step({"yaw": 0}, (1, 0, 0)), ["right"])
        self.assertEqual(keys_for_step({"yaw": 0}, (0, 0, 1)), ["forward"])

    def test_short_final_approach_is_planned(self):
        state = make_state()
        path = plan_local_path(state, (2, 64, 0))
        self.assertGreaterEqual(len(path), 2)
        self.assertEqual(path[-1][0], 2)

    def test_invalid_goal_stops(self):
        self.assertEqual(plan_local_path({}, None), [])


if __name__ == "__main__":
    unittest.main()
