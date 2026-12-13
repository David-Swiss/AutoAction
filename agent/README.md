# AutoAction – lokaler KI-Agent

## Survival-Funktionen

- **AutoEat:** isst automatisch aus der Hotbar, wenn Hunger niedrig ist. Es wählt essbare Nahrung und stellt danach den vorherigen Hotbar-Slot wieder her.
- **Food Manager:** zählt essbare Vorräte im Inventar und warnt bei knappen Vorräten.
- **Food Production Planner:** erinnert bei knappen Vorräten daran, die Versorgung zu planen. Automatisches Farmen, Ernten oder Kochen ist noch nicht enthalten.
- **Health Manager:** warnt bei kritischer Gesundheit oder starkem Hunger.
- **Durability Alert:** überwacht beschädigbare Gegenstände im Inventar und warnt vor fast kaputter Ausrüstung.
- **Totem Monitor:** warnt, wenn kein Totem in der Zweithand liegt; automatisches Ausrüsten ist noch nicht enthalten.

## Start

1. Mod in einer lokalen Minecraft-Instanz installieren und starten.
2. Im AutoAction-Menü die gewünschten Survival-Module aktivieren.
3. Für den KI-Agent Ollama starten und ein lokales Modell laden.
4. Python 3 starten:

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token"
```

## Tests

```bash
python -m unittest -v test_agent.py
```

## Grenzen

AutoEat kann Nahrung nur aus der Hotbar verwenden. Die Mod überwacht Gesundheit, Hunger und Ausrüstung lokal. Der Food Production Planner gibt aktuell Hinweise; autonomes Farmen, Ernten, Kochen, Crafting und Verschieben von Items benötigen zusätzliche Interaktions- und Weltbeobachtungsfunktionen.

Die Erfahrungsdatenbank protokolliert beobachtete Bewegungsresultate; sie trainiert keine Modellgewichte. Die aktuelle KI kann Minecraft noch nicht autonom durchspielen.
