import SwiftUI

/// T5 — Revisar e salvar (folha). Mostra título, duração e fonte, a voz e o
/// custo estimado, e leva a Editar texto e Detalhes da importação. "Salvar"
/// guarda só o texto; "Criar áudio" cria item + geração (critério 8.3).
struct ReviewView: View {
    @State var model: ReviewModel
    let library: LibraryRepository
    let generations: GenerationStore
    /// Põe a geração na fila (épico 8.7); nulo nas prévias.
    var enqueue: ((UUID) async -> Void)?
    /// Chamado ao fechar: com o id do item salvo, ou nulo se cancelou.
    let onFinish: (UUID?) -> Void
    /// "Criar áudio" concluído: abre o player do item (T10, "Preparando").
    var onAudioCreated: ((UUID) -> Void)?

    @State private var showVoicePicker = false
    @State private var showLongTextWarning = false
    @State private var errorMessage: String?

    /// Lista agrupada com as linhas da T5 e o botão "Criar áudio" no rodapé.
    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(model.document.titulo)
                            .font(.headline)
                        Text(model.subtitle)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                    .accessibilityElement(children: .combine)
                }
                Section {
                    Button { showVoicePicker = true } label: {
                        SheetRowLabel(title: "Voz", value: model.voice.displayText)
                    }
                    .foregroundStyle(Color.primary)
                    NavigationLink {
                        CostDetailView(model: model)
                    } label: {
                        LabeledContent("Custo estimado", value: model.costText)
                    }
                }
                Section {
                    if model.mode.canEditText {
                        NavigationLink("Editar texto") {
                            EditTextView(text: model.document.texto) { model.updateText($0) }
                        }
                    }
                    NavigationLink("Detalhes da importação") {
                        ImportDetailsView(document: model.document, importedAt: model.importedAt)
                    }
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Revisar")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar") { onFinish(nil) }
                }
                if model.mode.canEditText {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Salvar", action: save)
                            .disabled(!model.canSave || model.isCreatingAudio)
                    }
                }
            }
            .safeAreaInset(edge: .bottom) {
                Button(action: tapCreateAudio) {
                    Text("Criar áudio")
                        .frame(maxWidth: .infinity)
                }
                .primaryAction()
                .disabled(!model.canSave || model.isCreatingAudio)
                .padding(.horizontal, 20)
                .padding(.bottom, 8)
                .background(.bar)
            }
            .sheet(isPresented: $showVoicePicker) {
                VoicePickerView(model: model)
                    .presentationDetents([.medium, .large])
            }
            .alert(model.longTextWarningMessage, isPresented: $showLongTextWarning) {
                Button("Criar áudio") { Task { await createAudio() } }
                Button("Cancelar", role: .cancel) {}
            }
            .alert(errorMessage ?? "", isPresented: Binding(get: { errorMessage != nil }, set: { if !$0 { errorMessage = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    /// "Salvar": grava só o texto e fecha.
    private func save() {
        do {
            let item = try model.save(using: library)
            onFinish(item.id)
        } catch {
            errorMessage = Self.message(for: error)
        }
    }

    /// "Criar áudio": com provedor pago e texto longo, mostra antes o A-CUSTO.
    private func tapCreateAudio() {
        if model.needsLongTextWarning {
            showLongTextWarning = true
        } else {
            Task { await createAudio() }
        }
    }

    /// Cria item + geração, põe na fila e abre o player em "Preparando".
    private func createAudio() async {
        do {
            guard let created = try await model.createAudio(library: library, generations: generations) else { return }
            await enqueue?(created.generation)
            onAudioCreated?(created.item)
        } catch {
            errorMessage = Self.message(for: error)
        }
    }

    /// Mensagem para o erro ao salvar: E5 quando o texto passa do limite; nos
    /// demais casos, a primeira frase de SH2 ("Não foi possível salvar."), já
    /// que a seção 15 não tem texto próprio para falha de gravação.
    private static func message(for error: any Error) -> String {
        if (error as? LibraryError) == .textoGrandeDemais { return ImportError.textoGrandeDemais.message }
        return "Não foi possível salvar."
    }
}

extension ReviewModel.Mode {
    /// "Editar texto" e "Salvar" não aparecem em "Gerar de novo com outra voz".
    var canEditText: Bool {
        if case .regenerate = self { return false }
        return true
    }
}
