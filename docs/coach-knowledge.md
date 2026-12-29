# Coach 5.0 · von der Frage zum Beleg

Die App berechnet Antworten standardmäßig lokal. Der separate persönliche Debug-Entwicklertest kann nach Freigabe und ausdrücklicher Zustimmung ergänzende KI-Erklärungen abrufen. Keine Diagnose, keine automatische Laständerung und keine Schätzung von Muskelwachstum aus dem Trainingsvolumen.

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

Für einen privaten Entwickler-Debug-Build ausschließlich die nichtgeheime URL in
`local.properties` im Projektstamm ergänzen:

```properties
coachUrl=https://gym-os-coach.vercel.app/api/coach
```

Kein `coachAppSecret` und keine Anbieter-API-Schlüssel in der APK, in BuildConfig,
in local.properties oder im CI-Build. Unter Einstellungen → Darstellung → Coach
„Persönlichen Zugang erzeugen“ wählen. Das Gerät erzeugt ein zufälliges
256-Bit-Credential und verschlüsselt es mit Android Keystore AES-GCM in einem
vom Backup ausgeschlossenen internen Ordner. Nur der SHA-256-Fingerabdruck wird angezeigt
und kann kopiert werden. Der Endpunktbesitzer registriert genau diesen
Fingerabdruck serverseitig. Nach Freigabe lässt sich der Schalter aktivieren;
die App prüft die Anmeldung ohne Modellaufruf. Der Test ist standardmäßig aus,
kein Teil der Sicherung und unabhängig von CREW. Beim Zurücksetzen aller Daten
wird der Gerätezugang entfernt.

Der Endpunkt nimmt `POST` mit `Content-Type: application/json` sowie
`Authorization: Bearer <persönliches Geräte-Credential>` an. Der Request enthält ausschließlich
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
lokale Antwort und darf nur die vorhandenen Fakten einordnen. Der neue Endpunkt nimmt ausschließlich den registrierten Credential-Fingerabdruck an
(`COACH_OWNER_TOKEN_SHA256`). Ohne gültige Registrierung und
`COACH_CLOUD_TEST_ENABLED=true` bleibt er gesperrt. Schlüsselrotation und das
Deaktivieren des Testschalters sind serverseitig möglich. Modellzugangsdaten
bleiben serverseitig. Vor einer Öffnung der Produktions-URL muss das
kostenlose Kontingent geprüft und ein Rate-Limit aktiviert sein. Alte
Deployment-URLs bleiben geschützt. Keine gemeinsame Cloud-Nutzung für CREW
oder öffentlich verteilte APKs. Die kostenlose Gemini-API ist nur für den
privaten Entwicklertest vorgesehen, nicht für die Bereitstellung an andere
Nutzer im EWR.

Die HTTP-Anfrage hat ein Gesamtlimit von fünf Sekunden einschließlich
Verbindungsaufbau und Antwort. Fehler, HTTP 429 und ungültige Antworten führen
ohne Meldung zur lokalen Antwort. Standard- und Release-Builds starten ohne
Online-Coach-Konfiguration. Der normale Build ohne Online-Coach oder CREW
enthält keine Internetberechtigung.

## APK im GitHub-Browser bauen

Der GitHub-Workflow „GYM.OS Coach APK“ benötigt für das verschlüsselte
Archiv nur `APK_ARCHIVE_PASSWORD` (mindestens 20 Zeichen) und optional das
bestehende `APK_SIGNING_KEY_BASE64`, niemals ein Coach-Credential. Vorhandene
alte `COACH_APP_SECRET`-Einträge werden nicht verwendet.

Unter **Actions → GYM.OS Coach APK → Run workflow** nur für den eigenen
Entwicklertest `owner_coach` aktivieren. Für Freunde bleibt der Schalter aus.
Ein verifizierter CREW-Endpunkt kann separat als `crew_endpoint` eingetragen werden.
Der Lauf `check_coach` prüft ausschließlich, dass anonyme Anfragen verweigert
werden, ohne Zugangsdaten oder Modellaufrufe.

Öffne nach einem grünen Lauf unter **Artifacts** den Download
**GYM.OS-Coach-verschluesselt**. Entpacke die heruntergeladene ZIP und öffne
das darin liegende `GYM.OS-Coach.7z` mit einem Programm wie 7-Zip und
deinem Archivpasswort. Darin liegt die installierbare APK.

Für Updates ohne Neuinstallation kann ein vorhandener Android-Debug-Keystore
mit Alias `androiddebugkey` und den Android-Standardpasswörtern als
Base64-Text im optionalen Secret `APK_SIGNING_KEY_BASE64` liegen. Mit
diesem Secret benutzt jeder Lauf dieselbe Signatur. Ohne dieses Secret
erzeugt jeder GitHub-Runner seinen eigenen Debug-Schlüssel. Wenn Android
wegen einer anderen Signatur die Installation ablehnt, sichere deine
Trainingsdaten per JSON-Export, bevor du eine bestehende App deinstallierst.
