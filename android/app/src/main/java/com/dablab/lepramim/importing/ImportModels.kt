package com.dablab.lepramim.importing

import com.dablab.lepramim.data.ItemBiblioteca
import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.data.TipoDocumento
import com.dablab.lepramim.domain.TextLimits

/**
 * Erros de importação, com a copy exata da seção 15 (E1, E2, E4, E5, E6).
 * O E3 (texto curto) não é erro: é o aviso [ImportedText.isShortText].
 */
sealed class ImportException(val userMessage: String) : Exception(userMessage) {
    /** E1 — sem internet. */
    object SemConexao : ImportException("Sem conexão. Verifique a internet e tente de novo.")

    /** E2 — a página não carregou (inclui o timeout de 20 s, seção 17.2). */
    object PaginaNaoCarregou : ImportException("Não foi possível abrir esta página.")

    /** E4 — PDF sem camada de texto. */
    object PdfSemTexto : ImportException("Este PDF não tem texto selecionável (parece ser uma imagem escaneada).")

    /** E5 — texto acima de 200.000 caracteres (R2). */
    object TextoGrandeDemais :
        ImportException("Este texto passa de 200 mil caracteres. Divida o documento e importe as partes.")

    /** E6 — formato não aceito. */
    object FormatoNaoAceito : ImportException("Este tipo de arquivo ainda não é aceito.")

    companion object {
        /**
         * Converte um erro qualquer no E1 (sem internet) ou no E2, como o `ImportError.from` do iOS.
         * Sem o `NSURLErrorDomain`, "sem internet" é decidido pelo estado da rede (`isOnline`):
         * erro de rede com o aparelho desconectado vira E1; o resto, E2.
         */
        fun from(error: Throwable, isOnline: Boolean = true): ImportException = when {
            error is ImportException -> error
            !isOnline -> SemConexao
            else -> PaginaNaoCarregou
        }
    }
}

/**
 * Resultado de uma importação (equivale ao `ImportedDocument` do iOS): texto limpo (R3) e
 * metadados, pronto para a tela Revisar e salvar (T5) virar um `ItemBiblioteca`.
 */
data class ImportedText(
    val titulo: String,
    val texto: String,
    val origem: OrigemItem,
    val autor: String? = null,
    val urlOrigem: String? = null,
    val dominio: String? = null,
    val nomeArquivo: String? = null,
    val tipoDocumento: TipoDocumento? = null,
    val idioma: String? = null,
    val imagemCapa: ByteArray? = null,
    val importadoEm: Long = System.currentTimeMillis(),
) {
    /** E3: link com menos de 300 caracteres de texto (R2) — a tela oferece "Salvar mesmo assim". */
    val isShortText: Boolean
        get() = origem != OrigemItem.DOCUMENTO && texto.length < TextLimits.SHORT_LINK_WARNING

    // ByteArray quebra o equals gerado; compara a capa pelo conteúdo.
    override fun equals(other: Any?): Boolean = other is ImportedText && titulo == other.titulo &&
        texto == other.texto && origem == other.origem && autor == other.autor && urlOrigem == other.urlOrigem &&
        dominio == other.dominio && nomeArquivo == other.nomeArquivo && tipoDocumento == other.tipoDocumento &&
        idioma == other.idioma && importadoEm == other.importadoEm &&
        imagemCapa.contentEquals(other.imagemCapa)

    override fun hashCode(): Int = listOf(titulo, texto, origem, urlOrigem, importadoEm).hashCode()
}

/**
 * Cria o `ItemBiblioteca` correspondente (ainda não salvo), como o `makeItem(agora:)` do iOS.
 * `criadoEm` nulo usa a hora atual do repositório; o Compartilhar passa a hora do recebimento (R4).
 */
fun ImportedText.toItem(library: LibraryRepository, criadoEm: Long? = null): ItemBiblioteca =
    if (criadoEm == null) {
        library.newItem(
            titulo = titulo, texto = texto, origem = origem, autor = autor, urlOrigem = urlOrigem, dominio = dominio,
            nomeArquivo = nomeArquivo, tipoDocumento = tipoDocumento, idioma = idioma, imagemCapa = imagemCapa,
        )
    } else {
        library.newItem(
            titulo = titulo, texto = texto, origem = origem, autor = autor, urlOrigem = urlOrigem, dominio = dominio,
            nomeArquivo = nomeArquivo, tipoDocumento = tipoDocumento, idioma = idioma, imagemCapa = imagemCapa,
            criadoEm = criadoEm,
        )
    }

/** Título e texto limpo saídos de um extrator de documento (a tupla `(titulo, texto)` do iOS). */
data class Extracted(val titulo: String, val texto: String)

/** Validações comuns a toda importação. */
object ImportValidation {
    /** Recusa texto acima de 200.000 caracteres com E5 (R2). */
    fun checkSize(text: String) {
        if (text.length > TextLimits.MAXIMUM_CHARACTERS) throw ImportException.TextoGrandeDemais
    }

    /** Título a partir do nome do arquivo, sem extensão (como `deletingPathExtension`). */
    fun titleFromFileName(name: String): String {
        val base = name.substringAfterLast('/')
        val dot = base.lastIndexOf('.')
        return if (dot > 0) base.substring(0, dot) else base
    }
}

/**
 * Fonte de artigos usada pelo lote (R24) e pela caixa de entrada (R4): o [ArticleExtractor]
 * real, ou um falso nos testes (equivale ao protocolo `ArticleSource` do iOS).
 */
interface ArticleSource {
    /** Extrai o artigo baixando a página (T4). */
    suspend fun extract(url: String): ImportedText

    /** Extrai o artigo a partir de um HTML já recebido (Compartilhar). */
    suspend fun extract(
        html: String, url: String, fallbackTitle: String?, origem: OrigemItem = OrigemItem.COMPARTILHAMENTO,
    ): ImportedText
}

/** Grava um item importado e devolve o id dele (o lote e a caixa de entrada usam o `LibraryRepository`). */
fun interface ImportedItemSink {
    /** Salva `document` com `criadoEm` (nulo = agora) e devolve o id do item. */
    suspend fun save(document: ImportedText, criadoEm: Long?): String
}

/** Sink real: `LibraryRepository.newItem` + `save` (R2 é validada no repositório). */
internal fun LibraryRepository.asSink(): ImportedItemSink = ImportedItemSink { document, criadoEm ->
    save(document.toItem(this, criadoEm)).id
}
