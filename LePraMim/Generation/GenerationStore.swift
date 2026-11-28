import Foundation
import SwiftData

/// Dados para criar uma geração (escolha de provedor e voz na tela T5).
struct GenerationRequest: Sendable {
    let provedor: Provedor
    let modelo: String?
    let vozId: String
    let vozNome: String
    let custoEstimadoMin: Double?
    let custoEstimadoMax: Double?
    let creditosEstimados: Int?
}

/// Um trecho já fatiado (R5), antes de ir para o banco.
struct ChunkDraft: Sendable {
    let texto: String
    let inicioCaractere: Int
    let fimCaractere: Int
}

/// Gasto estimado de um trecho pronto, calculado por quem chama com a mesma
/// fórmula da R9 no ponto médio (R10). Nulo nos dois campos para a voz do iPhone.
struct ChunkCost: Sendable {
    let usd: Double?
    let creditos: Int?

    /// Gasto nenhum (voz do iPhone).
    static let free = ChunkCost(usd: nil, creditos: nil)
}

/// Erros do `GenerationStore`.
enum GenerationStoreError: Error, Equatable {
    case itemNaoEncontrado
    case trechoNaoEncontrado
    case geracaoNaoEncontrada
    /// O item já tem geração; trocar a voz segue a R14 (épico 8.7).
    case itemJaTemGeracao
}

/// Quem cria gerações: o `GenerationStore` real, ou um falso nos testes.
protocol GenerationCreating: Sendable {
    /// Cria a geração do item com seus trechos (ver `GenerationStore`).
    func createGeneration(itemID: UUID, request: GenerationRequest, chunks: [ChunkDraft]) async throws -> UUID
    /// Cria a geração que vai substituir a do item (R14).
    func createReplacementGeneration(itemID: UUID, request: GenerationRequest, chunks: [ChunkDraft]) async throws -> UUID
}

extension GenerationStore: GenerationCreating {}

/// Único ponto de escrita de gerações e trechos (spec, seção 7.5). É um
/// `ModelActor` porque a geração roda fora da thread principal (seção 4.1).
actor GenerationStore: ModelActor {
    nonisolated let modelExecutor: any ModelExecutor
    nonisolated let modelContainer: ModelContainer
    let audio: AudioStorage
    let clock: any AppClock
    let registry: ReplacementRegistry

    /// Cria o store com um contexto próprio sobre o container, a pasta de
    /// áudio, o relógio e o registro de trocas de voz (R14). Escrito à mão (em
    /// vez do macro `@ModelActor`) para receber as dependências no init.
    init(modelContainer: ModelContainer, audio: AudioStorage = AudioStorage(), clock: any AppClock = SystemClock(),
         registry: ReplacementRegistry = ReplacementRegistry()) {
        self.modelExecutor = DefaultSerialModelExecutor(modelContext: ModelContext(modelContainer))
        self.modelContainer = modelContainer
        self.audio = audio
        self.clock = clock
        self.registry = registry
    }

    /// Cria a geração do item com seus trechos `pendente`, em `ordem` 0..n-1.
    /// A ordem sai do índice do rascunho, o que garante a unicidade de
    /// `(geracao, ordem)` que o schema não expressa (seção 7.2).
    /// Recusa item que já tem geração, para nunca deixar uma geração antiga
    /// órfã (0..1 por item, seção 7.3); a troca de voz é da R14.
    /// - Returns: o `id` da geração criada.
    func createGeneration(itemID: UUID, request: GenerationRequest, chunks: [ChunkDraft]) throws -> UUID {
        guard let item = try fetchItem(itemID) else { throw GenerationStoreError.itemNaoEncontrado }
        guard item.geracao == nil else { throw GenerationStoreError.itemJaTemGeracao }
        let generation = GeracaoAudio(
            provedor: request.provedor,
            modelo: request.modelo,
            vozId: request.vozId,
            vozNome: request.vozNome,
            totalTrechos: chunks.count,
            custoEstimadoMin: request.custoEstimadoMin,
            custoEstimadoMax: request.custoEstimadoMax,
            creditosEstimados: request.creditosEstimados,
            agora: clock.now
        )
        modelContext.insert(generation)
        generation.item = item
        for (order, draft) in chunks.enumerated() {
            let chunk = Trecho(
                ordem: order,
                texto: draft.texto,
                inicioCaractere: draft.inicioCaractere,
                fimCaractere: draft.fimCaractere
            )
            modelContext.insert(chunk)
            chunk.geracao = generation
        }
        try modelContext.save()
        return generation.id
    }

    /// Marca um trecho como pronto numa única transação (seção 7.5, R10):
    /// grava arquivo, formato e duração; incrementa `trechosProntos`; soma
    /// `caracteresEnviados` e `duracaoTotalSegundos`; cria um `RegistroGasto`
    /// se o provedor for pago; e conclui a geração quando todos ficam prontos.
    /// Chamar de novo para um trecho já pronto não conta duas vezes.
    /// Trecho pulado (E9) fica com `erroCodigo = "pulado"`, sem gasto e sem
    /// contar caracteres enviados. Na troca de voz (R14), o trecho 0 pronto
    /// substitui a geração antiga do item.
    func markChunkReady(
        trechoID: UUID,
        arquivoAudio: String,
        formato: FormatoAudio,
        duracaoSegundos: Double,
        cost: ChunkCost,
        skipped: Bool = false
    ) throws {
        guard let chunk = try fetchChunk(trechoID) else { throw GenerationStoreError.trechoNaoEncontrado }
        guard let generation = chunk.geracao else { throw GenerationStoreError.geracaoNaoEncontrada }
        guard chunk.status != .pronto else { return }
        let now = clock.now
        // Tudo muda no mesmo contexto e vai num único save: ou grava tudo, ou nada.
        chunk.status = .pronto
        chunk.arquivoAudio = arquivoAudio
        chunk.formato = formato
        chunk.duracaoSegundos = duracaoSegundos
        chunk.erroCodigo = skipped ? GenerationErrorCode.pulado : nil
        generation.trechosProntos += 1
        if !skipped { generation.caracteresEnviados += chunk.texto.count }
        generation.duracaoTotalSegundos += duracaoSegundos
        if generation.provedor.isPaid, !skipped {
            modelContext.insert(RegistroGasto(
                provedor: generation.provedor,
                modelo: generation.modelo,
                caracteres: chunk.texto.count,
                custoEstimadoUsd: cost.usd,
                creditosEstimados: cost.creditos,
                agora: now
            ))
        }
        if generation.trechosProntos >= generation.totalTrechos {
            generation.status = .concluida
            generation.concluidaEm = now
        }
        let replaced = chunk.ordem == 0 ? try completeReplacementIfNeeded(generation) : false
        try modelContext.save()
        if replaced { registry.remove(generationID: generation.id) }
    }

    /// Retomada ao abrir o app (R11): trechos `gerando` voltam para `pendente`
    /// (o app foi encerrado no meio da requisição).
    /// - Returns: os `id`s das gerações `gerando` — e das `pendente`, que a
    ///   pessoa pediu e o app fechou antes de começar —, na ordem em que foram
    ///   pedidas; a fila retoma sozinha. Gerações `pausada` não entram: só
    ///   retomam por ação da pessoa.
    func resumePending() throws -> [UUID] {
        let chunks = try modelContext.fetch(FetchDescriptor<Trecho>())
        for chunk in chunks where chunk.status == .gerando {
            chunk.status = .pendente
        }
        try modelContext.save()
        let generations = try modelContext.fetch(FetchDescriptor<GeracaoAudio>(sortBy: [SortDescriptor(\.iniciadaEm)]))
        return generations.filter { $0.status == .gerando || $0.status == .pendente }.map(\.id)
    }

    /// Registra o gasto de uma amostra de voz de provedor pago (R10,
    /// critério 8.5). A voz do iPhone não gera registro.
    func recordSpend(provedor: Provedor, modelo: String?, caracteres: Int, cost: ChunkCost) throws {
        guard provedor.isPaid else { return }
        modelContext.insert(RegistroGasto(provedor: provedor, modelo: modelo, caracteres: caracteres,
                                          custoEstimadoUsd: cost.usd, creditosEstimados: cost.creditos, agora: clock.now))
        try modelContext.save()
    }

    /// "Remover áudio" (seção 7.4): apaga do disco os arquivos dos trechos e
    /// depois a geração (trechos em cascata). O texto do item permanece.
    func removeAudio(itemID: UUID) throws {
        guard let item = try fetchItem(itemID) else { throw GenerationStoreError.itemNaoEncontrado }
        guard let generation = item.geracao else { return }
        audio.deleteFiles(generation.trechos.compactMap(\.arquivoAudio))
        item.geracao = nil
        modelContext.delete(generation)
        try modelContext.save()
    }

    /// Busca um item pelo `id`.
    func fetchItem(_ id: UUID) throws -> ItemBiblioteca? {
        try modelContext.fetch(FetchDescriptor<ItemBiblioteca>(predicate: #Predicate { $0.id == id })).first
    }

    /// Busca um trecho pelo `id`.
    func fetchChunk(_ id: UUID) throws -> Trecho? {
        try modelContext.fetch(FetchDescriptor<Trecho>(predicate: #Predicate { $0.id == id })).first
    }
}
