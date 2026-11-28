# Plano 03 — Épico 8.3: Revisar e salvar

Aprovado em 27/11/2026.

## Arquivos que mudam (em ordem)
1. `Providers/TabelaPrecos.swift` — preço por minuto por modelo, com vigência (o Gemini muda de preço em 01/01/2027) e data de referência para a nota CU2.
2. `Domain/Estimates.swift` — R6 (duração) e R9 (custo em faixa ×0,8–×1,3; créditos ElevenLabs; "Grátis").
3. `Generation/Chunker.swift` — R5 (trazido do 8.7 porque "Criar áudio" já cria os trechos).
4. `Domain/VoiceSelection.swift`, `Domain/Preferences.swift`, `Providers/ProviderAvailability.swift` (provedores utilizáveis; sem chave até o 8.5; `FeatureFlags.openAIEnabled = false` até o spike da P1), voz padrão do iPhone.
5. `Features/Review/` — `ReviewModel`, T5 Revisar, T6 Escolher voz, T7 Editar texto, T8 Detalhes da importação, T9 Custo estimado, aviso A-CUSTO, tela provisória "Preparando o áudio…" (o player é do 8.8).
6. `App/DemoContent.swift` — conteúdo de demonstração (A13) e, só em DEBUG, `-demoScreen review` para abrir a T5 e tirar screenshot.
7. Testes em `LePraMimTests/Review/` e `LePraMimTests/Generation/`.

## Preços de referência (P3: conferir na semana da submissão)
Gemini, 25 tokens de áudio por segundo = 1.500 tokens/min; texto ≈ 4 caracteres por token, 900 caracteres/min (R6).
| Modelo | Até 31/12/2026 | A partir de 01/01/2027 |
|---|---|---|
| gemini-3.8-flash-lite-tts | US$ 6/1M áudio + 0,50/1M texto | US$ 12/1M áudio + 1,00/1M texto |
| gemini-3.8-flash-tts | US$ 9/1M + 0,50/1M | US$ 18/1M + 1,00/1M |
| gemini-3.1-flash-tts-preview | US$ 20/1M + 1,00/1M | — |
| gemini-2.5-flash-preview-tts | US$ 10/1M + 0,50/1M | — |
OpenAI gpt-4o-mini-tts: US$ 0,015/min (atrás da feature flag). ElevenLabs: créditos = caracteres × 1,0 (0,5 em Flash/Turbo).
Modelo fora da tabela usa o preço mais alto conhecido do provedor (estimativa conservadora).

## Riscos
- As vozes do iPhone só são listadas por inteiro no 8.4; aqui a T6 mostra a voz padrão do iPhone e os outros provedores desabilitados com "Configurar chave".
- Telas só são alcançáveis pelo `-demoScreen` até a Biblioteca (8.9).

## Testes que provam
R5 (limite por provedor, sem cortar palavra, frase só cortada se sozinha passar do limite, cobertura e ordem dos offsets); R6; R9 (faixa, créditos, grátis, troca de vigência); `ReviewModel` recalcula duração e custo ao editar texto e trocar voz; "Salvar" cria item sem geração; "Criar áudio" cria item + geração + trechos; A-CUSTO só com provedor pago acima de 30.000 caracteres; provedores utilizáveis = só voz do iPhone sem chave.

## Divergências e acréscimos encontrados na implementação
- R10: `Estimates.gastoDoTrecho` usa os minutos do trecho **sem** arredondar para cima (a R6 arredonda o item inteiro). Arredondar por trecho inflaria o gasto registrado (um trecho de 1.500 caracteres contaria 2 min em vez de 1,67). A faixa e o ponto médio são os da R9. Usado no épico 8.7.
- Copy sem texto na seção 15: falha de gravação na T5 mostra "Não foi possível salvar." (primeira frase de SH2). O aviso A-CUSTO usa a faixa sem o "~"/"≈" porque a frase já diz "cerca de".
- "Criar áudio" desfaz o item salvo se a geração não puder ser criada, e ignora um segundo toque enquanto o primeiro roda (`GenerationCreating` permite testar com um criador que falha). A assinatura passou a devolver opcional; o teste de criação foi ajustado à nova assinatura.
- Acréscimos fora da lista inicial: `Features/Common/PrimaryActionStyle.swift` (pílula na cor do texto, para não haver segundo acento — seção 16), cor de acento global laranja no `project.yml`, a folha da Share Extension (8.2) passando a usar a mesma pílula, `Estimates.segundos` (barra do player, 8.8) e a T6 já listando todas as vozes instaladas do idioma (a separação por qualidade e a amostra seguem no 8.4).
