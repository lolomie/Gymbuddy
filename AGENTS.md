# GYM.OS

- Verwende den bestehenden Checkout und den Gradle Wrapper mit JDK 17. Android SDK 36, minSdk 26. Keine Schlüssel oder lokalen SDK-Pfade einchecken.
- Halte den Standardbuild vollständig offline. Keine INTERNET-Berechtigung, externen Dienste, Werbe- oder Tracking-SDKs. Android-Berechtigungen nur bei einer bewussten Aktion anfragen.
- Der optionale Online-Coach verwendet einen separat konfigurierten Debug-Build und ein ausdrückliches Opt-in. Nur die nichtgeheime URL in local.properties; persönliches Geräte-Credential ausschließlich zur Laufzeit im Android Keystore verschlüsselt, kein Token im Build. Fachliche und gesundheitliche Grenzen bleiben lokal.
- CREW nur für separat konfigurierte Debug-Builds. Keine Zugangsdaten einchecken. Vor Freigabe Zugriffstests und Geräteabnahme gemäß docs/crew-backend.md.
- Deutsche Oberfläche, Material 3, vier Hauptbereiche. Primäre Bedienung einhändig mit ausreichend großen Touch-Flächen. Helles und dunkles Design prüfen.
- Datenflüsse über Room, Store und GymViewModel. Transaktionen für zusammengehörige Schreibzugriffe. Vorschläge bleiben unbestätigt. Stabile Übungs-IDs auch bei Katalogerweiterungen beibehalten.
- Für Schemaänderungen die Version erhöhen, explizite Migration und Erhaltungstest ergänzen und exportierte Schemata versionieren. Backup-Kompatibilität beurteilen. Keine destruktiven Fallbacks.
- Kennzahlen und Empfehlungen deterministisch in Analysis.kt, Goals.kt, Mentor.kt und Forecast.kt halten. Kalenderdaten und Zeitzone explizit übergeben. Prognosegrenzen mit synthetischen Tests absichern. Benachrichtigungen idempotent behandeln. Relevante Fachregeln im README dokumentieren.
- Vor Übergabe ./gradlew testDebugUnitTest lintDebug assembleDebug ausführen. Für Änderungen an UI oder Datenbank zusätzlich ./gradlew connectedDebugAndroidTest auf einem Testgerät ausführen. Tatsächlich ausgeführte Prüfungen und offene Geräteprüfungen nennen.

- Nach abgeschlossenen und geprüften Projektänderungen diese im Repository committen und nach GitHub pushen. Vorher sensible Dateien und den Git-Status prüfen. Bei Konflikten oder fehlendem Zugriff den Nutzer informieren und keine Änderungen überschreiben.
