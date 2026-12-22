# GYM.OS 4.2 · Abgleich mit Blueprint V2

## Ausgangslage und Reihenfolge
- 4.1 enthält den nativen Countdown, aggregierte Gesundheitsdaten, Planimport v1, Übungs- und Satzverwaltung, Einzelentscheidungen und Vollbackup v4.
- P0 · Musik bislang als Link, keine direkte Dienstauswahl im Training. Pausenlogik beibehalten, Systemausgabe testen.
- P1 · Große kursive Überschriften, generische Pillen, Ringdiagramm und lange Einstellungsseite weichen vom Entwurf ab. Gemeinsame Komponenten zuerst, dann Heute, Live, Abschluss, Coach und Analyse.
- P2 · Einstieg, Zeitbudget, Ersatz, Geräte, Aufwärmen und Bibliothek in den aktiven Ablauf integrieren.
- P3 · Vergleich, Muskelverteilung, persönliche Vision und gebündelte Entscheidungen aus vorhandenen Daten ableiten.
- P4 · Kompatibilität, Tests und Sichtprüfung. Die 81 Referenzzustände enthalten auch systemgesteuerte Ansichten.

## Installation und Datenerhalt

Android ab API 26, Paket `de.gymos`, Code 8. Vor dem Update ein JSON-Vollbackup außerhalb der App sichern und die bestehende Installation behalten. Bei abweichender Signatur die alte App nicht deinstallieren. Der KI-Planimport unter Training verarbeitet einzelne Pläne im Format v1, keine Sicherungen. Die Wiederherstellung unter Einstellungen → Datenschutz & Dateien ersetzt erst nach Bestätigung den lokalen Bestand.

Die neuen Felder in `Options` werden im bestehenden JSON-Feld der Benachrichtigungseinstellungen gespeichert. Bei alten Sicherungen greifen Standardwerte. Room und Vollbackup bleiben auf Version 4. Keine Neuvergabe alter Übungs-IDs. Bei neuen Geräteprofilen bekommt die Variante eine eigene ID. Damit verlieren frühere Einträge ohne Profil ihre Zuordnung nicht. Ein Rückimport in ältere App-Versionen ist nicht zugesichert.

## Bedienung und Grenzen

- **Heute** zeigt den nächsten sinnvollen Schritt. Wochenleiste öffnet die Kalenderplanung. Die Note öffnet die Trainingsmusik, der externe Dienst übernimmt die Wiedergabe. Gültige Playlist-Links können auch über Android geteilt werden. Es gibt keine Mediensteuerung und keine Kontoanmeldung in GYM.OS.
- **Training** bietet vor dem Start einen freiwilligen Check-in. Nur die ausdrücklich gewählte Tagesform wird beim Start lokal gespeichert. Das Feld für Unwohlsein führt zur Erholungsoption. Im Training öffnet ⋮ die verbleibende Zeit und das Geräteprofil. Kurzversionen rechnen mit einer Minute pro Satz, den eingestellten Pausen und zwei Minuten pro Übung. Die Schätzung priorisiert den Fokus und lässt nur ganze offene Blöcke entfallen.
- **Gerät besetzt** schlägt bis zu drei Varianten aus kuratierten Bewegungsfamilien vor. Ausstattung, Ausschlüsse, letzte Nutzung, Favoriten und Maschinen haben Einfluss. Vertrautheit wird aus dem Verlauf abgeleitet. Bereits bestätigte Sätze bleiben an der bisherigen Übung, für den Ersatz gelten eigene Lasten. Ein Wechsel überschreibt keine Vorlage.
- **Aufwärmen** legt höchstens zwei offene Vorschläge bei 45 und 70 Prozent an, jeweils auf den Gewichtsschritt abgerundet. Bei Langhanteln entfallen Werte unter 20 kg. Keine Vorschläge bei fehlender Last, vorhandenen Sonder- oder bestätigten Sätzen, Körpergewicht und Unterstützung. Aufwärmsätze zählen weder zum Arbeitsvolumen noch zu Arbeitsrekorden.
- **Coach** führt zur Datengrundlage, Zielphase, persönlichen Vision, Vierwochenrückblick und Wochenauswahl. Kraft & Fitness verwendet die bestehenden Kraftregeln. Der Rückblicktermin ist ein Organisationsdatum. Die redaktionellen Texte in Voice.kt verwenden 12 Kontexte mit je zehn kurzen und zwei längeren Impulsen. Die Auswahl folgt dem lokalen Datum. Es gibt kein Nutzungsprotokoll der gelesenen Texte.
- **Nächste Woche** verwendet die bestehende Tip-Logik. Die Auswahl speichert bis zu drei Entscheidungen in einer Transaktion. Bei veränderten Grundlagen werden die Schlüssel neu geprüft. Rücknahme betrifft die letzte Auswahl, solange keine laufende Einheit oder zugeordnete Auswertung entgegensteht. Es werden Last und Wiederholungen für die jeweils nächste passende Einheit vorgemerkt. Es werden keine Trainingstage automatisch verschoben.
- **Fortschritt** zeigt Verlauf, Kalender und die Wochenverteilung der primären Arbeitssätze. Die Silhouette markiert protokollierte Gruppen, Nebenbeteiligung steht separat. Der aktuelle Plan ist der Vergleichswert, auch bei Änderungen in der laufenden Woche. Im Abschluss werden nur vollständige, methodisch gleiche Arbeitsblöcke bei gleicher Satzvorgabe, Last, Übungsfolge und Reserve gegenübergestellt.
- **Tagesvolumen** summiert bestätigte Arbeit über alle Einheiten des lokalen Tages. Anschauliche Richtwerte in kg je Objekt sind 20 für eine Hantelscheibe, 200 für ein Motorrad, 1.500 für ein Auto, 10.000 für einen Businessjet und 40.000 für einen beladenen Sattelzug. Die beiden neuen Vektormotive sind eigene Zeichnungen. Es geht um kumulierte Last. Die Teilvorschau enthält Datum, Volumen, Satzanzahl und Vergleich.
- **Kalender** verwendet stabile ICS-UIDs aus Trainingstag und Datum. Externe Kalender-Apps entscheiden über den Umgang mit wiederholt importierten Terminen. Einzeltermine müssen dort bestätigt werden. GYM.OS liest keine privaten Kalender aus.

## Manueller Test auf dem Redmi Note 15 Pro 5G mit HyperOS

1. Bestehende Sicherung extern aufbewahren. APK über die bisherige Installation installieren und Pläne, Historie, Ziele und eine offene Einheit prüfen.
2. Unter Einstellungen → Satzpause System-Countdown und Vibration einschalten, Android-Berechtigungen und Kanal prüfen, Testvibration auslösen.
3. Eine 90-Sekunden-Pause starten. Zwischen App, Startbildschirm, Benachrichtigungsleiste und Sperrbildschirm wechseln. Zeiten vergleichen, +30 s antippen und alte Ablaufzeit verstreichen lassen. Genau ein Signal zur neuen Endzeit erwarten. Danach Abbruch und deaktivierte Meldungen testen. Die Gestaltung des Statuschips bestimmt HyperOS.
4. Mit und ohne Akkuoptimierung sowie nach Bildschirmabschaltung wiederholen. Keine garantierte sekundengenaue Zustellung bei Gerätebeschränkungen. Android 13+ auch mit verweigerter Freigabe prüfen.
5. Gewicht als Entwurf ändern, Musik über die Note öffnen und zurückkehren. Schritt mit installierter App, Webfallback und ungültigem Link wiederholen. Danach Flugmodus, Rotation und Prozessneustart prüfen. Bestätigte Sätze müssen erhalten bleiben.
6. Health Connect selektiv freigeben, leere Werte, Widerruf und überlappende Quellen prüfen. Widget in drei Größen testen. ICS zweimal öffnen, bei externen Dubletten keine zweite Kopie speichern. Teilkarte und Android-Teilen prüfen. TalkBack und 200 Prozent Schrift in beiden Designs durchgehen.

## QA-Matrix

Prüfstand für den Debug-Build mit JDK 17. „Bestanden“ bezieht sich nur auf den angegebenen Testfall. Die Spalte rechts grenzt die Aussage ein.

| Bereich | Ziel und Testfall | Ergebnis | Beleg | Restproblem |
|---|---|---|---|---|
| Architektur | Room-Daten über frühere Schemata bis v4 übernehmen, Fremdschlüssel und Eindeutigkeit prüfen | bestanden | tools/check_migrations.py | Kein Update auf einem privaten Datenbestand |
| Funktionalität | F01–F10 mit gültigen, fehlenden oder widersprüchlichen Eingaben prüfen | bestanden | V42Test, von readiness bis week, einschließlich Such- und Lastgrenzen | Keine vollständige Kombination aller Module im UI |
| UX | Tippzahl bei Planstart, Bestätigung, Musik und Gerätewechsel am Zielgerät messen | nicht geprüft | Manueller Ablauf oben | Screenshot ist kein Interaktionsnachweis |
| Design | Alle 81 Zustände in beiden Designs, schmal und mit großer Schrift abnehmen | nicht geprüft | Teilvergleich siehe Bildprotokoll | Keine vollständige Deckung mit der PDF belegt |
| Intelligenz | Vergleiche bei fehlender Reserve, veränderten Lasten und unvollständigen Daten einschränken | bestanden | V42Test.comparison, V41Test.plateauNeedsComparableSets | Langzeitwirkung von Empfehlungen unbekannt |
| Motivation | Umfang und Vielfalt der lokalen Textauswahl prüfen | bestanden | V42Test.editorial, Stichprobe in Voice.kt | Wirkung im Alltag und Wiederholungen über längere Zeit offen |
| Datenschutz | Manifest auf Netzwerkzugriff prüfen, Sicherungen und neue Optionen lokal verarbeiten | bestanden | AndroidManifest.xml, V41Test, V42Test | Geräteübergreifende Dateianbieter offen |
| Zuverlässigkeit | Update, Prozessabbruch, Rotation, Tageswechsel und parallele Eingaben unter Alltagsbedingungen | nicht geprüft | Teiltests unten | Kein durchgehender Belastungstest |
| Performance | Startzeit, Scrollen und Satzbestätigung auf physischem Gerät messen | nicht geprüft | Softwareemulator mit Zeitüberschreitungen | Keine belastbare Aussage zur Geschwindigkeit auf dem Redmi |
| Integrationen und Barrierefreiheit | Playlist-URLs, Quellenüberschneidungen und definierte Farbpaare prüfen | bestanden | V41Test.musicLinks und sleepAndActivities, tools/check_contrast.py | TalkBack, installierte Dienste, Health Connect und physische Signale offen |

### Build und Kompatibilität

- `./gradlew --offline testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug` erfolgreich. 51 lokale Tests. Lint meldet eine Warnung zum bestehenden targetSdk 35. Katalog-, Migrations- und Kontrastprüfung erfolgreich.
- `apksigner verify --print-certs` meldet bei der vorhandenen 4.1- und der neuen 4.2-Debug-APK denselben Zertifikatsfingerabdruck (SHA-256 `dda9c537fb257b96805306df24194c45f8597c2d94f412671a67f56d8806503c`). Ob die Installation auf dem persönlichen Gerät damit signiert ist, lässt sich hier nicht prüfen.
- Nicht getestet sind Android 8, die Laufzeitfreigabe ab Android 13, Android 16 und HyperOS auf dem Redmi Note 15 Pro 5G.

### Instrumentierte Tests auf Android 11 (API 30)

`./gradlew --offline connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=de.gymos.CountdownTest,de.gymos.DatabaseTest,de.gymos.NavigationTest` führte 11 Tests aus. 10 bestanden, einer schlug fehl, keiner wurde übersprungen. Der fehlerhafte Test verglich das Ergebnis von SELECT ohne ORDER BY mit einer nach Satzposition sortierten Liste. Die Ausgabe zeigte dieselben Datensätze in umgekehrter Reihenfolge. Der Test verwendet jetzt vor und nach dem Wechsel setsOf derselben Übung. Die Produktionslogik blieb dabei unverändert. `adb shell am instrument -w -e class de.gymos.DatabaseTest#swapKeepsConfirmedPerformance de.gymos.test/androidx.test.runner.AndroidJUnitRunner` bestand im Einzellauf.

- **Navigation bestanden** · 320, 360, 412 und 660 dp als Compose-Breiten, normale und doppelte Schriftgröße, dunkel und hell. Einstieg, vier Bereiche, Verlauf und direkter freier Start. Für den Bankdrücken-Satz prüft fullCoachSentence Farbe, Überlauf und Zeichenanzahl am Zeilenende. Die simulierten Breiten ersetzen keine vier physischen Geräte.
- **Countdown bestanden** · Deadline, System-Chronometer mit Countdown-Flag, Timeout, Verlängerung und Abbruch per Test auf die Android-Benachrichtigung.
- **Datenbank bestanden einschließlich Einzelwiederholung** · Downloads-Backup, Offline-Lebenszyklus und Wiederherstellung, bestätigte Sätze beim Wechsel, vorgemerkte Empfehlung nach erneutem Öffnen, lokale Benachrichtigung und Dublettenschutz, unterbrochene Wiederherstellung, isolierter Planimport und Erhalt der Übungen bei Migration.
- **Bildserien teilweise fehlgeschlagen** · Die getrennten BlueprintTest-Läufe verwenden eine eigene Testdatenbank und synthetische Einheiten. Mehrere Dialogwechsel auf dem Softwareemulator überschritten die Android-Grenze von fünf Sekunden für einen Fokuswechsel. Einzelne Serien wurden in kleineren Gruppen wiederholt. Solche Timeouts sind ein offener Performance-Befund. Eine Gerätefreigabe daraus abzuleiten wäre unzuverlässig.

### Bildprotokoll

Die Nummern in der ZIP-Datei beziehen sich auf die Ansichten der PDF V2. Das Archiv enthält echte Systemaufnahmen aus mehreren Iterationen. Der Test öffnet manche Komponenten direkt und bettet unter anderem das Ergebnis in ein zusätzliches Testfenster ein. Inhalt, ausgewählte Übung und Zeitpunkte variieren. Die Bilder belegen die Darstellung, keine vollständigen Bedienabläufe. Der Bildabgleich führte zu folgenden Korrekturen.

- Einstieg und Playlist mit unten erreichbarer Hauptaktion. Kein Entfernen-Angebot für eine leere Playlist.
- Kompaktere Wochenleiste und Coach-Fläche, Gewichtszugang auf Heute im sichtbaren Bereich.
- Diagrammdetails auf Antippen und direkterer Zugang zum Verlauf.
- Bei passender Datenlage gemeinsame Übung für Heute und Coach. Planvorgaben, verworfene Empfehlungen und Geräteprofil fließen in die Auswahl ein.
- Wochenrückblick ohne Fragezeichen bei unbekanntem Ziel und ohne leere Terminbilanz.

Beispiel für einen isolierten Bildlauf nach Installation von App und Test-APK auf einem Testgerät

```sh
adb shell am instrument -w -e class de.gymos.BlueprintTest -e design dark -e screens 04,10,13,31,40 de.gymos.test/androidx.test.runner.AndroidJUnitRunner
adb exec-out run-as de.gymos cat files/screen-04-dark.png > heute.png
```

Die korrigierte Abschlussansicht, der Vergleich mit identischer Last, die Bestleistungen, die historische Korrektur und die Teilvorschau wurden im erneuten Lauf aufgenommen. Der echte Versand über eine andere App bleibt offen. Der isolierte Test für die Teilvorschau wartet auf die fertig gerenderte Karte.

### Offene Abnahme

- Keine vollständige visuelle Übereinstimmung mit allen 81 Zuständen nachgewiesen. Die Vorlage enthält auch Hersteller- und Systemansichten. Die Zahl der Dateien zählt zusätzliche helle Varianten mit.
- Unter anderem fehlen eigene Bildnachweise für die Prognose ohne ausreichende Daten (36), das Widget, System-Countdown und Berechtigungen sowie Health Connect (51–54), die Wiederherstellungsabfrage (65), Zielmarke und Rücknahme einer übernommenen Auswahl (77–78) sowie Fallback, blockiertes Signal und Widgetgrößen (79–81).
- Sichtbare Abweichungen bleiben bei Auswahlfeldern, dem Satzartmenü, dem Listenaufbau in den Einstellungen und dem Umfang der Detailansichten. Bei vielen Sätzen ist Scrollen erforderlich. Die Muskelübersicht ist schematisch. Der Trainingsvergleich und die Bestleistungen sind in die Abschlussansicht integriert.
- Die vorliegenden Geräteergebnisse gelten für den jeweiligen Prüfschritt. Der vollständige connectedDebugAndroidTest-Lauf war wegen der unsortierten Testabfrage rot. Nach deren Korrektur lief der betroffene Test separat erfolgreich. Die erneute APK-Erstellung, Android-Test-APK, lokalen Tests und Lint waren erfolgreich.

Das Screenshot-Archiv umfasst 78 PNGs zu 70 der 81 Referenznummern einschließlich acht zusätzlicher heller Varianten. Die Übungssuche nach „Bank“ bestand im separaten Lauf mit eingeblendeter Tastatur. Die Übungsdetails wurden vor dem Fokus-Timeout beim Wechsel zur Suche aufgenommen.
