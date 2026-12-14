# AutoAction

Fabric-Client-Mod für **Minecraft Java 26.3**. Eigenständiges Projekt, getrennt von MARCO.

## Zielplattform

- Minecraft Java 26.3
- Java 25
- Fabric Loader 0.20.1
- Fabric API 0.166.2+26.3
- Gradle 9.8.0
- Mod-Menü: rechte Alt-Taste / AltGr
- Dunkles Navy-Design mit Neon-Grün

## Installation

1. Installiere Minecraft Java 26.3 mit Fabric Loader 0.20.1 und Fabric API 0.166.2+26.3.
2. Installiere eine Java-25-Laufzeit.
3. Öffne den [GitHub-Actions-Build](https://github.com/David-Swiss/AutoAction/actions).
4. Wähle den neuesten erfolgreichen Build des gewünschten Branches und lade unter **Artifacts** die Datei **AutoAction-26.3** herunter.
5. Entpacke das ZIP und kopiere die normale `.jar`-Datei (nicht `-sources.jar`) in den Minecraft-Ordner `mods`.
6. Starte Minecraft. Öffne das Menü mit rechter Alt-Taste / AltGr.

Ein grüner CI-Build bestätigt Kompilierung und automatisierte Tests. Er ersetzt keinen In-Game-Test. Verwende für den ersten Funktionstest eine eigene Einzelspielerwelt oder einen Server, auf dem du ausdrücklich testen darfst.

## Agent automatisch starten

Der Python-Agent wird beim Start des Minecraft-Clients automatisch vorbereitet und gestartet. Die Mod extrahiert die benötigten Python-Dateien nach `config/autoaction/agent`, erstellt das Bridge-Token unter `config/autoaction-agent.token` und startet den Agent-Prozess. Beim Beenden von Minecraft wird der Prozess gestoppt.

Voraussetzungen:

- Python 3 muss installiert und über `python3`, `python` oder unter Windows über `py -3` erreichbar sein.
- Für die freie lokale Bewegungsplanung wird standardmäßig Ollama mit dem Modell `qwen2.5:3b` erwartet. Installiere Ollama und lade das Modell mit `ollama pull qwen2.5:3b`.
- Der Agent kommuniziert ausschließlich über die lokale Bridge `127.0.0.1:38761`; die Bridge verlangt das automatisch erstellte lokale Token.
- Fehlt Python, zeigt das GUI einen entsprechenden Status. Fehlt Ollama, hält die freie Modellbewegung an; deterministische Sicherheits- und Beobachtungsfunktionen können weiterhin arbeiten.

Der Agent schreibt sein Protokoll nach `config/autoaction/agent/agent.log`. Die lokale Erfahrungsdatenbank wird neben der Token-Datei gespeichert. Die lokale Wissensdatei bleibt bei Mod-Updates erhalten.

## Module und Funktionen

Das ALT-GR-Menü enthält Kategorien für Navigation, Spieler, Bewegung, Inventar, Economy, Combat, Skill Tree, HUD und Safety.

Vorhandene Grundlagen:

- Beobachtung von Inventar, Ausrüstung, Position, Dimension, geladenen Blöcken, nahen Spielern und lebenden Entitäten.
- Lokale A*-Wegplanung auf der begrenzten beobachteten Blockkarte; unbekannte Felder gelten nicht als sicher.
- AutoMine: erkennt direkt sichtbare Erz-Ziele und wählt ein passendes Werkzeug; kein vollständiger Tunnelbau.
- AutoFarm: erkennt direkt sichtbare reife Standardfeldfrüchte und kann sie mit passenden Samen aus der Hotbar wieder bepflanzen; automatische Lagerung und Vorratsbeschaffung fehlen.
- AutoEat, AutoTotem, AutoFishing, AutoEscape, Hazard Scanner, Food Manager und Durability Alert.
- Mob Combat: begrenzte Verteidigung gegen nahe feindliche Minecraft-Mobs; Spieler und passive Tiere werden nicht als Ziele gewählt.
- AutoSell: verarbeitet nur klar erkannte Sell-Menüs und verschiebt standardmäßig ausschließlich freigegebene Farmprodukte. Erze/Barren, Nahrung, Werkzeuge, Rüstung und Baumaterial sind standardmäßig ausgeschlossen.
- Economy Assistant: liest /bal, /ah, /shop und /baltop nur lesend aus. Er löst keine Käufe aus.
- Sichtbare Leaderboard-Auswertung: nur explizit beobachtete Ränge und Guthaben werden übernommen; unvollständige Menüseiten gelten nicht als vollständige Top 1000.
- Lokale SQLite-Erinnerung für Aufgaben, Wegpunkte, Beobachtungen und Serverprofile.
- Sponge-Schematic-Inspektor v2/v3 und deterministische Bauplanung. Die aktuelle Version platziert daraus noch keine Blöcke automatisch.

## Farm-Challenge und Economy-Ziel

Der Live-Challenge-Monitor kann eine vom Spieler festgelegte Farm und eine Sponge-Schematic überwachen:

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token" \
  --challenge-farm "Iron Farm" --challenge-schematic "PFAD/iron-farm.schem" \
  --challenge-target "10B"
```

Der automatische Mod-Start verwendet den normalen Agent-Modus ohne Challenge-Parameter. Der eigenständige CLI-Aufruf oben ist für einen manuellen Monitorlauf gedacht. Der Monitor beobachtet Inventar und lesbare Guthabenwerte und erstellt Material-/Zielraten-Auswertungen. Er baut nicht autonom, kauft nicht im AH und verkauft nicht selbstständig, um ein Ziel zu erreichen.

10B in sieben Tagen ist ein Rechenziel, keine Prognose oder Zusage. Die tatsächliche Erreichbarkeit hängt von Serverregeln, Markt, Farmleistung und Spielzeit ab.

## Tests und Build

Python-Tests lokal ausführen:

```bash
cd agent
python -m unittest discover -v
```

Java-Mod bauen:

```bash
gradle build
```

GitHub Actions führt die Python-Tests und den Java-25-/Gradle-Build aus und stellt bei Erfolg das Mod-JAR als Artifact bereit.

## Noch nicht vollständig

AutoAction ist **noch keine vollständig autonome Minecraft-Durchspiel-KI**. Insbesondere fehlen oder sind nur teilweise vorhanden:

- GUI-Crafting und Smelting mit zuverlässiger Ausführung
- vollständige Inventar-, Lager- und Vorratsverwaltung
- autonome Farm-Bauausführung und Live-Schematic-Platzierung
- automatische AH-Käufe/Orders und vollständige Verkaufsketten
- vollständige mehrseitige Top-1000-Erfassung
- robuste Fernnavigation sowie sichere Nether-/Stronghold-/End-Reisen
- Elytra-/Boot-/Trident-Routen und vollständige Survival-Progression

Ein erfolgreicher Build beweist nicht, dass alle Module auf jedem Server funktionieren. Minecraft-Server und Plugins unterscheiden sich; die Funktionen müssen im erlaubten Testumfeld im Spiel überprüft werden.
