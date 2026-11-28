import Foundation

/// Estado das telas Provedor (T13) e Configurar chave (T14) de um provedor
/// pago (épico 8.5): conectar e remover a chave, catálogo de modelos e vozes,
/// saldo da ElevenLabs e escolha de modelo e voz.
@MainActor
@Observable
final class ProviderSettingsModel {
    let provedor: Provedor
    private let keychain: KeychainStore
    private let catalog: ProviderCatalog
    private let directory: ProviderDirectory
    private let preferences: Preferences
    private let providers: SpeechProviders
    /// Grava o gasto da amostra (R10) — o `GenerationStore.recordSpend` no app.
    private let recordSpend: (@Sendable (Provedor, String?, Int, ChunkCost) async throws -> Void)?
    private let samplePlayer = SamplePlayer()
    /// Gerando a amostra agora.
    private(set) var isGeneratingSample = false
    /// Arquivo da última amostra, apagado quando vem outra.
    private var lastSampleURL: URL?

    /// Chave mascarada (`••••a1B2`), nula sem chave.
    private(set) var maskedKey: String?
    /// Catálogo atual e se veio do cache por falta de rede.
    private(set) var snapshot: CatalogSnapshot?
    private(set) var isOffline = false
    /// Escolhas do provedor (modelo, voz, avançado).
    private(set) var config: ProviderConfig
    /// Validando a chave ou carregando o catálogo.
    private(set) var isBusy = false
    /// Mensagem de erro da seção 15 (E7, E1), para a T14 ou a T13.
    var errorMessage: String?

    /// Cria o estado para o provedor, lendo o que já está gravado.
    init(provedor: Provedor, keychain: KeychainStore = KeychainStore(), catalog: ProviderCatalog = ProviderCatalog(),
         directory: ProviderDirectory = ProviderDirectory(), preferences: Preferences = Preferences(),
         recordSpend: (@Sendable (Provedor, String?, Int, ChunkCost) async throws -> Void)? = nil) {
        self.provedor = provedor
        self.providers = SpeechProviders(keychain: keychain, directory: directory)
        self.recordSpend = recordSpend
        self.keychain = keychain
        self.catalog = catalog
        self.directory = directory
        self.preferences = preferences
        self.config = preferences.config(for: provedor)
        self.maskedKey = keychain.masked(for: provedor)
        self.snapshot = catalog.cached(provedor)
    }

    /// Há chave gravada.
    var isConnected: Bool { maskedKey != nil }

    /// Status à direita na T12: "Conectado" / "Sem chave".
    var statusText: String { isConnected ? "Conectado" : "Sem chave" }

    /// "Lista salva em <data>" quando o catálogo veio do cache sem rede.
    var offlineNote: String? {
        guard isOffline, let savedAt = snapshot?.savedAt else { return nil }
        return "Lista salva em \(savedAt.formatted(date: .numeric, time: .omitted))"
    }

    /// Linha de créditos da ElevenLabs (T13).
    var creditsText: String? { snapshot?.credits?.displayText }

    /// Modelos e vozes para os menus da T13.
    var models: [VoiceModel] { snapshot?.models ?? [] }
    var voices: [Voice] { snapshot?.voices ?? [] }

    /// Voz escolhida como `VoiceSelection`, para a T5/T6 e o provedor padrão.
    var selection: VoiceSelection? {
        guard let voiceID = config.voiceID else { return nil }
        return VoiceSelection(provedor: provedor, modelo: config.modelID, vozId: voiceID, vozNome: config.voiceName ?? voiceID)
    }

    /// "Conectar" (T14): valida a chave na API antes de gravar (tabela 13.4).
    /// Chave recusada mostra E7 e não é gravada; válida vai só para o Keychain,
    /// e o catálogo é carregado com o modelo e a voz padrão (R16).
    /// - Returns: `true` se conectou.
    @discardableResult
    func connect(secret: String) async -> Bool {
        let trimmed = secret.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        isBusy = true
        defer { isBusy = false }
        errorMessage = nil
        do {
            try await directory.validate(provedor, secret: trimmed)
            try keychain.save(trimmed, for: provedor)
            maskedKey = keychain.masked(for: provedor)
        } catch {
            errorMessage = Self.message(for: error, provedor: provedor)
            return false
        }
        await refresh(force: true)
        return true
    }

    /// "Remover chave" (T13, C1): apaga do Keychain e o cache; se o provedor
    /// era o padrão, o padrão volta para a voz do iPhone (critério 8.5).
    func removeKey() {
        keychain.delete(for: provedor)
        catalog.clear(provedor)
        maskedKey = nil
        snapshot = nil
        isOffline = false
        if preferences.defaultVoice?.provedor == provedor {
            preferences.defaultVoice = nil
        }
    }

    /// Carrega modelos e vozes (cache de 24 h; `force` ignora o cache) e
    /// preenche modelo e voz padrão se ainda não houver escolha.
    func refresh(force: Bool = false) async {
        guard let secret = keychain.read(for: provedor) else { return }
        isBusy = true
        defer { isBusy = false }
        let directory = self.directory
        let provedor = self.provedor
        do {
            let result = try await catalog.load(provedor, forceRefresh: force) { date in
                try await directory.fetch(provedor, secret: secret, at: date)
            }
            snapshot = result.snapshot
            isOffline = result.isOffline
            fillDefaults()
        } catch {
            errorMessage = Self.message(for: error, provedor: provedor)
        }
    }

    /// "Gerar amostra" (T13, critério 8.5): sintetiza a frase S1 com o modelo
    /// e a voz escolhidos, toca e registra o gasto como `RegistroGasto` (R10).
    /// - Returns: o arquivo gerado (nulo se falhou; o erro vai para `errorMessage`).
    @discardableResult
    func generateSample(play: Bool = true) async -> URL? {
        guard let voiceID = config.voiceID, !isGeneratingSample else { return nil }
        isGeneratingSample = true
        defer { isGeneratingSample = false }
        errorMessage = nil
        let text = VoiceSampler.sampleText
        let target = FileManager.default.temporaryDirectory.appending(path: "amostra-\(provedor.rawValue)-\(UUID().uuidString)")
        do {
            let provider = try providers.make(provedor, config: config)
            let audio = try await provider.synthesize(text, context: SynthesisContext(
                voiceID: voiceID, model: config.modelID, language: nil, previousText: nil, nextText: nil,
                outputURLWithoutExtension: target
            ))
            let cost = Estimates.gastoDoTrecho(caracteres: text.count, provedor: provedor, modelo: config.modelID)
            try await recordSpend?(provedor, config.modelID, text.count, cost)
            if play { try? samplePlayer.play(audio.fileURL) }
            // Só a última amostra fica no diretório temporário.
            if let previous = lastSampleURL { try? FileManager.default.removeItem(at: previous) }
            lastSampleURL = audio.fileURL
            return audio.fileURL
        } catch {
            errorMessage = Self.message(for: error, provedor: provedor)
            return nil
        }
    }

    /// Escolhe o modelo (menu "Modelo", T13).
    func selectModel(_ modelID: String) {
        config.modelID = modelID
        save()
    }

    /// Escolhe a voz (menu "Voz", T13).
    func selectVoice(_ voice: Voice) {
        config.voiceID = voice.id
        config.voiceName = voice.name
        save()
    }

    /// Grava os ajustes avançados (T15).
    func updateAdvanced(_ change: (inout ProviderConfig) -> Void) {
        change(&config)
        save()
    }

    /// Preenche modelo e voz padrão (R16) se ainda não escolhidos ou se a
    /// escolha sumiu do catálogo.
    private func fillDefaults() {
        if config.modelID == nil || !models.contains(where: { $0.id == config.modelID }) {
            config.modelID = ProviderDirectory.defaultModel(provedor, from: models)?.id
        }
        if config.voiceID == nil || !voices.contains(where: { $0.id == config.voiceID }) {
            let voice = ProviderDirectory.defaultVoice(provedor, from: voices)
            config.voiceID = voice?.id
            config.voiceName = voice?.name
        }
        save()
    }

    /// Grava as escolhas e, se este provedor é o padrão, atualiza o padrão.
    private func save() {
        preferences.setConfig(config, for: provedor)
        if preferences.defaultVoice?.provedor == provedor, let selection {
            preferences.defaultVoice = selection
        }
    }

    /// Mensagem da seção 15 para o erro: E7 (chave recusada), E1 (sem rede), E10 (demais).
    static func message(for error: any Error, provedor: Provedor) -> String {
        ((error as? ProviderError) ?? .instavel).message(provedor: provedor)
    }
}
