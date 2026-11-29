package com.dablab.lepramim.generation

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dablab.lepramim.app.LePraMimApplication

/**
 * Serviço em primeiro plano da geração (R12, tipo `dataSync`): mantém o processo vivo enquanto a fila
 * roda, com o aviso contínuo "Gerando áudio — parte n de total". Não executa nada: a geração é da
 * [GenerationQueue]; o serviço só segura o primeiro plano. Começa e termina pelo [BackgroundRunner].
 */
class GenerationService : Service() {
    companion object {
        const val EXTRA_TITLE = "titulo"
        const val EXTRA_READY = "prontos"
        const val EXTRA_TOTAL = "total"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: ""
        val ready = intent?.getIntExtra(EXTRA_READY, 0) ?: 0
        val total = intent?.getIntExtra(EXTRA_TOTAL, 0) ?: 0
        val notification = GenerationNotifier(this).progressNotification(title, ready, total)
        try {
            ServiceCompat.startForeground(
                this, GenerationNotifier.PROGRESS_ID, notification,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (e: Exception) {
            // Android 12+ pode recusar o primeiro plano (app em segundo plano): a geração segue enquanto o
            // processo viver, e a R11 cobre o resto.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /**
     * Android 15+: o tempo do `dataSync` acabou. Para o primeiro plano e interrompe a fila sem mudar o
     * status (a geração continua `gerando` e retoma pela R11), como o vencimento do segundo plano no iOS.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as? LePraMimApplication)?.services?.queue?.suspendForBackgroundExpiry()
        stopSelf()
    }
}

/**
 * Segundo plano da geração (R12): liga o [GenerationService] no primeiro progresso da geração (inclui
 * retomadas e a próxima da fila), atualiza o aviso a cada trecho e desliga quando a fila esvazia.
 * Começar um serviço em primeiro plano com o app em segundo plano é proibido no Android 12+: a exceção
 * é engolida e a geração continua enquanto o processo viver.
 */
class BackgroundRunner(private val context: Context, private val notifier: GenerationNotifier) {
    private var running = false

    /** Começa (ou atualiza) o primeiro plano da geração. */
    fun begin(info: GenerationInfo) {
        if (running) return update(info)
        val intent = Intent(context, GenerationService::class.java)
            .putExtra(GenerationService.EXTRA_TITLE, info.title)
            .putExtra(GenerationService.EXTRA_READY, info.ready)
            .putExtra(GenerationService.EXTRA_TOTAL, info.total)
        try {
            ContextCompat.startForegroundService(context, intent)
            running = true
        } catch (e: IllegalStateException) {
            // Inclui ForegroundServiceStartNotAllowedException (Android 12+).
        } catch (e: SecurityException) {
        }
    }

    /** Atualiza título e progresso do aviso contínuo. */
    fun update(info: GenerationInfo) {
        if (running) notifier.updateProgress(info.title, info.ready, info.total)
    }

    /** Termina o primeiro plano (fila vazia). */
    fun end() {
        if (!running) return
        running = false
        context.stopService(Intent(context, GenerationService::class.java))
    }
}
