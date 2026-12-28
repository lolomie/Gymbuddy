# CREW · private Testumgebung

**Keine Produktionsfreigabe.** Es gibt keinen eingerichteten Cloud-Dienst. Der normale Build enthält keine Internetberechtigung. Der Debug-Build mit CREW setzt einen eigenen, kontrollierten HTTPS-Endpunkt voraus. Keine fremden Personen oder Gesundheitsdaten für Tests verwenden.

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
* Nur POST /v1 über TLS durchlassen. Body auf 430000 Bytes begrenzen, Rate Limit pro IP vor dem Dienst, keine Logs für Header, Body, URLs mit Parametern oder Medien. Kein Proxy-Cache. Kein Client-Zugriff auf Dateien. Im Projektstamm `./gradlew -PcrewUrl=https://HOST/v1 assembleDebug` mit realem Host. Nur auf isolierten Testgeräten verwenden. CREW über die Kopfzeile öffnen.
* SQLite hat keine PostgreSQL-RLS. Schutzgrenze ist der einzige API-Prozess. Jede Anfrage prüft die Sitzung, Schreibvorgänge laufen in BEGIN IMMEDIATE. Post-Zugriff verlangt gültige Empfängerliste, Ablauf, Beziehung und ggf. Mitgliedschaft. Änderungen der Gruppe vor dem Senden erfordern eine neue Vorschau. Bilder liegen neu kodiert privat in der DB. Auch der Abruf prüft Rechte. Keine öffentlichen Links. Bereits kopierte Inhalte lassen sich nicht zurückholen.
* Pro Minute mit demselben Konto und derselben Umgebung `cd crew && python worker.py` ausführen. Abgelaufene Inhalte werden schon beim Zugriff ausgefiltert. Physische Bereinigung einschließlich der Bilder per Fremdschlüssel. Fotos nach 24 Stunden, längere Laufzeit bei gemeinsamen Zielen. Sicherungen separat mit kurzer Löschfrist verwalten. Keine dauerhaft archivierten Fotos.
* Optional Push im separaten Testprojekt. Für den Worker zusätzlich `pip install 'google-auth[requests]'`, FCM_PROJECT und Google Application Default Credentials nur auf dem Server. Android-Projekt für de.gymos registrieren. Die öffentlichen String-Ressourcen google_app_id, google_api_key, project_id und gcm_defaultSenderId in app/src/debug/res/values/crew_firebase.xml lokal hinterlegen, Schlüssel auf die App beschränken. Mit zusätzlichem `-PcrewPush=true` bauen. Registrieren erst nach Zustimmung. Tokenwechsel erfordert erneute Registrierung. Worker versucht die neutrale Zustellung einmal, ohne Bild, Nachrichtentext oder Nutzer-ID. Inbox bleibt manuell erreichbar. Keine Zustellgarantie.
* Standardgrenzen 10 Konten, höchstens 10 Gruppenmitglieder, 45 authentifizierte Aufrufe je Minute, 25 Beiträge und 2 Fotos täglich je Absender, 15 MB gespeicherte Bilder, 400 MB gezählte Medienantworten je UTC-Monat. Zähler decken TLS, Fehler, Text, Hosting und Backups nicht vollständig ab. Betreiber muss diese zusätzlich messen, bei 70/85/95 Prozent prüfen, drosseln und stoppen. Keine automatischen Anbieterwarnungen eingerichtet. Kein verifizierter Tarif oder zugesicherter Nullpreis. Keine Zahlungsmittel hinterlegen. Notstopp über CREW_ENABLED=0 und Neustart von API und Worker, ggf. Proxy schließen. Offline-Training bleibt verfügbar.
* Meldungen in report zugriffsbeschränkt prüfen, Vorfälle dokumentieren und betroffene Sitzungen widerrufen. Kein Moderationsportal. Export umfasst eigene Textdaten, kein vollständiges Medienarchiv. Löschungen und Sperren mit zwei weiteren Konten gegenprüfen. Vor produktivem Betrieb fehlen insbesondere Betreiber- und Löschkonzept, Rechtsprüfung, unabhängiger Zugriffstest, laufende Budgetüberwachung und Ende-zu-Ende-Abnahme.
