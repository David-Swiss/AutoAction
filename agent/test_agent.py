import tempfile
import unittest
from pathlib import Path

from agent import ExperienceMemory, validate_decision, position_of, safe_fallback


class AgentDecisionTests(unittest.TestCase):
    def test_filters_unknown_keys_and_limits_ticks(self):
        self.assertEqual(
            validate_decision({"keys": ["forward", "attack", "jump"], "ticks": 99}),
            {"keys": ["forward", "jump"], "ticks": 4},
        )

    def test_removes_conflicting_directions(self):
        self.assertEqual(
            validate_decision({"keys": ["forward", "back", "left", "right"], "ticks": 2}),
            {"keys": [], "ticks": 2},
        )

    def test_invalid_payload_stops(self):
        self.assertEqual(validate_decision(None), {"keys": [], "ticks": 1})

    def test_fallback_stops_for_fire_nearby_players_and_low_air(self):
        base = {"health": 20, "hunger": 20, "onGround": True, "airSupply": 300}
        for extra in ({"onFire": True}, {"playerNearby": True}, {"airSupply": 40}):
            state = {**base, **extra}
            self.assertEqual(safe_fallback(state), {"keys": [], "ticks": 1})

    def test_fallback_stops_when_air_supply_is_invalid(self):
        state = {"health": 20, "hunger": 20, "onGround": True, "airSupply": "unknown"}
        self.assertEqual(safe_fallback(state), {"keys": [], "ticks": 1})


    def test_active_task_survives_memory_reopen(self):
        with tempfile.TemporaryDirectory() as directory:
            db_path = Path(directory) / "memory.sqlite"
            first = ExperienceMemory(db_path)
            task = {"type": "navigate", "goal": [120.0, 64.0, -35.0]}
            first.save_task(task)
            first.close()

            second = ExperienceMemory(db_path)
            self.assertEqual(second.load_task(), task)
            second.clear_task()
            self.assertIsNone(second.load_task())
            second.close()

    def test_position_rounding(self):
        self.assertEqual(position_of({"x": 1.234, "y": 64, "z": -2.345}), (1.23, 64.0, -2.35))

    def test_fallback_stops_when_health_is_low_or_airborne(self):
        self.assertEqual(safe_fallback({"health": 4, "onGround": True}), {"keys": [], "ticks": 1})
        self.assertEqual(safe_fallback({"health": 20, "onGround": False}), {"keys": [], "ticks": 1})


if __name__ == "__main__":
    unittest.main()
