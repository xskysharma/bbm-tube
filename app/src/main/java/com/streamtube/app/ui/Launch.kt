package com.streamtube.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock

private var lastChooser = 0L

/**
 * Android's share window (or "Open with") over the page. It belongs to the page: as a task of its own the whole
 * screen would move, and the video would go to the small window as if the app had been left. A second press
 * while it opens is ignored.
 */
fun Context.showChooser(chooser: Intent) {
    val now = SystemClock.elapsedRealtime()
    if (now - lastChooser < 800) return
    lastChooser = now
    var c: Context? = this
    while (c is ContextWrapper && c !is Activity) c = c.baseContext
    val from = c as? Activity
    if (from != null) from.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION))
    else startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
