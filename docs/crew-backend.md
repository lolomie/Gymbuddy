# CREW · private Testumgebung

**Keine Produktionsfreigabe.** Die private Cloud-Testumgebung in Frankfurt ist eingerichtet; Cloud-Zugriff bleibt gesperrt, bis TLS, Ende-zu-Ende-Tests und Edge-Drosselung nachgewiesen sind. Der normale Build enthält keine Internetberechtigung. Der Debug-Build mit CREW setzt einen eigenen, kontrollierten HTTPS-Endpunkt voraus. Keine fremden Personen oder Gesundheitsdaten für Tests verwenden.

## Lokaler Test mit Python 3.12

```sh
cd crew
python -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
python -m unittest -v
python smoke.py
umask 077
mkdir -p "$HOME/gymos-test"
export CREW_DB="$HOME/gymos-test/private.sqlite" CREW_ENABLED=1
python server.py init
python server.py grant
uvicorn server:app --host 127.0.0.1 --no-access-log
```

Tests benutzen temporäre Datenbanken. Für jeden weiteren Testnutzer einen eigenen Code erzeugen. Nur verifizierten volljährigen Testern persönlich übergeben. Er gilt einmalig 30 Minuten. Für erneuten Zugang nach Identitätsprüfung `python server.py grant UUID` mit der bestehenden Nutzer-ID. Anmeldung ersetzt die vorherige Sitzung, maximal sieben Tage gültig. App hält den Bearer im Arbeitsspeicher. Nach Prozessende ist ein neuer Zugangscode erforderlich. Keine Mail-Weiterleitung, kein OAuth-Redirect. Freundescodes separat in der App erzeugen.

## Android und Betrieb

* Eigene isolierte Testinstanz in der EU, Laufwerk verschlüsseln, DB außerhalb des Webroots, eigenes OS-Konto. Konfiguration siehe .env.example, Umgebungsvariablen im Dienst setzen. SQLite-Erstschema schema.sql ist wiederholt anwendbar. Vor künftigen Änderungen offline sichern und Migration an einer Kopie testen.
* Nur POST /v1 über TLS durchlassen. Body auf 430000 Bytes begrenzen, Rate Limit pro IP vor dem Dienst (zusätzlich zu den internen Kontingenten), keine Logs für Header, Body, URLs mit Parametern oder Medien. Kein Proxy-Cache. Kein Client-Zugriff auf Dateien. Im Projektstamm `./gradlew -PcrewUrl=https://HOST/v1 assembleDebug` mit realem Host. Nur auf isolierten Testgeräten verwenden. CREW über die Kopfzeile öffnen.
* SQLite hat keine PostgreSQL-RLS. Schutzgrenze ist der einzige API-Prozess. Jede Anfrage prüft die Sitzung, Schreibvorgänge laufen in BEGIN IMMEDIATE. Post-Zugriff verlangt gültige Empfängerliste, Ablauf, Beziehung und ggf. Mitgliedschaft. Änderungen der Gruppe vor dem Senden erfordern eine neue Vorschau. Bilder liegen neu kodiert privat in der DB. Auch der Abruf prüft Rechte. Keine öffentlichen Links. Bereits kopierte Inhalte lassen sich nicht zurückholen.
* Pro Minute mit demselben Konto und derselben Umgebung `cd crew && python worker.py` ausführen. Abgelaufene Inhalte werden schon beim Zugriff ausgefiltert. Physische Bereinigung einschließlich der Bilder per Fremdschlüssel. Fotos nach 24 Stunden, längere Laufzeit bei gemeinsamen Zielen. Sicherungen separat mit kurzer Löschfrist verwalten. Keine dauerhaft archivierten Fotos.
* Optional Push im separaten Testprojekt. Für den Worker zusätzlich `pip install 'google-auth[requests]'`, FCM_PROJECT und Google Application Default Credentials nur auf dem Server. Android-Projekt für de.gymos registrieren. Die öffentlichen String-Ressourcen google_app_id, google_api_key, project_id und gcm_defaultSenderId in app/src/debug/res/values/crew_firebase.xml lokal hinterlegen, Schlüssel auf die App beschränken. Mit zusätzlichem `-PcrewPush=true` bauen. Registrieren erst nach Zustimmung. Tokenwechsel erfordert erneute Registrierung. Worker versucht die neutrale Zustellung einmal, ohne Bild, Nachrichtentext oder Nutzer-ID. Inbox bleibt manuell erreichbar. Keine Zustellgarantie.
* Standardgrenzen 10 Konten, höchstens 10 Gruppenmitglieder, 45 authentifizierte Aufrufversuche pro Konto je Minute (auch abgewiesene) sowie 45 Anmeldeversuche je Minute instanzweit, 25 Beiträge und 2 Fotos täglich je Absender, 15 MB gespeicherte Bilder, 400 MB gezählte Medienantworten je UTC-Monat. Zähler decken TLS, Fehler, Text, Hosting und Backups nicht vollständig ab. Betreiber muss diese zusätzlich messen, bei 70/85/95 Prozent prüfen, drosseln und stoppen. Keine automatischen Anbieterwarnungen eingerichtet. Kein verifizierter Tarif oder zugesicherter Nullpreis. Keine Zahlungsmittel hinterlegen. Notstopp über CREW_ENABLED=0 und Neustart von API und Worker, ggf. Proxy schließen. Offline-Training bleibt verfügbar.
* Meldungen in report zugriffsbeschränkt prüfen, Vorfälle dokumentieren und betroffene Sitzungen widerrufen. Kein Moderationsportal. Export umfasst eigene Textdaten, kein vollständiges Medienarchiv. Löschungen und Sperren mit zwei weiteren Konten gegenprüfen. Vor produktivem Betrieb fehlen insbesondere Betreiber- und Löschkonzept, Rechtsprüfung, unabhängiger Zugriffstest, laufende Budgetüberwachung und Ende-zu-Ende-Abnahme.

## Anforderungen an einen kostenlosen Host

Der aktuelle Dienst braucht einen langlebigen, beschreibbaren SQLite-Speicher und einen unabhängigen, mindestens minütlich gestarteten Worker. Ein flüchtiges Dateisystem ist keine zulässige Datenbank. Beispielsweise sind Vercel Functions mit lokalem SQLite und Render Free ohne langlebiges Laufwerk hierfür ungeeignet; sie können Daten bei Neustart oder Inaktivität verlieren. Ein vorhandener, kontrollierter Dauerbetrieb auf einem EU-Rechner kann den Dienst aufnehmen, sofern HTTPS, Rate-Limits, Datenträger-Verschlüsselung, Zugriffsschutz und die oben genannten Abnahmen gewährleistet sind. Ein dauerhaft kostenloses Hosting mit diesen Anforderungen ist nicht eingerichtet oder nachgewiesen. Keine Zahlungsdaten hinterlegen; kein öffentlicher Test mit echten Nutzerdaten ohne Freigabe.

### Private Cloud-Beta: Supabase + Vercel (nicht öffentlich aktiviert)

Die optionale PostgreSQL-Variante nutzt dieselbe API. Der normale SQLite-Betrieb bleibt erhalten.
- Supabase Free stellt laut [Tarif](https://supabase.com/pricing) 500 MB DB-Speicher pro aktivem Projekt bereit. [Cron](https://supabase.com/docs/guides/cron) kann im DB-Prozess minütlich aufräumen. Das Projekt kann jedoch [bei geringer Aktivität pausiert werden](https://supabase.com/docs/guides/platform/free-project-pausing); währenddessen läuft auch kein Löschjob. Daher nur eine geschlossene Testumgebung ohne echte Fotos, bis Löschfristen, Aufbewahrung beim Anbieter und Datenverarbeitung geklärt sind. Eine SQL-Löschung ist nicht gleichbedeutend mit physischer Überschreibung sämtlicher PostgreSQL-/Anbieter-Backups.
- Vercel Hobby unterstützt [FastAPI](https://vercel.com/docs/frameworks/backend/fastapi), eigene Cron-Jobs aber nur täglich. Daher findet die minütliche DB-Bereinigung in Supabase statt. Hobby nur persönliche, nicht-kommerzielle Nutzung. Vor Bereitstellung Free-Tarif, freie Kontingente, EU-Region, DNS/TLS, IP-bezogene Drosselung und kostenfreien Notstopp prüfen; keinerlei Zahlungsmittel hinterlegen.
- Neues isoliertes Supabase-Projekt in EU auswählen. Als DB-Admin eine separate Login-Rolle (nur serverseitig, zufälliges Passwort) und privates Schema `gymcrew` mit dieser Rolle als Eigentümer anlegen. Keine Supabase-Data-API-Freigabe für `gymcrew`; keine anonymen, öffentlichen oder authentifizierten App-Rollen berechtigen. Schema mit `CREW_PG_DSN=<private verifizierte TLS-Verbindung>` und `python server.py init` über die dedizierte Rolle initialisieren. `supabase-cron.sql` als DB-Admin ausführen; Rollenrechte für den Job separat prüfen. Der Eigentümer der Funktion muss dem Cron-Administrator ausdrücklich USAGE auf das Schema und EXECUTE auf gymcrew.purge_expired() gewähren (keine allgemeinen Tabellenrechte nötig). Der API-Prozess verwendet den privaten Namensraum, keine privilegierte Admin-/Service-Role. Der globale Transaktionslock erhält den bisherigen Schutz vor konkurrierenden Anfragen.
- Vercel Root Directory `crew`, Framework FastAPI, Region Frankfurt (`fra1`), serverseitige Umgebungsvariablen `CREW_PG_DSN` (Transaktionspooler mit TLS-Zertifikatsprüfung) und zunächst `CREW_ENABLED=0`. Kein Clientgeheimnis. Der Hosted-Build erzwingt TLS-Hostname- und Zertifikatsprüfung mittels offizieller Supabase-Root-CA (`crew/supabase-root-ca.crt`, SHA-256 807025ad50d4ed219d2c9c7d299c004f824eb00cf7f65afef607d07b72e6cafa; [Quelle und Rotation](https://supabase.com/docs/guides/platform/ssl-enforcement)). Ohne diese CA bleibt die Verbindung gesperrt. Bei Rotation die CA aus dem Dashboard aktualisieren und neu testen. Ohne DB-Verbindung bleibt der Dienst deaktiviert. Externe Proxy/IP-Limits, Worker-Überwachung und kostenlose Quoten vor dem Test nachweisen. Erst danach mit Testdaten aktivieren, tatsächlichen Ablauf per Cron bestätigen, CREW_DEBUG auf isolierten Android-Geräten prüfen.
- FCM bleibt optional und ist in diesem Cloud-Skelett nicht eingerichtet; Inbox und manuelle Aktualisierung benötigen kein Push. Die bestehende Python-Worker-Funktion kann bei einem vertrauenswürdigen Dienst mit tatsächlichem Provider-Kontext weiterverwendet werden.
- Bestehende SQLite-Testdaten nicht stillschweigend auf Dritte übertragen. Erst nach Freigabe und expliziter Migration eine neue DB bevölkern. Die neue Cloud-DB beginnt leer.

Lokaler PostgreSQL-Vertragstest mit rein synthetischen Daten: `pip install pgserver==0.1.4`, `python postgres_test.py` (im Ordner crew). Startet temporären lokalen PostgreSQL, keine Netzverbindung zu anderen Rechnern. Die gleichen Tests laufen zusätzlich weiterhin auf SQLite.
