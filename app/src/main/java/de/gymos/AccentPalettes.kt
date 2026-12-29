package de.gymos

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Stable appearance IDs are device preferences, never payment/entitlement records. */
internal data class AccentPalette(
    val id: String,
    val label: String,
    val bright: Int,
    val deep: Int,
    val onBright: Int = 0x17201D,
    val softOnBright: Int = 0x34403C,
) {
    val brightColor get() = Color(bright or 0xff000000.toInt())
    val deepColor get() = Color(deep or 0xff000000.toInt())
    val onBrightColor get() = Color(onBright or 0xff000000.toInt())
    val softOnBrightColor get() = Color(softOnBright or 0xff000000.toInt())
}

internal val accentPalettes = listOf(
    AccentPalette("lime", "Lime (Standard)", 0xD8F872, 0x3B5C09, 0x17210F, 0x263317),
    AccentPalette("pink", "Pink", 0xF7A6CB, 0x9C285F),
    AccentPalette("blue", "Blau", 0x94C5FF, 0x1757A5),
    AccentPalette("violet", "Violett", 0xC8AEFF, 0x6840A0),
    AccentPalette("red", "Rot", 0xFF9C98, 0xA82C30),
    AccentPalette("orange", "Orange", 0xFFB67A, 0x93490E),
    AccentPalette("gold", "Gold", 0xF6D574, 0x795B0B),
    AccentPalette("teal", "Türkis", 0x82E1DE, 0x096B69),
    AccentPalette("emerald", "Smaragd", 0x8EE5AE, 0x176B3B),
    AccentPalette("silver", "Silber", 0xC8D0DB, 0x495969),
)

internal fun accentPalette(id: String?) =
    accentPalettes.firstOrNull { it.id == id } ?: accentPalettes.first()

internal fun canApplyAccent(id: String, preview: Boolean): Boolean =
    id == "lime" || (preview && accentPalettes.any { it.id == id })

internal fun effectiveAccentId(id: String?, preview: Boolean): String =
    accentPalette(id).id.takeIf { canApplyAccent(it, preview) } ?: "lime"

internal val LocalGymAccent = staticCompositionLocalOf { accentPalettes.first() }
