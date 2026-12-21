# GYM.OS 3.0 für Android · Übergabe an einen neuen Chat

**Arbeitsauftrag für die Fortsetzung**  
Arbeite im mitgelieferten Android-Projekt „GymOS“, Paket `de.gymos`. Öffne zuerst `AGENTS.md`, `README.md` und `docs/redesign-3.md`. Vergleiche die folgenden Beschreibungen vor Änderungen mit dem Quellcode. Bewahre Nutzerdaten, stabile Übungs-IDs, Migrationspfade und alte Sicherungen. Die frühere Web-App wurde durch den nativen Android-Auftrag abgelöst. Keine externen Konten, Netzwerkanfragen, bezahlten Dienste, Schlüsselwechsel oder Veröffentlichungen. Offene Geräteprüfungen stehen am Ende. Der Stand ist ein gebauter Debug-Build für die persönliche Erprobung.

## 1. Was ich auf dem Gerät sehe

- **Heute** zeigt eine persönliche Coach-Karte, die nächste Trainingsaktion, einen Zielring und die belegten Plantermine der Woche. Über das Personensymbol lässt sich das Ziel direkt öffnen.
- **Training** zeigt eine aktive Übung. Die Übungsleiste erlaubt Wechsel auch zwischen zwei Sätzen. Der nächste offene Satz steht oben. Nach dem separaten Abschluss öffnet sich die Auswertung im Verlauf.
- **Coach** bündelt die Übungsauswahl, Etappenziele, Begründung und Quelldaten, den einmaligen Versuch und den letzten Folgetest. Über „Warum?“ den Vorschlag prüfen und bei Bedarf anpassen. Wochenbericht, Konstanz und Zeitplanung folgen darunter.
- **Fortschritt** wechselt zwischen Analyse und Verlauf. Im Verlauf zwischen Liste und Kalender umschalten. Pro Diagrammgruppe ist jeweils eine Kennzahl sichtbar. Weitere Messwerte sind über die Auswahlschalter zugänglich.
- Die dunkle Oberfläche verwendet #101310 als Hintergrund, #1C211D für Karten und #263326 für erhöhte Flächen. Text in #F2F5EF und #B5BFB4, Linien in #354035. Helles Design mit #F5F7F1, weißen Karten und dunklem Grün #3B5C09. Der Coach verwendet Lime #D8F872 mit #17210F und #263317.
- Asymmetrische Coach-Karten, kursive Titel mit 34–40 sp, Zielring, animierte Fortschrittsbalken und kompakte Listen. Grundabstand 8 dp, Seitenrand 16 dp, maximal 660 dp Inhaltsbreite. Texte stehen auf einfarbigen Flächen. Das lokale Hantelbild ist am Trainingseinstieg ohne Plan zu sehen.
- Alle Leistungen entstehen aus Eingaben. Die Startwerte der Planvorlagen sind Ziele. Das Abhaken speichert einen Satz. Der separate Abschluss verschiebt die Einheit in die Historie.

## 2. Erster Start und persönliche Ziele

- Auswahl Muskelaufbau, Abnehmen oder „Erst mal frei trainieren“. Der freie Einstieg überspringt die Einrichtung. Es gibt keine automatische Anfrage nach Benachrichtigungsrechten.
- Unter Zeitplanung verfügbare Wochentage einzeln auswählen, Wochenziel von 1 bis 14 und optionales Budget von 1 bis 9.999 Minuten pro Woche angeben. Ohne bestehenden Wert gilt 3. Weniger verfügbare Tage als Einheiten ergeben einen Hinweis.
- Optional Fokusübung, Last in kg, 1–30 Sätze und 1–200 Wiederholungen als Etappe festlegen. Beim Einstieg ist auch das heutige Gewicht möglich. Beim Ziel Abnehmen kann man selbst ein Zielgewicht wählen.
- Ohne bestehenden Plan schlägt die App bei einem verfügbaren Tag Ganzkörper, bei zwei oder vier Upper/Lower, sonst Push/Pull/Legs vor. Sie verwendet höchstens die Zahl der gewünschten Einheiten. Übungen und geschätzte Dauer vorab prüfen und Plan explizit aktivieren. Vorhandene Pläne bleiben bestehen.
- Bei einem Update haben laufende Einheiten Vorrang. Die Zielwahl ist verschiebbar. Über das Personensymbol unter „Profil und Ziele“ das Hauptziel ändern, pausieren, als neue Phase fortsetzen, abschließen oder archivieren. Der Abstand zur Etappe erscheint je Satz. Bei Erreichen lässt sich die Etappe halten oder ein nächster Schritt wählen.
- Wochenzieländerungen gelten standardmäßig ab nächstem Montag. Eine eigene Option setzt sie sofort in Kraft. Die App zeigt den aktuellen Stand, nächste Termine und geplante Änderungen. Für Zeiten ohne belegtes Ziel steht keine erfundene Quote.

## 3. Heute

- Die Hauptkarte zeigt je nach Zustand Training fortsetzen, geplanten Tag starten, freies Training beginnen, nächsten Termin ansehen oder das heutige Ergebnis öffnen. Ohne Plan ist eine Vorlagenvorschau verfügbar.
- Der lokale Coach bündelt eine Einschätzung. Die Wochenleiste zeigt Anzahl, Ziel, Montag bis Sonntag und absolvierte Tage. Der Wochenrückblick bleibt über die Oberfläche erreichbar. Bei aktivierter Gewichtsansicht führt „Gewicht eintragen“ zur Waage.
- Nach dem Folgetest zeigt das Ergebnis die tatsächlich bestätigten Leistungen und die erreichte Stufe. Die Rückkehr zur App rekonstruiert eine laufende Einheit aus Room.

## 4. Training, Bibliothek und Pläne

- Trainingstag direkt starten, frei beginnen, gespeicherte Tage auswählen oder Plan erstellen. Namen, Wochentage und Reihenfolge sind frei wählbar. Tage und Pläne lassen sich kopieren. Änderungen gelten für folgende Einheiten. Kopien bekommen neue IDs. Löschen eines Plans erhält historische Trainings.
- Vorlagen mit den Standardübungen
  - **Push/Pull/Legs** — Push mit Bankdrücken, Kurzhantel-Schulterdrücken und Trizepsdrücken. Pull mit Latzug, sitzendem Rudern und Hammercurls. Legs mit Kniebeugen, liegendem Beinbeuger und stehendem Wadenheben.
  - **Upper/Lower** — Oberkörper mit Bankdrücken, sitzendem Rudern, Schulterdrücken und Bizepscurls. Unterkörper mit Beinpresse, rumänischem Kreuzheben, Hip Thrust und sitzendem Wadenheben.
  - **Ganzkörper** — Kniebeugen, Bankdrücken, Latzug, Seitheben und Crunches.
  - **Individuell** — leerer erster Tag, Übungen selbst auswählen.
- Die Vorlagen im Planeditor beginnen mit Montag, Mittwoch und gegebenenfalls Freitag. Ein Plan braucht einen Namen und jeder Tag mindestens eine Übung. Übung hinzufügen, am Griff länger drücken und verschieben oder die Bedienungshilfen für „Nach oben“ und „Nach unten“ benutzen.
- Stift zum Bearbeiten der Satzziele. Standard 3 × 8–12, 90 Sekunden Pause, Schritt 2,5 kg. Einstellbar sind 1–30 Sätze, 1–200 Wdh., 0–1.800 Sekunden und Schritte von 0,01 bis 100 kg. Entfernen und Verwerfen von Änderungen werden bestätigt.
- Bibliothek nach Namen oder Gerät durchsuchen und nach Muskelgruppe filtern. Eigene Übungen mit Namen, Muskelgruppe, Gerät und Notiz ergänzen. Persönliche Notizen stehen bei der Übung im Training. Unterschiedliche Geräte oder Varianten getrennt anlegen, damit Vergleiche sinnvoll bleiben.

## 5. Während der Einheit

- Eine aktive Einheit zur selben Zeit. Dauer und laufende Pause oben. Pro Übung werden Gerät, Lastkonvention, persönliche Notiz, Vorwerte, Bestgewicht, Zielbereich und gegebenenfalls die einmalige Vormerkung angezeigt.
- Der erste offene Satz der ausgewählten Übung steht oben. Die Übungsleiste ermöglicht den direkten Wechsel, etwa für Supersätze. Die Reserve lässt sich aufklappen. Gewicht und Wiederholungen direkt ändern oder über Minus und Plus anpassen. Gewichte von 0,01 bis 3.000 kg, Wiederholungen von 1 bis 500 und optionale Reserve von 0 bis 10. Reserve bedeutet, wie viele Wiederholungen noch möglich gewesen wären.
- Als Vorschlag dienen eine gültige Vormerkung oder die letzten normalen Arbeitssätze. Fehlen diese, kann bei Körpergewicht die Messung vorgeschlagen werden. Sonst beginnt die Eingabe ohne Last mit der unteren Wiederholungsgrenze. Noch leere Folgesätze können die gerade bestätigten Werte übernehmen.
- Arbeit, Warm-up, Dropsatz und Supersatz auswählbar. Beim Supersatz entfällt die direkte Pause. Zur Partnerübung wechseln und deren abschließenden Satz als Arbeitssatz bestätigen. Die App stellt keine feste Paarverknüpfung her.
- Bestätigen speichert in Room, gibt haptische Rückmeldung und startet die eingestellte Pause. Mit „+30 s“ verlängern oder beenden. Nach Ablauf kann das Gerät vibrieren. Doppelbestätigung legt keinen zweiten Satz an.
- Auf eine Zeile tippen zum Korrigieren. Sätze hinzufügen oder entfernen, Übung ergänzen, austauschen, überspringen oder wieder aufnehmen. Bei Austausch mit bestätigten Sätzen vorab den Verlust bestätigen. Trainingsnotiz eingeben.
- Abschließen ab einem bestätigten Satz. Offene Vorschläge werden entfernt. Verwerfen löscht nach Rückfrage die aktive Einheit. Eine Vormerkung steht bei Abbruch weiter zur Verfügung. Unbestätigte Bearbeitungen können beim Prozessende verloren gehen.

## 6. Coach, Fortschritt und Verlauf

- Im Coach eine trainierte Übung auswählen. Standard ist die Fokusübung, sonst die letzte trainierte Übung. Die Begründung zeigt den Zielbereich, den Lastschritt bei einer Erhöhung und die einzelnen Sätze der Vergleichseinheiten. Der Folgetest stellt vorherige Leistung, Vorgabe und Ergebnis gegenüber.
- Für den Wochenbericht die aktuelle oder frühere Woche aufrufen. Unter Zeitplanung stehen die verfügbaren und geplanten Termine, bei hinreichenden Daten die Dauer sowie eine Vorschau der Kurzversion. Der Bereich Entwicklung und Ausblick zeigt die bedingten Szenarien.
- Unter Fortschritt zwischen Analyse und Verlauf wechseln. Die Analyse zeigt je eine Übungskennzahl und eine übergreifende Kennzahl. Die Schalter wechseln das Diagramm. In der Historie werden zunächst bis zu 20 Einheiten angezeigt. Weitere lassen sich nachladen.

- Vor dem ersten Arbeitssatz gibt es Einstiegshilfen für Fokus, Gewicht und Training. Danach sieht man je nach Ziel Gewichtstrend und Fokusleistung sowie Wochenvolumen, Veränderung und aktive Wochen. Filter für 7, 30, 90, 365 Tage und Gesamt.
- Übung auswählen. Diagramme zeigen Maximalgewicht, geschätztes 1RM, Übungsvolumen, Wiederholungen bei ausgewählter Last und Rekorde. Für alle Übungen gibt es Wochenvolumen, Trainingsfrequenz, durchschnittliche Dauer pro Woche und Arbeitssätze nach primärer Muskelgruppe. Punkte oder Datumsfelder antippen und Details oder Tabelle lesen.
- Verlauf mit neuester Einheit zuerst, Filter nach Übung, Kalender mit Monatswechsel, Auswahl eines Tages und Rücksetzen bei leeren Treffern. Detailseite mit Sätzen, Notiz, Folgetest und Wochenrückblick. Werte korrigieren, als frische Einheit duplizieren oder mit Bestätigung löschen. Duplizierte Sätze benötigen eine neue Bestätigung.

## 7. Einstellungen, Erinnerungen und Datenschutz

- **Ziele und Profil** öffnet die Zielverwaltung und schaltet die Gewichtsanzeige um. Ein Ausblenden löscht keine Messwerte.
- **Darstellung** schaltet das helle Design ein oder aus. Die Auswahl liegt lokal im DataStore.
- **Erinnerungen** schaltet Meldungen ein oder aus. Android 13 und höher fragt erst beim Einschalten oder Testen nach der Berechtigung. Standardmäßig aus. Trainingszeit standardmäßig 18 Uhr, über eine Uhrzeitauswahl minutengenau veränderbar. Ruhezeit standardmäßig 22–7 Uhr, in ganzen Stunden einstellbar. Gleiche Anfangs- und Endstunde deaktivieren die Ruhezeit. Tageslimit 1–6, Standard 2. Testmeldung über eine eigene Schaltfläche.
- **Satzpause** hat einen separaten Vibrationsschalter. Zum vollständigen Abschalten auch diesen deaktivieren. Systemvorgaben können das Hintergrundsignal verzögern.
- **Lokale Daten** bietet Trainings-CSV, separate Gewichts-CSV bei vorhandenen Messungen, vollständiges JSON-Backup und Wiederherstellung über den Android-Dateidialog. Trainingsexport mit Datum, Training, Übung, Gerät, Satz, Typ, kg, Wiederholungen und RIR. Gewichtsexport mit Datum und kg. Dezimalkomma und Semikolon als Feldtrenner.
- JSON enthält auch sensible Angaben. Sicher außerhalb der App aufbewahren. Wiederherstellung ersetzt den aktuellen Bestand nach Prüfung und Bestätigung. „Alle Daten löschen“ setzt die App nach Rückfrage zurück. Exportierte Dateien separat entfernen.

## 8. Alle integrierten Übungen mit stabiler ID

### Brust

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-0-0 | Bankdrücken | Langhantel |
| base-0-1 | Schrägbankdrücken | Langhantel |
| base-0-2 | Negativbankdrücken | Langhantel |
| base-0-3 | Bankdrücken | Kurzhanteln |
| base-0-4 | Schrägbankdrücken | Kurzhanteln |
| base-0-5 | Fliegende | Kurzhanteln |
| base-0-6 | Brustpresse | Maschine |
| base-0-7 | Butterfly | Maschine |
| base-0-8 | Überkreuzziehen | Kabelzug |
| base-0-9 | Liegestütze | Körpergewicht |
| base-0-10 | Brust-Dips | Körpergewicht |
| base-0-11 | Brust-Dips | Unterstützt |

### Rücken

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-1-0 | Klimmzüge | Körpergewicht |
| base-1-1 | Klimmzüge | Unterstützt |
| base-1-2 | Chin-ups | Körpergewicht |
| base-1-3 | Latzug | Maschine |
| base-1-4 | Rudern sitzend | Kabelzug |
| base-1-5 | Rudern vorgebeugt | Langhantel |
| base-1-6 | Rudern einarmig | Kurzhanteln |
| base-1-7 | T-Bar-Rudern | Maschine |
| base-1-8 | Überzüge | Kabelzug |
| base-1-9 | Kreuzheben | Langhantel |
| base-1-10 | Rudern | Maschine |
| base-1-11 | Rückenstrecken | Körpergewicht |

### Schultern

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-2-0 | Schulterdrücken | Langhantel |
| base-2-1 | Schulterdrücken | Kurzhanteln |
| base-2-2 | Schulterpresse | Maschine |
| base-2-3 | Seitheben | Kurzhanteln |
| base-2-4 | Seitheben | Kabelzug |
| base-2-5 | Seitheben | Maschine |
| base-2-6 | Frontheben | Kurzhanteln |
| base-2-7 | Reverse Butterfly | Maschine |
| base-2-8 | Face Pulls | Kabelzug |
| base-2-9 | Reverse Flys | Kurzhanteln |
| base-2-10 | Aufrechtes Rudern | Langhantel |

### Bizeps

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-3-0 | Bizepscurls | Langhantel |
| base-3-1 | Bizepscurls | Kurzhanteln |
| base-3-2 | Hammercurls | Kurzhanteln |
| base-3-3 | Konzentrationscurls | Kurzhanteln |
| base-3-4 | Scottcurls | Langhantel |
| base-3-5 | Schrägbankcurls | Kurzhanteln |
| base-3-6 | Curls | Kabelzug |
| base-3-7 | Hammercurls | Kabelzug |
| base-3-8 | Bizepscurls | Maschine |
| base-3-9 | Reverse Curls | Langhantel |

### Trizeps

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-4-0 | Trizepsdrücken | Kabelzug |
| base-4-1 | Strecken über Kopf | Kabelzug |
| base-4-2 | Enges Bankdrücken | Langhantel |
| base-4-3 | French Press | Langhantel |
| base-4-4 | Kickbacks | Kurzhanteln |
| base-4-5 | Trizepsstrecken | Kurzhanteln |
| base-4-6 | Dips | Körpergewicht |
| base-4-7 | Dips | Unterstützt |
| base-4-8 | Trizepspresse | Maschine |
| base-4-9 | Diamant-Liegestütze | Körpergewicht |

### Quadrizeps

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-5-0 | Kniebeugen | Langhantel |
| base-5-1 | Frontkniebeugen | Langhantel |
| base-5-2 | Goblet Squats | Kurzhanteln |
| base-5-3 | Beinpresse | Maschine |
| base-5-4 | Beinstrecker | Maschine |
| base-5-5 | Hackenschmidt | Maschine |
| base-5-6 | Ausfallschritte | Kurzhanteln |
| base-5-7 | Bulgarian Split Squats | Kurzhanteln |
| base-5-8 | Kniebeugen | Körpergewicht |
| base-5-9 | Pistol Squats | Körpergewicht |
| base-5-10 | Step-ups | Kurzhanteln |

### Beinbeuger

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-6-0 | Beinbeuger liegend | Maschine |
| base-6-1 | Beinbeuger sitzend | Maschine |
| base-6-2 | Beinbeuger stehend | Maschine |
| base-6-3 | Rumänisches Kreuzheben | Langhantel |
| base-6-4 | Rumänisches Kreuzheben | Kurzhanteln |
| base-6-5 | Nordic Curls | Körpergewicht |
| base-6-6 | Good Mornings | Langhantel |
| base-6-7 | Beincurls | Kabelzug |
| base-6-8 | Sliding Leg Curls | Körpergewicht |
| base-6-9 | Kreuzheben einbeinig | Kurzhanteln |

### Gesäß

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-7-0 | Hip Thrust | Langhantel |
| base-7-1 | Hip Thrust | Maschine |
| base-7-2 | Glute Bridge | Körpergewicht |
| base-7-3 | Glute Bridge | Langhantel |
| base-7-4 | Glute Kickbacks | Kabelzug |
| base-7-5 | Abduktion | Maschine |
| base-7-6 | Pull-through | Kabelzug |
| base-7-7 | Sumo-Kreuzheben | Langhantel |
| base-7-8 | Frog Pumps | Körpergewicht |
| base-7-9 | Abduktion | Kabelzug |

### Waden

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-8-0 | Wadenheben stehend | Maschine |
| base-8-1 | Wadenheben sitzend | Maschine |
| base-8-2 | Wadenheben | Körpergewicht |
| base-8-3 | Wadenheben | Kurzhanteln |
| base-8-4 | Wadenheben | Langhantel |
| base-8-5 | Wadenpresse | Maschine |
| base-8-6 | Wadenheben einbeinig | Körpergewicht |
| base-8-7 | Wadenheben sitzend | Kurzhanteln |
| base-8-8 | Donkey Calf Raises | Maschine |
| base-8-9 | Wadenheben einbeinig | Kurzhanteln |

### Bauch

| Kennung | Übung | Gerät |
| --- | --- | --- |
| base-9-0 | Crunches | Körpergewicht |
| base-9-1 | Crunches | Kabelzug |
| base-9-2 | Bauchpresse | Maschine |
| base-9-3 | Beinheben hängend | Körpergewicht |
| base-9-4 | Knieheben | Körpergewicht |
| base-9-5 | Reverse Crunches | Körpergewicht |
| base-9-6 | Sit-ups | Körpergewicht |
| base-9-7 | Russian Twist | Kurzhanteln |
| base-9-8 | Woodchopper | Kabelzug |
| base-9-9 | Fahrrad-Crunches | Körpergewicht |
| base-9-10 | V-Ups | Körpergewicht |
| base-9-11 | Beinheben liegend | Körpergewicht |

## 9. Regeln, Mentor und Szenarien

Die Eingabe in kg bezeichnet die effektive Gesamtlast je Wiederholung. Bei zwei gleichzeitig bewegten Kurzhanteln die Summe eintragen, bei einer einzelnen nur diese. Bei einseitigen Übungen jede Seite getrennt erfassen. Bei Körpergewicht das Körpergewicht einschließlich Zusatzlast, bei Unterstützung das Körpergewicht abzüglich Unterstützung eintragen. Das ist eine vereinfachte Konvention. Vergleichbar bleiben Werte bei gleichem Bewegungsumfang, gleicher Ausführung und gleichem Gerät.

- Das Volumen summiert kg × Wiederholungen für bestätigte Arbeits-, Drop- und Supersätze. Aufwärmsätze sind gekennzeichnet und im Verlauf sichtbar. Unbestätigte Vorschläge fließen in keine Statistik ein. 60 × 10 + 65 × 8 + 65 × 8 ergibt 1.640 kg.
- Das geschätzte 1RM nach Epley ist bei einer Wiederholung gleich der Last, von 2 bis 12 gleich Last × (1 + Wdh./30). Höhere Wiederholungszahlen liefern keinen Schätzwert. Kraftwerte sind Leistungsindikatoren. Sie erlauben keine exakte Bestimmung von Muskelwachstum.
- Rekorde vergleichen pro Übungs-ID alle früheren Einheiten. Die erste Leistung ist die Basis. Gewertet werden höhere Maximalgewichte, mehr Wiederholungen bei identischer Last, höhere 1RM-Schätzungen und mehr Übungsvolumen in einer Einheit. Korrekturen und Löschungen ändern auch spätere Rekorde.
- Wochen beginnen montags in der lokalen Zeitzone. Maßgeblich ist der Trainingsbeginn. Die Konstanz zählt aktive Wochen unter bis zu vier vollständigen Wochen seit dem bekannten Einstieg. Die Volumenänderung setzt Vorwochenvolumen größer null voraus. Die Dauer enthält Pausen und Unterbrechungen. Diagramme zeigen nur vorhandene Messpunkte. Zeitfilter begrenzen auch angeschnittene Kalenderwochen.
- Beim Wochenvergleich steht der bisherigen Woche derselbe Ausschnitt der Vorwoche gegenüber. Es zählen Kalenderdaten der lokalen Zeitzone. Eine Erfüllung eines geplanten Termins erfordert den passenden Tag und dessen ID. Ein freies Training zählt für das Wochenziel.

### Ziele und Wiegen

- Unter **Profil und Ziele** lassen sich verfügbare Wochentage, Minutenbudget, Fokusübung, Last, Sätze und Wiederholungen festlegen. Bei Abnehmen ist ein Zielgewicht optional. Wochenziele von 1 bis 14 gelten ab nächstem Montag oder auf Wunsch sofort. Ein Zielwechsel beginnt eine neue Phase. Pausierte Ziele können als neue Phase fortgesetzt werden.
- Pro Datum ist eine Messung ab 01.01.1970 bis heute möglich. Eingabe in kg mit Punkt oder Komma und bis zu drei Nachkommastellen, gespeichert als positive ganze Gramm. Bei einem vorhandenen Eintrag oder einer Änderung über 5 % wird nachgefragt. Korrektur und Löschen stehen unter dem Messverlauf. Die Sichtbarkeit ist abschaltbar.
- Die letzte Körpermessung kann einen noch leeren Vorschlag bei einer Körpergewichtsübung liefern. Der tatsächlich bestätigte Satz bleibt unabhängig. Für unterstützte Übungen ist die effektive Last manuell zu ermitteln.

### Coach und Wochenbericht

- Unter **Heute** stehen Training und Wochenstand. Der Rückblick zählt Einheiten, verschiedene Tage und belegte Termine getrennt. Er lässt sich wochenweise durchblättern. Aus den einzelnen Einheiten lassen sich die Sätze öffnen. Persönliche Angaben, Woche und Übungs-ID bestimmen den Vergleich. Die Auswertung benötigt keine Benachrichtigung.
- Nur vollständige, normale Arbeitssätze mit einheitlicher Last innerhalb der Einheit, gleicher Übungs-ID, gleichem Trainingstag und passendem Satzziel kommen für eine Empfehlung infrage. Die letzten zwei Einheiten müssen vergleichbar sein. Bei zweimal sinkendem bestem geschätztem 1RM oder Unterschreiten der unteren Grenze zuerst Technik und Last prüfen. Reserve null oder unbekannt blockiert aktive Steigerungen. Beim Abnehmen steht Leistungserhalt im Vordergrund. Gewicht und Leistung werden getrennt beobachtet.
- Wenn alle Sätze Reserve haben, wird eine zusätzliche Wiederholung in einem passenden Satz angeboten. An der Obergrenze ist ein konfigurierter Lastschritt bis einschließlich 10 % möglich, dann beginnt der Versuch an der unteren Wiederholungsgrenze. Bei Körpergewicht und Unterstützung gibt es keine automatische Erhöhung der Last.
- **Warum?** zeigt Quellen, Vorher und Nachher. Ändern, einmalig vormerken oder verwerfen. Ein abgebrochenes Training verbraucht eine Vormerkung nicht. Erst die passende abgeschlossene Einheit verknüpft das Ergebnis. Pro Satz wird die Wiederholungszahl geprüft. Bei anderer Last, geändertem Gerät oder fehlenden Sätzen lautet das Ergebnis „Nicht vergleichbar“. Basisplan und bestätigte Werte bleiben unberührt.

### Experimentelle Szenarien

- **Kraft** verwendet vier vollständige Einheiten gleicher Last mit Reserve und maximal 21 Tagen Abstand. Keine Richtungswechsel, keine Sprünge über zwei Wiederholungen und keine volle Obergrenze. Die mittlere der drei sortierten Differenzen wird auf ±1 begrenzt. Der Bereich reicht vom letzten Wert bis zum neuen Endpunkt.
- **Gewicht** verwendet die Tageswerte je abgeschlossener Kalenderwoche ohne Auffüllen. Für einen Vergleich braucht es je drei Messtage. Der Ausblick setzt vier aufeinanderfolgende Wochen im selben Ziel voraus. Änderungen müssen das gleiche Vorzeichen oder null haben, höchstens 300 g auseinanderliegen und jeweils höchstens 1 % des vorigen Mittels betragen. Der Median der Änderungen wird einmal addiert. Die Anzeige rundet auf 0,1 kg. Diese Produktregeln erlauben keine medizinische Aussage.
- **Zeit** nutzt bis zu zwei vollständige Durchläufe pro Trainingstag mit gleichem Umfang. Nur mit vollständigen Zeiten gibt es eine Summe der jeweils letzten Dauern. Die Planalternative schätzt pro Übung eine Minute je Satz, zwei Minuten für den Wechsel und alle Pausen zwischen den Sätzen. Für das 25-Minuten-Fenster wird die Fokusübung bevorzugt und jede Auslassung vor dem Start angezeigt. Die Auswahl gilt für eine Einheit.

### Erinnerungen und Grenzen

Android 13 oder höher fragt nach der Berechtigung erst beim Aktivieren oder Testen. Trainingserinnerungen, verpasste Einheiten nach zwei Stunden, Rekorde, Wochenziel und Montagsrückblick laufen lokal. Ein WorkManager-Auftrag prüft bei aktivierter Option in einem flexiblen 15-Minuten-Intervall. Eine bereits absolvierte oder laufende Einheit unterdrückt Trainingserinnerungen an diesem Tag. Ruhetage erhalten keine Trainingsaufforderung. Wochenberichte werden montags ab 9 Uhr für die Vorwoche erzeugt. Die Ereignis-ID verhindert Wiederholungen. Ruhezeiten gelten auch über Mitternacht.

Pausen verwenden eine gespeicherte Endzeit, den sichtbaren Countdown und einen ungenauen AlarmManager-Alarm. Die Datenbank koordiniert das einmalige Signal. Ein mehr als zwei Minuten verspätetes Signal wird verworfen. Vibration lässt sich separat ausschalten. Pausensignale und manuelle Tests sind vom Tageslimit ausgenommen. Doze, gesperrte Benachrichtigungskanäle, Stromsparmodi, erzwungenes Beenden und Herstellerregeln können Signale verzögern oder verhindern. Für minutengenaue Zustellung gibt es keine Garantie.

Die Daten bleiben auf dem Gerät. Exporte sind unverschlüsselt. Bestätigte Sätze und die laufende Einheit sind dauerhaft gespeichert. Unbestätigte Eingaben und Änderungen im offenen Planeditor können beim Beenden verloren gehen. Sehr lange Verläufe erhöhen den Aufwand für die Neuberechnung. Physische Geräte, herstellerspezifische Hintergrundbeschränkungen, die tatsächliche Vibration und eine persönlich signierte Release-APK müssen separat geprüft werden.

## 10. Projekt, Migrationen und Teststand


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
