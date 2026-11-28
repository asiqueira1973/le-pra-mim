import Foundation

/// Conteúdo de demonstração (assunção A13): trechos de Machado de Assis, em
/// domínio público, e um texto curto escrito para o app. Usado nas telas do
/// README (seção 22.2) e no atalho `-demoScreen` de desenvolvimento. Nenhum
/// texto protegido por direito autoral, nenhum dado pessoal.
enum DemoContent {
    /// Abertura de "Dom Casmurro" (1899), capítulo I, "Do título".
    static let domCasmurro = ImportedDocument(
        titulo: "Dom Casmurro — Do título",
        autor: "Machado de Assis",
        texto: """
        Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro, \
        que eu conheço de vista e de chapéu. Cumprimentou-me, sentou-se ao pé de mim, falou da Lua e dos ministros, \
        e acabou recitando-me versos. A viagem era curta, e os versos pode ser que não fossem inteiramente maus. \
        Sucedeu, porém, que, como eu estava cansado, fechei os olhos três ou quatro vezes; tanto bastou para que ele \
        interrompesse a leitura e metesse os versos no bolso.

        — Continue, disse eu acordando.

        — Já acabei, murmurou ele.

        — São muito bonitos.

        Vi-lhe fazer um gesto para tirá-los outra vez do bolso, mas não passou do gesto; estava amuado. No dia \
        seguinte entrou a dizer de mim nomes feios, e acabou alcunhando-me Dom Casmurro. Os vizinhos, que não gostam \
        dos meus hábitos reclusos e calados, deram curso à alcunha, que afinal pegou.
        """,
        origem: .link,
        urlOrigem: "https://exemplo.com.br/dom-casmurro/do-titulo",
        dominio: "exemplo.com.br",
        idioma: "pt"
    )

    /// Texto curto escrito para o app, explicando o Lê pra Mim.
    static let sobreOApp = ImportedDocument(
        titulo: "Como o Lê pra Mim funciona",
        texto: """
        O Lê pra Mim transforma artigos e documentos em áudio. Você compartilha uma página do Safari ou escolhe \
        um PDF, confere o texto, vê quanto vai custar e toca em Criar áudio.

        A voz do iPhone funciona de graça e sem configurar nada. Quem quiser vozes neurais conecta a própria chave \
        da OpenAI, do Gemini ou da ElevenLabs e paga direto ao provedor só o que usar.
        """,
        origem: .documento,
        nomeArquivo: "como-funciona.txt",
        tipoDocumento: .txt,
        idioma: "pt"
    )
}
