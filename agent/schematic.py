"""Read-only Sponge .schem inspection and material planning.

Supports Sponge Schematic v2/v3 NBT files (gzip or uncompressed).
No Minecraft/server actions are performed by this module.
"""
from __future__ import annotations

import gzip
import io
import json
import struct
from collections import Counter
from pathlib import Path

MAX_FILE_BYTES = 64 * 1024 * 1024
MAX_BLOCKS = 2_000_000
MAX_DEPTH = 64
MAX_STRING = 1_000_000


class SchematicError(ValueError):
    pass


class _NBT:
    def __init__(self, data: bytes):
        self.data = data
        self.pos = 0

    def take(self, size: int) -> bytes:
        if size < 0 or size > len(self.data) - self.pos:
            raise SchematicError("NBT-Datei ist abgeschnitten oder beschädigt")
        out = self.data[self.pos:self.pos + size]
        self.pos += size
        return out

    def unpack(self, fmt: str):
        size = struct.calcsize(fmt)
        return struct.unpack(fmt, self.take(size))[0]

    def string(self) -> str:
        size = self.unpack(">H")
        if size > MAX_STRING:
            raise SchematicError("NBT-String ist zu groß")
        try:
            return self.take(size).decode("utf-8")
        except UnicodeDecodeError as exc:
            raise SchematicError("Ungültiger UTF-8-Text im NBT") from exc

    def payload(self, tag: int, depth: int = 0):
        if depth > MAX_DEPTH:
            raise SchematicError("NBT-Verschachtelung ist zu tief")
        if tag == 1: return self.unpack(">b")
        if tag == 2: return self.unpack(">h")
        if tag == 3: return self.unpack(">i")
        if tag == 4: return self.unpack(">q")
        if tag == 5: return self.unpack(">f")
        if tag == 6: return self.unpack(">d")
        if tag == 7:
            n = self.unpack(">i")
            if n < 0 or n > MAX_FILE_BYTES: raise SchematicError("Ungültige NBT-Bytearray-Länge")
            return self.take(n)
        if tag == 8: return self.string()
        if tag == 9:
            child = self.unpack(">b")
            n = self.unpack(">i")
            if n < 0 or n > MAX_BLOCKS: raise SchematicError("Ungültige NBT-Liste")
            return [self.payload(child, depth + 1) for _ in range(n)]
        if tag == 10:
            result = {}
            while True:
                child = self.unpack(">b")
                if child == 0: return result
                name = self.string()
                if name in result: raise SchematicError("Doppelter NBT-Feldname")
                result[name] = self.payload(child, depth + 1)
        if tag == 11:
            n = self.unpack(">i")
            if n < 0 or n > MAX_BLOCKS: raise SchematicError("Ungültiges NBT-Intarray")
            return [self.unpack(">i") for _ in range(n)]
        if tag == 12:
            n = self.unpack(">i")
            if n < 0 or n > MAX_BLOCKS: raise SchematicError("Ungültiges NBT-Longarray")
            return [self.unpack(">q") for _ in range(n)]
        raise SchematicError(f"Nicht unterstützter NBT-Tag: {tag}")

    def root(self):
        tag = self.unpack(">b")
        if tag != 10: raise SchematicError("NBT-Wurzel ist kein Compound")
        self.string()  # root name
        value = self.payload(10)
        if self.pos != len(self.data):
            raise SchematicError("Unerwartete Daten am Dateiende")
        return value


def _decode_varints(data: bytes, expected: int) -> list[int]:
    values = []
    value = shift = 0
    for byte in data:
        value |= (byte & 0x7F) << shift
        if byte & 0x80:
            shift += 7
            if shift > 28: raise SchematicError("Ungültiger Palette-VarInt")
        else:
            values.append(value)
            value = shift = 0
            if len(values) > expected: raise SchematicError("Zu viele Blockdaten")
    if shift or len(values) != expected:
        raise SchematicError("Blockdaten passen nicht zu den Schematic-Abmessungen")
    return values


def load_schematic(path: str | Path) -> dict:
    path = Path(path)
    try:
        raw = path.read_bytes()
    except OSError as exc:
        raise SchematicError(f"Datei kann nicht gelesen werden: {exc}") from exc
    if not raw or len(raw) > MAX_FILE_BYTES:
        raise SchematicError("Datei ist leer oder überschreitet 64 MiB")
    try:
        if raw[:2] == bytes((0x1f, 0x8b)):
            with gzip.GzipFile(fileobj=io.BytesIO(raw)) as stream:
                data = stream.read(MAX_FILE_BYTES + 1)
        else:
            data = raw
    except (OSError, EOFError) as exc:
        raise SchematicError("GZIP-Datei ist beschädigt") from exc
    if len(data) > MAX_FILE_BYTES:
        raise SchematicError("Entpackte Datei überschreitet 64 MiB")
    root = _NBT(data).root()
    version = int(root.get("Version", 0))
    if version not in (2, 3):
        raise SchematicError(f"Nur Sponge-Schematic Version 2/3 wird unterstützt (gefunden: {version})")
    width, height, length = (int(root.get(k, 0)) for k in ("Width", "Height", "Length"))
    total = width * height * length
    if min(width, height, length) < 1 or total > MAX_BLOCKS:
        raise SchematicError("Ungültige oder zu große Schematic-Abmessungen")
    palette = root.get("Palette")
    block_data = root.get("BlockData")
    if not isinstance(palette, dict) or not palette or not isinstance(block_data, bytes):
        raise SchematicError("Palette oder BlockData fehlen")
    if any(not isinstance(v, int) or v < 0 for v in palette.values()):
        raise SchematicError("Ungültige Palette-Indizes")
    palette_values = {index: name for name, index in palette.items()}
    if set(palette_values) != set(range(len(palette_values))):
        raise SchematicError("Palette-Indizes sind nicht lückenlos")
    indices = _decode_varints(block_data, total)
    if any(index not in palette_values for index in indices):
        raise SchematicError("Blockdaten verweisen auf einen unbekannten Palette-Eintrag")
    offset = root.get("Offset", [0, 0, 0])
    if not isinstance(offset, list) or len(offset) != 3:
        offset = [0, 0, 0]
    blocks = []
    counts = Counter()
    for i, palette_index in enumerate(indices):
        y, rem = divmod(i, width * length)
        z, x = divmod(rem, width)
        block = palette_values[palette_index]
        if block != "minecraft:air" and not block.endswith(":cave_air") and not block.endswith(":void_air"):
            blocks.append({"x": x, "y": y, "z": z, "state": block})
            counts[block.split("[", 1)[0]] += 1
    return {
        "name": path.name, "version": version,
        "size": {"width": width, "height": height, "length": length},
        "offset": [int(v) for v in offset],
        "total_positions": total, "non_air_blocks": len(blocks),
        "materials": dict(sorted(counts.items())),
        "blocks": blocks,
    }


def material_plan(schematic: dict, inventory: dict[str, int] | None = None) -> dict:
    """Return required/available/missing material counts without mutating inventory."""
    inventory = inventory or {}
    required = schematic["materials"]
    available = {str(k): max(0, int(v)) for k, v in inventory.items()}
    rows = []
    for item, count in required.items():
        have = available.get(item, 0)
        rows.append({"item": item, "required": count, "available": have,
                     "missing": max(0, count - have)})
    return {"materials": rows, "required_total": sum(required.values()),
            "available_total": sum(min(required[k], available.get(k, 0)) for k in required),
            "missing_total": sum(row["missing"] for row in rows)}


def build_layers(schematic: dict) -> list[dict]:
    """Group blocks bottom-to-top; palette block states (including orientation) are preserved."""
    layers = {}
    for block in schematic["blocks"]:
        layers.setdefault(block["y"], []).append(block)
    return [{"y": y, "blocks": sorted(layers[y], key=lambda b: (b["z"], b["x"]))}
            for y in sorted(layers)]


def write_report(schematic: dict, output: str | Path) -> None:
    report = {k: v for k, v in schematic.items() if k != "blocks"}
    report["layers"] = [{"y": layer["y"], "block_count": len(layer["blocks"])}
                        for layer in build_layers(schematic)]
    Path(output).write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def main(argv=None) -> int:
    import argparse
    parser = argparse.ArgumentParser(description="AutoAction Schematic-Inspektor (read-only)")
    parser.add_argument("schematic", help="Sponge .schem Datei")
    parser.add_argument("--inventory", help="Optionales JSON: { \"minecraft:stone\": 64 }")
    parser.add_argument("--report", help="Optionaler Pfad für einen JSON-Bericht")
    args = parser.parse_args(argv)
    try:
        schematic = load_schematic(args.schematic)
        inventory = json.loads(Path(args.inventory).read_text(encoding="utf-8")) if args.inventory else {}
        plan = material_plan(schematic, inventory)
        print(json.dumps({"schematic": {k: v for k, v in schematic.items() if k != "blocks"},
                          "material_plan": plan}, indent=2, ensure_ascii=False))
        if args.report: write_report(schematic, args.report)
        return 0
    except (SchematicError, OSError, json.JSONDecodeError, TypeError, ValueError) as exc:
        parser.error(str(exc))
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
