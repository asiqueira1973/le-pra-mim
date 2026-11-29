package com.dablab.lepramim.export

import org.junit.Assert.assertEquals
import org.junit.Test

/** Testes do nome do arquivo exportado (R15, seção 14). */
class AudioExporterTest {
    /** Nome sem `/ \ : * ? " < > |` e quebras, aparado, até 80 caracteres; vazio vira "Lê pra Mim.m4a". */
    @Test fun fileNameSanitization() {
        assertEquals("ab cd.m4a", AudioExporter.fileName("a/b\\: c*?\"<>|d"))
        assertEquals("Dom Casmurro.m4a", AudioExporter.fileName("  Dom Casmurro\n "))
        assertEquals("linha um linha dois.m4a", AudioExporter.fileName("linha um\n linha dois").replace("  ", " "))
        assertEquals("x".repeat(80) + ".m4a", AudioExporter.fileName("x".repeat(200)))
        assertEquals("Lê pra Mim.m4a", AudioExporter.fileName(" /// "))
        assertEquals("Lê pra Mim.m4a", AudioExporter.fileName(""))
    }
}
