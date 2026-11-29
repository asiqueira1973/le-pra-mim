# CLAUDE.md — Lê pra Mim Android

Port nativo (Kotlin + Compose) do app iOS da raiz. **O iOS é a fonte de verdade de comportamento e não se mexe
nele daqui.** Spec: [`../spec.md`](../spec.md); comportamento construído: [`../DOCUMENTACAO-TECNICA.md`](../DOCUMENTACAO-TECNICA.md);
o que muda no Android: [`DOCUMENTACAO-TECNICA-ANDROID.md`](DOCUMENTACAO-TECNICA-ANDROID.md).

## Repositório público
Nunca chave real, dado pessoal ou documento pessoal — nem em teste. `keystore.properties`, `*.jks`, `release/` e a
ficha da Play (`play-store/play-console-le-pra-mim.md`) estão no `.gitignore`. A chave de upload fica em `~/keys/`.

## Convenções
- Banco Room em português `snake_case` (`@ColumnInfo`), igual ao `.dbml`; enums gravam o mesmo valor do iOS
  (a voz do aparelho grava `voz_iphone`). Código Kotlin em inglês; KDoc em português citando a regra (R1…R26).
- Copy só da seção 15 do spec, trocando "iPhone" → "aparelho"/"celular", "Keychain" → "armazenamento seguro do
  Android", "Safari" → "navegador".
- Telas não escrevem no banco: só `LibraryRepository` e `GenerationStore`.
- Banco versão 1 publicado é imutável: mudança vira versão 2 com `Migration` aditiva.

## Verificação
```bash
export JAVA_HOME=$HOME/Library/Java/JavaVirtualMachines/jbr-21.0.11/Contents/Home   # JDK 21, não 25
./gradlew :app:testDebugUnitTest                 # 159 testes JVM
./gradlew :app:connectedDebugAndroidTest         # 23 testes no emulador (AVD lepramim_test, Google APIs, com Google TTS)
```
Se um teste falhar, corrija o código, não o teste.

## Pegadinhas
- **Regex no Android é ICU**: a flag `(?U)` quebra em runtime (passa na JVM dos testes). Ver `TextCleaner.U`.
- Chave só no header, `instanceFollowRedirects = false`, 3xx = resposta inválida (o header não pode seguir para outro host).
- Gemini 3.8 devolve WAV com cabeçalho; os antigos, PCM puro — `PCMAudio` detecta os dois.
- Voz do aparelho: só vozes com `isNetworkConnectionRequired == false` e instaladas; a síntese desliga a rede.
- `connectedAndroidTest` desinstala o app de debug ao fim.
- Release usa R8: depois de mexer em PdfBox, serialização ou Media3, rode o fluxo link → PDF → gerar → tocar no
  APK de release, não só no debug.
