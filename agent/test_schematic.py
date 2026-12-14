import gzip
import struct
import tempfile
import unittest
from pathlib import Path

from schematic import SchematicError, load_schematic, material_plan, build_layers


def named(tag, name, payload):
    encoded = name.encode("utf-8")
    return bytes([tag]) + struct.pack(">H", len(encoded)) + encoded + payload


def compound(name, fields):
    payload = b"".join(fields) + b"\x00"
    return named(10, name, payload)


def string(name, value):
    data = value.encode("utf-8")
    return named(8, name, struct.pack(">H", len(data)) + data)


def short(name, value):
    return named(2, name, struct.pack(">h", value))


def int_tag(name, value):
    return named(3, name, struct.pack(">i", value))


def byte_array(name, value):
    return named(7, name, struct.pack(">i", len(value)) + value)


def varints(values):
    out = bytearray()
    for value in values:
        while value > 0x7F:
            out.append((value & 0x7F) | 0x80)
            value >>= 7
        out.append(value)
    return bytes(out)


def fixture():
    palette = compound("Palette", [int_tag("minecraft:air", 0),
                                   int_tag("minecraft:stone", 1),
                                   int_tag("minecraft:oak_log[axis=y]", 2)])
    root = compound("", [int_tag("Version", 2), short("Width", 2),
                         short("Height", 2), short("Length", 1),
                         palette, byte_array("BlockData", varints([1, 2, 0, 1]))])
    return b"\x0a\x00\x00" + root


class SchematicTests(unittest.TestCase):
    def test_reads_gzip_sponge_v2_and_preserves_states(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "test.schem"
            path.write_bytes(gzip.compress(fixture()))
            data = load_schematic(path)
        self.assertEqual(data["size"], {"width": 2, "height": 2, "length": 1})
        self.assertEqual(data["non_air_blocks"], 3)
        self.assertEqual(data["materials"]["minecraft:oak_log"], 1)
        self.assertTrue(any(b["state"] == "minecraft:oak_log[axis=y]" for b in data["blocks"]))

    def test_material_plan(self):
        sample = {"materials": {"minecraft:stone": 10, "minecraft:oak_log": 2}}
        plan = material_plan(sample, {"minecraft:stone": 7})
        self.assertEqual(plan["missing_total"], 5)
        self.assertEqual(plan["available_total"], 7)

    def test_layers_bottom_up(self):
        sample = {"blocks": [{"x": 0, "y": 2, "z": 0, "state": "b"},
                             {"x": 0, "y": 0, "z": 0, "state": "a"}]}
        self.assertEqual([layer["y"] for layer in build_layers(sample)], [0, 2])

    def test_rejects_unknown_version(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "bad.schem"
            path.write_bytes(b"not nbt")
            with self.assertRaises(SchematicError):
                load_schematic(path)


if __name__ == "__main__":
    unittest.main()
