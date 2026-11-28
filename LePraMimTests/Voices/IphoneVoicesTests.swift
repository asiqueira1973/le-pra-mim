import XCTest
@testable import LePraMim

/// Testes da lista de vozes do iPhone (critérios do épico 8.4) e da R15.
final class IphoneVoicesTests: XCTestCase {
    private let sample = [
        IphoneVoiceInfo(id: "br.luciana", name: "Luciana", language: "pt-BR", quality: .padrao),
        IphoneVoiceInfo(id: "br.felipe", name: "Felipe", language: "pt-BR", quality: .aprimorada),
        IphoneVoiceInfo(id: "br.fernanda", name: "Fernanda", language: "pt-BR", quality: .premium),
        IphoneVoiceInfo(id: "pt.joana", name: "Joana", language: "pt-PT", quality: .aprimorada),
        IphoneVoiceInfo(id: "en.samantha", name: "Samantha", language: "en-US", quality: .aprimorada)
    ]

    /// Critério 8.4: só vozes do idioma do item; nulo vira pt-BR (R22).
    func testFiltersByItemLanguage() {
        XCTAssertEqual(IphoneVoices.filter(sample, language: nil).map(\.id).sorted(), ["br.felipe", "br.fernanda", "br.luciana"])
        XCTAssertEqual(IphoneVoices.filter(sample, language: "pt").map(\.language), ["pt-BR", "pt-BR", "pt-BR"])
        XCTAssertEqual(IphoneVoices.filter(sample, language: "pt-PT").map(\.id), ["pt.joana"])
        XCTAssertEqual(IphoneVoices.filter(sample, language: "en").map(\.id), ["en.samantha"])
        XCTAssertTrue(IphoneVoices.filter(sample, language: "ja").isEmpty)
    }

    /// Critério 8.4: qualidade indicada, em grupos Premium, Aprimorada, Padrão.
    func testGroupsByQualityBestFirst() {
        let groups = IphoneVoices.grouped(IphoneVoices.filter(sample, language: nil))
        XCTAssertEqual(groups.map(\.quality.title), ["Premium", "Aprimorada", "Padrão"])
        XCTAssertEqual(groups.map { $0.voices.map(\.name) }, [["Fernanda"], ["Felipe"], ["Luciana"]])
    }

    /// Critério 8.4: dica D1 só quando só há voz padrão.
    func testDownloadTipOnlyWithStandardVoices() {
        XCTAssertTrue(IphoneVoices.needsDownloadTip([sample[0]]))
        XCTAssertTrue(IphoneVoices.needsDownloadTip([]))
        XCTAssertFalse(IphoneVoices.needsDownloadTip(Array(sample.prefix(2))))
        XCTAssertFalse(IphoneVoices.needsDownloadTip([], language: "ja"), "D1 fala de Português (Brasil)")
        XCTAssertTrue(IphoneVoices.needsDownloadTip([sample[0]], language: "pt-BR"))
        XCTAssertEqual(
            IphoneVoices.downloadTip,
            "Para vozes mais naturais, baixe uma voz aprimorada em Ajustes > Acessibilidade > Conteúdo Falado > Vozes > Português (Brasil)."
        )
    }

    /// As vozes reais do simulador em pt-BR saem filtradas pelo idioma.
    func testSystemVoicesAreFiltered() {
        XCTAssertTrue(IphoneVoices.voiceInfos(for: nil).allSatisfy { $0.language == "pt-BR" })
    }

    /// R15 / critério 8.4: exportar só com geração concluída e provedor pago.
    func testExportPolicy() {
        XCTAssertFalse(AudioExportPolicy.canExport(status: .concluida, provedor: .vozIphone))
        XCTAssertTrue(AudioExportPolicy.canExport(status: .concluida, provedor: .gemini))
        XCTAssertFalse(AudioExportPolicy.canExport(status: .gerando, provedor: .elevenlabs))
        XCTAssertFalse(AudioExportPolicy.canExport(status: nil, provedor: nil))
    }

    /// A amostra usa a frase S1 (seção 15).
    @MainActor
    func testSamplePhrase() {
        XCTAssertEqual(VoiceSampler.sampleText, "Olá. Esta é a voz que vai ler seus artigos e documentos.")
    }
}
