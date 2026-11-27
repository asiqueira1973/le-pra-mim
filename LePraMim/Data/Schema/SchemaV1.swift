import Foundation
import SwiftData

/// Primeira versão do schema SwiftData do Lê pra Mim (spec, seção 7).
/// Publicado, é imutável: qualquer mudança vira `SchemaV2` com um estágio no
/// `LePraMimMigrationPlan` (guardrail G2, hook `guard-schema.sh`).
/// Propriedades em português `lowerCamelCase` (assunção A4), mapeadas 1:1 para
/// o `snake_case` do `modelo-le-pra-mim.dbml`.
enum SchemaV1: VersionedSchema {
    /// Versão 1.0.0 do schema.
    static var versionIdentifier: Schema.Version { Schema.Version(1, 0, 0) }

    /// As cinco entidades da seção 7.2.
    static var models: [any PersistentModel.Type] {
        [ItemBiblioteca.self, GeracaoAudio.self, Trecho.self, SessaoEscuta.self, RegistroGasto.self]
    }

    /// Artigo ou documento importado (seção 7.2). Tem 0..1 geração de áudio.
    /// Exclusão: hard delete; a geração e os trechos vão junto (`.cascade`) e
    /// as sessões de escuta ficam com `item = nil` (`.nullify`).
    @Model
    final class ItemBiblioteca {
        // Índices da seção 7.2. `estadoLeitura` fica de fora: o SwiftData guarda
        // enum como propriedade composta e não indexa composta (divergência
        // registrada em plans/01-modelo-de-dados.md). O filtro por estado é
        // feito em memória sobre a lista já filtrada por `arquivado`.
        #Index<ItemBiblioteca>([\.criadoEm], [\.arquivado])

        @Attribute(.unique) var id: UUID
        var titulo: String
        var autor: String?
        var origem: OrigemItem
        var urlOrigem: String?
        var dominio: String?
        var nomeArquivo: String?
        var tipoDocumento: TipoDocumento?
        /// Texto limpo pela regra R3, que vai para a voz.
        @Attribute(.externalStorage) var texto: String
        var contagemCaracteres: Int
        /// Código BCP-47 detectado (R22); nulo se a detecção for inconclusiva.
        var idioma: String?
        /// `og:image` reduzida a 300 px; nulo se não houver.
        @Attribute(.externalStorage) var imagemCapa: Data?
        var estadoLeitura: EstadoLeitura
        var posicaoSegundos: Double
        var arquivado: Bool
        var arquivadoEm: Date?
        var criadoEm: Date
        var atualizadoEm: Date
        var ultimaEscutaEm: Date?

        /// Geração de áudio do item (0..1); nulo = só texto.
        @Relationship(deleteRule: .cascade, inverse: \GeracaoAudio.item)
        var geracao: GeracaoAudio?

        /// Sessões de escuta do item; sobrevivem à exclusão com `item = nil`.
        @Relationship(deleteRule: .nullify, inverse: \SessaoEscuta.item)
        var sessoes: [SessaoEscuta] = []

        /// Cria um item com os campos obrigatórios da seção 7.2 e os padrões
        /// (`nao_ouvido`, posição 0, não arquivado, datas = `agora`).
        /// `contagemCaracteres` começa igual ao tamanho do texto e é
        /// recalculada pelo `LibraryRepository.save(_:)`.
        init(
            id: UUID = UUID(),
            titulo: String,
            origem: OrigemItem,
            texto: String,
            autor: String? = nil,
            urlOrigem: String? = nil,
            dominio: String? = nil,
            nomeArquivo: String? = nil,
            tipoDocumento: TipoDocumento? = nil,
            idioma: String? = nil,
            imagemCapa: Data? = nil,
            agora: Date = Date()
        ) {
            self.id = id
            self.titulo = titulo
            self.autor = autor
            self.origem = origem
            self.urlOrigem = urlOrigem
            self.dominio = dominio
            self.nomeArquivo = nomeArquivo
            self.tipoDocumento = tipoDocumento
            self.texto = texto
            self.contagemCaracteres = texto.count
            self.idioma = idioma
            self.imagemCapa = imagemCapa
            self.estadoLeitura = .naoOuvido
            self.posicaoSegundos = 0
            self.arquivado = false
            self.arquivadoEm = nil
            self.criadoEm = agora
            self.atualizadoEm = agora
            self.ultimaEscutaEm = nil
        }
    }

    /// Áudio de um item com um provedor e uma voz (seção 7.2).
    /// `trechosProntos`, `caracteresEnviados` e `duracaoTotalSegundos` são
    /// desnormalizados e só mudam em `GenerationStore.markChunkReady` (7.7).
    @Model
    final class GeracaoAudio {
        @Attribute(.unique) var id: UUID
        /// Item dono da geração. Opcional só por exigência do SwiftData; o
        /// `GenerationStore` nunca cria geração sem item.
        var item: ItemBiblioteca?
        var provedor: Provedor
        /// Nulo para a voz do iPhone.
        var modelo: String?
        var vozId: String
        var vozNome: String
        var status: StatusGeracao
        var totalTrechos: Int
        var trechosProntos: Int
        var caracteresEnviados: Int
        /// Em USD; nulo para voz do iPhone e ElevenLabs (R9).
        var custoEstimadoMin: Double?
        var custoEstimadoMax: Double?
        /// Só ElevenLabs (R9).
        var creditosEstimados: Int?
        var duracaoTotalSegundos: Double
        var erroCodigo: String?
        /// Mensagem amigável da seção 15; nunca contém a chave de API.
        var erroMensagem: String?
        var iniciadaEm: Date
        var concluidaEm: Date?

        /// Trechos da geração, em `ordem`; apagados junto (`.cascade`).
        @Relationship(deleteRule: .cascade, inverse: \Trecho.geracao)
        var trechos: [Trecho] = []

        /// Cria uma geração `pendente` sem trechos prontos (seção 12.1).
        init(
            id: UUID = UUID(),
            provedor: Provedor,
            modelo: String?,
            vozId: String,
            vozNome: String,
            totalTrechos: Int,
            custoEstimadoMin: Double? = nil,
            custoEstimadoMax: Double? = nil,
            creditosEstimados: Int? = nil,
            agora: Date = Date()
        ) {
            self.id = id
            self.provedor = provedor
            self.modelo = modelo
            self.vozId = vozId
            self.vozNome = vozNome
            self.status = .pendente
            self.totalTrechos = totalTrechos
            self.trechosProntos = 0
            self.caracteresEnviados = 0
            self.custoEstimadoMin = custoEstimadoMin
            self.custoEstimadoMax = custoEstimadoMax
            self.creditosEstimados = creditosEstimados
            self.duracaoTotalSegundos = 0
            self.iniciadaEm = agora
        }
    }

    /// Pedaço de texto enviado ao provedor e o áudio resultante (seção 7.2).
    /// A unicidade de `(geracao, ordem)` é garantida pelo `GenerationStore`.
    @Model
    final class Trecho {
        @Attribute(.unique) var id: UUID
        /// Geração dona. Opcional só por exigência do SwiftData.
        var geracao: GeracaoAudio?
        /// 0-based.
        var ordem: Int
        var texto: String
        /// Offset no `ItemBiblioteca.texto` (transcrição, R20).
        var inicioCaractere: Int
        /// Exclusivo.
        var fimCaractere: Int
        var status: StatusTrecho
        var tentativas: Int
        /// Caminho relativo à pasta `Audio/`; nulo até `pronto`.
        var arquivoAudio: String?
        var formato: FormatoAudio?
        var duracaoSegundos: Double?
        var erroCodigo: String?

        /// Cria um trecho `pendente`, sem áudio e sem tentativas (seção 12.2).
        init(id: UUID = UUID(), ordem: Int, texto: String, inicioCaractere: Int, fimCaractere: Int) {
            self.id = id
            self.ordem = ordem
            self.texto = texto
            self.inicioCaractere = inicioCaractere
            self.fimCaractere = fimCaractere
            self.status = .pendente
            self.tentativas = 0
        }
    }

    /// Tempo realmente tocado num dia; base da tela Uso (seção 7.2, T17).
    @Model
    final class SessaoEscuta {
        @Attribute(.unique) var id: UUID
        /// Nulo depois que o item é apagado (`.nullify`).
        var item: ItemBiblioteca?
        /// Meia-noite do fuso local.
        var dia: Date
        var segundosOuvidos: Double
        var iniciadaEm: Date

        /// Cria uma sessão para o dia informado, sem tempo ouvido.
        init(id: UUID = UUID(), item: ItemBiblioteca?, dia: Date, agora: Date = Date()) {
            self.id = id
            self.item = item
            self.dia = dia
            self.segundosOuvidos = 0
            self.iniciadaEm = agora
        }
    }

    /// Um registro por trecho pronto ou amostra com provedor pago (R10).
    /// Independe do item, para a tela Uso não "desgastar" ao apagar itens.
    @Model
    final class RegistroGasto {
        @Attribute(.unique) var id: UUID
        var provedor: Provedor
        var modelo: String?
        var caracteres: Int
        /// Nulo para ElevenLabs e voz do iPhone.
        var custoEstimadoUsd: Double?
        /// Só ElevenLabs.
        var creditosEstimados: Int?
        var criadoEm: Date

        /// Cria o registro de gasto de um trecho ou amostra (R10).
        init(
            id: UUID = UUID(),
            provedor: Provedor,
            modelo: String?,
            caracteres: Int,
            custoEstimadoUsd: Double?,
            creditosEstimados: Int?,
            agora: Date = Date()
        ) {
            self.id = id
            self.provedor = provedor
            self.modelo = modelo
            self.caracteres = caracteres
            self.custoEstimadoUsd = custoEstimadoUsd
            self.creditosEstimados = creditosEstimados
            self.criadoEm = agora
        }
    }
}

// Apelidos da versão atual, usados pelo resto do app.
typealias ItemBiblioteca = SchemaV1.ItemBiblioteca
typealias GeracaoAudio = SchemaV1.GeracaoAudio
typealias Trecho = SchemaV1.Trecho
typealias SessaoEscuta = SchemaV1.SessaoEscuta
typealias RegistroGasto = SchemaV1.RegistroGasto
