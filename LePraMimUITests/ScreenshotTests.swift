import XCTest

/// Gera as telas do README e da loja (spec, seção 22.2).
/// No épico 8.0 só abre o app; as 6 telas entram no épico 8.11.
final class ScreenshotTests: XCTestCase {
    /// Abre o app com `-demoData` e anexa a primeira tela como prova de que o
    /// alvo funciona.
    @MainActor
    func testLaunch() {
        let app = XCUIApplication()
        app.launchArguments = ["-demoData"]
        app.launch()
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = "00-esqueleto"
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
