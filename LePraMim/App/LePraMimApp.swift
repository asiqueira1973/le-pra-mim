import SwiftUI

/// Ponto de entrada do app Lê pra Mim.
/// No épico 8.0 só abre uma tela vazia; a Biblioteca (T2) entra no épico 8.9.
@main
struct LePraMimApp: App {
    /// Monta a cena principal. Não recebe nada; devolve a janela do app.
    var body: some Scene {
        WindowGroup {
            RootView()
        }
    }
}

/// Tela raiz provisória do esqueleto (épico 8.0). Será trocada pela Biblioteca.
struct RootView: View {
    /// Mostra só o nome do app, para provar que o projeto compila e abre.
    var body: some View {
        NavigationStack {
            Text("Lê pra Mim")
                .font(.largeTitle)
        }
    }
}
