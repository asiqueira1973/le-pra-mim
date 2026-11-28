import Foundation
import SwiftData

/// Dependências do app montadas uma vez na abertura (container do SwiftData,
/// repositórios, caixa de entrada). As telas recebem isto pelo ambiente e
/// nunca criam `ModelContext` próprio (seção 7.5).
@MainActor
@Observable
final class AppServices {
    let container: ModelContainer
    let library: LibraryRepository
    let generations: GenerationStore
    let badges: NewBadgeStore
    private let inbox: InboxProcessor
    private let isDemo: Bool

    /// Último resultado da caixa de entrada, para a Biblioteca avisar falhas (8.9).
    private(set) var lastInboxResult = InboxResult()

    /// Abre o store no App Group, ou em memória com `-demoData` (seção 22.2,
    /// só em DEBUG). Se o store em disco não abrir, cai em memória para o app
    /// não fechar — a falha aparece no console de desenvolvimento.
    init(inMemory: Bool = AppServices.isDemoMode || AppServices.isDemoScreen) {
        let container: ModelContainer
        do {
            container = try LocalStore.makeContainer(inMemory: inMemory)
        } catch {
            assertionFailure("Store do SwiftData não abriu: \(error)")
            // swiftlint:disable:next force_try
            container = try! LocalStore.makeContainer(inMemory: true)
        }
        self.container = container
        self.isDemo = inMemory
        let library = LibraryRepository(context: ModelContext(container))
        self.library = library
        self.generations = GenerationStore(modelContainer: container)
        self.badges = NewBadgeStore()
        self.inbox = InboxProcessor(repository: library, badges: badges)
    }

    /// Chamado quando o app fica ativo: processa a caixa de entrada da Share
    /// Extension (R4). A trava de reentrada fica no `InboxProcessor`. No modo
    /// em memória (`-demoData`) não toca a caixa de entrada real, para não
    /// apagar compartilhamentos que o store de demonstração não guardaria.
    func appDidBecomeActive() async {
        guard !isDemo else { return }
        let result = await inbox.process()
        if result != InboxResult() { lastInboxResult = result }
    }

    /// `-demoScreen` (atalho de desenvolvimento) também usa store em memória.
    static var isDemoScreen: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-demoScreen")
        #else
        false
        #endif
    }

    /// `-demoData` só existe em build de desenvolvimento (seção 22.2).
    static var isDemoMode: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-demoData")
        #else
        false
        #endif
    }
}
