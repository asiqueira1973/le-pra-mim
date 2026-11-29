"""Monta as peças da App Store do Lê pra Mim em 1206x2622 (iPhone 6,1"/6,3"
com Dynamic Island, o tamanho que o App Store Connect pede desde 2026).

Cada peça: título e apoio no terço de cima, iPhone com captura real (telas/)
embaixo, sangrando no rodapé. Renderiza HTML no Chrome sem interface.
Uso: python3 app-store/fonte/montar.py (a partir da raiz do repositório).
"""
import base64, pathlib, subprocess, sys

RAIZ = pathlib.Path(__file__).resolve().parents[2]
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

# (arquivo, captura, fundo escuro?, título, apoio)
PECAS = [
    ("01-ouca", "04-player", True, "Ouça o artigo que você não teve tempo de ler",
     "O texto acompanha a voz, frase por frase."),
    ("02-ouvir-hoje", "01-biblioteca", False, "Monte a lista do que ouvir hoje",
     "Tudo em sequência, no trânsito ou no ônibus, sem tocar no celular."),
    ("03-sua-voz", "05-provedores", True, "Traga sua própria voz de IA",
     "Voz do iPhone de graça, ou sua chave da OpenAI, do Gemini ou da ElevenLabs. Sem assinatura."),
    ("04-qualquer-texto", "02-adicionar", False, "Link, PDF, Word ou texto",
     "Cole o link, escolha no Arquivos ou compartilhe do Safari, do Substack e do Medium."),
    ("05-custo", "03-revisar", True, "O custo aparece antes de gerar",
     "Duração e preço estimados para cada voz. A do iPhone é grátis."),
    ("06-privacidade", "06-uso", False, "Seus textos ficam no seu iPhone",
     "Sem conta e sem servidor. Você vê quanto gastou em cada provedor."),
]

MODELO = """<!doctype html><html><head><meta charset="utf-8"><style>
html,body{{margin:0;width:{w}px;height:{h}px;overflow:hidden;background:{bg};
  font-family:-apple-system,"SF Pro Display",system-ui,sans-serif;-webkit-font-smoothing:antialiased}}
.txt{{position:absolute;top:{top}px;left:{pad}px;right:{pad}px;text-align:left}}
h1{{margin:0;color:{fg};font-size:{t}px;line-height:1.1;font-weight:700;letter-spacing:-0.02em;text-wrap:balance}}
p{{margin:{gap}px 0 0;color:{sub};font-size:{s}px;line-height:1.3;font-weight:400;text-wrap:pretty}}
.fone{{position:absolute;left:50%;transform:translateX(-50%);top:{ftop}px;width:{fw}px;
  border-radius:{r}px;background:#000;padding:{b}px;box-shadow:0 0 0 {ring}px {ringc}}}
.fone img{{display:block;width:100%;border-radius:{ri}px}}
.ilha{{position:absolute;left:50%;transform:translateX(-50%);top:{it}px;width:{iw}px;height:{ih}px;
  border-radius:{ih}px;background:#000}}
</style></head><body>
<div class="txt"><h1>{titulo}</h1><p>{apoio}</p></div>
<div class="fone"><img src="data:image/png;base64,{img}"><div class="ilha"></div></div>
</body></html>"""


def montar(w, h, pasta):
    """Gera as 6 peças no tamanho w x h dentro de app-store/<pasta>."""
    k = w / 1242  # medidas pensadas em 1242 de largura; escalam para o tamanho pedido
    saida = RAIZ / "app-store" / pasta
    saida.mkdir(parents=True, exist_ok=True)
    for nome, tela, escuro, titulo, apoio in PECAS:
        img = base64.b64encode((RAIZ / "telas" / f"{tela}.png").read_bytes()).decode()
        html = MODELO.format(
            w=w, h=h, bg="#000000" if escuro else "#F2F2F7", fg="#FFFFFF" if escuro else "#000000",
            sub="#A1A1A6" if escuro else "#6C6C70", top=int(200 * k), pad=int(92 * k), t=int(92 * k),
            s=int(46 * k), gap=int(28 * k), ftop=int(900 * k), fw=int(840 * k), r=int(112 * k), b=int(20 * k),
            ri=int(94 * k), ring=int(4 * k), ringc="#3A3A3C" if escuro else "#D1D1D6",
            it=int(42 * k), iw=int(240 * k), ih=int(70 * k),
            titulo=titulo, apoio=apoio, img=img)
        arquivo_html = saida / f"{nome}.html"
        arquivo_html.write_text(html, encoding="utf-8")
        png = saida / f"{nome}.png"
        subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
                        "--force-device-scale-factor=1", f"--window-size={w},{h}",
                        f"--screenshot={png}", arquivo_html.as_uri()],
                       check=True, capture_output=True)
        arquivo_html.unlink()
        print(png.relative_to(RAIZ))


if __name__ == "__main__":
    montar(1206, 2622, "telas-1206x2622")
