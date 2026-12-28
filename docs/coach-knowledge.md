# Coach 5.0 · von der Frage zum Beleg

Die App berechnet Antworten lokal. Es gibt keinen externen KI-Aufruf. Keine Diagnose, keine automatische Laständerung und keine Schätzung von Muskelwachstum aus dem Trainingsvolumen.

## Fragen stellen

Im Coach „Frag deinen Coach“ öffnen. Eine Frage eingeben oder einen Vorschlag wählen. Über „Grundlage ansehen“ die verwendeten Übungen und Einheiten prüfen. Die Frage lässt sich bearbeiten. Das Gespräch lebt im geöffneten Bereich. Ein freiwillig gemerktes Thema enthält den Intent, keinen Freitext.

* „Wie lief gestern?“ fasst bestätigte Arbeitssätze, Wiederholungen und Volumen zusammen. Dauer gilt für die ganzen beteiligten Einheiten. Ohne Zeitraum bezieht sich eine Bilanz auf die letzte passende Einheit.
* „Bin ich beim Bankdrücken stärker geworden?“ vergleicht Wiederholungen gleicher Last. Gerätevarianten haben eigene IDs. Bei mehreren Treffern fragt die App nach. Nicht jede Umgangsform, Schreibweise oder Wechsel der Übung im laufenden Gespräch wird erkannt. Bei unklarer Zuordnung die Auswahl und Belege prüfen.
* „Und letzte Woche?“ übernimmt bei passender Folgefrage den aktuellen Kontext. Unterstützt sind heute, gestern, laufende und vorherige Kalenderwoche sowie laufender und vorheriger Monat. Kalenderdaten werden in der lokalen Zeitzone ausgewertet.
* „Was soll ich heute trainieren?“ verwendet den nächsten Plan, Ruhezeiten und die vorhandene Empfehlungslogik. „Ich habe nur 20 Minuten“ führt zur Planung. „Welche Muskelgruppe fehlt laut Plan?“ vergleicht Soll und Ist. Gewichtstrend, Erholung, Motivation und bedingter Ausblick sind eigene Fragearten.
* Fehlende Daten sind kein Nullwert. Bei Schmerz, Fieber oder medizinischen Fragen greift eine Stichwortgrenze. Diese ist keine medizinische Triage. Bei Beschwerden Training unterbrechen und fachlich abklären lassen.

## Vergleich und Vorschläge

Analysis, Mentor und Forecast bleiben maßgeblich. Volumen ist die Summe der erfassten Lasten mal Wiederholungen gemäß der vorhandenen Satz- und Belastungsregeln. Warm-ups zählen nicht zum Arbeitsvolumen. Beispiel aus dem Testbestand mit drei Sätzen zu je zehn Wiederholungen bei 62,5 kg ergibt 1.875 kg. Nach Korrektur eines Satzes auf acht Wiederholungen sind es 1.750 kg.

Der Fragevergleich verlangt gleiche Ziele, Last, vollständige Versuche und gleiche RIR-Folge. Unbekannte Reserve wird ausdrücklich benannt. Drei gleichartige Folgen mit ausreichend kurzen Abständen zeigen gleichbleibende Leistung, keine belegte Ursache. Ein Szenario nutzt strengthForecast mit bis zu vier Versuchen. Für eine Steigerung sind die strengeren Bedingungen der bestehenden Planempfehlung entscheidend. Ein vorgeschlagenes Gewicht wird nie als tatsächlich trainiert gespeichert.

„Plan anpassen“ bietet je aktivem Tag die letzte geeignete Übung außerhalb des Schwerpunkts mit mindestens drei Sätzen an. Eine Auswahl reduziert je einen Satz. Nur nach Bestätigung, bei unverändertem Stand und ohne Live-Einheit schreiben. Eine Rücknahme liegt in einer eigenen lokalen Tabelle, unabhängig von den Einstellungen. Sie bleibt bis zur Ausführung oder ausdrücklichen Löschung gespeichert. Das Backup übernimmt sie über ein optionales Feld. Ein älterer App-Stand kann dieses Feld nicht lesen. Historische Sätze bleiben unverändert.

## Gedächtnis und Sprache

Beast, Strategist, Mentor oder Mix wählen. Alte Stile Direkt, Sachlich und Ruhig werden beim Lesen zugeordnet. Die Intensität ändert Überschrift und Auswahl, keine Belastung. Situation und Datum bzw. Einheit bestimmen die Auswahl. Je Kontext, Stil und Intensität bleiben höchstens vier Einträge, die letzten drei Kurztextpositionen werden bei neuer Auswahl übersprungen. Mix kann zwischen Stilen wechseln. Für längere Texte besteht kein separates Wiederholungsfenster.

„Vorlieben merken“ deaktiviert die Nutzung des Auswahlverlaufs und die Personalisierung der Fragevorschläge. Bewertungen lassen sich einzeln entfernen. Zurücksetzen löscht Vorlieben, Erfahrungsangabe, Thema und Impulsverlauf. Trainingshistorie, Geräte und Entscheidungen bleiben erhalten. Die Angaben sind Bestandteil der lokalen Sicherung.

[Redaktionsregister](impulse-5.0.tsv) über python3 tools/check_voice.py erzeugen. 204 kurze und 51 längere neue Texte plus 120 kurze und 24 längere bestehende Texte. Eindeutigkeit und Struktur geprüft. Keine vollständige semantische Einzelprüfung, kein Versprechen, dass ähnlich klingende Texte ausbleiben. Der Kontext „Plan anpassen“ wird bei einer offenen Rücknahme oder bei überschrittenem Zeitbudget mit einer möglichen Satzreduktion eingesetzt. Heute und Trainingsabschluss bieten die Langfassung auf Wunsch direkt an.

## Optionaler KI-Coach über einen eigenen Endpunkt

Für einen privaten Debug-Build die beiden Werte in der Git-ignorierten Datei
`local.properties` im Projektstamm ergänzen.

```properties
coachUrl=https://DEIN-PROJEKT.vercel.app/api/coach
coachAppSecret=DEIN_BESCHRAENKTER_APP_TOKEN
```

Danach `./gradlew assembleDebug` ausführen und unter Einstellungen → Darstellung im Bereich
„Coach“ den Schalter „KI-Coach (Online)“ aktivieren. Die Zustimmung ist beim
ersten Start aus und bleibt auf dem Gerät. Sie wird beim Löschen aller Daten
zurückgesetzt und ist kein Teil des Backups.

Der Endpunkt nimmt `POST` mit `Content-Type: application/json` sowie
`Authorization: Bearer <coachAppSecret>` an. Der Request enthält ausschließlich
`question`, `facts` und `style`. Die Frage wird aus dem lokal erkannten
Anliegen und Zeitraum formuliert. Beispiele sind eine Trainingsbilanz und ein
Vergleich der Wiederholungsleistung. `facts` enthält `efforts` mit
Katalognamen oder „Eigene Übung“ und Satzwerten `loadKg` sowie `reps`,
`repetitionsDelta`, `painStop` und `truncated`. Die Auswahl reicht über
höchstens zwölf Übungsblöcke mit je dreißig Sätzen. Für Körpergewichtsübungen
und unterstützte Varianten bleibt `loadKg` leer. Bei einer gesundheitlichen
Schutzantwort, fehlender Grundlage oder notwendiger Rückfrage erfolgt kein Aufruf.
Freitext, Körpermesswerte, Health-Connect-Daten, Notizen und IDs bleiben lokal.

Der Server antwortet mit HTTP 200 und JSON im Format
`{"answer":"Kurze Einordnung auf Deutsch."}`. Der Text ergänzt die sichtbare
lokale Antwort und darf nur die vorhandenen Fakten einordnen. Der Server sollte
den App-Token prüfen, Anfragen begrenzen und Modellzugangsdaten in seinen eigenen
Umgebungsvariablen halten. Ein in BuildConfig eingebetteter App-Token lässt sich
aus der Debug-APK auslesen. Verwende deshalb einen separat widerrufbaren, eng
begrenzten Token und teile die konfigurierte APK nur privat.

Die HTTP-Anfrage hat ein Gesamtlimit von fünf Sekunden einschließlich
Verbindungsaufbau und Antwort. Fehler, HTTP 429 und ungültige Antworten führen
ohne Meldung zur lokalen Antwort. Standard- und Release-Builds starten ohne
Online-Coach-Konfiguration. Der normale Build ohne Online-Coach oder CREW
enthält keine Internetberechtigung.

## APK im GitHub-Browser bauen

Öffne **Settings → Secrets and variables → Actions → New repository secret**
im Repository. Lege zwei Einträge an.

| Name | Wert |
|---|---|
| `COACH_APP_SECRET` | Derselbe App-Token, den die Vercel-Funktion im Bearer-Header prüft. |
| `APK_ARCHIVE_PASSWORD` | Ein separates, zufällig erzeugtes Passwort mit mindestens 20 Zeichen. Bewahre es zum Entpacken auf. |

Unter **Actions → GYM.OS Coach APK → Run workflow** wählst du `main` und
startest den Build. GitHub lädt den App-Code aus `work` und verwendet die
Produktionsroute `https://gym-os-coach.vercel.app/api/coach`. Öffne nach
einem grünen Lauf unter **Artifacts** den Download
**GYM.OS-Coach-verschluesselt**. Entpacke die heruntergeladene ZIP und öffne
das darin liegende `GYM.OS-Coach.7z` mit einem Programm wie 7-Zip und
deinem Archivpasswort. Darin liegt die installierbare APK.

Das Repository ist öffentlich. Das Archiv ist verschlüsselt, denn der
App-Token lässt sich aus der entpackten APK auslesen. Teile die APK nur
mit Personen, die den Token verwenden dürfen.

Für Updates ohne Neuinstallation kann ein vorhandener Android-Debug-Keystore
mit Alias `androiddebugkey` und den Android-Standardpasswörtern als
Base64-Text im optionalen Secret `APK_SIGNING_KEY_BASE64` liegen. Mit
diesem Secret benutzt jeder Lauf dieselbe Signatur. Ohne dieses Secret
erzeugt jeder GitHub-Runner seinen eigenen Debug-Schlüssel. Wenn Android
wegen einer anderen Signatur die Installation ablehnt, sichere deine
Trainingsdaten per JSON-Export, bevor du eine bestehende App deinstallierst.
