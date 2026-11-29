import Foundation

/// "Adicionar ao Ouvir hoje" (R25): põe o item na fila e, se ele ainda não
/// tem áudio, cria a geração com a voz padrão. Voz paga pede confirmação na
/// tela Revisar (custo à vista); a voz do iPhone gera direto.
@MainActor
struct ListenTodayAdder {
    /// O que aconteceu ao adicionar.
    enum Outcome {
        /// O item já tinha áudio (ou geração em andamento).
        case hasAudio
        /// Geração criada com a voz do iPhone; falta só enfileirar.
        case generating(UUID)
        /// Voz paga: abrir a Revisar com a voz padrão e o custo.
        case confirm(ReviewModel)
    }

    let store: ListenTodayStore
    let library: LibraryRepository
    let generations: any GenerationCreating
    var keys: any KeyAvailability = KeychainStore()
    var preferences = Preferences()

    /// Adiciona o item à fila e decide a geração.
    /// - Returns: o resultado; `nil` se o item não existe.
    /// - Throws: erro ao criar a geração.
    func add(_ itemID: UUID) async throws -> Outcome? {
        guard let item = try library.item(id: itemID) else { return nil }
        store.add(itemID)
        // Geração que falhou sem nenhum trecho pronto não é áudio: gera de novo
        // (pela troca de voz, que substitui a falha no trecho 0, R14).
        let failedEmpty = item.geracao.map { $0.status == .falhou && $0.trechosProntos == 0 } ?? false
        guard item.geracao == nil || failedEmpty else { return .hasAudio }
        let review = ReviewModel(item: item, regenerate: failedEmpty, keys: keys, preferences: preferences)
        guard review.voice.provedor == .vozIphone else { return .confirm(review) }
        guard let created = try await review.createAudio(library: library, generations: generations) else { return nil }
        return .generating(created.generation)
    }
}
