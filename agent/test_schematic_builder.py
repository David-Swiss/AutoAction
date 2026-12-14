import unittest

from schematic_builder import absolute_blocks, next_placement, reconcile_progress, required_inventory


class SchematicBuilderTests(unittest.TestCase):
    def setUp(self):
        self.schematic = {"blocks": [
            {"x": 0, "y": 0, "z": 0, "state": "minecraft:stone"},
            {"x": 0, "y": 1, "z": 0, "state": "minecraft:oak_log[axis=y]"},
        ]}

    def test_translates_coordinates(self):
        blocks = absolute_blocks(self.schematic, (10, 64, -4))
        self.assertEqual(blocks[0]["x"], 10)
        self.assertEqual(blocks[0]["y"], 64)
        self.assertEqual(blocks[0]["z"], -4)

    def test_requires_observed_support_and_inventory(self):
        # The lower block has no known support, so no speculative placement is emitted.
        self.assertIsNone(next_placement(self.schematic, (0, 64, 0), {}, {
            "minecraft:stone": 1, "minecraft:oak_log": 1}))
        observed = {(0, 63, 0): "minecraft:bedrock", (0, 64, 0): "minecraft:air"}
        action = next_placement(self.schematic, (0, 64, 0), observed, {
            "minecraft:stone": 1, "minecraft:oak_log": 1})
        self.assertEqual(action["position"], [0, 64, 0])
        self.assertEqual(action["support_position"], [0, 63, 0])

    def test_skips_already_matching_and_never_overwrites_other_block(self):
        observed = {(0, 64, 0): "minecraft:stone", (0, 65, 0): "minecraft:dirt"}
        self.assertIsNone(next_placement(self.schematic, (0, 64, 0), observed, {
            "minecraft:stone": 1, "minecraft:oak_log": 1}))

    def test_progress_reconciliation(self):
        observed = {(0, 64, 0): "minecraft:stone", (0, 65, 0): "minecraft:dirt"}
        progress = reconcile_progress(self.schematic, (0, 64, 0), observed)
        self.assertEqual(progress, {"total": 2, "matched": 1, "mismatched": 1,
                                    "unknown": 0, "remaining": 1, "percent": 50.0})

    def test_required_inventory_collapses_block_states(self):
        self.assertEqual(required_inventory(self.schematic), {
            "minecraft:stone": 1, "minecraft:oak_log": 1})


if __name__ == "__main__":
    unittest.main()
