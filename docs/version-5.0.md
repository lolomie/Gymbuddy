# GYM.OS 5.0
Ausgangsstand work 0706f9e, Version 4.2 (8). main e148d3f ist älter. Baseline-Build, Lint und JVM-Tests erfolgreich, Gradle nutzte vorhandene Ergebnisse.
Nachtrag zum aktuellen 5.0-Stand. Room-Schema 5 übernimmt frühere Planrücknahmen in eine eigene Tabelle. Der Monatsrückblick unterstützt Vormonate. Kurzimpuls und Langfassung sind auf Heute, im Coach und im Abschluss verfügbar. EXIF-Daten werden über AndroidX gelesen. Die folgenden Prüfergebnisse beschreiben den ursprünglichen 5.0-Build.

|Lücke|Umsetzung|Prüfung|
|---|---|---|
|Starre Tagesimpulse|Situations- und Stilwahl mit lokalem Gedächtnis|Auswahl, Regression, Schutzfälle|
|Kein Fragebereich|Lokale Intents, Fakten und Quellen auf Basis von Analysis|Synthetische Fragen|
|Kein privater Austausch|Getrennter optionaler Client, geschützter Server und Limits|Isolation, Ablauf und Sperren|
|Geräteabnahme offen|Signatur und Upgrade erhalten|APK, Emulator soweit verfügbar|

## Installation und Architektur

Debug-Version 5.0 (10), de.gymos, Android 8+, Ziel-API 35, Compile-API 36. Vor dem Update eine JSON-Sicherung außerhalb des App-Verzeichnisses speichern und Dateigröße prüfen. APK auf dem Smartphone öffnen und als Update installieren. Bei Signaturkonflikt abbrechen und mit dem ursprünglichen Schlüssel neu bauen. Deinstallation entfernt lokale Daten.

Die vier Hauptbereiche bleiben bestehen. Heute und Trainingsabschluss verwenden situationsabhängige Impulse. Der Coach öffnet Fragen, Belege, Monatsrückblick, Gedächtnis und Planprüfung in der bestehenden Compose-Oberfläche. Details in [Coach-Wissen](coach-knowledge.md). Im normalen Build fehlt die Internetberechtigung. Nur der konfigurierte Debug-Build ergänzt CREW in der Kopfzeile. [Betriebsanleitung](crew-backend.md).

Room-Schema 5 mit 17 Tabellen bleibt unverändert; die Übungen, Paket-ID und Backupversion werden nicht geändert. Neue optionale Felder im bisherigen Options-JSON der NotificationSettings mit Vorgaben für Altbestände. Die letzte Planrücknahme ist lokal gesichert. Sitzungstoken und private Beiträge des separaten Testdienstes gehören nicht ins Trainingsbackup.

## Abnahmematrix

Die Prüfspalte nennt automatisierte Stichproben und manuell nachzustellende Grenzfälle. Ein bestandener Logiktest ist keine Freigabe der Oberfläche. Alle S-Funktionen betreffen nur die Testkonfiguration.

|ID|Zweck und aktueller Umfang|Prüfung und Grenzen|
|---|---|---|
|C01|Lokales Gedächtnis für Auswahl, Thema, Erfahrung, Bewertung|V5Test Backup und deaktivierte Historie. Zurücksetzen am Gerät offen|
|C02|Feedback zu echter Einheit, Rekord oder Etappe|Rekordlogik im Bestand. Abschluss bei wenig Energie und ohne Rekord visuell offen|
|C03|Nächste Mission vor Training|Aktiver Tag, Pause oder freie Einheit. Start aus Vorschlag offen|
|C04|Bestehende Wochenanalyse|V42Test.week. Wochenwechsel und Ruhe visuell offen|
|C05|Monat nach Phasenbeginn und Fokus|Aktueller Monat, keine freie Langzeitauswahl. Fehlende Vergleichswerte am Gerät prüfen|
|C06|Priorisierte Empfehlung|Bestehende Mentor-Regeln. Bei unvollständiger Leistung keine sichere Erhöhung|
|C07|Freitext mit Chips, Folgefragen und Quellen|V5Test mit mehr als 50 Eingaben. Stichproben auf exakte Zahlen, kein umfassendes Sprachverständnis|
|C08|Drei gleichartige Versuche erkennen|Andere Reserve und unbestätigter Satz im Test. Keine Diagnose|
|C09|Tagesform, Erholung, Wiedereinstieg|V42Test.readiness und Sicherheitsfragen. Kein automatischer Schlafimport in die Empfehlung|
|C10|Etappen und persönliche Vision|V42Test.vision. Zielwechsel mit laufender Einheit manuell prüfen|
|C11|Satzreduktion mit Auswahl, Vorschau und einstufiger Rücknahme|V5Test prüft 3→2, Stopp bei 2, Rücknahmedaten im Backup. Transaktionskonflikt am Gerät offen|
|C12|Bedingter Kraftausblick|Bestehende Forecast-Tests. Bei zu kurzer Serie keine Prognose|
|C13|Muskelgruppen mit Plan vergleichen|V42Test.muscles. Ohne Plan keine Defizitdiagnose|
|C14|Drei Stile und Mix, 17 redaktionelle Kontexte|V5Test und check_voice.py. Redaktionelle Einzelabnahme und alle Einsatzorte offen|
|C15|Übernahme, Feedback, Folgetest|Bestehende Entscheidungen bleiben erhalten. Keine Laständerung durch Textbewertung|
|S01|Kamera, Picker, Vorschau, Re-Encode und privater Abruf|Server test_privacy und test_limits. Keine persistente Offline-Fotowarteschlange. Rotation und Prozessende offen|
|S02|Einladungen, Gruppen und Rollen|test_group, test_invites, test_group_scope. Geänderte Empfänger ablehnen, nach Ausschluss Abruf sperren|
|S03|Frei gewählter Status für zwei Stunden|Live oder heutiger Abschluss. Ende bei vorzeitigem Trainingsabbruch manuell prüfen|
|S04|Motivation, Inbox und optionaler FCM-Worker|test_delivery mit lokalem Sender, test_push_plan. Keine reale FCM-Zustellung geprüft|
|S05|Rekord aus bestätigten Daten auswählen|Vorschau im Client. Kein unabhängiger Serverbeleg für sportliche Leistung|
|S06|Gemeinsam abgeschlossene UTC-Wochen|test_completed_weeks. Maximal acht vorherige Wochen, direkte Freigaben, Erholung zählt nicht als Erfolg|
|S07|Mission mit Antwort und Ablauf|14 Tage, Selbstauskunft. Kein verifizierter Trainingsvergleich|
|S08|Geteilte Leistung mit auswählbaren Feldern|Interne Textkarte, kein vollständiges Bildlayout der externen Sharecard|
|S09|Eigenes Widget als diskreter Schnellzugriff|Kein dynamischer Foto- oder Aktivitätsinhalt. Launcher-Test offen|
|S10|Termin mit Zeitzonenoffset und Kalenderzugang|Bis 30 Tage. Kein Studiofeld oder zuverlässiger Abgleich doppelter Kalendereinträge|
|S11|Plan v1 über vorhandenen Import|test_push_plan. Vorschau, Abbruch und doppelte Namen auf zwei Geräten offen|
|S12|Private UTC-Wochenbilanz über alle Seiten|test_week_scope. Je Freund letzte sichtbare Rückmeldung. Keine vollständige gemeinsame Leistungsanalyse|

F01 Tagesform, F02 Kurzsession, F03 Gerätewechsel, F04 Geräteprofile, F05 Aufwärmen, F06 Suche, F07 Leistungsvergleich, F08 Muskelkarte, F09 Zielpfad und F10 nächste Woche verwenden den 4.2-Code. Die zugehörigen zehn V42Test-Fälle und der Redaktionstest sind im JVM-Lauf enthalten. Android-Regressionsabnahme separat erforderlich.

## Qualität und Nachprüfung

|ID|Ergebnis und offene Nachweise|
|---|---|
|A01|check_migrations.py prüft 1/2/3/4→5 mit 17 Tabellen. JVM-Backup einschließlich der neuen Optionen bestanden. In-place-Upgrade am Gerät separat.|
|A02|JVM-Tests zu Satzlogik, Planung, Vorschlägen und Verlauf bestanden. Durchgängiges Live-Training am Gerät offen.|
|A03|Exakte Volumenkorrektur, Wiederholungsvergleich und Reservewechsel getestet. Nicht jede mögliche Übungsvariante abgedeckt.|
|A04|V5Test.questions prüft Erkennung, einzelne Zahlen, Englisch, Folgekontext, keine Daten, problematische Anfragen und unveränderte Daten. Keine vollumfängliche fachliche Einzelbewertung aller Antworten.|
|A05|399 verschiedene Registereinträge. Wiederholung, ausgeschaltete Impulse und alte Stile stichprobenartig geprüft.|
|A06|Lokale FastAPI-Tests mit A/B/C/D und privaten SQLite-Tabellen. Kein PostgreSQL-RLS-, Cloud- oder unabhängiger Sicherheitsnachweis.|
|A07|Server prüft Re-Encoding, Metadaten und Fotozugriff. Kamera, Android-Bildausrichtung, temporäre Dateien nach Prozessabbruch und Offline-Wechsel am Gerät offen.|
|A08|Neun lokale Tests in crew/test_server.py. Push-Sender simuliert. Kein Remote-Test.|
|A09|Kontingente und konkurrierende Fotozugriffe lokal getestet. Tarif, tatsächlicher Provider-Traffic, Alarme und Produktionsabschaltung nicht extern geprüft.|
|A10|Standard-Manifest ohne Internet. Geräteprüfung von Berechtigungen, Cache, Token-Erneuerung und Löschpfaden ausstehend.|
|A11|check_contrast.py und check_content.py bestanden. 1.167 Übungen. [Bildschirmprüfungen](screens-5.0/README.md) offen.|
|A12|Android 8, 13+, 16 und physisches Redmi mit HyperOS nicht abgenommen.|
|A13|Kein belastbarer Gerätebenchmark. Kaltstart, lange Historie, scrollende Listen, Satzlatenz, Kamera und Speicher auf Zielgerät messen.|
|A14|JDK 17, Gradle --offline testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest erfolgreich. 56 JVM-Tests, keine Lint-Fehler, zwei Warnungen zu targetSdk 35 und Plattform-ExifInterface. Kein Store-Release.|

### Manuelle Abnahme nur auf Testgeräten

1. **Upgrade** Auf 4.2 einen Plan, eine laufende Einheit mit 62,5 kg × 8 und Timer sowie eine Sicherung anlegen. Mit identischem Zertifikat per adb install -r aktualisieren, IDs, 500 kg Volumen, Pausenende und Plan prüfen. Wiederherstellung nur auf einer separaten Testinstallation prüfen. Für UpgradeTest zuerst Test-APK über 4.2 installieren und mit Runner-Argument upgrade=seed ausführen, dann 5.0 ohne Deinstallation und upgrade=verify. Der Test verwendet upgrade-test-only.db.
2. **Offline** Flugmodus, Start, bestätigter Satz, Prozessneustart, Übung tauschen, Abschluss und Korrektur. Vor und nach Korrektur Belege im Coach und im Verlauf vergleichen. Plan kürzen und zurücknehmen, Verlauf muss unverändert bleiben.
3. **Redmi** Benachrichtigungen erlauben, 90 Sekunden Pause, App verlassen, Leiste und Chip mit App vergleichen. Um 30 Sekunden verlängern, Display sperren und Vibration prüfen. Mit Abbruch, Prozessende, Doze und entzogener Berechtigung wiederholen. Chipdarstellung bestimmt HyperOS. Musik mit und ohne installierte App, ungültigen Link, Health-Widerruf, Kalender, Widget und Teilen separat prüfen.
4. **Zwei Testkonten** Im getrennten CREW-Build A und B anmelden, Einladung einmal verwenden, Foto bewusst freigeben, Empfänger und Reaktion prüfen. B offline nehmen und nach Rückkehr aktualisieren. Während Ruhezeit kein Push. Danach Push mit und ohne Play-Dienste, Abmeldung und erneute Anmeldung testen. Nach Entfernen, Block, Ablauf und Kontolöschung den Abruf mit alter ID erneut versuchen. Drittes fremdes Konto darf weder Bild noch Beitrag sehen. Keine Produktivdaten einsetzen.

Der zusätzliche Test python smoke.py startet Uvicorn mit einer temporären Datenbank auf 127.0.0.1. Zwei Konten, verweigerte Freigabe vor Freundschaft, Einladung, Freigabe, Wochenbilanz, Löschung, Logout und Notabschaltung wurden über lokale HTTP-Anfragen erfolgreich geprüft. Kein produktiver HTTPS- oder Android-Netztest.

Der getrennte CREW-Debug-Build mit Firebase Messaging und einer nicht auflösbaren Testadresse kompiliert. Er wird nicht ausgeliefert. Die ausgelieferte Offline-APK GYM.OS-5.0-debug.apk wurde mit apksigner geprüft. Das Manifest enthält keine INTERNET-Berechtigung. Zertifikat SHA-256 wie bei der vorhandenen 4.2-APK.

APK SHA-256 `fcf39fcc017e0a71a6431ff7607e52d62701e8a8c1db6c39c53d1c13e3ecefc0`

### Geräteversuch

Android-11-AVD gym, x86_64 in Softwareemulation ohne /dev/kvm. Wiederholte Watchdog-Neustarts des system_server auch im Leerlauf. Bei Installation der Test-APK über dem 4.2-Bestand meldete der Paketdienst „Broken pipe (32)“. Beim erneuten Anlauf blieb der Launcher nicht stabil. connectedDebugAndroidTest für CountdownTest, DatabaseTest und NavigationTest endete nach 14 Sekunden mit ShellCommandUnresponsiveException und „Unknown API Level“. Kein Instrumentierungstest lief bis zur App. Kein erfolgreicher Upgrade-Nachweis und keine neuen Screenshots. Nächster Schritt ist der dokumentierte Durchlauf auf einem stabilen, entbehrlichen Testgerät mit der passenden 4.2-Signatur.

## Integrationsnachtrag · 29.12.2026

- Persönliches Geräte-Credential für den optionalen Coach, kein gemeinsamer Token in BuildConfig oder CI. Die neue Anmeldung beginnt lokal; nur der Fingerabdruck wird freigegeben. Ohne Serverfreigabe bleibt der Coach lokal.
- Verschiedene Trainingstage und vergleichbare Lasten für Steigerungen; gleiche Tage bleiben im Verlauf und in Sicherheitsregeln. BEAST-Texte und stabile Mix-Historie verbessert.
- CREW: private PostgreSQL-Variante als Alternative zu SQLite; automatische Ablaufbereinigung und eingeschränkte DB-Rollen, externe Bildkarte mit ausdrücklich gewählten Feldern, eindeutige Terminprüfung. Keine automatische Cloud-Aktivierung oder Weitergabe an Freunde.
- Die vorherigen APK-, Signatur-, Lint- und Gerätedaten oben sind historische Ergebnisse und keine Abnahme dieses neuen Builds. Cloud- und Hardwarefreigabe bleiben getrennt.
