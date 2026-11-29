"""Monta as imagens da Google Play do Lê pra Mim (Android).

- 6 capturas de telefone em 1080x1920 (9:16): título e apoio em cima, aparelho com a captura
  real do emulador (play-store/capturas/) embaixo, sangrando no rodapé — o mesmo padrão das
  peças da App Store (app-store/fonte/montar.py).
- Feature graphic 1024x500 (obrigatória na Play).
Renderiza HTML no Chrome sem interface. Uso: python3 android/play-store/fonte/montar.py
"""
import base64, pathlib, subprocess

RAIZ = pathlib.Path(__file__).resolve().parents[1]  # android/play-store
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

# (arquivo, captura, fundo escuro?, título, apoio)
PECAS = [
    ("01-ouca", "04-player", True, "Ouça o artigo que você não teve tempo de ler",
     "O texto acompanha a voz, frase por frase."),
    ("02-ouvir-hoje", "01-biblioteca", False, "Monte a lista do que ouvir hoje",
     "Tudo em sequência, no trânsito ou no ônibus, sem tocar no celular."),
    ("03-sua-voz", "05-vozes", True, "Traga sua própria voz de IA",
     "Voz do aparelho de graça, ou sua chave da OpenAI, do Gemini ou da ElevenLabs. Sem assinatura."),
    ("04-qualquer-texto", "02-adicionar", False, "Link, PDF, Word ou texto",
     "Cole o link, escolha um arquivo ou compartilhe do navegador, do Substack e do Medium."),
    ("05-custo", "03-revisar", True, "O custo aparece antes de gerar",
     "Duração e preço estimados para cada voz. A do aparelho é grátis."),
    ("06-privacidade", "07-uso", False, "Seus textos ficam no seu celular",
     "Sem conta e sem servidor. Você vê quanto gastou em cada provedor."),
]

MODELO = """<!doctype html><html><head><meta charset="utf-8"><style>
html,body{{margin:0;width:{w}px;height:{h}px;overflow:hidden;background:{bg};
  font-family:"SF Pro Display",-apple-system,system-ui,sans-serif;-webkit-font-smoothing:antialiased}}
.txt{{position:absolute;top:110px;left:80px;right:80px}}
h1{{margin:0;color:{fg};font-size:76px;line-height:1.08;font-weight:700;letter-spacing:-0.02em;text-wrap:balance}}
p{{margin:22px 0 0;color:{sub};font-size:38px;line-height:1.3;font-weight:400;text-wrap:pretty}}
.fone{{position:absolute;left:50%;transform:translateX(-50%);top:640px;width:720px;
  border-radius:72px;background:#000;padding:16px;box-shadow:0 0 0 4px {ring}}}
.fone img{{display:block;width:100%;border-radius:58px}}
.cam{{position:absolute;left:50%;transform:translateX(-50%);top:40px;width:26px;height:26px;border-radius:50%;background:#000}}
</style></head><body>
<div class="txt"><h1>{titulo}</h1><p>{apoio}</p></div>
<div class="fone"><img src="data:image/png;base64,{img}"><div class="cam"></div></div>
</body></html>"""

GRAFICO = """<!doctype html><html><head><meta charset="utf-8"><style>
html,body{{margin:0;width:1024px;height:500px;overflow:hidden;background:#0B0D10;
  font-family:"SF Pro Display",-apple-system,system-ui,sans-serif;-webkit-font-smoothing:antialiased}}
img{{position:absolute;left:70px;top:90px;width:320px;height:320px;border-radius:72px}}
.t{{position:absolute;left:450px;top:150px;right:60px;color:#F3F4F6}}
h1{{margin:0;font-size:84px;font-weight:700;letter-spacing:-0.02em}}
p{{margin:18px 0 0;font-size:34px;line-height:1.3;color:#A1A1A6}}
</style></head><body><img src="data:image/png;base64,{icone}">
<div class="t"><h1>Lê pra Mim</h1><p>Artigos e documentos em áudio, com a voz que você escolher.</p></div></body></html>"""


def render(html_path, png_path, w, h):
    """Renderiza o HTML num PNG do tamanho exato (Chrome sem interface)."""
    subprocess.run([CHROME, "--headless", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1",
                    f"--window-size={w},{h}", f"--screenshot={png_path}", html_path.as_uri()],
                   check=True, capture_output=True)
    html_path.unlink()


def main():
    saida = RAIZ / "screenshots"
    saida.mkdir(exist_ok=True)
    for nome, tela, escuro, titulo, apoio in PECAS:
        img = base64.b64encode((RAIZ / "capturas" / f"{tela}.png").read_bytes()).decode()
        html = MODELO.format(w=1080, h=1920, bg="#000000" if escuro else "#F2F2F7",
                             fg="#FFFFFF" if escuro else "#000000", sub="#A1A1A6" if escuro else "#6C6C70",
                             ring="#3A3A3C" if escuro else "#D1D1D6", titulo=titulo, apoio=apoio, img=img)
        arquivo = saida / f"{nome}.html"
        arquivo.write_text(html, encoding="utf-8")
        render(arquivo, saida / f"{nome}.png", 1080, 1920)
    icone = base64.b64encode((RAIZ / "play_store_icon_512.png").read_bytes()).decode()
    arquivo = RAIZ / "feature.html"
    arquivo.write_text(GRAFICO.format(icone=icone), encoding="utf-8")
    render(arquivo, RAIZ / "feature_graphic_1024x500.png", 1024, 500)


if __name__ == "__main__":
    main()
