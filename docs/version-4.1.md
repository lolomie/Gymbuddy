# GYM.OS 4.1 · Android

## Update

Paket de.gymos, Versionscode 7, Android 8 oder neuer. Vor der Installation eine Sicherung anlegen und die Dateigröße prüfen. Die APK direkt über die vorherige Installation installieren. Bei einem Signaturkonflikt die bestehende App behalten. Das Zertifikat der hier gebauten APK stimmt mit der vorliegenden 4.0-Debug-APK überein.

Room und JSON bleiben auf Version 4. Die Planübernahme verwendet weiterhin das Einzelplanformat v1. Bestehende IDs, Verlauf, Widgets, Pausendaten und Optionen bleiben erhalten. Die bisherigen Favoriten-IDs für Zitate, Challenge-Daten und manuelle Nährwerte bleiben im Backup lesbar. Die alte Zitatsammlung, der Challenge-Austausch und der manuelle Nährwerteditor entfallen. Alte Nährwerte können unter Meine Apps gelöscht werden.

## Trainingsabschluss

Fortschritt → Verlauf öffnet die gleiche Karte wie der Trainingsabschluss. GYM.OS summiert Gewicht mal Wiederholungen über bestätigte Arbeitssätze abgeschlossener Einheiten am lokalen Starttag. Aufwärmsätze, übersprungene Übungen und offene Sätze entfallen. Bei mehreren Einheiten erscheint das Volumen der ausgewählten Einheit separat. Dauer und Satzstatistik gehören zur geöffneten Einheit. Die geteilte Bildkarte enthält die Tagesbilanz ohne Notizen oder Körperdaten.

Die drei lokal eingebetteten, generierten Fahrzeugmotive illustrieren gerundete Modellannahmen. Ein Motorrad steht für 200 kg, ein Auto ab 1.500 kg Tagesvolumen für 1.500 kg, ein kleiner Businessjet ab 10.000 kg für 10.000 kg. Beispiel 5.640 kg geteilt durch 1.500 kg ergibt etwa 3,8 Autos. Es geht um kumulierte Last über mehrere Wiederholungen. Die Bilder belegen kein konkretes Fahrzeuggewicht.

## Coach

Heute priorisiert den laufenden Zustand, das Ergebnis und konkrete Leistungsentscheidungen. Unter Coach öffnet „Persönlicher Impuls“ die ausführliche Fassung. Der lokale Regelbaum berücksichtigt bestätigte Zielversuche, Rekorde, Wochenziel, Trainingspause ab 14 Tagen, Erholung, Wochenwechsel und Leistungsdaten. Erst bei drei vollständigen Versuchen mit gleichem Satzziel, Gewicht und Wiederholungsfolge erscheint der Hinweis auf konstante Leistung. „Motivation“ lässt sich abschalten. Die Lastvorschläge der bestehenden Coach-Engine bleiben unverändert.

## Meine Apps

Einstellungen → Meine Apps startet installierte Apps über ihren Launcher. Andernfalls führt „Im Web“ zur Seite des Dienstes. Das sind Schnellzugriffe ohne Anmeldung oder Kontozugriff. Kalendertermine bleiben unter Heute → In Kalender verfügbar. Für die Trainingsmusik einen öffentlichen Playlist-Link von Spotify, YouTube Music oder Apple Music einfügen oder als Text mit GYM.OS teilen und bestätigen. Eine aktive Playlist wird im Training angeboten. Keine automatische Wiedergabe. Die lokale Prüfung erkennt Struktur und Dienst. Private, abgelaufene und verkürzte Links lassen sich offline nicht auflösen.

Health Connect → Zugriff öffnet die Auswahl einzelner Berechtigungen. Unter Heute erscheinen beim nächsten Öffnen oder Fortsetzen verfügbare Daten. Schritte und Aktivitätszeit ab lokaler Mitternacht sowie Schlaf seit 18 Uhr am Vorabend bis spätestens 18 Uhr werden über die Aggregation von Health Connect berechnet. Deduplizierung hängt von Systemversion, Prioritäten und Datenqualität ab. Für Ernährung verwendet GYM.OS ausschließlich die Quelle des neuesten heute eingetragenen Energie- oder Proteinwerts. Beim Gewicht zählt der letzte Tageswert der jüngsten Quelle innerhalb von sieben Kalendertagen. Die Differenz bezieht sich auf den ältesten verfügbaren Tageswert dieser Quelle im Fenster. Die Abfragen nach Quelle berücksichtigen die erste Seite der neuesten Einträge. Doppelte Meldungen innerhalb einer Quelle bleiben möglich. Health-Werte fließen nicht in die lokalen Kraftrekorde ein. Der Export einzelner Trainingszeiten aus dem Verlauf bleibt freiwillig.

## Satzpause

Einstellungen → Satzpause → Countdown im System einschalten. Unter Signal und Android-Einstellungen Benachrichtigungen und gegebenenfalls präzise Alarme erlauben. Vibration einschalten und testen. Bei einer regulären Pause mit 90 Sekunden die App verlassen und die Benachrichtigungsleiste öffnen. Restzeit mit der App vergleichen, +30 s drücken, abbrechen und in einem zweiten Durchlauf bis zum Ende warten. Die Anzeige sollte verschwinden und beim regulären Ablauf sollte das aktivierte Signal ertönen oder vibrieren.

Die Benachrichtigung nutzt den nativen Android-Builder mit setWhen, setShowWhen, setUsesChronometer, setChronometerCountDown und setTimeoutAfter. Der Takt stammt vom System. Room speichert dieselbe Endzeit für Alarm und App. AndroidX Core ist laut dependencyInsight 1.13.1. Die Anforderung für Live Updates ab API 36 verwendet den Extras-Schlüssel aus dem neueren AndroidX-Quelltext. Die App prüft die nativen Voraussetzungen über canPostPromotedNotifications und hasPromotableCharacteristics. Das System entscheidet über Hervorhebung, Zeitformat, Farben und Chip. Auf HyperOS bleiben Sperrbildschirm, Kanäle, Nicht stören und Energiesparen geräteabhängig. Ohne Erlaubnis für genaue Alarme oder im Doze-Modus kann das Signal verspätet eintreffen.

Geprüfte technische Referenzen sind das offizielle Android-36-Quellpaket source-36_r01.zip mit Notification.java und Chronometer.java sowie NotificationCompat.java aus AndroidX Core 1.17.0. [Live Updates](https://developer.android.com/develop/ui/views/notifications/live-update) war in dieser Umgebung nicht direkt abrufbar.

## Prüfstand

- Debug-Build und Test-APK mit JDK 17 erfolgreich. Signatur mit apksigner und Paketkennung mit aapt geprüft. Keine Internetberechtigung.
- 40 JVM-Tests erfolgreich, darunter der integrierte Ablauf aus Sicherung, Wiederherstellung, zwei Einheiten am selben Tag, Rekorderkennung und nachträglicher Korrektur. Außerdem geprüft wurden Vergleichsschwellen, konstanter Leistungsverlauf, Wiedereinstieg, unterstützte Musiklinks und Zeitformatierung.
- SQLite-Migrationsprüfung von 1, 2 und 3 auf 4 sowie Katalogprüfung mit 1.167 Übungen bestanden. Kontrastberechnung der definierten Farbkombinationen erfolgreich. Niedrigster geprüfter Wert 5,83 zu 1. Android Lint meldet null Fehler und die bekannte Warnung OldTargetApi für targetSdk 35.
- Der Gradle-Aufruf connectedDebugAndroidTest scheiterte beim ersten Installationsversuch am Paketdienst des Android-11-Emulators ohne KVM. Nach einem Neustart des Systemdienstes ließen sich Debug- und Test-APK direkt über adb install --no-streaming installieren. Anschließend bestanden alle zehn Instrumentierungstests über adb shell am instrument mit AndroidJUnitRunner. CountdownTest und DatabaseTest meldeten OK (8 tests), NavigationTest OK (2 tests). Geprüft wurden unter anderem die Benachrichtigungs-Extras mit Endzeit, Verlängerung und Abbruch, Datenbankmigration und Wiederherstellung, der lange Coach-Satz in beiden Themes bei doppelter Schriftgröße sowie die Hauptnavigation bei 320, 360, 412 und 660 dp Testbreite. Während der Aufnahmeversuche reagierte die Systemoberfläche des Emulators zeitweise nicht. Keine visuelle Gesamtabnahme.
- Das Quellcodearchiv wurde in einem separaten Verzeichnis entpackt und mit Gradle offline neu gebaut. assembleDebug und testDebugUnitTest liefen erfolgreich.
- Offene Prüfungen auf dem Smartphone umfassen Android 16 und HyperOS, Zeitdarstellung, Vibration, Doze, Sperrbildschirm, helle und dunkle Darstellung bei großer Schrift, Sharesheet, externe Apps und Health Connect mit realen Datenquellen.
