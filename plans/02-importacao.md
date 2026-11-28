# Plano 02 — Épico 8.2: importação e extração de texto

Aprovado em 27/11/2026. Escopo combinado: só lógica + folha da Share Extension; as telas Adicionar (T3), Lendo a página (T4) e o selo "Novo" na lista entram com a Biblioteca no 8.9.

## Arquivos que mudam (em ordem)
1. `Import/URLCleaner.swift` — R1, leitura do link colado, domínio.
2. `Import/TextCleaner.swift` — R3 (URLs, notas, linhas só com símbolos, espaços, títulos com ponto, cabeçalho/rodapé repetido em ≥ 50% das páginas).
3. `Import/LanguageDetector.swift` — R22.
4. `Import/ImportModels.swift` — `ImportError` com a copy E1, E2, E4, E5, E6; `ImportedDocument` (E3 = `isShortText`).
5. `Import/PDFExtractor.swift`, `DocxExtractor.swift`, `PlainExtractor.swift`, `DocumentImporter.swift`.
6. `Import/ArticleExtractor.swift` — `WKWebView` fora da tela, `nonPersistent`, timeout 20 s, Readability.js 0.6.0 embarcado em `Resources/Readability/` com a licença.
7. `Shared/InboxEntry.swift` (compila no app e na extensão), `Import/InboxProcessor.swift`, `Import/NewBadgeStore.swift`.
8. `LePraMimShare/` — `ShareViewController` (SH1/SH2), `SharePreprocessing.js` (HTML da página no Safari), Info.plist.
9. `App/AppGroup.swift` passa a ter as pastas do App Group (só Foundation, entra na extensão).
9b. `App/AppServices.swift` + `LePraMimApp`: container, repositórios e `InboxProcessor` chamado quando o app fica ativo (R4) — acrescentado após o verificador.
10. Testes em `LePraMimTests/Import/` e fixtures em `LePraMimTests/Fixtures/` (escritas para o teste, Machado de Assis).

## Riscos
- O artigo real do Substack, o tempo no iPhone 13 e a memória da extensão dependem de rede ou aparelho: ficam em `docs/teste-manual.md`.
- `NSAttributedString` com HTML exige a thread principal: `PlainExtractor` e `DocumentImporter` são `@MainActor`.

## Testes que provam
R1, R3, R22; E4 (PDF só imagem), E5, E6; DOCX com títulos e lista na ordem; MD/TXT/RTF/HTML; PDF de 10 páginas < 3 s (indicador no simulador); artigo de fixture sem menu, rodapé e botões; E3; mapeamento de erros de rede para E1/E2; caixa de entrada em ordem de chegada, com selo e limpeza; HTML cortado em 5 MB.

## Divergências encontradas na implementação
- O selo "Novo" não está no schema (o spec não define campo): fica no `UserDefaults` do App Group (`NewBadgeStore`), que a seção 7 já reserva para preferências. Não muda o `SchemaV1`.
- Compartilhamento sem HTML e sem internet fica na caixa de entrada e é tentado de novo na próxima abertura (o spec não diz o que fazer); com outros erros, a entrada é descartada e o erro volta para a Biblioteca avisar.
- Cabeçalho/rodapé repetido (R3) considera só as duas primeiras e as duas últimas linhas de cada página, para não apagar frase repetida no meio do texto.
- Fixture .docx montada à mão (XML do Word zipado): o `textutil` do macOS não grava estilo de título.
- ZIPFoundation fixado em 0.9.21 (`exactVersion`) para a versão de `THIRD_PARTY_NOTICES.md` não ficar desatualizada.
- Após o verificador: trava de reentrada no `InboxProcessor`; a extensão mostra SH2 se o container do App Group não resolver; sobrescrito de unidade (m², 10³) não é tratado como nota; cada item de lista em Markdown é um parágrafo e bloco de código cercado sai; parágrafo partido pela quebra de página do PDF é juntado; erro bruto de leitura de documento vira E6.
