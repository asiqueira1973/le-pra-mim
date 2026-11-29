package com.dablab.lepramim.generation

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dablab.lepramim.R
import com.dablab.lepramim.domain.Preferences

/**
 * Notificações da geração (A8, N1, R12). Canal "geracao" (baixa importância) para o aviso contínuo do
 * serviço em primeiro plano; canal "avisos" para N1 "Geração pausada: <título>", que só sai quando a
 * geração pausa por erro e só se a pessoa autorizou notificações.
 */
class GenerationNotifier(private val context: Context) {
    companion object {
        const val CHANNEL_PROGRESS = "geracao"
        const val CHANNEL_ALERTS = "avisos"
        /** Id do aviso contínuo do serviço. */
        const val PROGRESS_ID = 1001
        /** Trechos a partir dos quais a geração é "longa" (A8): pede a permissão uma vez. */
        const val LONG_GENERATION_CHUNKS = 10
    }

    init { createChannels() }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL_PROGRESS, "Geração de áudio", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, "Avisos", NotificationManager.IMPORTANCE_DEFAULT))
    }

    /**
     * A8: a tela deve pedir a permissão de notificação (Android 13+) só na primeira geração com mais de
     * 10 trechos. Devolve `true` uma única vez; quem chama mostra o pedido do sistema.
     */
    fun shouldAskPermission(prefs: Preferences, totalChunks: Int): Boolean {
        if (Build.VERSION.SDK_INT < 33 || totalChunks <= LONG_GENERATION_CHUNKS || prefs.notificationAsked) return false
        if (hasPermission()) return false
        prefs.notificationAsked = true
        return true
    }

    /** Notificações permitidas pela pessoa. */
    fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Aviso contínuo do serviço: título do item, "Gerando áudio — parte n de total" (G1) e progresso (R12). */
    fun progressNotification(title: String, ready: Int, total: Int): Notification =
        NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title.ifBlank { "Lê pra Mim" })
            .setContentText(GenerationMessages.progresso(ready, total))
            .setProgress(total.coerceAtLeast(1), ready.coerceIn(0, total.coerceAtLeast(1)), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp())
            .build()

    /** Atualiza o aviso contínuo sem reiniciar o serviço. */
    fun updateProgress(title: String, ready: Int, total: Int) {
        if (!hasPermission()) return
        runCatching { NotificationManagerCompat.from(context).notify(PROGRESS_ID, progressNotification(title, ready, total)) }
    }

    /** N1: avisa que a geração pausou por erro, se a pessoa autorizou. */
    fun notifyPaused(title: String) {
        if (!hasPermission()) return
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentText(GenerationMessages.notificacaoPausada(title))
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(title.hashCode(), n) }
    }

    /** Toque no aviso abre o app. */
    private fun openApp(): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
