package com.dablab.lepramim.importing

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Utilidades dos testes de importação (só texto de domínio público, seção 20.5). */
object ImportFixtures {
    /** Parágrafos de "Dom Casmurro" (Machado de Assis, domínio público). */
    val paragraphs = listOf(
        "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro," +
            " que eu conheço de vista e de chapéu.",
        "Cumprimentou-me, sentou-se ao pé de mim, falou da Lua e dos ministros, e acabou recitando-me versos.",
        "A viagem era curta, e os versos pode ser que não fossem inteiramente maus.",
    )

    /** Bytes de um arquivo de `src/test/resources/importing/`. */
    fun resource(name: String): ByteArray =
        requireNotNull(javaClass.classLoader!!.getResourceAsStream("importing/$name")) { "Fixture $name ausente" }
            .use { it.readBytes() }

    /** Monta um zip na memória com os arquivos dados (para .docx feitos à mão). */
    fun zip(files: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
