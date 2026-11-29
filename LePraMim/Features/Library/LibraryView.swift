import SwiftUI

/// T2 — Biblioteca: título grande, busca, filtros, lista de itens, + e Ajustes,
/// mini player no rodapé (critério 8.9).
struct LibraryView: View {
    let services: AppServices
    @State private var filter: LibraryFilter = .todos
    @State private var search = ""
    @State private var rows: [LibraryRow] = []
    @State private var loaded = false
    @State private var showAdd = false
    @State private var showSettings = false
    @State private var showPlayer = false
    @State private var review: ReviewModel?
    @State private var pendingDelete: LibraryRow?
    @State private var exported: ExportedFile?
    @State private var lastExport: URL?
    @State private var exportFailed = false
    @State private var listenRows: [LibraryRow] = []
    @State private var showListenToday = false
    /// Revisar para confirmar o custo ao pôr na fila "Ouvir hoje" com voz paga.
    @State private var listenReview: ReviewModel?

    /// Lista com estados vazio, carregando e itens.
    var body: some View {
        NavigationStack {
            List {
                Section {
                    Picker("Filtro", selection: $filter) {
                        ForEach(LibraryFilter.allCases) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
                if !listenRows.isEmpty, filter == .todos, search.isEmpty {
                    Section {
                        ListenTodayCard(rows: listenRows, onOpen: { showListenToday = true }, onPlayAll: {
                            Task { if await services.playListenToday() { showPlayer = true } }
                        })
                    }
                }
                if !loaded {
                    ForEach(0..<5, id: \.self) { _ in LibrarySkeletonRow() }
                } else {
                    ForEach(rows) { row in
                        Button { open(row) } label: { LibraryRowView(row: row) }
                            .foregroundStyle(Color.primary)
                            .swipeActions(edge: .trailing) {
                                Button("Arquivar") { services.setArchived(row.id, true) }
                                    .tint(.gray)
                            }
                            .contextMenu { LibraryContextMenu(row: row, services: services,
                                                              onListenToday: { toggleListenToday(row) },
                                                              onRegenerate: { regenerate(row) },
                                                              onExport: { export(row) },
                                                              onDelete: { pendingDelete = row }) }
                    }
                }
            }
            .listStyle(.plain)
            .overlay {
                if loaded, rows.isEmpty, search.isEmpty, filter == .todos {
                    ContentUnavailableView {
                        Label("Nada para ouvir ainda", systemImage: "headphones")
                    } description: {
                        Text("Toque em + para colar um link ou escolher um documento. "
                             + "Você também pode compartilhar uma página do Safari com o Lê pra Mim.")
                    }
                }
            }
            .navigationTitle("Biblioteca")
            .searchable(text: $search)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { showSettings = true } label: { Image(systemName: "gearshape") }
                        .accessibilityLabel("Ajustes")
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showAdd = true } label: { Image(systemName: "plus") }
                        .accessibilityLabel("Adicionar")
                }
            }
            .safeAreaInset(edge: .bottom) {
                // Item ouvido até o fim sai do rodapé; abrir o item de novo o traz de volta.
                if services.player.snapshot != nil, !services.player.isFinished {
                    MiniPlayerView(player: services.player) { showPlayer = true }
                }
            }
        }
        .task(id: ReloadKey(filter: filter, search: search, version: services.libraryVersion)) { reload() }
        .sheet(isPresented: $showAdd) {
            AddFlowView(services: services) { itemID, createdAudio in
                showAdd = false
                if createdAudio { Task { await openPlayer(itemID) } }
            }
        }
        .sheet(isPresented: $showSettings) {
            SettingsView(generations: services.generations, services: services)
        }
        .sheet(item: $review) { model in
            ReviewView(model: model, library: services.library, generations: services.generations,
                       enqueue: { await services.enqueue($0) },
                       onFinish: { _ in review = nil; services.libraryChanged() },
                       onAudioCreated: { itemID in review = nil; Task { await openPlayer(itemID) } })
        }
        .sheet(item: $listenReview) { model in
            ReviewView(model: model, library: services.library, generations: services.generations,
                       enqueue: { await services.enqueue($0) },
                       onFinish: { _ in listenReview = nil; services.libraryChanged() },
                       onAudioCreated: { _ in listenReview = nil; services.libraryChanged() })
        }
        .sheet(isPresented: $showListenToday) {
            ListenTodayView(services: services) {
                showListenToday = false
                showPlayer = true
            }
        }
        .fullScreenCover(isPresented: $showPlayer) {
            PlayerView(player: services.player, services: services)
        }
        .alert(ExportAction.failureMessage, isPresented: $exportFailed) {
            Button("OK", role: .cancel) {}
        }
        // Fechar a folha de qualquer jeito (botão ou gesto) apaga o temporário (R15).
        .sheet(item: $exported, onDismiss: { lastExport.map(AudioExporter.cleanUp) }, content: { file in
            ExportShareSheet(file: file) { exported = nil }
                .onAppear { lastExport = file.url }
        })
        // Compartilhamento que não pôde ser salvo (E2, E5): avisa uma vez.
        .alert(services.inboxFailureMessage ?? "",
               isPresented: Binding(get: { services.inboxFailureMessage != nil },
                                    set: { if !$0 { services.acknowledgeInboxFailures() } })) {
            Button("OK", role: .cancel) { services.acknowledgeInboxFailures() }
        }
        .alert(pendingDelete.map { "Apagar \"\($0.title)\"? O texto e o áudio serão removidos deste iPhone." } ?? "",
               isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } })) {
            Button("Apagar", role: .destructive) {
                if let row = pendingDelete { Task { await services.delete(row.id) } }
            }
            Button("Cancelar", role: .cancel) {}
        }
    }

    /// Recarrega as linhas (filtro e busca juntos).
    private func reload() {
        rows = services.queries.rows(filter: filter, search: search)
        listenRows = services.queries.rows(ids: services.listenToday.ids)
        loaded = true
    }

    /// Tocar no item: player se tem áudio; Revisar se ainda não tem (T2).
    private func open(_ row: LibraryRow) {
        if row.hasAudio {
            Task { await openPlayer(row.id) }
        } else if let item = try? services.library.item(id: row.id) {
            services.badges.clear(row.id)
            services.libraryChanged()
            review = ReviewModel(item: item, regenerate: false)
        }
    }

    /// "Adicionar ao Ouvir hoje" / "Remover do Ouvir hoje" (R25).
    private func toggleListenToday(_ row: LibraryRow) {
        if services.listenToday.contains(row.id) {
            services.removeFromListenToday(row.id)
        } else {
            Task { listenReview = await services.addToListenToday(row.id) }
        }
    }

    /// "Exportar áudio" (R15).
    private func export(_ row: LibraryRow) {
        Task {
            exported = await ExportAction.run(itemID: row.id, store: services.generations)
            exportFailed = exported == nil
        }
    }

    /// "Gerar de novo com outra voz" (R14).
    private func regenerate(_ row: LibraryRow) {
        guard let item = try? services.library.item(id: row.id) else { return }
        review = ReviewModel(item: item, regenerate: true)
    }

    /// Abre o player (T10).
    private func openPlayer(_ itemID: UUID) async {
        await services.openInPlayer(itemID)
        showPlayer = true
    }

    /// Chave de recarga da lista.
    private struct ReloadKey: Equatable {
        let filter: LibraryFilter
        let search: String
        let version: Int
    }
}

/// Menu de contexto do item (T2): Ouvir hoje (R25), Arquivar, Apagar, Gerar de novo com outra
/// voz, Remover áudio, Compartilhar link e Exportar áudio (só quando a R15 permite).
struct LibraryContextMenu: View {
    let row: LibraryRow
    let services: AppServices
    let onListenToday: () -> Void
    let onRegenerate: () -> Void
    let onExport: () -> Void
    let onDelete: () -> Void

    /// Itens do menu.
    var body: some View {
        if services.listenToday.contains(row.id) {
            Button(action: onListenToday) { Label(ListenTodayCopy.remove, systemImage: "minus.circle") }
        } else {
            Button(action: onListenToday) { Label(ListenTodayCopy.add, systemImage: "text.badge.plus") }
        }
        Button { services.setArchived(row.id, true) } label: { Label("Arquivar", systemImage: "archivebox") }
        if row.hasAudio {
            Button(action: onRegenerate) { Label("Gerar de novo com outra voz", systemImage: "waveform") }
            Button { Task { await services.removeAudio(row.id) } } label: {
                Label("Remover áudio", systemImage: "speaker.slash")
            }
        }
        if let address = row.urlOrigem, let url = URL(string: address) {
            ShareLink(item: url) { Label("Compartilhar link", systemImage: "square.and.arrow.up") }
        }
        if row.canExport {
            Button(action: onExport) { Label("Exportar áudio", systemImage: "square.and.arrow.down") }
        }
        Button(role: .destructive, action: onDelete) { Label("Apagar", systemImage: "trash") }
    }
}
