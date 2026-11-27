import Foundation

// Enums do modelo de dados (spec, seção 7.1). Os valores brutos são os mesmos
// do `modelo-le-pra-mim.dbml`, em snake_case, porque são o que fica gravado.

/// Como o item entrou na biblioteca (seção 7.1, `origem_item`).
enum OrigemItem: String, Codable, Sendable, CaseIterable {
    case link
    case compartilhamento
    case documento
}

/// Formato do arquivo importado (seção 7.1, `tipo_documento`).
enum TipoDocumento: String, Codable, Sendable, CaseIterable {
    case pdf
    case docx
    case txt
    case md
    case rtf
    case html
}

/// Quem gera a voz (seção 7.1, `provedor`).
enum Provedor: String, Codable, Sendable, CaseIterable {
    case vozIphone = "voz_iphone"
    case openai
    case gemini
    case elevenlabs

    /// Diz se o provedor é cobrado na conta da pessoa (todos menos a voz do
    /// iPhone). Base da criação de `RegistroGasto` (R10).
    var isPaid: Bool { self != .vozIphone }
}

/// Ciclo de vida da geração de áudio (seção 12.1, `status_geracao`).
enum StatusGeracao: String, Codable, Sendable, CaseIterable {
    case pendente
    case gerando
    case pausada
    case concluida
    case falhou
    case cancelada
}

/// Ciclo de vida de um trecho (seção 12.2, `status_trecho`).
enum StatusTrecho: String, Codable, Sendable, CaseIterable {
    case pendente
    case gerando
    case pronto
    case falhou
}

/// Progresso de escuta do item (R13, `estado_leitura`).
enum EstadoLeitura: String, Codable, Sendable, CaseIterable {
    case naoOuvido = "nao_ouvido"
    case emAndamento = "em_andamento"
    case concluido
}

/// Formato do arquivo de áudio de um trecho (R17, `formato_audio`).
enum FormatoAudio: String, Codable, Sendable, CaseIterable {
    case m4a
    case mp3
    case wav
}
