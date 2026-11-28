# Plano 07 — Épico 8.7: motor de geração

Aprovado em 28/11/2026.

## Arquivos que mudam (em ordem)
1. `Generation/GenerationStore.swift` — transições das seções 12.1/12.2 num lugar só: marcar trecho gerando, contar tentativa, pausar (E8/E9/E1/modelo), falhar (E7), retomar, cancelar (apaga arquivos), pular trecho (0,5 s de silêncio, `erroCodigo = "pulado"`), próxima geração da fila, retomada ao abrir (R11, agora também gerações `pendente` que nunca começaram) e troca de voz (R14).
2. `Generation/ReplacementRegistry.swift` — R14 sem mudar o schema: a geração nova fica sem item até o trecho 0 ficar pronto; o vínculo "substitui a geração do item X" fica no `UserDefaults` do App Group. No trecho 0, a antiga e seus arquivos são apagados e a posição volta a 0.
3. `Generation/GenerationQueue.swift` — R7: uma geração ativa por vez (as outras esperam em ordem), até 2 trechos em paralelo, `RetryPolicy` (R8), contexto vizinho (R19), arquivo em `Audio/<geração>/<ordem>.<formato>`, gasto por trecho (R10). Pausar não joga fora requisição em andamento (princípio 4); cancelar interrompe.
4. `Generation/GenerationMessages.swift` — copy E1, E7, E8, E9 e a nova E11 (modelo indisponível, RK2) — **provisória, aguarda aprovação**.
5. `Generation/BackgroundRunner.swift` — R12: `BGContinuedProcessingTask` no iOS 26 (título = título do item, progresso = prontos/total); `beginBackgroundTask` no iOS 18–25. `BGTaskSchedulerPermittedIdentifiers` no Info.plist.
6. `Generation/GenerationNotifier.swift` — A8: pede permissão só na primeira geração com mais de 10 trechos; N1 "Geração pausada: <título>" quando pausa por erro.
7. `App/AppServices.swift` — na abertura: `AudioJanitor.sweep()` → limpeza de substituições órfãs → `resumePending` → fila. "Criar áudio" passa a enfileirar.
8. Testes com provedor falso.

## Riscos
- `BGContinuedProcessingTask` só existe no iOS 26 e não roda em teste de unidade: aparelho bloqueado vai para o roteiro manual.
- Sem copy para "modelo indisponível" (RK2): E11 proposta.

## Testes que provam
20 trechos com no máximo 2 em paralelo; uma geração por vez; matar no meio e retomar só os que faltam (R11); 401 → `falhou` com E7 sem novas requisições; tentativas esgotadas → `pausada` com E8 e retomada; 400 → `pausada` com E9 e "Pular trecho"; pausar e retomar; cancelar apaga trechos e arquivos; R14 com a antiga tocável até o trecho 0 da nova.

## Divergências e decisões na implementação
- R11: além das gerações `gerando`, as `pendente` (pedidas e nunca começadas porque o app fechou) também voltam para a fila na abertura. `pausada` continua só por ação da pessoa.
- R14 sem mudar o schema: a geração nova fica sem item até o trecho 0 ficar pronto; o vínculo fica no `ReplacementRegistry` (`UserDefaults` do App Group). Na abertura, gerações sem item que não são troca registrada são apagadas com os arquivos.
- Pausa pela pessoa não interrompe a requisição em andamento (o trecho é pago e salvo, princípio 4); só não começa trecho novo. Cancelar interrompe.
- Sem internet durante a geração: pausa com E1 (a R8 não fala de rede; E8 diria "3 tentativas", que não houve).
- E11 (modelo indisponível, RK2) acrescentada à seção 15 como provisória, aguardando aprovação. A geração pausa; recarregar o catálogo fica com a T13 (a pessoa escolhe outro modelo e toca "Tentar de novo").
- "Pular trecho": 0,5 s de silêncio em `.m4a`, `erroCodigo = "pulado"`, sem `RegistroGasto` e sem contar caracteres enviados.
- `Preferences` passou a `@unchecked Sendable` (`UserDefaults` é seguro entre threads) para a fila ler as escolhas do provedor.
- `BGContinuedProcessingTask`: identificadores `<bundle>.geracao.*` no Info.plist; estratégia `.queue`.
- A tela "Preparando" e o player (T10) chegam no 8.8; o botão "Gerar de novo com outra voz" e os menus, no 8.9.
- Após o verificador (testes que reproduzem commitados falhando em `020c65f`, correção em modo de correção):
  - **Crash no iOS 26** ao recomeçar a mesma geração (pausa → retomar, erro → tentar de novo, segundo plano expirado → voltar): o `BGTaskScheduler` não aceita registrar de novo o mesmo identificador. Reproduzido no simulador iOS 26.1 (`NSInternalInconsistencyException`, "has already been registered") com o código antigo; o identificador agora é novo a cada execução. Teste `BackgroundRunnerTests`.
  - "Retomar" logo depois de "Pausar" se perdia: agora desfaz o pedido de pausa da geração ativa.
  - Áudio que chega depois de um cancelamento era descartado e gerado de novo (pago duas vezes): agora fica salvo. `URLError.cancelled` vira cancelamento (não instabilidade) e a `RetryPolicy` não conta tentativa quando a tarefa foi cancelada.
  - Segundo trecho com erro na mesma rodada voltava a ficar `gerando` numa geração pausada: volta a `pendente` (12.2).
  - Pausar uma geração `falhou` virava `pausada` e apagava o E7: `pause` só sai de `pendente`/`gerando` (12.1).
  - N1 ("Geração pausada") só para pausa por erro, não para falha (E7).
  - R14: o registro da troca só é apagado depois do save, para um encerramento no meio não fazer a geração nova parecer órfã.
- A tarefa em segundo plano começa no primeiro progresso da geração (inclui retomadas e a próxima da fila), não só no toque em "Criar áudio"; em segundo plano a submissão pode falhar em silêncio e vale a R11.
