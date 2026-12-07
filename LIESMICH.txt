# BSBEconomy Ultimate – V4 Development Build

Fabric-Mod mit eigener Economy-Oberfläche für Minecraft 26.3 / Java 25.

## Neu in V4 (Entwicklungsstand)

### Oberfläche und Benachrichtigungen
- Menüfläche vergrößert und um den Reiter **Glücksrad & Lotto** ergänzt.
- Neue animierte Glücksrad-Grafik im Menü. Der tatsächliche Gewinn wird weiterhin ausschließlich serverseitig ausgelost.
- Eigene Benachrichtigungskarten unten links statt der bisherigen System-Toasts.
- Selbst-Benachrichtigungen verwenden `!`; Direktnachrichten zeigen den Absendernamen und ein farbiges Initialen-Symbol.
- Das Initialen-Symbol ist ein Platzhalter; gerenderte Minecraft-Spielerköpfe sind noch nicht integriert.

### Glücksrad
- Ein kostenloser Dreh pro Kalendertag.
- Geld- und XP-Belohnungen.
- Seltenes Jackpot-Ereignis (1 zu 250) mit 10.000 Coins.
- Die letzten zehn Dreh-Ergebnisse werden pro Spieler in SavedData gespeichert.
- `/wheel spin` und `/wheel history`.

### Lotto
- `/lotto buy` kauft ein Ticket mit Zufallszahl.
- `/lotto buy <1-49>` kauft ein Ticket mit selbst gewählter Zahl.
- `/lotto info`, `/lotto help`, `/lotto history` und `/lotto winners`.
- Jackpot wächst durch Ticketkäufe; Treffer teilen den Jackpot.
- Automatische wöchentliche Ziehung, sofern Tickets vorhanden sind. Der Server muss dafür laufen.
- Admin-Befehl `/lotto draw` bleibt verfügbar.

### Marktplatz und Admin-Menü
- GUI-Feld für den Preis beim Einstellen des Items in der Haupthand.
- Jedes Angebot erhält eine eigene ID; gleiche Itemtypen können mehrfach angeboten werden.
- Admin-Menü erhält Schnellaktionen für Backup und Wartungsmodus an/aus.
- Bestehende Admin-Rollen, Moderationsbefehle, Backups, Events, Kistenshops und Kursmarkt bleiben im Projekt.

## Bereits vorhandene Projektfunktionen
- Konten, Zahlungen, Shop, tägliche Belohnungen, XP und Erfolge
- Freunde, Direktnachrichten, TPA und Ignore-Liste
- Marktplatz, virtueller Kursmarkt und physische Kistenshops
- Verschiebbares HUD und Menü-Tastenkürzel 1–9 (neuer Reiter zusätzlich über Taste 0)
- Admin-Rollen, Wartungsmodus, Backups und Event-Kommandos

## Wichtige Grenzen dieses Entwicklungsstands
- Noch kein erfolgreicher Gradle-Build in dieser Umgebung: installiert ist Java 21, benötigt wird Java 25; Gradle ist hier nicht vorhanden.
- Die neue Benachrichtigung verwendet aktuell Initialen statt echter Spielerköpfe.
- Die Lotto-Auswahl eigener Zahlen funktioniert über den Befehl; ein grafischer Zahlen-Picker ist noch nicht eingebaut.
- Die Glücksrad-Animation ist eine Menüanimation; die Ziehung wird serverseitig ausgeführt, aber eine vollständige Gewinnrad-Sequenz mit synchronisiertem Ergebnis fehlt noch.
- Der Marktplatz zeigt bestehende Angebote derzeit weiterhin über `/market list` im Chat; ein vollständiges grafisches Live-Angebotsraster mit Kaufdialog ist noch offen.
- Die automatische Wochenziehung läuft nur, solange der Server aktiv ist.
- Minecraft 26.3 ist das konfigurierte Ziel. Vor Veröffentlichung muss der Build in GitHub Actions erfolgreich sein und auf einem Testserver geprüft werden.

## Build
GitHub Actions nutzt Java 25 und Gradle 9.8.0. Push auf GitHub oder manueller Workflow-Start erzeugt die JAR als Artifact.

```bash
gradle build --no-daemon --no-configuration-cache
```

Vor Aternos-/CurseForge-Veröffentlichung: Build-Log prüfen, Client und Dedicated Server testen, SavedData-Backup erstellen.
