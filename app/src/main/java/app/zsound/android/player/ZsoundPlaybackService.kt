package app.zsound.android.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.zsound.android.MainActivity
import app.zsound.android.ZsoundApplication

@OptIn(UnstableApi::class)
class ZsoundPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as ZsoundApplication
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val initialPlayer = app.playerController.currentSessionPlayer()
        val session = MediaSession.Builder(this, initialPlayer)
            .setSessionActivity(openAppIntent)
            .build()
        mediaSession = session
        app.playerController.onSessionPlayerChanged = { newPlayer ->
            session.player = newPlayer
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        val app = application as? ZsoundApplication
        app?.playerController?.onSessionPlayerChanged = null
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
