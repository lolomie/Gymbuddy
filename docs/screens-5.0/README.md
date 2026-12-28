# Geräteabnahme 5.0

Kein vollständiger neuer Screenshot-Nachweis. Die alten 4.2-Aufnahmen sind keine Belege für Version 5.0. Nur auf einem leeren Testgerät mit synthetischer Historie ausführen. Debug- und Test-APK müssen denselben Buildstand haben.

```sh
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
for theme in dark light
do
  adb shell am instrument -w -e class de.gymos.BlueprintTest -e design "$theme" -e screens 31,04,chat,33,60,10,month,memory,40,27,34,55,64 de.gymos.test/androidx.test.runner.AndroidJUnitRunner
  for id in 31 04 chat 33 60 10 month memory 40 27 34 55 64
  do
    adb exec-out run-as de.gymos cat "files/v5-$id-$theme.png" > "$id-$theme.png"
  done
done
```

Offen sind der Vergleich aller 81 Altzustände, neue Coach-Dialoge und Planvorschau, Feed, Profil, Einladung, Kamera, Vorschau, Missionen, Widget, Inbox, Systemrechte, leere Daten, Fehler und Verbindungswechsel. Bei 320, 360, 390, 412 und 660 dp jeweils 100 und 200 Prozent Schrift, TalkBack, Tastatur, Querformat und Systemleisten prüfen. Insbesondere den vollständigen Bankdrücken-Satz, kontrastreiche Texte auf Lime, 48-dp-Ziele und die erreichbare Satzbestätigung kontrollieren. Aufnahmen nur ohne reale Nutzerinhalte, Schlüssel oder Einladungen archivieren.
