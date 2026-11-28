import Foundation
import SwiftData

/// Retrato de uma geração para a fila (sem objetos do SwiftData, que não
/// atravessam atores).
struct GenerationInfo: Sendable, Equatable {
    let id: UUID
    /// Item dono, ou o que a geração vai substituir (R14).
    let itemID: UUID?
    let title: String
    let language: String?
    let provedor: Provedor
    let modelo: String?
    let vozId: String
    let status: StatusGeracao
    let total: Int
    let ready: Int
}

/// Um trecho a gerar, com o texto dos vizinhos para a continuidade (R19).
struct ChunkJob: Sendable, Equatable {
    let id: UUID
    let order: Int
    let text: String
    let previousText: String?
    let nextText: String?
}

/// Transições de estado das seções 12.1 e 12.2, todas no `GenerationStore`
/// (seção 7.5): a fila e as telas nunca mudam status diretamente.
extension GenerationStore {
    /// Retrato da geração, ou nulo se ela não existe mais.
    func info(_ generationID: UUID) throws -> GenerationInfo? {
        guard let generation = try fetchGeneration(generationID) else { return nil }
        let item = try generation.item ?? registry.itemID(forGeneration: generationID).flatMap(fetchItem)
        return GenerationInfo(
            id: generation.id, itemID: item?.id, title: item?.titulo ?? "", language: item?.idioma,
            provedor: generation.provedor, modelo: generation.modelo, vozId: generation.vozId,
            status: generation.status, total: generation.totalTrechos, ready: generation.trechosProntos
        )
    }

    /// Trechos `pendente` em ordem, com o texto dos vizinhos (R19).
    func pendingJobs(_ generationID: UUID) throws -> [ChunkJob] {
        guard let generation = try fetchGeneration(generationID) else { return [] }
        let ordered = generation.trechos.sorted { $0.ordem < $1.ordem }
        return ordered.enumerated().compactMap { index, chunk in
            guard chunk.status == .pendente else { return nil }
            return ChunkJob(
                id: chunk.id, order: chunk.ordem, text: chunk.texto,
                previousText: index > 0 ? ordered[index - 1].texto : nil,
                nextText: index + 1 < ordered.count ? ordered[index + 1].texto : nil
            )
        }
    }

    /// pendente/pausada → gerando (12.1, a fila liberou). Limpa o erro anterior.
    func setGenerating(_ generationID: UUID) throws {
        guard let generation = try fetchGeneration(generationID), generation.status != .concluida else { return }
        generation.status = .gerando
        generation.erroCodigo = nil
        generation.erroMensagem = nil
        try modelContext.save()
    }

    /// Trecho pendente → gerando (12.2, requisição enviada).
    func markChunkGenerating(_ trechoID: UUID) throws {
        guard let chunk = try fetchChunk(trechoID), chunk.status == .pendente else { return }
        chunk.status = .gerando
        try modelContext.save()
    }

    /// Soma uma tentativa ao trecho (R8).
    func incrementAttempts(_ trechoID: UUID) throws {
        guard let chunk = try fetchChunk(trechoID) else { return }
        chunk.tentativas += 1
        try modelContext.save()
    }

    /// Trecho gerando → pendente (12.2): pausa pela pessoa ou app encerrado
    /// antes de a requisição terminar.
    func returnChunkToPending(_ trechoID: UUID) throws {
        guard let chunk = try fetchChunk(trechoID), chunk.status == .gerando else { return }
        chunk.status = .pendente
        try modelContext.save()
    }

    /// Pausa a geração (12.1). Por erro, o trecho fica `falhou` com o código
    /// (R8: tentativas esgotadas, texto recusado, sem internet, modelo).
    /// Pela pessoa, sem erro.
    /// Só sai de `pendente` ou `gerando` (12.1): `falhou` não vira `pausada`.
    func pause(_ generationID: UUID, failedChunk: UUID? = nil, code: String? = nil, message: String? = nil) throws {
        guard let generation = try fetchGeneration(generationID),
              generation.status == .pendente || generation.status == .gerando else { return }
        if let failedChunk, let chunk = try fetchChunk(failedChunk) {
            chunk.status = .falhou
            chunk.erroCodigo = code
        }
        generation.status = .pausada
        generation.erroCodigo = code
        generation.erroMensagem = message
        try modelContext.save()
    }

    /// Falha a geração inteira (12.1: 401/403, R8). Trechos em andamento viram `falhou`.
    func fail(_ generationID: UUID, code: String, message: String) throws {
        guard let generation = try fetchGeneration(generationID), generation.status != .concluida else { return }
        for chunk in generation.trechos where chunk.status == .gerando {
            chunk.status = .falhou
            chunk.erroCodigo = code
        }
        generation.status = .falhou
        generation.erroCodigo = code
        generation.erroMensagem = message
        try modelContext.save()
    }

    /// "Retomar"/"Tentar de novo" (12.1): pausada ou falhou → gerando; trechos
    /// `falhou` e `gerando` voltam a `pendente` (12.2).
    func resume(_ generationID: UUID) throws {
        guard let generation = try fetchGeneration(generationID),
              generation.status == .pausada || generation.status == .falhou else { return }
        for chunk in generation.trechos where chunk.status == .falhou || chunk.status == .gerando {
            chunk.status = .pendente
            chunk.erroCodigo = nil
        }
        generation.status = .gerando
        generation.erroCodigo = nil
        generation.erroMensagem = nil
        try modelContext.save()
    }

    /// "Cancelar" (12.1, C3): apaga do disco os arquivos já gerados e remove a
    /// geração e os trechos. O item fica só com texto (ou com a geração antiga,
    /// se era uma troca de voz que não chegou ao trecho 0).
    func cancel(_ generationID: UUID) throws {
        guard let generation = try fetchGeneration(generationID), generation.status != .concluida else { return }
        generation.status = .cancelada
        audio.deleteFiles(generation.trechos.compactMap(\.arquivoAudio))
        if generation.item?.geracao?.id == generationID { generation.item?.geracao = nil }
        registry.remove(generationID: generationID)
        modelContext.delete(generation)
        try modelContext.save()
    }

    /// "Pular trecho" (E9): grava 0,5 s de silêncio no lugar do trecho recusado
    /// e o marca pronto como pulado (seção 15, nota sobre E9).
    func skipChunk(_ trechoID: UUID) throws {
        guard let chunk = try fetchChunk(trechoID), let generation = chunk.geracao, chunk.status != .pronto else { return }
        let relative = AudioStorage.relativePath(generationID: generation.id, order: chunk.ordem, format: .m4a)
        let duration = try SilenceWriter.write(seconds: 0.5, to: audio.url(for: relative))
        chunk.status = .gerando
        try markChunkReady(trechoID: trechoID, arquivoAudio: relative, formato: .m4a, duracaoSegundos: duration,
                           cost: .free, skipped: true)
    }

    /// "Gerar de novo com outra voz" (R14): cria a geração nova sem item; o
    /// vínculo fica no `ReplacementRegistry` até o trecho 0 ficar pronto.
    /// - Returns: o id da geração nova.
    func createReplacementGeneration(itemID: UUID, request: GenerationRequest, chunks: [ChunkDraft]) throws -> UUID {
        guard try fetchItem(itemID) != nil else { throw GenerationStoreError.itemNaoEncontrado }
        let generation = GeracaoAudio(
            provedor: request.provedor, modelo: request.modelo, vozId: request.vozId, vozNome: request.vozNome,
            totalTrechos: chunks.count, custoEstimadoMin: request.custoEstimadoMin,
            custoEstimadoMax: request.custoEstimadoMax, creditosEstimados: request.creditosEstimados, agora: clock.now
        )
        modelContext.insert(generation)
        for (order, draft) in chunks.enumerated() {
            let chunk = Trecho(ordem: order, texto: draft.texto, inicioCaractere: draft.inicioCaractere,
                               fimCaractere: draft.fimCaractere)
            modelContext.insert(chunk)
            chunk.geracao = generation
        }
        try modelContext.save()
        registry.register(generationID: generation.id, itemID: itemID)
        return generation.id
    }

    /// R14: no trecho 0 da geração nova, apaga a antiga e seus arquivos, liga a
    /// nova ao item e volta a posição de escuta a 0. Chamado dentro do
    /// `markChunkReady`, no mesmo save; o registro da troca só é apagado
    /// depois do save (quem chama), para um encerramento no meio não deixar a
    /// geração nova parecer órfã.
    /// - Returns: `true` se a troca foi feita.
    @discardableResult
    func completeReplacementIfNeeded(_ generation: GeracaoAudio) throws -> Bool {
        guard generation.item == nil, let itemID = registry.itemID(forGeneration: generation.id),
              let item = try fetchItem(itemID) else { return false }
        if let old = item.geracao {
            audio.deleteFiles(old.trechos.compactMap(\.arquivoAudio))
            item.geracao = nil
            modelContext.delete(old)
        }
        item.geracao = generation
        item.posicaoSegundos = 0
        return true
    }

    /// Na abertura: apaga gerações sem item que não são troca de voz
    /// registrada (sobras de falha) e trocas cujo item sumiu.
    /// - Returns: quantas gerações órfãs foram removidas.
    @discardableResult
    func removeOrphanGenerations() throws -> Int {
        let pending = Set(registry.pendingGenerations)
        var removed = 0
        for generation in try modelContext.fetch(FetchDescriptor<GeracaoAudio>()) where generation.item == nil {
            let itemExists = try registry.itemID(forGeneration: generation.id).flatMap(fetchItem) != nil
            guard !pending.contains(generation.id) || !itemExists else { continue }
            audio.deleteFiles(generation.trechos.compactMap(\.arquivoAudio))
            registry.remove(generationID: generation.id)
            modelContext.delete(generation)
            removed += 1
        }
        try modelContext.save()
        return removed
    }

    /// Busca uma geração pelo `id`.
    func fetchGeneration(_ id: UUID) throws -> GeracaoAudio? {
        try modelContext.fetch(FetchDescriptor<GeracaoAudio>(predicate: #Predicate { $0.id == id })).first
    }
}

/// Retrato do item para o player (T10/T11): metadados, posição e trechos.
struct PlayerSnapshot: Sendable, Equatable {
    let itemID: UUID
    let title: String
    /// Domínio ou nome do arquivo ("fonte" da T10).
    let source: String?
    let urlOrigem: String?
    let cover: Data?
    /// Origem, idioma e data de entrada do item (detalhes da importação, T8).
    var origem: OrigemItem = .link
    var idioma: String?
    var createdAt = Date()
    let position: Double
    let state: EstadoLeitura
    let totalCharacters: Int
    let generation: GenerationInfo?
    let errorCode: String?
    let errorMessage: String?
    /// Trecho recusado (E9), para "Ver trecho"/"Pular trecho".
    let failedChunk: (id: UUID, text: String)?
    let chunks: [TimelineChunk]
    /// Há uma troca de voz em andamento (R14): o player espera a voz nova.
    var replacing = false

    static func == (lhs: Self, rhs: Self) -> Bool {
        lhs.itemID == rhs.itemID && lhs.generation == rhs.generation && lhs.chunks == rhs.chunks
            && lhs.errorCode == rhs.errorCode && lhs.position == rhs.position && lhs.state == rhs.state
            && lhs.replacing == rhs.replacing
    }
}

extension GenerationStore {
    /// Retrato do item e da geração atual dele para o player. Lido aqui porque
    /// este contexto é o que a fila atualiza a cada trecho.
    func playerSnapshot(itemID: UUID) throws -> PlayerSnapshot? {
        guard let item = try fetchItem(itemID) else { return nil }
        let generation = item.geracao
        let chunks = (generation?.trechos ?? []).sorted { $0.ordem < $1.ordem }.map { chunk in
            TimelineChunk(
                id: chunk.id, order: chunk.ordem, text: chunk.texto,
                duration: chunk.status == .pronto ? chunk.duracaoSegundos : nil,
                fileURL: chunk.status == .pronto ? chunk.arquivoAudio.map(audio.url(for:)) : nil,
                skipped: chunk.erroCodigo == GenerationErrorCode.pulado
            )
        }
        let failed = generation?.trechos.first { $0.status == .falhou }
        var snapshot = PlayerSnapshot(
            itemID: item.id, title: item.titulo, source: item.dominio ?? item.nomeArquivo, urlOrigem: item.urlOrigem,
            cover: item.imagemCapa, origem: item.origem, idioma: item.idioma, createdAt: item.criadoEm,
            position: item.posicaoSegundos, state: item.estadoLeitura,
            totalCharacters: item.contagemCaracteres, generation: try generation.flatMap { try info($0.id) },
            errorCode: generation?.erroCodigo, errorMessage: generation?.erroMensagem,
            failedChunk: failed.map { ($0.id, $0.texto) }, chunks: chunks
        )
        snapshot.replacing = try isBeingReplaced(itemID)
        return snapshot
    }

    /// O item tem uma troca de voz ainda gerando ou na fila (R14). Troca
    /// pausada por erro ou cancelada não conta: a voz antiga volta a tocar.
    func isBeingReplaced(_ itemID: UUID) throws -> Bool {
        for generationID in registry.pendingGenerations where registry.itemID(forGeneration: generationID) == itemID {
            let descriptor = FetchDescriptor<GeracaoAudio>(predicate: #Predicate { $0.id == generationID })
            if let generation = try modelContext.fetch(descriptor).first,
               generation.item == nil, generation.status == .gerando || generation.status == .pendente {
                return true
            }
        }
        return false
    }
}

extension GenerationStore {
    /// "Remover todos os áudios" (T18, C4): apaga a geração de todos os itens e
    /// os arquivos; os textos continuam na biblioteca. Quem chama cancela antes
    /// a geração em andamento na fila.
    /// - Returns: quantos itens perderam o áudio.
    @discardableResult
    func removeAllAudio() throws -> Int {
        let generations = try modelContext.fetch(FetchDescriptor<GeracaoAudio>())
        for generation in generations {
            audio.deleteFiles(generation.trechos.compactMap(\.arquivoAudio))
            generation.item?.geracao = nil
            registry.remove(generationID: generation.id)
            modelContext.delete(generation)
        }
        try modelContext.save()
        return generations.count
    }

    /// Dados da tela Uso (T17): sessões e registros de gasto.
    func usageData() throws -> (sessions: [(day: Date, seconds: Double)],
                                spends: [(provedor: Provedor, usd: Double?, credits: Int?, date: Date)]) {
        let sessions = try modelContext.fetch(FetchDescriptor<SessaoEscuta>()).map { ($0.dia, $0.segundosOuvidos) }
        let spends = try modelContext.fetch(FetchDescriptor<RegistroGasto>())
            .map { ($0.provedor, $0.custoEstimadoUsd, $0.creditosEstimados, $0.criadoEm) }
        return (sessions, spends)
    }

    /// Quantos itens têm áudio (T18).
    func itemsWithAudioCount() throws -> Int {
        try modelContext.fetch(FetchDescriptor<ItemBiblioteca>()).filter { $0.geracao != nil }.count
    }
}

extension GenerationStore {
    /// Gerações do item que ainda não terminaram: a atual (se não concluída) e
    /// a troca de voz em andamento (R14), que ainda não está ligada ao item.
    func unfinishedGenerations(of itemID: UUID) throws -> [UUID] {
        var ids: [UUID] = []
        if let current = try fetchItem(itemID)?.geracao, current.status != .concluida { ids.append(current.id) }
        for generationID in registry.pendingGenerations where registry.itemID(forGeneration: generationID) == itemID {
            if let generation = try fetchGeneration(generationID), generation.status != .concluida { ids.append(generationID) }
        }
        return ids
    }
}
