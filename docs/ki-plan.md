# Einen Trainingsplan für GYM.OS 4 erstellen

Lade dieses Dokument in deinen Chat und beschreibe deinen Wunschplan. Speichere die erzeugte JSON-Datei. Öffne in GYM.OS 4 **Training → Plan mit KI erstellen → JSON-Datei auswählen**. Prüfe Gerät und Übung, passe die Tage an und tippe auf **Plan hinzufügen**. Schalte **Im Wochenplan** ein, sobald du die Termine übernehmen möchtest. Bestehende Trainings und Messwerte sind für den Import nicht erforderlich.

## Auftrag an die KI

Erstelle aus meinen Angaben eine herunterladbare UTF-8-Datei mit dem Namen trainingsplan.json. Falls mein Plan fehlt, frage mich nach Zielen, Trainingstagen, Zeit, Ausrüstung, Erfahrung und Wunschübungen. Bewahre die Reihenfolge der Übungen. Verwende deutsche Übungsnamen und das konkrete Gerät aus der Liste im Schema. Lasse id weg, wenn dir keine bestätigte GYM.OS-ID vorliegt.

Der Wochentag läuft von Montag (1) bis Sonntag (7). Die optionale Startzeit minute wird in Minuten seit Mitternacht angegeben. Lasse unbekannte Zeiten weg. count zählt die vorgesehenen Sätze, low und high begrenzen die Wiederholungen mit low ≤ high, seconds ist die Pause, step ist der Gewichtsschritt in kg. Zahlen ohne Anführungszeichen, Dezimalpunkt im JSON. Keine Wiederholungen derselben Übung pro Tag, keine bestätigten Leistungen, Messwerte, Notizen oder Vollbackup-Daten. Prüfe die Datei vor der Ausgabe gegen das Schema und die zusätzlichen Regeln. Die Datei darf höchstens 192 KiB groß sein.

## JSON Schema

```json
{
  "type": "object",
  "additionalProperties": false,
  "properties": {
    "format": {
      "const": "gymos.training-plan"
    },
    "schemaVersion": {
      "const": 1
    },
    "name": {
      "type": "string",
      "minLength": 1,
      "maxLength": 100
    },
    "days": {
      "type": "array",
      "items": {
        "type": "object",
        "additionalProperties": false,
        "properties": {
          "name": {
            "type": "string",
            "minLength": 1,
            "maxLength": 100
          },
          "weekday": {
            "type": "integer",
            "minimum": 1,
            "maximum": 7
          },
          "minute": {
            "type": "integer",
            "minimum": 0,
            "maximum": 1439
          },
          "exercises": {
            "type": "array",
            "items": {
              "type": "object",
              "additionalProperties": false,
              "properties": {
                "id": {
                  "type": "string",
                  "minLength": 1,
                  "maxLength": 100
                },
                "name": {
                  "type": "string",
                  "minLength": 1,
                  "maxLength": 100
                },
                "gear": {
                  "enum": [
                    "Langhantel",
                    "Kurzhanteln",
                    "Maschine",
                    "Kabelzug",
                    "Körpergewicht",
                    "Unterstützt"
                  ]
                },
                "goal": {
                  "type": "object",
                  "additionalProperties": false,
                  "properties": {
                    "count": {
                      "type": "integer",
                      "minimum": 1,
                      "maximum": 30
                    },
                    "low": {
                      "type": "integer",
                      "minimum": 1,
                      "maximum": 200
                    },
                    "high": {
                      "type": "integer",
                      "minimum": 1,
                      "maximum": 200
                    },
                    "seconds": {
                      "type": "integer",
                      "minimum": 0,
                      "maximum": 1800
                    },
                    "step": {
                      "type": "number",
                      "minimum": 0.01,
                      "maximum": 100
                    }
                  },
                  "required": [
                    "count",
                    "low",
                    "high",
                    "seconds",
                    "step"
                  ]
                }
              },
              "required": [
                "goal"
              ],
              "anyOf": [
                {
                  "required": [
                    "id"
                  ]
                },
                {
                  "required": [
                    "name",
                    "gear"
                  ]
                }
              ]
            },
            "minItems": 1,
            "maxItems": 32
          }
        },
        "required": [
          "name",
          "weekday",
          "exercises"
        ]
      },
      "minItems": 1,
      "maxItems": 14
    }
  },
  "required": [
    "format",
    "schemaVersion",
    "name",
    "days"
  ],
  "$schema": "https://json-schema.org/draft/2020-12/schema"
}
```

## Formatbeispiel

```json
{
  "format": "gymos.training-plan",
  "schemaVersion": 1,
  "name": "Oberkörper",
  "days": [
    {
      "name": "Drücken",
      "weekday": 1,
      "minute": 1080,
      "exercises": [
        {
          "name": "Bankdrücken",
          "gear": "Langhantel",
          "goal": {
            "count": 3,
            "low": 8,
            "high": 12,
            "seconds": 90,
            "step": 2.5
          }
        }
      ]
    }
  ]
}
```
