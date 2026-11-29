package com.dablab.lepramim.data

// Enums do modelo de dados (spec seção 7.1). O valor `raw` é o que fica gravado no banco,
// igual ao `modelo-le-pra-mim.dbml` e ao app iOS (snake_case).

/** Como o item entrou na biblioteca (`origem_item`). */
enum class OrigemItem(val raw: String) {
    LINK("link"), COMPARTILHAMENTO("compartilhamento"), DOCUMENTO("documento");
    companion object { fun of(raw: String) = entries.first { it.raw == raw } }
}

/** Formato do arquivo importado (`tipo_documento`). */
enum class TipoDocumento(val raw: String) {
    PDF("pdf"), DOCX("docx"), TXT("txt"), MD("md"), RTF("rtf"), HTML("html");
    companion object { fun of(raw: String?) = raw?.let { r -> entries.firstOrNull { it.raw == r } } }
}

/** Quem gera a voz (`provedor`). `voz_iphone` é a voz do sistema — no Android, a voz do aparelho. */
enum class Provedor(val raw: String) {
    VOZ_APARELHO("voz_iphone"), OPENAI("openai"), GEMINI("gemini"), ELEVENLABS("elevenlabs");

    /** Provedor cobrado na conta da pessoa (todos menos a voz do aparelho). Base da R10. */
    val isPaid: Boolean get() = this != VOZ_APARELHO

    /** Nome exibido (T5, T6, T12). */
    val displayName: String
        get() = when (this) {
            VOZ_APARELHO -> "Voz do aparelho"
            OPENAI -> "OpenAI"
            GEMINI -> "Google Gemini"
            ELEVENLABS -> "ElevenLabs"
        }

    companion object { fun of(raw: String) = entries.first { it.raw == raw } }
}

/** Ciclo de vida da geração (seção 12.1). */
enum class StatusGeracao(val raw: String) {
    PENDENTE("pendente"), GERANDO("gerando"), PAUSADA("pausada"),
    CONCLUIDA("concluida"), FALHOU("falhou"), CANCELADA("cancelada");
    companion object { fun of(raw: String) = entries.first { it.raw == raw } }
}

/** Ciclo de vida de um trecho (seção 12.2). */
enum class StatusTrecho(val raw: String) {
    PENDENTE("pendente"), GERANDO("gerando"), PRONTO("pronto"), FALHOU("falhou");
    companion object { fun of(raw: String) = entries.first { it.raw == raw } }
}

/** Progresso de escuta (R13). */
enum class EstadoLeitura(val raw: String) {
    NAO_OUVIDO("nao_ouvido"), EM_ANDAMENTO("em_andamento"), CONCLUIDO("concluido");
    companion object { fun of(raw: String) = entries.first { it.raw == raw } }
}

/** Formato do arquivo de áudio de um trecho (R17). */
enum class FormatoAudio(val raw: String) {
    M4A("m4a"), MP3("mp3"), WAV("wav");
    companion object { fun of(raw: String?) = raw?.let { r -> entries.firstOrNull { it.raw == r } } }
}
