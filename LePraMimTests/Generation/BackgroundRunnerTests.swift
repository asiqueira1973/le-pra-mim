import XCTest
@testable import LePraMim

/// Achado do verificador: recomeçar a mesma geração (pausa → retomar) não
/// pode registrar de novo o mesmo identificador no `BGTaskScheduler`, o que
/// derruba o app no iOS 26.
@MainActor
final class BackgroundRunnerTests: XCTestCase {
    /// Começar, terminar e recomeçar a mesma geração duas vezes não derruba.
    func testRestartingSameGenerationDoesNotReRegister() {
        let runner = BackgroundRunner()
        let info = GenerationInfo(id: UUID(), itemID: UUID(), title: "Dom Casmurro", language: "pt", provedor: .vozIphone,
                                  modelo: nil, vozId: "v", status: .gerando, total: 12, ready: 1)
        runner.begin(info)
        runner.update(info)
        runner.end(success: false)
        runner.begin(info)
        runner.end(success: false)
        runner.begin(info)
        runner.end()
    }
}
