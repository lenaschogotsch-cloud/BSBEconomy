# BSBEconomy – Fabric 26.3

Dieses Projekt kombiniert Etappe 4 als Basis mit den Ersetzungen und neuen Dateien aus Etappe 5.

## Automatischer Build auf GitHub

1. Lade den gesamten Inhalt dieses Ordners in dein GitHub-Repository hoch.
2. Oeffne im Repository den Tab **Actions**.
3. Waehle **Build BSBEconomy** und starte **Run workflow**, oder pushe einen Commit.
4. Wenn der Lauf erfolgreich ist, oeffne den abgeschlossenen Workflow-Lauf.
5. Lade unter **Artifacts** `BSBEconomy-Fabric-26.3` herunter.
6. Entpacke das Artifact. Darin liegt die Mod-JAR.

## Lokal bauen

Voraussetzungen: JDK 25 und Gradle 9.6.0.
Im Projektordner ausfuehren:

    gradle build

Die gebaute JAR liegt danach unter `build/libs/`.

Hinweis: Die Quellen wurden zusammengefuehrt und die Build-Konfiguration ergaenzt.
Ein erfolgreicher Minecraft/Fabric-Kompiliervorgang wurde hier noch nicht ausgefuehrt.
Falls GitHub Actions einen Java- oder Minecraft-API-Fehler meldet, benoetigt der betroffene
Quellcode eine Anpassung; der Build-Log zeigt die genaue Datei und Zeile.
