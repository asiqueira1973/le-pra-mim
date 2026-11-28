# Lê pra Mim — Documentação técnica

Descreve o sistema **como ficou**, lido do código em `LePraMim/` e `LePraMimShare/` (entregável da seção 19 do `spec.md`). Onde o código difere do spec, a seção 8 diz o quê e por quê.

Regra de manutenção: toda mudança em schema, rotina de dados, provedor ou lógica de tela atualiza este documento no mesmo commit.

Sumário

1. Modelo de dados
2. Relacionamentos e cardinalidades
3. Regras na camada de dados
4. Mapa tela → dados e rotinas
5. Lógica das funcionalidades por tela
6. Provedores e política de tentativas
7. Como atualizar a `TabelaPrecos`
8. Divergências em relação ao spec
9. Perguntas abertas

---

## 1. Modelo de dados

### 1.1 Onde cada coisa fica

| O quê | Onde | Arquivo |
|---|---|---|
| Itens, gerações, trechos, sessões de escuta, gastos | SwiftData, arquivo `LePraMim.store` no container do App Group | `Data/Schema/SchemaV1.swift`, `Data/LocalStore.swift` |
| Áudio de cada trecho | Pasta `Audio/` do App Group: `Audio/<id da geração>/<ordem>.<formato>` | `Data/AudioStorage.swift` |
| O que a Share Extension recebe | Pasta `Inbox/` do App Group: um JSON por compartilhamento, `<recebidoEm em ms>-<uuid>.json` | `Shared/InboxEntry.swift` |
| Catálogo de modelos e vozes (cache de 24 h) | Pasta `Catalog/` do App Group: `Catalog/<provedor>.json` (nunca contém a chave) | `Providers/ProviderCatalog.swift` |
| Preferências, selo "Novo", trocas de voz em andamento | `UserDefaults` do App Group | `Domain/Preferences.swift`, `Import/NewBadgeStore.swift`, `Generation/ReplacementRegistry.swift` |
| Chaves de API | Keychain | `Providers/KeychainStore.swift` |
| Amostras de voz e áudio exportado | Diretório temporário do app, apagado depois de usar | `Features/Settings/ProviderSettingsModel.swift`, `Export/AudioExporter.swift` |

O identificador do App Group vem do `Info.plist` de cada target (`AppGroupIdentifier`, preenchido pelo `project.yml`), então app e extensão chegam ao mesmo store. Se o sistema não devolver o container, o app cai em Application Support para não ficar sem onde gravar; a extensão, nesse caso, mostra o erro SH2 em vez de gravar num lugar que o app nunca lê.

Versionamento: `SchemaV1` (versão 1.0.0) e `LePraMimMigrationPlan` (`Data/MigrationPlan.swift`), hoje com uma versão e nenhum estágio. Schema publicado é imutável: mudança vira `SchemaV2` com um `MigrationStage`.

### 1.2 Enums (`Data/Enums.swift`)

O valor bruto é o que fica gravado no banco (igual ao `modelo-le-pra-mim.dbml`).

| Enum (Swift) | Valor gravado | Significado |
|---|---|---|
| `OrigemItem` | `link` | Colado na tela Adicionar |
| | `compartilhamento` | Veio do Compartilhar (Share Extension) |
| | `documento` | Escolhido no app Arquivos |
| `TipoDocumento` | `pdf`, `docx`, `txt`, `md`, `rtf`, `html` | Formato do arquivo importado (nulo para link e compartilhamento) |
| `Provedor` | `voz_iphone` | Voz do sistema, grátis, sem rede |
| | `openai`, `gemini`, `elevenlabs` | Provedores pagos, com a chave da pessoa. `isPaid` é verdadeiro para os três |
| `StatusGeracao` | `pendente` | Pedida, esperando a fila |
| | `gerando` | Em andamento |
| | `pausada` | Parada pela pessoa ou por erro que permite retomar (E1, E8, E9, E11) |
| | `concluida` | Todos os trechos prontos. Estado final |
| | `falhou` | Chave recusada (E7). Retoma por "Tentar de novo" |
| | `cancelada` | Marcada só no instante do cancelamento; a geração é apagada no mesmo save, então não fica gravada |
| `StatusTrecho` | `pendente`, `gerando`, `pronto`, `falhou` | Ciclo de vida do trecho |
| `EstadoLeitura` | `nao_ouvido`, `em_andamento`, `concluido` | Progresso de escuta (R13) |
| `FormatoAudio` | `m4a`, `mp3`, `wav` | Formato do arquivo do trecho. Na prática só `m4a` (voz do iPhone, OpenAI, Gemini, silêncio do "Pular trecho") e `mp3` (ElevenLabs); `wav` existe no schema mas nenhum provedor grava |

Códigos de erro gravados em `GeracaoAudio.erroCodigo` e `Trecho.erroCodigo` (`Generation/GenerationMessages.swift`):

| Código | Quando | Copy |
|---|---|---|
| `chave_recusada` | 401/403, ou provedor pago sem chave no Keychain | E7 |
| `tentativas_esgotadas` | 429/5xx/timeout depois das 3 novas tentativas, ou resposta fora do formato | E8 |
| `texto_recusado` | 400 | E9 |
| `sem_conexao` | Sem internet | E1 |
| `modelo_indisponivel` | 404 (modelo não existe mais) | E11 |
| `pulado` | Só em trecho: a pessoa tocou "Pular trecho" | — (transcrição em cinza) |

### 1.3 Entidades (`Data/Schema/SchemaV1.swift`)

Nenhum seed: o primeiro uso começa com a Biblioteca vazia.

#### `ItemBiblioteca` — um artigo ou documento na biblioteca

| Campo | Tipo | Em linguagem de negócio |
|---|---|---|
| `id` | UUID, único | Identidade do item |
| `titulo` | String | Título extraído da página (Readability; na falta, o `<title>`; na falta, o domínio) ou o nome do arquivo sem extensão. Num compartilhamento, se o título extraído for só o domínio, vale o título que o Safari mandou |
| `autor` | String? | Assinatura (`byline`) da página; nulo quando a fonte não informa ou é documento |
| `origem` | OrigemItem | Como entrou |
| `urlOrigem` | String? | Endereço já limpo pela R1; nulo para documento |
| `dominio` | String? | Host sem `www.` (ex.: `exemplo.substack.com`); nulo para documento |
| `nomeArquivo` | String? | Nome do arquivo com extensão; nulo para link/compartilhamento |
| `tipoDocumento` | TipoDocumento? | Formato do arquivo; nulo para link/compartilhamento |
| `texto` | String, armazenamento externo | Texto limpo (R3) que vai para a voz. Editável na T7 |
| `contagemCaracteres` | Int | Tamanho do texto em caracteres; recalculado a cada `save` |
| `idioma` | String? | Código BCP-47 detectado nos primeiros 2.000 caracteres (R22); nulo se a confiança for < 0,6, e aí o app trata como pt-BR |
| `imagemCapa` | Data?, armazenamento externo | `og:image` baixada e reduzida a 300 px de largura (JPEG 0,8); nulo se não houver ou falhar |
| `estadoLeitura` | EstadoLeitura | Não ouvido / em andamento / concluído (R13). Começa `nao_ouvido` |
| `posicaoSegundos` | Double | Última posição tocada no áudio inteiro. Volta a 0 quando uma troca de voz (R14) se completa |
| `arquivado` | Bool | Fora da Biblioteca, visível em Arquivados. Nada é apagado |
| `arquivadoEm` | Date? | Quando foi arquivado; nulo enquanto não estiver |
| `criadoEm` | Date | Quando entrou (num compartilhamento, a hora em que a extensão recebeu) |
| `atualizadoEm` | Date | Último `save` pelo repositório |
| `ultimaEscutaEm` | Date? | Última vez que o player gravou posição; nulo se nunca tocou |
| `geracao` | GeracaoAudio? | O áudio atual do item (0..1). Nulo = só texto. Apagar o item apaga a geração (`.cascade`) |
| `sessoes` | [SessaoEscuta] | Inversa das sessões de escuta (`.nullify`). Não estava na tabela do spec; é o lado do relacionamento que o SwiftData exige |

Índices: `criadoEm` e `arquivado` (ver 8.1 sobre `estadoLeitura`).

#### `GeracaoAudio` — o áudio de um item com um provedor e uma voz

| Campo | Tipo | Em linguagem de negócio |
|---|---|---|
| `id` | UUID, único | Identidade da geração; também é o nome da pasta em `Audio/` |
| `item` | ItemBiblioteca? | Dono. Opcional só por exigência do SwiftData. Numa troca de voz em andamento fica nulo até o trecho 0 ficar pronto (ver `ReplacementRegistry`) |
| `provedor` | Provedor | Quem gera a voz |
| `modelo` | String? | Modelo escolhido (ex.: `gpt-4o-mini-tts`); nulo para a voz do iPhone |
| `vozId` | String | ID técnico da voz: nome no Gemini/OpenAI (`Kore`, `marin`), `voice_id` na ElevenLabs, `identifier` da voz no iOS |
| `vozNome` | String | Nome exibido |
| `status` | StatusGeracao | Ver 3.3 |
| `totalTrechos` | Int | Quantos trechos o texto virou (R5) |
| `trechosProntos` | Int | Quantos já estão prontos (inclui pulados). Desnormalizado para a lista |
| `caracteresEnviados` | Int | Soma dos caracteres dos trechos prontos e não pulados |
| `custoEstimadoMin` / `custoEstimadoMax` | Double? | Faixa em US$ calculada ao criar (R9, minutos arredondados para cima); nulo para voz do iPhone e ElevenLabs |
| `creditosEstimados` | Int? | Créditos estimados ao criar; só ElevenLabs |
| `duracaoTotalSegundos` | Double | Soma das durações reais dos trechos prontos |
| `erroCodigo` | String? | Último erro (tabela de códigos acima); limpo ao retomar |
| `erroMensagem` | String? | Copy da seção 15 para o erro; nunca contém a chave |
| `iniciadaEm` | Date | Quando foi pedida; ordena a retomada na abertura |
| `concluidaEm` | Date? | Quando ficou `concluida` |
| `trechos` | [Trecho] | Trechos em `ordem` (`.cascade`) |

#### `Trecho` — um pedaço de texto e o áudio dele

| Campo | Tipo | Em linguagem de negócio |
|---|---|---|
| `id` | UUID, único | Identidade |
| `geracao` | GeracaoAudio? | Dona |
| `ordem` | Int | Posição, de 0 a n−1. A unicidade de (geração, ordem) é garantida por quem cria (o índice do rascunho vira a ordem) |
| `texto` | String | Texto exato enviado ao provedor |
| `inicioCaractere` / `fimCaractere` | Int | Faixa no `ItemBiblioteca.texto`, em `Character` (fim exclusivo) |
| `status` | StatusTrecho | Ver 3.3 |
| `tentativas` | Int | Novas tentativas feitas (a primeira chamada não conta); no máximo 3 |
| `arquivoAudio` | String? | Caminho relativo a `Audio/`; nulo até `pronto` |
| `formato` | FormatoAudio? | `m4a` ou `mp3`; nulo até `pronto` |
| `duracaoSegundos` | Double? | Lida do arquivo gravado; nulo até `pronto` |
| `erroCodigo` | String? | Erro do trecho, ou `pulado` |

#### `SessaoEscuta` — tempo realmente ouvido de um item num dia

| Campo | Tipo | Em linguagem de negócio |
|---|---|---|
| `id` | UUID, único | Identidade |
| `item` | ItemBiblioteca? | Item ouvido; vira nulo quando o item é apagado (o histórico de uso fica) |
| `dia` | Date | Meia-noite local do dia. Há uma sessão por item por dia; o tempo vai somando nela |
| `segundosOuvidos` | Double | Tempo de relógio tocando (não a posição, não multiplicado pela velocidade) |
| `iniciadaEm` | Date | Primeira escuta do item no dia |

#### `RegistroGasto` — quanto um trecho ou amostra custou, estimado

Independe do item: apagar itens não "desgasta" a tela Uso.

| Campo | Tipo | Em linguagem de negócio |
|---|---|---|
| `id` | UUID, único | Identidade |
| `provedor` | Provedor | Sempre pago (a voz do iPhone não gera registro) |
| `modelo` | String? | Modelo usado |
| `caracteres` | Int | Caracteres do trecho ou da frase de amostra |
| `custoEstimadoUsd` | Double? | Gasto do trecho em US$ (ponto médio da faixa, minutos sem arredondar, ver 8.4); nulo na ElevenLabs |
| `creditosEstimados` | Int? | Créditos do trecho; só ElevenLabs |
| `criadoEm` | Date | Quando o trecho ficou pronto; define o mês na tela Uso |

### 1.4 Preferências (`UserDefaults` do App Group)

| Chave | Conteúdo | Quem grava | Arquivo |
|---|---|---|---|
| `vozPadrao` | JSON de `VoiceSelection` (provedor, modelo, vozId, vozNome). Ausente = voz do iPhone | Ajustes (Provedor padrão), T16, T13 ao trocar voz do provedor padrão; apagada ao remover a chave do provedor padrão | `Domain/Preferences.swift` |
| `aparencia` | `sistema` / `claro` / `escuro` | T12 | idem |
| `velocidadePadrao` | 0,75 / 1 / 1,25 / 1,5 / 1,75 / 2 (valor fora disso vira 1) | T12 | idem |
| `ultimoItemTocado` | UUID do último item aberto no player | Ao abrir um item; apagada ao apagar esse item | idem |
| `boasVindasVistas` | Bool | T1 ("Começar") | idem |
| `configProvedor.<provedor>` | JSON de `ProviderConfig`: `modelID`, `voiceID`, `voiceName`, `styleInstructions` (OpenAI/Gemini), `stability` (padrão 0,5) e `similarity` (padrão 0,75) da ElevenLabs | T13, T15 | idem |
| `itensNovos` | Lista de UUIDs com selo "Novo" | `InboxProcessor` marca; abrir, revisar ou apagar o item tira | `Import/NewBadgeStore.swift` |
| `substituicoesDeGeracao` | Mapa id da geração nova → id do item que ela vai substituir (R14) | `GenerationStore.createReplacementGeneration`; removido ao completar, cancelar ou na faxina | `Generation/ReplacementRegistry.swift` |

### 1.5 Chaves (Keychain)

`KeychainStore`: senha genérica com serviço `lepramim.<provedor>` (`lepramim.openai`, `lepramim.gemini`, `lepramim.elevenlabs`), conta fixa `apiKey`, acessibilidade `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` (a geração continua com o aparelho bloqueado; a chave não vai para backup nem para outro aparelho). A tela só vê a máscara `••••` + 4 últimos caracteres. A chave sai do Keychain apenas em `SpeechProviders.make` e nas chamadas de validação/catálogo, para o header da requisição ao host oficial. A sessão HTTP é efêmera, sem cache e recusa redirecionamentos (o header não segue para outro host).

---

## 2. Relacionamentos e cardinalidades

```
ItemBiblioteca 1 ── 0..1 GeracaoAudio 1 ── 1..N Trecho
ItemBiblioteca 1 ── 0..N SessaoEscuta        (apagar o item deixa a sessão com item = nil)
RegistroGasto                                  (sem vínculo)
GeracaoAudio de troca de voz ── 1 ItemBiblioteca  (vínculo fora do banco, no ReplacementRegistry)
```

No vocabulário do produto:

- **Um item tem no máximo um áudio.** Sem áudio, é "só texto" e abre na Revisar; com áudio (em qualquer estado), abre no player.
- **Um áudio é feito de trechos**, tocados em ordem. Os trechos podem ficar prontos fora de ordem (até 2 em paralelo), mas o player só avança em ordem.
- **Gerar de novo com outra voz** cria um segundo áudio que ainda não pertence ao item. O áudio antigo continua tocável até o primeiro trecho do novo ficar pronto; nesse instante o antigo e seus arquivos são apagados, o novo passa a ser o áudio do item e a posição volta a 0. Durante a troca, o item tem, na prática, um áudio atual e um em preparo.
- **Um item acumula sessões de escuta**, uma por dia em que foi ouvido. Apagar o item não apaga o tempo ouvido.
- **Gastos são um extrato solto**: uma linha por trecho pago pronto e por amostra. Não somem quando o item, o áudio ou a chave somem.

Exclusão:

| O quê | Como | Efeito |
|---|---|---|
| Apagar item | Hard delete (`LibraryRepository.delete`) | Arquivos de áudio, geração e trechos somem; sessões ficam com `item = nil`; gastos ficam |
| Remover áudio / Remover todos os áudios / Cancelar geração | Hard delete da geração (`GenerationStore`) | Arquivos e trechos somem; o texto do item fica |
| Arquivar | `arquivado = true` | Só esconde da Biblioteca |
| Sessões e gastos | Nunca apagados pela pessoa no v1 | Base da tela Uso (P4: sem "Zerar histórico") |

---

## 3. Regras na camada de dados

Não há triggers. Telas não escrevem no `ModelContext`: itens são escritos só pelo `LibraryRepository` (no contexto principal) e gerações/trechos/gastos só pelo `GenerationStore` (um `ModelActor` com contexto próprio, porque a geração roda fora da thread principal). As listas leem com um `ModelContext` novo a cada recarga (`LibraryQueries`), para ver o que a fila gravou.

### 3.1 `LibraryRepository` (`Data/LibraryRepository.swift`)

| Rotina | Quando roda | O que faz |
|---|---|---|
| `save(_:)` | "Salvar" e "Criar áudio" na T5; `InboxProcessor` ao criar item do Compartilhar | R2: recusa texto sem nenhum caractere útil (`LibraryError.textoVazio`) e acima de 200.000 caracteres (`LibraryError.textoGrandeDemais`, copy E5). Recalcula `contagemCaracteres`, carimba `atualizadoEm`, insere se for novo e grava |
| `delete(_:)` | "Apagar" (C2) na T2/T19; "Criar áudio" que falhou desfaz o item recém-criado | Apaga do disco os arquivos dos trechos da geração atual, depois o item (geração e trechos em cascata; sessões ficam com `item = nil`) |
| `updatePlayback(_:position:state:)` | Player: a cada 5 s tocando, ao pausar, ao buscar posição, ao chegar ao fim, quando o estado de leitura muda | Grava `posicaoSegundos` (nunca negativa), o novo `estadoLeitura` se veio, e `ultimaEscutaEm` |
| `addListening(_:seconds:calendar:)` | Player, a cada tique de 0,5 s tocando | Soma os segundos na `SessaoEscuta` do item no dia (meia-noite local); cria a sessão se for a primeira do dia |
| `item(id:)` | Telas e serviços que precisam do objeto | Busca por id |
| `items(filter:search:)` | T2, via `LibraryQueries` | Itens não arquivados, mais novo primeiro, filtrados por estado de leitura (em memória) e pela busca em título, domínio e nome do arquivo, sem diferenciar maiúsculas nem acentos |
| `archive(_:)` / `unarchive(_:)` | Arquivar (T2), Desarquivar (T19) | Liga/desliga `arquivado` e `arquivadoEm` |
| `archivedItems()` | T19 | Arquivados, do arquivado mais recentemente para o mais antigo |
| `activeItems()` | Base de `items(filter:search:)` | Não arquivados por `criadoEm` decrescente |

### 3.2 `GenerationStore` (`Generation/GenerationStore.swift` e `GenerationStore+Lifecycle.swift`)

Criação e conclusão:

| Rotina | Quando roda | O que faz |
|---|---|---|
| `createGeneration(itemID:request:chunks:)` | "Criar áudio" na T5 para item sem áudio | Cria a geração `pendente` ligada ao item e os trechos `pendente` com `ordem` 0..n−1. Recusa item que já tem geração (`itemJaTemGeracao`) |
| `createReplacementGeneration(itemID:request:chunks:)` | "Criar áudio" no modo "Gerar de novo com outra voz" (R14) | Cria a geração nova **sem item** e os trechos; registra no `ReplacementRegistry` que ela substitui a do item |
| `markChunkReady(trechoID:arquivoAudio:formato:duracaoSegundos:cost:skipped:)` | Fila, quando o provedor devolve o áudio de um trecho; `skipChunk` | Numa única gravação: trecho `pronto` com arquivo, formato e duração; `trechosProntos += 1`; soma `caracteresEnviados` (exceto pulado) e `duracaoTotalSegundos`; cria `RegistroGasto` se o provedor for pago e o trecho não for pulado; conclui a geração (`concluida`, `concluidaEm`) quando todos ficam prontos; no trecho 0 chama `completeReplacementIfNeeded`. Chamada repetida para trecho já pronto não conta de novo. O registro da troca só é removido depois do save |
| `completeReplacementIfNeeded(_:)` | Dentro do `markChunkReady`, no trecho 0 | Se a geração não tem item e está no `ReplacementRegistry`: apaga a geração antiga do item e os arquivos dela, liga a nova ao item e zera `posicaoSegundos` |
| `recordSpend(provedor:modelo:caracteres:cost:)` | "Gerar amostra" na T13 | Cria um `RegistroGasto` para a amostra; voz do iPhone não registra |

Transições de estado (a fila e as telas nunca mudam status direto):

| Rotina | Quando roda | O que faz |
|---|---|---|
| `setGenerating(_:)` | Fila começa a geração | → `gerando`, limpa erro. Não mexe em `concluida` |
| `markChunkGenerating(_:)` | Antes de mandar o trecho | Trecho `pendente` → `gerando` |
| `incrementAttempts(_:)` | Antes de cada nova tentativa (R8) | `tentativas += 1` |
| `returnChunkToPending(_:)` | Trecho interrompido (cancelado, segundo plano expirou) ou segundo erro na mesma rodada | Trecho `gerando` → `pendente` |
| `pause(_:failedChunk:code:message:)` | "Pausar geração" (sem erro) ou erro que pausa (E1, E8, E9, E11) | Só sai de `pendente`/`gerando` → `pausada`, grava código e mensagem; o trecho que falhou fica `falhou` com o código |
| `fail(_:code:message:)` | Chave recusada (401/403 ou sem chave) | → `falhou` com E7; trechos `gerando` viram `falhou` |
| `resume(_:)` | "Retomar" / "Tentar de novo" | Só de `pausada`/`falhou` → `gerando`; trechos `falhou` e `gerando` voltam a `pendente`; limpa erros |
| `cancel(_:)` | "Cancelar geração" (C3); Apagar e Remover áudio durante geração | Apaga os arquivos já gerados, desliga do item, tira do `ReplacementRegistry` e apaga a geração (trechos em cascata). Não mexe em `concluida` |
| `skipChunk(_:)` | "Pular trecho" (E9) | Grava 0,5 s de silêncio `.m4a` no lugar do trecho e o marca pronto como pulado (sem gasto) |

Abertura do app e faxina:

| Rotina | Quando roda | O que faz |
|---|---|---|
| `removeOrphanGenerations()` | Primeira vez que o app fica ativo, antes do `AudioJanitor` | Apaga (com arquivos) gerações sem item que não são troca registrada, e trocas registradas cujo item sumiu |
| `resumePending()` | Primeira vez que o app fica ativo; e ao voltar ao app com a fila parada | Trechos `gerando` → `pendente`; devolve as gerações `gerando` **e `pendente`**, na ordem em que foram pedidas, para a fila retomar. `pausada` não entra |

Leituras:

| Rotina | Usada por | Devolve |
|---|---|---|
| `info(_:)` | Fila, avisos de progresso | Retrato da geração (inclui o item que ela vai substituir) |
| `pendingJobs(_:)` | Fila | Trechos `pendente` em ordem, com o texto do anterior e do seguinte (R19) |
| `playerSnapshot(itemID:)` | Player, exportação | Item, geração atual, trechos prontos com arquivo, erro e trecho recusado |
| `unfinishedGenerations(of:)` | `AppServices` antes de apagar ou remover áudio | A geração atual não concluída e a troca de voz em andamento do item |
| `removeAllAudio()` | "Remover todos os áudios" (C4) | Apaga todas as gerações e arquivos; devolve quantas |
| `usageData()` | T17 | Sessões (dia, segundos) e gastos (provedor, US$, créditos, data) |
| `itemsWithAudioCount()` | T18 | Itens com geração |
| `fetchItem`, `fetchChunk`, `fetchGeneration` | Internas | Busca por id |

### 3.3 Máquinas de estado como implementadas

Geração:

| De | Para | Gatilho | Rotina |
|---|---|---|---|
| pendente | gerando | Fila libera | `setGenerating` |
| gerando | concluida | Último trecho pronto | `markChunkReady` |
| pendente/gerando | pausada | Pessoa pausa; erro E1/E8/E9/E11 | `pause` |
| pendente/gerando | falhou | 401/403 ou sem chave | `fail` |
| pausada/falhou | gerando | "Retomar"/"Tentar de novo"/"Pular trecho" | `resume` |
| qualquer ≠ concluida | (apagada) | Cancelar (C3) | `cancel` |

`concluida` não sai para lugar nenhum; regerar cria geração nova.

Trecho: `pendente → gerando` (`markChunkGenerating`); `gerando → pronto` (`markChunkReady`); `gerando → pendente` (interrupção, segundo erro, abertura do app); `gerando → falhou` (primeiro erro da rodada, ou 401/403); `falhou → pendente` (`resume`).

### 3.4 `AudioJanitor` (`Data/AudioJanitor.swift`)

| Rotina | Quando roda | O que faz |
|---|---|---|
| `sweep()` | Primeira vez que o app fica ativo, depois de `removeOrphanGenerations` e **antes** de a fila retomar | Lista todos os arquivos de `Audio/`, compara com os `arquivoAudio` de todos os trechos e apaga os que não aparecem em nenhum (órfãos de falha, cancelamento ou app encerrado no meio de uma gravação); remove pastas vazias. Não pode rodar com geração ativa: um arquivo recém-gravado ainda sem `markChunkReady` pareceria órfão |

### 3.5 Ordem na abertura (`App/AppServices.appDidBecomeActive`)

Na primeira vez que o app fica ativo: `removeOrphanGenerations` → `AudioJanitor.sweep` → `GenerationQueue.resumeOnLaunch` (usa `resumePending`) → reabre o último item no mini player, parado na posição salva. Nas vezes seguintes: `resumeIfIdle` (retoma só se a fila estiver parada, ex.: o segundo plano expirou). Sempre: processa a caixa de entrada da Share Extension. Com `-demoData`/`-demoScreen` (só DEBUG) o store é em memória e a caixa real não é tocada.

### 3.6 Fila de geração (`Generation/GenerationQueue.swift`)

- Uma geração ativa por vez no app; as outras esperam em ordem de pedido (R7).
- Até 2 trechos em paralelo dentro da geração. Cada trecho: `markChunkGenerating` → síntese pela `RetryPolicy` → arquivo `Audio/<geração>/<ordem>.<formato>` → `markChunkReady` com o gasto do trecho.
- O primeiro erro da rodada para de lançar trechos novos; os que estão em andamento terminam. 401/403 cancela também os em andamento.
- "Pausar geração" não interrompe a requisição em andamento (o trecho já está sendo pago e é salvo); só não começa outro. "Retomar" logo depois desfaz o pedido de pausa.
- Cancelar interrompe. Áudio que chega depois de um cancelamento é salvo mesmo assim.
- O modelo usado é o gravado na geração; instruções de estilo, estabilidade e similaridade são lidas das preferências quando a geração começa.
- Segundo plano (`Generation/BackgroundRunner.swift`): no iOS 26+, `BGContinuedProcessingTask` com título do item e progresso "Gerando áudio — n de total", identificador novo a cada execução (`<bundle>.geracao.<uuid>`), estratégia `.queue`; no iOS 18–25, `beginBackgroundTask`. Começa no primeiro progresso da geração (inclui retomadas). Ao expirar, a fila para sem mudar o status, e a geração retoma pela R11.
- Notificação N1 ("Geração pausada: <título>") só quando a geração pausa por erro; a permissão é pedida uma vez, ao enfileirar geração longa.

---

## 4. Mapa tela → dados e rotinas

| # | Tela (arquivo) | Lê | Escreve | Rotinas usadas |
|---|---|---|---|---|
| T1 | Boas-vindas (`Features/Onboarding/WelcomeView.swift`) | — | `boasVindasVistas` | — |
| T2 | Biblioteca (`Features/Library/LibraryView.swift`, `LibraryRow.swift`, `LibraryRowView.swift`) | ItemBiblioteca, GeracaoAudio (via `LibraryQueries`), `itensNovos` | ItemBiblioteca (arquivar, apagar), GeracaoAudio (remover áudio), `itensNovos`, `ultimoItemTocado` | `LibraryRepository.items`, `archive`, `delete`; `GenerationStore.unfinishedGenerations`, `removeAudio`, `playerSnapshot`; `GenerationQueue.cancel`; `AudioExporter` |
| T3 | Adicionar (`Features/Library/AddFlowView.swift`, `inputView`) | Área de transferência, arquivo escolhido | — | `URLCleaner.parse`, `DocumentImporter.importDocument` |
| T4 | Lendo a página (`AddFlowView.readingView`) | Página web | — | `ArticleExtractor.extract(from:)` |
| T5 | Revisar e salvar (`Features/Review/ReviewView.swift`, `ReviewModel.swift`) | `vozPadrao`, `configProvedor.*`, Keychain (só se existe), `Catalog/` | ItemBiblioteca, GeracaoAudio, Trecho | `LibraryRepository.save`/`delete`; `Chunker.chunk`; `GenerationStore.createGeneration`/`createReplacementGeneration`; `GenerationQueue.enqueue` |
| T6 | Escolher voz (`Features/Review/VoicePickerView.swift`) | Vozes instaladas, `Catalog/`, `configProvedor.*`, Keychain (existência) | — (só a escolha na T5) | `IphoneVoices`, `ProviderAvailability`, `VoiceSampler` |
| T7 | Editar texto (`Features/Review/EditTextView.swift`) | Texto em revisão | — (devolve à T5; grava ao Salvar/Criar áudio) | `Estimates` |
| T8 | Detalhes da importação (`Features/Review/ImportDetailsView.swift`) | Documento em revisão (ou retrato do player) | — | — |
| T9 | Custo estimado (`Features/Review/CostDetailView.swift`) | `TabelaPrecos` | — | `Estimates.custo` |
| T10 | Player (`Features/Player/PlayerView.swift`, `Player/PlayerController.swift`) | ItemBiblioteca, GeracaoAudio, Trecho (via `playerSnapshot`) | ItemBiblioteca (posição, estado, última escuta), SessaoEscuta, GeracaoAudio/Trecho (pausar, retomar, cancelar, pular) | `GenerationStore.playerSnapshot`; `LibraryRepository.updatePlayback`, `addListening`; `GenerationQueue.pause`/`resume`/`cancel`/`skipChunk`; `AudioExporter` |
| T11 | Mini player (`Features/Player/MiniPlayerView.swift`) | Estado do player | Via player (posição ao pausar) | `PlayerController.togglePlayPause` |
| T12 | Ajustes (`Features/Settings/SettingsView.swift`) | `vozPadrao`, `aparencia`, `velocidadePadrao`, `configProvedor.*`, Keychain (existência), `Catalog/` | `vozPadrao`, `aparencia`, `velocidadePadrao`, `configProvedor.*` | `ProviderAvailability`, `ProviderDirectory.defaultModel`/`defaultVoice` |
| T13 | Provedor (`Features/Settings/ProviderView.swift`, `ProviderSettingsModel.swift`) | Keychain (máscara), `Catalog/`, `configProvedor.*` | Keychain (remover), `Catalog/`, `configProvedor.*`, `vozPadrao`, RegistroGasto (amostra) | `ProviderCatalog.load`/`clear`; `ProviderDirectory.fetch`; `SpeechProviders.make`; `GenerationStore.recordSpend` |
| T14 | Configurar chave (`Features/Settings/ConfigureKeyView.swift`) | Área de transferência | Keychain, `Catalog/`, `configProvedor.*` | `ProviderDirectory.validate`; `KeychainStore.save` |
| T15 | Avançado (`Features/Settings/AdvancedView.swift`) | `configProvedor.*` | `configProvedor.*` | — |
| T16 | Voz do iPhone (`Features/Voices/IphoneVoicesView.swift`, `IphoneVoiceList.swift`) | Vozes instaladas pt-BR, `vozPadrao` | `vozPadrao` | `IphoneVoices`, `VoiceSampler` |
| T17 | Uso (`Features/Settings/LibrarySettingsViews.swift`, `UsageView`) | SessaoEscuta, RegistroGasto | — | `GenerationStore.usageData`; `UsageStats.compute` |
| T18 | Armazenamento (idem, `StorageView`) | Pasta `Audio/`, GeracaoAudio | GeracaoAudio, Trecho, arquivos | `AudioStorage.totalBytes`; `GenerationStore.itemsWithAudioCount`, `removeAllAudio`; `GenerationQueue.cancel` |
| T19 | Arquivados (idem, `ArchivedView`) | ItemBiblioteca arquivados | ItemBiblioteca (desarquivar, apagar) | `LibraryRepository.archivedItems`, `unarchive`, `delete` |
| T20 | Privacidade (idem, `PrivacyView`) | — | — | — |
| T21 | Sobre (idem, `AboutView`) | Versão do `Info.plist` | — | — |
| T22 | Share Extension (`LePraMimShare/ShareViewController.swift`) | Item compartilhado (URL; no Safari, também HTML e título via `SharePreprocessing.js`) | Arquivo em `Inbox/` | `InboxFolder.write`. Depois, no app: `InboxProcessor.process` → `ArticleExtractor.extract(html:)` → `LibraryRepository.save` → `NewBadgeStore.mark` |

---

## 5. Lógica das funcionalidades por tela

### T1 — Boas-vindas

Aparece em tela cheia só enquanto `boasVindasVistas` é falso. "Começar" grava verdadeiro e fecha. Copy O1. Animação: barras de onda na cor do texto que respiram e textos que entram em sequência; com "Reduzir movimento", tudo aparece parado. Em letras grandes a tela rola.

### T2 — Biblioteca

- **Lista**: não arquivados, mais novo primeiro. Filtro segmentado Todos / Não ouvidos / Em andamento / Concluídos (por `estadoLeitura`) combinado com a busca (título, domínio, nome do arquivo; sem maiúsculas nem acentos). Recarrega quando `AppServices.libraryVersion` muda (a cada mudança de biblioteca ou progresso de geração), sem polling. Enquanto carrega, 5 linhas em esqueleto.
- **Linha**: capa (ou ícone do tipo de documento; link usa ícone de link), título em até 2 linhas, "fonte · N min", indicador de geração e barra de escuta.
  - Duração: com geração `concluida`, a real (`duracaoTotalSegundos`, minutos arredondados para cima, mínimo 1); senão a estimada pela R6 (`contagemCaracteres / 900`, para cima, mínimo 1).
  - Barra de escuta: `posicaoSegundos / duração` (real ou estimada em segundos), só se > 0.
  - Indicador: "Gerando n de total" (laranja) em `pendente`/`gerando`; ícone de pausa laranja em `pausada`; ícone de erro vermelho em `falhou`.
  - Selo "Novo" (cinza neutro) para itens do Compartilhar ainda não abertos.
  - Em tamanhos de acessibilidade: sem capa, título e fonte sem limite de linhas, selo abaixo do título.
- **Tocar no item**: com geração (qualquer status) abre o player (tira o selo, grava `ultimoItemTocado`; se o player não estiver tocando depois de carregar, aplica a velocidade padrão). Sem geração, abre a T5 no modo "item já salvo" (tira o selo).
- **Deslizar**: Arquivar (para o player se o item estiver tocando).
- **Menu de contexto**: Arquivar; "Gerar de novo com outra voz" e "Remover áudio" (só com geração); "Compartilhar link" (só com `urlOrigem`); "Exportar áudio" (só quando a R15 permite); Apagar (C2: "Apagar "<título>"? O texto e o áudio serão removidos deste iPhone.").
  - Apagar e Remover áudio primeiro cancelam na fila a geração atual não concluída e a troca de voz em andamento, e param o player se for o item tocando. Apagar também tira o selo e esquece `ultimoItemTocado` se era ele.
- **Vazio** (Todos, sem busca): V1 "Nada para ouvir ainda" + instrução.
- **Mini player** no rodapé quando há item carregado no player.

### T3 — Adicionar

- Campo "Cole um link"; botão Colar (cola o texto da área de transferência); botão Escolher documento (app Arquivos: PDF, DOCX, texto, Markdown, RTF, HTML).
- "Continuar" só fica ativo quando `URLCleaner.parse` aceita o texto: sem espaços, esquema http/https (sem esquema, completa com `https://`), host com ponto.
- Documento: tipo pela extensão (`pdf`, `docx`, `txt`/`text`, `md`/`markdown`, `rtf`, `html`/`htm`); outro → E6. PDF sem texto selecionável → E4. Texto acima de 200.000 caracteres → E5. Erro de leitura que não é da copy (ex.: arquivo corrompido) → E6. Erros aparecem em vermelho abaixo do campo. Sucesso vai direto para a T5.
- Limpeza do texto (R3, `Import/TextCleaner.swift`): normaliza espaços e quebras; remove URLs soltas, marcas de nota (`[1]`, `¹`, sem confundir com m² ou 10³), linhas só com símbolos e cabeçalho/rodapé repetido de PDF (linha idêntica em ≥ 50% das páginas, olhando só as duas primeiras e as duas últimas linhas de cada página); junta palavra hifenizada na quebra de linha e parágrafo partido por quebra de página; títulos viram parágrafo terminado em ponto; em Markdown, cada item de lista é um parágrafo e bloco de código sai.
- Idioma (R22): `NLLanguageRecognizer` nos primeiros 2.000 caracteres; confiança < 0,6 → nulo (pt-BR).

### T4 — Lendo a página

- `ArticleExtractor`: limpa a URL (R1: tira `utm_*`, `r`, `ref`, `fbclid`, `gclid`, `mc_cid`, `mc_eid`), carrega num `WKWebView` fora da tela sem cookies persistentes, timeout de 20 s, injeta o Readability.js embarcado, aplica a R3, valida o tamanho, detecta o idioma e baixa a capa (timeout de 10 s; falha silenciosa).
- Mostra indicador, "Lendo a página…" e o domínio; Cancelar interrompe e volta à T3.
- Erros: sem internet → E1; não carregou ou timeout → E2; texto grande demais → E5 (todos voltam à T3 com a mensagem).
- Menos de 300 caracteres num link → alerta E3 com "Salvar mesmo assim" (segue para a T5) e "Cancelar".

### T5 — Revisar e salvar

Três modos (`ReviewModel.Mode`): **novo** (importação ou Compartilhar), **item já salvo** (tocar num item sem áudio) e **gerar de novo com outra voz** (R14; sem "Editar texto" nem "Salvar").

- **Cabeçalho**: título e "N min · domínio" (ou nome do arquivo).
- **Voz**: começa na voz padrão gravada, se o provedor dela ainda for utilizável (voz do iPhone sempre; pago só com chave); voz do iPhone gravada só vale se ainda estiver instalada e falar o idioma do item. Senão, a melhor voz do iPhone instalada para o idioma (premium > aprimorada > padrão).
- **Custo estimado** (calculado em `Domain/Estimates.swift`, recalculado a cada troca de texto ou voz):
  - Voz do iPhone: "Grátis" (CU1).
  - OpenAI e Gemini: `minutos (R6, arredondados para cima) × US$/min da TabelaPrecos`, exibido como faixa ×0,8 a ×1,3: "~US$ 0,03–0,05" (mínimo arredondado ao centavo, nunca abaixo de 0,01; máximo para cima; um valor só quando coincidem).
  - ElevenLabs: "≈ N créditos", com `créditos = caracteres × multiplicador` (0,5 em modelos com "flash" ou "turbo" no id; 1,0 nos demais).
- **Salvar** (desativado sem caractere útil): modo novo cria o item só com texto, sem geração; item já salvo grava o texto se mudou. Erro: E5 se o texto passou de 200.000; senão "Não foi possível salvar.".
- **Criar áudio** (botão principal no rodapé):
  1. Provedor pago e mais de 30.000 caracteres → alerta A-CUSTO ("Este texto é longo e deve custar cerca de <faixa>. Quer criar o áudio mesmo assim?").
  2. Salva o item, fatia o texto (R5, `Generation/Chunker.swift`) com o limite do provedor e cria a geração com voz, modelo e custo estimado (no modo regerar, `createReplacementGeneration`).
  3. Põe na fila e abre o player em "Preparando o áudio…".
  4. Se a geração não puder ser criada, o item recém-criado é desfeito (item que já existia fica). Um segundo toque enquanto o primeiro roda é ignorado.
- Fatiamento (R5): junta parágrafos inteiros até o limite; parágrafo maior que o limite vira frases (`NLTokenizer(.sentence)`); frase maior que o limite é cortada logo depois do último `,`/`;`/`:` antes do limite, na falta deles no último espaço, e (palavra única gigante) no próprio limite. Cada trecho é exatamente `texto[inicio..<fim]` sem espaços nas pontas.

### T6 — Escolher voz

Folha com uma seção por provedor na ordem de `ProviderAvailability.listed` (voz do iPhone, OpenAI, Gemini, ElevenLabs; OpenAI depende de `FeatureFlags.openAIEnabled`, hoje ligada).

- Voz do iPhone: vozes instaladas do idioma do item, agrupadas "Voz do iPhone · Premium / Aprimorada / Padrão", com botão de amostra (frase S1 falada na hora, sem gravar arquivo; tocar de novo para). Com região no idioma (ex.: `pt-PT`), só vozes daquela região, se houver; português sem região prefere as do Brasil. Dica D1 quando só há vozes de qualidade padrão e o item é em português.
- Provedor pago com chave: vozes do catálogo salvo, com o modelo escolhido nos Ajustes. Sem chave: seção desativada com "Configurar chave".
- Escolher uma voz só muda a T5; nada é gravado aqui.

### T7 — Editar texto

Editor em tela cheia, rodapé "N caracteres · N min" ao vivo. "Salvar" devolve o texto à T5 (contagem, duração e custo se recalculam); o banco só é gravado no Salvar/Criar áudio da T5, que recalcula `contagemCaracteres`. "Cancelar" descarta.

### T8 — Detalhes da importação

Método (Link / Compartilhamento / Documento), Endereço ou Arquivo, Caracteres, Idioma (nome em português; nulo mostra Português do Brasil), "Importado em", e "Abrir no Safari" quando há endereço. Aberta também do menu (…) do player ("Detalhes"). Ver 8.10 sobre o que esta tela mostra hoje.

### T9 — Custo estimado

Custo, duração estimada, preço de referência por minuto (3 casas) e modelo. Rodapé: para US$, "Duração estimada × preço por minuto do modelo." + CU2 com o mês/ano de referência (o mais recente entre a data em que a tabela foi conferida e o início da vigência do preço); para ElevenLabs, "Créditos = caracteres × multiplicador do modelo.".

### T10 — Player

- **Fonte dos dados**: `GenerationStore.playerSnapshot` (o contexto que a fila atualiza); posição, estado e tempo ouvido são gravados pelo `LibraryRepository`. A fila avisa o player a cada trecho pronto.
- **Linha do tempo** (`Player/PlaybackTimeline.swift`): cada trecho começa onde o anterior termina; trecho ainda não pronto conta com a duração estimada pela R6. A barra usa a duração estimada do item até a geração concluir e a real depois; se o áudio passar da estimativa, a barra acompanha.
- **Reprodução**: `AVQueuePlayer` sobre os trechos prontos e consecutivos a partir da posição. Sem o próximo trecho pronto, mostra G2 "Gerando o próximo trecho…" e continua sozinho quando ele chega. Nenhum trecho pronto: estado "Preparando o áudio…".
- **Controles**: tocar/pausar; ±15 s atravessando trechos (R21); arrastar a barra; tocar numa frase pula para o início dela; velocidade 0,75× a 2× sem mudar o tom; volume e AirPlay do sistema; tela de bloqueio e Central de Controle. Interrupção (ligação) pausa e não retoma sozinho. Fechar pelo chevron ou arrastando para baixo.
- **Transcrição** (R20, `Player/TranscriptTimeline.swift`): frases de cada trecho pelo `NLTokenizer`; o tempo de cada frase é proporcional aos caracteres dela sobre o total do trecho, aplicado à duração real (ou estimada). Frase atual em destaque, as outras esmaecidas, rolagem automática; trecho pulado em cinza.
- **Acompanhamento** (`Player/PlaybackTracker.swift`), a cada tique de 0,5 s tocando:
  - Tempo ouvido = tempo de relógio entre tiques (teto de 1 s por tique), somado na `SessaoEscuta` do dia; a 2× conta o tempo real.
  - `em_andamento` ao passar de 10 s tocados; `concluido` ao chegar a 95% da duração (só com a geração concluída) ou ao fim. Voltar ao início não desmarca.
  - Posição gravada a cada 5 s tocando, ao pausar, ao buscar posição e ao chegar ao fim.
- **Faixa de geração**: em `pendente`/`gerando`, G1 "Gerando áudio — n de total" e "Pausar geração". Em `pausada`/`falhou`: a mensagem gravada (E1, E7, E8, E9, E11) e "Retomar" (pausa da pessoa) ou "Tentar de novo" (erro); no E9, "Ver trecho" (folha com o texto recusado) e "Pular trecho".
- **Menu (…)**: Velocidade; "Cancelar geração" (se não concluída; alerta C3 com "Cancelar geração"/"Voltar"; se não sobrar áudio, o player para e fecha); "Gerar de novo com outra voz" (abre a T5 no modo regerar); "Exportar áudio" (R15); "Compartilhar link"; "Detalhes" (T8).
- **Exportar** (R15, `Export/AudioExporter.swift`): só com geração `concluida` e provedor ≠ voz do iPhone. Decodifica os trechos em ordem e regrava num único `.m4a` AAC 64 kbps mono, depois grava título e artista (domínio ou nome do arquivo) sem recodificar. Nome: título sem `/ \ : * ? " < > |` e quebras, até 80 caracteres, `.m4a` ("Lê pra Mim.m4a" se ficar vazio). Abre a folha de compartilhamento; o temporário é apagado ao fechar a folha (botão ou gesto) e se a exportação falhar no meio. Falha não mostra mensagem (pergunta aberta).

### T11 — Mini player

Cápsula flutuante (Liquid Glass no iOS 26, material translúcido antes) com capa, título que desliza devagar quando não cabe (com "Reduzir movimento", quebra em linhas), progresso fino e tocar/pausar. Tocar abre a T10. Na abertura do app, o último item volta aqui parado na posição salva, se ainda existir.

### T12 — Ajustes

- **Voz**: "Provedor padrão" (só voz do iPhone e provedores conectados). Escolher um pago grava `vozPadrao` com o modelo e a voz escolhidos para ele; se ainda não houver voz escolhida, usa o padrão do catálogo salvo; sem catálogo, o menu volta ao padrão anterior. Linhas Voz do iPhone (T16) e de cada provedor pago com "Conectado"/"Sem chave".
- **Biblioteca**: Uso (T17), Armazenamento (T18), Arquivados (T19).
- **Aparência**: Sistema/Claro/Escuro, aplicada na hora.
- **Reprodução**: Velocidade padrão (aplicada ao reabrir o último item na abertura e ao abrir um item quando o player não está tocando).
- **Sobre**: Privacidade (T20), Sobre o Lê pra Mim (T21).

### T13 — Provedor (OpenAI, Google Gemini, ElevenLabs)

- **Chave**: "Configurar chave" (T14) com a máscara; "Obter uma chave" abre a página oficial do provedor; "Remover chave" (C1) apaga do Keychain e o cache do catálogo, e, se era o provedor padrão, o padrão volta para a voz do iPhone. Rodapé K1.
- **Voz e modelo** (desativado sem chave): menus Modelo e Voz do catálogo; "Gerar amostra"; "Avançado" (T15); na ElevenLabs, "Créditos: <restante> de <limite>".
- **Catálogo** (R16): cache de 24 h por provedor; ao abrir a tela, usa o cache se válido, senão busca na API. Sem rede (ou instabilidade) com cache, usa o cache e mostra "Lista salva em <data>". Depois de carregar, preenche modelo e voz padrão se ainda não escolhidos ou se a escolha sumiu do catálogo.
- **Gerar amostra**: sintetiza a frase S1 com o modelo, a voz e os ajustes atuais, toca, grava um `RegistroGasto` (R10) e guarda só a última amostra no temporário.
- **Erros** (rodapé em vermelho): E7 chave recusada; E1 sem internet; E10 "A <provedor> não respondeu. Tente de novo em instantes." nos demais.

### T14 — Configurar chave

Campo seguro e botão Colar (apara espaços). "Conectar" (ativo com texto) valida a chave na API (tabela 6.1) **antes** de gravar: recusada mostra E7 e não grava; válida vai só para o Keychain, o catálogo é recarregado ignorando o cache e a tela fecha.

### T15 — Avançado

OpenAI e Gemini: "Instruções de estilo" (texto livre; no Gemini entra como " Estilo: <texto>." antes da linha `TEXTO:`; na OpenAI, no campo `instructions`). ElevenLabs: Estabilidade e Similaridade (0 a 1). "Restaurar padrão" volta a estilo vazio, 0,5 e 0,75. Grava na hora em `configProvedor.<provedor>`.

### T16 — Voz do iPhone

Vozes pt-BR instaladas por qualidade, com amostra. A escolhida vira `vozPadrao`. Dica D1 quando só há voz padrão.

### T17 — Uso

Calculado em `Domain/UsageStats.swift`:

- **Escuta**: tempo ouvido total, hoje, esta semana (começa no domingo, fuso local) e dias com escuta. Formato "2 h 15 min" / "15 min".
- **Gasto estimado** por provedor listado, mesmo sem gasto: voz do iPhone "Grátis"; OpenAI/Gemini "US$ x no mês · US$ y no total"; ElevenLabs "x créditos no mês · y no total". Mês = mês civil local. Rodapé CU2 com o mês/ano da tabela.
- Sem "Zerar histórico" (P4).

### T18 — Armazenamento

Espaço usado pela pasta `Audio/` e número de itens com áudio. "Remover todos os áudios" (desativado sem áudio; alerta C4) cancela a geração ativa, para o player e apaga todas as gerações e arquivos; os textos ficam.

### T19 — Arquivados

Lista no mesmo formato da Biblioteca. Deslizar: Desarquivar. Menu: Apagar (C2). Vazio: V2.

### T20 — Privacidade

Texto P-1, estático.

### T21 — Sobre

Versão e build do `Info.plist`, link do código no GitHub, créditos de Readability.js 0.6.0 (Apache-2.0) e ZIPFoundation 0.9.21 (MIT).

### T22 — Share Extension e caixa de entrada

- **Extensão**: aceita o resultado do `SharePreprocessing.js` do Safari (URL, título e HTML da página, com o login da pessoa) ou um link http(s) comum. Grava `{url, html?, titulo?, recebidoEm}` em `Inbox/` (HTML cortado em 5 MB sem partir caractere). Não extrai nem gera. SH1 "Salvo no Lê pra Mim"; SH2 se não houver link http(s), se o container do App Group não resolver ou se a gravação falhar.
- **App, ao ficar ativo** (`Import/InboxProcessor.swift`), em ordem de chegada:
  - Com HTML, extrai dele sem ir à rede para o texto; sem HTML, baixa a página.
  - Salva com origem `compartilhamento`, `criadoEm` = hora do recebimento, selo "Novo"; apaga o arquivo.
  - Texto curto (E3) é salvo mesmo assim (a pessoa revisa ao abrir).
  - Sem internet e sem HTML: a entrada fica para a próxima vez. Outros erros (E2, E5, JSON ilegível): a entrada é descartada e o erro vai para `AppServices.lastInboxResult`.
  - Trava de reentrada: duas ativações seguidas não processam as mesmas entradas duas vezes.

---

## 6. Provedores e política de tentativas

### 6.1 Tabela de provedores

| | Voz do iPhone | OpenAI | Google Gemini | ElevenLabs |
|---|---|---|---|---|
| Arquivo | `Providers/IphoneSpeechProvider.swift` | `Providers/OpenAIProvider.swift` | `Providers/GeminiProvider.swift`, `GeminiClient.swift`, `PCMAudio.swift` | `Providers/ElevenLabsProvider.swift`, `ElevenLabsClient.swift` |
| Host | — (no aparelho) | `api.openai.com` | `generativelanguage.googleapis.com` | `api.elevenlabs.io` |
| Síntese | `AVSpeechSynthesizer.write` | `POST /v1/audio/speech` com `model`, `input`, `voice`, `response_format: "aac"`, `instructions` se houver estilo | `POST /v1beta/models/<modelo>:generateContent` com o preâmbulo R18 e `responseModalities: ["AUDIO"]`, `prebuiltVoiceConfig.voiceName` | `POST /v1/text-to-speech/<voice_id>?output_format=mp3_44100_128` com `text`, `model_id`, `voice_settings` (`stability`, `similarity_boost`), `previous_text`/`next_text` (até 500 caracteres) exceto modelos v3 |
| Header da chave | — | `Authorization: Bearer <chave>` | `x-goog-api-key` | `xi-api-key` |
| Validação da chave | — | `GET /v1/models` | `GET /v1beta/models?pageSize=1` | `GET /v1/user/subscription` (também dá o saldo) |
| Modelos | — | `GET /v1/models`, ids que contêm `tts`, ordem alfabética | `GET /v1beta/models?pageSize=1000` paginado, ids que contêm `tts` (sem o prefixo `models/`) | `GET /v1/models` com `can_do_text_to_speech = true` |
| Modelo padrão | — | `gpt-4o-mini-tts` se estiver na conta; senão o primeiro | O "flash-lite" de versão mais alta (hoje `gemini-3.8-flash-lite-tts`); na falta, o "flash" de versão mais alta; senão o primeiro. Estável vence prévia da mesma versão | `eleven_multilingual_v2`; senão o primeiro |
| Vozes | Instaladas no aparelho para o idioma | Lista fixa de 13 (`alloy` … `marin`, `cedar`) | Lista fixa de 30 (`Zephyr`, `Puck`, `Charon`, `Kore`, …) | `GET /v2/voices` paginado (vozes da conta, inclusive clonadas) |
| Voz padrão | A de melhor qualidade instalada (premium > aprimorada > padrão) | `marin` | `Kore` | A primeira da conta |
| Formato de saída | `.m4a` AAC 64 kbps mono (buffers convertidos para Float32) | AAC (ADTS) recebido → regravado `.m4a` AAC 64 kbps mono | WAV RIFF (modelos 3.8) ou PCM puro 24 kHz/16 bit/mono → `.m4a` AAC 64 kbps mono | `.mp3` 44,1 kHz 128 kbps, gravado como veio |
| Limite de trecho (R5) | 2.000 | 1.500 | 1.500 | 2.500 |
| Custo | Grátis | US$/min da `TabelaPrecos` | US$/min da `TabelaPrecos` | Créditos = caracteres × multiplicador |
| Página "Obter uma chave" | — | platform.openai.com/api-keys | aistudio.google.com/apikey | elevenlabs.io/app/settings/api-keys |

Notas:

- Timeout de requisição: 60 s (`ProviderHTTP`). Voz do iPhone: 60 s por trecho.
- Gemini: o texto vem com o preâmbulo R18 ("Leia em voz alta, em português do Brasil, com ritmo natural de narração, exatamente o texto após a linha TEXTO:. Não acrescente nada."); idioma do item diferente de pt troca "português do Brasil" pelo nome do idioma em português. O áudio é lido de `candidates[0].content.parts[*].inlineData.data`; resposta sem áudio conta como instabilidade.
- Sem modelo escolhido, o Gemini responde como modelo indisponível (E11). A OpenAI e a ElevenLabs caem no modelo padrão.
- `FeatureFlags.openAIEnabled` (`Domain/FeatureFlags.swift`, hoje `true`) tira a OpenAI das listas sem afetar o resto, para quando o `/v1/audio/speech` deixar de existir (06/01/2027).

### 6.2 Política de tentativas (`Generation/RetryPolicy.swift`) e reação a erros

`RetryPolicy.run`: chamada inicial e até 3 novas tentativas, esperando 2 s, 6 s e 18 s, ou o `Retry-After` do provedor se for maior. Cada nova tentativa soma 1 em `Trecho.tentativas`. Só repetem `limite` (429) e `instavel` (5xx, timeout, falha de transporte, resposta sem áudio). Se a tarefa foi cancelada, não conta tentativa.

Como cada resposta vira erro (`Providers/ProviderHTTP.swift`) e o que a geração faz (`GenerationMessages.outcome`):

| Resposta | Erro | Repete? | Geração | Copy |
|---|---|---|---|---|
| 2xx | — | — | Trecho pronto | — |
| 401 / 403, ou sem chave no Keychain | `chaveRecusada` | Não | `falhou`; trechos em andamento cancelados | E7 |
| 429 | `limite(retryAfter:)` | Sim | Esgotou → `pausada` | E8 |
| 5xx, timeout, falha de transporte, Gemini sem áudio, MP3/AAC ilegível | `instavel` | Sim | Esgotou → `pausada` | E8 |
| Sem internet (`notConnectedToInternet`, `networkConnectionLost`, `dataNotAllowed`) | `semConexao` | Não | `pausada` | E1 |
| 400 | `textoRecusado` | Não | `pausada`; trecho `falhou` | E9 com "Ver trecho"/"Pular trecho" |
| 404 | `modeloIndisponivel` | Não | `pausada` | E11 |
| Outro status, redirecionamento (recusado) | `respostaInvalida` | Não | `pausada` | E8 |
| Erro que não é do provedor (ex.: falha de gravação) | tratado como `instavel`, sem repetir | Não | `pausada` | E8 |

Fora da geração (validação, catálogo, amostra), a mensagem é E7 para chave recusada, E1 sem internet e E10 nos demais casos. O app nunca troca de provedor sozinho.

---

## 7. Como atualizar a `TabelaPrecos`

Arquivo: `LePraMim/Providers/TabelaPrecos.swift`. Conferir nas páginas oficiais **na semana da submissão** e a cada release (P3, RK8).

**O que mudar:**

1. `consultadaEm`: a data em que você conferiu (`date(ano, mês, dia)`). É o mês/ano que aparece na nota CU2 (T9 e T17).
2. Listas `gemini` e `openai`: um `PrecoModelo` por modelo e vigência:
   - `padraoModelo`: trecho do id que identifica o modelo (ex.: `3.8-flash-lite-tts`). A busca é "o id contém o padrão", na ordem da lista, então o padrão **mais específico vem primeiro** (`flash-lite-tts` antes de `flash-tts`).
   - `usdPorMinuto`: US$ por minuto de áudio a 1×.
   - `vigenteDesde`: início da vigência, meia-noite UTC.
3. `multiplicadorCreditos(modelo:)`: regra de créditos da ElevenLabs (hoje 0,5 com "flash" ou "turbo" no id; 1,0 nos demais).

**Vigência:** para cada padrão, vale o preço com a vigência mais recente que já começou na data do cálculo. Para anunciar uma mudança futura, acrescente uma linha nova com a data de início, sem apagar a atual (hoje já existem os preços dos modelos 3.8 a partir de 01/01/2027). Modelo que não casa com nenhum padrão usa o **maior** preço vigente do provedor (estimativa conservadora).

**Fórmula do Gemini** (a página oficial dá preço por 1 milhão de tokens): use `geminiPorMinuto(audioPorMilhao:textoPorMilhao:)`:

```
US$/min = 1.500 × (preço por 1M tokens de áudio) / 1.000.000
        + (900 / 4) × (preço por 1M tokens de texto) / 1.000.000
```

- 1.500 = tokens de áudio por minuto (25 por segundo, `tokensAudioGeminiPorMinuto`).
- 900 = caracteres por minuto a 1× (R6, `Estimates.caracteresPorMinuto`); 4 = caracteres por token de texto em pt-BR (`caracteresPorToken`), dando 225 tokens de entrada por minuto.
- Exemplo: `gemini-3.8-flash-lite-tts` até 31/12/2026, US$ 6 (áudio) e US$ 0,50 (texto) por 1M → 0,009 + 0,0001125 = **US$ 0,0091/min**; a partir de 01/01/2027, US$ 12 e US$ 1,00 → **US$ 0,0182/min**.

**OpenAI:** a tabela usa a estimativa por minuto publicada pela OpenAI (`gpt-4o-mini-tts`: US$ 0,015/min). `tts-1` e `tts-1-hd` não têm linha e caem no maior preço vigente.

**Onde os preços aparecem:** faixa da T5 e T9 (`Estimates.custo`, minutos arredondados para cima, ×0,8 a ×1,3), `GeracaoAudio.custoEstimadoMin/Max` e o gasto de cada trecho e amostra em `RegistroGasto` (`Estimates.gastoDoTrecho`, minutos sem arredondar, ponto médio da faixa). Registros antigos não são recalculados quando a tabela muda.

**Depois de mudar:** atualize as fontes no comentário do `TabelaPrecos`, rode os testes de estimativa e confira a T9 com um modelo de cada provedor.

---

## 8. Divergências em relação ao spec

Reunidas das seções "Divergências" de `plans/00` a `plans/11`, de `plans/pedidos-do-produto.md` e, em 8.10, do que a leitura do código mostrou.

### 8.1 Modelo de dados e persistência

- **Sem índice em `estadoLeitura`.** O SwiftData grava enum como propriedade composta e recusa índice nela. Ficam os índices de `criadoEm` e `arquivado`; o filtro por estado é feito em memória sobre a lista não arquivada (alvo de até 500 itens).
- **`markChunkReady` sem `ModelContext.transaction`.** Todas as mudanças vão no mesmo contexto e num único `save()`: o efeito é o mesmo (tudo ou nada), sem mandar o modelo para fora do isolamento do actor no Swift 6.
- **`GenerationStore` é `ModelActor` escrito à mão** (sem o macro `@ModelActor`), para receber pasta de áudio, relógio e `ReplacementRegistry` no init.
- **`createGeneration` recusa item que já tem geração** (`itemJaTemGeracao`), para nunca deixar geração antiga órfã; a troca de voz tem rotina própria.
- **Selo "Novo" fora do schema.** O spec não define campo; fica no `UserDefaults` do App Group (`NewBadgeStore`), que a seção 7 reserva para preferências.
- **Preferências além das listadas no spec**: último item tocado, configuração por provedor e as trocas de voz em andamento. `Preferences` é `@unchecked Sendable` (o `UserDefaults` é seguro entre threads) para a fila ler as escolhas do provedor.
- **Leituras da Biblioteca com `ModelContext` novo a cada recarga** (`LibraryQueries`) e o player lendo pelo `GenerationStore`, para ver o que a fila gravou. Escritas continuam só nos dois pontos únicos.
- `ItemBiblioteca.sessoes` existe como inversa do relacionamento com `SessaoEscuta`.

### 8.2 Geração (R7, R8, R11, R12, R14)

- **R14 com `ReplacementRegistry`.** Para não mudar o schema publicado (item tem 0..1 geração), a geração nova fica sem item até o trecho 0 ficar pronto, e o vínculo fica no `UserDefaults` do App Group. Na abertura, gerações sem item que não são troca registrada são apagadas com os arquivos. O registro só é removido depois do save, para um encerramento no meio não fazer a geração nova parecer órfã.
- **R11 com `pendente`.** Além das `gerando`, as gerações `pendente` (pedidas e nunca começadas porque o app fechou) voltam à fila na abertura. `pausada` continua só por ação da pessoa.
- **Pausa não interrompe a requisição em andamento** (o trecho já é pago e é salvo, princípio 4); só não começa outro. Cancelar interrompe, e áudio que chega depois do cancelamento é salvo (antes era descartado e gerado de novo, pago duas vezes).
- **Sem internet durante a geração pausa com E1.** A R8 não fala de rede, e E8 diria "3 tentativas" que não houve.
- **404 pausa com E11** (RK2), sem repetir. Recarregar o catálogo fica com a T13: a pessoa escolhe outro modelo e toca "Tentar de novo".
- **"Pular trecho"**: 0,5 s de silêncio em `.m4a`, `erroCodigo = "pulado"`, sem `RegistroGasto` e sem contar caracteres enviados.
- **Segundo plano (R12)**: identificador `<bundle>.geracao.<uuid>` novo a cada execução (registrar de novo o mesmo identificador derruba o app no iOS 26), estratégia `.queue`, e a tarefa começa no primeiro progresso da geração (inclui retomadas e a próxima da fila), não só no toque em "Criar áudio". Em segundo plano a submissão pode falhar em silêncio e vale a R11.
- **Correções do verificador**: "Retomar" logo depois de "Pausar" desfaz o pedido de pausa; segundo trecho com erro na mesma rodada volta a `pendente`; `pause` só sai de `pendente`/`gerando` (uma geração `falhou` não vira `pausada` nem perde o E7); N1 só para pausa por erro; `URLError.cancelled` é cancelamento, não instabilidade.
- **Apagar ou Remover áudio durante "Gerar de novo com outra voz"** deixava a geração nova rodando e gastando; agora `unfinishedGenerations(of:)` acha a atual e a troca, e as duas são canceladas antes.

### 8.3 Provedores (R16 a R19, P1)

- **WAV do Gemini.** Os modelos 3.8 sem streaming devolvem WAV com cabeçalho RIFF (24 kHz, mono, 16 bit), não PCM puro como diz a seção 13.2. `PCMAudio` detecta os dois.
- **P1 — OpenAI no v1** (decidido em 27/11/2026): entra com os modelos da conta que contêm `tts` (hoje `gpt-4o-mini-tts`, `tts-1`, `tts-1-hd`, todos com desligamento em 06/01/2027); padrão `gpt-4o-mini-tts`; validação por `GET /v1/models`. O `gpt-realtime-2.1-mini` fica fora porque não usa `/v1/audio/speech`. A `FeatureFlags.openAIEnabled` continua como chave para desligar o provedor. O plano 00 previa um spike com o realtime e a flag desligada se falhasse; a decisão da P1 substituiu isso.
- **OpenAI: AAC regravado como `.m4a`.** O `formato_audio` não tem "aac" e o player e a exportação usam `.m4a`.
- **Gemini: padrão "flash-lite"** (pedido do produto em 27/11/2026, R16 atualizada): o flash-lite mais recente; na falta, o flash mais recente.
- **R18 com estilo**: as instruções da T15 entram como " Estilo: <texto>." logo antes da linha `TEXTO:` (o spec não diz onde); sem estilo, o preâmbulo é literal.
- **R19 "quando o modelo aceitar"** = todos os modelos da ElevenLabs menos a família v3.
- **Redirecionamentos recusados**: o `URLSession` reenviaria o header da chave a outro host; a sessão agora recusa todo redirecionamento (seção 20.2).
- `ProviderHTTP.send` ganhou `authPrefix` (Bearer da OpenAI); o id de voz da ElevenLabs era codificado demais (`-` virava `%2D`), corrigido.
- Vozes da OpenAI (13) e do Gemini (30) são listas fixas conferidas na documentação em 27/11/2026: as APIs não listam vozes.

### 8.4 Custos (R9, R10)

- **R10 sem arredondar por trecho.** `Estimates.gastoDoTrecho` usa os minutos do trecho sem arredondar para cima (a R6 arredonda o item inteiro). Arredondar por trecho inflaria o gasto: um trecho de 1.500 caracteres contaria 2 min em vez de 1,67. Faixa e ponto médio são os da R9.
- **Modelo fora da tabela usa o maior preço vigente do provedor** (estimativa conservadora; o spec não diz).
- **A-CUSTO sem "~" nem "≈"**: a frase já diz "cerca de".

### 8.5 Copy

- **E10** "A <provedor> não respondeu. Tente de novo em instantes." para erros de API fora da geração (Ajustes, amostra), que a seção 15 não cobria. Acrescentada como provisória no épico 8.5 e aprovada em 27/11/2026.
- **E11** "O modelo escolhido não está mais disponível na <provedor>. Escolha outro em Ajustes > Voz > <provedor>." para 404 na geração. Acrescentada em 28/11/2026, **provisória, aguardando aprovação**.
- **Falha ao salvar na T5**: "Não foi possível salvar." (primeira frase de SH2), porque a seção 15 não tem texto próprio.
- **Rótulos sem copy na seção 15**, derivados das telas: "Pausar geração", "Retomar", "Tentar de novo", "Ver trecho", "Pular trecho", "Cancelar geração"/"Voltar" (C3), "Trecho"; "Filtro", "Arquivar", "Desarquivar", "Apagar", "Remover áudio", "Compartilhar link", "Escolher documento", "Colar", "Novo", "Progresso de escuta", "Espaço usado pelos áudios", "Itens com áudio", "Código no GitHub", "Código aberto", "Versão"; "Escuta", "Tempo ouvido", "Hoje", "Esta semana", "Dias com escuta", "Gasto estimado", "Aparência", "Sistema"/"Claro"/"Escuro", "Reprodução", "Velocidade padrão", "Privacidade", "Sobre o Lê pra Mim"; "Exportar áudio", "Gerar de novo com outra voz"; formatos de gasto "US$ 0,10 no mês · US$ 0,15 no total" e "2.700 créditos no mês · 2.700 no total"; rótulos de VoiceOver do player e da Biblioteca.
- **Exportação sem copy de falha**: hoje a falha é silenciosa (a folha não abre). Pergunta aberta.

### 8.6 Importação e Share Extension (R1 a R4)

- **Compartilhamento sem HTML e sem internet fica na caixa de entrada** e é tentado na próxima abertura (o spec não diz); outros erros descartam a entrada.
- **R3, cabeçalho/rodapé repetido**: só as duas primeiras e as duas últimas linhas de cada página contam, para não apagar frase repetida no meio do texto.
- Correções do verificador: trava de reentrada no `InboxProcessor`; SH2 quando o container do App Group não resolve; sobrescrito de unidade (m², 10³) não é nota; item de lista em Markdown vira parágrafo e bloco de código sai; parágrafo partido por quebra de página do PDF é juntado; erro bruto de leitura de documento vira E6.
- ZIPFoundation fixado em 0.9.21, para `THIRD_PARTY_NOTICES.md` não ficar desatualizado. Fixture `.docx` dos testes montada à mão.

### 8.7 Telas

- **T5 com três modos** (novo, item já salvo, gerar de novo com outra voz); `GenerationCreating` ganhou `createReplacementGeneration`. "Criar áudio" desfaz o item novo se a geração falhar e ignora toque duplo.
- **"Preparando" é um estado da T10**, não tela própria.
- **T10**: botão Fechar e arrastar para baixo (antes não havia como sair); "Exportar áudio" e "Gerar de novo com outra voz" também no menu (…), além do menu de contexto da Biblioteca.
- **Último item tocado volta ao mini player na abertura**, parado na posição salva; a velocidade padrão é aplicada ao abrir o item.
- **T6** mostra "Voz do iPhone · Premium/Aprimorada/Padrão" por grupo; dica D1 só para itens em português; com região no idioma, só vozes daquela região.
- **Cor**: laranja só para progresso, retomar e estado ativo; selo "Novo", valores de menu e campos desativados em cinza; botão principal em pílula na cor do texto (`PrimaryActionStyle`), também na Share Extension.
- **Mini player** com Liquid Glass no iOS 26 e material translúcido no 18–25; título que desliza quando não cabe (em `overlay`, para não alargar a tela em letras grandes).
- **Dynamic Type**: Biblioteca sem capa e sem corte de linhas em tamanhos de acessibilidade; boas-vindas rolam; `.title2` no lugar de `.title3`.
- **Boas-vindas com animação** (pedido do produto em 27/11/2026): barras de onda monocromáticas e entrada em sequência, sem gradiente; parado com "Reduzir movimento".
- Atalhos só de DEBUG: `-demoData` (5 itens de domínio público em estados diferentes) e `-demoScreen <review|iphoneVoices|settings|provider|player|welcome>`.

### 8.8 Player (R13, R20, R21)

- **Tempo ouvido é tempo de relógio** entre tiques (teto de 1 s), não tempo de mídia: a 2× conta o real, buscar posição e pausar não inflam. Também corrige os 10 s da R13 e a cadência de 5 s.
- **R13: os 95% só concluem com a geração terminada** (a estimativa da R6 podia concluir cedo). A barra acompanha o áudio se ele passar da estimativa.
- Fila do `AVQueuePlayer`: ignora fim de item que não é o atual, trata `failedToPlayToEndTime` como fim, guarda o deslocamento de um seek para trecho ainda não pronto. Cancelar a geração ou trocar a voz com trechos sumidos para o player e refaz a fila.

### 8.9 Exportação (R15)

- Os trechos são decodificados e regravados num único `.m4a` AAC 64 kbps mono, e uma exportação de passagem grava título e artista sem recodificar.
- O temporário é apagado ao fechar a folha por botão **ou gesto**, e também se a exportação falhar no meio.

### 8.10 Achados ao escrever esta documentação (corrigidos no épico 8.11)

Estes quatro pontos apareceram na comparação entre código e spec. Os testes que reproduzem os dois primeiros estão em `LePraMimTests/Review/DocFindingsTests.swift` e foram commitados falhando antes da correção.

- **Saldo da ElevenLabs na T5.** `ReviewModel.saldoCreditos` passou a vir do catálogo salvo nos Ajustes: a linha mostra "≈ N créditos · saldo M" (R9).
- **T8 "Importado em".** Mostra `criadoEm` do item (revisão de item salvo e player); importação nova mostra o momento da importação. Aberta do player, a T8 usa a origem e o idioma reais do item.
- **Falhas do Compartilhar.** A Biblioteca avisa uma vez a mensagem do primeiro compartilhamento que não pôde ser salvo (E2 ou E5).
- **Timeout da voz do iPhone.** Virou `ProviderError.instavel` e repete pela R8 antes de pausar com E8. Resposta inválida (`respostaInvalida`) continua sem repetir e pausa com E8.

---

## 9. Perguntas abertas

| # | Pergunta | Situação |
|---|---|---|
| P2 | Nome definitivo e ícone | **Decidida em 28/11/2026:** "Lê pra Mim"; ícone de linhas de texto que viram onda (branco e azul discreto sobre preto) |
| P3 | Preços de referência no lançamento | Conferir a `TabelaPrecos` na semana da submissão (seção 7) e atualizar `consultadaEm` |
| E11 | Copy de modelo indisponível | **Aprovada em 28/11/2026** |
| E12 | Copy para falha de exportação | **Criada em 28/11/2026:** "Não foi possível exportar o áudio. Tente de novo." (alerta na Biblioteca e no player) |

Já decididas: P1 (OpenAI entra com os modelos `tts` da conta, 27/11/2026) e P4 (sem "Zerar histórico" no v1).

## 10. Funcionalidades acrescentadas em 28/11/2026 (épicos 8.12 e 8.13)

### 10.1 Compartilhar de outros apps (R23)
- `Shared/SharedLinkExtractor` (compila no app e na Share Extension): `firstWebURL(in:)` devolve o primeiro link `http(s)` de um texto pelo `NSDataDetector`, sem pontuação final (um `)` só sai se não fecha `(` do endereço); `webURL(fromSharedItem:)` aceita `URL`, `String`, `NSString` e `Data`, todos pela mesma regra (host obrigatório; `file://` não conta).
- `ShareViewController`: lê primeiro o resultado do Safari (com HTML); senão `public.url` e `public.plain-text`. Sem link: SH2. Continua só gravando a caixa de entrada (R4), sem SwiftData na extensão.
- `Info.plist` da extensão: ativação também por texto (`NSExtensionActivationSupportsText`). Ao compartilhar texto sem link (ex.: Notas) a folha mostra SH2.
- Páginas que exigem login (X, LinkedIn, Medium para membros) chegam sem o login da pessoa: viram item com texto curto (E3 ao abrir).

### 10.2 Importar links em lote (R24, T23)
- `Import/LinkListParser`: `isLinkList(_:isCSV:)` — todas as linhas não vazias são link; em `.txt` a linha inteira, em `.csv` a primeira coluna (aspas respeitadas) com uma linha de cabeçalho aceita. `parse(_:existing:isCSV:)` limpa cada link (R1), tira repetidos, pula os que já estão na biblioteca (`LibraryRepository.existingSourceURLs()`, inclui arquivados) e fica com os primeiros 20 novos.
- `Import/BatchImporter` (`@MainActor`): um link por vez pelo `ArticleExtractor`; cada link vira `ItemBiblioteca` com `origem = link`, só texto (nenhuma geração — princípio 5) e selo "Novo"; texto curto é salvo; erro conta como falha e segue; `cancel()` para depois do link em andamento.
- `Features/Library/BatchImportView` (T23) dentro do fluxo Adicionar: arquivo `.txt`/`.csv` escolhido no Arquivos que é lista de links abre a T23 (B1–B4); depois progresso (B5) e resultado (B6, segunda frase só com falha). `.csv` que não é lista: E6. `.txt` que não é lista: importado como documento.
- Telas → dados: T23 lê `ItemBiblioteca.urlOrigem` (repetidos) e escreve `ItemBiblioteca` pelo `LibraryRepository.save`.
