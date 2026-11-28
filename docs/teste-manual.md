# Roteiro de teste manual

Itens que dependem de aparelho, rede ou outro app (spec, seção 22). Marque com data, aparelho e versão do iOS.

## Épico 8.2 — Importação
- [ ] Artigo `https://alexandresiqueira.substack.com/p/testes-com-geracao-de-video-por-api` importa com o título "Testes com geração de vídeo por API" e texto sem menu, rodapé ou botões de assinatura.
- [ ] PDF de 10 páginas com texto importa em menos de 3 s num iPhone 13 (17.1).
- [ ] Sem rede (modo avião), colar link mostra "Sem conexão. Verifique a internet e tente de novo."
- [ ] Share Extension a partir do Safari, do Chrome e do app do Substack mostra "Salvo no Lê pra Mim"; o item aparece no topo da Biblioteca com selo "Novo" ao abrir o app.
- [ ] Share Extension não passa de 100 MB de memória numa página grande (Instruments, alvo da extensão).
- [ ] Ao abrir o app frio (sem estar em segundo plano), um compartilhamento pendente vira item sem precisar sair e voltar.
- [ ] Página com paywall mostra o aviso de texto curto com "Salvar mesmo assim".

## Épico 8.4 — Voz do iPhone
- [ ] Artigo de 3.000 caracteres vira trechos `.m4a` tocáveis num aparelho com **iOS 18** (PV3: `AVSpeechSynthesizer.write`). No simulador iOS 26.1 o teste automático passa.
- [ ] O mesmo num aparelho com **iOS 26**.
- [ ] O som gravado não tem ruído, chiado nem velocidade errada (ouvir 2 trechos).
- [ ] Com uma voz aprimorada ou premium baixada em Ajustes > Acessibilidade > Conteúdo Falado, ela aparece no grupo certo da T16 e a dica de download some.
- [ ] O botão de amostra toca a frase "Olá. Esta é a voz que vai ler seus artigos e documentos." e, tocado de novo, para.

## Épicos seguintes
(adicionados a cada épico: geração com tela bloqueada em iOS 18 e 26, ligação no meio da reprodução, AirPlay, VoiceOver, chave revogada no meio da geração, 3 artigos por provedor para o preâmbulo do Gemini.)
