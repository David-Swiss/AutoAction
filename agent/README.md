# AutoAction – lokaler KI-Agent

## Start

1. AutoAction in Minecraft 26.3 starten.
2. Im ALT-GR-Menü KI-Agent und AutoWalk aktivieren, damit der Agent Bewegung und A*-Navigation ausführen darf.
3. Für gewünschte Funktionen Economy Assistant, AutoSell, Mob Combat und Skill Tree einschalten.
4. Ollama lokal starten (Standardmodell qwen2.5:3b).
5. Python-Agent starten:

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token"
```

Die Agent-Bridge lauscht ausschließlich auf 127.0.0.1:38761 und verlangt das lokale Token aus der AutoAction-Konfiguration.

### 10B-Challenge live überwachen

Du gibst die Farm und ihre Sponge-Schematic beim Start fest vor. Der Agent liest danach dein echtes Inventar aus der Minecraft-Bridge, vergleicht es fortlaufend mit der Materialliste und protokolliert erkannte Guthabenwerte lokal. Er wechselt niemals selbstständig auf eine andere Farm.

```bash
python agent/agent.py --token-file "PFAD/ZUR/INSTANZ/.minecraft/config/autoaction-agent.token" \
  --challenge-farm "Iron Farm" --challenge-schematic "PFAD/iron-farm.schem"
```

Optional lässt sich der Speicherort mit `--challenge-db "PFAD/challenge.sqlite"` ändern. Das ist ein read-only Planungsmonitor: Er baut nicht automatisch und tätigt keine Käufe oder Verkäufe. Bereits sichtbar erfasste AH-Angebote können als Preis-Hinweise in den Materialplan einfließen; fehlende oder unlesbare Preise bleiben offen. Der Monitor verwendet standardmäßig 10B als Ziel.


## Farm-Challenge – Economy Planner (erste Ausbaustufe)

Das Modul `economy.py` kann sichtbare Preise normalisieren, Kauf-/Verkaufskandidaten anhand von Menge und optionalen Gebühren vergleichen und den Fortschritt zu 1.000.000.000 Coins berechnen. Es gibt nur nachvollziehbare Schätzungen aus ausdrücklich übergebenen Beobachtungen zurück. Es sendet keine Befehle und führt keine Käufe oder Verkäufe aus.

Beispiel aus dem Agent-Verzeichnis:

```python
from economy import challenge_progress, rank_trades

print(challenge_progress("$250M"))
print(rank_trades([
    {"item": "minecraft:iron_ingot", "buy_price": "$100", "sell_price": "$135", "quantity": 64, "fee_percent": 5},
]))
```

Die Ausgabe markiert, ob ein Trade nach den eingegebenen Zahlen profitabel wäre. Das ist noch keine Live-Marktanalyse: Die sichtbaren AH-Listings werden als Momentaufnahme genutzt; Preise müssen vor einer späteren Kaufentscheidung erneut geprüft werden. Serverregeln und menschliche Bestätigung bleiben maßgeblich.

### 10B-Ziel in sieben Tagen prüfen

Die Zielrate lässt sich ohne erfundene Einnahmen berechnen:

```bash
python agent/economy.py --target-rate "0" --target "10B" --days 7
```

Bei Startguthaben 0 wären rechnerisch durchschnittlich rund 1,43 Milliarden Coins pro Tag bzw. 16.534,39 Coins pro Sekunde nötig. Das ist nur die erforderliche Rate, keine Prognose oder Zusage. AutoAction hat derzeit keinen verifizierten automatischen Kauf-/Verkaufs- oder Farmbetrieb, der diese Einnahmen erzeugen könnte.

## 1B Challenge – Farm-gebundener Planer

`challenge.py` ergänzt den Economy-Rechner um einen Plan für genau die Farm, die der Spieler beim Start benennt. Der Planer vergleicht die Schematic-Materialliste mit dem übergebenen Inventar, berechnet fehlende Mengen und schätzt Kosten nur für explizit übergebene, sichtbare Preise. Unbekannte Preise bleiben ausdrücklich offen. Er wählt keine andere Farm aus.

`ChallengeRunStore` speichert Startguthaben, aktuelle Balance sowie dokumentierte Einnahmen und Kosten lokal in SQLite. Beispiel:

```python
from schematic import load_schematic
from challenge import build_challenge_plan, ChallengeRunStore

schem = load_schematic("iron-farm.schem")
plan = build_challenge_plan(
    farm_name="Iron Farm",
    schematic=schem,
    inventory={"minecraft:iron_block": 12},
    market_prices={"minecraft:iron_block": "2.5k"},
    balance="250M",
)
print(plan)

store = ChallengeRunStore("challenge-runs.sqlite3")
run_id = store.start_run("Iron Farm", "250M")
store.record_event(run_id, "revenue", "1200", {"source": "farm"})
print(store.get_run(run_id))
store.close()
```

CLI-Aufruf direkt aus dem Repository:

```bash
python agent/challenge.py --farm "Iron Farm" --schematic "iron-farm.schem" \
  --inventory "inventory.json" --prices "visible-prices.json" --balance "250M"
```

Beide JSON-Dateien enthalten einfache Zuordnungen von Minecraft-Item-IDs zu Mengen bzw. sichtbaren Stückpreisen. Ohne Inventar-/Preisdatei werden keine Werte erfunden.

Das ist eine lokale Planungs- und Protokollierungsstufe, kein autonomer Handels- oder Baumechanismus. Marktpreise müssen aus klar erkennbaren Beobachtungen stammen; Käufe, Verkäufe und Bauaktionen werden nicht ausgelöst.

## Economy Assistant

Beim ersten Betreten einer Serveradresse oder Einzelspielerwelt fragt der Agent einmal /bal ab und speichert das Ergebnis in seiner lokalen SQLite-Datenbank. Der Server wird als Economy-Server, Server ohne erkanntes Geldsystem oder unbekannt klassifiziert.

Wenn Economy Assistant aktiviert ist, untersucht er /ah, /shop und /baltop einmalig pro Server. Er speichert GUI-Titel, Menütyp und eine Stichprobe sichtbarer Listings inklusive sichtbarer Lore-Zeilen und erkannter Währungsschnipsel. Diese Erkundung ist lesend: AutoAction kauft keine Items und bestätigt keine Kaufdialoge. Die zuletzt sichtbar erfassten AH-Listings werden im Challenge-Monitor als Preis-Hinweise genutzt: Für jedes Item wird aus den erkannten sichtbaren Angeboten der niedrigste lesbare Preis übernommen. Unlesbare oder fehlende Preise bleiben unbekannt; es werden keine Preise geschätzt. Da die Erfassung eine Momentaufnahme ist, müssen Preise vor einer Kaufentscheidung erneut geprüft werden. Der Economy-Status erscheint auch im Economy-Bereich des ALT-GR-Menüs.

## AutoSell

AutoSell verarbeitet nur geöffnete Container-Menüs, deren Titel eindeutig `sell`, `verkauf` oder `verkaufen` enthält. Normale Kisten und Shop-Menüs werden nicht automatisch geleert. Standardmäßig werden ausschließlich explizit freigegebene Farmprodukte (Kürbis, Melone, Zuckerrohr, Kaktus, Bambus und Kelp) übertragen. Erze/Barren, Nahrung, Werkzeuge, Rüstung und Baumaterial sind standardmäßig ausgeschlossen. Eine Erweiterung ist nur über eine ausdrücklich übergebene Item-ID-Allowlist vorgesehen. Die Funktion bleibt von einem geöffneten Sell-Menü und aktiviertem AutoSell abhängig; Server mit anders benannten Menüs benötigen eine passende Erkennung.

## Mob Combat

Mob Combat ist ein optionaler Agent-Skill. Er wählt ausschließlich nahe, als feindlich erkannte Minecraft-Mobs aus; Spieler und passive Tiere sind keine Ziele. Der Agent dreht sich zum Ziel und greift mit einem bereits gehaltenen Schwert, einer Axt oder einem Dreizack an. Bei mehreren nahen Gegnern oder niedrigerer Gesundheit kann er ein Schild in der Zweithand hochhalten. Bei geringer Gesundheit, Feuer, fehlendem Boden, wenig Nahrung, knappem Sauerstoff oder nahen Spielern stoppt er.

Er wechselt noch nicht selbstständig die Waffe, verfolgt keine Gegner über längere Strecken und beherrscht keine vollständige Kampf- oder Bossstrategie. Die Funktion wurde automatisiert getestet, aber noch nicht im Minecraft-Spiel verifiziert.

## Skill Tree

Der Skill Tree leitet Freischaltungen aus beobachteten Fakten ab: Nahrungsreserve, Werkzeuge, Waffen, Schild/Rüstung, Dimension und erkannte Economy-Funktionen. Er vergibt keine erfundenen Erfahrungspunkte und schaltet keine Gegenstände frei. Bei aktiviertem Skill-Tree-Modul zeigt der Agent freigeschaltete Fähigkeiten in der Konsole und überträgt eine Statuszeile in den Skill-Tree-Bereich des ALT-GR-Menüs.

## Navigation und Survival

- A*-Navigation: lokale, schrittweise Wegplanung auf der begrenzten beobachteten Blockkarte. Die Routenprüfung verwirft nun auch gefährliche/flüssige Stützblöcke unter den Füßen.
- AutoMine: erkennt direkt sichtbare Erze und wählt ein geeignetes Werkzeug; kein vollständiger Tunnelbau.
- AutoFarm: erntet direkt sichtbare reife Standardfeldfrüchte und pflanzt sie mit passenden Samen aus der Hotbar wieder an. Automatische Lagerung und Vorratsbeschaffung fehlen.
- AutoEat: verwendet geeignete Nahrung aus der Hotbar.
- AutoTotem: rüstet ein vorhandenes Totem in die Zweithand.
- AutoEscape: bewegt sich von nahen Spielern weg; greift nicht an und loggt nicht aus.
- Hazard Scanner, Food Manager und Durability Alert überwachen erkannte Risiken und Vorräte.

## Aufgaben und Rezeptplanung

Gespeicherte Koordinatenziele, Wegpunkte und Beobachtungs-/Fehlerprotokolle liegen lokal in SQLite. Die Rezeptplanung zeigt Materialabhängigkeiten, führt Crafting aber noch nicht selbst aus.

## Tests

```bash
cd agent
python -m unittest discover -v
```

## Bekannte Grenzen

Der Agent kann Minecraft noch nicht autonom vom Start bis zum Ende durchspielen. Es fehlen insbesondere GUI-Crafting/Smelting, vollständige Inventarverwaltung, Wiederbepflanzung, Lagerlogik, Fernnavigation, sichere Nether-/Stronghold-/End-Reisen, Elytra-/Boot-Steuerung und eine Live-Verbindung zwischen beobachteten Marktangeboten und dem 1B-Planer. Serverbefehle und Menüs unterscheiden sich je nach Plugin. Ein CI-Build ersetzt keine In-Game-Tests.

## Schematic-Inspektor (Sponge .schem v2/v3)

Der lokale Schematic-Inspektor liest Sponge-Schematic-Dateien im NBT-Format (gzip oder unkomprimiert). Er erhält Blockzustände einschließlich Richtungs-/Ausrichtungsangaben, berechnet Materialmengen und gruppiert Blöcke in Bau-Ebenen. Er verändert weder Welt noch Inventar und sendet keine Serveraktionen.

Beispiel:

```bash
python agent/schematic.py "bauwerk.schem" --report "bauwerk-report.json"
```

Mit Inventarvergleich (JSON-Datei mit Item-IDs und Mengen):

```bash
python agent/schematic.py "bauwerk.schem" --inventory "inventar.json"
```

Der Parser begrenzt Dateigröße, Blockanzahl und NBT-Verschachtelung. Aktuell werden Sponge .schem v2/v3 unterstützt; alte WorldEdit .schematic-Dateien, Minecraft-Regiondateien und modded Block-IDs benötigen eigene Importer bzw. passende Mods. Die Bauplanung ist vorbereitet, aber die automatische Platzierung ist nicht Teil dieses read-only Inspektors.

## Schematic-Bauplanung (neuer Baustein)

Das Modul `schematic_builder.py` ergänzt den Parser um einen deterministischen Einzelschritt-Planer:

- verschiebt alle Schematic-Koordinaten auf einen vom Spieler gewählten Welt-Ursprung;
- berücksichtigt vollständige Blockzustände im Plan und leitet die benötigte Item-ID ab;
- schlägt nur einen Block vor, wenn das Ziel **nachweislich Luft** ist, ein bekannter Stützblock vorhanden ist und das passende Item im Inventar liegt;
- überspringt belegte Ziele und überschreibt niemals automatisch fremde Blöcke;
- gleicht beobachtete Weltblöcke mit der Schematic ab und zählt Treffer, Abweichungen sowie unbekannte Positionen.

Die Funktionen sind aktuell eine getestete Planungs-/Abgleichschicht. Die Minecraft-Bridge liefert noch keine vollständige Platzierungs-, Slotwechsel- und Navigationsschnittstelle für diesen Bauablauf. Deshalb behauptet diese Version noch keinen autonomen Vollbau. Blockzustände mit Sonderplatzierung (z. B. Türen, Betten, Redstone, Wasser/Lava, Schienen und an Wänden befestigte Blöcke) benötigen zusätzlich passende Platzierungsregeln und In-Game-Verifikation.

Tests:

```bash
cd agent
python -m unittest test_schematic_builder -v
```


### Sichtbare Baltop-Daten und Verkaufsschutz

- Der Agent liest bis zu 128 sichtbare Menüeinträge aus einer geöffneten Economy-Oberfläche.
- `agent/leaderboard.py` übernimmt nur Einträge mit expliziter Rangnummer **und** lesbarem Guthaben. Es werden keine fehlenden Spieler oder Ränge hochgerechnet.
- `top_1000_complete` bleibt `false`, solange nicht tatsächlich alle 1.000 Ränge sichtbar und eindeutig erfasst wurden. Ein einzelner Menü-Screenshot oder eine einzelne Seite reicht nicht.
- AutoSell verschiebt standardmäßig nur eine kleine Allowlist typischer Farmprodukte (z. B. Kürbis, Melone, Zuckerrohr, Kaktus, Bambus). Erze, Barren, Nahrung, Werkzeuge und Baumaterial werden nicht automatisch verkauft. Eine Erweiterung benötigt eine explizite Item-ID-Allowlist im Aufruf von `sell_menu_transfer_plan`.
- Die 10B/7-Tage-Zielrate wird im Challenge-Monitor aus dem zuletzt sichtbaren Kontostand berechnet. Sie ist eine Sollrate, keine Einnahmenprognose.


Der Live-Challenge-Monitor verwendet standardmäßig 10B als Ziel. Mit `--challenge-target "10B"` lässt sich das Ziel explizit setzen. Der eigenständige CLI-Planer behält aus Kompatibilitätsgründen 1B als Standard und unterstützt `--target-balance 10B`.
