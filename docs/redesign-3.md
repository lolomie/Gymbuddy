# GYM.OS 3.0 · Umbau und Abnahme

## Bestand und Arbeitsplan

1. Die gemeinsame Basis in Shell umfasst Farben, Typografie, Schaltflächen, Felder, Auswahl, Hinweise, Dialoge und bildschirmfüllende Detailseiten. Zuerst Design und Navigation umstellen.
2. Heute und Coach aus einem gemeinsamen Datenstand aufbauen. Empfehlungen, Belege, Annahme, Änderung, Ablehnung, Folgetest, Rückblick und die drei Ausblicke verbinden.
3. Training mit Planliste, Vorlagen, Editor, Tageskopie, Satzzielen, Bibliothek und Übungsdetails erhalten. Die aktive Übung, den Satzeditor, Pause, Notizen und den separaten Abschluss neu anordnen.
4. Fortschritt mit Analyse, Übungsauswahl, Zeitfiltern, Diagrammen, Tabellen, Rekorden, Verlauf, Kalender und historischen Details verbinden.
5. Einstieg, Zeitplanung, Fokus, Profil, Zielphasen, Messwerte, Erinnerungen, Export, Wiederherstellung und Löschbestätigungen überarbeiten.
6. Regeln, Lesbarkeit, Bedienwege, bestehende Daten, Build und Signatur prüfen. Die Geräteabnahme separat ausweisen.

Die Ausgangsversion 2.0 liegt als Projektarchiv und APK vor. Room und JSON stehen bei Version 3. Die Umgestaltung erfordert keine Schemaänderung.

## Umsetzung und Prüfstand

Die App heißt GYM.OS 3.0, verwendet versionCode 3 und läuft ab Android 8. Das Paket de.gymos und das Signaturzertifikat stimmen mit der vorliegenden 2.0-Debug-APK überein. Wer die bisherige Debug-APK nutzt, kann Version 3 darüber installieren. Vorher das vollständige JSON über die Einstellungen sichern. Eine Deinstallation entfernt lokale Daten.

| Bereich | Umsetzung |
| --- | --- |
| Shell, Cockpit und Ziele | Vier Hauptziele, Profilzugang, Rückkehr zur aktiven Einheit, Coach-Karte, Wochenring, Zielwahl, Phasen und Messwerte |
| Coach und Wochenbericht | Übungsauswahl, Etappenziel, Regelbegründung, Herkunft, anpassbarer Einzelversuch und Ergebnis aus abgeschlossenen Sätzen. Für die persönliche Etappe und die Trainingsvorgabe gelten getrennte Bedingungen. |
| Training | Übungsauswahl direkt über der Eingabe, aktueller Satz zuerst, kompakte bestätigte Sätze, aufklappbare Reserve und expliziter Abschluss mit Wechsel in die Ergebnisansicht |
| Analyse und Verlauf | Umschaltung zwischen Analyse und Verlauf, auswählbare Diagramme, bedingter Ausblick mit gestrichelter Linie, Kalender und Detailkorrektur. Lange Listen laden in Gruppen von 20 Einheiten. |
| Gemeinsame Bedienflächen | Hell und Dunkel, asymmetrische Coach-Flächen, Eingaben, Bestätigungen, Übungsbibliothek, Vorlagen, Planeditor, Zeit- und Datumsauswahl, Erinnerungen und Datensicherung |

Die Quelltexte für Datenmodelle, Datenbank, Store, Trainingskatalog, bestehende Statistik- und Prognoseformeln sowie die exportierten Schemata sind gegenüber dem 2.0-Archiv unverändert. Die Coach-Erweiterungen nutzen die bisherige Entscheidungslogik. Das Paket enthält keine Internetberechtigung. Systembackups bleiben deaktiviert.

### Automatische Prüfungen

- 21 JVM-Tests erfolgreich, darunter der vollständige Beispielsatz aus drei realitätsnahen Testsätzen mit 60 kg, 10/10/9 und einer Zielvorgabe von 3 × 10. Der Folgetest unterscheidet ein erreichtes Ziel von abweichender Last, fehlenden Sätzen und einem offenen Training.
- Der Farbtest prüft die definierten Text- und Hintergrundpaare. Auf Lime erreichen #17210F und #263317 jeweils 13,95 und 11,22 zu 1. Das kleinste geprüfte Verhältnis der übrigen Textfarben beträgt 5,83 zu 1. Diese Rechenprüfung erfasst keine gerenderten Bildschirmzustände.
- Beide SQL-Pfade überstehen den SQLite-Test für 16 Tabellen. Geprüft wurden unter anderem der Erhalt der laufenden Einheit, Pause, Ziel 4, Übungen und Sätze. Die JVM-Tests decken auch die JSON-Formate 2 und 3 ab.
- Die Debug-APK und die Test-APK wurden gebaut. Zertifikat und Ausrichtung der Debug-APK wurden geprüft. Android Lint meldet im abschließenden Lauf keine Befunde.

### Offene Geräteabnahme

Sieben Android-Tests wurden kompiliert. Der Aufruf von connectedDebugAndroidTest endete mit „No connected devices!“. ADB sieht kein Gerät. Der vorhandene Softwareemulator konnte ohne KVM keinen stabilen Android-Systemprozess bereitstellen. Es liegen keine Vorher-Nachher-Screenshots vor.

Auf einem Testgerät Version 2 und anschließend Version 3 mit identischen Testdaten öffnen. Heute, Coach, Training, Fortschritt, Zielwahl und Einstellungen in beiden Designs vergleichen. Den Bankdrücken-Satz bei 320 dp und 200 Prozent Schrift auf vollständigen Umbruch, Scrollbarkeit, Kontrast und TalkBack prüfen. Auch den Wechsel zwischen Übungen, das einmalige Vormerken, den Kaltstart mit aktiver Pause, den Ergebnisbildschirm und die Android-Dateiauswahl prüfen. Die Tests für den Textumbruch und für den vollständigen Ablauf über Room sind vorbereitet. Die tatsächliche Geräteabnahme steht aus.

### Reproduktion

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
python3 tools/check_contrast.py
python3 tools/check_migrations.py
./gradlew :app:connectedDebugAndroidTest
```

Der letzte Befehl benötigt ein laufendes Android-Testgerät. Die App liegt nach dem Build in app/build/outputs/apk/debug/app-debug.apk.
