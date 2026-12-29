package de.gymos

// Zehn kurze Impulse und zwei längere Perspektiven je Anlass.
// Die Reihenfolge ist stabil, damit alle Ansichten am selben Tag übereinstimmen.
enum class Moment {
    FIRST,
    START,
    REST,
    PAUSE,
    BACK,
    END,
    RECORD,
    GOAL,
    SAME,
    MONDAY,
    SUNDAY,
    LONG,
}

val voices by lazy {
    """Wähle die Bewegung, die du nächste Woche wiedersehen möchtest.
Erst das Gerät einrichten, dann die Last wählen.
Ein vertrauter Satz gibt dir einen Anfang.
Lass beim ersten Versuch bewusst etwas Spielraum.
Wie viel Zeit passt auch an einem vollen Tag?
Eine kurze Notiz zur Sitzhöhe spart dir beim nächsten Mal die Suche.
Dein erster Eintrag darf klein sein.
Starte frei, wenn dir ein Plan heute im Weg steht.
Welche Übung traust du dir heute in Ruhe zu?
Gib deinem Training einen festen Platz im Kalender.
Stell dir den Augenblick vor, in dem du zum zweiten Mal vor demselben Gerät stehst. Du weißt schon, wo der Sitz war und wie sich der Griff angefühlt hat. Genau dafür sammelst du heute deinen ersten Eintrag. Mach es deinem zukünftigen Ich leicht.
Was möchtest du in einem Monat über dein Training wissen? Vielleicht reicht schon die Antwort auf eine Frage. Wie oft gelingt es mir, mir Zeit zu nehmen? Such dir einen Termin, an dem du diese Frage zum ersten Mal beantworten kannst.

Wähle für den ersten Satz ein klares Tempo.
Einmal einrichten. Einmal durchatmen. Dann entscheide über die Last.
Welche Bewegung verdient heute deine volle Aufmerksamkeit?
Fang mit deiner wichtigsten Übung an, wenn die Zeit knapp ist.
Prüfe vor der ersten Wiederholung, ob der Griff passt.
Leg den Bewegungsweg fest, den du wiederholen möchtest.
Ein ruhiger Start lässt Platz für Korrekturen.
Nimm den letzten Eintrag als Orientierung.
Schau beim Aufwärmen, wie sich die Bewegung heute anfühlt.
Du darfst deinen Plan unterwegs vereinfachen.
Die nächste Stunde beginnt mit einer kleinen Entscheidung. Wo setzt du heute deinen Schwerpunkt? Wähle eine Übung und gib ihr die Zeit, die du für gute Wiederholungen brauchst. Was danach noch passt, entscheidest du danach.
Deine letzte Einheit hat dir etwas hinterlassen, das wertvoller ist als eine Vorgabe. Du hast einen Anhaltspunkt. Stell das Gerät ein, prüfe die Bewegung mit leichter Last und entscheide selbst, ob der alte Wert heute zu dir passt.

Ein freier Tag darf frei bleiben.
Lass zwischen zwei Einheiten Platz für deinen Alltag.
Erholung gehört in deinen Wochenplan.
Die nächste Einheit kann warten.
Heute musst du keine Wiederholung nachholen.
Ein Ruhetag verlangt keinen Leistungsnachweis.
Schaff dir Raum für etwas außerhalb des Studios.
Auch der Abstand zwischen zwei Terminen ist eine Entscheidung.
Dein Plan lässt heute Zeit zum Abschalten.
Schließ das Training für heute gedanklich ab.
Wenn ein Termin frei bleibt, entsteht Platz. Für Freunde, für Ruhe, für einen Abend ohne Uhr. Eine Woche, in der all das vorkommt, kannst du vielleicht viel öfter wiederholen. Genau darin liegt der Wert einer gut gesetzten Pause.
Du kannst ein sportliches Ziel ernst nehmen und das Studio heute aus deinem Kopf lassen. Was du über Monate aufbauen willst, braucht einen Rhythmus, mit dem du leben kannst. Auch an Tagen, an denen die Tasche zu Hause bleibt.

Atme in Ruhe aus. Die Pause gehört dir.
Verlängere die Pause, wenn du mehr Zeit brauchst.
Löse den Griff und nimm die Spannung raus.
Wann bist du für die nächste Bewegung bereit?
Nutze die Pause für einen Blick auf die Sitzposition.
Wie viele Wiederholungen wären noch möglich gewesen?
Lass die Uhr laufen und deinen Atem zur Ruhe kommen.
Ein Schluck Wasser passt zwischen zwei Sätze.
Die nächste Last darf leichter ausfallen.
Du kannst die Übung auch hier beenden.
Der letzte Satz ist vorbei. Bevor du an den nächsten denkst, gib dir einen Moment. Was war an der letzten Wiederholung anders als an der ersten? Nimm genau eine Beobachtung mit, wenn du dich wieder ans Gerät setzt.
Der Countdown hilft dir, die Zeit im Blick zu behalten. Ob du bereit bist, entscheidest du selbst. Bleib sitzen, wenn du länger brauchst, oder beende die Übung. Du musst einer Uhr nichts beweisen.

Ein Wiedereinstieg beginnt mit der Last von heute.
Lass Platz zwischen deinem alten Bestwert und dem ersten Versuch.
Eine vertraute Übung kann dir den Weg zurück erleichtern.
Du bestimmst, wie groß der erste Schritt zurück wird.
Beginne mit einem kürzeren Zeitfenster.
Gib dir eine Einheit zum Orientieren.
Setz dir für heute ein Ziel, das du anpassen kannst.
Alte Zahlen dürfen im Verlauf bleiben.
Welche Bewegung hast du vermisst?
Der nächste Termin muss keine Lücke ausgleichen.
Du kommst mit Erfahrung zurück. Du kennst vielleicht schon die Übung, den Weg ins Studio und das Gefühl eines sauberen Satzes. Die passende Last darfst du neu entdecken. Nimm dir dafür so viele Versuche, wie du brauchst.
Eine Unterbrechung hat viele mögliche Gründe. Keinen davon musst du hier erklären. Wenn du wieder einsteigen willst, plane eine kurze Einheit mit Luft nach oben. Am Ende darf die wichtigste Erkenntnis sein, wann du wiederkommen möchtest.

Was möchtest du beim nächsten Mal genauso machen?
Halte eine gelungene Einstellung fest.
Deine Einheit ist gespeichert. Lass sie jetzt wirken.
Schau auf die letzte kontrollierte Wiederholung.
Welche Pause hat dir gutgetan?
Markiere die Übung, die du wiederholen möchtest.
Wie gut hat die Dauer heute in deinen Tag gepasst?
Ein konkreter Satz in den Notizen reicht.
Leg deinen nächsten Termin fest, wenn du schon weißt, wann es passt.
Lass den letzten Satz für heute stehen.
Stell dir vor, du könntest deinem nächsten Training eine einzige Nachricht schicken. Vielleicht wäre es die Einstellung der Bank. Vielleicht der Hinweis, nach dem zweiten Satz mehr Zeit zu lassen. Schreib es auf, solange du dich erinnerst.
Du hast heute eine Einheit zu Ende gebracht. Bevor du die Zahlen vergleichst, denk an den Ablauf. Wo warst du ganz bei der Sache? Was hat dir dabei geholfen? Diese Bedingungen kannst du beim nächsten Mal bewusst wieder schaffen.

Ein neuer Bestwert. Merk dir die Bedingungen.
Gib dem Rekord einen Moment, bevor du das nächste Ziel setzt.
Wie viel Reserve war bei dieser Leistung noch da?
Heute ist ein neuer Eintrag in deiner persönlichen Bestenliste entstanden.
Ein Bestwert darf auch einmal allein stehen.
Schau nach, welche Kennzahl sich verändert hat.
Nimm die gelungene Bewegung mit in die nächste Einheit.
Die nächste Herausforderung kann Wiederholbarkeit heißen.
Dein eigener Verlauf gibt diesem Rekord Bedeutung.
Halte fest, an welchem Gerät dir dieser Wert gelungen ist.
Erinnere dich an die Sekunde vor dem Satz. Wie hast du dich eingerichtet, wie lang war die Pause, wie sicher der Griff? Der Rekord ist gespeichert. Das Wissen darüber, wie du ihn erreicht hast, kannst nur du ergänzen.
Du hast eine frühere Marke übertroffen. Freu dich darüber. Beim nächsten Training darf die gleiche Aufgabe wieder anspruchsvoll sein. Lass aus diesem einen guten Moment eine Erfahrung werden, auf die du zurückgreifen kannst.

Deine Etappe steht. Was soll davon bleiben?
Ein erreichtes Ziel gibt dir die Freiheit, neu zu wählen.
Welche Entscheidung hat dir auf dem Weg am meisten geholfen?
Du kannst diesen Stand erst einmal festigen.
Nimm dir Zeit für die Bilanz.
Dein nächstes Ziel darf einfacher zu planen sein.
Schau zurück auf deinen Ausgangspunkt.
Welchen Teil des Weges würdest du wiederholen?
Bevor du die Messlatte verschiebst, würdige diesen Moment.
Wähle eine neue Etappe erst, wenn sie dir etwas bedeutet.
Eine Zahl, die du einmal als Ziel eingetragen hast, ist jetzt Teil deines Verlaufs. Schau einen Augenblick auf den Weg dazwischen. Welche kleine Entscheidung hat sich oft genug wiederholen lassen? Genau dort findest du einen Ansatz für deine nächste Etappe.
Jetzt kannst du wählen. Möchtest du diese Leistung festigen, einer anderen Übung mehr Raum geben oder den Rhythmus beibehalten? Ein Ziel, das du selbst gewählt hast, darfst du nach dem Erreichen auch in Ruhe verabschieden.

Gleiche Zahlen lassen Raum für bessere Beobachtungen.
Vergleiche beim nächsten Mal deine Reserve.
War der Bewegungsweg in allen Sätzen ähnlich?
Halte die Pause für einen Vergleich möglichst konstant.
Verändere nur eine Sache auf einmal.
Prüfe, ob dein Gewichtsschritt zum Gerät passt.
Wie gleichmäßig war das Tempo im letzten Satz?
Ein gleichbleibender Wert kann ein sinnvolles Ziel sein.
Schau auf die Verteilung der Wiederholungen über die Sätze.
Gib einer kleinen Anpassung Zeit.
Die Einträge sehen gleich aus. Was sie dir noch nicht sagen, ist, wie viel Spielraum du am Ende hattest. Halte beim nächsten Versuch die Reserve fest. Damit gibst du der gleichen Zahl eine zusätzliche Bedeutung.
Bevor du deinen ganzen Plan umstellst, wähle eine Frage. Waren die Pausen gleich lang? War es dieselbe Bank? Nimm eine Bedingung, die du kontrollieren kannst, und halte sie konstant. So wird die nächste Entscheidung leichter.

Reserviere den Termin mit der besten Chance auf Ruhe.
Lass einen Ausweichtermin offen.
Wie sieht die kleinste machbare Woche aus?
Beginne die Woche mit einem realistischen Zeitbudget.
Plane auch die Wege zum Studio ein.
Wähle eine Übung als roten Faden für diese Woche.
Halte zwischen deinen Terminen Raum für Erholung frei.
Welche Einheit hat diese Woche Vorrang?
Prüfe den Kalender, bevor du den Umfang erhöhst.
Eine volle Woche darf einen kurzen Plan haben.
Geh im Kopf einmal durch deine Woche. Wo wird es eng, wo hast du Zeit? Setz die wichtigste Einheit in ein Fenster, das du gut schützen kannst. Lass den Rest beweglich. Ein guter Wochenplan verträgt einen überraschenden Dienstag.
Vielleicht hast du heute viele Ideen für die nächsten sieben Tage. Such eine davon aus, die dir auch am Ende einer langen Woche noch wichtig wäre. Gib ihr einen festen Platz. Alles Weitere darf sich darum herum entwickeln.

Welcher Termin war am leichtesten einzuhalten?
Nimm eine gute Entscheidung mit in die nächste Woche.
Schau auf die Woche als Ganzes.
Welche Übung möchtest du öfter im Plan sehen?
Was darf nächste Woche weniger Zeit kosten?
Prüfe, ob die geplanten Pausen zu deinem Alltag passen.
Welche Einheit hat dich überrascht?
Ein ausgefallener Termin wird keine Trainingsschuld.
Zieh Bilanz, bevor du neue Vorgaben machst.
Was war diese Woche gut genug, um es zu behalten?
Lies deinen Rückblick wie eine Nachricht an die kommende Woche. Ein Termin hat vielleicht mehr Zeit gebraucht als gedacht. Eine kurze Einheit hat womöglich genau gepasst. Nimm die Beobachtung, mit der du deinen nächsten Plan einfacher machen kannst.
Eine Woche ist ein kurzer Ausschnitt. Du kannst daraus etwas lernen, ohne ein endgültiges Urteil zu fällen. Was möchtest du wiederholen? Was willst du loslassen? Beantworte beide Fragen, bevor du den Kalender wieder füllst.

Wähle eine Leistung, die du in vier Wochen vergleichen willst.
Gib deiner Vision eine konkrete nächste Handlung.
Welche Bewegung möchtest du besser beherrschen?
Ein Verlauf braucht vergleichbare Bedingungen.
Wechsle die Perspektive zwischen einem Satz und einem Monat.
Kraft zeigt sich auch darin, eine Leistung zu halten.
Was soll dir das Training im Alltag ermöglichen?
Ein Gewichtstrend erzählt nur einen Teil deiner Geschichte.
Setze dir einen Termin, um dein Ziel neu zu prüfen.
Bleib neugierig auf die Entwicklung deiner Technik.
Stell dir einen gewöhnlichen Tag in ein paar Monaten vor. Was möchtest du dann leichter tun können? Übersetze dieses Bild in eine Bewegung, die du heute üben kannst. Damit bekommt der nächste Satz einen persönlichen Grund.
Große Ziele wirken weit weg, wenn man nur den Abstand betrachtet. Geh gedanklich einen Schritt zurück. Welche Handlung kannst du in den nächsten sieben Tagen selbst bestimmen? Fang dort an und prüfe in ein paar Wochen, ob die Richtung noch stimmt."""
        .split("\n\n")
        .map { it.lines() }
}

fun Analysis.plannedTip(): Tip? {
    val day = next?.takeIf { it.first == today }?.second ?: return null
    if (data.live != null || week.toEpochDay() in data.options.restWeeks) return null
    return data
        .targetsOf(day.id)
        .sortedByDescending { it.exercise == data.phase?.focus }
        .firstNotNullOfOrNull { target ->
            val (id, goal) = data.equipment(target.exercise, target.goal)
            val tip = tipFor(id, day.id)
            tip.takeIf {
                it.kg != null &&
                    it.last.goal == goal &&
                    data.decisions.none { d -> d.key == it.key && d.rejected }
            }
        }
}

val personas = listOf("Beast", "Strategist", "Mentor", "Mix")
val Options.persona
    get() =
        when (style) {
            "Ruhig" -> "Mentor"
            "Sachlich" -> "Strategist"
            in personas -> style
            else -> "Beast"
        }

data class Reading(
    val category: Int,
    val key: String,
    val token: String,
    val headline: String,
    val short: String,
    val long: String,
)

fun Analysis.category(result: WorkoutSession? = null): Int {
    val live = data.live
    val last = result ?: history.firstOrNull()?.takeIf { it.start.date(zone) == today }
    val o = data.options
    if (result == null && live != null)
        return when {
            o.checkins[live.id] == "Wenig Energie" -> 13
            live.timer != null -> 3
            else -> 2
        }
    if (last != null) {
        val date = last.start.date(zone)
        return when {
            o.checkins[last.id] == "Wenig Energie" -> 13
            data.decisions.any {
                it.resultSession == last.id && it.outcome(this) == Outcome.FULL
            } -> 7
            records.any { it.effort.session == last } -> 6
            history.count {
                it.start <= last.start && it.start.date(zone).monday() == date.monday()
            } == data.goalAt(date) -> 14
            else -> 5
        }
    }
    val tip = plannedTip()
    return when {
        week.toEpochDay() in o.restWeeks || next?.first?.isAfter(today) == true -> 12
        history.isEmpty() -> 0
        history.first().start.date(zone) <= today.minusDays(14) -> 4
        tip?.reason == Advice.ONE &&
            tip.last.reps.sumOf { (tip.last.goal.high - it).coerceAtLeast(0) } == 1 -> 16
        data.planUndo.isNotEmpty() -> 15
        data.profile?.budget?.let { budget ->
            budget > 0 &&
                data.reductions().isNotEmpty() &&
                data.activeDays.sumOf { day ->
                    data.targetsOf(day.id).sumOf { it.goal.minutes() }
                } > budget
        } == true -> 15
        impulse().title.startsWith("Gleiche") -> 8
        next?.first == today -> 1
        today.dayOfWeek.value == 1 -> 9
        today.dayOfWeek.value == 7 -> 10
        else -> 11
    }
}

fun Analysis.reading(result: WorkoutSession? = null, category: Int = category(result)): Reading {
    val o = data.options
    val stamp =
        result?.id
            ?: data.live?.id
            ?: history.firstOrNull()?.takeIf { it.start.date(zone) == today }?.id
            ?: today.toString()
    val key = "$category-${o.persona}-${o.intensity}"
    val past = if (o.memory) o.seen[key].orEmpty() else emptyList()
    val page = edition[category]
    val seed = (stamp + key).hashCode().ushr(1)
    val style = if (o.persona == "Mix") seed % 3 else personas.indexOf(o.persona)
    val legacy =
        listOf(0, 1, -1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 2)
            .getOrNull(category)
            ?.takeIf { it >= 0 }
            ?.let { voices[it] }
    val pool =
        page.drop(1 + style * 5).take(4) +
            if (legacy != null && style != 0) legacy.take(10).drop((style - 1) * 5).take(5)
            else emptyList()
    val longPool =
        listOf(page[5 + style * 5]) +
            if (style != 0 && legacy != null) listOf(legacy[9 + style]) else emptyList()
    // Pool offsets are only stable within one style. Persist the actual style + short/long
    // entry so Mix cannot mistake a Beast quote for a Strategist quote. Legacy integer
    // offsets remain readable for fixed profiles, preserving previous preferences.
    fun tokenAt(short: Int, long: Int) = "${style}.${long}.${short}"
    fun parse(value: String): Pair<Int, Int>? {
        val fields = value.substringAfterLast(':').split('.')
        if (fields.size == 3 && fields[0].toIntOrNull() == style) {
            val short = fields[2].toIntOrNull()
            val long = fields[1].toIntOrNull()
            if (short != null && long != null && short in pool.indices && long in longPool.indices)
                return short to long
        }
        if (fields.size == 1 && o.persona != "Mix") {
            val short = fields[0].toIntOrNull()
            if (short != null && short in pool.indices) return short to -1
        }
        return null
    }
    val same = past.lastOrNull { it.startsWith("$stamp:") }?.let(::parse)
    val used = past.takeLast(3).mapNotNull { parse(it)?.first }.toSet()
    val choices = pool.indices.filterNot { it in used }.ifEmpty { pool.indices.toList() }
    val choice = same?.first ?: choices.maxBy { index ->
        val rating = if (o.memory) {
            // New preference key is entry identity, not current long-reading choice.
            o.taste["$key-$style.$index"] ?: o.taste["$key-$index"]?.takeIf { o.persona != "Mix" } ?: 0
        } else 0
        rating * 20 + (seed % pool.size + index) % pool.size
    }
    val previousLong = past.asReversed().firstNotNullOfOrNull { parse(it)?.second?.takeIf { id -> id >= 0 } }
    val longChoices = longPool.indices.filterNot { it == previousLong }.ifEmpty { longPool.indices.toList() }
    val longChoice = same?.second?.takeIf { it >= 0 } ?: longChoices[(seed / 3) % longChoices.size]
    val title =
        when (o.intensity) {
            "Intensiv" -> page.first().uppercase()
            "Mild" -> "Dein Impuls"
            else -> page.first()
        }
    return Reading(category, key, "$stamp:${tokenAt(choice, longChoice)}", title, pool[choice], longPool[longChoice])
}

// Feedback remains about the short entry regardless of which long reading accompanied it.
fun Reading.preferenceKey(): String {
    val fields = token.substringAfterLast(':').split('.')
    return if (fields.size == 3) "$key-${fields[0]}.${fields[2]}" else "$key-${fields.last()}"
}

fun Analysis.voice(r: Reading = reading()): Impulse {
    val tip = if (r.category in listOf(1, 8, 16)) plannedTip() else null
    if (tip != null) {
        val saved = pending(next!!.second.id, tip.exercise, tip.last.goal)
        return Impulse(
            if (saved != null) "Deine Vormerkung" else r.headline,
            data.exercise(tip.exercise).name +
                " · " +
                (saved?.load ?: requireNotNull(tip.kg)).fmt() +
                " kg × " +
                (saved?.rows() ?: tip.reps).joinToString(" / "),
            r.short + "\n\n" + r.long,
        )
    }
    return Impulse(
        r.headline,
        if (r.category == 13) "Du kannst heute kürzen oder pausieren." else r.short,
        r.long,
    )
}
