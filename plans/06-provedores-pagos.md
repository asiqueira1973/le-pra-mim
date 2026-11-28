# Plano 06 — Épico 8.6: provedores pagos (Gemini, ElevenLabs, OpenAI)

Aprovado em 27/11/2026. P1 decidida: OpenAI entra com a lista de modelos `tts` da conta (padrão `gpt-4o-mini-tts`).

## Arquivos que mudam (em ordem)
1. `Generation/RetryPolicy.swift` — R8: 429, 5xx e timeout repetem com espera 2 s, 6 s, 18 s (ou `Retry-After`, se maior); 401/403 e 400 não repetem. Relógio de espera injetável.
2. `Providers/PCMAudio.swift` — lê o áudio do Gemini como WAV com cabeçalho RIFF **ou** PCM puro 24 kHz/16 bit/mono e grava `.m4a` AAC 64 kbps (R17), pelo `AudioFileWriter`.
3. `Providers/GeminiProvider.swift` — `generateContent` com o preâmbulo R18 (idioma do item; instruções de estilo, se houver), voz pré-pronta, header `x-goog-api-key`; resposta sem áudio conta como instabilidade (R8); 404 de modelo vira erro próprio (RK2).
4. `Providers/ElevenLabsProvider.swift` — `text-to-speech/<voz>?output_format=mp3_44100_128` com `previous_text`/`next_text` (até 500 caracteres, R19) e estabilidade/similaridade; grava `.mp3`.
5. `Providers/OpenAIClient.swift`, `OpenAIVoices.swift`, `OpenAIProvider.swift` — validação (`GET /v1/models`), modelos com `tts`, 13 vozes (padrão `marin`), `/v1/audio/speech` com `response_format: aac` e `instructions`; o AAC recebido é regravado como `.m4a`. Header `Authorization: Bearer`. Flag ligada.
6. `Providers/SpeechProviders.swift` — fábrica: lê a chave do Keychain e monta o provedor certo.
7. "Gerar amostra" (T13): sintetiza S1, toca e registra o gasto (`GenerationStore.recordSpend`, R10).
8. Testes com `URLProtocol` falso: sucesso, 401, 429 com nova tentativa, 500 com nova tentativa, Gemini devolvendo texto, WAV e PCM puro, corpo da ElevenLabs com continuidade, OpenAI com Bearer e AAC.

## Riscos
- PV1: os três modelos da OpenAI desligam em 06/01/2027; a flag desliga o provedor sem afetar o resto.
- R8 diz "até 3 tentativas com espera 2 s, 6 s, 18 s": interpretado como a primeira chamada + 3 novas tentativas (as três esperas), o que casa com E8 ("não respondeu depois de 3 tentativas").
- Sem ferramenta de MP3 no Mac: o teste da ElevenLabs gera quadros MP3 de silêncio válidos na hora.
- Verificação de áudio real (preâmbulo do Gemini não lido, qualidade) é manual, com a chave do Alexandre.

## Divergências e ajustes encontrados na implementação
- R18: instruções de estilo da T15 entram como " Estilo: <texto>." logo antes da linha `TEXTO:` (o spec não diz onde); sem estilo, o preâmbulo é literal.
- OpenAI: o AAC (ADTS) recebido é decodificado e regravado como `.m4a` AAC 64 kbps mono — o `formato_audio` não tem "aac" e o player/exportação usam `.m4a`.
- ElevenLabs: R19 "quando o modelo aceitar" = todos menos a família v3.
- 404 vira `modeloIndisponivel` (RK2), sem repetir; a reação (recarregar catálogo e pedir nova escolha) é do 8.7.
- `ProviderHTTP.send` ganhou `authPrefix` (Bearer da OpenAI) e o mapeamento de status virou função própria.
- Testes antigos ajustados à decisão da P1: a OpenAI aparece na lista da T6 (sem chave, não utilizável) e a validação da OpenAI agora chama `GET /v1/models`.
- Bug encontrado pelo teste novo, corrigido em modo de correção: o id da voz da ElevenLabs era codificado demais (`-` virava `%2D`).
- "Gerar amostra" (critério 8.5): sintetiza S1, toca e grava o gasto via `GenerationStore.recordSpend`.
- Arquivos: `OpenAIClient`, `OpenAIVoices` e `OpenAIProvider` ficaram juntos em `Providers/OpenAIProvider.swift`; `Features/Voices/SamplePlayer.swift` (toca a amostra) entrou fora da lista.
- Spec: E10 marcada como aprovada (aprovação do Alexandre em 27/11/2026, nesta conversa) e decisão da P1 registrada na própria linha da tabela.
- A amostra apaga o arquivo anterior do diretório temporário.
- **Fica para o 8.7:** ligar a `RetryPolicy` ao motor de geração (pausar com E8, falhar com E7 na geração inteira, E9 no trecho) e reagir ao `modeloIndisponivel` (RK2).
