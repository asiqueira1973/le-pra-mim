package com.dablab.lepramim.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter

// Entidades Room (spec seção 7.2). Colunas em português snake_case, como no .dbml; campos
// Kotlin em lowerCamelCase português (mesma fronteira do iOS: só a camada de dados fala português).
// Datas em epoch millis (Long). Ids são UUID em texto.

/** Um artigo ou documento na biblioteca. */
@Entity(
    tableName = "item_biblioteca",
    indices = [Index("criado_em"), Index("arquivado")],
)
data class ItemBiblioteca(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "titulo") val titulo: String,
    @ColumnInfo(name = "autor") val autor: String? = null,
    @ColumnInfo(name = "origem") val origem: OrigemItem,
    @ColumnInfo(name = "url_origem") val urlOrigem: String? = null,
    @ColumnInfo(name = "dominio") val dominio: String? = null,
    @ColumnInfo(name = "nome_arquivo") val nomeArquivo: String? = null,
    @ColumnInfo(name = "tipo_documento") val tipoDocumento: TipoDocumento? = null,
    @ColumnInfo(name = "texto") val texto: String,
    @ColumnInfo(name = "contagem_caracteres") val contagemCaracteres: Int,
    @ColumnInfo(name = "idioma") val idioma: String? = null,
    /** og:image reduzida a 300 px (JPEG 0,8); nulo se não houver. */
    @ColumnInfo(name = "imagem_capa", typeAffinity = ColumnInfo.BLOB) val imagemCapa: ByteArray? = null,
    @ColumnInfo(name = "estado_leitura") val estadoLeitura: EstadoLeitura = EstadoLeitura.NAO_OUVIDO,
    @ColumnInfo(name = "posicao_segundos") val posicaoSegundos: Double = 0.0,
    @ColumnInfo(name = "arquivado") val arquivado: Boolean = false,
    @ColumnInfo(name = "arquivado_em") val arquivadoEm: Long? = null,
    @ColumnInfo(name = "criado_em") val criadoEm: Long,
    @ColumnInfo(name = "atualizado_em") val atualizadoEm: Long,
    @ColumnInfo(name = "ultima_escuta_em") val ultimaEscutaEm: Long? = null,
) {
    // ByteArray quebra o equals gerado; identidade pelo id + atualização basta para as telas.
    override fun equals(other: Any?) = other is ItemBiblioteca && other.id == id &&
        other.atualizadoEm == atualizadoEm && other.posicaoSegundos == posicaoSegundos &&
        other.estadoLeitura == estadoLeitura && other.arquivado == arquivado && other.texto == texto
    override fun hashCode() = id.hashCode()
}

/**
 * O áudio de um item com um provedor e uma voz. `itemId` é nulo numa troca de voz (R14) até o
 * trecho 0 ficar pronto — o vínculo provisório fica no `ReplacementRegistry`.
 * Apagar o item apaga a geração (CASCADE).
 */
@Entity(
    tableName = "geracao_audio",
    foreignKeys = [ForeignKey(
        entity = ItemBiblioteca::class, parentColumns = ["id"], childColumns = ["item_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("item_id")],
)
data class GeracaoAudio(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "item_id") val itemId: String?,
    @ColumnInfo(name = "provedor") val provedor: Provedor,
    @ColumnInfo(name = "modelo") val modelo: String? = null,
    @ColumnInfo(name = "voz_id") val vozId: String,
    @ColumnInfo(name = "voz_nome") val vozNome: String,
    @ColumnInfo(name = "status") val status: StatusGeracao = StatusGeracao.PENDENTE,
    @ColumnInfo(name = "total_trechos") val totalTrechos: Int,
    @ColumnInfo(name = "trechos_prontos") val trechosProntos: Int = 0,
    @ColumnInfo(name = "caracteres_enviados") val caracteresEnviados: Int = 0,
    @ColumnInfo(name = "custo_estimado_min") val custoEstimadoMin: Double? = null,
    @ColumnInfo(name = "custo_estimado_max") val custoEstimadoMax: Double? = null,
    @ColumnInfo(name = "creditos_estimados") val creditosEstimados: Int? = null,
    @ColumnInfo(name = "duracao_total_segundos") val duracaoTotalSegundos: Double = 0.0,
    @ColumnInfo(name = "erro_codigo") val erroCodigo: String? = null,
    @ColumnInfo(name = "erro_mensagem") val erroMensagem: String? = null,
    @ColumnInfo(name = "iniciada_em") val iniciadaEm: Long,
    @ColumnInfo(name = "concluida_em") val concluidaEm: Long? = null,
)

/** Um pedaço de texto e o áudio dele. (geracao_id, ordem) é único. */
@Entity(
    tableName = "trecho",
    foreignKeys = [ForeignKey(
        entity = GeracaoAudio::class, parentColumns = ["id"], childColumns = ["geracao_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["geracao_id", "ordem"], unique = true)],
)
data class Trecho(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "geracao_id") val geracaoId: String,
    @ColumnInfo(name = "ordem") val ordem: Int,
    @ColumnInfo(name = "texto") val texto: String,
    /** Faixa no texto do item, em índices de String Kotlin (UTF-16; fim exclusivo). */
    @ColumnInfo(name = "inicio_caractere") val inicioCaractere: Int,
    @ColumnInfo(name = "fim_caractere") val fimCaractere: Int,
    @ColumnInfo(name = "status") val status: StatusTrecho = StatusTrecho.PENDENTE,
    @ColumnInfo(name = "tentativas") val tentativas: Int = 0,
    /** Caminho relativo à pasta Audio/. */
    @ColumnInfo(name = "arquivo_audio") val arquivoAudio: String? = null,
    @ColumnInfo(name = "formato") val formato: FormatoAudio? = null,
    @ColumnInfo(name = "duracao_segundos") val duracaoSegundos: Double? = null,
    @ColumnInfo(name = "erro_codigo") val erroCodigo: String? = null,
)

/** Tempo realmente ouvido de um item num dia. Apagar o item deixa `itemId` nulo (SET_NULL). */
@Entity(
    tableName = "sessao_escuta",
    foreignKeys = [ForeignKey(
        entity = ItemBiblioteca::class, parentColumns = ["id"], childColumns = ["item_id"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("item_id"), Index("dia")],
)
data class SessaoEscuta(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "item_id") val itemId: String?,
    /** Meia-noite local do dia, em epoch millis. */
    @ColumnInfo(name = "dia") val dia: Long,
    @ColumnInfo(name = "segundos_ouvidos") val segundosOuvidos: Double,
    @ColumnInfo(name = "iniciada_em") val iniciadaEm: Long,
)

/** Quanto um trecho ou amostra custou, estimado (R10). Independe do item. */
@Entity(tableName = "registro_gasto", indices = [Index("criado_em")])
data class RegistroGasto(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "provedor") val provedor: Provedor,
    @ColumnInfo(name = "modelo") val modelo: String?,
    @ColumnInfo(name = "caracteres") val caracteres: Int,
    @ColumnInfo(name = "custo_estimado_usd") val custoEstimadoUsd: Double?,
    @ColumnInfo(name = "creditos_estimados") val creditosEstimados: Int?,
    @ColumnInfo(name = "criado_em") val criadoEm: Long,
)

/** Converte os enums para o valor bruto do .dbml. */
class Converters {
    @TypeConverter fun origem(v: OrigemItem): String = v.raw
    @TypeConverter fun origem(v: String): OrigemItem = OrigemItem.of(v)
    @TypeConverter fun tipo(v: TipoDocumento?): String? = v?.raw
    @TypeConverter fun tipo(v: String?): TipoDocumento? = TipoDocumento.of(v)
    @TypeConverter fun provedor(v: Provedor): String = v.raw
    @TypeConverter fun provedor(v: String): Provedor = Provedor.of(v)
    @TypeConverter fun statusG(v: StatusGeracao): String = v.raw
    @TypeConverter fun statusG(v: String): StatusGeracao = StatusGeracao.of(v)
    @TypeConverter fun statusT(v: StatusTrecho): String = v.raw
    @TypeConverter fun statusT(v: String): StatusTrecho = StatusTrecho.of(v)
    @TypeConverter fun estado(v: EstadoLeitura): String = v.raw
    @TypeConverter fun estado(v: String): EstadoLeitura = EstadoLeitura.of(v)
    @TypeConverter fun formato(v: FormatoAudio?): String? = v?.raw
    @TypeConverter fun formato(v: String?): FormatoAudio? = FormatoAudio.of(v)
}
