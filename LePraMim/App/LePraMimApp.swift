import SwiftData
import SwiftUI

/// Ponto de entrada do app Lê pra Mim.
/// Monta os serviços uma vez e processa a caixa de entrada da Share Extension
/// sempre que o app fica ativo (R4). A Biblioteca (T2) entra no épico 8.9.
@main
struct LePraMimApp: App {
    @State private var services = AppServices()
    @Environment(\.scenePhase) private var scenePhase

    /// Cena principal; reage à mudança de fase para processar a caixa de entrada.
    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(services)
                .modelContainer(services.container)
        }
        .onChange(of: scenePhase, initial: true) { _, phase in
            guard phase == .active else { return }
            Task { await services.appDidBecomeActive() }
        }
    }
}

/// Raiz do app: a Biblioteca (T2), com a aparência escolhida nos Ajustes.
/// Em DEBUG, `-demoScreen <review|iphoneVoices|settings|provider|player|batch|welcome>`
/// abre uma tela direto, com o conteúdo de demonstração (seção 22.1).
struct RootView: View {
    @Environment(AppServices.self) private var services
    @State private var demoReview: ReviewModel?
    @State private var demoIphoneVoices = false
    @State private var demoSettings = false
    @State private var demoProvider = false
    @State private var showPlayer = false
    @State private var showWelcome = false
    @State private var demoBatch: LinkList?

    /// Biblioteca e folhas de demonstração; boas-vindas no primeiro uso (T1).
    var body: some View {
        LibraryView(services: services)
            .preferredColorScheme(Self.scheme(services.appearance))
            .fullScreenCover(isPresented: $showWelcome) {
                OnboardingView {
                    services.preferences.onboardingSeen = true
                    showWelcome = false
                }
                .preferredColorScheme(Self.scheme(services.appearance))
            }
            .sheet(item: $demoReview) { model in
                ReviewView(model: model, library: services.library, generations: services.generations,
                           enqueue: { await services.enqueue($0) }, onFinish: { _ in demoReview = nil },
                           onAudioCreated: { itemID in openPlayer(itemID) })
            }
            .sheet(isPresented: $demoIphoneVoices) {
                NavigationStack { IphoneVoicesView() }
            }
            .sheet(isPresented: $demoSettings) { SettingsView(generations: services.generations, services: services) }
            .sheet(isPresented: $demoProvider) {
                NavigationStack { ProviderView(model: ProviderSettingsModel(provedor: .gemini)) }
            }
            .fullScreenCover(isPresented: $showPlayer) {
                PlayerView(player: services.player, services: services)
            }
            .sheet(item: $demoBatch) { list in
                BatchImportView(list: list, importer: BatchImporter(repository: services.library, badges: services.badges)) {
                    demoBatch = nil
                }
            }
            .task {
                showWelcome = Self.shouldShowWelcome(services.preferences)
                #if DEBUG
                switch DemoScreen.requested {
                case "review": demoReview = ReviewModel(document: DemoContent.domCasmurro)
                case "iphoneVoices": demoIphoneVoices = true
                case "settings": demoSettings = true
                case "provider": demoProvider = true
                case "player": await startDemoPlayback()
                case "batch":
                    let text = (1...24).map { "https://exemplo.com.br/artigo-\($0)" }.joined(separator: "\n")
                    demoBatch = LinkListParser.parse(text, existing: ["https://exemplo.com.br/artigo-3"], isCSV: false)
                default: break
                }
                #endif
            }
    }

    /// Boas-vindas só no primeiro uso (critério 8.10). Nos modos de
    /// demonstração, só com `-demoScreen welcome`.
    static func shouldShowWelcome(_ preferences: Preferences) -> Bool {
        #if DEBUG
        if DemoScreen.requested == "welcome" { return true }
        if AppServices.isDemoMode || AppServices.isDemoScreen { return false }
        #endif
        return !preferences.onboardingSeen
    }

    /// Aparência → esquema de cor (nulo = sistema).
    static func scheme(_ appearance: Appearance) -> ColorScheme? {
        switch appearance {
        case .sistema: nil
        case .claro: .light
        case .escuro: .dark
        }
    }

    /// Fecha a revisão de demonstração e abre o player do item (T10).
    func openPlayer(_ itemID: UUID) {
        demoReview = nil
        Task {
            await services.openInPlayer(itemID)
            showPlayer = true
        }
    }

    /// `-demoScreen player` (só DEBUG): cria o item de demonstração (A13),
    /// gera com a voz do iPhone e abre o player.
    func startDemoPlayback() async {
        let model = ReviewModel(document: DemoContent.domCasmurro, keys: NoKeys())
        guard let created = try? await model.createAudio(library: services.library, generations: services.generations) else {
            return
        }
        await services.enqueue(created.generation)
        openPlayer(created.item)
    }
}

#if DEBUG
/// Atalho de desenvolvimento: `-demoScreen <nome>` abre uma tela direto.
enum DemoScreen {
    /// Nome da tela pedida na linha de comando, se houver.
    static var requested: String? {
        let arguments = ProcessInfo.processInfo.arguments
        guard let index = arguments.firstIndex(of: "-demoScreen"), index + 1 < arguments.count else { return nil }
        return arguments[index + 1]
    }
}
#endif

/// Permite usar o modelo da T5 como item de `.sheet(item:)`.
extension ReviewModel: Identifiable {}

/// Permite usar a lista de links como item de `.sheet(item:)` (demonstração).
extension LinkList: Identifiable {
    var id: Int { links.map(\.absoluteString).joined().hashValue }
}
