# BSBEconomy Ultimate – Phase 3

Mod-ID und sichtbarer Name bleiben **bsbeconomy / BSBEconomy**.

## In dieser Phase ergänzt

### Grafische Menüseiten
- Neue Seiten **Marktplatz** und **Kursmarkt** im Economy-Menü.
- Marktplatzseite verlinkt die serverseitigen Angebotsbefehle.
- Kursmarktseite zeigt GOLD / IRON / DIAMOND und bietet Schnellaktionen zum Kaufen/Verkaufen einer Einheit.
- Die Seiten verwenden das vorhandene BSBEconomy-Theme.

### Physische Kistenshops
- `/playershop create <pos> <preis>` (pos als x y z, z. B. `10 64 -20`) – erstellt einen Shop auf einem Container mit einem Artikel, der bereits in der Kiste liegt.
- Rechtsklick auf den Shop-Container kauft einen vollständigen Stack des eingestellten Artikels.
- Der Preis wird serverseitig geprüft; der Verkäufer erhält das Geld auch offline.
- `/playershop remove <pos>` (pos als x y z) – Besitzer oder Admin kann den Shop entfernen.
- Schilder-Shops sind in dieser Phase noch nicht enthalten.

### Admin-Sicherheit
- `/bsbsecurity role set <spieler> <player|mod|admin>` – OP kann Rollen vergeben.
- `/bsbsecurity role show <spieler>` – Rolle anzeigen.
- `/bsbsecurity warn <spieler> <grund>` – Mod/Admin kann Verwarnungen protokollieren.
- `/bsbsecurity kick <spieler> <grund>` – Mod/Admin kann Spieler kicken.
- `/bsbsecurity balance <spieler> <betrag>` – Admin kann Kontostände ändern; Änderung wird protokolliert.
- `/bsbsecurity maintenance on|off|status` – Wartungsmodus; Admins bleiben zugelassen.
- `/bsbsecurity backup` – erstellt ein ZIP-Backup der BSBEconomy-SavedData-Dateien unter `world/backups/bsbeconomy/`.

### Events
- `/bsevent boss spawn <belohnung>` – spawnt einen Warden-Eventboss; beim Tod durch einen Spieler erhält der Killer die Belohnung.
- `/bsevent treasure start <hinweis>` – setzt den Schatz am Standort des ausführenden Admins; die erste Person in unmittelbarer Nähe erhält den Preis.
- `/bsevent tournament start <minuten> <preisgeld>` – startet einen Timer. Nach Ablauf wird das Preisgeld automatisch anhand der Top-3-Wertung verteilt (60/30/10 Prozent).
- Für Turnierpunkte weiterhin `/bsevent tournament score <spieler> <punkte>` (Admin) und `/bsevent tournament top` verwenden.

## Noch offen – nicht als fertig ansehen

- Drag-and-drop-HUD-Editor mit Speicherung der Position
- Vollständige Controller-Navigation und separate Touch-Oberflächen
- Grafische Angebotslisten mit Live-Synchronisierung, Kaufdialogen und Verkaufsformular
- Schilder-Shops zusätzlich zu Kistenshops
- Automatisierte Boss-Teilnehmerliste/Schadenserfassung und Event-Bossbar
- Schatzkisten-Block mit zufälligen Weltpositionen und mehreren Hinweisen
- Turnier-Anmeldung mit verifizierter Spielwertung; aktuell wird die bestehende gespeicherte Punktewertung verwendet
- Vollständiges Rollback aller Wirtschaftsvorgänge und feinere Moderations-Audit-Ansicht

## Build

Projektziel: Minecraft 26.3, Java 25. GitHub Actions richtet Java 25 ein und baut mit Gradle.
Ein erfolgreicher Build wurde in dieser Umgebung nicht ausgeführt: hier steht nur Java 21 und kein Gradle-Programm zur Verfügung. Bitte GitHub Actions ausführen und den Build-Log prüfen, bevor die JAR auf einem produktiven Server installiert wird.

### Bedienung
- Im Hauptmenü wechseln die Tasten `1` bis `9` zwischen den Menüseiten.
- Die Geld-/Levelanzeige kann bei geöffnetem Menü mit linker Maustaste angefasst und verschoben werden. Die Position wird in `config/bsbeconomy-hud.properties` gespeichert.
- Die vorhandenen Maus-Buttons können auch per Touch-Tap ausgelöst werden, sofern Minecraft die Touch-Eingabe als GUI-Klick bereitstellt.
- Eine vollständige Gamepad-Fokusnavigation und ein eigenes Touch-Layout sind noch nicht enthalten.
