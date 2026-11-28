# Plano 09 — Épico 8.9: Biblioteca, Uso, Armazenamento e Ajustes

Aprovado em 28/11/2026 (o responsável de produto autorizou seguir nos próximos épicos enquanto estava fora; plano registrado aqui antes do código, como nos anteriores).

## Arquivos que mudam (em ordem)
1. `Data/LibraryRepository.swift` — lista por filtro (Todos · Não ouvidos · Em andamento · Concluídos) e busca por título/domínio juntos, em `criadoEm` decrescente; arquivar/desarquivar; arquivados.
2. `Domain/UsageStats.swift` — T17: tempo ouvido total, hoje, semana (começa no domingo, fuso local), dias com escuta; gasto estimado por provedor no mês civil e total (R10), ElevenLabs em créditos, voz do iPhone "Grátis".
3. `AudioStorage.totalBytes()`, `GenerationStore.itemsWithAudioCount()` e `GenerationStore.removeAllAudio` — T18: espaço de `Audio/`, itens com áudio, "Remover todos os áudios" (C4) mantém os textos.
4. `Features/Library/` — T2 Biblioteca (título grande, busca, filtros, linhas com capa/ícone, duração, progresso de escuta, "Gerando n de total", pausa laranja, selo "Novo", vazio V1, esqueleto ao carregar, deslizar = Arquivar, menu de contexto, C2), T3 Adicionar (colar link, documento, E1/E2/E6), T4 Lendo a página (E3 "Salvar mesmo assim", E4, E5), T19 Arquivados (V2). Tocar no item: player se tem áudio, Revisar se não tem (a T5 passa a aceitar item já salvo). Selo "Novo" some ao abrir (A11).
5. Menu de contexto: Arquivar, Apagar (C2), Gerar de novo com outra voz (R14, com voz e custo), Remover áudio, Compartilhar link. "Exportar áudio" entra no 8.10 com o exportador.
6. `Features/Settings/` — T12 completa: Biblioteca (Uso, Armazenamento, Arquivados), Aparência (Sistema/Claro/Escuro), Reprodução (Velocidade padrão), Sobre (Privacidade P-1, Sobre com versão, repositório e créditos de terceiros).
7. `RootView` vira a Biblioteca, com o mini player.
8. Testes da lógica (filtros + busca, arquivar, Uso com semana no domingo, gasto por mês, armazenamento, remover todos os áudios).

## Decisões
- P4: sem "Zerar histórico" na tela Uso.
- Aparência e velocidade padrão vão nas `Preferences` (seção 7).

## Divergências e decisões na implementação
- Leituras da Biblioteca usam um `ModelContext` novo a cada recarga (`LibraryQueries`), para ver o que a fila gravou no contexto dela; escritas continuam só pelo `LibraryRepository` e `GenerationStore`. As listas recarregam por `AppServices.libraryVersion` (sem polling).
- A T5 ganhou modos: item novo, item já salvo (Revisar de item sem áudio; "Salvar" grava o texto) e "Gerar de novo com outra voz" (R14; sem Editar texto nem Salvar). `GenerationCreating` ganhou `createReplacementGeneration`.
- Último item tocado volta ao mini player na abertura do app, parado na posição salva (fecha o critério 8.8 "fechar e reabrir retoma"). Velocidade padrão aplicada ao abrir o item.
- Preferências novas: aparência, velocidade padrão, último item tocado e boas-vindas vistas (8.10).
- Rótulos sem copy na seção 15, das telas T2/T3/T12/T17/T18/T21: "Filtro", "Arquivar", "Desarquivar", "Apagar", "Remover áudio", "Compartilhar link", "Escolher documento", "Colar", "Novo", "Geração pausada"/"Geração com erro" (VoiceOver), "Progresso de escuta", "Espaço usado pelos áudios", "Itens com áudio", "Código no GitHub", "Código aberto", "Versão". Gasto por provedor: "US$ 0,10 no mês · US$ 0,15 no total" e "2.700 créditos no mês · 2.700 no total" (A9).
- "Exportar áudio" (menu de contexto e player) entra no 8.10 junto com o exportador.
- `-demoData` (só DEBUG): 5 itens de domínio público em estados diferentes (em andamento no mini player, gerando, concluído, novo do Compartilhar, só texto), escuta e gasto de exemplo — base das telas do README (8.11).
- Mais rótulos de tela sem copy na seção 15 (T12/T17): "Escuta", "Tempo ouvido", "Hoje", "Esta semana", "Dias com escuta", "Gasto estimado", "Aparência", "Sistema"/"Claro"/"Escuro", "Reprodução", "Velocidade padrão", "Privacidade", "Sobre o Lê pra Mim"; a linha da voz do iPhone no Gasto usa "Grátis" (CU1).
- Após o verificador (teste que reproduz no commit `cdfdb92`, correção em modo de correção): **Apagar/Remover áudio durante "Gerar de novo com outra voz" deixava a geração nova rodando e gastando** — agora `GenerationStore.unfinishedGenerations(of:)` acha a atual e a troca em andamento (R14), e as duas são canceladas antes. Selo "Novo" em cinza neutro (o laranja é só para geração/retomar/ativo); abrir a revisão já atualiza a lista (A11).
