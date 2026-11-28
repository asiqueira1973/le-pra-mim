# Plano 11 — Épico 8.11: publicação do repositório (README final e telas)

Aprovado em 28/11/2026 (autorização para seguir os épicos enquanto o responsável de produto está fora).

## Arquivos que mudam (em ordem)
1. `LePraMimUITests/ScreenshotTests.swift` — gera as 6 telas da tabela 22.2 com `-demoData` (e `-demoScreen` onde a tela não é alcançável sem rede), iPhone 17, modo claro, conteúdo A13: 01 Biblioteca (5 itens, um em andamento, um gerando, mini player), 02 Adicionar (link colado), 03 Revisar (voz do iPhone, "Grátis"), 04 Player (frase destacada no meio), 05 Ajustes com os provedores, 06 Uso.
2. `scripts/screenshots.sh` — roda os testes, extrai os anexos do `.xcresult` pelo nome e grava em `telas/`.
3. `README.md` — modelo do Anexo C.4 (status "Em desenvolvimento", sem link da loja).
4. `DOCUMENTACAO-TECNICA.md` — seção 19, escrita a partir do código: modelo explicado, relacionamentos, rotinas da camada de dados, mapa tela → entidades, lógica por tela, divergências do spec, tabela de provedores e como atualizar a `TabelaPrecos`.
5. Conferência: links relativos do README existem; "Como rodar" numa cópia limpa (`git clone` → `xcodegen generate` → build → test); gitleaks no histórico.

## Fora do alcance do agente
- PR aberto por outra conta para provar o `close-prs.yml` (precisa de uma segunda conta do GitHub).
- Status "Publicado na App Store" e link da loja: só depois da aprovação.
