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
private val baseCatalog =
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

private val english =
    listOf(
        "Bench press|Incline bench press|Decline bench press|Bench press|Incline bench press|Fly|Chest press|Pec deck|Crossover|Push ups|Chest dips|Chest dips",
        "Pull ups|Pull ups|Chin ups|Lat pulldown|Seated row|Bent over row|One arm row|T bar row|Pullover|Deadlift|Row|Back extension",
        "Shoulder press|Shoulder press|Shoulder press|Lateral raise|Lateral raise|Lateral raise|Front raise|Reverse pec deck|Face pull|Reverse fly|Upright row",
        "Biceps curl|Biceps curl|Hammer curl|Concentration curl|Preacher curl|Incline curl|Curl|Hammer curl|Biceps curl|Reverse curl",
        "Pushdown|Overhead extension|Close grip bench press|French press|Kickback|Triceps extension|Dips|Dips|Triceps press|Diamond push up",
        "Squat|Front squat|Goblet squat|Leg press|Leg extension|Hack squat|Lunge|Bulgarian split squat|Squat|Pistol squat|Step up",
        "Prone leg curl|Seated leg curl|Standing leg curl|Romanian deadlift|Romanian deadlift|Nordic curl|Good morning|Leg curl|Sliding leg curl|Single leg deadlift",
        "Hip thrust|Hip thrust|Glute bridge|Glute bridge|Glute kickback|Hip abduction|Pull through|Sumo deadlift|Frog pumps|Hip abduction",
        "Standing calf raise|Seated calf raise|Calf raise|Calf raise|Calf raise|Calf press|Single leg calf raise|Seated calf raise|Donkey calf raise|Single leg calf raise",
        "Crunch|Crunch|Abdominal crunch|Hanging leg raise|Knee raise|Reverse crunch|Sit up|Russian twist|Woodchopper|Bicycle crunch|V up|Lying leg raise",
    )
private val extraRows by lazy {
    requireNotNull(Exercise::class.java.getResourceAsStream("/strength.tsv"))
        .bufferedReader()
        .useLines { seq -> seq.map { it.split('\t') }.associateBy { "strength-" + it[0] } }
}
val catalog by lazy {
    baseCatalog +
        extraRows.map { (id, r) ->
            Exercise(r[3], muscles[r[1].toInt()], gearTypes[r[2].toInt()], id = id)
        }
}
private val names by lazy {
    english
        .flatMapIndexed { i, s -> s.split('|').mapIndexed { j, name -> "base-$i-$j" to name } }
        .toMap()
}

fun aliases(id: String): List<String> {
    val name = names[id] ?: extraRows[id]?.get(4) ?: return emptyList()
    return if (name == "Shrugs") listOf(name, "Shrug") else listOf(name)
}

fun Exercise.secondary() =
    extraRows[id]?.get(5)
        ?: if (id in names)
            listOf(
                "Trizeps, Schultern",
                "Bizeps",
                "Oberer Rücken",
                "Unterarme",
                "Schultern",
                "Gesäß",
                "Gesäß",
                "Beinbeuger",
                "Fußmuskulatur",
                "Hüftbeuger",
            )[muscles.indexOf(muscle)]
        else null
