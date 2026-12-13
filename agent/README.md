# AutoAction – lokaler KI-Agent

Diese Ausbaustufe ergänzt den ersten Bridge-Prototyp um eine vorsichtige Entscheidungs-Schleife, eine strukturierte Wissensdatei und eine lokale Erfahrungsdatenbank.

## Enthalten

- Verbindung ausschließlich zu `127.0.0.1:38761`; das Token bleibt lokal.
- Ollama wird lokal angesprochen; es wird kein externer KI-API-Schlüssel benötigt.
- Jede Modellentscheidung wird serverseitig und zusätzlich im Python-Agenten auf erlaubte Bewegungstasten begrenzt.
- Gegensätzliche Richtungstasten werden verworfen; Aktionsdauer ist auf vier Ticks begrenzt.
- Bei geringer Gesundheit, fehlendem Bodenkontakt, Modellfehlern oder Unsicherheit hält der Agent an.
- Beobachtete Positionsänderungen bzw. ausbleibende Bewegung werden in SQLite lokal gespeichert.
- Die Wissensdatei trennt allgemeine Minecraft-Progressionshinweise von tatsächlich beobachteten Spielerfahrungen.

## Start

1. Mod in einer lokalen Minecraft-Instanz installieren und starten.
2. Im AutoAction-Menü **KI-Agent** aktivieren.
3. Ollama starten und ein Modell laden, z. B. `ollama pull qwen2.5:3b`.
4. Python 3 starten:

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token"
```

Die Erfahrungsdatenbank wird standardmäßig neben der Token-Datei als `autoaction-agent-memory.sqlite` gespeichert. Mit `--memory-file` lässt sich ein anderer lokaler Speicherort wählen.

## Tests

Im Verzeichnis `agent`:

```bash
python -m unittest -v test_agent.py
```

## Ehrliche Funktionsgrenzen

Das ist noch kein autonomer Minecraft-Durchspieler. Die aktuelle Bridge liefert nur Spielerposition, Blickrichtung, Gesundheit, Bodenkontakt und Dimension. Es fehlen Weltkarte, Inventar, Hunger, Rezepte, Blockinteraktion, Crafting, zuverlässige Wegfindung und Dimensions-/Portalsteuerung. Deshalb kann dieser Agent noch keine Ressourcen sammeln, Ausrüstung herstellen oder den Nether/End erreichen.

Die SQLite-Datei speichert beobachtete Bewegungsergebnisse. Das ist nachvollziehbares Erfahrungsprotokoll, kein Training der Modellgewichte und noch kein selbstständiges Erlernen neuer Minecraft-Fertigkeiten.
