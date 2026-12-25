package com.streamtube.app.player

import android.app.PendingIntent
import android.content.Intent
import com.streamtube.app.ui.isTelevision
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.streamtube.app.MainActivity
import com.streamtube.app.StreamTubeApp

/**
 * Publishes the shared player as a media session: notification controls, lock screen,
 * Bluetooth buttons and Android Auto-style controllers, and background playback.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    // PiP can outlive the activity. TV standby belongs to the playback session.
    private var standby: android.content.BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        val manager = (application as StreamTubeApp).container.player
        val forwarding = QueuePlayer(manager.player, manager)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, forwarding).setSessionActivity(open).setCallback(object : MediaSession.Callback {
            // The system (lock screen, Bluetooth, notifications) and this app may see and steer
            // playback. Other installed apps may not.
            @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
                if (controller.isTrusted || controller.uid == android.os.Process.myUid() ||
                    // Android 8 doesn't say who sends a headset's buttons.
                    (android.os.Build.VERSION.SDK_INT < 28 && controller.packageName == MediaSession.ControllerInfo.LEGACY_CONTROLLER_PACKAGE_NAME)) super.onConnect(session, controller)
                else MediaSession.ConnectionResult.reject()
        }).build()
        if (isTelevision()) {
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: android.content.Context, intent: Intent) {
                    if (intent.action != Intent.ACTION_SCREEN_OFF) return
                    manager.keepInBackground = false
                    manager.player.pause()
                    (application as StreamTubeApp).container.floating.hide()
                }
            }
            androidx.core.content.ContextCompat.registerReceiver(
                this, receiver, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            standby = receiver
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        standby?.let { unregisterReceiver(it) }
        standby = null
        session?.run { release() }
        session = null
        super.onDestroy()
    }
}

/** Routes next / previous from the notification to the app's own queue. */
private class QueuePlayer(player: Player, private val manager: PlayerManager) : ForwardingPlayer(player) {
    override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
        .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        .add(Player.COMMAND_SEEK_TO_PREVIOUS).add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        .build()

    override fun isCommandAvailable(command: Int): Boolean = when (command) {
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
        else -> super.isCommandAvailable(command)
    }

    override fun hasNextMediaItem() = manager.state.value.hasNext
    override fun hasPreviousMediaItem() = manager.state.value.hasPrevious
    override fun seekToNext() = manager.next()
    override fun seekToNextMediaItem() = manager.next()
    override fun seekToPrevious() = manager.previous()
    override fun seekToPreviousMediaItem() = manager.previous()
}
