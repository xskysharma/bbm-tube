package com.streamtube.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews

/** Gives a widget its views for every size: Android 12 picks by itself, older ones by the size at hand. */
internal fun AppWidgetManager.show(id: Int, sizes: List<Pair<SizeF, RemoteViews>>) {
    val views = if (Build.VERSION.SDK_INT >= 31) RemoteViews(sizes.toMap()) else {
        val o = getAppWidgetOptions(id)
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56)
        (sizes.lastOrNull { (s, _) -> s.width <= w + 1 && s.height <= h + 1 } ?: sizes.first()).second
    }
    updateAppWidget(id, views)
}

/** The search widget: a bar with downloads and history, and with large buttons when it is made taller. */
class SearchWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        fun open(page: String) = PendingIntent.getActivity(
            context, page.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse("streamtube://open/$page"), context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun views(layout: Int) = RemoteViews(context.packageName, layout).apply {
            setOnClickPendingIntent(android.R.id.background, open("search"))
            setOnClickPendingIntent(R.id.widget_search, open("search"))
            setOnClickPendingIntent(R.id.widget_voice, open("voice"))
            setOnClickPendingIntent(R.id.widget_downloads, open("downloads"))
            setOnClickPendingIntent(R.id.widget_history, open("history"))
            if (layout == R.layout.widget_search_tall) setOnClickPendingIntent(R.id.widget_incognito, open("incognito"))
        }
        for (id in ids) manager.show(id, listOf(SizeF(180f, 40f) to views(R.layout.widget_search), SizeF(180f, 116f) to views(R.layout.widget_search_tall)))
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = onUpdate(context, manager, intArrayOf(id))
}
