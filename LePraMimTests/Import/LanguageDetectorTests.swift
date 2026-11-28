import XCTest
@testable import LePraMim

/// Testes da regra R22 (idioma).
final class LanguageDetectorTests: XCTestCase {
    /// Texto em português é detectado como `pt`.
    func testDetectsPortuguese() {
        XCTAssertEqual(LanguageDetector.detect(ImportFixtures.paragraphs.joined(separator: " ")), "pt")
    }

    /// Texto em inglês é detectado como `en`.
    func testDetectsEnglish() {
        let text = "It was the best of times, it was the worst of times, it was the age of wisdom, it was the age of foolishness."
        XCTAssertEqual(LanguageDetector.detect(text), "en")
    }

    /// Sem confiança suficiente (só números), o idioma fica nulo.
    func testInconclusiveIsNil() {
        XCTAssertNil(LanguageDetector.detect("12345 67890 2026"))
    }
}
