import Foundation

/// Fonte de artigos usada pelo processador da caixa de entrada; o
/// `ArticleExtractor` real, ou um falso nos testes.
@MainActor
protocol ArticleSource {
    /// Extrai o artigo a partir do HTML recebido.
    func extract(html: String, url: URL, origem: OrigemItem) async throws -> ImportedDocument
    /// Extrai o artigo baixando a página.
    func extract(from url: URL) async throws -> ImportedDocument
}

/// O extrator real atende ao protocolo sem código extra.
extension ArticleExtractor: ArticleSource {}

/// Resultado de uma passada pela caixa de entrada.
struct InboxResult: Equatable {
    /// Ids dos itens criados, em ordem de chegada.
    var created: [UUID] = []
    /// Compartilhamentos descartados e o erro de cada um (E2, E5…), para a
    /// Biblioteca avisar.
    var failed: [ImportError] = []
    /// Quantos ficaram para a próxima vez por falta de internet (E1).
    var deferred = 0
}

/// Processa a caixa de entrada da Share Extension (regra R4): ao ficar ativo, o
/// app lê cada JSON de `Inbox/` em ordem de chegada, extrai o artigo, salva o
/// item com origem `compartilhamento` e o selo "Novo", e apaga o arquivo.
@MainActor
final class InboxProcessor {
    private let folder: InboxFolder
    private let repository: LibraryRepository
    private let source: any ArticleSource
    private let badges: NewBadgeStore
    private var isProcessing = false

    /// Cria o processador com a pasta, o repositório, a fonte de artigos e os selos.
    init(folder: InboxFolder = InboxFolder(), repository: LibraryRepository,
         source: (any ArticleSource)? = nil, badges: NewBadgeStore = NewBadgeStore()) {
        self.folder = folder
        self.repository = repository
        self.source = source ?? ArticleExtractor()
        self.badges = badges
    }

    /// Processa todas as entradas pendentes.
    /// Sem internet (E1) e sem HTML, a entrada fica para a próxima vez; outros
    /// erros descartam a entrada e entram em `failed`. Texto curto (E3) é salvo
    /// mesmo assim: a pessoa revisa ao abrir o item.
    /// Se já houver uma passada em andamento (o app ficou ativo duas vezes
    /// seguidas), devolve resultado vazio em vez de ler as mesmas entradas de
    /// novo e duplicar itens.
    func process() async -> InboxResult {
        var result = InboxResult()
        guard !isProcessing else { return result }
        isProcessing = true
        defer { isProcessing = false }
        for (file, entry) in folder.pending() {
            guard let entry, let url = URL(string: entry.url) else {
                folder.remove(file)
                result.failed.append(.paginaNaoCarregou)
                continue
            }
            do {
                var document = if let html = entry.html {
                    try await source.extract(html: html, url: url, origem: .compartilhamento)
                } else {
                    try await source.extract(from: url)
                }
                document.origem = .compartilhamento
                if let shared = entry.titulo?.trimmingCharacters(in: .whitespacesAndNewlines), !shared.isEmpty,
                   document.titulo == document.dominio {
                    document.titulo = shared
                }
                let item = document.makeItem(agora: entry.recebidoEm)
                try repository.save(item)
                badges.mark(item.id)
                result.created.append(item.id)
                folder.remove(file)
            } catch {
                let importError = (error as? LibraryError) == .textoGrandeDemais ? .textoGrandeDemais : ImportError.from(error)
                if importError == .semConexao, entry.html == nil {
                    result.deferred += 1
                } else {
                    folder.remove(file)
                    result.failed.append(importError)
                }
            }
        }
        return result
    }
}
