# Prüfprotokoll GYM.OS 4.0

- Lokale JVM-Tests mit JDK 17. 17 LogicTest, 8 ScenarioTest und 9 V4Test bestanden. Schwerpunkte sind Satzberechnung und Coach, Backup und Fehlerfälle, Pausengeneration, Datumsgrenzen, ungültige Plandaten, Kopie mit neuen IDs, Gerätemapping, Erholung, 5,5 t, UTC-Kalenderzeiten und Challenge-Validierung.
- SQLite über tools/check_migrations.py. Migrationen 1 → 4, 2 → 4 und 3 → 4 mit 16 Tabellen bestanden. Geprüft wurden Sitzung, Pause, Ziel, Notiz, Satz, Fremdschlüssel und Eindeutigkeit. Diese Prüfung läuft außerhalb von Android.
- tools/check_contrast.py bestanden. Dunkle Schrift auf Lime 13,95 zu 1. Keine visuelle Abnahme.
- tools/check_content.py und [Inhaltsbericht](inhalte.txt). Alle 108 alten IDs und die vier Geräte für Schulterheben im JVM-Test geprüft. Kombinierte Formulierungen wiederholen Satzteile. Die Dokumentation beschreibt die offenen Qualitätsgrenzen.
- Das Beispiel docs/plan.json wurde mit Python jsonschema gegen das mitgelieferte Schema geprüft. Der JVM-Test importiert einen exportierten Plan, auch innerhalb eines Markdown-Codeblocks. Das Kleben, die Dateiauswahl und das Sharesheet unter Android sind offen.
- Clean Build mit allen 88 Gradle-Aufgaben erfolgreich. Android Lint meldet null Fehler und eine Warnung wegen targetSdk 35 (OldTargetApi).
- Debug-APK und Test-APK gebaut. Paket de.gymos, Versionscode 6, minSdk 26, compileSdk 36, targetSdk 35. Auf einen Wechsel des Ziel-SDK wurde bis zur Geräteabnahme verzichtet. Das Zertifikat der Debug-APK stimmt mit 3.0.2 überein.
- connectedDebugAndroidTest für DatabaseTest gestartet. Der Android-11-Emulator ohne KVM erreichte keinen stabilen Paketdienst. Gradle meldete ShellCommandUnresponsiveException und Unknown API Level. Es wurde kein Gerätetest erfolgreich abgeschlossen. Insbesondere fehlen der instrumentierte Import mit Transaktionsabbruch, der Room-Upgrade-Test auf Android, UI-Screenshots und die Hardwareprüfungen aus [Version 4](version-4.md). Für API 26 und 36 stand kein betriebsbereites Testgerät zur Verfügung.
- Keine Übertragung an GitHub und kein Release.
