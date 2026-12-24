package com.streamtube.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

/** The home-screen widget: a search bar, with buttons for downloads and history. */
class SearchWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        fun open(page: String) = PendingIntent.getActivity(
            context, page.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse("streamtube://open/$page"), context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val views = RemoteViews(context.packageName, R.layout.widget_search).apply {
            setOnClickPendingIntent(R.id.widget_search, open("search"))
            setOnClickPendingIntent(R.id.widget_downloads, open("downloads"))
            setOnClickPendingIntent(R.id.widget_history, open("history"))
        }
        manager.updateAppWidget(ids, views)
    }
}
