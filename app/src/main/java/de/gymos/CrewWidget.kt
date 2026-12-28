package de.gymos

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.widget.RemoteViews

// No photo, identity, counters or session tokens are written to the launcher.
class CrewWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id ->
            val views = RemoteViews(context.packageName, R.layout.week)
            views.setTextViewText(R.id.goal, "GYM.OS  /  CREW")
            views.setTextViewText(R.id.dates, "Private Momente und Wochenziele")
            views.setTextViewText(R.id.start, "CREW öffnen")
            val intent =
                Intent(context, MainActivity::class.java)
                    .setAction("gymos.crew")
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(
                R.id.container,
                PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE),
            )
            manager.updateAppWidget(id, views)
        }
    }
}
