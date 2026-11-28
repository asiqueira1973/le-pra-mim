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

/// Tela raiz provisória (épico 8.0). Será trocada pela Biblioteca no 8.9.
/// Já mostra o mini player (T11) e abre o player (T10).
/// Em DEBUG, `-demoScreen <review|iphoneVoices|settings|provider>` abre a T5, T16, T12 ou T13, com o conteúdo de demonstração,
/// para conferir a tela no simulador (seção 22.1).
struct RootView: View {
    @Environment(AppServices.self) private var services
    @State private var demoReview: ReviewModel?
    @State private var showPlayer = false
    @State private var demoIphoneVoices = false
    @State private var demoSettings = false
    @State private var demoProvider = false

    /// Mostra o nome do app e, no modo de demonstração, a folha pedida.
    var body: some View {
        NavigationStack {
            Text("Lê pra Mim")
                .font(.largeTitle)
        }
        .safeAreaInset(edge: .bottom) {
            if services.player.snapshot != nil {
                MiniPlayerView(player: services.player) { showPlayer = true }
            }
        }
        .fullScreenCover(isPresented: $showPlayer) {
            PlayerView(player: services.player, services: services)
        }
        .sheet(item: $demoReview) { model in
            ReviewView(model: model, library: services.library, generations: services.generations,
                       enqueue: { await services.enqueue($0) }, onFinish: { _ in demoReview = nil },
                       onAudioCreated: { itemID in openPlayer(itemID) })
        }
        .sheet(isPresented: $demoIphoneVoices) {
            NavigationStack { IphoneVoicesView() }
        }
        .sheet(isPresented: $demoSettings) { SettingsView(generations: services.generations) }
        .sheet(isPresented: $demoProvider) {
            NavigationStack { ProviderView(model: ProviderSettingsModel(provedor: .gemini)) }
        }
        .task {
            #if DEBUG
            switch DemoScreen.requested {
            case "review": demoReview = ReviewModel(document: DemoContent.domCasmurro)
            case "iphoneVoices": demoIphoneVoices = true
            case "settings": demoSettings = true
            case "player": await startDemoPlayback()
            case "provider": demoProvider = true
            default: break
            }
            #endif
        }
    }
}

extension RootView {
    /// Fecha a revisão e abre o player do item (T10).
    func openPlayer(_ itemID: UUID) {
        demoReview = nil
        Task {
            await services.player.load(itemID: itemID)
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
