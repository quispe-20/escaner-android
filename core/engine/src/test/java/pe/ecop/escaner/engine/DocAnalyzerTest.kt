package pe.ecop.escaner.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.ecop.escaner.engine.export.DocAnalyzer

class DocAnalyzerTest {

    private val factura = """
        ECOP S.A.C.
        RUC 20601234565
        FACTURA ELECTRÓNICA
        F001 - 000123
        Fecha de emisión: 20/12/2026
        Cliente: Juan Pérez  DNI: 45678912
        Cemento Portland x 10   S/ 280.00
        OP. GRAVADA S/ 237.29
        IGV S/ 42.71
        IMPORTE TOTAL S/ 1,280.00
        contacto@ecop.pe  987 654 321
    """.trimIndent()

    @Test
    fun ruc_checkDigit() {
        assertTrue(DocAnalyzer.validRuc("20601234565"))
        assertTrue(DocAnalyzer.validRuc("10471234562"))
        assertFalse(DocAnalyzer.validRuc("20601234560"))
        assertFalse(DocAnalyzer.validRuc("2060123456"))
    }

    @Test
    fun extract_invoiceFields() {
        val f = DocAnalyzer.extract(factura)
        assertEquals("Factura", f.type)
        assertEquals(listOf("20601234565"), f.ruc)
        assertEquals(listOf("45678912"), f.dni)
        assertEquals("2026-12-20", f.dates.first())
        assertEquals("F001-000123", f.series)
        assertEquals("1,280.00", f.total)
        assertEquals(listOf("contacto@ecop.pe"), f.emails)
        assertEquals(listOf("987654321"), f.phones)
        assertEquals("Factura F001-000123 2026-12-20", DocAnalyzer.suggestTitle(f))
    }

    @Test
    fun classify_contractAndUnknown() {
        assertEquals("Contrato", DocAnalyzer.classify("CONTRATO DE ARRENDAMIENTO. Conste por el presente las partes acuerdan la cláusula primera"))
        assertEquals("Documento", DocAnalyzer.classify("texto sin palabras clave"))
    }

    @Test
    fun vcard_hasPhoneAndEmail() {
        val v = DocAnalyzer.vCard("Juan Pérez Rojas\nGerente de Obras\nECOP S.A.C.\n987 654 321\njuan@ecop.pe")
        assertTrue(v.contains("FN:Juan Pérez Rojas"))
        assertTrue(v.contains("TEL;TYPE=CELL:987654321"))
        assertTrue(v.contains("EMAIL:juan@ecop.pe"))
        assertTrue(v.contains("ORG:ECOP S.A.C."))
    }
}
