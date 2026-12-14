import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import agent as agent_module
from agent import (ExperienceMemory, validate_decision, position_of, safe_fallback,
                   container_click_payload, sell_menu_transfer_plan, execute_sell_menu,
                   classify_economy_message, mob_combat_decision, extract_price_text,
                   aggregate_inventory, challenge_plan_signature, market_prices_from_snapshot)


class AgentDecisionTests(unittest.TestCase):
    def test_aggregates_observed_inventory_stacks_and_ignores_bad_values(self):
        inventory = [
            {"id": "minecraft:iron_ingot", "count": 32},
            {"id": "minecraft:iron_ingot", "count": 16},
            {"id": "minecraft:air", "count": 0},
            {"id": "minecraft:stone", "count": -3},
            {"id": "minecraft:diamond", "count": True},
            "invalid",
        ]
        self.assertEqual(aggregate_inventory(inventory), {"minecraft:iron_ingot": 48})

    def test_challenge_plan_signature_tracks_material_and_progress_changes(self):
        first = {"farm": "Iron Farm", "required_materials": {"materials": [
            {"item": "minecraft:iron_block", "required": 10, "available": 2, "missing": 8}]},
            "balance_progress": {"progress_percent": "10.00"}}
        changed = {"farm": "Iron Farm", "required_materials": {"materials": [
            {"item": "minecraft:iron_block", "required": 10, "available": 3, "missing": 7}]},
            "balance_progress": {"progress_percent": "10.00"}}
        self.assertNotEqual(challenge_plan_signature(first), challenge_plan_signature(changed))
        self.assertEqual(challenge_plan_signature(first), challenge_plan_signature(first))

    def test_extracts_visible_currency_from_market_lore(self):
        self.assertEqual(extract_price_text(["", "Preis: $1,250"]), "$1,250")
        self.assertEqual(extract_price_text(["Kostet 250 Coins"]), "250 Coins")
        self.assertIsNone(extract_price_text(["Keine Preisangabe"]))

    def test_market_snapshot_uses_only_visible_valid_prices_and_lowest_listing(self):
        details = {"sampleItems": [
            {"id": "minecraft:iron_ingot", "priceText": "$120"},
            {"id": "minecraft:iron_ingot", "priceText": "$95"},
            {"id": "minecraft:diamond", "priceText": None},
            {"id": "minecraft:air", "priceText": "$1"},
            {"id": "minecraft:gold_ingot", "priceText": "not a price"},
        ]}
        self.assertEqual(market_prices_from_snapshot(details), {
            "minecraft:iron_ingot": 95,
        })
        self.assertEqual(market_prices_from_snapshot({"sampleItems": "bad"}), {})
        self.assertEqual(market_prices_from_snapshot(None), {})

    def test_balance_message_detects_economy(self):
        self.assertEqual(classify_economy_message("Balance: $1,250.50"), "economy")
        self.assertEqual(classify_economy_message("Du hast 0 Coins"), "economy")

    def test_balance_message_detects_unknown_command(self):
        self.assertEqual(classify_economy_message("Unknown command: /bal"), "no_economy")
        self.assertEqual(classify_economy_message("Unknown or incomplete command"), "no_economy")
        self.assertEqual(classify_economy_message("Du hast keine Berechtigung"), "no_economy")
        self.assertEqual(classify_economy_message(""), "unknown")

    def test_server_economy_profile_and_features_persist(self):
        with tempfile.TemporaryDirectory() as directory:
            memory = ExperienceMemory(Path(directory) / "memory.sqlite")
            memory.save_server_economy("play.example.net", "economy", "Balance: $10")
            memory.save_server_feature("play.example.net", "ah", "available",
                                       {"title": "Auction House", "sampleItems": []})
            self.assertEqual(memory.get_server_economy("play.example.net"),
                             {"mode": "economy", "message": "Balance: $10"})
            self.assertEqual(memory.get_server_feature("play.example.net", "ah")["status"], "available")
            self.assertEqual(memory.server_feature_statuses("play.example.net"), {"ah": "available"})
            long_details = {"lore": ["Preis: $1,250"] * 600}
            memory.save_server_feature("play.example.net", "shop", "available", long_details)
            self.assertEqual(len(memory.get_server_feature("play.example.net", "shop")["details"]["lore"]), 600)
            memory.close()

    def test_mob_combat_targets_only_nearby_hostiles_with_weapon(self):
        state = {"health": 20, "hunger": 20, "airSupply": 300, "onGround": True,
                 "heldItem": "minecraft:iron_sword", "mobCombatEnabled": True, "x": 0, "y": 64, "z": 0,
                 "nearbyEntities": [
                     {"kind": "animal", "alive": True, "distance": 1, "x": 1, "y": 64, "z": 0},
                     {"kind": "hostile", "alive": True, "distance": 3, "id": "minecraft:zombie",
                      "x": 2, "y": 64, "z": 0}]}
        action = mob_combat_decision(state, ["combat_basics"])
        self.assertEqual(action["keys"], ["attack"])
        self.assertEqual(action["target"], "minecraft:zombie")
        self.assertIn("yaw", action)
        self.assertIsNone(mob_combat_decision({**state, "playerNearby": True}, ["combat_basics"]))
        self.assertIsNone(mob_combat_decision(state, []))
        self.assertIsNone(mob_combat_decision({**state, "heldItem": "minecraft:stick"}, ["combat_basics"]))

    def test_filters_unknown_keys_and_limits_ticks(self):
        self.assertEqual(
            validate_decision({"keys": ["forward", "attack", "jump"], "ticks": 99}),
            {"keys": ["forward", "jump"], "ticks": 4},
        )

    def test_allows_guarded_vehicle_controls(self):
        self.assertEqual(
            validate_decision({"keys": ["forward", "sprint", "use"], "ticks": 3}),
            {"keys": ["forward", "sprint", "use"], "ticks": 3},
        )

    def test_container_click_uses_observed_container_and_valid_slot(self):
        state = {"menu": {"open": True, "containerId": 7, "slots": [{"slot": 0}, {"slot": 1}]}}
        self.assertEqual(container_click_payload(state, 1), {
            "type": "click_slot", "containerId": 7, "slot": 1, "button": 0,
        })

    def test_container_click_rejects_closed_menu_and_invalid_slots(self):
        with self.assertRaises(ValueError):
            container_click_payload({"menu": {"open": False}}, 0)
        state = {"menu": {"open": True, "containerId": 7, "slots": [{"slot": 0}]}}
        for slot, button in ((1, 0), (0, 2), (-1, 0)):
            with self.subTest(slot=slot, button=button):
                with self.assertRaises(ValueError):
                    container_click_payload(state, slot, button)


    def test_sell_menu_plan_uses_middle_chest_slots_and_keeps_tools(self):
        slots = [{"slot": i, "item": "minecraft:air"} for i in range(63)]
        slots[27]["item"] = "minecraft:melon"
        slots[28]["item"] = "minecraft:diamond_pickaxe"
        slots[29]["item"] = "minecraft:cobblestone"
        state = {"menu": {"open": True, "containerId": 9, "title": "Sell Items", "slots": slots}}
        self.assertEqual(sell_menu_transfer_plan(state), [(27, 11)])

    def test_auto_sell_aborts_if_source_item_changes_after_plan(self):
        slots = [{"slot": i, "item": "minecraft:air"} for i in range(63)]
        slots[27]["item"] = "minecraft:melon"
        initial = {"menu": {"open": True, "containerId": 9, "title": "Sell Items", "slots": slots}}
        changed_slots = [dict(slot) for slot in slots]
        changed_slots[27]["item"] = "minecraft:diamond"
        changed = {"menu": {"open": True, "containerId": 9, "title": "Sell Items",
                            "slots": changed_slots}}
        with patch.object(agent_module, "request_bridge",
                          return_value={"ok": True, "state": changed}), \
             patch.object(agent_module, "click_container_slot") as click, \
             patch.object(agent_module.time, "sleep"):
            result = execute_sell_menu("token", initial)
        self.assertEqual(result["error"], "source_item_changed")
        click.assert_not_called()

    def test_sell_menu_never_sells_unapproved_building_blocks(self):
        slots = [{"slot": i, "item": "minecraft:air"} for i in range(63)]
        slots[27]["item"] = "minecraft:cobblestone"
        slots[28]["item"] = "minecraft:oak_planks"
        state = {"menu": {"open": True, "containerId": 9, "title": "Sell Items", "slots": slots}}
        self.assertEqual(sell_menu_transfer_plan(state), [])

    def test_sell_menu_allows_explicit_item_allowlist_only(self):
        slots = [{"slot": i, "item": "minecraft:air"} for i in range(63)]
        slots[27]["item"] = "minecraft:cobblestone"
        state = {"menu": {"open": True, "containerId": 9, "title": "Sell Items", "slots": slots}}
        self.assertEqual(sell_menu_transfer_plan(state, {"minecraft:cobblestone"}), [(27, 11)])
        with self.assertRaises(ValueError):
            sell_menu_transfer_plan(state, {"diamond"})

    def test_sell_menu_plan_rejects_non_sell_chest_and_closed_menus(self):
        self.assertEqual(sell_menu_transfer_plan({"menu": {"open": False}}), [])
        ordinary_chest = {"menu": {"open": True, "containerId": 3, "title": "Large Chest",
                                   "slots": [{"slot": i, "item": "minecraft:air"} for i in range(63)]}}
        self.assertEqual(sell_menu_transfer_plan(ordinary_chest), [])
        slots = [{"slot": i, "item": "minecraft:air"} for i in range(50)]
        self.assertEqual(sell_menu_transfer_plan({
            "menu": {"open": True, "containerId": 3, "slots": slots}
        }), [])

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

    def test_waypoints_are_persistent_and_dimension_aware(self):
        with tempfile.TemporaryDirectory() as directory:
            db_path = Path(directory) / "memory.sqlite"
            first = ExperienceMemory(db_path)
            first.save_waypoint("home", "minecraft:overworld", 12.5, 64, -8)
            first.close()

            second = ExperienceMemory(db_path)
            self.assertEqual(second.list_waypoints("minecraft:overworld"), [{
                "name": "home", "dimension": "minecraft:overworld",
                "x": 12.5, "y": 64.0, "z": -8.0,
            }])
            self.assertEqual(second.list_waypoints("minecraft:the_nether"), [])
            second.save_waypoint("home", "minecraft:the_nether", 1, 70, 2)
            self.assertEqual(second.list_waypoints()[0]["dimension"], "minecraft:the_nether")
            second.close()

    def test_last_observation_and_failure_journal_survive_reopen(self):
        with tempfile.TemporaryDirectory() as directory:
            db_path = Path(directory) / "memory.sqlite"
            first = ExperienceMemory(db_path)
            state = {"inWorld": True, "dimension": "minecraft:overworld", "x": 4}
            action = {"keys": ["forward"], "ticks": 2}
            first.record_observation(state)
            first.record_failure(state, action, "no_movement_observed")
            first.close()

            second = ExperienceMemory(db_path)
            self.assertEqual(second.load_last_observation(), state)
            failures = second.failure_summary("minecraft:overworld")
            self.assertEqual(failures[0]["action"], action)
            self.assertEqual(failures[0]["reason"], "no_movement_observed")
            second.close()

    def test_waypoint_name_is_validated(self):
        with tempfile.TemporaryDirectory() as directory:
            memory = ExperienceMemory(Path(directory) / "memory.sqlite")
            with self.assertRaises(ValueError):
                memory.save_waypoint("  ", "minecraft:overworld", 0, 64, 0)
            memory.close()

    def test_position_rounding(self):
        self.assertEqual(position_of({"x": 1.234, "y": 64, "z": -2.345}), (1.23, 64.0, -2.35))

    def test_fallback_stops_when_health_is_low_or_airborne(self):
        self.assertEqual(safe_fallback({"health": 4, "onGround": True}), {"keys": [], "ticks": 1})
        self.assertEqual(safe_fallback({"health": 20, "onGround": False}), {"keys": [], "ticks": 1})


if __name__ == "__main__":
    unittest.main()
