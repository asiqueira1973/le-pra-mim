# Plano 15 — Épico 8.15: apresentação no primeiro uso

Pedido e aprovado pelo responsável de produto em 28/11/2026 ("pode seguir no 8.15 com as 5 páginas"), depois do teste no aparelho.

## O que muda
- A T1, que era uma tela de boas-vindas, vira uma apresentação de 5 páginas (`TabView` paginado), com "Pular" em todas menos a última e "Continuar" até a última, onde o botão vira "Começar".
- A página 1 é a boas-vindas de hoje, com a onda animada. As páginas 2 a 5 têm um ícone grande do sistema, monocromático, um título e um texto.
- Aparece só no primeiro uso (`onboardingSeen`). "Ver apresentação" em Ajustes > Sobre abre de novo.
- Com "Reduzir movimento", nada se anima: a onda fica parada e as páginas trocam sem transição.

## Copy (seção 15) — aprovada
| ID | Página | Título | Texto |
|---|---|---|---|
| O1 | 1 | Lê pra Mim | Transforme artigos e documentos em áudio, para ouvir quando não dá para ler. / Seus textos ficam no seu iPhone. |
| O2 | 2 | Traga qualquer texto | Cole um link, escolha um PDF, Word ou arquivo de texto, ou compartilhe direto do Safari, Substack, Medium, X e LinkedIn. Dá até para importar uma lista de links de uma vez. |
| O3 | 3 | Traga sua própria voz de IA | Comece de graça com a voz do iPhone. Para vozes mais naturais, conecte sua chave da OpenAI, do Google Gemini ou da ElevenLabs e pague direto ao provedor só o que usar. Não gostou? Gere de novo com outra voz. |
| O4 | 4 | Ouvir hoje | Monte a lista do dia e ouça tudo em sequência, no trânsito ou no transporte público, sem mexer no celular. |
| O5 | 5 | Ouça do seu jeito | Acompanhe o texto destacado enquanto ouve, mude a velocidade, exporte o áudio e compartilhe o link do artigo. |
| O6 | botões | — | Pular · Continuar · Começar · Ver apresentação (Ajustes > Sobre) |

## Arquivos
1. `Features/Onboarding/OnboardingContent.swift`: as páginas (copy) e a lógica de navegação (próxima, última, título do botão).
2. `Features/Onboarding/OnboardingView.swift`: o `TabView` paginado, "Pular" e o botão principal; a página 1 reaproveita a `WelcomeView` sem o botão.
3. `Features/Onboarding/WelcomeView.swift`: o botão passa a ser opcional e a copy O1 é atualizada.
4. `App/LePraMimApp.swift`: abre a `OnboardingView` no lugar da `WelcomeView`.
5. `Features/Settings/LibrarySettingsViews.swift`: "Ver apresentação" no Sobre.
6. `spec.md`: T1, O1–O6, épico 8.15. `docs/teste-manual.md`: roteiro.
7. Testes: 5 páginas na ordem com a copy, título do botão (Continuar e Começar), avançar e terminar.

## Verificação
`scripts/verify.sh` limpo, subagente verificador, gitleaks, depois um build no TestFlight.

## Depois do verificador (28/11/2026)
Não houve nada bloqueante. Os pontos menores foram resolvidos assim:
- voltar à página 1 não repete a animação de entrada;
- a apresentação aberta pelo Sobre segue a aparência escolhida no app;
- a página 1 tem folga embaixo para os pontos de página não cobrirem o texto;
- "Pular" fica escondido do VoiceOver na última página;
- o título da página 1 vem do conteúdo;
- o teste passou a conferir a copy completa de todas as páginas.
