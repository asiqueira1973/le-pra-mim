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

## Épico 8.5 — Provedores e chaves (com a sua chave, digitada por você no aparelho)
- [ ] Google Gemini: chave válida conecta, mostra `••••` + 4 últimos, lista os modelos com o Flash-Lite escolhido e a voz Kore.
- [ ] Chave errada mostra "A chave da Google Gemini foi recusada. Confira a chave em Ajustes > Voz > Google Gemini." e não fica gravada.
- [ ] ElevenLabs: conecta, mostra "Créditos: N de M" e as vozes da sua conta.
- [ ] Modo avião depois de conectar: a tela mostra "Lista salva em <data>" e os menus continuam com a lista.
- [ ] Remover a chave do provedor padrão: o padrão volta para "Voz do iPhone".
- [ ] Restaurar um backup deste iPhone em outro aparelho: o app volta sem chave (Keychain `ThisDeviceOnly` não migra). Obs.: no iOS, item do Keychain pode sobreviver à desinstalação do app no mesmo aparelho; "Remover chave" é o caminho para apagar.

## Épico 8.6 — Provedores pagos (com a sua chave)
- [ ] Gemini Flash-Lite: "Gerar amostra" toca a frase S1; 3 artigos gerados — o preâmbulo ("Leia em voz alta…", "TEXTO:") **não** aparece no áudio.
- [ ] Gemini Flash: idem, para comparar qualidade.
- [ ] ElevenLabs: amostra e 1 artigo longo — sem "emenda" audível entre trechos (R19).
- [ ] OpenAI: testar `gpt-4o-mini-tts`, `tts-1` e `tts-1-hd` com 2 ou 3 vozes; anotar qual fica como padrão.
- [ ] Revogar a chave no site do provedor e gerar: aparece a mensagem de chave recusada e nada é repetido.

## Épico 8.7 — Motor de geração
- [ ] **iOS 26**, aparelho: "Criar áudio" num texto longo e bloquear a tela — a geração continua, com o progresso do sistema mostrando o título do item e "Gerando áudio — n de total".
- [ ] **iOS 18**, aparelho: o mesmo — a geração roda enquanto o sistema deixa; ao reabrir, continua do primeiro trecho não pronto.
- [ ] Forçar o fechamento do app (deslizar para cima) no meio de uma geração de 20 trechos e reabrir: retoma sem gerar de novo os prontos.
- [ ] Primeira geração com mais de 10 trechos: o iPhone pede permissão de notificação uma única vez. Com permissão, tirar a internet no meio: chega "Geração pausada: <título>".
- [ ] Modo avião no meio da geração: pausa com "Sem conexão…"; "Tentar de novo" com rede retoma.

## Épico 8.8 — Player
- [ ] Tela de bloqueio e Central de Controle mostram título, fonte e capa; tocar/pausar, ±15 s e arrastar a barra funcionam.
- [ ] AirPlay: escolher um alto-falante e o áudio sai por ele.
- [ ] Ligação telefônica no meio: pausa e, ao desligar, **não** volta a tocar sozinho.
- [ ] Velocidade 2×: a voz não fica aguda (tom preservado).
- [ ] Fechar o app tocando e reabrir: o item volta na posição salva.
- [ ] Gerar um texto longo com provedor pago e ouvir enquanto gera: quando o próximo trecho atrasa aparece "Gerando o próximo trecho…" e o som continua sozinho.
- [ ] VoiceOver no player: todos os controles têm rótulo em português.

## Épico 8.9 — Biblioteca e Ajustes
- [ ] Colar um link real em Adicionar → Lendo a página → Revisar → Criar áudio → o player abre e a Biblioteca mostra "Gerando n de total".
- [ ] Escolher um PDF no Arquivos → Revisar com o nome do arquivo.
- [ ] Deslizar para a esquerda arquiva; Ajustes > Arquivados mostra o item e deslizar desarquiva.
- [ ] Apagar pede "Apagar "<título>"? O texto e o áudio serão removidos deste iPhone."
- [ ] Ajustes > Aparência > Escuro muda o app inteiro na hora.
- [ ] Dynamic Type no maior tamanho de acessibilidade (AX3): Biblioteca e Player sem texto cortado.

## Épico 8.10 — Boas-vindas e exportação
- [ ] Primeira abertura depois de instalar: boas-vindas com a animação suave; "Começar" leva à Biblioteca; reabrir o app não mostra de novo.
- [ ] Com Ajustes > Acessibilidade > Movimento > Reduzir movimento: boas-vindas aparecem paradas.
- [ ] Item gerado com provedor pago: "Exportar áudio" abre a folha de compartilhamento com "<título>.m4a"; salvar no Arquivos e tocar o arquivo inteiro.
- [ ] Item gerado com a voz do iPhone: "Exportar áudio" não aparece (R15).
- [ ] VoiceOver: Biblioteca, Adicionar, Revisar e Player inteiros navegáveis com rótulos em português.

## Épico 8.12 — Compartilhar de outros apps
- [ ] Substack (app): Compartilhar → Lê pra Mim → "Salvo no Lê pra Mim" → item com o texto do post.
- [ ] Medium (app): artigo aberto vira item; artigo só para membros vem com aviso de texto curto ao abrir.
- [ ] X (app): compartilhar um artigo/post → item criado (ou aviso de texto curto, se exigir login).
- [ ] LinkedIn (app): compartilhar um artigo → item criado (ou aviso de texto curto).
- [ ] Notas: compartilhar um texto sem link → "Não foi possível salvar. Abra o Lê pra Mim e cole o link."

## Épico 8.13 — Importar links em lote
- [ ] Criar no app Arquivos um `.txt` com 5 links reais (um por linha) → Adicionar → documento → T23 "5 links encontrados" → Importar → "Importando 1 de 5…" → resultado → itens na Biblioteca com selo "Novo", sem áudio.
- [ ] Arquivo com 25 links: aviso "Só os primeiros 20 serão importados."
- [ ] Importar o mesmo arquivo de novo: "5 já estão na biblioteca e serão pulados."
- [ ] Cancelar no meio: o que já entrou fica.
- [ ] Planilha exportada como `.csv` com os links na primeira coluna e cabeçalho: abre a T23.

## Épico 8.14 — Ouvir hoje
- [ ] Menu de um item com áudio → "Adicionar ao Ouvir hoje" → aparece o cartão "Ouvir hoje · 1 item · <m> min" no topo da Biblioteca.
- [ ] Item sem áudio com a voz do iPhone como padrão → entra na fila e começa a gerar ("Gerando parte n de m").
- [ ] Com voz padrão paga (Gemini): item sem áudio abre a Revisar com o custo; Cancelar deixa o item na fila com "Sem áudio".
- [ ] "Tocar tudo" com 3 itens curtos e tela bloqueada: no fim de cada um, o próximo começa sozinho; o player mostra "Ouvir hoje · 2 de 3".
- [ ] Tela de bloqueio e fones (AirPods: duplo toque) pulam para o próximo item; o anterior volta.
- [ ] T24: arrastar muda a ordem; deslizar remove; "Limpar lista" pede confirmação e os itens continuam na Biblioteca com o áudio.
- [ ] Apagar um item da fila pela Biblioteca: ele some do cartão.
- [ ] No carro (CarPlay ou Bluetooth): próximo/anterior trocam de item.

## Épico 8.15 — Apresentação
- [ ] Apagar o app e instalar de novo pelo TestFlight: aparece a apresentação; as 5 páginas passam arrastando para o lado e com "Continuar"; "Começar" na última leva à Biblioteca; reabrir o app não mostra de novo.
- [ ] "Pular" na página 2 leva direto à Biblioteca.
- [ ] Ajustes > Sobre > "Ver apresentação" abre as 5 páginas de novo.
- [ ] Com "Reduzir movimento" ligado: a onda fica parada e as páginas trocam sem animação.
- [ ] Letras no maior tamanho (AX3): as páginas rolam, sem texto cortado.

## Épicos seguintes
(adicionados a cada épico: geração com tela bloqueada em iOS 18 e 26, ligação no meio da reprodução, AirPlay, VoiceOver, chave revogada no meio da geração, 3 artigos por provedor para o preâmbulo do Gemini.)
