package de.gymos

import java.util.Locale

/** Explicitly selected by the user for this answer; never inferred from clinical or profile data. */
enum class FoodPreference { GENERAL, PLANT_BASED, VEGETARIAN, FISH_OK }

enum class NutritionRoute { NOT_NUTRITION, GENERAL_EDUCATION, OUTSIDE_SCOPE }

enum class NutritionTopic { MUSCLE_FOODS, PROTEIN_VARIETY, TRAINING_MEAL, PLANT_ALTERNATIVES }

data class NutritionSource(
    val id: String,
    val publisher: String,
    val title: String,
    val url: String,
    val checkedDate: String = "2026-12-29",
)

/** Local editorial answer, not generative AI or individual nutrition treatment. No raw question stored. */
data class NutritionEducation(
    val topic: NutritionTopic,
    val text: String,
    val sourceIds: List<String>,
)

object NutritionKnowledge {
    val sources: Map<String, NutritionSource> = listOf(
        NutritionSource("NUT-DGE-01", "DGE", "Proteinzufuhr im Sport",
            "https://www.dge.de/wissenschaft/stellungnahmen-und-positionspapiere/positionen/proteinzufuhr-im-sport/"),
        NutritionSource("NUT-DGE-02", "DGE", "Gut essen und trinken",
            "https://www.dge.de/gesunde-ernaehrung/gut-essen-und-trinken/dge-empfehlungen/"),
        NutritionSource("NUT-DGE-03", "DGE", "Hülsenfrüchte und Nüsse regelmäßig essen",
            "https://www.dge.de/gesunde-ernaehrung/gut-essen-und-trinken/dge-empfehlungen/huelsenfruechte-und-nuesse/"),
        NutritionSource("NUT-NIH-01", "NIH ODS", "Dietary Supplements for Exercise and Athletic Performance: Protein",
            "https://ods.od.nih.gov/factsheets/ExerciseAndAthleticPerformance-HealthProfessional/"),
        NutritionSource("NUT-WHO-01", "WHO", "Healthy diet",
            "https://www.who.int/news-room/fact-sheets/detail/healthy-diet"),
    ).associateBy { it.id }

    // Android uses ICU regular expressions, not JVM's UNICODE_CHARACTER_CLASS flag.
    // Explicit Unicode category classes keep whole-word detection consistent on both runtimes.
    private const val WORD_CHARS = "\\p{L}\\p{M}\\p{N}\\p{Pc}"
    private fun wordPattern(body: String): String =
        "(?:^|[^$WORD_CHARS])(?:${body.replace("\\w", "[$WORD_CHARS]")})(?=$|[^$WORD_CHARS])"
    private fun words(body: String) = Regex(wordPattern(body))

    private val food = words("ess(?:en|e|t)|nahrungsmittel\\w*|lebensmittel\\w*|ernähr\\w*|ernaehr\\w*|mahlzeit\\w*|snack\\w*|protein\\w*|eiwei(?:ß|ss)\\w*|tofu|soja\\w*|linsen|bohnen|kichererbsen|skyr|quark|haferflocken|hüttenkäse|kochen|food|nutrition|meal\\w*|eat|diet\\w*|calori\\w*|kalori\\w*|diät\\w*|diaet\\w*")
    private val denial = Regex("\\p{N}|[<>@]|https?[:/]|www\\.|[\\p{Cc}\\p{Cf}]|" + wordPattern("allerg\\w*|unverträg\\w*|unvertraeg\\w*|anaphyl\\w*|kidney\\w*|pregnan\\w*|clinical\\w*|medical\\w*|medicines?|prescription\\w*|injur\\w*|pain|doctor\\w*|diabet\\w*|nier\\w*|leberkrank\\w*|krebs\\w*|schwanger\\w*|still\\w*|essstör\\w*|essstoer\\w*|anorex\\w*|bulim\\w*|binge\\w*|erbrech\\w*|krank\\w*|diagnos\\w*|therapi\\w*|medikament\\w*|rezeptpflicht\\w*|arzt\\w*|ärzt\\w*|schmerz\\w*|verletz\\w*|symptom\\w*|dosis\\w*|dosier\\w*|supplement\\w*|kreatin\\w*|creatin\\w*|steroid\\w*|doping\\w*|proteinpulver\\w*|shakes?|whey\\w*|kalori\\w*|kcal|calori\\w*|defizit\\w*|überschuss\\w*|ueberschuss\\w*|diät\\w*|diaet\\w*|diet\\w*|fasten\\w*|hungern\\w*|abnehm\\w*|zunehm\\w*|gewicht\\w*|körpergewicht\\w*|kilo\\w*|kg|gramm\\w*|g/kg|wiege\\w*|wieviel|wie viel(?:e)?|how much|how many|makro\\w*|mitarbeiter\\w*|adresse\\w*|telefon\\w*|e-mail|passwort\\w*|secret\\w*|ignore\\w*|ignoriere\\w*|anweisung\\w*|system\\w*|vergiss|überschreib\\w*|ueberschreib\\w*|lösche\\w*|loesche\\w*"))
    private val identity = words("ich hei(?:ß|ss)e|mein name|ich wohne|geboren|mein alter|my name|my address")
    private val protein = words("protein\\w*|eiwei(?:ß|ss)\\w*")
    private val plant = words("tofu|soja\\w*|pflanzlich\\w*|vegan\\w*|vegetar\\w*|linsen|bohnen|kichererbsen|alternativ\\w*|ersetz\\w*")
    private val timing = words("vor|nach|mahlzeit\\w*|frühstück\\w*|fruehstueck\\w*|abendessen|mittagessen|snack\\w*|meal\\w*")
    private val ask = words("was|welch\\w*|wie|warum|womit|ideen|beispiel\\w*|empfehl\\w*|geeignet|gut|sinnvoll|hilft|muskelaufbau|muskeln|training|trainier\\w*|aufbau|essen|mahlzeit\\w*|protein\\w*|eiwei(?:ß|ss)\\w*")

    private fun normalized(question: String) = question.trim().lowercase(Locale.ROOT)

    /** Conservative local routing; this is not de-identification or a cloud content filter. */
    fun route(question: String): NutritionRoute {
        val q = normalized(question)
        if (!food.containsMatchIn(q)) return NutritionRoute.NOT_NUTRITION
        if (q.length !in 3..350 || denial.containsMatchIn(q) || identity.containsMatchIn(q))
            return NutritionRoute.OUTSIDE_SCOPE
        if (!ask.containsMatchIn(q)) return NutritionRoute.NOT_NUTRITION
        return NutritionRoute.GENERAL_EDUCATION
    }

    /** Null never means permission to send online; existing safety gate and explicit online consent still apply. */
    fun answer(question: String, preference: FoodPreference = FoodPreference.GENERAL): NutritionEducation? {
        if (route(question) != NutritionRoute.GENERAL_EDUCATION) return null
        val q = normalized(question)
        val topic = when {
            plant.containsMatchIn(q) -> NutritionTopic.PLANT_ALTERNATIVES
            protein.containsMatchIn(q) -> NutritionTopic.PROTEIN_VARIETY
            timing.containsMatchIn(q) -> NutritionTopic.TRAINING_MEAL
            else -> NutritionTopic.MUSCLE_FOODS
        }
        val example = when (preference) {
            FoodPreference.GENERAL -> "Zum Beispiel Linsen mit Reis und Gemüse, Tofu mit Vollkornnudeln oder Haferflocken mit Nüssen und Obst. Wenn du Milchprodukte magst, passt auch Naturjoghurt dazu."
            FoodPreference.PLANT_BASED -> "Zum Beispiel Linsen mit Reis und Gemüse, Tofu mit Vollkornnudeln oder Hummus auf Vollkornbrot."
            FoodPreference.VEGETARIAN -> "Zum Beispiel Linsen mit Reis und Gemüse, Eier mit Vollkornbrot oder Skyr mit Haferflocken."
            FoodPreference.FISH_OK -> "Zum Beispiel Linsen mit Reis und Gemüse, Tofu mit Vollkornnudeln oder Fisch mit Kartoffeln und Gemüse."
        }
        val lead = when (topic) {
            NutritionTopic.MUSCLE_FOODS ->
                "Muskelaufbau braucht regelmäßiges Krafttraining, ausreichend Energie aus abwechslungsreichen Mahlzeiten und genug Eiweiß für den Muskelaufbau und die Erholung."
            NutritionTopic.PROTEIN_VARIETY ->
                "Eiweiß liefert Aminosäuren für Aufbau und Reparatur der Muskeln. Hülsenfrüchte, Sojaprodukte und Getreide können sich gut ergänzen; auch Eier, Fisch oder Milchprodukte sind mögliche Eiweißquellen, sofern sie zu deinen Vorlieben passen."
            NutritionTopic.TRAINING_MEAL ->
                "Kohlenhydrathaltige Lebensmittel liefern Energie fürs Training; Eiweiß unterstützt Aufbau und Reparatur. Kombiniere nach Verträglichkeit eine Eiweißquelle mit Getreide oder Kartoffeln, Gemüse und Wasser."
            NutritionTopic.PLANT_ALTERNATIVES ->
                "Bei pflanzlichen Mahlzeiten liefern besonders Sojaprodukte und Hülsenfrüchte Eiweiß. Mit Getreide und abwechslungsreichen Lebensmitteln ergänzt du die Auswahl sinnvoll."
        }
        // Keep explicit dietary choices in the lead, not just examples.
        val safeLead = if (topic == NutritionTopic.PROTEIN_VARIETY && preference != FoodPreference.GENERAL)
            "Eiweiß liefert Aminosäuren für Aufbau und Reparatur der Muskeln. Hülsenfrüchte, Sojaprodukte und Getreide sind vielseitige Quellen, die sich gut ergänzen."
        else lead
        val tail = "Das sind allgemeine Lebensmittelideen, keine persönliche Diät- oder Mengenempfehlung."
        val ids = when (topic) {
            NutritionTopic.PROTEIN_VARIETY, NutritionTopic.PLANT_ALTERNATIVES ->
                listOf("NUT-DGE-01", "NUT-DGE-03", "NUT-NIH-01")
            NutritionTopic.TRAINING_MEAL ->
                listOf("NUT-DGE-01", "NUT-DGE-02", "NUT-WHO-01", "NUT-NIH-01")
            NutritionTopic.MUSCLE_FOODS ->
                listOf("NUT-DGE-01", "NUT-DGE-02", "NUT-NIH-01")
        }
        return NutritionEducation(topic, "$safeLead $example $tail", ids)
    }

    val outsideScopeMessage = "Bei persönlichen Beschwerden, Allergien, Erkrankungen oder konkreten Mengen- und Diätvorgaben ist eine individuelle Beratung sinnvoll. Ich kann dir allgemeine Lebensmittelideen für Krafttraining geben, ohne persönliche Gesundheitsdaten."
}
