import SwiftUI

/// T17 — Uso: tempo ouvido e gasto estimado por provedor (critério 8.9).
/// Sem "Zerar histórico" (P4).
struct UsageView: View {
    let services: AppServices
    @State private var stats = UsageStats()

    /// Seções Escuta e Gasto estimado.
    var body: some View {
        List {
            Section("Escuta") {
                LabeledContent("Tempo ouvido", value: UsageStats.duration(stats.totalSeconds))
                LabeledContent("Hoje", value: UsageStats.duration(stats.todaySeconds))
                LabeledContent("Esta semana", value: UsageStats.duration(stats.weekSeconds))
                LabeledContent("Dias com escuta", value: "\(stats.daysWithListening)")
            }
            Section {
                ForEach(stats.spend) { spend in
                    LabeledContent(spend.provedor.displayName, value: spend.displayText)
                }
            } header: {
                Text("Gasto estimado")
            } footer: {
                Text("Estimativa com preços de referência de \(Estimates.mesAno(TabelaPrecos.consultadaEm)). "
                     + "A cobrança real é feita pelo provedor na sua conta.")
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Uso")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard let data = try? await services.generations.usageData() else { return }
            stats = UsageStats.compute(sessions: data.sessions, spends: data.spends,
                                       providers: ProviderAvailability.listed, now: Date())
        }
    }
}

/// T18 — Armazenamento: espaço dos áudios, itens com áudio e "Remover todos os
/// áudios" (C4), que mantém os textos (critério 8.9).
struct StorageView: View {
    let services: AppServices
    @State private var bytes: Int64 = 0
    @State private var itemsWithAudio = 0
    @State private var confirm = false

    /// Números e o botão vermelho.
    var body: some View {
        List {
            Section {
                LabeledContent("Espaço usado pelos áudios", value: ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file))
                LabeledContent("Itens com áudio", value: "\(itemsWithAudio)")
            }
            Section {
                Button("Remover todos os áudios", role: .destructive) { confirm = true }
                    .disabled(itemsWithAudio == 0)
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Armazenamento")
        .navigationBarTitleDisplayMode(.inline)
        .task { await reload() }
        .alert("Remover todos os áudios? Os textos continuam na biblioteca e você pode gerar o áudio de novo.",
               isPresented: $confirm) {
            Button("Remover todos os áudios", role: .destructive) {
                Task {
                    await services.removeAllAudio()
                    await reload()
                }
            }
            Button("Cancelar", role: .cancel) {}
        }
    }

    /// Lê espaço e contagem.
    private func reload() async {
        bytes = AudioStorage().totalBytes()
        itemsWithAudio = (try? await services.generations.itemsWithAudioCount()) ?? 0
    }
}

/// T19 — Arquivados: deslizar = Desarquivar; menu = Apagar (C2); vazio V2.
struct ArchivedView: View {
    let services: AppServices
    @State private var rows: [LibraryRow] = []
    @State private var pendingDelete: LibraryRow?

    /// Lista ou estado vazio.
    var body: some View {
        List(rows) { row in
            LibraryRowView(row: row)
                .swipeActions(edge: .trailing) {
                    Button("Desarquivar") { services.setArchived(row.id, false) }
                        .tint(.gray)
                }
                .contextMenu {
                    Button(role: .destructive) { pendingDelete = row } label: { Label("Apagar", systemImage: "trash") }
                }
        }
        .listStyle(.plain)
        .overlay {
            if rows.isEmpty {
                ContentUnavailableView("Nenhum item arquivado.", systemImage: "archivebox")
            }
        }
        .navigationTitle("Arquivados")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: services.libraryVersion) { rows = services.queries.archivedRows() }
        .alert(pendingDelete.map { "Apagar \"\($0.title)\"? O texto e o áudio serão removidos deste iPhone." } ?? "",
               isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } })) {
            Button("Apagar", role: .destructive) {
                if let row = pendingDelete { Task { await services.delete(row.id) } }
            }
            Button("Cancelar", role: .cancel) {}
        }
    }
}

/// T20 — Privacidade (P-1, critério 8.9).
struct PrivacyView: View {
    /// Texto P-1.
    var body: some View {
        ScrollView {
            Text("""
            O Lê pra Mim não tem servidor e não coleta dados. Seus textos e áudios ficam neste iPhone. \
            Quando você cria um áudio com OpenAI, Gemini ou ElevenLabs, o texto é enviado direto do seu iPhone \
            para esse provedor, usando a sua chave, e segue a política de privacidade dele. A voz do iPhone \
            funciona sem enviar nada. Suas chaves ficam no Keychain do iPhone e não entram em backups.
            """)
            .font(.body)
            .padding(20)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .navigationTitle("Privacidade")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Texto do "Sobre" (SO1, seção 15).
enum AboutCopy {
    static let whatItDoes = "O Lê pra Mim transforma artigos e documentos em áudio, para você ouvir "
        + "quando não dá para ler: no trânsito, no transporte público, na academia, cozinhando."
    static let bringYourOwnVoiceTitle = "Traga sua própria voz de IA"
    static let bringYourOwnVoice = "Em vez de uma assinatura, você usa a voz do iPhone de graça ou conecta "
        + "a sua própria chave da OpenAI, do Google Gemini ou da ElevenLabs. Você escolhe a voz, paga direto "
        + "ao provedor só o que usar, e o app não fica no meio."
    static let privacy = "Seus textos ficam no seu iPhone. A chave fica no Keychain e só é enviada ao "
        + "provedor que você escolheu. Sem conta, sem servidor nosso, sem rastreamento."
}

/// T21 — Sobre: o que o app faz, "traga sua própria voz de IA", versão,
/// repositório e créditos de terceiros.
struct AboutView: View {
    @State private var showOnboarding = false
    /// Versão do Info.plist.
    private var version: String {
        let short = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "1"
        return "\(short) (\(build))"
    }

    /// Lista.
    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 12) {
                    Text(AboutCopy.whatItDoes)
                    Text(AboutCopy.bringYourOwnVoiceTitle).font(.headline)
                    Text(AboutCopy.bringYourOwnVoice)
                    Text(AboutCopy.privacy)
                }
                .padding(.vertical, 4)
            }
            Section {
                Button(OnboardingContent.replay) { showOnboarding = true }
                LabeledContent("Versão", value: version)
                if let url = URL(string: "https://github.com/asiqueira1973/le-pra-mim") {
                    Link("Código no GitHub", destination: url)
                }
            }
            Section("Código aberto") {
                if let url = URL(string: "https://github.com/mozilla/readability") {
                    Link(destination: url) {
                        LabeledContent("Readability.js 0.6.0", value: "Apache-2.0, © Mozilla")
                    }
                }
                if let url = URL(string: "https://github.com/weichsel/ZIPFoundation") {
                    Link(destination: url) {
                        LabeledContent("ZIPFoundation 0.9.21", value: "MIT, © Thomas Zoechling")
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .fullScreenCover(isPresented: $showOnboarding) {
            OnboardingView { showOnboarding = false }
                .preferredColorScheme(RootView.scheme(Preferences().appearance))
        }
        .navigationTitle("Sobre o Lê pra Mim")
        .navigationBarTitleDisplayMode(.inline)
    }
}
