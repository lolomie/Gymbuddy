# GYM.OS 2.0 · Stand der Android-Übergabe

## Ausgangspunkt und Arbeitsfolge

Der Checkout Gymbuddy enthielt ein vollständiges Android-Projekt ohne eingecheckten Ausgangsstand. Android-Paket `de.gymos`, SDK 26–35, Gradle 8.11.1, AGP 8.9.2, Kotlin 2.1.20 und Room 2.7.1 bleiben erhalten. Ausgangsstand Room 2 und JSON 2. Vor dem Umbau waren `:app:tasks`, `:app:testDebugUnitTest` und `:app:assembleDebug` erfolgreich, Test und APK aus dem Gradle-Cache. Der Android-11-Emulator war ohne KVM nicht stabil startfähig. Die 20 Designseiten dienen der Gestaltung. Ihre Trainingswerte sind keine Startdaten.

Die Arbeitsfolge war Bestand sichern → Ziele und Messwerte → Bedienung → Mentor → Szenarien → Integrität und Abnahme. Die automatisierten Phasenprüfungen P0 bis P4 liefen erfolgreich. Die abschließenden Prüfungen sind unten getrennt nach JVM, SQLite, Paket und Gerät aufgeführt.

| Phase | Umgesetztes Verhalten und Beleg | Offene Prüfung und nächster Schritt |
| --- | --- | --- |
| P0 | `Shell.kt` definiert Farben, Schrift, Abstände und Karten. Logo und lokale Hantelaufnahme bleiben erhalten. `LogicTest` trennt aktive und abgeschlossene Arbeit, Vorschläge und Warm-ups. 1.640 kg im Referenzfall. | Kontrast am realen Display und in vergrößerter Systemschrift vergleichen. |
| P1 | `Goals.kt`, `GoalViews.kt`, `Store.kt` und Schema 3 ergänzen Einstieg, freiwillige Vorlage, zeitlich gültige Ziele und tägliche Grammwerte. Testfälle prüfen 79,7 und 79.7, Eingabegrenzen, Phasen und die fehlende Wiederholung bei 10/10/9. | Update mit vorhandener aktiver Einheit, Pause und Ziel 4 auf einem entbehrlichen Testgerät durchführen. Ersetzen, Abbruch und Löschen eines Messwerts prüfen. |
| P2 | Heute, Training, Fortschritt, Verlauf und Zahnrad mit Leerzuständen, Verlaufskorrektur, Plan- und Tageskopien, aktuellem Satz, separatem Abschluss und Tabellen. `DeviceTest.kt` enthält die kompakte und breite Navigation. | Test-APK ist kompiliert. 320, 360, 412, 660 dp, Hell und Dunkel, 100 % und 200 %, Tastatur, Gestenleiste und TalkBack auf Android abnehmen. |
| P3 | `Mentor.kt` und `MentorViews.kt` berechnen Rückblick, begründeten Einzelvorschlag und satzweisen Folgetest. Herkunft und Entscheidung liegen in Room. Tests prüfen unter anderem RIR, Schrittgrenzen, Teiltreffer, andere Geräte, abgelehnte und durch Korrektur oder Phasenwechsel ungültige Entscheidungen. | Auf dem Gerät vormerken, abbrechen, erneut starten, abschließen und im Verlauf korrigieren. |
| P4 | `Forecast.kt` und `Scenarios.kt` berechnen bedingte Kraft-, Gewichts- und Zeitausblicke. `ScenarioTest` prüft unter anderem Sommerzeit, Verfügbarkeit, 42–48 Minuten, 131 bzw. 109 Minuten und Vorhersagegrenzen. | Unter Alltagsbedingungen prüfen, ob der geschätzte Umfang in 25 Minuten passt. Vorhersagegüte mit echten, freiwillig bereitgestellten Daten bleibt offen. |
| P5 | `Database.kt`, `Store.kt`, `Events.kt`, `Settings.kt` und `tools/check_migrations.py` sichern Migration, JSON-Import, Reset und getrennte CSV-Dateien ab. Der abschließende Build folgt unten. | Android-Dateidialog, echte Prozessunterbrechung, Flugmodus, Pausenalarm und Zustellung bei gesperrtem Gerät prüfen. |

## Daten und Grenzen

- Der SQL-Pfad 1 → 2 ergänzt Übungsnotizen. 2 → 3 legt Profile, Phase, WeekGoal, Weighing, Schedule und Decision an. Die Tabellen haben Primärschlüssel, darunter Datum, gültig ab und Entscheidungsschlüssel. Die Tabellen aus Version 2 bleiben erhalten. Der erste Start übernimmt das bisherige Wochenziel und beginnt die Terminaufzeichnung. Historische Solltermine vor diesem Zeitpunkt sind unbekannt. Spätere Änderungen schreiben keine früheren Trainings um.
- Die Wochenberechnung verwendet lokale Montage und den Trainingsbeginn. Der Store erhält eine Uhr über Hilt. Historische Zeitstempel werden in der verwendeten Zeitzone angezeigt. Nach einem Zeitzonenwechsel kann dadurch ein Training an einer Tagesgrenze anders zugeordnet sein. Zielphasen sind tagesgenau.
- Die Regelversion, Zielphase, Übung, Trainingstag und die herangezogenen Sätze bestimmen die Gültigkeit eines Tipps. Ein abgelehnter identischer Tipp bleibt unterdrückt. Eine Vormerkung befüllt nur Vorschläge. Der Folgetest benötigt gleiche Last und alle normalen Arbeitssätze. Die App kann eine tatsächlich andere Geräteübersetzung nur anhand getrennter Übungs-IDs unterscheiden.
- JSON 3 enthält die neuen Tabellen und die Darstellung. Unveränderte JSON-2-Exporte werden übernommen. Unbekannte Formate, unvollständige Felder und ungültige Eingaben werden zurückgewiesen. Vor dem Bestätigen bleibt der Bestand bestehen. Bei Abbruch vor dem Room-Commit bleibt der alte Stand. Danach markiert `Profile.pendingLight` den offenen Abgleich von DataStore und Android-Aufträgen. Erst nach erfolgtem Abgleich wird die Markierung gelöscht. Beim nächsten Start kann der Vorgang wiederholt werden. Dieselbe Strategie gilt beim Reset.
- CSV und JSON sind unverschlüsselt. Die Sichtbarkeit des Gewichts lässt sich abschalten. Der vollständige JSON-Export behält die Daten bei. Benachrichtigungen sind für den Sperrbildschirm als geheim markiert. Pausenvibration und Erinnerungen sind getrennt konfigurierbar.

## Synthetische Prüfung der Ausblicke

`ScenarioTest.rollingEvaluation` reicht pro Folgeschritt nur den bis dahin bekannten Teil der Testreihe an die Berechnung. Die Referenz ist der zuletzt gemessene Wert. Verglichen wird jeweils derselbe Satz zugelassener Fälle.

| Reihe | Ausgaben / mögliche Fälle | Mittlerer absoluter Fehler | Referenz | Treffer der Spanne |
| --- | --- | --- | --- | --- |
| Wiederholungen, extrapolierter Endpunkt | 3 / 5 (60 %) | 0,67 Wdh. | 1,00 Wdh. | 2 / 3 |
| Gewicht, nächstes Wochenmittel | 3 / 3 (100 %) | 0,300 kg | 0,367 kg | Einzelwert |

25, 26, 27, 28 ergeben bei unveränderter Last 28–29 Wiederholungen. Bei 80,4 → 80,2 → 80,0 → 79,8 kg ergibt sich unter den Bedingungen des Tests 79,6 kg. Die kurzen synthetischen Reihen belegen ausschließlich die Rechenregeln. Beide Ausblicke sind experimentell.

## Prüfungen und Reproduktion

Im Projektverzeichnis mit JDK 17 und Android SDK 35 ausführen.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
python3 tools/check_migrations.py
./gradlew :app:connectedDebugAndroidTest
```

- JVM und Build ergeben 20 bestandene Tests, keine Lint-Befunde, Debug-APK und Android-Test-APK. Eine missverständliche Einrückung im Gewichtstrend wurde nach dem ersten Lint-Lauf korrigiert.
- SQLite prüft die tatsächlichen Migrationsanweisungen gegen die 16 Tabellen von Schema 3. Version 1 wird aus Schema 2 ohne Notizspalte rekonstruiert. Beide Pfade erhalten Übung, Notiz ab Version 2, Ziel 4, laufendes Training, Pause und Satz. Spalten, Indizes, Fremdschlüssel, Integrität und Eindeutigkeit wurden geprüft.
- Zusammengeführtes Manifest und APK enthalten keine INTERNET-Berechtigung. Systembackup ist deaktiviert. `apksigner verify --print-certs` und `zipalign -c -p 4` prüfen das Paket. Die vorherige und die neue Debug-APK verwenden dasselbe Zertifikat. Rechenprüfung ausgewählter Farben ergibt unter anderem 8,69 zu 1 für den dunklen Primärbutton, 5,98 zu 1 für den hellen und 5,27 zu 1 für Dunkelgrün auf der hellen Mentorkarte.
- Fünf Instrumentierungstests sind kompiliert. Der erste Offline-Aufruf benötigte ein fehlendes UTP-Paket. Nach Auflösen der Abhängigkeit meldete Gradle `DeviceException: No connected devices!`. Kein angeschlossenes Gerät und kein /dev/kvm. Bei der Softwareemulation beendete der Watchdog den Android-Systemprozess. Kein erfolgreicher Instrumentierungslauf, kein verifizierter Kaltstart im Flugmodus, keine echten Vergleichsscreenshots. Die SQLite-Prüfung deckt den Android-Lebenszyklus nicht ab.

## Installation und Geräteabnahme

Die gebaute Datei liegt unter `app/build/outputs/apk/debug/app-debug.apk`. Vor dem Update externes JSON-Backup erstellen. Bei gleicher Signatur direkt aktualisieren, zum Beispiel mit `adb install -r app/build/outputs/apk/debug/app-debug.apk`. Bei Signaturkonflikt den Bestand sichern und die installierte App behalten. Die Debug-APK ist für die persönliche Erprobung bestimmt. Es wurde kein Release erstellt oder veröffentlicht.

Auf einer separaten Testinstallation den Gerätebefehl oben ausführen. Anschließend im Flugmodus ein Training beginnen, Satz bestätigen und während einer Pause den Prozess über Android beenden. Über das App-Symbol erneut starten und Satz, verbleibende Zeit und Wochenziel prüfen. Danach den Abschluss und eine Änderung im Verlauf kontrollieren. Für den visuellen Abgleich Einstieg, Live-Training, Wochenbericht und Wiegen mit `adb exec-out screencap -p` aufnehmen. Nur Testdaten verwenden.
