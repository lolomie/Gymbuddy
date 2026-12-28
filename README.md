# GYM.OS 5.0 für Android

[Version 5.0 · Stand und Tests](docs/version-5.0.md) · [Coach](docs/coach-knowledge.md) · [Private CREW-Testumgebung](docs/crew-backend.md)

[Version 4.2 · Bedienung, Funktionsumfang und Testmatrix](docs/version-4.2.md)

[Version 4.1 · Trainingsabschluss, Countdown, Meine Apps und Prüfstand](docs/version-4.1.md)

[Neu in Version 4 · Bedienung, Datenformate, Quellen und Geräteprüfung](docs/version-4.md)

Lokales Krafttraining auf Deutsch, ab Android 8 (API 26). Die App läuft ohne Konto und ohne Internetberechtigung. Der Quellcode liegt im bereitgestellten Checkout Gymbuddy. Das Android-Paket heißt `de.gymos`.

Die [Übergabe von Version 3](docs/uebergabe.md) dokumentiert den damaligen Stand. Der [Inhaltsbericht](docs/inhalte.txt) zählt die aktuellen Einträge.

## Installation

1. Die Datei `app-debug.apk` auf das Smartphone kopieren und im Dateimanager öffnen. Falls Android danach fragt, das Installieren aus dieser Quelle für den Dateimanager erlauben. Die Freigabe lässt sich nach der Installation wieder entfernen.
2. Alternativ mit aktivem USB-Debugging und bestätigtem Gerät `adb install -r app/build/outputs/apk/debug/app-debug.apk` ausführen.
3. Beim ersten Start Muskelaufbau, Abnehmen oder freies Training wählen. Ohne Vorgabe gilt ein Wochenziel von drei Einheiten. Das Reglersymbol öffnet Ziele, Gewicht, Design, Benachrichtigungen und Backup. Vor dem Update eine JSON-Sicherung anlegen und die bisherige App installiert lassen.
4. Über **Training** eine Vorlage wählen oder frei starten. Im Plan öffnet der Stift die Satzziele. Den Griff länger drücken, verschieben und loslassen. Im Training vor dem ersten Satz über ⋮ → Geräteprofil Sitz, Griff und Gewichtsschritt je Maschine speichern.
5. Gewicht und Wiederholungen eintragen und „Satz bestätigen“ antippen. Ein grüner Haken neben der Leistung markiert einen gespeicherten Satz. Zum Korrigieren die Zeile antippen und erneut bestätigen. Die Schaltflächen − und + ändern den Vorschlag. Für einen Supersatz den ersten Satz als „Supersatz“ markieren und direkt bei der Partnerübung fortfahren. Der letzte Satz des Paars startet als Arbeitssatz die Pause.
6. **Training abschließen** übernimmt bestätigte Sätze in den Verlauf. Ein offenes Training wird aus Room geladen. Unter **Fortschritt → Verlauf** lassen sich auch abgeschlossene Einheiten korrigieren, duplizieren oder löschen.

Die Debug-APK ist für die persönliche Erprobung signiert. Vor dem Wechsel zu einem anderen Signaturschlüssel unbedingt ein JSON-Backup außerhalb der App speichern. Android akzeptiert Updates bei gleichem Paketnamen nur mit passender Signatur. Eine Deinstallation löscht den lokalen Datenbestand.

## Build und Tests

Voraussetzungen sind JDK 17, Android SDK Platform 36, Build Tools 35.0.0 und Platform Tools. Das Projekt kann in Android Studio geöffnet werden. Für den Terminal-Build `ANDROID_HOME` oder `sdk.dir` in der lokalen Datei `local.properties` setzen. Der Gradle Wrapper lädt Gradle 8.11.1 mit SHA-256-Prüfung. Das erste Auflösen der Abhängigkeiten erfordert Internetzugriff.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./gradlew connectedDebugAndroidTest
```

Der zweite Aufruf benötigt ein entsperrtes Android-Testgerät oder einen laufenden Emulator. Für die Layoutprüfung mindestens 660 dp verfügbare Breite bereitstellen. Die Compose-Regel fordert 320, 360, 412 und 660 dp in beiden Designs mit einfacher und doppelter Schriftgröße an. Die Datenbanktests verwenden einen separaten Datenbanknamen. Gerätetests auf einer entbehrlichen Testinstallation durchführen. Berichte stehen unter `app/build/reports/`, die APK unter `app/build/outputs/apk/debug/`.

## Signierte Release-APK

In Android Studio **Build → Generate Signed Bundle / APK → APK → app** wählen, einen privaten Keystore erstellen oder auswählen, den Alias festlegen und die Variante **release** erzeugen. Keystore und Passwörter getrennt sichern und außerhalb des Repositories aufbewahren. Bei Aktualisierungen `versionCode` erhöhen und denselben Schlüssel benutzen. Alternativ mit den Android Build Tools im Suchpfad arbeiten. Die folgenden Befehle fragen Passwörter interaktiv ab. Der erste Aufruf erzeugt einmalig den Schlüssel.

```sh
keytool -genkeypair -keystore ../gym-os.jks -alias gymos -keyalg RSA -keysize 3072 -validity 10000
./gradlew assembleRelease
zipalign -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk ../gym-aligned.apk
apksigner sign --ks ../gym-os.jks --ks-key-alias gymos --out ../gym-os.apk ../gym-aligned.apk
apksigner verify --verbose ../gym-os.apk
```

## Aufbau und Datenhaltung

- Kotlin, Compose Material 3, Hilt und MVVM. `GymViewModel` veröffentlicht den lokalen Zustand als StateFlow und führt Aktionen über `Store` aus. Die Oberfläche sammelt den Zustand lebenszyklusgebunden. DataStore hält die Designpräferenz.
- 17 Room-Tabellen mit Fremdschlüsseln, Positionsindizes, eindeutigen IDs und einem eindeutigen Kennzeichen für die laufende Einheit. Ein Plan wird beim Start in eigenständige Übungsziele kopiert. Planänderungen und das Löschen eines Plans lassen frühere Einheiten bestehen. Die optionale Tages-ID dient als Herkunftsvermerk.
- `Database.kt` enthält die Migrationen 1 → 2 für persönliche Übungsnotizen und 2 → 3 für Profil, Zielphasen, Wochenziele, Gewicht, Plantermine und Mentorentscheidungen. Migration 3 → 4 ergänzt Pausenkennung, Planaktivierung, Startzeit und optionale Einstellungen. Migration 4 → 5 verschiebt eine vorhandene Planrücknahme in die eigene Tabelle PlanUndo. Die alten Wochenziele dienen beim Update als Startwert. Ein fehlender Wert ergibt drei Einheiten. Für ältere Zeiträume bleibt das Ziel unbekannt. Das aktuelle Schema liegt unter `app/schemas`. Ein fehlender Migrationspfad führt zu einem Fehler. Es gibt keinen destruktiven Fallback.
- Room-Invalidierungen laden einen konsistenten Stand in einer Transaktion. `Analysis.kt` berechnet die Kennzahlen daraus neu. Der Katalog verwendet stabile IDs. Die fehlenden Katalogeinträge werden beim ersten Öffnen ergänzt. Notizen bleiben erhalten.
- JSON 4 enthält alle Tabellen und die Designpräferenz, inklusive Notizen und Körpergewicht. Originalexporte aus Version 2 und 3 bleiben lesbar. Vor dem Ersetzen werden Struktur, Wertebereiche, Verweise und doppelte Schlüssel geprüft. Die Bestätigung ersetzt die Daten in einer Room-Transaktion. Ein gleichzeitig gespeichertes Merkmal im Profil bewirkt, dass beim nächsten Start ein unterbrochener Abgleich von DataStore, Alarm und Erinnerungen wiederholt wird. Trainings-CSV enthält bestätigte Sätze aus abgeschlossenen Einheiten. Eine eigene, freiwillige CSV enthält Datum und Gewicht. Beide verwenden UTF-8 und Semikolon als Trennzeichen. Ab Android 10 speichert „JSON in Downloads speichern“ eine neue unverschlüsselte Datei im öffentlichen Download-Ordner. Alternativ lässt sich der Speicherort über den Android-Dateidialog wählen. Die Erfolgsmeldung mit Dateiname und Bytezahl erscheint nur, wenn der Inhalt nach dem Schließen vollständig zurückgelesen wurde und Android die passende Größe meldet. Bei Anbietern ohne Größenangabe kann die Sicherung nicht bestätigt werden.
- Der private App-Speicher nutzt die Sicherheitsmechanismen von Android. Automatische Systembackups sind ausgeschlossen. Beim Zurücksetzen werden persönliche Datensätze gelöscht, der Katalog wird neu angelegt und Erinnerungen werden abbestellt. SQLite verwendet Secure Delete. Externe Exporte müssen separat gelöscht werden. Eine physische Löschgarantie für Flash-Speicher besteht nicht.

## Berechnungen

Die Eingabe in kg bezeichnet die effektive Gesamtlast je Wiederholung. Bei zwei gleichzeitig bewegten Kurzhanteln die Summe eintragen, bei einer einzelnen nur diese. Bei einseitigen Übungen jede Seite getrennt erfassen. Bei Körpergewicht das Körpergewicht einschließlich Zusatzlast, bei Unterstützung das Körpergewicht abzüglich Unterstützung eintragen. Das ist eine vereinfachte Konvention. Vergleichbar bleiben Werte bei gleichem Bewegungsumfang, gleicher Ausführung und gleichem Gerät.

- Das Volumen summiert kg × Wiederholungen für bestätigte Arbeits-, Drop- und Supersätze. Aufwärmsätze sind gekennzeichnet und im Verlauf sichtbar. Unbestätigte Vorschläge fließen in keine Statistik ein. 60 × 10 + 65 × 8 + 65 × 8 ergibt 1.640 kg.
- Das geschätzte 1RM nach Epley ist bei einer Wiederholung gleich der Last, von 2 bis 12 gleich Last × (1 + Wdh./30). Höhere Wiederholungszahlen liefern keinen Schätzwert. Kraftwerte sind Leistungsindikatoren. Sie erlauben keine exakte Bestimmung von Muskelwachstum.
- Rekorde vergleichen pro Übungs-ID alle früheren Einheiten. Die erste Leistung ist die Basis. Gewertet werden höhere Maximalgewichte, mehr Wiederholungen bei identischer Last, höhere 1RM-Schätzungen und mehr Übungsvolumen in einer Einheit. Korrekturen und Löschungen ändern auch spätere Rekorde.
- Wochen beginnen montags in der lokalen Zeitzone. Maßgeblich ist der Trainingsbeginn. Die Konstanz zählt aktive Wochen unter bis zu vier vollständigen Wochen seit dem bekannten Einstieg. Die Volumenänderung setzt Vorwochenvolumen größer null voraus. Die Dauer enthält Pausen und Unterbrechungen. Diagramme zeigen nur vorhandene Messpunkte. Zeitfilter begrenzen auch angeschnittene Kalenderwochen.
- Beim Wochenvergleich steht der bisherigen Woche derselbe Ausschnitt der Vorwoche gegenüber. Es zählen Kalenderdaten der lokalen Zeitzone. Eine Erfüllung eines geplanten Termins erfordert den passenden Tag und dessen ID. Ein freies Training zählt für das Wochenziel.

## Ziele und Wiegen

- Unter **Profil und Ziele** lassen sich verfügbare Wochentage, Minutenbudget, Fokusübung, Last, Sätze und Wiederholungen festlegen. Bei Abnehmen ist ein Zielgewicht optional. Wochenziele von 1 bis 14 gelten ab nächstem Montag oder auf Wunsch sofort. Ein Zielwechsel beginnt eine neue Phase. Pausierte Ziele können als neue Phase fortgesetzt werden.
- Pro Datum ist eine Messung ab 01.01.1970 bis heute möglich. Eingabe in kg mit Punkt oder Komma und bis zu drei Nachkommastellen, gespeichert als positive ganze Gramm. Bei einem vorhandenen Eintrag oder einer Änderung über 5 % wird nachgefragt. Korrektur und Löschen stehen unter dem Messverlauf. Die Sichtbarkeit ist abschaltbar.
- Die letzte Körpermessung kann einen noch leeren Vorschlag bei einer Körpergewichtsübung liefern. Der tatsächlich bestätigte Satz bleibt unabhängig. Für unterstützte Übungen ist die effektive Last manuell zu ermitteln.

## Coach und Wochenbericht

- Die Monatsbilanz lässt ältere Kalendermonate bis zur vorhandenen Historie durchblättern. Die Angaben zum Schwerpunkt und zum Vergleich verwenden die Zielphase des ausgewählten Zeitraums.

- Unter **Heute** stehen Training und Wochenstand. Der Rückblick zählt Einheiten, verschiedene Tage und belegte Termine getrennt. Er lässt sich wochenweise durchblättern. Aus den einzelnen Einheiten lassen sich die Sätze öffnen. Persönliche Angaben, Woche und Übungs-ID bestimmen den Vergleich. Die Auswertung benötigt keine Benachrichtigung.
- Nur vollständige, normale Arbeitssätze mit einheitlicher Last innerhalb der Einheit, gleicher Übungs-ID, gleichem Trainingstag und passendem Satzziel kommen für eine Empfehlung infrage. Die letzten zwei Einheiten müssen vergleichbar sein. Bei zweimal sinkendem bestem geschätztem 1RM oder Unterschreiten der unteren Grenze zuerst Technik und Last prüfen. Reserve null oder unbekannt blockiert aktive Steigerungen. Beim Abnehmen steht Leistungserhalt im Vordergrund. Gewicht und Leistung werden getrennt beobachtet.
- Wenn alle Sätze Reserve haben, wird eine zusätzliche Wiederholung in einem passenden Satz angeboten. An der Obergrenze ist ein konfigurierter Lastschritt bis einschließlich 10 % möglich, dann beginnt der Versuch an der unteren Wiederholungsgrenze. Bei Körpergewicht und Unterstützung gibt es keine automatische Erhöhung der Last.
- **Warum?** zeigt Quellen, Vorher und Nachher. Ändern, einmalig vormerken oder verwerfen. Ein abgebrochenes Training verbraucht eine Vormerkung nicht. Erst die passende abgeschlossene Einheit verknüpft das Ergebnis. Pro Satz wird die Wiederholungszahl geprüft. Bei anderer Last, geändertem Gerät oder fehlenden Sätzen lautet das Ergebnis „Nicht vergleichbar“. Basisplan und bestätigte Werte bleiben unberührt.

## Experimentelle Szenarien

- **Kraft** verwendet vier vollständige Einheiten gleicher Last mit Reserve und maximal 21 Tagen Abstand. Keine Richtungswechsel, keine Sprünge über zwei Wiederholungen und keine volle Obergrenze. Die mittlere der drei sortierten Differenzen wird auf ±1 begrenzt. Der Bereich reicht vom letzten Wert bis zum neuen Endpunkt.
- **Gewicht** verwendet die Tageswerte je abgeschlossener Kalenderwoche ohne Auffüllen. Für einen Vergleich braucht es je drei Messtage. Der Ausblick setzt vier aufeinanderfolgende Wochen im selben Ziel voraus. Änderungen müssen das gleiche Vorzeichen oder null haben, höchstens 300 g auseinanderliegen und jeweils höchstens 1 % des vorigen Mittels betragen. Der Median der Änderungen wird einmal addiert. Die Anzeige rundet auf 0,1 kg. Diese Produktregeln erlauben keine medizinische Aussage.
- **Zeit** nutzt bis zu zwei vollständige Durchläufe pro Trainingstag mit gleichem Umfang. Nur mit vollständigen Zeiten gibt es eine Summe der jeweils letzten Dauern. Die Planalternative schätzt pro Übung eine Minute je Satz, zwei Minuten für den Wechsel und alle Pausen zwischen den Sätzen. Für das 25-Minuten-Fenster wird die Fokusübung bevorzugt und jede Auslassung vor dem Start angezeigt. Die Auswahl gilt für eine Einheit.

## Erinnerungen und Grenzen

Android 13 oder höher fragt nach der Berechtigung erst beim Aktivieren oder Testen. Trainingserinnerungen, verpasste Einheiten nach zwei Stunden, Rekorde, Wochenziel und Montagsrückblick laufen lokal. Ein WorkManager-Auftrag prüft bei aktivierter Option in einem flexiblen 15-Minuten-Intervall. Eine bereits absolvierte oder laufende Einheit unterdrückt Trainingserinnerungen an diesem Tag. Ruhetage erhalten keine Trainingsaufforderung. Wochenberichte werden montags ab 9 Uhr für die Vorwoche erzeugt. Die Ereignis-ID verhindert Wiederholungen. Ruhezeiten gelten auch über Mitternacht.

Pausen verwenden eine gespeicherte Endzeit, den sichtbaren Countdown und je nach Freigabe einen exakten oder flexiblen AlarmManager-Alarm. Die Datenbank koordiniert das einmalige Signal. Ein mehr als zwei Minuten verspätetes Signal wird verworfen. Vibration lässt sich separat ausschalten. Pausensignale und manuelle Tests sind vom Tageslimit ausgenommen. Doze, gesperrte Benachrichtigungskanäle, Stromsparmodi, erzwungenes Beenden und Herstellerregeln können Signale verzögern oder verhindern. Für minutengenaue Zustellung gibt es keine Garantie.

Die Daten bleiben auf dem Gerät. Exporte sind unverschlüsselt. Bestätigte Sätze und die laufende Einheit sind dauerhaft gespeichert. Unbestätigte Eingaben und Änderungen im offenen Planeditor können beim Beenden verloren gehen. Sehr lange Verläufe erhöhen den Aufwand für die Neuberechnung. Physische Geräte, herstellerspezifische Hintergrundbeschränkungen, die tatsächliche Vibration und eine persönlich signierte Release-APK müssen separat geprüft werden.

## Änderungen in 3.0

- **Heute** zeigt eine persönliche Coach-Karte, die nächste Trainingsaktion, einen Zielring und die belegten Plantermine der Woche. Über das Personensymbol lässt sich das Ziel direkt öffnen.
- **Training** zeigt eine aktive Übung. Die Übungsleiste erlaubt Wechsel auch zwischen zwei Sätzen. Der nächste offene Satz steht oben. Nach dem separaten Abschluss öffnet sich die Auswertung im Verlauf.
- **Coach** bündelt die Übungsauswahl, Etappenziele, Begründung und Quelldaten, den einmaligen Versuch und den letzten Folgetest. Über „Warum?“ den Vorschlag prüfen und bei Bedarf anpassen. Wochenbericht, Konstanz und Zeitplanung folgen darunter.
- **Fortschritt** wechselt zwischen Analyse und Verlauf. Im Verlauf zwischen Liste und Kalender umschalten. Pro Diagrammgruppe ist jeweils eine Kennzahl sichtbar. Weitere Messwerte sind über die Auswahlschalter zugänglich.

Die [Abnahme von Version 3.0](docs/redesign-3.md) beschreibt die Prüfungen und offenen Gerätefälle. Der Test der Textfarben läuft mit `python3 tools/check_contrast.py`.

## Bisheriger Stand

Die Phasen, Prüfungen, synthetischen Testwerte, offenen Gerätetests und Installationshinweise zur Version 2.0 stehen in [docs/gymos-upgrade.md](docs/gymos-upgrade.md). Die SQL-Prüfung lässt sich separat mit `python3 tools/check_migrations.py` ausführen.
