package com.dablab.lepramim.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.dablab.lepramim.importing.InboxFolder
import com.dablab.lepramim.importing.SharedLinkExtractor

/**
 * T22 — Compartilhar de outros apps (R4, R23). Aceita texto/URL, pega o primeiro link http(s),
 * grava na caixa de entrada e fecha. Não extrai nem gera: o app processa ao ficar ativo.
 * SH1 "Salvo no Lê pra Mim" / SH2 em caso de erro.
 */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = if (intent?.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty() else ""
        val subject = intent?.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent?.getStringExtra(Intent.EXTRA_TITLE)
        val url = SharedLinkExtractor.firstWebURL(text)
        val ok = url != null && runCatching { InboxFolder.write(this, url, subject) }.getOrDefault(false)
        Toast.makeText(this, if (ok) SH1 else SH2, Toast.LENGTH_LONG).show()
        finish()
    }

    companion object {
        const val SH1 = "Salvo no Lê pra Mim"
        const val SH2 = "Não foi possível salvar. Abra o Lê pra Mim e cole o link."
    }
}
