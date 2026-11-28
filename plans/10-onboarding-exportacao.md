# Plano 10 — Épico 8.10: boas-vindas, exportação e polimento

Aprovado em 28/11/2026 (autorização para seguir os épicos enquanto o responsável de produto está fora).

## Arquivos que mudam (em ordem)
1. `Export/AudioExporter.swift` — R15 e seção 14: só com geração `concluida` e provedor ≠ voz do iPhone; junta os trechos num único `.m4a` AAC 64 kbps mono no diretório temporário; nome `<título sanitizado>.m4a` (sem `/ \ : * ? " < > |`, até 80 caracteres); metadados título e artista (domínio ou nome do arquivo); o temporário é apagado ao fechar a folha de compartilhamento.
2. "Exportar áudio" no menu de contexto da Biblioteca (T2) e no menu (…) do player (T10), oculto quando a R15 não permite.
3. `Features/Onboarding/WelcomeView.swift` — T1 com a copy O1 e "Começar"; aparece só no primeiro uso. **Pedido do responsável de produto (plans/pedidos-do-produto.md):** animação de abertura "clean e suave" — barras de onda sonora monocromáticas que respiram devagar e o texto entrando em sequência, sem gradiente decorativo (seção 16); com "Reduzir movimento" ligado, tudo estático.
4. Acessibilidade: revisão de rótulos de VoiceOver do player; Dynamic Type até AX3 na Biblioteca e no Player (conferido no simulador com o tamanho AX3).
5. Testes: exportação (arquivo único, duração somada, nome sanitizado, metadados, R15), nome do arquivo, boas-vindas só uma vez.

## Divergências e decisões na implementação
- Exportação: os trechos são decodificados e regravados num único `.m4a` AAC 64 kbps mono (`AudioFileWriter`), e um `AVAssetExportSession` de passagem grava título e artista sem recodificar. Folha de compartilhamento do sistema; o temporário é apagado ao fechar (R15).
- "Exportar áudio" e "Gerar de novo com outra voz" entraram também no menu (…) do player (T10), como no brief; "Exportar áudio" no menu de contexto da Biblioteca (pendência do 8.9). Os dois ficam ocultos quando a R15 não permite.
- Boas-vindas: animação feita com `TimelineView` (barras na cor do texto, defasadas, sem gradiente) e entrada em sequência dos textos; "Reduzir movimento" mostra tudo parado. Nos modos de demonstração não aparece, salvo `-demoScreen welcome`.
- Dynamic Type: em tamanhos de acessibilidade a linha da Biblioteca tira a capa, solta as linhas do título e da fonte e põe o selo abaixo; conferido em AX3 no simulador. O título do mini player fica numa linha (o brief prevê "título rolando"; o título inteiro está na T10) e limita o crescimento a AX1.
- Rótulos novos sem copy na seção 15: "Exportar áudio" (seção 3/T10), "Gerar de novo com outra voz" (T10).
