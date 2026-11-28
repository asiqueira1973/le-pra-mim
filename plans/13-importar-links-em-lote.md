# Plano 13 — Épico 8.13: importar links em lote

Aprovado em 28/11/2026 (pedido do responsável de produto, limite de 20 links por arquivo).

## Arquivos que mudam
1. `Import/LinkListParser.swift` — R24: reconhece lista de links (todas as linhas não vazias são um link `http(s)`; em `.csv`, vale a primeira coluna e uma linha de cabeçalho é aceita), tira repetidos depois da R1, pula os que já estão na biblioteca e corta em 20.
2. `Import/BatchImporter.swift` — um link por vez pelo `ArticleExtractor`; cada link vira item `link` só com texto e selo "Novo"; texto curto é salvo mesmo assim; falha conta e segue; Cancelar para depois do link em andamento.
3. `Features/Library/BatchImportView.swift` — T23 com a copy B1–B6.
4. `AddFlowView` — arquivo `.txt`/`.csv` que é lista de links abre a T23; texto comum continua como documento. `.csv` entra nos tipos aceitos do seletor.
5. Testes: reconhecimento da lista, cabeçalho de CSV, repetidos, já existentes, limite de 20, ordem, falhas contadas, cancelar, copy no singular e no plural.

## Decisões na implementação
- Tela T23 em folha própria dentro do fluxo Adicionar; os itens entram com selo "Novo" e sem áudio (princípio 5).
- `.csv` entrou nos tipos do seletor só para listas; CSV que não é lista mostra E6.
- Links já na biblioteca são comparados pelo `urlOrigem` limpo (R1), incluindo arquivados.
- Atalho de desenvolvimento `-demoScreen batch` (só DEBUG) para conferir a T23.
- Após o verificador (testes que reproduzem no commit `0e31d29` — falham na compilação, porque a correção muda a assinatura do parser —, correção em modo de correção): em `.txt` a linha inteira é o link (vírgula e ponto e vírgula do endereço ficam); em `.csv` a primeira coluna respeita aspas; cabeçalho só em `.csv`. Spec R24 e B6 detalhados (limite sobre os links novos; segunda frase do B6 só com falha).
