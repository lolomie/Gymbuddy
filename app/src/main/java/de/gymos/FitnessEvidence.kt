package de.gymos

/** Editorial knowledge. Only fixed source IDs can be rendered or opened; no model-supplied links. */
internal data class CoachEvidenceSource(
    val id: String, val publisher: String, val title: String, val publication: String,
    val url: String, val doi: String?, val supports: String, val limits: String,
    val checkedDate: String = "2026-12-29",
)
internal data class FitnessEvidenceTopic(
    val key: String, val label: String, val aliases: List<String>, val answer: String, val sourceIds: List<String>,
)

internal object FitnessEvidence {
    private const val ACSM = "FIT-ACSM-2026"
    private const val RIR = "FIT-RIR-2024"
    private const val RPE = "FIT-RPE-REVIEW"
    private const val WHO = "FIT-WHO-2020"
    private const val WARM = "FIT-WARM-2010"
    private const val REST = "FIT-REST-2024"
    val sources = listOf(
        CoachEvidenceSource(ACSM, "ACSM · Currier et al.", "American College of Sports Medicine Position Stand. Resistance Training Prescription for Muscle Function, Hypertrophy, and Physical Performance in Healthy Adults: An Overview of Reviews", "2026 · Position Stand",
            "https://pubmed.ncbi.nlm.nih.gov/41843416/", "10.1249/MSS.0000000000003897",
            "Progressives Krafttraining verbessert Kraft und Muskelgröße; Trainingsumfang kann Muskelwachstum beeinflussen.",
            "Gesunde Erwachsene ab 18; keine individuelle Last- oder Erfolgsprognose. Evidenzsuche bis Oktober 2024."),
        CoachEvidenceSource(RIR, "Bastos, Machado & Teixeira", "Feasibility and Usefulness of Repetitions-In-Reserve Scales for Selecting Exercise Intensity: A Scoping Review", "2024 · Scoping Review",
            "https://pubmed.ncbi.nlm.nih.gov/38563729/", "10.1177/00315125241241785",
            "RIR ist ein subjektives Verfahren, mit dem sich Trainingsbelastung abschätzen lässt.",
            "31 Studien, überwiegend männliche Erwachsene; Schätzung hängt von Erfahrung und Übung ab."),
        CoachEvidenceSource(RPE, "Petro et al. · Sports Health", "Validity of Rating of Perceived Exertion Scales in Relation to Movement Velocity and Exercise Intensity During Resistance-Exercise: A Systematic Review", "2025 · online 2024",
            "https://pubmed.ncbi.nlm.nih.gov/38910451/", "10.1177/19417381241260412",
            "Wahrgenommene Anstrengung ergänzt andere Belastungsindikatoren.",
            "18 Studien mit unterschiedlichen Skalen; keine direkte Messung der tatsächlichen Muskelbelastung."),
        CoachEvidenceSource(WHO, "WHO", "WHO guidelines on physical activity and sedentary behaviour", "2020 · Leitlinie",
            "https://www.who.int/publications/i/item/9789240015128", null,
            "Ausdauer- und kräftigende Aktivitäten haben allgemeine gesundheitliche Vorteile.",
            "Bevölkerungsbezogene Leitlinie; ersetzt keine persönliche medizinische Belastungsfreigabe."),
        CoachEvidenceSource(WARM, "Fradkin et al.", "Effects of warming-up on physical performance: a systematic review with meta-analysis", "2010 · systematische Übersicht / Meta-Analyse",
            "https://pubmed.ncbi.nlm.nih.gov/19996770/", "10.1519/JSC.0b013e3181c643a0",
            "Geeignete Aufwärmaktivitäten können die nachfolgende Leistung verbessern.",
            "Ältere und heterogene Studien, keine Garantie für Verletzungsprävention."),
        CoachEvidenceSource(REST, "Singer et al. · Frontiers in Sports and Active Living", "Give It a Rest: A Systematic Review with Bayesian Meta-Analysis on the Effect of Inter-Set Rest Interval Duration on Muscle Hypertrophy", "2024 · Meta-Analyse",
            "https://pubmed.ncbi.nlm.nih.gov/39205815/", "10.3389/fspor.2024.1429789",
            "Verschiedene Satzpausen weisen überlappende Effekte auf Muskelwachstum auf.",
            "9 Studien und heterogene Ergebnisse; keine allgemeingültige optimale Pausenlänge."),
    ).associateBy { it.id }

    val topics = listOf(
        FitnessEvidenceTopic("rir", "Wiederholungen in Reserve (RIR)", listOf("rir"), "RIR schätzt, wie viele technisch saubere Wiederholungen am Satzende noch möglich wären. Die Einschätzung ist subjektiv und wird mit Übung verlässlicher.", listOf(RIR)),
        FitnessEvidenceTopic("rpe", "subjektive Belastung (RPE)", listOf("rpe"), "RPE beschreibt, wie anstrengend eine Belastung subjektiv empfunden wird. Es ergänzt Trainingsdaten, ersetzt aber keine objektive Messung.", listOf(RPE)),
        FitnessEvidenceTopic("hypertrophy", "Muskelwachstum", listOf("hypertrophie", "muskelaufbau", "muskelwachstum", "muskeln aufbauen", "muskulatur aufbauen"), "Hypertrophie bedeutet Muskelwachstum. Regelmäßiges progressives Krafttraining ist die Grundlage. Steigere die Trainingsanforderungen im Verlauf passend, etwa über mehr Wiederholungen oder eine passende höhere Last. Mehr passende Arbeitssätze können das Wachstum fördern, aber der ideale Umfang ist individuell. Wie schnell Muskeln wachsen, unterscheidet sich von Person zu Person.", listOf(ACSM)),
        FitnessEvidenceTopic("volume", "Trainingsvolumen", listOf("trainingsvolumen"), "Trainingsvolumen beschreibt den Trainingsumfang. Mehr passende Arbeitssätze können Muskelwachstum fördern, aber der ideale Umfang ist individuell. Die App zählt bestätigte Sätze und erfasst bewegte Last getrennt.", listOf(ACSM)),
        FitnessEvidenceTopic("progression", "progressive Belastungssteigerung", listOf("progressive überlastung", "progressive belastungssteigerung", "progression"), "Progression heißt, Anforderungen im Verlauf passend zu erhöhen. Eine Veränderung kann Wiederholungen, Last oder Umfang betreffen. Erhöhe nicht automatisch aufgrund eines einzelnen Trainings.", listOf(ACSM)),
        FitnessEvidenceTopic("frequency", "Trainingshäufigkeit", listOf("trainingsfrequenz", "trainingshäufigkeit"), "Trainingsfrequenz beschreibt, wie oft eine Muskelgruppe oder Übung trainiert wird. Regelmäßigkeit ist wichtig; Verteilung und individuelle Erholung beeinflussen, welcher Rhythmus praktikabel ist.", listOf(ACSM, WHO)),
        FitnessEvidenceTopic("warmup", "Aufwärmen", listOf("warm-up", "aufwärmen"), "Ein geeignetes Aufwärmen kann die anschließende Leistung verbessern. Beginne kontrolliert und passe die Vorbereitung an die Übung an. Es ist keine Garantie gegen Verletzungen.", listOf(WARM)),
        FitnessEvidenceTopic("rests", "Satzpause", listOf("satzpause", "satzpausen", "pausendauer"), "Satzpausen geben dir Zeit vor der nächsten Belastung. Forschung zeigt keine einzige für alle optimale Dauer; Tempo, Anstrengung und Ziel spielen eine Rolle.", listOf(REST)),
        FitnessEvidenceTopic("cardio", "Ausdauertraining", listOf("cardio", "ausdauertraining", "ausdauer"), "Ausdaueraktivitäten wie Gehen oder Radfahren unterstützen allgemeine Fitness und Gesundheit. Kraft- und Ausdauertraining erfüllen unterschiedliche, sich ergänzende Ziele.", listOf(WHO)),
        FitnessEvidenceTopic("strength", "Krafttraining", listOf("krafttraining"), "Krafttraining nutzt Widerstand, um Kraft und Muskelgröße durch regelmäßige Belastung zu entwickeln. Unterschiedliche Geräte und Trainingsformen können wirksam sein.", listOf(ACSM)),
    )
    private const val WORD = "\\p{L}\\p{M}\\p{N}\\p{Pc}"
    private fun hasWord(text: String, key: String) =
        Regex("(?:^|[^$WORD])(?:${Regex.escape(key)})(?=$|[^$WORD])").containsMatchIn(text)

    private fun isMuscleGrowthQuestion(text: String): Boolean {
        val muscle = listOf("muskel", "muskeln", "muskulatur").any { hasWord(text, it) }
        val growth = listOf("aufbauen", "aufbau", "wachsen", "wachstum").any { hasWord(text, it) } ||
            (hasWord(text, "baut") && hasWord(text, "auf"))
        return muscle && growth
    }

    fun topic(normalized: String) = topics.firstOrNull { t ->
        t.aliases.any { hasWord(normalized, it) } || (t.key == "hypertrophy" && isMuscleGrowthQuestion(normalized))
    }
}

internal object CoachEvidenceRegistry {
    private val nutrition = NutritionKnowledge.sources.values.mapNotNull { n ->
        val details = when (n.id) {
            "NUT-DGE-01" -> Triple("2020 · DGE-Position", "Proteine liefern Aminosäuren für Aufbau und Regeneration; geeignete Ernährung hat Vorrang.", "Position für Sportler; keine individuelle Mengenempfehlung.")
            "NUT-DGE-02" -> Triple("2024 · DGE-Empfehlungen", "Abwechslungsreiche Mahlzeiten mit Vollkorn, Hülsenfrüchten, Gemüse und geeigneten Eiweißquellen.", "Gesunde Erwachsene in Deutschland, 18–65, Mischkost; keine vollständige vegane oder klinische Beratung.")
            "NUT-DGE-03" -> Triple("DGE-Empfehlungen", "Hülsenfrüchte liefern pflanzliches Eiweiß und ergänzen Getreide.", "Allgemeine Lebensmittelinformation, kein persönlicher Ernährungsplan.")
            "NUT-NIH-01" -> Triple("NIH ODS · Fachinformation", "Ausreichendes Protein unterstützt Muskelproteinstoffwechsel; Supplemente ersetzen keine ausgewogene Ernährung.", "Übersicht zu Nahrungsergänzungsmitteln, kein Nachweis für deren Notwendigkeit im Einzelfall.")
            "NUT-WHO-01" -> Triple("WHO Fact Sheet", "Vielfalt und Ausgewogenheit sind Grundlagen gesunder Ernährung.", "Allgemeine Gesundheitsempfehlungen, keine individuelle Sportdiät.")
            else -> null
        } ?: return@mapNotNull null
        CoachEvidenceSource(n.id, n.publisher, n.title, details.first, n.url,
            if (n.id == "NUT-DGE-01") "10.4455/eu.2020.039" else null, details.second, details.third, n.checkedDate)
    }.associateBy { it.id }
    val all: Map<String, CoachEvidenceSource> = FitnessEvidence.sources + nutrition
    fun resolve(ids: List<String>) = ids.distinct().mapNotNull { all[it] }
    fun originalUrl(id: String): String? = all[id]?.url

    /** Never borrow research attribution for the personal training history or safety replies. */
    fun sourcesFor(answer: Answer): List<CoachEvidenceSource> {
        if (answer.painStop || answer.evidence.isNotEmpty() || answer.options.isNotEmpty() ||
            answer.context.intent.isNotBlank() || answer.context.exercise != null || answer.context.period.isNotBlank()) return emptyList()
        return when (answer.kind) {
            "Ernährungswissen" -> resolve(answer.nutritionSourceIds).filter { it.id.startsWith("NUT-") }
            "Trainingswissen" -> resolve(answer.fitnessSourceIds).filter { it.id.startsWith("FIT-") }
            else -> emptyList()
        }
    }
}
