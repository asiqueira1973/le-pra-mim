import Foundation
import NaturalLanguage

/// Detecção de idioma do texto importado (regra R22).
enum LanguageDetector {
    /// Quantos caracteres do início são analisados (R22).
    static let sampleLength = 2_000
    /// Confiança mínima para aceitar o idioma (R22).
    static let minimumConfidence = 0.6

    /// Detecta o idioma com `NLLanguageRecognizer` sobre os primeiros 2.000
    /// caracteres (R22).
    /// - Returns: o código BCP-47 (ex.: `pt`), ou nulo se a confiança for menor
    ///   que 0,6 — nesse caso o app trata o texto como pt-BR.
    static func detect(_ text: String) -> String? {
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(String(text.prefix(sampleLength)))
        guard let (language, confidence) = recognizer.languageHypotheses(withMaximum: 1).first,
              confidence >= minimumConfidence else { return nil }
        return language.rawValue
    }
}
