# AutoAction – lokaler KI-Agent

## Survival-Funktionen

- **AutoEat:** isst automatisch aus der Hotbar, wenn Hunger niedrig ist. Es wählt essbare Nahrung und stellt danach den vorherigen Hotbar-Slot wieder her.
- **Food Manager:** zählt essbare Vorräte im Inventar und warnt bei knappen Vorräten.
- **Food Production Planner:** erinnert bei knappen Vorräten daran, die Versorgung zu planen. Automatisches Farmen, Ernten oder Kochen ist noch nicht enthalten.
- **Health Manager:** warnt bei kritischer Gesundheit oder starkem Hunger.
- **Durability Alert:** überwacht beschädigbare Gegenstände im Inventar und warnt vor fast kaputter Ausrüstung.
- **AutoTotem:** rüstet ein vorhandenes Totem automatisch in der Zweithand aus.

## Start

1. Mod in einer lokalen Minecraft-Instanz installieren und starten.
2. Im AutoAction-Menü die gewünschten Survival-Module aktivieren.
3. Für den KI-Agent Ollama starten und ein lokales Modell laden.
4. Python 3 starten:

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token"
```

## A*-Navigation

Die lokale A*-Navigation plant auf Basis der beobachteten Blöcke einen sicheren nächsten Wegabschnitt und berechnet nach jeder neuen Beobachtung neu. Unbekannte Felder, Flüssigkeiten, Gefahren und fehlender Boden werden nicht als begehbar angenommen. Sie ist bewusst eine lokale, schrittweise Navigation und noch kein vollständiger Fernreise- oder Dimensions-Pathfinder.

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token" --goal 120 64 -35
```

Für diesen Modus muss `KI-Agent` im AutoAction-Menü eingeschaltet sein. Ollama wird für `--goal` nicht benötigt. Die Blockkarte wird in der Mod regelmäßig erneuert. Bei fehlendem sicheren Pfad hält der Agent an.

## AutoMine: sichtbare Erz-Ziele

Wenn das AutoMine-Modul aktiv ist und der Spieler gerade keinen Block anvisiert, sucht die Mod in einem begrenzten Umkreis nach direkt sichtbaren Erzen. Sie richtet die Sicht auf das nächste sichere Ziel aus. Erze hinter Wänden werden nicht als direkt erreichbar behandelt; Ziele mit benachbarten Lava-/Feuer-/Magma-Blöcken werden ausgelassen. Sobald ein Block im Fadenkreuz liegt, wählt AutoMine das geeignetste Werkzeug aus der Hotbar.

Diese Funktion ist eine lokale Zielerfassung, keine vollständige Minenexpedition: Tunnelbau, Wegplanung zu verdeckten Erzen, Inventar- und Haltbarkeitsplanung sowie In-Game-Verifikation sind weitere Arbeitsschritte.

## Tests

```bash
cd agent
python -m unittest discover -v
```

## Grenzen

AutoEat kann Nahrung nur aus der Hotbar verwenden. Die Mod überwacht Gesundheit, Hunger und Ausrüstung lokal. Der Food Production Planner gibt aktuell Hinweise; autonomes Farmen, Ernten, Kochen, Crafting und Verschieben von Items benötigen zusätzliche Interaktions- und Weltbeobachtungsfunktionen.

Die Erfahrungsdatenbank protokolliert beobachtete Bewegungsresultate; sie trainiert keine Modellgewichte. Die aktuelle Version kann noch nicht Minecraft autonom durchspielen. Crafting, echtes Abbauen mit Werkzeugwechsel, Sell-GUI-Interaktion, Elytra-/Boots-Steuerung, Farm- und Lagerlogik sowie Nether-/Stronghold-/End-Progression sind noch nicht implementiert.
