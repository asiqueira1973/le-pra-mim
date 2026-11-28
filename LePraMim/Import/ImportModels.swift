import Foundation

/// Erros de importação, com a copy exata da seção 15 (E1, E2, E4, E5, E6).
/// O E3 (texto curto) não é erro: é o aviso `ImportedDocument.isShortText`.
enum ImportError: Error, Equatable, Sendable {
    /// E1 — sem internet.
    case semConexao
    /// E2 — a página não carregou (inclui o timeout de 20 s, seção 17.2).
    case paginaNaoCarregou
    /// E4 — PDF sem camada de texto.
    case pdfSemTexto
    /// E5 — texto acima de 200.000 caracteres (R2).
    case textoGrandeDemais
    /// E6 — formato não aceito.
    case formatoNaoAceito

    /// Mensagem mostrada à pessoa (seção 15).
    var message: String {
        switch self {
        case .semConexao: "Sem conexão. Verifique a internet e tente de novo."
        case .paginaNaoCarregou: "Não foi possível abrir esta página."
        case .pdfSemTexto: "Este PDF não tem texto selecionável (parece ser uma imagem escaneada)."
        case .textoGrandeDemais: "Este texto passa de 200 mil caracteres. Divida o documento e importe as partes."
        case .formatoNaoAceito: "Este tipo de arquivo ainda não é aceito."
        }
    }

    /// Converte um erro de rede do sistema no E1 (sem internet) ou no E2.
    static func from(_ error: any Error) -> ImportError {
        if let importError = error as? ImportError { return importError }
        let offlineCodes: Set<Int> = [
            NSURLErrorNotConnectedToInternet, NSURLErrorNetworkConnectionLost,
            NSURLErrorDataNotAllowed, NSURLErrorInternationalRoamingOff
        ]
        let nsError = error as NSError
        if nsError.domain == NSURLErrorDomain, offlineCodes.contains(nsError.code) { return .semConexao }
        return .paginaNaoCarregou
    }
}

/// Resultado de uma importação: texto limpo (R3) e metadados, pronto para a
/// tela Revisar e salvar (T5) virar um `ItemBiblioteca`.
struct ImportedDocument: Sendable, Equatable {
    var titulo: String
    var autor: String?
    var texto: String
    var origem: OrigemItem
    var urlOrigem: String?
    var dominio: String?
    var nomeArquivo: String?
    var tipoDocumento: TipoDocumento?
    var idioma: String?
    var imagemCapa: Data?

    /// E3: link com menos de 300 caracteres de texto (R2) — a tela oferece
    /// "Salvar mesmo assim".
    var isShortText: Bool {
        origem != .documento && texto.count < TextLimits.shortLinkWarning
    }

    /// Cria o `ItemBiblioteca` correspondente (ainda não salvo).
    func makeItem(agora: Date = Date()) -> ItemBiblioteca {
        ItemBiblioteca(
            titulo: titulo, origem: origem, texto: texto, autor: autor, urlOrigem: urlOrigem,
            dominio: dominio, nomeArquivo: nomeArquivo, tipoDocumento: tipoDocumento,
            idioma: idioma, imagemCapa: imagemCapa, agora: agora
        )
    }
}

/// Validações comuns a toda importação.
enum ImportValidation {
    /// Recusa texto acima de 200.000 caracteres com E5 (R2).
    /// - Throws: `ImportError.textoGrandeDemais`.
    static func checkSize(_ text: String) throws {
        if text.count > TextLimits.maximumCharacters { throw ImportError.textoGrandeDemais }
    }

    /// Título a partir do nome do arquivo, sem extensão.
    static func title(fromFileName name: String) -> String {
        (name as NSString).deletingPathExtension
    }
}
