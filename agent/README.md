# AutoAction KI-Agent (erste lokale Bridge)

Diese Erweiterung ist ein erster, bewusst begrenzter Agent-Prototyp für Minecraft 26.3.

## Was bereits enthalten ist

- Die Mod öffnet einen TCP-Endpunkt ausschließlich auf `127.0.0.1:38761`.
- Beim Start wird ein zufälliges Zugriffstoken in `config/autoaction-agent.token` abgelegt.
- Der externe Agent kann Position, Blickrichtung, Gesundheit, Bodenstatus und Dimension abfragen.
- Er darf nur kurzzeitige Bewegungsaktionen auslösen: vorwärts, rückwärts, links, rechts, springen und schleichen.
- Jede Aktion ist auf maximal 10 Spielticks begrenzt. Kein Angriff, kein Item-Einsatz, keine Chatnachrichten und keine Serverbefehle.
- Die KI läuft lokal über Ollama; es wird kein kostenpflichtiger API-Schlüssel benötigt.

## Start

1. Baue und installiere die Mod in deiner Modrinth-Instanz.
2. Starte Minecraft und aktiviere im AutoAction-Menü das Modul **KI-Agent**.
3. Installiere/öffne Ollama separat und lade ein passendes lokales Sprachmodell.
4. Starte das Skript mit Python 3:

```bash
python agent/agent.py --token-file "PFAD/ZU/DEINER/INSTANZ/.minecraft/config/autoaction-agent.token"
```

Optional kannst du das Modell angeben:

```bash
python agent/agent.py --token-file "..." --model "qwen2.5:3b"
```

## Protokoll

Der Bridge-Port akzeptiert pro TCP-Verbindung genau eine JSON-Zeile. Jede Anfrage benötigt das Token:

- Beobachten: `{"token":"…","type":"observe"}`
- Bewegung: `{"token":"…","type":"action","keys":["forward","jump"],"ticks":4}`

Nur Loopback-Verbindungen sind möglich. Der Token darf nicht veröffentlicht oder an andere weitergegeben werden.

## Grenzen dieses ersten Prototyps

Die Beobachtung enthält aktuell nur Spielerdaten, noch keine Blockkarte oder Bildschirmbilder. Das Modell kann deshalb noch keine verlässliche Navigation, Minenplanung oder Hinderniserkennung leisten. Diese Datenaufnahme und ein echter Navigationsplaner sind die nächsten Ausbauschritte. Ingame-Tests sind vor einem Release erforderlich.
