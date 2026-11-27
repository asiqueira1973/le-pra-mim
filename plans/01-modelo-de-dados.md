# Plano 01 — Épico 8.1: modelo de dados e repositórios

Aprovado em 27/11/2026.

## Arquivos que mudam (em ordem)
1. `LePraMim/Data/Enums.swift` — os 7 enums da seção 7.1 (`String`, `Codable`), com os valores do `.dbml`.
2. `LePraMim/Data/Schema/SchemaV1.swift` — `SchemaV1: VersionedSchema` com `ItemBiblioteca`, `GeracaoAudio`, `Trecho`, `SessaoEscuta`, `RegistroGasto` (propriedades em português, A4); `.externalStorage` em `texto` e `imagemCapa`; índices `criadoEm`, `arquivado`, `estadoLeitura`; `.cascade` item→geração→trechos; `.nullify` item→sessões.
3. `LePraMim/Data/MigrationPlan.swift` — `LePraMimMigrationPlan` sem estágios.
4. `LePraMim/Data/LocalStore.swift` (nome trocado de `AppStore.swift` para não confundir com a App Store) — pasta do App Group, `LePraMim.store`, pastas `Audio/` e `Inbox/`; container em disco ou em memória (testes e `-demoData`).
5. `LePraMim/Data/AudioStorage.swift` — caminhos relativos à pasta `Audio/` e remoção de arquivos.
6. `LePraMim/Domain/AppClock.swift` e `Domain/TextLimits.swift` — relógio injetável (seção 22) e limites da R2.
7. `LePraMim/Data/LibraryRepository.swift` — `save` (R2, `contagemCaracteres`, `atualizadoEm`) e `delete` (arquivos antes do registro).
8. `LePraMim/Generation/GenerationStore.swift` — `@ModelActor`: `createGeneration`, `markChunkReady` (3 campos desnormalizados + `RegistroGasto`, numa transação, R10), `resumePending` (R11), `removeAudio`.
9. `LePraMim/Data/AudioJanitor.swift` — `sweep()` remove órfãos de `Audio/`.
10. Testes em `LePraMimTests/Data/`.

## Riscos
- Depois do commit, `SchemaV1.swift` fica imutável pelo hook; editar antes do primeiro release exige autorização do Alexandre.
- SwiftData exige relacionamentos opcionais na prática: `GeracaoAudio.item` e `Trecho.geracao` ficam opcionais no Swift, obrigatórios pela regra do repositório.
- Unicidade `(geracao, ordem)` não é expressável com `#Unique` sobre relacionamento; o `GenerationStore` garante ao criar os trechos.
- R14 (antiga geração tocável até o trecho 0 da nova) conflita com 0..1 geração por item; resolvido no 8.7 sem mudar o schema (a nova geração só é ligada ao item quando o trecho 0 ficar pronto).
- O custo de cada trecho (R9/R10) vem de quem chama `markChunkReady`; a `TabelaPrecos` entra no 8.5/8.6.

## Testes que provam
- Criar/apagar item com geração: arquivos somem do disco, geração e trechos somem.
- `markChunkReady` atualiza `trechosProntos`, `caracteresEnviados`, `duracaoTotalSegundos`, cria `RegistroGasto` (provedor pago) e conclui a geração no último trecho; voz do iPhone não cria `RegistroGasto`.
- Apagar item mantém `SessaoEscuta` com `item = nil`.
- App e Share Extension resolvem o mesmo App Group e o mesmo caminho de store.
- `resumePending`: trechos `gerando` → `pendente`; devolve gerações `gerando`, não `pausada`.
- `save`: recusa texto vazio e > 200.000 caracteres (E5); recalcula contagem e carimba data.
- `AudioJanitor.sweep` apaga só o órfão.
- Nos testes, `ModelContext(container)`, nunca `container.mainContext`.

## Divergências encontradas na implementação
- Índice em `estadoLeitura` não existe: o SwiftData grava enum como propriedade composta e recusa índice nela (`Can't create an index element with composite property`). Ficam os índices de `criadoEm` e `arquivado`; o filtro por estado de leitura é em memória (até 500 itens, alvo 17.3).
- `markChunkReady` faz todas as mudanças no mesmo contexto e grava com um único `save()` em vez de `ModelContext.transaction { }`, que no Swift 6 exige mandar o modelo para fora do isolamento do actor. O efeito é o mesmo: grava tudo ou nada.
- `GenerationStore` implementa `ModelActor` à mão (sem o macro `@ModelActor`) para receber a pasta de áudio e o relógio no init.
- `LibraryRepository.activeItems()` entrou já no 8.1 (itens não arquivados por `criadoEm` decrescente), porque os testes precisam ler pelo repositório; filtros e busca ficam no 8.9.
- `createGeneration` recusa item que já tem geração (`itemJaTemGeracao`), para não deixar geração órfã.

## Pendências para o épico 8.7 (achados do verificador)
- R14: regerar com outra voz precisa de um caminho próprio no `GenerationStore` (a nova geração só substitui a antiga quando o trecho 0 ficar pronto).
- `AudioJanitor.sweep()` só pode rodar sem geração ativa (na abertura, antes da fila).
- Geração `pendente` sobrevivente a um encerramento do app também precisa voltar à fila.
- O Player precisa tolerar trecho `pronto` cujo arquivo sumiu (exclusão com `save` que falhou).
