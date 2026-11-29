package com.dablab.lepramim.importing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.data.TipoDocumento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Importação de documento escolhido nos arquivos (fluxo "arquivo" do épico 8.2, T3): escolhe o
 * extrator pela extensão, valida o tamanho (R2) e detecta o idioma (R22).
 */
object DocumentImporter {
    /**
     * Tipos aceitos pelo seletor de arquivos (seção 14), para o `OpenDocument` da interface. CSV
     * só serve para lista de links em lote (R24); CSV não é documento.
     */
    val MIME_TYPES: Array<String> = arrayOf(
        "application/pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "text/plain",
        "text/markdown",
        "text/x-markdown",
        "application/rtf",
        "text/rtf",
        "text/html",
        "text/csv",
        "text/comma-separated-values",
    )

    /**
     * Descobre o `TipoDocumento` pela extensão do nome do arquivo (T3).
     * @return o tipo, ou nulo se não for aceito (E6).
     */
    fun documentType(fileName: String): TipoDocumento? =
        when (fileName.substringAfterLast('/').substringAfterLast('.', "").lowercase()) {
            "pdf" -> TipoDocumento.PDF
            "docx" -> TipoDocumento.DOCX
            "txt", "text" -> TipoDocumento.TXT
            "md", "markdown" -> TipoDocumento.MD
            "rtf" -> TipoDocumento.RTF
            "html", "htm" -> TipoDocumento.HTML
            else -> null
        }

    /** Nome do arquivo (`OpenableColumns.DISPLAY_NAME`), ou o último segmento da URI. */
    fun displayName(context: Context, uri: Uri): String {
        val fromProvider = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        return fromProvider?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment.orEmpty()
    }

    /** Lê os bytes do arquivo pelo `ContentResolver`; falha de leitura vira E6. */
    private fun readBytes(context: Context, uri: Uri): ByteArray = try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw ImportException.FormatoNaoAceito
    } catch (e: ImportException) {
        throw e
    } catch (_: Exception) {
        throw ImportException.FormatoNaoAceito
    }

    /**
     * Para a T23 (R24): se o arquivo for `.txt` ou `.csv`, devolve o texto e se é CSV, para a
     * interface perguntar ao [LinkListParser] se é lista de links. Outros tipos: nulo.
     */
    suspend fun readLinkListCandidate(context: Context, uri: Uri): Pair<String, Boolean>? = withContext(Dispatchers.IO) {
        val name = displayName(context, uri)
        when (name.substringAfterLast('.', "").lowercase()) {
            "csv" -> PlainExtractor.decode(readBytes(context, uri)) to true
            "txt", "text" -> PlainExtractor.decode(readBytes(context, uri)) to false
            else -> null
        }
    }

    /**
     * Importa o arquivo escolhido e devolve o documento pronto para revisar (T3 → T5). Roda em
     * `Dispatchers.IO`.
     * @throws ImportException E4, E5 ou E6.
     */
    suspend fun importDocument(context: Context, uri: Uri): ImportedText = withContext(Dispatchers.IO) {
        val name = displayName(context, uri)
        if (documentType(name) == null) throw ImportException.FormatoNaoAceito
        importDocument(context, readBytes(context, uri), name)
    }

    /**
     * Núcleo da importação sobre bytes já lidos (também usado nos testes, com `context` nulo:
     * sem detecção de idioma). Bloqueante: chamar fora da thread principal.
     * @throws ImportException E4, E5 ou E6; erro de leitura que não é da copy (ex.: zip corrompido) → E6.
     */
    fun importDocument(context: Context?, data: ByteArray, fileName: String): ImportedText {
        val type = documentType(fileName) ?: throw ImportException.FormatoNaoAceito
        val extracted = try {
            when (type) {
                TipoDocumento.PDF -> PDFExtractor.extract(context, data, fileName)
                TipoDocumento.DOCX -> DocxExtractor.extract(data, fileName)
                TipoDocumento.TXT, TipoDocumento.MD, TipoDocumento.RTF, TipoDocumento.HTML ->
                    PlainExtractor.extract(data, fileName, type)
            }
        } catch (e: ImportException) {
            throw e
        } catch (_: Exception) {
            throw ImportException.FormatoNaoAceito
        } catch (_: OutOfMemoryError) {
            throw ImportException.FormatoNaoAceito
        }
        ImportValidation.checkSize(extracted.texto)
        return ImportedText(
            titulo = extracted.titulo,
            texto = extracted.texto,
            origem = OrigemItem.DOCUMENTO,
            nomeArquivo = fileName.substringAfterLast('/'),
            tipoDocumento = type,
            idioma = LanguageDetector.detect(context, extracted.texto),
        )
    }
}
