package com.dablab.lepramim.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.dablab.lepramim.R
import com.dablab.lepramim.app.LePraMimApplication

/**
 * Serviço de reprodução (tela de bloqueio, notificação de mídia, fones e Bluetooth): embrulha o ExoPlayer
 * do [PlayerController] numa `MediaSession`. O player não é dele — fechar o serviço não para o app.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val services = (application as LePraMimApplication).services
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        session = MediaSession.Builder(this, services.player.sessionPlayer)
            .apply { open?.let { setSessionActivity(it) } }
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) },
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** App fechado pelo multitarefa: parado, o serviço some; tocando, continua. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }
}

/**
 * Player visto pela `MediaSession`: tocar/pausar, ±15 s (R21), próximo/anterior e arrastar a barra
 * passam pelas regras do [PlayerController], e posição/duração são as da linha do tempo global.
 * Próximo/anterior mudam de item só com a fila "Ouvir hoje" tocando (R25); fora dela valem ±15 s
 * (no Android os dois ficam nos mesmos botões da notificação).
 */
internal class SessionPlayer(exo: ExoPlayer, private val controller: PlayerController) : ForwardingPlayer(exo) {
    private val extra = Player.Commands.Builder().addAll(
        Player.COMMAND_PLAY_PAUSE, Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SEEK_BACK,
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_PREVIOUS,
        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
    ).build()

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon().addAll(extra).build()

    override fun isCommandAvailable(command: Int): Boolean = extra.contains(command) || super.isCommandAvailable(command)

    override fun play() = controller.play()
    override fun pause() = controller.pause()
    override fun setPlayWhenReady(playWhenReady: Boolean) = if (playWhenReady) controller.play() else controller.pause()
    override fun getPlayWhenReady(): Boolean = controller.reportsPlaying

    override fun seekForward() = controller.skip(15.0)
    override fun seekBack() = controller.skip(-15.0)
    override fun getSeekForwardIncrement(): Long = 15_000
    override fun getSeekBackIncrement(): Long = 15_000

    override fun seekToNext() { if (controller.isQueueActive) controller.next() else controller.skip(15.0) }
    override fun seekToNextMediaItem() = seekToNext()
    override fun seekToPrevious() { if (controller.isQueueActive) controller.previous() else controller.skip(-15.0) }
    override fun seekToPreviousMediaItem() = seekToPrevious()
    override fun hasNextMediaItem(): Boolean = true
    override fun hasPreviousMediaItem(): Boolean = true

    override fun seekTo(positionMs: Long) = controller.seek(positionMs / 1000.0)
    override fun getCurrentPosition(): Long = controller.globalPositionMs
    override fun getContentPosition(): Long = controller.globalPositionMs
    override fun getBufferedPosition(): Long = controller.globalPositionMs
    override fun getDuration(): Long = controller.globalDurationMs
    override fun getContentDuration(): Long = controller.globalDurationMs
}
