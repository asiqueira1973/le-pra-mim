import XCTest
@testable import LePraMim

/// Teste de fumaça do esqueleto (épico 8.0): prova que o target de teste
/// compila contra o app e que o App Group está configurado.
final class SmokeTests: XCTestCase {
    /// O identificador do App Group segue o padrão `group.<prefixo>.lepramim` (seção 4).
    func testAppGroupIdentifierFollowsConvention() {
        XCTAssertTrue(AppGroup.identifier.hasPrefix("group."))
        XCTAssertTrue(AppGroup.identifier.hasSuffix(".lepramim"))
    }
}
