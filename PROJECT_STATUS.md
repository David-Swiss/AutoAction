# AutoAction – verbindliches Projektziel und Status

## Verbindliches Endziel

AutoAction soll Minecraft Survival vom Spielstart bis zum Abschluss der Survival-Progression möglichst vollständig selbstständig spielen können. Neue Systeme werden in das bestehende AutoAction-Projekt integriert. Bestehende Funktionen, Konfigurationen und lokale Erfahrungsdaten müssen erhalten bleiben.

## Statusdefinition

- **Geplant:** Ziel ist festgelegt, aber die Funktion ist noch nicht implementiert.
- **Implementiert:** Code ist im Repository vorhanden. Das bedeutet noch nicht, dass die Funktion im Spiel zuverlässig arbeitet.
- **Erfolgreich getestet:** Automatisierte Tests oder dokumentierte In-Game-Tests haben die Funktion erfolgreich geprüft. Bei In-Game-Funktionen muss der Test in der tatsächlichen Minecraft-Version erfolgen.

Eine erfolgreiche Kompilierung ist nur ein Build-Test und kein Nachweis für korrektes Verhalten im Spiel.

## Gesamtstatus

| Bereich | Status | Präzisierung |
|---|---|---|
| Weltwahrnehmung | Implementiert – teilweise | Lokale Blockkarte, Inventar, Ausrüstung, Position, Dimension, Spieler und nahe lebende Entitäten werden beobachtet. Kein vollständiges Weltmodell. |
| A*-Navigation | Implementiert – Prototyp | Lokale Wegsuche auf beobachteten Blöcken und schrittweise Neuplanung. Keine Fernnavigation, keine vollständige Höhlen-/Biome-/Dimensionsnavigation. |
| AutoMine | Implementiert – teilweise | Sichtbare Erz-Zielerkennung und Hotbar-Werkzeugwahl. Kein autonomer Tunnelbau oder vollständiger Ressourcenplan. |
| Essen und Sicherheitsüberwachung | Implementiert – teilweise | AutoEat, AutoTotem, Hazard Scanner, Food Manager und Stopps bei mehreren Risiken vorhanden. Vollständiges Gesundheits- und Vorratsmanagement fehlt. |
| Inventar und Ausrüstung | Implementiert – teilweise | Inventar-/Rüstungsbeobachtung und AutoTotem. Automatisches Sortieren, Reparieren, Hotbar-Management und umfassendes Ausrüsten fehlen. |
| Erfahrungsdaten | Implementiert – teilweise | Lokales SQLite-Protokoll für Beobachtungen, Fehler, Aufgaben, Wegpunkte und Serverprofile. Kein Training von Modellgewichten. |
| Aufgabenfortsetzung | Implementiert – teilweise | Aktives Koordinatenziel und Wegpunkte werden lokal gespeichert. Ein AltoClef-inspirierter Ressourcen-Katalog priorisiert beobachtete Defizite; die automatische Ausführung der Ressourcen-Aufgaben fehlt. |
| Crafting und Smelting | Implementiert – teilweise | Deterministische Rezept-/Materialplanung vorhanden; GUI-Ausführung und Ofensteuerung fehlen. |
| Automatische Inventarverwaltung | Geplant | Sortieren, Transfer, Platzmanagement und Item-Prioritäten fehlen. |
| AutoSell | Implementiert – teilweise | Python-Agent verarbeitet klar betitelte Sell-GUIs und prüft Transfers; keine konfigurierbare Item-Whitelist und noch keine In-Game-Tests. |
| Elytra- und Boots-Navigation | Geplant | UI-Einträge sind als geplant markiert; Steuerung, Start/Landung, Hindernis- und Wasserwegplanung fehlen. |
| HUD-Overlays | Geplant | Koordinaten-, Keystrokes- und FPS-Overlays sind derzeit nur als geplante UI-Einträge vorhanden. |
| Farming | Implementiert – teilweise | Sichtbare reife Standardfeldfrüchte werden erkannt und geerntet; Wiederbepflanzung erfolgt mit passenden Samen aus der Hotbar. Lagerung fehlt; In-Game-Test ausstehend. |
| Lagerverwaltung | Geplant | Kisten erkennen, Items zuordnen und Lagerbestände verwalten fehlen. |
| Höhlen-, Biom- und Struktur-Erkundung | Geplant | Langstrecken-Erkundung und systematische Kartierung fehlen. |
| Nether-Erkundung und Festungssuche | Geplant | Portalreise, sichere Navigation und Struktur-Erkennung fehlen. |
| Stronghold- und Endportal-Suche | Geplant | Enderaugen-Navigation, Stronghold-Erkennung und Portalaktivierung fehlen. |
| End-Progression | Geplant | Vollständige Endgame-Planung und Abschlussprüfung fehlen. |
| Notfall-Priorisierung | Implementiert – teilweise | Der Python-Planer erkennt mehrere kritische Beobachtungen und unterdrückt normale Aufgaben; eine aktive, getestete Flucht- und Rettungslogik ist damit noch nicht umgesetzt. |
| Alternative Strategien nach Fehlern | Implementiert – teilweise | Bewegungsfehler werden protokolliert; automatische Fehlerursachenanalyse und robuste Wiederherstellungsstrategien fehlen. |
| Economy-Erkennung | Implementiert – teilweise | /bal wird einmal pro Server geprüft und lokal gespeichert. Mit aktivem Economy Assistant werden /ah, /shop und /baltop lesend untersucht; sichtbare Lore-Zeilen und Währungsschnipsel werden erfasst. Preisnormalisierung, Marktvergleich und Profitstrategie fehlen. |
| Mob Combat | Implementiert – Prototyp | Optionales Zielen auf nahe feindliche Mobs, Angriff mit bereits gehaltener Waffe und Schildblock unter Druck. Keine Spielerziele; keine Boss-/Fernkampfstrategie; In-Game-Test fehlt. |
| Skill Tree | Implementiert – Prototyp | Observation-basierte Freischaltungen für Survival, Bergbau, Mob-Kampf und Economy. Kein XP-System; das Menü zeigt eine kompakte Statuszeile, aber noch keinen interaktiven Skill-Baum. |
| Vollständige autonome Survival-Progression | Geplant | Das verbindliche Gesamtziel ist noch nicht erreicht. |

## Erhaltungsregeln

1. Bestehende Funktionen, Spielerdaten, lokale Erfahrungsdaten und Konfigurationen dürfen bei Erweiterungen nicht unbeabsichtigt gelöscht oder zurückgesetzt werden.
2. Neue Systeme werden in AutoAction integriert; kein separates Ersatzprojekt.
3. Änderungen an Datenformaten benötigen Migration oder Rückwärtskompatibilität.
4. Jede neue Funktion erhält Tests für ihre Kernlogik.
5. In-Game-Verhalten wird erst nach Tests in Minecraft 26.3 als erfolgreich getestet markiert.
6. Sicherheitsstopps, manueller Eingriff und Not-Aus müssen Vorrang vor autonomen Aktionen haben.
7. Der Agent darf bei unvollständiger Wahrnehmung nicht so tun, als kenne er unbekannte Weltbereiche.

## Bereits vorhandene Entwicklungsgrundlagen

- Fabric-Mod für Minecraft 26.3.
- Lokale Agent-Bridge auf Loopback mit Token-Prüfung und begrenzter Bewegungs-Allowlist.
- Python-Agent mit lokalem Modellanschluss.
- Lokale SQLite-Erfahrungsdatenbank.
- Lokaler A*-Prototyp und Fortschrittsplaner.
- CI mit Python-Tests und Gradle-Build.

## Veröffentlichung

- Modrinth-Upload ist im GitHub-Release-Workflow optional vorbereitet.
- Erforderlich sind das GitHub-Secret `MODRINTH_TOKEN` und die Repository-Variable `MODRINTH_PROJECT_ID`.
- Modrinth-Releases werden als Beta markiert. Die Projektseite muss existieren; In-Game-Tests sind weiterhin erforderlich.

Dieses Dokument ist der Statusmaßstab. Statusänderungen müssen durch Code und passende Tests belegt sein.
