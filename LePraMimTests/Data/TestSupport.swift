import Foundation
import SwiftData
@testable import LePraMim

/// Relógio fixo para testes (seção 22): devolve sempre o mesmo instante.
struct FixedClock: AppClock {
    let now: Date
}

/// Monta o ambiente de teste: container em memória e pasta de áudio temporária.
/// Os testes usam `ModelContext(container)`, nunca `container.mainContext`.
@MainActor
struct DataTestEnvironment {
    let container: ModelContainer
    let context: ModelContext
    let audio: AudioStorage
    let clock = FixedClock(now: Date(timeIntervalSince1970: 1_795_000_000))

    /// Cria o container em memória e uma pasta `Audio/` exclusiva do teste.
    init() throws {
        container = try LocalStore.makeContainer(inMemory: true)
        context = ModelContext(container)
        let folder = FileManager.default.temporaryDirectory
            .appending(path: "LePraMimTests-\(UUID().uuidString)/Audio", directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        audio = AudioStorage(baseURL: folder)
    }

    /// Repositório de itens sobre este ambiente.
    var library: LibraryRepository { LibraryRepository(context: context, audio: audio, clock: clock) }

    /// Store de gerações sobre este ambiente.
    var generations: GenerationStore { GenerationStore(modelContainer: container, audio: audio, clock: clock) }

    /// Grava um arquivo de áudio falso no caminho relativo e devolve a URL.
    @discardableResult
    func writeFakeAudio(_ relativePath: String) throws -> URL {
        let url = audio.url(for: relativePath)
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try Data([0x00, 0x01]).write(to: url)
        return url
    }

    /// Texto de demonstração em domínio público (A13): abertura de Dom Casmurro.
    static let sampleText = "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central "
        + "um rapaz aqui do bairro, que eu conheço de vista e de chapéu."
}

/// Pedido de geração com a voz do iPhone (sem custo).
let iphoneRequest = GenerationRequest(
    provedor: .vozIphone, modelo: nil, vozId: "pt-BR.voz", vozNome: "Voz do iPhone",
    custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil
)

/// Pedido de geração com um provedor pago (Gemini).
let geminiRequest = GenerationRequest(
    provedor: .gemini, modelo: "modelo-tts-de-teste", vozId: "Kore", vozNome: "Kore",
    custoEstimadoMin: 0.01, custoEstimadoMax: 0.02, creditosEstimados: nil
)

/// Divide o texto em `count` rascunhos de trecho contíguos.
func drafts(_ text: String, count: Int) -> [ChunkDraft] {
    let size = text.count / count
    return (0..<count).map { index in
        let start = index * size
        let end = index == count - 1 ? text.count : start + size
        let slice = String(text.dropFirst(start).prefix(end - start))
        return ChunkDraft(texto: slice, inicioCaractere: start, fimCaractere: end)
    }
}
