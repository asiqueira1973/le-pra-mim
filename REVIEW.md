# Instruções de revisão

## Passes
Faça três passes e marque cada achado com o passe:
- Bugs: erro de lógica, caso de borda quebrado (R5 fatiamento, R8 tentativas, R11 retomada, R20 sincronia), regressão.
- Segurança e privacidade: chave só no Keychain e só no header ao host oficial (seção 20.2); nada de chave em log, URL, UserDefaults, SwiftData ou mensagem de erro; nenhum SDK de terceiros fora de ZIPFoundation; temporários apagados.
- Conformidade: bate com spec.md (épicos da seção 8, regras da seção 11, copy da seção 15), com o plano em plans/ e com a seção 18 — SwiftData em português, funções comentadas com a regra que implementam.

## O que é Importante
Importante é o que quebra comportamento, gasta dinheiro da pessoa sem ela pedir, perde trabalho já pago, vaza a chave ou viola regra do spec. Estilo e nome são detalhe.

## Limite de detalhes
No máximo cinco detalhes por revisão; resuma o resto como contagem.

## Não reportar
Arquivos gerados (.xcodeproj) e o que o swiftlint já garante.
