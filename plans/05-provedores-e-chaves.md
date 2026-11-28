# Plano 05 — Épico 8.5: configuração de provedores e chaves

Aprovado em 27/11/2026.

## Arquivos que mudam (em ordem)
1. `Providers/KeychainStore.swift` — chave por provedor no Keychain (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`, service `lepramim.<provedor>`), máscara `••••a1B2`; implementa `KeyAvailability`.
2. `Providers/ProviderHTTP.swift` — cliente REST com `URLSession` efêmera (seção 20.2), chave só no header, erros mapeados (401/403 → E7; sem rede → E1).
3. `Providers/GeminiClient.swift` + `GeminiVoices.swift` — validação (`GET /v1beta/models?pageSize=1`), modelos paginados com `tts` no nome, padrão flash-lite mais recente (R16), 30 vozes fixas conferidas na documentação em 27/11/2026, voz padrão Kore.
4. `Providers/ElevenLabsClient.swift` — validação e saldo (`GET /v1/user/subscription`), modelos com `can_do_text_to_speech`, padrão `eleven_multilingual_v2`, vozes da conta (`GET /v2/voices`, paginado), voz padrão = primeira.
5. `Providers/ProviderCatalog.swift` — cache de 24 h por provedor em JSON no App Group; sem rede, usa o cache e informa a data ("Lista salva em <data>"). Nunca guarda a chave.
6. `Domain/Preferences.swift` — por provedor: modelo, voz e ajustes avançados (instruções de estilo; estabilidade e similaridade).
7. `Features/Settings/` — T12 (seção Voz e provedor padrão; as outras seções entram no 8.9), T13 Provedor, T14 Configurar chave, T15 Avançado, com o modelo `ProviderSettingsModel`.
8. T6 passa a listar as vozes dos provedores conectados (do catálogo) e o `ReviewModel` usa o `KeychainStore`.
9. Testes com `URLProtocol` falso, sem chave real e sem rede.

## Fora deste épico
- "Gerar amostra" de provedor pago precisa da síntese (8.6): o botão existe na T13 e o critério é verificado no fechamento do 8.6.
- OpenAI fica atrás da flag até o spike da P1 (8.6).

## Riscos
- Gemini 3.8 sem streaming devolve **WAV com cabeçalho RIFF** (24 kHz, mono, 16 bit), não PCM puro como diz o spec: o conversor do 8.6 detecta os dois. `CLAUDE.md` atualizado.
- Keychain no simulador funciona no app hospedeiro dos testes; aparelho fica no roteiro manual.

## Testes que provam
Chave inválida não é gravada (E7); válida vai só para o Keychain com o atributo certo e aparece mascarada; remover chave de provedor padrão volta para a voz do iPhone; modelos e vozes vêm da API e ficam em cache de 24 h; sem rede usa o cache com a data; saldo da ElevenLabs; a chave só vai no header ao host oficial (nunca na URL, nunca no cache).

## Divergências e ajustes encontrados na implementação
- T12 só com a seção Voz neste épico (Biblioteca, Aparência, Reprodução e Sobre no 8.9).
- Erros de API fora da geração sem copy na seção 15 (limite, instabilidade, resposta inválida): nova copy **E10** "A <provedor> não respondeu. Tente de novo em instantes." acrescentada à seção 15 como provisória, aguardando aprovação do responsável de produto. Na geração valem E8/E9.
- `.swiftlint.yml`: `nesting.type_level: 3` (CodingKeys das respostas da API) e `large_tuple.warning: 4` (cenários de teste).
- Valores dos menus em cinza e campos desabilitados sem chave em cinza: o laranja fica só para progresso, retomar e estado ativo (seção 16).
- "Gerar amostra" fica desabilitado até a síntese do 8.6; o critério correspondente do 8.5 é verificado no fechamento do 8.6.
- Os arquivos que tocam a chave foram escritos pela ferramenta de edição, para os hooks do Anexo B conferirem (nenhum bloqueio).
- Atalhos de desenvolvimento `-demoScreen settings` e `-demoScreen provider` (só em DEBUG).
- Após o verificador (testes escritos antes e vistos falhando, correção em modo de correção): **redirecionamento levava o header da chave a outro host** — agora a sessão recusa todo redirecionamento (seção 20.2); validação da OpenAI recusa em vez de aceitar qualquer chave enquanto não há cliente. Teste de vazamento passou a ler o arquivo cru do cache e a suíte certa de preferências. "Provedor padrão" com provedor conectado e sem voz usa o padrão do catálogo; sem catálogo, o menu volta.
