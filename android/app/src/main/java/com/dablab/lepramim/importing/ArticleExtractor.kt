package com.dablab.lepramim.importing

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import com.dablab.lepramim.data.OrigemItem
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Extração de artigo da web (T4): `WebView` fora da tela, sem cookies (seção 20.3), com o Mozilla
 * Readability.js embarcado em `assets/` (seção 4). A WebView vive só na thread principal.
 */
class ArticleExtractor(context: Context) : ArticleSource {
    private val appContext: Context = context.applicationContext

    companion object {
        /** Timeout para carregar a página (seção 17.2). */
        const val TIMEOUT_MILLIS = 20_000L

        /** Timeout da capa (seção 7.2). */
        const val COVER_TIMEOUT_MILLIS = 10_000

        /** Largura da capa salva (seção 7.2). */
        const val COVER_WIDTH = 300

        /** Maior capa baixada (proteção de memória). */
        private const val COVER_MAX_BYTES = 8 * 1024 * 1024

        @Volatile private var readabilitySource: String? = null

        /**
         * Roda o Readability sobre uma cópia do documento e devolve, em JSON, título, autor,
         * `og:image` e os blocos (parágrafos e títulos) do artigo, na ordem. Sem artigo detectado,
         * cai no texto do `<body>`. Mesmo script do iOS.
         */
        internal val EXTRACTION_SCRIPT = """
            (function() {
              var og = document.querySelector('meta[property="og:image"], meta[name="og:image"]');
              var article = null;
              try { article = new Readability(document.cloneNode(true)).parse(); } catch (e) {}
              var root = document.createElement('div');
              if (article && article.content) { root.innerHTML = article.content; } else if (document.body) {
                root.innerHTML = document.body.innerHTML;
              }
              var blocks = [];
              root.querySelectorAll('h1,h2,h3,h4,h5,h6,p,li,blockquote,pre').forEach(function(el) {
                if (el.querySelector('p,li,blockquote,pre')) { return; }
                var text = (el.innerText || el.textContent || '').trim();
                if (text) { blocks.push({ text: text, heading: /^H[1-6]${'$'}/.test(el.tagName) }); }
              });
              if (blocks.length === 0) {
                (root.innerText || root.textContent || '').split(/\n\s*\n/).forEach(function(t) {
                  t = t.trim(); if (t) { blocks.push({ text: t, heading: false }); }
                });
              }
              return JSON.stringify({
                title: article ? article.title : null,
                documentTitle: document.title || null,
                byline: article ? article.byline : null,
                image: og ? og.content : null,
                blocks: blocks
              });
            })();
        """.trimIndent()

        /** Formato do JSON devolvido pelo script de extração. */
        internal data class Payload(
            val title: String?, val documentTitle: String?, val byline: String?, val image: String?,
            val blocks: List<TextBlock>,
        )

        /**
         * Lê o resultado do `evaluateJavascript` (uma string JSON entre aspas) e decodifica o
         * payload; formato inesperado → nulo (vira E2).
         */
        internal fun parsePayload(evaluateResult: String?): Payload? = try {
            val raw = evaluateResult?.let { JSONTokener(it).nextValue() }
            val json = when (raw) {
                is String -> JSONObject(raw)
                is JSONObject -> raw
                else -> null
            }
            json?.let { o ->
                val blocks = o.optJSONArray("blocks") ?: JSONArray()
                Payload(
                    title = o.optStringOrNull("title"),
                    documentTitle = o.optStringOrNull("documentTitle"),
                    byline = o.optStringOrNull("byline"),
                    image = o.optStringOrNull("image"),
                    blocks = (0 until blocks.length()).map { i ->
                        val b = blocks.getJSONObject(i)
                        TextBlock(b.optString("text"), b.optBoolean("heading"))
                    },
                )
            }
        } catch (_: Exception) {
            null
        }

        /** `optString` que devolve nulo para ausente ou `null` do JSON. */
        private fun JSONObject.optStringOrNull(key: String): String? =
            if (isNull(key)) null else optString(key)

        /**
         * Título do artigo: o do Readability, senão o `<title>`, senão o título que veio do
         * Compartilhar, senão o domínio, senão a própria URL.
         */
        internal fun chooseTitle(payload: Payload, fallbackTitle: String?, url: String): String =
            listOf(payload.title, payload.documentTitle, fallbackTitle)
                .mapNotNull { it?.trim() }.firstOrNull { it.isNotEmpty() }
                ?: URLCleaner.domain(url) ?: url
    }

    /**
     * Baixa a página e extrai o artigo (T4).
     * @param url link colado (a R1 é aplicada aqui).
     * @return documento com título, autor, texto limpo (R3), domínio, idioma (R22) e capa
     *   (`og:image` a 300 px).
     * @throws ImportException E1 (sem internet), E2 (não carregou ou timeout), E5 (texto grande demais).
     */
    override suspend fun extract(url: String): ImportedText {
        val cleanURL = URLCleaner.clean(url)
        if (!isOnline()) throw ImportException.SemConexao
        return run(cleanURL, OrigemItem.LINK, fallbackTitle = null) { it.loadUrl(cleanURL) }
    }

    /**
     * Extrai o artigo de um HTML já recebido (Compartilhar), sem ir à rede para o texto.
     * @throws ImportException E2 ou E5.
     */
    override suspend fun extract(html: String, url: String, fallbackTitle: String?, origem: OrigemItem): ImportedText {
        val cleanURL = URLCleaner.clean(url)
        return run(cleanURL, origem, fallbackTitle) {
            it.loadDataWithBaseURL(cleanURL, html, "text/html", "UTF-8", null)
        }
    }

    /** Variante do contrato (`extract(html, url, fallbackTitle)`), com origem `compartilhamento`. */
    suspend fun extract(html: String, url: String, fallbackTitle: String?): ImportedText =
        extract(html, url, fallbackTitle, OrigemItem.COMPARTILHAMENTO)

    /** Carrega, roda o Readability, limpa (R3), valida (R2), detecta idioma (R22) e baixa a capa. */
    private suspend fun run(
        url: String, origem: OrigemItem, fallbackTitle: String?, start: (WebView) -> Unit,
    ): ImportedText {
        val script = readability() + "\n" + EXTRACTION_SCRIPT
        val raw = withContext(Dispatchers.Main) { loadAndEvaluate(script, start) }
        val payload = parsePayload(raw) ?: throw ImportException.PaginaNaoCarregou
        val text = withContext(Dispatchers.Default) { TextCleaner.clean(payload.blocks) }
        ImportValidation.checkSize(text)
        val cover = downloadCover(payload.image, url)
        return ImportedText(
            titulo = chooseTitle(payload, fallbackTitle, url),
            autor = payload.byline?.trim()?.takeIf { it.isNotEmpty() },
            texto = text,
            origem = origem,
            urlOrigem = url,
            dominio = URLCleaner.domain(url),
            idioma = LanguageDetector.detectInBackground(appContext, text),
            imagemCapa = cover,
        )
    }

    /**
     * Cria a WebView fora da tela, sem cookies, carrega a página, espera o fim da navegação ou o
     * timeout de 20 s (E2) e roda o script. Sempre destrói a WebView e apaga o que ela guardou.
     * Só na thread principal.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadAndEvaluate(script: String, start: (WebView) -> Unit): String? {
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(false)
        val view = WebView(appContext)
        cookies.setAcceptThirdPartyCookies(view, false)
        try {
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = true
                loadsImagesAutomatically = false
                cacheMode = WebSettings.LOAD_NO_CACHE
                allowFileAccess = false
                allowContentAccess = false
                setGeolocationEnabled(false)
            }
            // Tamanho de um celular (390 × 844 pt no iOS): algumas páginas só montam o texto com layout.
            val density = appContext.resources.displayMetrics.density
            val w = (390 * density).toInt()
            val h = (844 * density).toInt()
            view.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, w, h)

            val finished = CompletableDeferred<Unit>()
            view.webViewClient = object : WebViewClient() {
                /** Página carregou: libera a leitura do artigo. */
                override fun onPageFinished(v: WebView, url: String?) {
                    finished.complete(Unit)
                }

                /** Falha na página principal (sem rede, DNS, TLS): E1 ou E2. */
                override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) {
                        finished.completeExceptionally(
                            if (isOnline()) ImportException.PaginaNaoCarregou else ImportException.SemConexao,
                        )
                    }
                }

                /** Resposta HTTP de erro (4xx/5xx) na página principal: E2. */
                override fun onReceivedHttpError(v: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (request.isForMainFrame && response.statusCode >= 400) {
                        finished.completeExceptionally(ImportException.PaginaNaoCarregou)
                    }
                }
            }
            start(view)
            val loaded = withTimeoutOrNull(TIMEOUT_MILLIS) { finished.await() }
            if (loaded == null) {
                view.stopLoading()
                throw ImportException.PaginaNaoCarregou
            }
            // O Readability também tem prazo: página travada no script vira E2.
            return withTimeoutOrNull(TIMEOUT_MILLIS) {
                suspendCancellableCoroutine { cont ->
                    view.evaluateJavascript(script) { result -> if (cont.isActive) cont.resume(result) }
                }
            } ?: throw ImportException.PaginaNaoCarregou
        } finally {
            withContext(NonCancellable) {
                view.stopLoading()
                view.webViewClient = WebViewClient()
                view.clearHistory()
                view.clearCache(true)
                view.destroy()
                cookies.removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
            }
        }
    }

    /** Conteúdo do Readability.js embarcado em `assets/`, lido uma vez. */
    private suspend fun readability(): String = readabilitySource ?: withContext(Dispatchers.IO) {
        appContext.assets.open("Readability.js").use { it.readBytes().toString(Charsets.UTF_8) }
            .also { readabilitySource = it }
    }

    /** Diz se o aparelho tem rede com acesso à internet (para separar E1 de E2). */
    private fun isOnline(): Boolean {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Baixa a `og:image` e reduz para 300 px de largura, JPEG 0,8 (seção 7.2). Timeout de 10 s.
     * Falha silenciosa: sem capa o item usa o ícone do tipo.
     */
    private suspend fun downloadCover(address: String?, base: String): ByteArray? = withContext(Dispatchers.IO) {
        if (address.isNullOrBlank()) return@withContext null
        try {
            val url = URL(URL(base), address.trim())
            if (url.protocol != "http" && url.protocol != "https") return@withContext null
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = COVER_TIMEOUT_MILLIS
                readTimeout = COVER_TIMEOUT_MILLIS
                instanceFollowRedirects = true
                useCaches = false
            }
            val bytes = try {
                if (connection.responseCode !in 200..299) return@withContext null
                connection.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > COVER_MAX_BYTES) return@withContext null
                    }
                    out.toByteArray()
                }
            } finally {
                connection.disconnect()
            }
            resizeCover(bytes)
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /** Decodifica a imagem (com amostragem para não estourar memória), reduz a 300 px e grava em JPEG 80. */
    private fun resizeCover(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= COVER_WIDTH) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = minOf(1f, COVER_WIDTH.toFloat() / maxOf(decoded.width, 1))
        val width = maxOf(1, (decoded.width * scale).toInt())
        val height = maxOf(1, (decoded.height * scale).toInt())
        val resized = if (scale < 1f) Bitmap.createScaledBitmap(decoded, width, height, true) else decoded
        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 80, out)
        if (resized !== decoded) resized.recycle()
        decoded.recycle()
        return out.toByteArray()
    }
}
