# Prompt para o Claude Design — Lê pra Mim

Cole o texto abaixo no Claude Design.

---

Desenhe todas as telas do app iOS **Lê pra Mim**, para iPhone em retrato (iOS 26), em modo claro e modo escuro.

**O que é o app:** transforma artigos da web e documentos (PDF, Word, texto) em áudio para ouvir como podcast. A pessoa escolhe a voz: a voz do iPhone (grátis) ou OpenAI, Google Gemini e ElevenLabs com a própria chave de API. Não tem conta, login nem servidor. Uso individual: não há perfis de acesso, então nenhuma tela muda por permissão — só por estado (com ou sem chave, com ou sem áudio).

**Referência visual:** o app Oyelo e os apps de sistema do iOS 26 (Podcasts, Música). Visual monocromático, fundo do sistema, texto primário preto/branco, um único acento laranja (`#F0913C` no claro, `#FF9F45` no escuro) usado só para progresso de geração, botão de retomar e estado ativo. Vermelho do sistema só para erro.

**Descreva com componentes nativos do iOS, não com vocabulário de web:**
- `List` estilo inset grouped com `Section` e cabeçalho em Ajustes e telas de provedor;
- `NavigationStack` com título grande na Biblioteca e título inline nas telas internas;
- folhas (sheet) com detents para Adicionar, Revisar e salvar e Escolher voz;
- SF Symbols em todos os ícones;
- botão de ação principal em pílula preenchida (`.borderedProminent`);
- tipografia só com estilos semânticos (Large Title, Title 2, Headline, Body, Callout, Footnote, Caption);
- barra do mini player flutuando acima da área segura inferior, no estilo Liquid Glass.

**Reprovações automáticas:** cards com sombra pesada estilo web, gradientes decorativos, ícones que não sejam SF Symbols, texto em MAIÚSCULAS decorativas, mais de uma cor de acento, menu lateral.

**Copy:** use exatamente os textos abaixo. Onde não houver texto definido, use placeholder marcado como `[placeholder: …]`.

## Fluxo principal

Boas-vindas → Biblioteca vazia → (+) Adicionar → colar link → Lendo a página → Revisar e salvar → Criar áudio → Player tocando enquanto gera → mini player na Biblioteca.
Alternativa: Safari → Compartilhar → Lê pra Mim → "Salvo no Lê pra Mim" → item aparece no topo da Biblioteca com selo "Novo".
Configurar provedor: Ajustes → Voz → Google Gemini → Configurar chave → Conectar → escolher Modelo e Voz → Gerar amostra.

## Telas

### T1 — Boas-vindas
Mostra: **Lê pra Mim** / "Transforme artigos e documentos em áudio." / "Use a voz do iPhone de graça ou conecte sua chave da OpenAI, do Gemini ou da ElevenLabs." / "Seus textos ficam no seu iPhone." Ação: botão [Começar].

### T2 — Biblioteca
Mostra: título grande "Biblioteca", campo de busca, filtros em controle segmentado (Todos · Não ouvidos · Em andamento · Concluídos), lista de itens. Cada linha: capa pequena (ou ícone do tipo de documento), título em 2 linhas, domínio ou nome do arquivo, duração, barra fina de progresso de escuta, e um indicador de geração quando estiver gerando ("Gerando 4 de 12") ou pausada (ícone de pausa laranja). Selo "Novo" em item vindo do Compartilhar. Botão + na barra, botão de Ajustes. Mini player no rodapé.
Ações: tocar no item abre o Player (ou Revisar e salvar, se o item ainda não tem áudio); deslizar para a esquerda = Arquivar; menu de contexto = Arquivar, Apagar, Gerar de novo com outra voz, Remover áudio, Compartilhar link, Exportar áudio.
Estados:
- vazio: "**Nada para ouvir ainda**" / "Toque em + para colar um link ou escolher um documento. Você também pode compartilhar uma página do Safari com o Lê pra Mim."
- carregando: lista com linhas em esqueleto.
- confirmação de apagar: alerta "Apagar "<título>"? O texto e o áudio serão removidos deste iPhone."

### T3 — Adicionar (folha)
Mostra: barra com [Cancelar], título "Adicionar", [Continuar] (desabilitado até haver link). Campo grande "Cole um link". Abaixo, à esquerda, botão de documento (abre o Arquivos); à direita, botão circular escuro de colar.
Estado de erro: "Sem conexão. Verifique a internet e tente de novo." / "Não foi possível abrir esta página." / "Este tipo de arquivo ainda não é aceito."

### T4 — Lendo a página
Mostra: indicador de progresso, "Lendo a página…", domínio. Ação: Cancelar.
Estado de alerta: "Encontramos pouco texto nesta página. Ela pode exigir login ou assinatura." [Salvar mesmo assim] [Cancelar].
Erros de documento: "Este PDF não tem texto selecionável (parece ser uma imagem escaneada)." / "Este texto passa de 200 mil caracteres. Divida o documento e importe as partes."

### T5 — Revisar e salvar (folha)
Mostra: barra com [Cancelar], título "Revisar", [Salvar]. Bloco com título do artigo e "3 min · alexandresiqueira.substack.com". Grupo: Voz ("Kore · Google Gemini") e Custo estimado ("~US$ 0,03–0,05" ou "Grátis" ou "≈ 2.700 créditos · saldo 41.200"). Grupo: Editar texto, Detalhes da importação. Botão de rodapé em pílula: "Criar áudio".
Estados: voz do iPhone mostra "Grátis"; texto longo com provedor pago mostra alerta "Este texto é longo e deve custar cerca de <faixa>. Quer criar o áudio mesmo assim?" [Criar áudio] [Cancelar].

### T6 — Escolher voz (folha)
Mostra: provedores disponíveis em seções (Voz do iPhone sempre; OpenAI, Gemini e ElevenLabs só se a chave estiver conectada; os sem chave aparecem desabilitados com "Configurar chave"). Cada voz com botão de ouvir amostra e marca de selecionada.

### T7 — Editar texto
Mostra: editor de texto em tela cheia, contagem de caracteres e duração estimada no rodapé. Ações: Cancelar, Salvar.

### T8 — Detalhes da importação
Mostra (lista): Método (Link / Compartilhamento / Documento), Endereço ou Arquivo, Caracteres, Idioma, Importado em. Ação: abrir o endereço no Safari.

### T9 — Custo estimado (detalhe)
Mostra: como a estimativa é calculada (duração estimada × preço por minuto do modelo), preço de referência do modelo e a nota "Estimativa com preços de referência de <mês/ano>. A cobrança real é feita pelo provedor na sua conta."

### T10 — Player (tela cheia)
Mostra: fundo escuro com desfoque da capa; alça no topo; título e fonte; transcrição sincronizada ocupando o centro — frase atual em Title 2 semibold branca, demais frases esmaecidas; barra de progresso com tempo decorrido e restante; controles (voltar 15 s, tocar/pausar grande, avançar 15 s); volume; linha inferior com botão de velocidade (1×), AirPlay e menu (…).
Estados:
- preparando: "Preparando o áudio…" com indicador;
- gerando: faixa laranja discreta "Gerando áudio — 4 de 12", com Pausar geração;
- esperando o próximo trecho: "Gerando o próximo trecho…";
- pausada por erro: "A <provedor> não respondeu depois de 3 tentativas. A geração foi pausada e nada do que já ficou pronto foi perdido." [Tentar de novo];
- chave recusada: "A chave da <provedor> foi recusada. Confira a chave em Ajustes > Voz > <provedor>.";
- trecho recusado: "A <provedor> recusou um trecho deste texto." [Ver trecho] [Pular trecho] — trecho pulado aparece em cinza na transcrição;
- cancelar geração: alerta "Cancelar a geração? O que já foi gerado será descartado. O valor já cobrado pelo provedor não volta."
Menu (…): Velocidade, Gerar de novo com outra voz, Exportar áudio (oculto para voz do iPhone), Compartilhar link, Detalhes.

### T11 — Mini player
Capa, título rolando, barra fina de progresso, tocar/pausar. Tocar abre T10.

### T12 — Ajustes (folha)
[Fechar]. Seções:
- Voz: Provedor padrão (menu), Voz do iPhone, OpenAI, Google Gemini, ElevenLabs — cada provedor com status à direita ("Conectado" / "Sem chave");
- Biblioteca: Uso, Armazenamento, Arquivados;
- Aparência: Aparência (Sistema / Claro / Escuro);
- Reprodução: Velocidade padrão;
- Sobre: Privacidade, Sobre o Lê pra Mim.

### T13 — Provedor (um modelo para OpenAI, Google Gemini e ElevenLabs)
Seção 1: Configurar chave (mostra "••••a1B2" quando conectada), Obter uma chave (link externo), Remover chave (vermelho, só quando conectada).
Rodapé: "Sua chave fica no Keychain e é enviada só para a <provedor>. O uso da API é cobrado pelo provedor."
Seção Voz e modelo: Modelo (menu), Voz (menu), Gerar amostra, Avançado.
ElevenLabs: linha extra "Créditos: 41.200 de 100.000".
Estados: sem chave (Modelo e Voz desabilitados); sem rede ("Lista salva em <data>"); alerta remover: "Remover a chave da <provedor>? Os áudios já criados continuam no app."

### T14 — Configurar chave
Campo seguro "Chave de API" com botão circular de colar; botão [Conectar] (desabilitado vazio; indicador enquanto valida). Erro: "A chave da <provedor> foi recusada. Confira a chave em Ajustes > Voz > <provedor>."

### T15 — Avançado
OpenAI e Gemini: campo "Instruções de estilo" ([placeholder: exemplo de instrução de estilo]). ElevenLabs: sliders Estabilidade e Similaridade. Botão "Restaurar padrão".

### T16 — Voz do iPhone
Lista de vozes instaladas em português agrupadas por qualidade (Premium, Aprimorada, Padrão), com amostra. Dica: "Para vozes mais naturais, baixe uma voz aprimorada em Ajustes > Acessibilidade > Conteúdo Falado > Vozes > Português (Brasil)."

### T17 — Uso
Seção Escuta: Tempo ouvido, Hoje, Esta semana, Dias com escuta. Seção Gasto estimado: uma linha por provedor com valor do mês e total (ElevenLabs em créditos; voz do iPhone "Grátis"). Rodapé com a nota de estimativa.

### T18 — Armazenamento
Espaço usado pelos áudios, número de itens com áudio. Botão vermelho "Remover todos os áudios" com alerta "Remover todos os áudios? Os textos continuam na biblioteca e você pode gerar o áudio de novo."

### T19 — Arquivados
Lista igual à da Biblioteca; deslizar = Desarquivar; menu = Apagar. Vazio: "Nenhum item arquivado."

### T20 — Privacidade
Texto: "O Lê pra Mim não tem servidor e não coleta dados. Seus textos e áudios ficam neste iPhone. Quando você cria um áudio com OpenAI, Gemini ou ElevenLabs, o texto é enviado direto do seu iPhone para esse provedor, usando a sua chave, e segue a política de privacidade dele. A voz do iPhone funciona sem enviar nada. Suas chaves ficam no Keychain do iPhone e não entram em backups."

### T21 — Sobre
Versão, link do repositório no GitHub, créditos de código aberto (Readability.js, ZIPFoundation).

### T22 — Share Extension
Folha pequena com ícone do app e "Salvo no Lê pra Mim" + [OK]. Erro: "Não foi possível salvar. Abra o Lê pra Mim e cole o link."

**Entregue:** as 22 telas com seus estados, em claro e escuro, e uma página com os componentes reutilizados (linha da biblioteca, mini player, linha de provedor, faixa de geração).
