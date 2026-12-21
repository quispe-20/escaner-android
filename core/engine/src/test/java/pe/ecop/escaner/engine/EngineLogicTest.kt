package pe.ecop.escaner.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.ecop.escaner.engine.export.DocxWriter
import pe.ecop.escaner.engine.export.XlsxWriter
import pe.ecop.escaner.engine.imaging.Pt
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.engine.ocr.OcrBox
import pe.ecop.escaner.engine.ocr.OcrLine
import pe.ecop.escaner.engine.ocr.OcrResult
import pe.ecop.escaner.engine.ocr.OcrWord

class EngineLogicTest {

    @Test
    fun quad_ordersCornersRegardlessOfInput() {
        val q = Quad.order(listOf(Pt(90f, 110f), Pt(10f, 5f), Pt(100f, 0f), Pt(0f, 100f)))
        assertEquals(Pt(10f, 5f), q.tl)
        assertEquals(Pt(100f, 0f), q.tr)
        assertEquals(Pt(90f, 110f), q.br)
        assertEquals(Pt(0f, 100f), q.bl)
        assertTrue(q.isConvex())
    }

    @Test
    fun quad_outputSizeUsesLongestOppositeSides() {
        val q = Quad(Pt(0f, 0f), Pt(200f, 0f), Pt(180f, 300f), Pt(20f, 300f))
        assertEquals(200 to 300, q.outputSize().let { it.first to it.second })
    }

    @Test
    fun quad_serializeRoundTrip() {
        val q = Quad(Pt(1f, 2f), Pt(3f, 4f), Pt(5f, 6f), Pt(7f, 8f))
        assertEquals(q, Quad.parse(q.serialize()))
        assertNull(Quad.parse("1,2,3"))
    }

    @Test
    fun quad_detectsConcave() {
        val q = Quad(Pt(0f, 0f), Pt(100f, 0f), Pt(20f, 20f), Pt(0f, 100f))
        assertFalse(q.isConvex())
    }

    @Test
    fun xlsx_parsesPeruvianAndPlainNumbers() {
        assertEquals("1234.56", XlsxWriter.parseNumber("1,234.56"))
        assertEquals("1234", XlsxWriter.parseNumber("1,234"))
        assertEquals("1234.56", XlsxWriter.parseNumber("1.234,56"))
        assertEquals("12.5", XlsxWriter.parseNumber("12,5"))
        assertEquals("42", XlsxWriter.parseNumber("42"))
        assertNull(XlsxWriter.parseNumber("S/ 42"))
        assertNull(XlsxWriter.parseNumber("20123456789-A"))
    }

    private fun word(t: String, l: Int, r: Int) = OcrWord(t, OcrBox(l, 0, r, 20), 0.9f)

    @Test
    fun xlsx_splitsCellsOnLargeGaps() {
        val line = OcrLine("Cemento 10 bolsas  S/ 280", OcrBox(0, 0, 600, 20), listOf(
            word("Cemento", 0, 80), word("Portland", 90, 170),
            word("10", 300, 320),
            word("280.00", 500, 560),
        ))
        val ocr = OcrResult("", listOf(line), 600, 100, 0.9f, "spa")
        assertEquals(listOf(listOf("Cemento Portland", "10", "280.00")), XlsxWriter.tableRows(ocr))
    }

    @Test
    fun docx_groupsLinesIntoParagraphs() {
        val l1 = OcrLine("Primera línea", OcrBox(0, 0, 100, 20), emptyList())
        val l2 = OcrLine("sigue aquí", OcrBox(0, 24, 100, 44), emptyList())
        val l3 = OcrLine("Otro párrafo", OcrBox(0, 100, 100, 120), emptyList())
        val ocr = OcrResult("", listOf(l1, l2, l3), 100, 200, 1f, "spa")
        assertEquals(listOf("Primera línea sigue aquí", "Otro párrafo"), DocxWriter.paragraphs(ocr))
    }
}
