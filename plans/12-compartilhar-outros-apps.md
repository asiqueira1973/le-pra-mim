# Plano 12 — Épico 8.12: Compartilhar de outros apps

Aprovado em 28/11/2026 (o responsável de produto pediu as duas funcionalidades novas no v1).

## Arquivos que mudam
1. `LePraMim/Shared/SharedLinkExtractor.swift` (compila no app e na extensão) — R23: primeiro link `http(s)` de um texto, pelo `NSDataDetector`, sem pontuação final.
2. `LePraMimShare/ShareViewController.swift` — `SharedPage.read` aceita, nesta ordem: resultado do Safari (HTML), URL (como `URL`, `String` ou `Data`) e texto com link. Sem link: SH2.
3. `LePraMimShare/Info.plist` — ativação também para texto (`NSExtensionActivationSupportsText`).
4. `project.yml` — o extrator entra nas fontes da extensão.
5. Testes com textos de compartilhamento escritos para o teste nos formatos de Substack, Medium, X e LinkedIn.

## Riscos
- Com texto ativado, o Lê pra Mim aparece também ao compartilhar texto sem link (ex.: Notas); nesse caso mostra SH2, que já diz para colar o link.
- Páginas que exigem login (X, LinkedIn, Medium para membros) chegam sem o login da pessoa: viram item com o aviso de texto curto (E3). Teste manual com os apps.

## Ajustes após o verificador (testes que reproduzem commitados falhando antes, correção em modo de correção)
- Parêntese que faz parte do endereço (`…/Foo_(bar)`) não é mais cortado.
- Link entregue como `URL` passa pela mesma regra do texto (host obrigatório, pontuação final sai).
- A extensão lê só `public.url` e `public.plain-text` (não `public.text`, que inclui HTML/RTF).
- Spec: ordem de implementação inclui 8.12 e 8.13.
- Pendente: teste manual com os apps (Substack, Medium, X, LinkedIn, Notas), critério 4.
