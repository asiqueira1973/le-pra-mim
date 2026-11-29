#if DEBUG
import Foundation

/// Conteúdo de demonstração para `-demoData` (seção 22.2, A13): só em DEBUG,
/// num store em memória, sem rede. Trechos de Machado de Assis (domínio
/// público) e um texto escrito para o app.
@MainActor
enum DemoSeeder {
    /// Textos de demonstração: título, fonte, texto.
    private static let texts: [(title: String, domain: String, text: String)] = [
        ("Quincas Borba", "exemplo.com.br",
         "Rubião fitava a enseada, — eram oito horas da manhã. Quem o visse, com os polegares metidos no cordão "
         + "do chambre, à janela de uma grande casa de Botafogo, cuidaria que ele admirava aquele pedaço de água "
         + "quieta; mas, em verdade, vos digo que pensava em outra coisa."),
        ("Memórias Póstumas de Brás Cubas", "exemplo.com.br",
         "Algum tempo hesitei se devia abrir estas memórias pelo princípio ou pelo fim, isto é, se poria em primeiro "
         + "lugar o meu nascimento ou a minha morte. Suposto o uso vulgar seja começar pelo nascimento, duas "
         + "considerações me levaram a adotar diferente método."),
        ("O Alienista", "exemplo.com.br",
         "As crônicas da vila de Itaguaí dizem que em tempos remotos vivera ali um certo médico, o Dr. Simão "
         + "Bacamarte, filho da nobreza da terra e o maior dos médicos do Brasil, de Portugal e das Espanhas.\\n\\n"
         + "Estudara em Coimbra e Pádua. Aos trinta e quatro anos regressou ao Brasil.")
    ]

    /// Cria os 5 itens: um em andamento (no mini player), um gerando, um
    /// concluído, um novo do Compartilhar e um só com texto; e escuta e
    /// gasto de exemplo para a tela Uso.
    static func seed(_ services: AppServices) async {
        let library = services.library
        let store = services.generations
        var created: [ItemBiblioteca] = []
        for (index, entry) in texts.enumerated() {
            let item = ItemBiblioteca(titulo: entry.title, origem: .link, texto: entry.text,
                                      urlOrigem: "https://\(entry.domain)/\(index)", dominio: entry.domain, idioma: "pt",
                                      agora: Date().addingTimeInterval(Double(-3_600 * (index + 2))))
            try? library.save(item)
            created.append(item)
        }
        let about = DemoContent.sobreOApp.makeItem(agora: Date().addingTimeInterval(-600))
        try? library.save(about)
        services.badges.mark(about.id)
        let casmurro = DemoContent.domCasmurro.makeItem(agora: Date().addingTimeInterval(-60))
        try? library.save(casmurro)

        // Concluído (Memórias Póstumas) e em andamento (Dom Casmurro): áudio pronto.
        for item in [created[1], casmurro] {
            await makeReadyGeneration(item, store: store)
        }
        try? library.updatePlayback(created[1], position: 999, state: .concluido)
        try? library.updatePlayback(casmurro, position: 24, state: .emAndamento)
        // Gerando (O Alienista): 1 de 3 trechos pronto.
        await makeGeneratingGeneration(created[2], store: store)

        // Uso: escuta de hoje e gasto de exemplo.
        try? library.addListening(casmurro, seconds: 1_260)
        try? library.addListening(created[1], seconds: 2_100)
        try? await store.recordSpend(provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", caracteres: 12_000,
                                     cost: Estimates.gastoDoTrecho(caracteres: 12_000, provedor: .gemini,
                                                                   modelo: "gemini-3.8-flash-lite-tts"))
        try? await store.recordSpend(provedor: .elevenlabs, modelo: "eleven_multilingual_v2", caracteres: 2_700,
                                     cost: ChunkCost(usd: nil, creditos: 2_700))
        // Ouvir hoje (R25): três itens na fila, um ainda sem áudio.
        services.listenToday.clear()
        [casmurro, created[1], created[0]].forEach { services.listenToday.add($0.id) }
        services.preferences.lastPlayedItemID = casmurro.id
        await services.player.load(itemID: casmurro.id, autoplay: false)
        services.libraryChanged()
    }

    /// Geração da voz do iPhone com todos os trechos prontos (silêncio, sem rede).
    private static func makeReadyGeneration(_ item: ItemBiblioteca, store: GenerationStore) async {
        guard let id = try? await store.createGeneration(itemID: item.id, request: request,
                                                         chunks: Chunker.chunk(item.texto, limit: 2_000)),
              let jobs = try? await store.pendingJobs(id) else { return }
        for job in jobs { try? await store.skipChunk(job.id) }
        try? await store.markNotSkipped(id)
    }

    /// Geração em andamento: 1 trecho pronto de 3.
    private static func makeGeneratingGeneration(_ item: ItemBiblioteca, store: GenerationStore) async {
        guard let id = try? await store.createGeneration(itemID: item.id, request: request,
                                                         chunks: Chunker.chunk(item.texto, limit: 120)),
              let jobs = try? await store.pendingJobs(id), let first = jobs.first else { return }
        try? await store.setGenerating(id)
        try? await store.skipChunk(first.id)
        try? await store.markNotSkipped(id)
    }

    /// Pedido de geração com a voz do iPhone.
    private static var request: GenerationRequest {
        let voice = VoiceSelection.iphoneDefault(language: "pt")
        return GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: voice.vozId, vozNome: voice.vozNome,
                                 custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
    }
}

extension GenerationStore {
    /// Só para a demonstração: tira a marca "pulado" dos trechos de silêncio,
    /// para a transcrição não aparecer em cinza nas telas do README.
    func markNotSkipped(_ generationID: UUID) throws {
        guard let generation = try fetchGeneration(generationID) else { return }
        for chunk in generation.trechos where chunk.erroCodigo == GenerationErrorCode.pulado {
            chunk.erroCodigo = nil
        }
        try modelContext.save()
    }
}
#endif
