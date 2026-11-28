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
struct RootView: View {
    /// Mostra só o nome do app.
    var body: some View {
        NavigationStack {
            Text("Lê pra Mim")
                .font(.largeTitle)
        }
    }
}
