import Foundation
import SwiftData

/// Faxina da pasta `Audio/` (spec, seção 7.5): remove arquivos que não têm
/// trecho correspondente — órfãos de falha, de cancelamento ou de app
/// encerrado no meio de uma gravação.
/// Só pode rodar sem geração ativa (na abertura do app, antes da fila
/// começar): um arquivo recém-gravado ainda sem `markChunkReady` pareceria órfão.
@MainActor
struct AudioJanitor {
    let context: ModelContext
    let audio: AudioStorage

    /// Compara os arquivos de `Audio/` com os `arquivoAudio` de todos os
    /// trechos e apaga os que não aparecem em nenhum.
    /// - Returns: quantos arquivos foram removidos.
    @discardableResult
    func sweep() throws -> Int {
        let referenced = Set(try context.fetch(FetchDescriptor<Trecho>()).compactMap(\.arquivoAudio))
        let orphans = audio.allRelativePaths().filter { !referenced.contains($0) }
        audio.deleteFiles(orphans)
        return orphans.count
    }
}
