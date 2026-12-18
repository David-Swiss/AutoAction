# AutoAction

Fabric-Client-Mod für Minecraft Java 26.3. Eigenständiges Projekt, getrennt von MARCO.

## Build-Ziel

- Minecraft Java 26.3
- Java 25
- Fabric Loader 0.20.1
- Fabric API 0.166.2+26.3
- Gradle 9.8.0
- Mod-Menü mit ALT GR / rechter Alt-Taste
- Dunkles Navy-Design mit Neon-Grün

## Module und Agent

Das ALT-GR-Menü enthält die Kategorien Navigation, Player, Movement, Inventory, Economy, Combat, Skill Tree, HUD und Safety. Modulzustände werden in config/autoaction.properties gespeichert.

Der optionale lokale Python-Agent kommuniziert über eine token-geschützte Loopback-Bridge (127.0.0.1:38761). Er nutzt ein lokal gestartetes Ollama-Modell für die Bewegungsplanung. A*-Navigation, Aufgabenplanung und deterministische Sicherheitsprüfungen können ohne Modell arbeiten. Es werden keine Cloud-KI-API-Gebühren benötigt.

## Aktuell implementierte Grundlagen

- Beobachtung von Inventar, Ausrüstung, Position, Dimension, geladenen Blöcken, nahen Spielern und lebenden Entitäten.
- Lokale A*-Wegplanung auf beobachteten Blöcken; unbekannte Felder werden nicht als sicher angenommen.
- AutoMine: sichtbare Erz-Ziele erkennen und passendes Werkzeug aus der Hotbar wählen.
- AutoFarm: reife, sichtbare Standard-Feldfrüchte erkennen, ernten und mit passenden Samen aus der Hotbar wieder bepflanzen.
- AutoEat, AutoTotem, AutoFishing, AutoEscape, Hazard Scanner, Food Manager und Durability Alert.
- AutoSell: nur klar betitelte Sell-Menüs werden verarbeitet; normale Kisten werden nicht automatisch geleert.
- Economy Assistant: /bal wird beim ersten Agent-Start pro Server geprüft. Mit aktiviertem Economy Assistant werden /ah, /shop und /baltop einmalig und nur lesend untersucht. Es werden keine Käufe ausgelöst.
- Mob Combat: optionale, begrenzte Verteidigung gegen nahe feindliche Minecraft-Mobs mit Waffe; bei Druck wird ein vorhandenes Schild genutzt. Spieler und passive Tiere werden nicht als Ziele ausgewählt.
- Skill Tree: Freischaltungen werden aus tatsächlich beobachteten Inventar-, Ausrüstungs-, Welt- und Economy-Daten abgeleitet.
- AltoClef-inspirierter, deklarativer Ressourcen-Katalog für Survival-Aufgaben; priorisiert beobachtete Materialdefizite und unterdrückt normale Aufgaben bei erkannten Notfällen. Er plant Schritte, führt sie aber noch nicht automatisch aus.
- Lokale SQLite-Erinnerung für Aufgaben, Wegpunkte, Bewegungsresultate und Serverprofile.

## Lokalen Agent starten

1. Mod installieren und Minecraft starten.
2. Im ALT-GR-Menü KI-Agent und AutoWalk einschalten.
3. Für Economy, Mob Combat, AutoSell und Skill Tree die jeweiligen Module einschalten.
4. Ollama mit einem lokalen Modell starten (Standard: qwen2.5:3b).
5. Agent starten:

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token"
```

Für ein gespeichertes Koordinatenziel:

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token" --goal 120 64 -35
```

## Tests und Build

```bash
cd agent
python -m unittest discover -v
```

Danach im Projektstamm:

```bash
gradle build
```

GitHub Actions führt Python-Tests und den Gradle-Build aus.

## Noch nicht vollständig

AutoAction ist noch keine vollständig autonome Minecraft-Durchspiel-KI. Insbesondere fehlen oder sind nur teilweise vorhanden: echtes Crafting/Smelting mit GUI-Ausführung, vollständiges Farmen mit Wiederbepflanzung, Lagerlogik, robuste automatische Inventarverwaltung, Langstrecken-/Nether-/Stronghold-Navigation, Elytra-/Boot-/Trident-Reiserouten, automatische Marktpreis-/Lore-Auswertung und eine vollständig integrierte Survival-Progression. Mob Combat und Economy-Menü-Erkennung benötigen In-Game-Tests auf den Zielservern.

Ein erfolgreicher CI-Build beweist die Kompilierung und automatisierte Tests, nicht die zuverlässige Funktion auf jedem Server. Server-Plugins können Befehle und Menüs unterschiedlich implementieren.

## Modrinth-Veröffentlichung

Der Release-Workflow kann fertige Beta-JARs automatisch zu Modrinth hochladen. Dafür müssen im GitHub-Repository unter **Settings → Secrets and variables → Actions** ein Secret `MODRINTH_TOKEN` und eine Variable `MODRINTH_PROJECT_ID` gesetzt sein. Ohne beide Werte wird der Modrinth-Schritt übersprungen; GitHub-Releases und Builds bleiben davon unabhängig. Die Modrinth-Projektseite muss vorher angelegt und freigegeben sein. Die Veröffentlichung ist als Beta markiert, bis die Funktionen zusätzlich in Minecraft 26.3 praktisch getestet wurden.

## Steuerzentrale

Mit **Rechte Alt (AltGr)** öffnest du die AutoAction-Steuerzentrale. Links wechselst du zwischen den Kategorien, in der Mitte aktivierst du verfügbare Module und rechts siehst du – bei genügend Fensterbreite – den Live-Status. Nicht verfügbare Funktionen sind ausdrücklich als **GEPLANT** markiert und lassen sich nicht versehentlich aktivieren.

Jede Moduländerung wird in `config/autoaction.properties` gespeichert. **ALLE MODULE AUS** deaktiviert die AutoAction-Module. Der lokale Agent wird beim Spielstart nicht mehr ungefragt eingeschaltet: Aktiviere **KI-Agent** und bei gewünschter Bewegung zusätzlich **AutoWalk** selbst.

## Veröffentlichung

Die vorbereitete Version ist **0.1.3-beta** für Fabric auf Minecraft 26.3 und Java 25. Vor dem Upload müssen im GitHub-Repository unter **Settings → Secrets and variables → Actions** gesetzt sein:

- Secret `MODRINTH_TOKEN`: persönlicher Modrinth-API-Token.
- Variable `MODRINTH_PROJECT_ID`: Projekt-ID der zuvor angelegten AutoAction-Projektseite.

Der Release-Workflow erstellt das GitHub-Release und lädt die JAR nur dann zusätzlich zu Modrinth hoch, wenn beide Werte vorhanden sind. Die Modrinth-Projektseite und ihre Moderationsfreigabe werden nicht automatisch angelegt.
