import Foundation

/// Importação em lote (regra R24, `Import/BatchImporter`): um link por vez,
/// cada um vira item `link` só com texto (princípio 5: nada de áudio
/// automático) e selo "Novo".
@MainActor
@Observable
final class BatchImporter {
    /// Link sendo importado agora (1…total), para B5.
    private(set) var current = 0
    private(set) var total = 0
    private(set) var imported = 0
    private(set) var failed = 0
    private(set) var isRunning = false
    private(set) var isFinished = false
    private var cancelRequested = false

    private let repository: LibraryRepository
    private let source: any ArticleSource
    private let badges: NewBadgeStore

    /// Cria o importador com o repositório, a fonte de artigos e os selos.
    init(repository: LibraryRepository, source: (any ArticleSource)? = nil, badges: NewBadgeStore = NewBadgeStore()) {
        self.repository = repository
        self.source = source ?? ArticleExtractor()
        self.badges = badges
    }

    /// Importa os links em ordem. Texto curto (E3) é salvo mesmo assim; erro
    /// (sem rede, página que não abre, texto grande demais) conta como falha e
    /// segue. Para antes do próximo link se a pessoa cancelou.
    func run(_ links: [URL]) async {
        total = links.count
        isRunning = true
        defer {
            isRunning = false
            isFinished = true
        }
        for (index, url) in links.enumerated() {
            guard !cancelRequested else { return }
            current = index + 1
            do {
                var document = try await source.extract(from: url)
                document.origem = .link
                let item = document.makeItem()
                try repository.save(item)
                badges.mark(item.id)
                imported += 1
            } catch {
                failed += 1
            }
        }
    }

    /// "Cancelar": termina o link em andamento e para (o que entrou fica).
    func cancel() {
        cancelRequested = true
    }
}
