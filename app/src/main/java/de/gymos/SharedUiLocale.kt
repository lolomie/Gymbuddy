package de.gymos

import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Internal test-only injection. No setting, persistence or system locale is modified. */
internal val LocalGymLocalePilot = staticCompositionLocalOf<String?> { null }

internal fun gymSharedUiLocale(
    requestedPilot: String?, system: List<Locale>, pilotEnabled: Boolean,
): Locale = if (pilotEnabled && requestedPilot == "en") Locale.UK
    else gymDisplayLocale(null, system) // existing released-language gate: German only

/** Locale for extracted UI only; never used for schema, wire, clock or user-entered text. */
@Composable
internal fun gymSharedPresentationLocale(): Locale {
    val configuration = LocalConfiguration.current
    return gymSharedUiLocale(
        LocalGymLocalePilot.current,
        List(configuration.locales.size()) { configuration.locales[it] },
        BuildConfig.LOCALE_PILOT,
    )
}

@Composable
private fun gymSharedResources(): android.content.res.Resources {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val locale = gymSharedPresentationLocale()
    // Use a private localized resource context; never mutate Locale.getDefault(), app config or data.
    return remember(context, configuration, locale) {
        context.createConfigurationContext(Configuration(configuration).apply { setLocale(locale) }).resources
    }
}

/** One instance per feature composition, rather than a localized context for each history row. */
internal class GymUiStrings(private val resources: android.content.res.Resources) {
    fun text(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)
    fun plural(@PluralsRes id: Int, quantity: Int, vararg args: Any): String =
        resources.getQuantityString(id, quantity, *args)
}

@Composable
internal fun gymSharedStrings(): GymUiStrings {
    val resources = gymSharedResources()
    return remember(resources) { GymUiStrings(resources) }
}

/** Only resources extracted in this stage. Other screens are intentionally NOT advertised as translated. */
@Composable
internal fun gymSharedText(@StringRes id: Int, vararg args: Any): String = gymSharedStrings().text(id, *args)

@Composable
internal fun gymTabText(tab: GymTab): String = gymSharedText(when (tab) {
    GymTab.TODAY -> R.string.shared_today
    GymTab.TRAINING -> R.string.shared_training
    GymTab.COACH -> R.string.shared_coach
    GymTab.CREW -> R.string.shared_crew
    GymTab.PROGRESS -> R.string.shared_progress
})
