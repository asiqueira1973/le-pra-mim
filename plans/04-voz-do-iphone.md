# Plano 04 — Épico 8.4: Voz do iPhone

Aprovado em 27/11/2026.

## Arquivos que mudam (em ordem)
1. `Providers/SpeechProvider.swift` — o contrato da seção 4.2 (`SpeechProvider`, `Voice`, `VoiceModel`, `SynthesisContext`, `SynthesizedAudio`) que os quatro provedores implementam.
2. `Providers/AudioFileWriter.swift` — grava buffers PCM em `.m4a` AAC 64 kbps mono (R17), convertendo para `Float32` (PV3); devolve a duração lida do arquivo. Reaproveitado pelo Gemini no 8.6.
3. `Providers/IphoneSpeechProvider.swift` — `AVSpeechSynthesizer.write(_:toBufferCallback:)` gravando um arquivo por trecho; fim pelo buffer vazio ou pelo delegate; timeout de 60 s (R8).
4. `Domain/VoiceSelection.swift` — `IphoneVoices` passa a agrupar por qualidade (Premium, Aprimorada, Padrão) e a dizer quando mostrar a dica D1.
5. `Features/Voices/` — lista de vozes do iPhone por qualidade com amostra (frase S1, falada na hora), usada na T6 e na T16 (Voz do iPhone, que grava a voz padrão nas preferências).
6. `Export/AudioExportPolicy.swift` — R15: exportar só com geração `concluida` e provedor ≠ voz do iPhone (o botão entra nos menus do 8.9/8.10).
7. Testes em `LePraMimTests/Voices/`.

## Riscos
- PV3: `AVSpeechSynthesizer.write` mudou entre versões; só o simulador iOS 26.1 está disponível — iOS 18 vai para o roteiro manual em aparelho.
- O sintetizador pode não entregar o buffer vazio final em alguma versão: o fim também vem pelo `didFinish` do delegate, e há timeout.

## Testes que provam
Artigo de 3.000 caracteres vira trechos `.m4a` (AAC, mono, 64 kbps) tocáveis com duração lida do arquivo, e a geração conclui via `markChunkReady`; vozes filtradas pelo idioma do item (pt-BR quando nulo); agrupamento por qualidade em ordem; dica D1 só quando todas as vozes são padrão; R15.

## Divergências e ajustes encontrados na implementação
- Filtro de idioma: item com região (`pt-PT`) recebia também as vozes do Brasil. Corrigido com teste que reproduziu antes (modo de correção); com região, ficam só as vozes da região, se houver.
- Num botão, `.foregroundStyle(.primary)` herda o acento laranja; o nome da voz passou a usar `Color.primary` para o laranja ficar só na marca de selecionada (seção 16).
- O teste de síntese lia `arquivoAudio` de um objeto buscado antes do `markChunkReady`; ajustado no próprio teste (ainda não commitado) para montar o caminho relativo.
- A T6 agora mostra "Voz do iPhone · Premium/Aprimorada/Padrão" no cabeçalho de cada grupo, e os provedores pagos abaixo.
- Atalho de desenvolvimento `-demoScreen iphoneVoices` (só em DEBUG) para conferir a T16.
- Só o simulador iOS 26.1 foi testado; iOS 18 e aparelho estão em `docs/teste-manual.md`.
- Após o verificador (testes escritos antes e vistos falhando, correção em modo de correção): a amostra volta a "ouvir" quando a frase termina sozinha (delegate); buffers que chegam depois do fim são ignorados (antes podiam reabrir e apagar o arquivo pronto); tarefa já cancelada encerra na hora; arquivo parcial é apagado em erro, timeout ou cancelamento; o teste confere a taxa média do AAC (48–80 kbps); a dica D1 só aparece para itens em português.
