# Design das telas

Export do canvas do Claude Design feito a partir de [`prompt-design-le-pra-mim.md`](../prompt-design-le-pra-mim.md): as 22 telas (T1–T22) da seção 10 do spec, em modo claro e escuro, com os estados principais, e uma página de componentes.

| Arquivo | Tela |
|---|---|
| `Main.dc.html` | T1 Boas-vindas |
| `T2.dc.html` … `T22.dc.html` | Uma tela por arquivo, com os estados lado a lado |
| `T10-estados.dc.html` | Estados do player (gerando, pausado por erro, chave recusada, trecho recusado, cancelar) |
| `Componentes.dc.html` | Linha da biblioteca, mini player, linha de provedor, faixa de geração |
| `canvas.json` | Posição de cada tela no canvas |

Cada `.dc.html` é HTML com marcação própria do canvas; serve de referência visual para comparar com os screenshots do simulador (spec, seção 22.1). Onde o design e o spec divergem, o spec vence.

Notas do design:
- O player (T10) só tem versão escura: o spec pede fundo escuro com desfoque da capa.
- Em modo claro, o texto secundário é `#6C6C70` (o `#8E8E93` não passa no contraste AA sobre branco) e o vermelho de erro é `#D70015`.
- Textos marcados `[placeholder: …]` não têm copy definida na seção 15.
