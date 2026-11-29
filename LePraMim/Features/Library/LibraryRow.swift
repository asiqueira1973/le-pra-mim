import Foundation
import SwiftData

/// Uma linha da Biblioteca (T2) ou dos Arquivados (T19), sem objetos do
/// SwiftData.
struct LibraryRow: Sendable, Equatable, Identifiable {
    let id: UUID
    let title: String
    /// Domínio ou nome do arquivo.
    let source: String?
    let urlOrigem: String?
    let cover: Data?
    let documentType: TipoDocumento?
    /// Duração: a real com a geração concluída, senão a estimada (R6).
    let durationText: String
    /// Progresso de escuta (0…1).
    let listenProgress: Double
    let state: EstadoLeitura
    let generationStatus: StatusGeracao?
    let readyChunks: Int
    let totalChunks: Int
    let provedor: Provedor?
    let isNew: Bool
    /// Duração em segundos (real ou estimada) e se é a real, para somar a
    /// fila "Ouvir hoje" (OH2).
    var durationSeconds: Double = 0
    var hasRealDuration = false

    /// Tem áudio para tocar (geração com ao menos um trecho pronto, ou em andamento).
    var hasAudio: Bool { generationStatus != nil }

    /// Pode exportar (R15).
    var canExport: Bool { AudioExportPolicy.canExport(status: generationStatus, provedor: provedor) }

    /// "Gerando 4 de 12" enquanto gera (T2).
    var generatingText: String? {
        guard generationStatus == .gerando || generationStatus == .pendente else { return nil }
        return "Gerando \(readyChunks) de \(totalChunks)"
    }
}

/// Leituras da Biblioteca. Cada leitura usa um `ModelContext` novo, para ver o
/// que a fila de geração gravou no contexto dela (seção 7.5: telas leem,
/// não escrevem).
@MainActor
struct LibraryQueries {
    let container: ModelContainer
    let badges: NewBadgeStore
    let clock: any AppClock

    /// Linhas da Biblioteca com filtro e busca (critério 8.9).
    func rows(filter: LibraryFilter, search: String) -> [LibraryRow] {
        let repository = LibraryRepository(context: ModelContext(container), clock: clock)
        return ((try? repository.items(filter: filter, search: search)) ?? []).map(row)
    }

    /// Linhas da fila "Ouvir hoje", na ordem da fila (T24). Ids que não
    /// existem mais são ignorados.
    func rows(ids: [UUID]) -> [LibraryRow] {
        let repository = LibraryRepository(context: ModelContext(container), clock: clock)
        return ids.compactMap { try? repository.item(id: $0) }.filter { !$0.arquivado }.map(row)
    }

    /// Linhas dos Arquivados (T19).
    func archivedRows() -> [LibraryRow] {
        let repository = LibraryRepository(context: ModelContext(container), clock: clock)
        return ((try? repository.archivedItems()) ?? []).map(row)
    }

    /// Converte o item na linha.
    private func row(_ item: ItemBiblioteca) -> LibraryRow {
        let generation = item.geracao
        let realDuration = generation?.status == .concluida ? generation?.duracaoTotalSegundos : nil
        let duration = realDuration ?? Estimates.segundos(caracteres: item.contagemCaracteres)
        let minutes = realDuration.map { max(1, Int(($0 / 60).rounded(.up))) } ?? Estimates.minutos(caracteres: item.contagemCaracteres)
        return LibraryRow(
            id: item.id, title: item.titulo, source: item.dominio ?? item.nomeArquivo, urlOrigem: item.urlOrigem,
            cover: item.imagemCapa, documentType: item.tipoDocumento, durationText: "\(minutes) min",
            listenProgress: duration > 0 ? min(1, item.posicaoSegundos / duration) : 0,
            state: item.estadoLeitura, generationStatus: generation?.status,
            readyChunks: generation?.trechosProntos ?? 0, totalChunks: generation?.totalTrechos ?? 0,
            provedor: generation?.provedor, isNew: badges.isNew(item.id),
            durationSeconds: duration, hasRealDuration: realDuration != nil
        )
    }
}
