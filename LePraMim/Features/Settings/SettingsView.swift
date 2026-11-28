import SwiftUI

/// T12 — Ajustes (folha): Voz (provedor padrão e status de cada provedor),
/// Biblioteca (Uso, Armazenamento, Arquivados), Aparência, Reprodução
/// (velocidade padrão) e Sobre (Privacidade, Sobre o Lê pra Mim).
struct SettingsView: View {
    let preferences: Preferences
    let keychain: KeychainStore
    /// Grava o gasto das amostras (R10): `GenerationStore.recordSpend`.
    var generations: GenerationStore?
    /// Serviços do app (Uso, Armazenamento, Arquivados); nulo nas prévias.
    var services: AppServices?
    @State private var appearance: Appearance
    @State private var defaultRate: Double
    @State private var defaultProvider: Provedor
    @State private var refreshID = UUID()
    @Environment(\.dismiss) private var dismiss

    /// Lê o provedor padrão gravado (sem escolha: voz do iPhone).
    init(preferences: Preferences = Preferences(), keychain: KeychainStore = KeychainStore(),
         generations: GenerationStore? = nil, services: AppServices? = nil) {
        self.preferences = preferences
        self.keychain = keychain
        self.generations = generations
        self.services = services
        _appearance = State(initialValue: preferences.appearance)
        _defaultRate = State(initialValue: preferences.defaultRate)
        _defaultProvider = State(initialValue: preferences.defaultVoice?.provedor ?? .vozIphone)
    }

    /// Seção Voz.
    var body: some View {
        NavigationStack {
            List {
                Section("Voz") {
                    Picker("Provedor padrão", selection: $defaultProvider) {
                        ForEach(usableProviders, id: \.self) { provedor in
                            Text(provedor.displayName).tag(provedor)
                        }
                    }
                    .pickerStyle(.menu)
                    // Valor em cinza: o laranja fica para progresso e estado ativo (seção 16).
                    .tint(Color.secondary)
                    NavigationLink(Provedor.vozIphone.displayName) {
                        IphoneVoicesView(preferences: preferences)
                    }
                    ForEach(paidProviders, id: \.self) { provedor in
                        NavigationLink {
                            ProviderView(model: ProviderSettingsModel(
                                provedor: provedor, keychain: keychain, preferences: preferences,
                                recordSpend: recorder
                            ))
                                .onDisappear { refreshID = UUID() }
                        } label: {
                            LabeledContent(provedor.displayName, value: keychain.hasKey(for: provedor) ? "Conectado" : "Sem chave")
                        }
                    }
                }
                .id(refreshID)
                if let services {
                    Section("Biblioteca") {
                        NavigationLink("Uso") { UsageView(services: services) }
                        NavigationLink("Armazenamento") { StorageView(services: services) }
                        NavigationLink("Arquivados") { ArchivedView(services: services) }
                    }
                }
                Section("Aparência") {
                    Picker("Aparência", selection: $appearance) {
                        ForEach(Appearance.allCases) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.menu)
                    .tint(Color.secondary)
                }
                Section("Reprodução") {
                    Picker("Velocidade padrão", selection: $defaultRate) {
                        ForEach(PlayerController.rates, id: \.self) { Text(PlayerView.rateLabel($0)).tag($0) }
                    }
                    .pickerStyle(.menu)
                    .tint(Color.secondary)
                }
                Section("Sobre") {
                    NavigationLink("Privacidade") { PrivacyView() }
                    NavigationLink("Sobre o Lê pra Mim") { AboutView() }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Ajustes")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Fechar") { dismiss() }
                }
            }
            .onChange(of: defaultProvider) { _, provedor in setDefault(provedor) }
            .onChange(of: appearance) { _, value in
                preferences.appearance = value
                services?.appearanceChanged()
            }
            .onChange(of: defaultRate) { _, value in preferences.defaultRate = value }
            .onAppear { defaultProvider = preferences.defaultVoice?.provedor ?? .vozIphone }
        }
    }

    /// Registro de gasto das amostras no `GenerationStore`, se houver.
    private var recorder: (@Sendable (Provedor, String?, Int, ChunkCost) async throws -> Void)? {
        guard let generations else { return nil }
        return { provedor, modelo, caracteres, cost in
            try await generations.recordSpend(provedor: provedor, modelo: modelo, caracteres: caracteres, cost: cost)
        }
    }

    /// Provedores que podem ser o padrão: voz do iPhone e os conectados.
    private var usableProviders: [Provedor] {
        _ = refreshID
        return ProviderAvailability.listed.filter { ProviderAvailability.isUsable($0, keys: keychain) }
    }

    /// Provedores pagos exibidos (OpenAI só com a flag, P1).
    private var paidProviders: [Provedor] {
        ProviderAvailability.listed.filter { $0 != .vozIphone }
    }

    /// Grava o provedor padrão com o modelo e a voz escolhidos para ele.
    private func setDefault(_ provedor: Provedor) {
        guard (preferences.defaultVoice?.provedor ?? .vozIphone) != provedor else { return }
        if provedor == .vozIphone {
            preferences.defaultVoice = nil
            return
        }
        var config = preferences.config(for: provedor)
        // Provedor conectado ainda sem voz escolhida: usa o padrão do catálogo (R16).
        if config.voiceID == nil, let cached = ProviderCatalog().cached(provedor) {
            config.modelID = config.modelID ?? ProviderDirectory.defaultModel(provedor, from: cached.models)?.id
            let voice = ProviderDirectory.defaultVoice(provedor, from: cached.voices)
            config.voiceID = voice?.id
            config.voiceName = voice?.name
            preferences.setConfig(config, for: provedor)
        }
        guard let voiceID = config.voiceID else {
            // Sem catálogo ainda: o menu volta para o padrão atual.
            defaultProvider = preferences.defaultVoice?.provedor ?? .vozIphone
            return
        }
        preferences.defaultVoice = VoiceSelection(provedor: provedor, modelo: config.modelID, vozId: voiceID,
                                                  vozNome: config.voiceName ?? voiceID)
    }
}
