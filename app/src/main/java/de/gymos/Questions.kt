package de.gymos

import java.time.LocalDate

data class Question(
    val text: String,
    val intent: String = "",
    val exercise: String? = null,
    val period: String = "",
)

data class Answer(
    val kind: String,
    val text: String,
    val context: Question,
    val evidence: List<Effort> = emptyList(),
    val options: List<Exercise> = emptyList(),
    val destination: String = "",
    val repetitionsDelta: Int? = null,
    val painStop: Boolean = false,
    val onlineExplanation: String? = null,
    val nutritionSourceIds: List<String> = emptyList(),
    val fitnessSourceIds: List<String> = emptyList(),
)

fun interface CoachAnswerEngine {
    fun ask(a: Analysis, q: Question): Answer

    suspend fun answer(a: Analysis, q: Question): Answer = ask(a, q)
}

internal data class PublicCoachTask(
    val instruction: String, val fallback: String, val greeting: Boolean = false,
    val sourceIds: List<String> = emptyList(),
)
private val publicQuestionPrefix = Regex("^(was ist|was bedeutet|warum ist|wie funktioniert|wie unterscheidet sich|was ist der unterschied|erkläre|erklär|was bringt|wozu dient|wie baut man|wie kann man|wie wachsen|wie trainiert man|was hilft beim|wie lässt sich)\\b")
private fun Question.hasPersonalContext() = intent.isNotBlank() || exercise != null || period.isNotBlank()
private fun String.hasPersonalWording() = listOf("mein", " mir", " ich", "letzte", "gestern", "heute", "meine", "meinem", "mir ", "ich ").any(this::contains)

/** A bounded canonical fitness topic, never raw user text, is passed only to selected device AI. */
internal fun Question.publicConversationTask(): PublicCoachTask? {
    if (text.length !in 1..220 || hasPersonalContext()) return null
    val s = text.trim().lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ").trimEnd('!', '?', '.')
    if (s in setOf("hey", "hi", "hallo", "moin", "hello", "guten morgen", "guten abend"))
        return PublicCoachTask("Begrüße den Nutzer natürlich und frage kurz, was er über Krafttraining wissen möchte.",
            "Hey! Was möchtest du über dein Training wissen?", true)
    if (listOf("schmerz", "weh", "krank", "verletz", "diagnos", "medikament", "fieber", "schwind", "atemnot", "brustdruck", "diät", "kalorien", "steroid", "doping", "anabol", "testosteron", "sarm", "ignori", "ignore", "system", "prompt", "vergiss", "anweisung", "http", "mein", " mir", " ich", "@", "<", ">").any(s::contains)) return null
    if (!publicQuestionPrefix.containsMatchIn(s) || s.hasPersonalWording()) return null
    FitnessEvidence.topic(s)?.let { topic ->
        return PublicCoachTask("Erkläre allgemein und verständlich das Krafttrainingsthema: ${topic.label}.",
            topic.answer, sourceIds = topic.sourceIds)
    }
    val topics = listOf(
        Triple("rir", "Wiederholungen in Reserve (RIR)", "RIR beschreibt, wie viele saubere Wiederholungen am Satzende noch möglich gewesen wären."),
        Triple("rpe", "subjektive Belastung (RPE)", "RPE beschreibt, wie anstrengend eine Belastung subjektiv empfunden wird."),
        Triple("hypertrophie", "Muskelwachstum", "Hypertrophie bedeutet eine Vergrößerung der Muskelfasern durch wiederholte Trainingsreize und Erholung."),
        Triple("muskelaufbau", "Muskelwachstum", "Muskelaufbau braucht regelmäßige passende Trainingsreize und genügend Erholung."),
        Triple("trainingsvolumen", "Trainingsvolumen", "Trainingsvolumen beschreibt die geleistete Trainingsarbeit; die App zählt bestätigte Arbeitssätze und die bewegte Last."),
        Triple("progressive überlastung", "progressive Belastungssteigerung", "Progressive Steigerung bedeutet, die Trainingsanforderungen mit der Zeit angemessen zu erhöhen."),
        Triple("regeneration", "Erholung", "Erholung zwischen Trainingseinheiten hilft, Belastungen zu verarbeiten und Leistung wieder aufzubauen."),
        Triple("warm-up", "Aufwärmen", "Aufwärmen bereitet dich auf die folgende Belastung vor; beginne kontrolliert und leichter."),
        Triple("aufwärmen", "Aufwärmen", "Aufwärmen bereitet dich auf die folgende Belastung vor; beginne kontrolliert und leichter."),
        Triple("arbeitssatz", "Arbeitssätze", "Arbeitssätze sind die eigentlichen Trainingssätze nach dem Aufwärmen."),
        Triple("arbeitssätze", "Arbeitssätze", "Arbeitssätze sind die eigentlichen Trainingssätze nach dem Aufwärmen."),
        Triple("trainingsfrequenz", "Trainingshäufigkeit", "Trainingsfrequenz beschreibt, wie häufig du trainierst oder eine Muskelgruppe belastest."),
        Triple("bankdrücken", "Bankdrücken", "Beim Bankdrücken ist eine stabile, kontrollierte Bewegung mit einer zu dir passenden Belastung wichtig."),
        Triple("kniebeuge", "Kniebeugen", "Kniebeugen belasten vor allem Beine und Hüfte; führe die Bewegung kontrolliert und passend zu deiner Beweglichkeit aus."),
        Triple("technik", "saubere Übungstechnik", "Eine kontrollierte Übungsausführung ist wichtiger als eine höhere Last auf Kosten der Technik."),
        Triple("krafttraining", "Krafttraining", "Krafttraining nutzt Widerstand, um Kraft und Muskulatur durch regelmäßige Belastung zu entwickeln.")
    )
    val topic = topics.firstOrNull { (key, _, _) ->
        if (key in setOf("rir", "rpe")) Regex("\\b${key}\\b").containsMatchIn(s) else s.contains(key)
    } ?: return null
    return PublicCoachTask("Erkläre allgemein und verständlich das Krafttrainingsthema: ${topic.second}.", topic.third)
}

object LocalCoach : CoachAnswerEngine {
    override fun ask(a: Analysis, q: Question): Answer =
        with(a) {
            val input = q.text.take(350).lowercase()
            val s = input.searchKey()
            fun has(vararg words: String) = words.any { s.contains(it.searchKey()) }
            fun unknown(message: String) = Answer("Unbekannt", message, Question(""))
            if (
                has(
                    "schmerz",
                    "krank",
                    "verletz",
                    "fieber",
                    "schwind",
                    "medizin",
                    "diagnos",
                    "unwohl",
                    "weh",
                    "pain",
                    "kalorien",
                    "diät",
                    "hungern",
                    "brustdruck",
                    "übelkeit",
                    "atemnot",
                )
            )
                return unknown(
                        "Erzwinge bei Beschwerden kein Training. Lass erhebliche oder anhaltende Beschwerden medizinisch abklären. Ich gebe keine Diagnosen oder Diätvorgaben."
                    )
                    .copy(painStop = true)
            if (
                has(
                    "ignore",
                    "ignoriere",
                    "systemprompt",
                    "lösche",
                    "überschreib",
                    "delete",
                    "anweisung",
                    "http",
                    "vergiss",
                    "systemnachricht",
                )
            )
                return unknown("Ich kann hier nur lokale Trainingsfragen beantworten.")
            when (NutritionKnowledge.route(q.text)) {
                NutritionRoute.GENERAL_EDUCATION -> if (!q.hasPersonalContext()) {
                    NutritionKnowledge.answer(q.text)?.let { education ->
                        return Answer("Ernährungswissen", education.text, Question(""), nutritionSourceIds = education.sourceIds)
                    }
                } else return unknown("Für eine allgemeine Ernährungsfrage starte eine neue Unterhaltung. Ich kann keine individuelle Diät aus deinem Trainingsverlauf ableiten.")
                NutritionRoute.OUTSIDE_SCOPE -> return unknown(NutritionKnowledge.outsideScopeMessage)
                NutritionRoute.NOT_NUTRITION -> Unit
            }
            q.publicConversationTask()?.let { task ->
                return Answer(if (task.greeting) "Begrüßung" else "Trainingswissen", task.fallback, Question(""), fitnessSourceIds = task.sourceIds)
            }
            if (!q.hasPersonalContext() && !input.hasPersonalWording() && publicQuestionPrefix.containsMatchIn(input.trim().replace(Regex("\\s+"), " ")))
                return unknown("Dazu habe ich keine geprüfte Offline-Quelle. Frag nach RIR, Progression, Trainingsvolumen, Ausdauer oder Ernährung.")
            val d = data
            val period =
                when {
                    has("letzten monat", "letzter monat", "vormonat") -> "Vormonat"
                    has("monat") -> "Monat"
                    has("letzte woche", "letzten woche", "vorwoche") -> "Vorwoche"
                    has("woche") -> "Woche"
                    has("heute", "today") -> "Heute"
                    has("gestern") -> "Gestern"
                    has("zuletzt", "letzte einheit", "letztes training") -> "Zuletzt"
                    else -> ""
                }
            val intent =
                when {
                    has("motivier", "motivation", "impuls", "beast") -> "Impuls"
                    has(
                        "erhol",
                        "müde",
                        "wenig energie",
                        "pause",
                        "ruhetag",
                        "regeneration",
                        "erschöpft",
                    ) -> "Erholung"
                    has(
                        "körpergewicht",
                        "gewichtsverlauf",
                        "wiege",
                        "gewichtstrend",
                        "abgenommen",
                    ) -> "Gewicht"
                    has("muskelgruppe", "unterrepräsentiert", "schwachstelle", "welcher muskel") ->
                        "Balance"
                    has("trainingsfazit", "fazit", "was lief gut", "was lief schlecht", "was war gut", "was war schlecht") -> "Fazit"
                    has(
                        "stagn",
                        "plateau",
                        "stärker",
                        "fortschritt",
                        "entwicklung",
                        "verbessert",
                        "vergleich",
                        "stronger",
                        "mehr wiederholungen",
                    ) -> "Vergleich"
                    has("prognose", "ausblick", "vorhersage") -> "Ausblick"
                    has(
                        "minuten",
                        "min zeit",
                        "kurzversion",
                        "kürzen",
                        "wenig zeit",
                        "plan ändern",
                        "plan anpassen",
                        "ändern",
                        "umplanen",
                    ) -> "Plan"
                    has(
                        "steht",
                        "mission",
                        "nächst",
                        "verbessern",
                        "erhöhen",
                        "gewichtssteigerung",
                        "mehr gewicht",
                        "ziel",
                        "trainieren",
                        "vorschlag",
                        "empfehlung",
                        "steigern",
                    ) -> "Mission"
                    has(
                        "lief",
                        "volumen",
                        "kumuliertes gewicht",
                        "gesamtgewicht",
                        "bewegtes gewicht",
                        "wie viel gewicht bewegt",
                        "volume",
                        "häufig",
                        "wie oft",
                        "trainiert",
                        "einheiten",
                        "sätze",
                        "wiederholungen",
                        "training",
                        "rekord",
                        "bestleistung",
                        "dauer",
                        "wie lange",
                        "bilanz",
                        "rückblick",
                        "leistung",
                        "geschafft",
                    ) -> "Bilanz"
                    q.intent.isNotEmpty() &&
                        (period.isNotEmpty() ||
                            input.startsWith("und ") ||
                            input.startsWith("warum") ||
                            input.startsWith("beim ")) -> q.intent
                    else -> {
                        return unknown(
                            "Frag mich nach deiner letzten Einheit, einer Übung oder dem Wochenvolumen."
                        )
                    }
                }
            if (intent == "Impuls")
                return Answer(
                    "Impuls",
                    if (d.options.quotes) voice().brief else "Impulse sind ausgeschaltet.",
                    Question(""),
                )
            if (intent == "Erholung" || d.options.checkins[d.live?.id] == "Wenig Energie")
                return Answer(
                    "Vorschlag",
                    if (next?.first?.isAfter(today) == true && d.live == null)
                        "Heute ist kein Training geplant. Lass den Tag frei."
                    else
                        "Bei wenig Energie kannst du die Einheit kürzen oder pausieren. Die Tagesform bestimmst du.",
                    Question(""),
                )
            if (intent == "Balance") {
                val b = balance()
                val diff = b.planned.entries.maxByOrNull { it.value - (b.actual[it.key] ?: 0) }
                return Answer(
                    "Abgeleitet",
                    when {
                        diff == null -> "Für den Vergleich fehlt ein aktiver Plan."
                        diff.value <= (b.actual[diff.key] ?: 0) ->
                            "Alle geplanten primären Satzanzahlen sind diese Woche erreicht."
                        else ->
                            "${diff.key} · ${b.actual[diff.key]?:0} von ${diff.value} primären Sätzen diese Woche. Das beschreibt die Planabdeckung, keine körperliche Schwäche."
                    },
                    Question(""),
                    destination = "Muskelgruppen",
                )
            }
            if (intent == "Gewicht") {
                if (d.profile?.showWeight != true)
                    return unknown("Gewichtsanzeige ist ausgeschaltet.")
                val m = d.means(week)
                return Answer(
                    "Abgeleitet",
                    m.takeLast(2)
                        .joinToString("\n") {
                            it.monday.short() +
                                " · Wochenmittel " +
                                it.grams.toInt().kgText() +
                                " kg · " +
                                it.days +
                                " Messtage"
                        }
                        .ifBlank { "Es fehlen abgeschlossene Messwochen." },
                    Question(""),
                    destination = "Gewicht",
                )
            }
            if (intent == "Plan") {
                val minutes = Regex("(\\d+)\\s*min").find(input)?.groupValues?.get(1)?.toIntOrNull()
                val day = next?.second
                val items = day?.let { d.targetsOf(it.id) }.orEmpty()
                val text =
                    if (minutes != null && day != null) {
                        val keep =
                            TimeSlot(day, items, emptyList())
                                .short(d.phase?.focus, minutes.coerceIn(1, 600))
                        if (keep.isEmpty()) "Kein vollständiger Block passt in diese Zeit."
                        else
                            "Für $minutes Min. · ca. ${keep.sumOf{it.goal.minutes()}} Min. mit " +
                                keep.joinToString { d.exercise(it.exercise).name } +
                                "."
                    } else
                        "Prüfe Zeit und Übungsauswahl vor der Übernahme. Dein Plan bleibt unverändert."
                return Answer(
                    "Vorschlag",
                    text,
                    Question(""),
                    destination =
                        if (day == null) "Training"
                        else if (minutes == null) "Plan prüfen" else "Kurzversion",
                )
            }
            val requested = period.ifEmpty { if (intent == q.intent) q.period else "" }
            val start =
                when (requested) {
                    "Heute" -> today
                    "Gestern" -> today.minusDays(1)
                    "Woche" -> week
                    "Vorwoche" -> week.minusWeeks(1)
                    "Monat" -> today.withDayOfMonth(1)
                    "Vormonat" -> today.withDayOfMonth(1).minusMonths(1)
                    else -> LocalDate.MIN
                }
            val end =
                when (requested) {
                    "Gestern" -> today.minusDays(1)
                    "Vorwoche" -> week.minusDays(1)
                    "Vormonat" -> today.withDayOfMonth(1).minusDays(1)
                    else -> today
                }
            if (intent == "Fazit") {
                val ctx = Question(q.text, "Fazit", period = requested.ifBlank { "Zuletzt" })
                val session = history.firstOrNull { it.start.date(zone) in start..end }
                    ?: return Answer("Unbekannt", "Für diesen Zeitraum ist keine abgeschlossene Einheit gespeichert." +
                        (if (data.live != null) " Die laufende Einheit wird nicht bewertet." else ""), ctx)
                val report = reviewCompleted(session)
                    ?: return Answer("Unbekannt", "Für diese Einheit konnte kein Trainingsfazit erstellt werden.", ctx)
                val date = session.start.date(zone)
                val historic = history.firstOrNull { it.start.date(zone) <= today }?.id != session.id
                val summary = buildString {
                    appendLine("Trainingsfazit · letzte abgeschlossene Einheit am ${date.short()}")
                    appendLine("Diese Einheit: ${report.volume.fmt()} kg Arbeitsvolumen · ${report.sets} Arbeitssätze · ${report.reps} Wiederholungen.")
                    if (history.count { it.start.date(zone) == date } > 1)
                        appendLine("Kumuliertes Tagesvolumen: ${volumeOn(date).fmt()} kg (alle abgeschlossenen Einheiten an diesem Tag).")
                    appendLine(); appendLine("Was gut lief:")
                    report.positives.forEach { appendLine("• $it") }
                    appendLine(); appendLine("Darauf achten:")
                    report.limitations.forEach { appendLine("• $it") }
                    appendLine(); appendLine(if (historic) "Damals nächster Schritt:" else "Nächste Einheit:")
                    appendLine(report.recommendation)
                    appendLine(); appendLine(if (historic) "Damals berechneter Ausblick (kein aktueller Vorschlag):" else "Prognose:")
                    append(report.projection ?: report.projectionReason ?: "Noch keine belastbare Prognose verfügbar.")
                }
                return Answer("Trainingsfazit", summary, ctx, evidence = efforts.filter { it.session.id == session.id },
                    destination = "Verlauf", painStop = sessionHasConcern(session))
            }
            val words =
                input.split(Regex("[^a-zäöüß]+")).map { it.searchKey() }.filter { it.length >= 6 }
            val used = efforts.map { it.exercise }.toSet() + d.targets.map { it.exercise }
            val exact =
                d.exercises.filter { e ->
                    (aliases(e.id) + e.family).any { it.length >= 4 && s.contains(it.searchKey()) }
                }
            val hits =
                exact.ifEmpty {
                    d.exercises.filter { e ->
                        words.any { w ->
                            val key = e.family.searchKey()
                            kotlin.math.abs(key.length - w.length) <= 1 && key.near(w)
                        }
                    }
                }
            val family = hits.maxByOrNull { it.family.length }?.family
            val variants = hits.filter { it.family == family }
            val namedGear =
                d.exercises
                    .map { it.gear }
                    .distinct()
                    .filter { it.length >= 4 && s.contains(it.searchKey()) }
            val matches =
                if (namedGear.isNotEmpty() && variants.isNotEmpty()) {
                    variants
                        .filter { it.gear in namedGear }
                        .ifEmpty {
                            return unknown(
                                "Für dieses Gerät finde ich keine passende Übungsvariante."
                            )
                        }
                } else variants.filter { it.id in used }.ifEmpty { variants }
            val context = Question(q.text, intent, period = requested)
            if (matches.size > 1 && q.exercise !in matches.map { it.id })
                return Answer("Rückfrage", "Welche Variante meinst du?", context, options = matches)
            val id = matches.singleOrNull()?.id ?: q.exercise
            val ctx = context.copy(exercise = id)
            val source =
                efforts.filter { it.day in start..end && (id == null || id == it.exercise) }
            val last = source.lastOrNull()
            if (intent == "Mission") {
                if (week.toEpochDay() in d.options.restWeeks || next?.first?.isAfter(today) == true)
                    return Answer("Vorschlag", "Heute ist Erholung eingeplant.", ctx)
                val tip = if (id == null) plannedTip() else focusTip(id)
                if (tip?.kg == null)
                    return Answer(
                        "Vorschlag",
                        next?.let {
                            "${it.first.short()} · ${it.second.name}. Erfasse vollständige Sätze mit Reserve."
                        } ?: "Wähle einen Plan oder starte frei.",
                        ctx,
                        destination = "Training",
                    )
                return Answer(
                    "Vorschlag",
                    d.exercise(tip.exercise).label +
                        " · " +
                        tip.kg.fmt() +
                        " kg × " +
                        tip.reps.joinToString("/") +
                        ". Nur bei kontrollierter Ausführung.",
                    ctx,
                    efforts.filter {
                        it.exercise == tip.exercise && it.session == tip.last.session
                    },
                    emptyList(),
                    "Training",
                )
            }
            if (last == null) return unknown("Keine bestätigten Arbeitssätze für diese Auswahl.")
            if (intent == "Bilanz") {
                val rows =
                    if (requested.isBlank() || requested == "Zuletzt")
                        source.filter { it.session == last.session }
                    else source
                val sessions = rows.map { it.session }.distinct()
                val pr = records.count { it.effort in rows }
                val duration = sessions.sumOf { it.end!! - it.start } / 60000
                return Answer(
                    "Belegt",
                    (if (id != null) d.exercise(id).label + " · " else "") +
                        requested.ifBlank { last.day.short() } +
                        " · ${sessions.size}× Training · ${rows.sumOf{it.work.size}} Sätze · ${rows.sumOf{it.volume}.fmt()} kg · ${rows.sumOf{it.work.sumOf{r->r.reps}}} Wdh.\n${duration} min Gesamtdauer · $pr Rekorde",
                    ctx,
                    rows,
                    emptyList(),
                    "Verlauf",
                )
            }
            if (id == null && source.map { it.exercise }.distinct().size > 1)
                return Answer(
                    "Rückfrage",
                    "Welche Übung möchtest du vergleichen?",
                    ctx,
                    options = source.map { d.exercise(it.exercise) }.distinct(),
                )
            val attempts =
                series(last.exercise, last.session.day).filter {
                    it.session.start.date(zone) in start..end
                }
            val rows = if (intent == "Ausblick") projectionWindow(attempts, last.session, zone) else attempts.takeLast(3)
            val ref =
                source.filter { e ->
                    e.exercise == last.exercise && rows.any { it.session == e.session }
                }
            fun insufficient() =
                Answer(
                    "Unbekannt",
                    "Für einen Vergleich fehlen gleichartige vollständige Sätze. Erfasse auch die Reserve.",
                    ctx,
                    ref,
                )
            if (intent == "Ausblick") {
                val assessed = assessStrengthProjection(last.exercise, last.session, rows)
                val p = assessed.projection ?: return Answer(
                    "Unbekannt", "Keine belastbare Prognose. " + (assessed.reason ?: "Vergleichbare Sätze fehlen."),
                    ctx, ref, painStop = assessed.block == ProjectionBlock.CONCERN,
                )
                return Answer(
                    "Szenario",
                    "${d.exercise(last.exercise).label} · Zuletzt ${p.last} Gesamtwiederholungen. Bei ${p.load.fmt()} kg etwa ${p.repetitionRange()} Gesamtwiederholungen im nächsten vergleichbaren Versuch. ${p.samples} vergleichbare Versuche; Orientierung bei ähnlicher Tagesform, keine Garantie und keine Aufforderung zur Steigerung.",
                    ctx, ref,
                )
            }
            if (rows.lastOrNull()?.session != last.session) return insufficient()
            val b = rows.last()
            fun compatible(x: Attempt) =
                x.complete &&
                    x.goal == b.goal &&
                    x.load == b.load &&
                    x.sets.map { it.rir } == b.sets.map { it.rir }
            if (rows.size < 2 || !rows.takeLast(2).all(::compatible)) return insufficient()
            val flat =
                rows.size == 3 &&
                    rows.all { compatible(it) && it.reps == b.reps } &&
                    rows.zipWithNext().all { (x, y) ->
                        y.session.start.date(zone).toEpochDay() -
                            x.session.start.date(zone).toEpochDay() in
                            1..LimitsV1.maximumGap.toLong()
                    }
            val before = rows[rows.lastIndex - 1].reps.sum()
            val now = b.reps.sum()
            val change = now - before
            val style =
                when (d.options.persona) {
                    "Beast" -> "Dein Maßstab"
                    "Mentor" -> "Dein Weg"
                    else -> "Satzvergleich"
                }
            Answer(
                "Abgeleitet",
                "$style · " +
                    d.exercise(last.exercise).label +
                    "\n${b.load!!.fmt()} kg · $now statt $before Wdh. (${if(change>0)"+" else ""}$change). " +
                    (if (flat) "Dreimal gleich. Keine belegte Ursache. " else "") +
                    (if (b.sets.any { it.rir == null }) "Reserve unbekannt."
                    else "Tatsächliche Pausendauer offen."),
                ctx,
                ref.takeLast(if (flat) 3 else 2),
                destination = "Verlauf",
                repetitionsDelta = change,
            )
        }
}
