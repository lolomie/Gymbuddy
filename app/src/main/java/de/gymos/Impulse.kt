package de.gymos

import java.time.DayOfWeek

data class Impulse(val title: String, val brief: String, val detail: String)

fun Analysis.finishNote(session: WorkoutSession): String {
    val hit =
        data.decisions.firstOrNull {
            it.resultSession == session.id && it.outcome(this) == Outcome.FULL
        }
    if (hit != null)
        return "Etappenziel erreicht bei " +
            data.exercise(hit.exercise).name +
            ". Halte fest, wie viel Reserve du hattest. Das hilft dir beim nächsten Schritt."
    val record = records.firstOrNull { it.effort.session.id == session.id }
    if (record != null)
        return "Persönlicher Rekord bei " +
            data.exercise(record.effort.exercise).name +
            ". Lass diese Leistung für sich stehen. Beim nächsten Mal zählt, was du sauber wiederholen kannst."
    val date = session.start.date(zone)
    val goal = data.goalAt(date)
    if (
        goal != null &&
            history.count {
                it.start <= session.start && it.start.date(zone).monday() == date.monday()
            } == goal
    )
        return "Dein Wochenziel ist erreicht. Welches Zeitfenster hat dir das Training besonders leicht gemacht? Halte es für nächste Woche frei."
    val previous = history.firstOrNull { it.start < session.start }
    if (previous == null)
        return "Deine erste Einheit ist gespeichert. Jetzt hast du einen Ausgangspunkt für deinen nächsten Vergleich."
    if (previous.start.date(zone) <= date.minusDays(14))
        return "Du bist wieder eingestiegen. Nimm diese Einheit als Orientierung und gib dir Zeit, deinen Rhythmus zu finden."
    val effort = efforts.lastOrNull { it.session.id == session.id }
    return if (effort == null) "Deine Einheit ist gespeichert. Nimm dir Zeit für die Erholung."
    else
        "Denk an den letzten Satz bei " +
            data.exercise(effort.exercise).name +
            ". Welche Wiederholung hat sich besonders sauber angefühlt? Nimm dieses Gefühl ins nächste Training mit."
}

fun Analysis.impulse(): Impulse {
    val last = history.firstOrNull()
    val gap = last?.let { today.toEpochDay() - it.start.date(zone).toEpochDay() }
    val live = data.live
    if (live?.timer != null)
        return Impulse(
            "Zeit zum Durchatmen.",
            "Lass dir die Pause. Dein nächster Satz beginnt, wenn du bereit bist.",
            "Der Timer gibt dir Orientierung. Wenn du noch Luft brauchst, verlängere die Pause. Sobald du bereit bist, richte dich in Ruhe ein und beginne kontrolliert.",
        )
    if (live != null)
        return Impulse(
            if (gap != null && gap >= 14) "Willkommen zurück." else "Ein Satz nach dem anderen.",
            live.name + " · Wähle eine Last, die du heute kontrollieren kannst.",
            "Nimm dir vor dem ersten Arbeitssatz einen Moment für die Bewegung. Wo beginnt sie, wo endet sie? Gerade nach einer Pause darf sich die passende Last anders anfühlen. Deine früheren Zahlen sind eine Orientierung.",
        )
    if (gap == 0L)
        return Impulse(
            "Einheit geschafft.",
            finishNote(last),
            "Bevor du den Tag abschließt, notiere eine Sache, die du beim nächsten Mal wieder so machen möchtest. Vielleicht war es die Ruhe vor einem Satz oder die Einstellung der Bank. Solche Details machen Leistungen vergleichbar.",
        )
    if (week.toEpochDay() in data.options.restWeeks)
        return Impulse(
            "Erholung hat ihren Platz.",
            "Diese Woche ist als Erholungswoche geplant. Lass den nächsten Termin offen, bis du bereit bist.",
            "Ein Plan darf sich deinem Alltag anpassen. Nutze die Pause, um zu überlegen, welche Einheiten du langfristig gern beibehalten möchtest. Es gibt nichts nachzuholen.",
        )
    if (last == null)
        return Impulse(
            "Dein erster Schritt.",
            "Wähle für den Anfang eine vertraute Übung und speichere deinen ersten Satz.",
            "Wie soll sich Training in deinem Alltag anfühlen? Wähle einen Umfang, den du auch in einer vollen Woche unterbringen kannst. Heute reicht ein Anfang. Aus deinen gespeicherten Sätzen entsteht später dein eigener Maßstab.",
        )
    if (gap != null && gap >= 14)
        return Impulse(
            "Zurück in deinem Tempo.",
            "Seit deinem letzten Eintrag sind $gap Tage vergangen. Für den Einstieg reicht eine kurze Einheit.",
            "Dein nächstes Training darf kleiner sein als das letzte. Such dir eine vertraute Übung, beginne mit Reserve und entscheide dann, was heute passt. Auch eine weitere Pause kann die richtige Entscheidung sein.",
        )
    val tip = focusTip()
    val recent = tip?.evidence?.takeLast(3).orEmpty()
    if (
        tip != null &&
            recent.size == 3 &&
            recent.all {
                it.complete &&
                    it.goal == tip.last.goal &&
                    it.load == tip.last.load &&
                    it.reps == tip.last.reps
            } && recent.map { it.session.start.date(zone) }.distinct().size == recent.size
    )
        return Impulse(
            "Gleiche Leistung, neuer Blick.",
            data.exercise(tip.exercise).name +
                " · Drei vergleichbare Einheiten mit gleicher Last und gleichen Wiederholungen.",
            "Vielleicht ist dieselbe Leistung inzwischen leichter. Prüfe beim nächsten Mal die Reserve im letzten Satz und halte die Pause vergleichbar. Erst dann lohnt sich die Entscheidung, ob du eine Wiederholung ergänzt.",
        )
    if (
        next != null &&
            next.first > today &&
            today.dayOfWeek.value in 2..6 &&
            data.activeDays.none { it.weekday == today.dayOfWeek.value }
    )
        return Impulse(
            "Raum für Erholung.",
            "Heute steht kein Training im Plan. Dein nächster Termin ist am " +
                next.first.short() +
                ".",
            "Wenn du einen freien Tag geplant hast, darf er frei bleiben. Lass die letzte Einheit wirken. Stell dir vor dem nächsten Training eine einfache Frage. Welche Bewegung möchte ich heute mit voller Aufmerksamkeit ausführen?",
        )
    return when (today.dayOfWeek) {
        DayOfWeek.MONDAY ->
            Impulse(
                "Deine Woche beginnt.",
                "Plane zuerst den Termin, der am besten in deinen Alltag passt.",
                "Stell dir den vollsten Tag dieser Woche vor. Welche kurze Einheit wäre selbst dann machbar? Halte dir diesen Spielraum frei und verteile die anderen Termine so, dass Zeit zur Erholung bleibt.",
            )
        DayOfWeek.SUNDAY ->
            Impulse(
                "Deine Wochenbilanz.",
                "$count von " +
                    data.weeklyOn(today) +
                    " Einheiten gespeichert. Was möchtest du nächste Woche beibehalten?",
                "Schau in deinen Rückblick und suche einen Moment, den du wiederholen möchtest. Wenn ein Termin schwer unterzubringen war, verschiebe ihn. Eine Woche liefert Hinweise für deine Planung, kein Urteil über dich.",
            )
        else ->
            if (data.phase?.mode == LOSE)
                Impulse(
                    "Kraft im Blick.",
                    "Vergleiche deine Leistung am selben Gerät über mehrere Wochen.",
                    "Die Waage zeigt nur einen Ausschnitt. Halte auch fest, welche Last du kontrolliert bewegen kannst und wie viele Wiederholungen in Reserve bleiben. Betrachte den Verlauf in Ruhe, bevor du etwas änderst.",
                )
            else
                Impulse(
                    "Was bleibt über Wochen?",
                    "Wähle heute eine Übung, deren Entwicklung du verfolgen möchtest.",
                    "Bleib für einige Einheiten bei derselben Variante. Achte auf Bewegungsumfang, Pausen und Reserve. So erkennst du mit der Zeit, welche Veränderung wirklich etwas über deine Kraft aussagt.",
                )
    }
}
