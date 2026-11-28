import Foundation
import SwiftData

/// Erros de validação ao salvar um item (regra R2).
enum LibraryError: Error, Equatable {
    /// Texto sem nenhum caractere útil: não dá para salvar.
    case textoVazio
    /// Texto acima de 200.000 caracteres: copy E5 (seção 15).
    case textoGrandeDemais
}

/// Único ponto de escrita de itens da biblioteca (spec, seção 7.5). Telas
/// nunca escrevem direto no `ModelContext`.
@MainActor
final class LibraryRepository {
    private let context: ModelContext
    private let audio: AudioStorage
    private let clock: any AppClock

    /// Cria o repositório sobre um contexto, a pasta de áudio e o relógio.
    init(context: ModelContext, audio: AudioStorage = AudioStorage(), clock: any AppClock = SystemClock()) {
        self.context = context
        self.audio = audio
        self.clock = clock
    }

    /// Valida e grava um item novo ou editado.
    /// Aplica a R2 (mínimo 1 caractere útil; recusa acima de 200.000 com E5),
    /// recalcula `contagemCaracteres` e carimba `atualizadoEm`.
    /// - Throws: `LibraryError` quando o texto não passa na R2.
    func save(_ item: ItemBiblioteca) throws {
        let usefulCharacters = item.texto.unicodeScalars.filter { !CharacterSet.whitespacesAndNewlines.contains($0) }.count
        guard usefulCharacters >= TextLimits.minimumUsefulCharacters else { throw LibraryError.textoVazio }
        let count = item.texto.count
        guard count <= TextLimits.maximumCharacters else { throw LibraryError.textoGrandeDemais }
        item.contagemCaracteres = count
        item.atualizadoEm = clock.now
        if item.modelContext == nil {
            context.insert(item)
        }
        try context.save()
    }

    /// Apaga o item de vez (hard delete, seção 7.4).
    /// Primeiro remove do disco os arquivos de áudio dos trechos, depois o
    /// registro; a geração e os trechos vão em cascata e as sessões de escuta
    /// ficam com `item = nil`.
    func delete(_ item: ItemBiblioteca) throws {
        let files = item.geracao?.trechos.compactMap(\.arquivoAudio) ?? []
        audio.deleteFiles(files)
        context.delete(item)
        try context.save()
    }

    /// Grava a posição de escuta e, se mudou, o estado de leitura (R13).
    /// Também carimba `ultimaEscutaEm`.
    func updatePlayback(_ item: ItemBiblioteca, position: Double, state: EstadoLeitura?) throws {
        item.posicaoSegundos = max(0, position)
        if let state { item.estadoLeitura = state }
        item.ultimaEscutaEm = clock.now
        try context.save()
    }

    /// Soma segundos realmente ouvidos na `SessaoEscuta` do item no dia
    /// (meia-noite local), criando a sessão se for a primeira do dia (T17).
    func addListening(_ item: ItemBiblioteca, seconds: Double, calendar: Calendar = .current) throws {
        guard seconds > 0 else { return }
        let day = PlaybackTracker.day(of: clock.now, calendar: calendar)
        if let session = item.sessoes.first(where: { $0.dia == day }) {
            session.segundosOuvidos += seconds
        } else {
            let session = SessaoEscuta(item: item, dia: day, agora: clock.now)
            session.segundosOuvidos = seconds
            context.insert(session)
        }
        try context.save()
    }

    /// Busca um item pelo id.
    func item(id: UUID) throws -> ItemBiblioteca? {
        try context.fetch(FetchDescriptor<ItemBiblioteca>(predicate: #Predicate { $0.id == id })).first
    }

    /// Itens não arquivados com o filtro e a busca da T2, juntos (critério
    /// 8.9), do mais novo para o mais antigo. A busca olha título, domínio e
    /// nome do arquivo, sem diferenciar maiúsculas nem acentos.
    func items(filter: LibraryFilter, search: String) throws -> [ItemBiblioteca] {
        let query = search.trimmingCharacters(in: .whitespacesAndNewlines)
        return try activeItems().filter { item in
            guard filter.matches(item.estadoLeitura) else { return false }
            guard !query.isEmpty else { return true }
            return [item.titulo, item.dominio, item.nomeArquivo].compactMap { $0 }.contains {
                $0.range(of: query, options: [.caseInsensitive, .diacriticInsensitive]) != nil
            }
        }
    }

    /// Arquiva (some da Biblioteca, nada é apagado — seção 7.4).
    func archive(_ item: ItemBiblioteca) throws {
        item.arquivado = true
        item.arquivadoEm = clock.now
        try context.save()
    }

    /// Desarquiva (T19).
    func unarchive(_ item: ItemBiblioteca) throws {
        item.arquivado = false
        item.arquivadoEm = nil
        try context.save()
    }

    /// Itens arquivados, do arquivado mais recente para o mais antigo (T19).
    func archivedItems() throws -> [ItemBiblioteca] {
        let descriptor = FetchDescriptor<ItemBiblioteca>(predicate: #Predicate { $0.arquivado })
        return try context.fetch(descriptor).sorted { ($0.arquivadoEm ?? .distantPast) > ($1.arquivadoEm ?? .distantPast) }
    }

    /// Endereços de origem de todos os itens (arquivados também), já limpos
    /// pela R1, para pular links repetidos no lote (R24).
    func existingSourceURLs() throws -> Set<String> {
        let items = try context.fetch(FetchDescriptor<ItemBiblioteca>())
        return Set(items.compactMap { $0.urlOrigem.flatMap(URL.init(string:)).map { URLCleaner.clean($0).absoluteString } })
    }

    /// Itens não arquivados, do mais novo para o mais antigo (critério 8.9).
    func activeItems() throws -> [ItemBiblioteca] {
        let descriptor = FetchDescriptor<ItemBiblioteca>(
            predicate: #Predicate { !$0.arquivado },
            sortBy: [SortDescriptor(\.criadoEm, order: .reverse)]
        )
        return try context.fetch(descriptor)
    }
}
