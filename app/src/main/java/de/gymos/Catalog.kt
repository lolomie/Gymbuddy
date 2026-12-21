package de.gymos

val gearTypes =
    listOf("Langhantel", "Kurzhanteln", "Maschine", "Kabelzug", "Körpergewicht", "Unterstützt")
val muscles =
    listOf(
        "Brust",
        "Rücken",
        "Schultern",
        "Bizeps",
        "Trizeps",
        "Quadrizeps",
        "Beinbeuger",
        "Gesäß",
        "Waden",
        "Bauch",
    )

// Pro Zeile eine Muskelgruppe. Die erste Ziffer verweist auf das Gerät.
private val rows =
    listOf(
        "0Bankdrücken|0Schrägbankdrücken|0Negativbankdrücken|1Bankdrücken|1Schrägbankdrücken|1Fliegende|2Brustpresse|2Butterfly|3Überkreuzziehen|4Liegestütze|4Brust-Dips|5Brust-Dips",
        "4Klimmzüge|5Klimmzüge|4Chin-ups|2Latzug|3Rudern sitzend|0Rudern vorgebeugt|1Rudern einarmig|2T-Bar-Rudern|3Überzüge|0Kreuzheben|2Rudern|4Rückenstrecken",
        "0Schulterdrücken|1Schulterdrücken|2Schulterpresse|1Seitheben|3Seitheben|2Seitheben|1Frontheben|2Reverse Butterfly|3Face Pulls|1Reverse Flys|0Aufrechtes Rudern",
        "0Bizepscurls|1Bizepscurls|1Hammercurls|1Konzentrationscurls|0Scottcurls|1Schrägbankcurls|3Curls|3Hammercurls|2Bizepscurls|0Reverse Curls",
        "3Trizepsdrücken|3Strecken über Kopf|0Enges Bankdrücken|0French Press|1Kickbacks|1Trizepsstrecken|4Dips|5Dips|2Trizepspresse|4Diamant-Liegestütze",
        "0Kniebeugen|0Frontkniebeugen|1Goblet Squats|2Beinpresse|2Beinstrecker|2Hackenschmidt|1Ausfallschritte|1Bulgarian Split Squats|4Kniebeugen|4Pistol Squats|1Step-ups",
        "2Beinbeuger liegend|2Beinbeuger sitzend|2Beinbeuger stehend|0Rumänisches Kreuzheben|1Rumänisches Kreuzheben|4Nordic Curls|0Good Mornings|3Beincurls|4Sliding Leg Curls|1Kreuzheben einbeinig",
        "0Hip Thrust|2Hip Thrust|4Glute Bridge|0Glute Bridge|3Glute Kickbacks|2Abduktion|3Pull-through|0Sumo-Kreuzheben|4Frog Pumps|3Abduktion",
        "2Wadenheben stehend|2Wadenheben sitzend|4Wadenheben|1Wadenheben|0Wadenheben|2Wadenpresse|4Wadenheben einbeinig|1Wadenheben sitzend|2Donkey Calf Raises|1Wadenheben einbeinig",
        "4Crunches|3Crunches|2Bauchpresse|4Beinheben hängend|4Knieheben|4Reverse Crunches|4Sit-ups|1Russian Twist|3Woodchopper|4Fahrrad-Crunches|4V-Ups|4Beinheben liegend",
    )
val catalog =
    rows.flatMapIndexed { i, row ->
        row.split("|").mapIndexed { j, item ->
            Exercise(
                item.drop(1),
                muscles[i],
                gearTypes[item.first().digitToInt()],
                id = "base-$i-$j",
            )
        }
    }
val Exercise.label
    get() = "$name · $gear"
val Exercise.loadHint
    get() =
        when (gear) {
            "Kurzhanteln" -> "Gesamtgewicht aller bewegten Hanteln"
            "Körpergewicht" -> "Körpergewicht plus Zusatzlast"
            "Unterstützt" -> "Körpergewicht minus Unterstützung"
            else -> "Gesamtlast in kg"
        }
val templates =
    mapOf(
        "Push/Pull/Legs" to
            listOf(
                "Push" to listOf("0-0", "2-1", "4-0"),
                "Pull" to listOf("1-3", "1-4", "3-1"),
                "Legs" to listOf("5-0", "6-0", "8-0"),
            ),
        "Upper/Lower" to
            listOf(
                "Oberkörper" to listOf("0-0", "1-4", "2-0", "3-1"),
                "Unterkörper" to listOf("5-3", "6-3", "7-0", "8-1"),
            ),
        "Ganzkörper" to listOf("Ganzkörper" to listOf("5-0", "0-0", "1-3", "2-1", "9-0")),
        "Individuell" to listOf("Training" to emptyList()),
    )
