import SwiftUI

/// Uma linha da Biblioteca (T2): capa ou ícone do tipo, título em 2 linhas,
/// fonte e duração, barra fina de escuta, indicador de geração e selo "Novo".
struct LibraryRowView: View {
    let row: LibraryRow
    @Environment(\.dynamicTypeSize) private var typeSize

    /// Linha.
    var body: some View {
        // Nos tamanhos de acessibilidade (até AX3, 17.6) o texto não é cortado:
        // título e fonte sem limite de linhas e o selo abaixo do título.
        let large = typeSize.isAccessibilitySize
        HStack(alignment: .top, spacing: 12) {
            if !large { cover }
            VStack(alignment: .leading, spacing: 4) {
                let titleStack = large ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
                    : AnyLayout(HStackLayout(alignment: .firstTextBaseline))
                titleStack {
                    Text(row.title)
                        .font(.headline)
                        .lineLimit(large ? nil : 2)
                    if row.isNew {
                        Text("Novo")
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            // Neutro: o laranja fica para geração, retomar e estado ativo (seção 16).
                            .background(Color(uiColor: .tertiarySystemFill), in: Capsule())
                            .foregroundStyle(Color.primary)
                    }
                }
                Text([row.source, row.durationText].compactMap { $0 }.joined(separator: " · "))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(large ? nil : 1)
                status
                if row.listenProgress > 0 {
                    ProgressView(value: row.listenProgress)
                        .tint(Color.primary)
                        .accessibilityLabel("Progresso de escuta")
                }
            }
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }

    /// Indicador de geração: "Gerando n de total" (laranja), pausa laranja ou
    /// erro em vermelho do sistema (seção 16).
    @ViewBuilder private var status: some View {
        if let text = row.generatingText {
            Text(text)
                .font(.caption.weight(.semibold))
                .foregroundStyle(Color.accentColor)
        } else if row.generationStatus == .pausada {
            Image(systemName: "pause.circle.fill")
                .foregroundStyle(Color.accentColor)
                .accessibilityLabel("Geração pausada")
        } else if row.generationStatus == .falhou {
            Image(systemName: "exclamationmark.circle.fill")
                .foregroundStyle(.red)
                .accessibilityLabel("Geração com erro")
        }
    }

    /// Capa pequena ou ícone do tipo de documento.
    @ViewBuilder private var cover: some View {
        if let data = row.cover, let image = UIImage(data: data) {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: 56, height: 56)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .accessibilityHidden(true)
        } else {
            Image(systemName: Self.icon(row.documentType))
                .font(.title3)
                .foregroundStyle(.secondary)
                .frame(width: 56, height: 56)
                .background(Color(uiColor: .secondarySystemFill), in: RoundedRectangle(cornerRadius: 8))
                .accessibilityHidden(true)
        }
    }

    /// SF Symbol do tipo: link para artigo, documento para arquivo.
    static func icon(_ type: TipoDocumento?) -> String {
        switch type {
        case .pdf: "doc.richtext"
        case .docx, .rtf: "doc.text"
        case .txt, .md: "text.alignleft"
        case .html: "chevron.left.forwardslash.chevron.right"
        case nil: "link"
        }
    }
}

/// Linha em esqueleto enquanto a lista carrega (T2).
struct LibrarySkeletonRow: View {
    /// Retângulos cinza no lugar do conteúdo.
    var body: some View {
        HStack(spacing: 12) {
            RoundedRectangle(cornerRadius: 8).fill(Color(uiColor: .secondarySystemFill)).frame(width: 56, height: 56)
            VStack(alignment: .leading, spacing: 8) {
                RoundedRectangle(cornerRadius: 4).fill(Color(uiColor: .secondarySystemFill)).frame(height: 14)
                RoundedRectangle(cornerRadius: 4).fill(Color(uiColor: .secondarySystemFill)).frame(width: 140, height: 10)
            }
        }
        .padding(.vertical, 4)
        .accessibilityHidden(true)
    }
}
