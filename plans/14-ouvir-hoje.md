# Plano 14 — Épico 8.14: fila "Ouvir hoje"

Pedido do responsável de produto em 28/11/2026, depois do teste no aparelho. Ele imagina alguém montando, antes de sair, uma lista de textos para ouvir em sequência no trânsito ou no transporte público. Decisões dele: (1) um item sem áudio entra na fila e é gerado com a voz padrão; (2) um item que termina de tocar **continua** na fila; (3) a fila aparece no topo da Biblioteca. Aprovado em 28/11/2026 ("pode seguir no 8.14").

## Regra nova (R25) — Ouvir hoje
- Existe uma única fila. Ela guarda a ordem dos ids dos itens no App Group, em `UserDefaults`, do mesmo jeito que o `ReplacementRegistry`. **O schema não muda** (SchemaV1 continua).
- O item entra pelo menu de contexto da Biblioteca e pelo menu (…) do player ("Adicionar ao Ouvir hoje"). Se já estiver na fila, o menu mostra "Remover do Ouvir hoje".
- Item sem áudio, ao entrar, vai para a geração com a **voz padrão** (Ajustes > Voz padrão), na fila do motor que já existe, um por vez. Com voz paga, antes de gerar aparece o mesmo aviso de custo da revisão (A-CUSTO) para aquele item; "Cancelar" coloca o item na fila sem áudio, e ele mostra "Sem áudio".
- "Tocar tudo" começa no primeiro item. Cada item toca da posição salva; se já foi concluído, toca do início. No fim de um item, o player passa sozinho para o próximo que tem áudio pronto. Se o próximo ainda está gerando, mostra "Gerando o próximo trecho…" (G2) e continua quando ficar pronto. No fim da lista, para.
- Na tela de bloqueio e na Central de Controle, "próxima faixa" e "faixa anterior" pulam entre os itens da fila (ficam desligados quando a fila não está tocando).
- Item que termina continua na fila (decisão 2) e fica marcado como ouvido, como hoje (R13).
- Apagar ou arquivar um item tira o item da fila.
- "Limpar lista" pede confirmação e esvazia a fila. Os itens continuam na Biblioteca e não perdem o áudio.

## Telas
- **Biblioteca (T2):** cartão no topo, só quando a fila tem itens: "Ouvir hoje · 5 itens · 42 min" e o botão "Tocar tudo". A duração soma o áudio pronto; quando falta áudio, mostra "cerca de" com a estimativa da R6.
- **T24 Ouvir hoje** (nova, abre ao tocar no cartão): a lista na ordem, com reordenar por arrastar, deslizar para remover, estado de cada item (pronto / gerando parte n de m / sem áudio / ouvido), "Tocar tudo" e "Limpar lista".
- **Player (T10):** quando toca a fila, mostra "Ouvir hoje · 2 de 5" acima do título.

## Copy nova (seção 15) — rascunho, para aprovar junto
| ID | Onde | Texto |
|---|---|---|
| OH1 | Cartão e título da T24 | Ouvir hoje |
| OH2 | Subtítulo do cartão | <n> itens · <duração> (1 item · …) |
| OH3 | Botão | Tocar tudo |
| OH4 | Menus | Adicionar ao Ouvir hoje / Remover do Ouvir hoje |
| OH5 | Botão da T24 | Limpar lista |
| OH6 | Confirmação | Limpar a lista Ouvir hoje? Os itens continuam na Biblioteca. [Limpar] [Cancelar] |
| OH7 | Player | Ouvir hoje · <n> de <total> |
| OH8 | Item da T24 sem áudio | Sem áudio |

## Arquivos
1. `Data/ListenTodayStore.swift`: a fila (ler, adicionar, remover, mover, limpar, tirar ids que sumiram).
2. `Player/PlayerController.swift`: modo fila (próximo item no fim, anterior/próximo, "n de total").
3. `Player/NowPlayingBridge.swift`: próxima e anterior quando a fila está tocando.
4. `App/AppServices.swift`: adicionar com geração na voz padrão; apagar e arquivar tiram da fila.
5. `Features/Library/ListenTodayCard.swift`, `Features/Library/ListenTodayView.swift` (T24), menus da Biblioteca e do player.
6. `spec.md`: R25, T24, OH1–OH8, épico 8.14 e item 17 do escopo. `docs/teste-manual.md`: roteiro da fila.
7. Testes: ordem, mover, remover, limpar, item apagado ou arquivado sai, sem duplicar; item sem áudio gera com a voz padrão; passagem automática para o próximo; espera do próximo que está gerando; fim da lista; anterior e próximo; posição salva e concluído do início.

## Verificação
`scripts/verify.sh` limpo, subagente verificador, gitleaks, depois um build no TestFlight.

## Decisões na implementação
- `ListenTodayCard` e `ListenTodayView` ficaram em `Features/ListenToday/` (como diz a R25), e não em `Features/Library/` como este plano previa.
- Com voz paga, a confirmação abre a tela Revisar (voz padrão já escolhida e custo à vista) em vez de um alerta. "Cancelar" deixa o item na fila com "Sem áudio".
- Na T24, deslizar mostra "Remover" (OH9, acrescentado). O botão padrão do sistema diria "Apagar", que dá a entender o contrário da OH6.
- Com a fila tocando, ±15 s saem da tela de bloqueio para próximo/anterior aparecerem. Os botões ±15 s do player continuam.
- Item cuja geração falhou sem nenhum trecho pronto gera de novo ao entrar na fila (pela troca de voz, R14). Item pausado sem trecho pronto é pulado ao tocar.

## Achados do verificador (28/11/2026)
Testes que reproduzem estão no commit `395220a` (épico em andamento, com eles falhando). Em seguida veio a correção em modo de correção:
1. **Fim da fila e "anterior" sem anterior:** o áudio seguia com a tela em pausa. Agora o fim da fila pausa de verdade e sai do modo fila. "Anterior" sem item anterior volta ao início do item atual. "Tocar tudo" sem nada tocável não mexe no que já toca.
2. **T24:** a posição na tela não batia com a fila guardada. Agora tocar usa o id, e reordenar grava a ordem que a tela mostra.
3. **Item atual removido da fila:** o próximo passou a ser o primeiro item que vinha depois dele e continua na fila. O rótulo some enquanto o item que toca não é da fila.
4. **Itens tocados em sequência:** cada um perde o selo "Novo" e vira o último tocado.
5. **Rótulo e próximo/anterior depois do fim:** somem.
6. **Tela de bloqueio:** ±15 s desligados com a fila tocando.
7. **Geração pausada ou com falha sem trecho pronto:** é pulada.
8. **Adder:** uma falha sem áudio gera de novo.
9. **T24:** um item sem áudio não toca, e o player só abre se a fila começou.
10. **Copy:** a dica de acessibilidade inventada foi retirada; "Remover" foi para o spec (OH9).

Também entrou o teste de espera pelo próximo item que ainda está gerando.
