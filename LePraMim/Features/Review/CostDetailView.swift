import SwiftUI

/// T9 — Custo estimado (detalhe): como a estimativa é calculada (R9), o preço
/// de referência do modelo e a nota CU2.
struct CostDetailView: View {
    let model: ReviewModel

    /// Lista com a fórmula, os valores e a nota.
    var body: some View {
        List {
            let cost = model.cost
            Section {
                LabeledContent("Custo estimado", value: model.costText)
                LabeledContent("Duração estimada", value: model.durationText)
                if let perMinute = cost.precoPorMinuto {
                    LabeledContent("Preço de referência", value: "US$ \(Self.price(perMinute))/min")
                }
                if let modelo = model.voice.modelo {
                    LabeledContent("Modelo", value: modelo)
                }
            } footer: {
                footer(cost)
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Custo estimado")
        .navigationBarTitleDisplayMode(.inline)
    }

    /// Explicação da fórmula e nota CU2; a voz do iPhone é grátis (CU1).
    @ViewBuilder private func footer(_ cost: CostEstimate) -> some View {
        if cost.creditos != nil {
            Text("Créditos = caracteres × multiplicador do modelo.")
        } else if let reference = cost.referencia {
            Text("Duração estimada × preço por minuto do modelo.\n\n"
                 + "Estimativa com preços de referência de \(Estimates.mesAno(reference)). "
                 + "A cobrança real é feita pelo provedor na sua conta.")
        }
    }

    /// Preço por minuto com 3 casas ("0,009").
    private static func price(_ value: Double) -> String {
        value.formatted(.number.precision(.fractionLength(3)).locale(Locale(identifier: "pt_BR")))
    }
}
