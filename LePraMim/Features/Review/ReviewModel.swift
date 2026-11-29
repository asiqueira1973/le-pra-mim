import Foundation

/// Estado da tela Revisar e salvar (T5, épico 8.3): o documento importado, a
/// voz escolhida e as estimativas de duração (R6) e custo (R9), recalculadas
/// sempre que o texto ou a voz mudam.
@MainActor
@Observable
final class ReviewModel {
    /// De onde veio a revisão.
    enum Mode: Equatable {
        /// Importação nova (T3/T4/Share): "Salvar" cria o item.
        case new
        /// Item já salvo, sem áudio (tocar na Biblioteca): "Salvar" grava o texto.
        case existing(UUID)
        /// "Gerar de novo com outra voz" (R14): só voz, custo e "Criar áudio".
        case regenerate(UUID)
    }

    let mode: Mode
    /// Data de entrada do item (T8); agora, para importação nova.
    var importedAt = Date()
    /// Documento em revisão; o texto muda pela tela Editar texto (T7).
    private(set) var document: ImportedDocument
    /// Voz escolhida na T6.
    var voice: VoiceSelection
    /// Saldo de créditos da ElevenLabs, do catálogo salvo nos Ajustes (R9).
    var saldoCreditos: Int? {
        voice.provedor == .elevenlabs ? catalog.cached(.elevenlabs)?.credits?.remaining : nil
    }
    private let catalog: ProviderCatalog
    /// "Criar áudio" em andamento: o botão fica desativado e um segundo toque
    /// não cria outro item.
    private(set) var isCreatingAudio = false
    private let keys: any KeyAvailability
    private let clock: any AppClock
    private let preferences: Preferences

    /// Começa com a voz padrão utilizável (voz do iPhone sem chave).
    init(document: ImportedDocument, mode: Mode = .new, voice: VoiceSelection? = nil,
         keys: any KeyAvailability = KeychainStore(), preferences: Preferences = Preferences(),
         clock: any AppClock = SystemClock(), catalog: ProviderCatalog = ProviderCatalog()) {
        self.document = document
        self.mode = mode
        self.catalog = catalog
        self.keys = keys
        self.clock = clock
        self.preferences = preferences
        self.voice = voice ?? ProviderAvailability.initialVoice(preferences: preferences, keys: keys, language: document.idioma)
    }

    /// Caracteres do texto atual.
    var characterCount: Int { document.texto.count }

    /// Duração estimada ("3 min", R6).
    var durationText: String { Estimates.duracaoTexto(caracteres: characterCount) }

    /// Linha abaixo do título: "3 min · alexandresiqueira.substack.com" ou o nome do arquivo.
    var subtitle: String {
        [durationText, document.dominio ?? document.nomeArquivo].compactMap { $0 }.joined(separator: " · ")
    }

    /// Custo estimado com a voz atual (R9).
    var cost: CostEstimate {
        Estimates.custo(caracteres: characterCount, provedor: voice.provedor, modelo: voice.modelo, em: clock.now)
    }

    /// Texto da linha "Custo estimado": "Grátis", "~US$ 0,03–0,05" ou créditos.
    var costText: String { Estimates.custoTexto(cost, saldoCreditos: saldoCreditos) }

    /// Há texto útil para salvar (R2: mínimo 1 caractere).
    var canSave: Bool { document.texto.contains { !$0.isWhitespace } }

    /// A-CUSTO: provedor pago com mais de 30.000 caracteres (R2, critério 8.3).
    var needsLongTextWarning: Bool {
        voice.provedor.isPaid && characterCount > TextLimits.longTextCostWarning
    }

    /// Mensagem do aviso A-CUSTO com a faixa de custo (seção 15). Sem o "~"
    /// da linha de custo: a frase já diz "cerca de".
    var longTextWarningMessage: String {
        let faixa = Estimates.faixaTexto(cost).map { String($0.drop { $0 == "~" }) }
            ?? String(Estimates.custoTexto(cost).drop { $0 == "≈" || $0 == " " })
        return "Este texto é longo e deve custar cerca de \(faixa). Quer criar o áudio mesmo assim?"
    }

    /// Provedores da T6 e se cada um pode ser escolhido agora (critério 8.3).
    var providers: [(provedor: Provedor, usable: Bool)] {
        ProviderAvailability.listed.map { ($0, ProviderAvailability.isUsable($0, keys: keys)) }
    }

    /// Vozes de um provedor pago conectado (do catálogo salvo, R16) e o modelo
    /// escolhido para ele, para a T6.
    func paidVoices(for provedor: Provedor, catalog: ProviderCatalog = ProviderCatalog()) -> (model: String?, voices: [Voice]) {
        (preferences.config(for: provedor).modelID, catalog.cached(provedor)?.voices ?? [])
    }

    /// Troca o texto (T7). A contagem, a duração e o custo se recalculam na hora;
    /// `contagemCaracteres` é recalculada de novo ao salvar (seção 7.5).
    func updateText(_ text: String) {
        document.texto = text
    }

    /// Troca a voz, se o provedor for utilizável.
    func selectVoice(_ selection: VoiceSelection) {
        guard ProviderAvailability.isUsable(selection.provedor, keys: keys) else { return }
        voice = selection
    }

    /// Revisão de um item já salvo (Biblioteca): sem áudio, ou para gerar de
    /// novo com outra voz (R14).
    convenience init(item: ItemBiblioteca, regenerate: Bool, keys: any KeyAvailability = KeychainStore(),
                     preferences: Preferences = Preferences()) {
        let document = ImportedDocument(
            titulo: item.titulo, autor: item.autor, texto: item.texto, origem: item.origem, urlOrigem: item.urlOrigem,
            dominio: item.dominio, nomeArquivo: item.nomeArquivo, tipoDocumento: item.tipoDocumento,
            idioma: item.idioma, imagemCapa: item.imagemCapa
        )
        self.init(document: document, mode: regenerate ? .regenerate(item.id) : .existing(item.id),
                  keys: keys, preferences: preferences)
        importedAt = item.criadoEm
    }

    /// "Salvar": item novo é criado só com texto, sem geração (critério 8.3);
    /// item já salvo tem o texto atualizado (contagem recalculada).
    /// - Returns: o item salvo.
    @discardableResult
    func save(using library: LibraryRepository) throws -> ItemBiblioteca {
        switch mode {
        case .new:
            let item = document.makeItem(agora: clock.now)
            try library.save(item)
            return item
        case .existing(let id), .regenerate(let id):
            guard let item = try library.item(id: id) else { throw GenerationStoreError.itemNaoEncontrado }
            if case .existing = mode, item.texto != document.texto {
                item.texto = document.texto
                try library.save(item)
            }
            return item
        }
    }

    /// "Criar áudio": salva o item, fatia o texto (R5) e cria a geração com a
    /// voz e o custo estimado (critério 8.3). Quem chama abre o player em
    /// "Preparando". O aviso A-CUSTO é mostrado antes, pela tela.
    /// Se a geração não puder ser criada, desfaz o item salvo (nada de item sem
    /// geração por erro); um segundo toque enquanto o primeiro roda é ignorado.
    /// - Returns: o id do item e da geração criados, ou nulo se já havia uma
    ///   criação em andamento.
    func createAudio(library: LibraryRepository, generations: any GenerationCreating) async throws -> (item: UUID, generation: UUID)? {
        guard !isCreatingAudio else { return nil }
        isCreatingAudio = true
        defer { isCreatingAudio = false }
        let item = try save(using: library)
        let estimate = cost
        let request = GenerationRequest(
            provedor: voice.provedor, modelo: voice.modelo, vozId: voice.vozId, vozNome: voice.vozNome,
            custoEstimadoMin: estimate.usdMin, custoEstimadoMax: estimate.usdMax, creditosEstimados: estimate.creditos
        )
        let chunks = Chunker.chunk(item.texto, limit: voice.provedor.chunkLimit)
        do {
            let generationID: UUID
            if case .regenerate = mode {
                generationID = try await generations.createReplacementGeneration(itemID: item.id, request: request, chunks: chunks)
            } else {
                generationID = try await generations.createGeneration(itemID: item.id, request: request, chunks: chunks)
            }
            // A voz usada vira a sugestão do próximo texto (R26).
            preferences.defaultVoice = voice
            return (item.id, generationID)
        } catch {
            // Só o item recém-criado é desfeito; item que já existia fica.
            if mode == .new { try? library.delete(item) }
            throw error
        }
    }
}
