package de.gymos

import android.content.*
import android.graphics.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.time.*
import kotlinx.coroutines.*
import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
data class Challenge(
    val format: String,
    val schemaVersion: Int,
    val monday: String,
    val workouts: Int,
) {
    fun valid(): Boolean =
        format == "gymos.challenge" &&
            schemaVersion == 1 &&
            workouts in 1..14 &&
            runCatching {
                    val date = LocalDate.parse(monday)
                    date.year in 2000..2200 && date.dayOfWeek == DayOfWeek.MONDAY
                }
                .getOrDefault(false)
}

fun challenge(raw: String): Challenge {
    val obj = checkedJson(raw)
    val x = Json.decodeFromJsonElement<Challenge>(obj)
    require(x.valid() && Json.encodeToJsonElement(x) == obj) {
        "Challenge · Montag und 1 bis 14 Trainings prüfen."
    }
    return x
}

@Composable
fun ProgressCard(a: Analysis, date: LocalDate, vm: GymViewModel) {
    val c = LocalContext.current
    val volume = a.volumeOn(date)
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    preview?.let { bmp ->
        Drawer("Tagesbilanz teilen", { preview = null }) {
            androidx.compose.foundation.Image(
                bmp.asImageBitmap(),
                null,
                Modifier.fillMaxWidth().heightIn(max = 420.dp),
            )
            Primary("Bild teilen", !busy) {
                busy = true
                scope.launch {
                    runCatching {
                            val uri =
                                withContext(Dispatchers.IO) {
                                    val file =
                                        File(
                                            File(c.cacheDir, "sharing").apply { mkdirs() },
                                            "progress.png",
                                        )
                                    file.outputStream().use {
                                        check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it))
                                    }
                                    FileProvider.getUriForFile(c, "de.gymos.files", file)
                                }
                            c.launchExternal(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND)
                                        .setType("image/png")
                                        .putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    "Karte teilen",
                                ),
                                vm,
                            )
                            preview = null
                        }
                        .onFailure { vm.message.value = "Teilen fehlgeschlagen." }
                    busy = false
                }
            }
        }
    }
    androidx.compose.material3.IconButton(
        enabled = !busy,
        onClick = {
            busy = true
            scope.launch {
                try {
                    preview =
                        withContext(Dispatchers.Default) {
                            runCatching {
                                    val bmp = createBitmap(1080, if (volume > 0) 1230 else 760)
                                    val canvas = android.graphics.Canvas(bmp)
                                    canvas.drawColor(Color.rgb(16, 19, 16))
                                    val p =
                                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                            typeface = Typeface.DEFAULT_BOLD
                                            color = Color.rgb(216, 248, 114)
                                            textSize = 48f
                                        }
                                    canvas.drawText("GYM.OS    /    " + date.short(), 64f, 105f, p)
                                    canvas.drawRoundRect(60f, 180f, 1020f, 680f, 60f, 60f, p)
                                    p.color = Color.rgb(23, 33, 15)
                                    canvas.drawText("TAGESVOLUMEN", 119f, 295f, p)
                                    val amount = volume.fmt() + " kg"
                                    p.textSize = 160f
                                    p.textSize *= minOf(1f, 830f / p.measureText(amount))
                                    canvas.drawText(amount, 112f, 490f, p)
                                    p.textSize = 38f
                                    canvas.drawText(
                                        "${a.efforts.filter{it.day==date}.sumOf{it.work.size}} Arbeitssätze",
                                        119f,
                                        603f,
                                        p,
                                    )
                                    comparison(volume)?.let { ref ->
                                        val photo =
                                            requireNotNull(c.getDrawable(ref.image))
                                                .toBitmap(960, 314)
                                        canvas.drawBitmap(
                                            photo,
                                            null,
                                            Rect(60, 720, 1020, 1034),
                                            null,
                                        )
                                        p.color = Color.WHITE
                                        canvas.drawText(ref.title, 60f, 1110f, p)
                                        p.textSize = 30f
                                        canvas.drawText(ref.note, 60f, 1170f, p)
                                    }
                                    bmp
                                }
                                .getOrNull()
                        }
                    if (preview == null) vm.message.value = "Karte konnte nicht erstellt werden."
                } finally {
                    busy = false
                }
            }
        },
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.material.icons.Icons.Default.Share,
            "Tagesbilanz teilen",
            tint = Accent,
        )
    }
}
