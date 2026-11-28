# Plano 08 — Épico 8.8: player e transcrição

Aprovado em 28/11/2026 ("pode seguir no 8.8").

## Arquivos que mudam (em ordem)
1. `Player/PlaybackTimeline.swift` — linha do tempo global sobre os trechos: duração real dos prontos e estimada (R6) dos que faltam; total estimado até concluir e real depois (critério 8.8); conversão tempo global ↔ (trecho, deslocamento); pular ±15 s atravessando trechos (R21).
2. `Player/TranscriptTimeline.swift` — R20: frases por trecho (`NLTokenizer`), tempo de cada frase proporcional aos caracteres sobre a duração real do trecho; frase atual; tocar numa frase leva ao início dela; trecho pulado em cinza.
3. `Player/PlaybackTracker.swift` — R13 (`em_andamento` após 10 s tocados; `concluido` a 95% ou no fim; voltar ao início não desmarca), tempo realmente ouvido por dia (`SessaoEscuta`), posição salva a cada 5 s e ao pausar. Grava pelo `LibraryRepository`.
4. `Player/PlayerController.swift` — `AVQueuePlayer` sobre os arquivos dos trechos em ordem; começa quando o trecho 0 fica pronto; espera "Gerando o próximo trecho…" e continua sozinho; velocidades 0,75–2× com `audioTimePitchAlgorithm = .timeDomain`; sessão `.playback`/`.spokenAudio`; ligação pausa e não retoma sozinha.
5. `Player/NowPlayingBridge.swift` — tela de bloqueio e Central de Controle: título, fonte, capa, tocar/pausar, ±15 s, arrastar.
6. `Features/Player/` — T10 (tela cheia escura com transcrição, estados G1, G2, E7, E8, E9, C3, menu …) e T11 (mini player). Substitui a tela provisória "Preparando".
7. Info.plist: `UIBackgroundModes` = `audio`.
8. Testes da lógica pura (linha do tempo, transcrição, R13, cadência de salvamento).

## Riscos
- AVQueuePlayer, tela de bloqueio, AirPlay e ligação só se verificam em aparelho (roteiro manual).
- "Gerar de novo com outra voz", "Exportar áudio" e "Compartilhar link" no menu dependem do 8.9/8.10; aparecem lá.

## Divergências e decisões na implementação
- O player lê item e trechos pelo `GenerationStore` (`playerSnapshot`), que é o contexto que a fila atualiza a cada trecho; posição, estado e tempo ouvido são gravados pelo `LibraryRepository` (seção 7.5). A fila avisa o player a cada trecho pronto (sem polling, 17.11).
- "Preparando" deixou de ser tela própria: é um estado da T10 (nenhum trecho pronto). A `PreparingView` provisória saiu.
- Menu (…) da T10 neste épico: Velocidade, Cancelar geração (com C3, só com geração em andamento), Compartilhar link e Detalhes. "Gerar de novo com outra voz" e "Exportar áudio" entram com a Biblioteca e a exportação (8.9/8.10).
- Rótulos sem copy na seção 15, derivados das telas: "Pausar geração" (T10), "Retomar" (12.1), "Tentar de novo" (E8), "Ver trecho"/"Pular trecho" (E9), "Cancelar geração"/"Voltar" no alerta C3, "Trecho" (título da folha "Ver trecho").
- Tempo ouvido conta o tempo de relógio tocando (0,5 s por tique), independente da velocidade — é "tempo realmente tocado" (seção 7.2).
- Mini player usa `glassEffect` (Liquid Glass) no iOS 26 e material translúcido no iOS 18–25.
- Atalho de desenvolvimento `-demoScreen player` (só DEBUG): cria o item de demonstração, gera com a voz do iPhone e abre o player. Conferido no simulador: toca, a barra avança e a transcrição acompanha e rola.
- Após o verificador (testes que reproduzem no commit `188e1c2`, correção em modo de correção):
  - T10 ganhou botão "Fechar" (chevron) e arrastar para baixo fecha; antes não havia como sair da tela cheia.
  - Cancelar a geração tocando (C3): o player para e esvazia a fila (o áudio foi apagado); trechos sumidos também param o player numa troca de voz (R14).
  - Tempo ouvido (`SessaoEscuta`) passou a ser tempo de relógio entre tiques (`ListeningClock`, teto de 1 s), não de mídia: a 2× conta o real, e seek/pausa não inflam. Isso também corrige os 10 s da R13 e a cadência de 5 s.
  - R13: os 95% só concluem com a geração terminada (antes a estimativa R6 podia concluir cedo); a barra acompanha o áudio se ele passar da estimativa.
  - Fila do `AVQueuePlayer`: ignora fim de item que não é o atual, trata `failedToPlayToEndTime` como fim, e um seek para trecho ainda não pronto guarda o deslocamento até ele entrar na fila.
- Rótulos de VoiceOver acrescentados: "Fechar", "Posição", "Voltar 15 segundos", "Avançar 15 segundos", "Tocar"/"Pausar", "Mais opções", "Velocidade …", "AirPlay", "Volume", "Abrir player", "Toque para ouvir a partir desta frase".
