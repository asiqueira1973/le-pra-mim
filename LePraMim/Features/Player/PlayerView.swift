import AVKit
import MediaPlayer
import SwiftUI

/// T10 — Player em tela cheia (épico 8.8). Fundo escuro com desfoque da capa,
/// transcrição sincronizada (R20), barra de progresso, ±15 s, velocidade,
/// AirPlay, volume e os estados da geração (G1, G2, E7, E8, E9, C3).
struct PlayerView: View {
    let player: PlayerController
    let services: AppServices
    @Environment(\.dismiss) private var dismiss
    @State private var scrubbing: Double?
    @State private var confirmCancel = false
    @State private var showRejectedChunk = false
    @State private var showDetails = false
    @State private var exported: ExportedFile?
    @State private var lastExport: URL?
    @State private var exportFailed = false
    @State private var review: ReviewModel?

    /// Monta a tela.
    var body: some View {
        ZStack {
            background
            VStack(spacing: 16) {
                // Arrastar para baixo fecha, só pelo topo (alça e título): na
                // tela inteira o gesto roubava o arrasto da barra de progresso.
                VStack(spacing: 16) {
                    HStack {
                        Button { dismiss() } label: {
                            Image(systemName: "chevron.down")
                                .font(.title3.weight(.semibold))
                                .frame(width: 44, height: 44)
                        }
                        .foregroundStyle(.white)
                        .accessibilityLabel("Fechar")
                        Spacer()
                        Capsule()
                            .fill(.white.opacity(0.4))
                            .frame(width: 36, height: 5)
                            .accessibilityHidden(true)
                        Spacer()
                        Color.clear.frame(width: 44, height: 44)
                    }
                    .padding(.top, 4)
                    header
                }
                .contentShape(Rectangle())
                .gesture(DragGesture(minimumDistance: 40).onEnded { value in
                    if value.translation.height > 120, abs(value.translation.width) < 80 { dismiss() }
                })
                generationBanner
                transcriptView
                progressBar
                controls
                bottomRow
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 12)
        }
        .preferredColorScheme(.dark)
        .alert("Cancelar a geração? O que já foi gerado será descartado. O valor já cobrado pelo provedor não volta.",
               isPresented: $confirmCancel) {
            Button("Cancelar geração", role: .destructive) { Task { await cancelGeneration() } }
            Button("Voltar", role: .cancel) {}
        }
        .sheet(isPresented: $showRejectedChunk) {
            NavigationStack {
                ScrollView { Text(player.snapshot?.failedChunk?.text ?? "").padding() }
                    .navigationTitle("Trecho")
                    .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.medium, .large])
        }
        .alert(ExportAction.failureMessage, isPresented: $exportFailed) {
            Button("OK", role: .cancel) {}
        }
        // Fechar a folha de qualquer jeito (botão ou gesto) apaga o temporário (R15).
        .sheet(item: $exported, onDismiss: { lastExport.map(AudioExporter.cleanUp) }, content: { file in
            ExportShareSheet(file: file) { exported = nil }
                .onAppear { lastExport = file.url }
        })
        .sheet(item: $review) { model in
            ReviewView(model: model, library: services.library, generations: services.generations,
                       enqueue: { await services.enqueue($0) }, onFinish: { _ in review = nil },
                       onAudioCreated: { _ in review = nil })
                .preferredColorScheme(nil)
        }
        .sheet(isPresented: $showDetails) {
            if let snapshot = player.snapshot {
                NavigationStack { ImportDetailsView(document: Self.document(from: snapshot), importedAt: snapshot.createdAt) }
            }
        }
    }

    // MARK: - Partes

    /// Fundo escuro com a capa desfocada.
    private var background: some View {
        PlayerBackground(cover: player.snapshot?.cover)
    }

    /// Título e fonte.
    private var header: some View {
        VStack(spacing: 4) {
            if let queue = player.queueLabel {
                Text(queue)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.white.opacity(0.6))
            }
            Text(player.snapshot?.title ?? "")
                .font(.headline)
                .foregroundStyle(.white)
                .multilineTextAlignment(.center)
                .lineLimit(2)
            if let source = player.snapshot?.source {
                Text(source)
                    .font(.footnote)
                    .foregroundStyle(.white.opacity(0.6))
            }
        }
        .accessibilityElement(children: .combine)
    }

    /// Faixa de estado da geração: progresso (G1), espera (G2), pausada por
    /// erro (E7/E8/E9/E1/E11) ou pela pessoa.
    @ViewBuilder private var generationBanner: some View {
        if let generation = player.snapshot?.generation {
            switch generation.status {
            case .pendente, .gerando:
                HStack {
                    Text(player.isWaitingForChunk ? "Gerando o próximo trecho…"
                         : GenerationMessages.progresso(generation.ready, de: generation.total))
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(Color.accentColor)
                    Spacer()
                    Button("Pausar geração") { Task { try? await services.queue.pause(generation.id) } }
                        .font(.footnote)
                        .foregroundStyle(.white)
                }
                .padding(12)
                .background(Color.accentColor.opacity(0.15), in: RoundedRectangle(cornerRadius: 12))
            case .pausada, .falhou:
                pausedBanner(generation)
            case .concluida, .cancelada:
                EmptyView()
            }
        }
    }

    /// Geração parada: mensagem da seção 15 e as ações de cada caso.
    private func pausedBanner(_ generation: GenerationInfo) -> some View {
        let code = player.snapshot?.errorCode
        return VStack(alignment: .leading, spacing: 10) {
            if let message = player.snapshot?.errorMessage {
                Text(message)
                    .font(.footnote)
                    .foregroundStyle(.white)
            }
            HStack(spacing: 12) {
                if code == GenerationErrorCode.textoRecusado, let chunk = player.snapshot?.failedChunk {
                    Button("Ver trecho") { showRejectedChunk = true }
                    Button("Pular trecho") {
                        Task { try? await services.queue.skipChunk(chunk.id, generationID: generation.id) }
                    }
                } else {
                    Button(code == nil ? "Retomar" : "Tentar de novo") {
                        Task { try? await services.queue.resume(generation.id) }
                    }
                    .foregroundStyle(Color.accentColor)
                }
            }
            .font(.footnote.weight(.semibold))
            .foregroundStyle(.white)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 12))
    }

    /// Transcrição: frase atual em destaque, as outras esmaecidas; rola
    /// sozinha; tocar numa frase pula para ela (R20). Trecho pulado em cinza.
    @ViewBuilder private var transcriptView: some View {
        if player.isPreparing {
            VStack(spacing: 12) {
                ProgressView().tint(.white)
                Text("Preparando o áudio…").font(.headline).foregroundStyle(.white)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollViewReader { proxy in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 14) {
                        ForEach(player.transcript.sentences) { sentence in
                            sentenceRow(sentence)
                        }
                    }
                    .padding(.vertical, 120)
                }
                .scrollIndicators(.hidden)
                .onChange(of: player.currentSentence) { _, index in
                    guard let index else { return }
                    withAnimation(.easeInOut(duration: 0.35)) { proxy.scrollTo(index, anchor: .center) }
                }
                .onAppear {
                    if let index = player.currentSentence { proxy.scrollTo(index, anchor: .center) }
                }
            }
        }
    }

    /// Uma frase da transcrição.
    private func sentenceRow(_ sentence: TranscriptSentence) -> some View {
        let isCurrent = sentence.id == player.currentSentence
        return Button {
            player.seek(toSentence: sentence.id)
        } label: {
            Text(sentence.text)
                .font(isCurrent ? .title2.weight(.semibold) : .title2)
                .foregroundStyle(sentence.skipped ? Color.gray : Color.white)
                .opacity(isCurrent ? 1 : 0.35)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .buttonStyle(.plain)
        .id(sentence.id)
        .accessibilityHint("Toque para ouvir a partir desta frase")
    }

    /// Barra de progresso com tempo decorrido e restante.
    private var progressBar: some View {
        // A barra nunca trava antes do áudio: se o áudio real passou da
        // estimativa (R6) durante a geração, o total acompanha.
        let total = max(player.timeline.displayDuration, player.currentTime, 1)
        let value = scrubbing ?? min(player.currentTime, total)
        return VStack(spacing: 4) {
            Slider(value: Binding(get: { value }, set: { scrubbing = $0 }), in: 0...total) { editing in
                if !editing, let target = scrubbing {
                    player.seek(to: target)
                    scrubbing = nil
                }
            }
            .tint(.white)
            .accessibilityLabel("Posição")
            .accessibilityValue(Self.time(value))
            HStack {
                Text(Self.time(value))
                Spacer()
                Text("-" + Self.time(max(0, total - value)))
            }
            .font(.caption.monospacedDigit())
            .foregroundStyle(.white.opacity(0.6))
        }
    }

    /// Voltar ao início, voltar 15 s, tocar/pausar, avançar 15 s. Um espaço
    /// vazio à direita mantém o tocar/pausar no centro.
    private var controls: some View {
        HStack(spacing: 32) {
            Button { player.seek(to: 0) } label: {
                Image(systemName: "backward.end.fill").font(.title2)
                    .frame(width: 44, height: 44)
            }
            .accessibilityLabel("Voltar ao início")
            Button { player.skip(by: -15) } label: {
                Image(systemName: "gobackward.15").font(.title)
            }
            .accessibilityLabel("Voltar 15 segundos")
            Button { player.togglePlayPause() } label: {
                Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.system(size: 52))
            }
            .accessibilityLabel(player.isPlaying ? "Pausar" : "Tocar")
            Button { player.skip(by: 15) } label: {
                Image(systemName: "goforward.15").font(.title)
            }
            .accessibilityLabel("Avançar 15 segundos")
            Color.clear.frame(width: 44, height: 44).accessibilityHidden(true)
        }
        .foregroundStyle(.white)
        .frame(minHeight: 64)
    }

    /// Volume, velocidade, AirPlay e menu (…).
    private var bottomRow: some View {
        VStack(spacing: 12) {
            VolumeSlider()
                .frame(height: 34)
                .accessibilityLabel("Volume")
            HStack {
                Menu {
                    ForEach(PlayerController.rates, id: \.self) { rate in
                        Button(Self.rateLabel(rate)) { player.setRate(rate) }
                    }
                } label: {
                    Text(Self.rateLabel(player.rate))
                        .font(.callout.weight(.semibold))
                        .frame(minWidth: 44, minHeight: 44)
                }
                .accessibilityLabel("Velocidade \(Self.rateLabel(player.rate))")
                Spacer()
                AirPlayButton()
                    .frame(width: 44, height: 44)
                    .accessibilityLabel("AirPlay")
                Spacer()
                moreMenu
            }
            .foregroundStyle(.white)
        }
    }

    /// Menu (…): Velocidade, Ouvir hoje (R25), Cancelar geração (em andamento), Gerar de novo com
    /// outra voz (R14), Exportar áudio (oculto para a voz do iPhone, R15),
    /// Compartilhar link e Detalhes.
    private var moreMenu: some View {
        Menu {
            Menu("Velocidade") {
                ForEach(PlayerController.rates, id: \.self) { rate in
                    Button(Self.rateLabel(rate)) { player.setRate(rate) }
                }
            }
            if let status = player.snapshot?.generation?.status, status != .concluida {
                Button("Cancelar geração", role: .destructive) { confirmCancel = true }
            }
            if let itemID = player.itemID {
                if services.listenToday.contains(itemID) {
                    Button(ListenTodayCopy.remove) { services.removeFromListenToday(itemID) }
                } else {
                    Button(ListenTodayCopy.add) { Task { review = await services.addToListenToday(itemID) } }
                }
            }
            if player.snapshot?.generation != nil {
                Button("Gerar de novo com outra voz") { regenerate() }
            }
            if AudioExportPolicy.canExport(status: player.snapshot?.generation?.status,
                                           provedor: player.snapshot?.generation?.provedor) {
                Button("Exportar áudio") { export() }
            }
            if let address = player.snapshot?.urlOrigem, let url = URL(string: address) {
                ShareLink("Compartilhar link", item: url)
            }
            Button("Detalhes") { showDetails = true }
        } label: {
            Image(systemName: "ellipsis")
                .font(.title3)
                .frame(width: 44, height: 44)
        }
        .accessibilityLabel("Mais opções")
    }

    // MARK: - Ações e formatação

    /// "Exportar áudio" (R15).
    private func export() {
        guard let itemID = player.itemID else { return }
        Task {
            exported = await ExportAction.run(itemID: itemID, store: services.generations)
            exportFailed = exported == nil
        }
    }

    /// "Gerar de novo com outra voz" (R14).
    private func regenerate() {
        guard let itemID = player.itemID, let item = try? services.library.item(id: itemID) else { return }
        review = ReviewModel(item: item, regenerate: true)
    }

    /// Cancela a geração (C3) e fecha o player se não sobrou áudio.
    private func cancelGeneration() async {
        guard let id = player.snapshot?.generation?.id else { return }
        try? await services.queue.cancel(id)
        await player.refresh()
        if player.timeline.chunks.isEmpty {
            player.stop()
            dismiss()
        }
    }

    /// "1×", "1,25×".
    static func rateLabel(_ rate: Double) -> String {
        rate.formatted(.number.precision(.fractionLength(0...2)).locale(Locale(identifier: "pt_BR"))) + "×"
    }

    /// "3:07" ou "1:02:03".
    static func time(_ seconds: Double) -> String {
        let total = Int(seconds.rounded(.down))
        let hours = total / 3_600
        let minutes = (total % 3_600) / 60
        let secs = total % 60
        return hours > 0 ? String(format: "%d:%02d:%02d", hours, minutes, secs) : String(format: "%d:%02d", minutes, secs)
    }

    /// Detalhes da importação (T8) a partir do retrato do player.
    static func document(from snapshot: PlayerSnapshot) -> ImportedDocument {
        ImportedDocument(titulo: snapshot.title, texto: snapshot.chunks.map(\.text).joined(separator: "\n\n"),
                         origem: snapshot.origem, urlOrigem: snapshot.urlOrigem,
                         dominio: snapshot.urlOrigem == nil ? nil : snapshot.source,
                         nomeArquivo: snapshot.urlOrigem == nil ? snapshot.source : nil, idioma: snapshot.idioma)
    }
}

/// Volume do sistema (`MPVolumeView`).
private struct VolumeSlider: UIViewRepresentable {
    /// Cria o controle de volume.
    func makeUIView(context: Context) -> MPVolumeView {
        let view = MPVolumeView(frame: .zero)
        view.tintColor = .white
        return view
    }

    /// Nada a atualizar.
    func updateUIView(_ uiView: MPVolumeView, context: Context) {}
}

/// Botão do AirPlay (`AVRoutePickerView`).
private struct AirPlayButton: UIViewRepresentable {
    /// Cria o botão.
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.tintColor = .white
        view.activeTintColor = .white
        view.prioritizesVideoDevices = false
        return view
    }

    /// Nada a atualizar.
    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}

/// Fundo do player (T10): preto com a capa desfocada por cima.
struct PlayerBackground: View {
    let cover: Data?

    /// Monta o fundo.
    var body: some View {
        // A capa fica num overlay do preto: assim o tamanho vem da tela e uma
        // capa larga não alarga o layout (bug de 28/11/2026).
        Color.black
            .overlay {
                if let cover, let image = UIImage(data: cover) {
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFill()
                        .blur(radius: 60)
                        .opacity(0.45)
                }
            }
            .clipped()
            .ignoresSafeArea()
        .accessibilityHidden(true)
    }
}
