import XCTest

/// Gera as telas do README e da loja (spec, seção 22.2). Cada teste abre o app
/// com `-demoData` (store em memória com o conteúdo de demonstração A13, só em
/// DEBUG, sem rede) e anexa a tela com o nome do arquivo de `telas/`.
/// `scripts/screenshots.sh` extrai os anexos. Rodar no iPhone 17, modo claro.
final class ScreenshotTests: XCTestCase {
    /// Para no primeiro erro: uma tela errada não vale.
    override func setUp() {
        continueAfterFailure = false
    }

    /// Abre o app com os argumentos de demonstração.
    @MainActor
    private func launch(_ extra: [String] = [], demoData: Bool = true) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = (demoData ? ["-demoData"] : []) + extra
        app.launch()
        return app
    }

    /// Anexa a tela com o nome do arquivo (sem extensão).
    @MainActor
    private func capture(_ app: XCUIApplication, _ name: String) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    /// 01 — Biblioteca: 5 itens, um em andamento, um gerando, mini player.
    @MainActor
    func test01Biblioteca() {
        let app = launch()
        XCTAssertTrue(app.staticTexts["Gerando 1 de 3"].waitForExistence(timeout: 10))
        capture(app, "01-biblioteca")
    }

    /// 02 — Adicionar com um link colado.
    @MainActor
    func test02Adicionar() {
        let app = launch()
        app.buttons["Adicionar"].tap()
        let field = app.textFields["Cole um link"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText("https://exemplo.com.br/dom-casmurro/do-titulo")
        capture(app, "02-adicionar")
    }

    /// 03 — Revisar com a voz do iPhone, "Grátis".
    @MainActor
    func test03Revisar() {
        let app = launch(["-demoScreen", "review"])
        XCTAssertTrue(app.navigationBars["Revisar"].waitForExistence(timeout: 10))
        sleep(1)
        capture(app, "03-revisar")
    }

    /// 04 — Player com a frase destacada no meio da transcrição (voz do
    /// iPhone gerada na hora, tocando).
    @MainActor
    func test04Player() {
        // Sem -demoData: o player de demonstração cria o próprio item.
        let app = launch(["-demoScreen", "player"], demoData: false)
        XCTAssertTrue(app.buttons["Pausar"].waitForExistence(timeout: 20))
        sleep(14)
        capture(app, "04-player")
    }

    /// 05 — Ajustes com a seção Voz e os 4 provedores.
    @MainActor
    func test05Provedores() {
        let app = launch(["-demoScreen", "settings"])
        XCTAssertTrue(app.staticTexts["Provedor padrão"].waitForExistence(timeout: 10))
        capture(app, "05-provedores")
    }

    /// 06 — Uso com tempo ouvido e gasto de exemplo.
    @MainActor
    func test06Uso() {
        let app = launch(["-demoScreen", "settings"])
        let usage = app.buttons["Uso"]
        XCTAssertTrue(usage.waitForExistence(timeout: 10))
        usage.tap()
        XCTAssertTrue(app.staticTexts["Tempo ouvido"].waitForExistence(timeout: 5))
        sleep(1)
        capture(app, "06-uso")
    }
}
