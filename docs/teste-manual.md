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

## Épicos seguintes
(adicionados a cada épico: geração com tela bloqueada em iOS 18 e 26, ligação no meio da reprodução, AirPlay, VoiceOver, chave revogada no meio da geração, 3 artigos por provedor para o preâmbulo do Gemini.)
