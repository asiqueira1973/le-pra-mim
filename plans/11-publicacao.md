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

## Divergências e achados na implementação
- Telas: o teste 04 (player) abre sem `-demoData`, porque o player de demonstração cria o próprio item e a semeadura em paralelo trocava o item no player; o 03 espera a barra "Revisar". `screenshots.sh` fixa a barra de status em 9:41 e tamanho de letra padrão.
- `DOCUMENTACAO-TECNICA.md` escrita a partir do código por um agente separado; ao comparar código e spec ele achou quatro problemas, corrigidos aqui:
  - saldo da ElevenLabs na T5 e data/origem reais na T8: testes que reproduzem commitados antes da correção (`36be884`). Nesse commit o teste da T8 falhava por **não compilar** (uso errado de `await` dentro de `XCTUnwrap` no próprio teste, além da API que ainda não existia); a linha foi corrigida no teste antes de ligar o modo de correção, sem mudar o que ele verifica — registrado aqui por transparência;
  - aviso de falha do Compartilhar e timeout da voz do iPhone repetindo pela R8: os testes (`DocFindingsFollowUpTests`) entraram **depois** da correção, apontado pelo verificador. Para compensar, foram conferidos contra o código antigo revertendo só as linhas da correção: 3 asserções falham; com a correção, passam. Para o teste, o timeout da voz do iPhone passou a ser propriedade da instância (padrão 60 s) e o registro do resultado da caixa de entrada virou `AppServices.recordInboxResult`.
- "Como rodar" conferido numa cópia limpa do GitHub (`git clone` → `xcodegen generate` → build → `scripts/verify.sh`): passa sem passo escondido.
- Não feito (fora do alcance): PR de outra conta para provar o `close-prs.yml`; status e link da App Store.
