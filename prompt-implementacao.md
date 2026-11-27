# Prompt de implementação — colar no Claude Code

```
Vamos construir o app iOS "Lê pra Mim". A especificação completa está em spec.md na raiz do repositório; o modelo de dados em modelo-le-pra-mim.dbml; o design aprovado em design/.

O repositório asiqueira1973/le-pra-mim é PÚBLICO desde o primeiro commit. Tudo que você escrever em código, commit, plano ou comentário é lido por qualquer pessoa. Nunca use chave de API real: o desenvolvimento inteiro funciona com a voz do iPhone e com URLProtocol falso para os provedores (seção 20.5).

Antes de codar:
1. Leia spec.md inteiro. Entre em plan mode, monte o plano e a lista de tarefas do épico atual e me mostre para aprovação. Depois de aprovado, salve e commite em plans/<numero>-<epico>.md (arquivos que mudam, ordem, riscos, testes que provam). Se a implementação divergir do plano, atualize o plano no mesmo commit.
2. Épico 0 (seção 8.0) vem antes de tudo: crie project.yml (XcodeGen), CLAUDE.md, scripts/verify.sh, os arquivos do Anexo B (.claude/settings.json, .claude/hooks/*, .claude/agents/verifier.md, REVIEW.md) e os do Anexo C (LICENSE, CONTRIBUTING.md, .gitignore, THIRD_PARTY_NOTICES.md, .github/workflows/close-prs.yml e segredos.yml, README provisório). Copie C.1, C.2 e C.3 literalmente. Torne os scripts executáveis (chmod +x) e teste cada hook provocando a violação uma vez; cole a saída. Rode gitleaks antes do primeiro push.

Ordem: épicos 8.0 a 8.11, na sequência. O 8.11 gera as telas com scripts/screenshots.sh e finaliza o README pelo modelo do Anexo C.4. Modelo de dados e repositórios (8.1) antes de qualquer tela.

Escopo: só o que está na seção 3 "Dentro". NÃO implemente nada da seção 28 (RSS, colar texto, navegador interno, coleções, fila, OCR, EPUB, widgets, timer). OpenAI (8.6) depende da pergunta P1 — pare e me pergunte antes de implementar.

Regras:
- Princípios da seção 0 resolvem qualquer dúvida de produto. Nenhuma solução pode criar servidor, analytics ou custo para o publicador.
- Entidades e propriedades SwiftData em português (camelCase, assunção A4); resto do código em inglês.
- Comente toda função, tipo e rotina em português: o que faz, o que recebe, o que devolve e qual regra do spec implementa (ex.: R5, seção 11).
- Siga literalmente as regras R1–R22 da seção 11 e a copy da seção 15. Não invente números nem textos.
- Chave de API só no Keychain e só no header da requisição ao host oficial (seção 20.2).
- Ao terminar cada épico: rode scripts/verify.sh e cole a saída; acione o subagente verifier; só avance com todos os critérios "cumprido". Revise o próprio diff contra REVIEW.md e o plano.
- Se um teste falhar, corrija o código, não o teste. Bug se corrige com teste que reproduz primeiro.
- Diante de qualquer item da seção 25 (Perguntas abertas), pergunte em vez de assumir.

No fim: gere DOCUMENTACAO-TECNICA.md em português com os itens da seção 19, escrito a partir do que foi realmente implementado, incluindo as divergências em relação ao spec.
```
