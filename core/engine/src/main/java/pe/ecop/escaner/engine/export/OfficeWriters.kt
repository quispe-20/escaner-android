package pe.ecop.escaner.engine.export

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import pe.ecop.escaner.engine.ocr.OcrLine
import pe.ecop.escaner.engine.ocr.OcrResult

private fun esc(s: String): String = buildString(s.length) {
    for (c in s) {
        when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            // Caracteres de control no permitidos en XML 1.0
            c.code < 0x20 && c != '\t' && c != '\n' && c != '\r' -> Unit
            else -> append(c)
        }
    }
}

private fun ZipOutputStream.text(name: String, content: String) {
    putNextEntry(ZipEntry(name))
    write(content.toByteArray(Charsets.UTF_8))
    closeEntry()
}

/**
 * Documento Word (.docx) mínimo escrito a mano (OOXML), sin librerías pesadas.
 * Conserva el orden de líneas y párrafos del OCR, con un salto de página entre páginas.
 * No reproduce el diseño exacto del original.
 */
object DocxWriter {
    fun write(pages: List<OcrResult?>, title: String, out: File) {
        val body = StringBuilder()
        body.append(par(title, bold = true, size = 32))
        pages.forEachIndexed { i, ocr ->
            if (i > 0) body.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
            if (ocr == null || ocr.text.isBlank()) {
                body.append(par("[Página ${i + 1} sin texto reconocido]", italic = true))
            } else {
                paragraphs(ocr).forEach { body.append(par(it)) }
            }
        }
        val document = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="709" w:footer="709" w:gutter="0"/></w:sectPr></w:body></w:document>"""
        ZipOutputStream(FileOutputStream(out)).use { z ->
            z.text("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
            z.text("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
            z.text("word/document.xml", document)
        }
    }

    private fun par(text: String, bold: Boolean = false, italic: Boolean = false, size: Int = 0): String {
        val rpr = buildString {
            if (bold) append("<w:b/>")
            if (italic) append("<w:i/>")
            if (size > 0) append("<w:sz w:val=\"$size\"/>")
        }
        val r = if (rpr.isEmpty()) "" else "<w:rPr>$rpr</w:rPr>"
        return """<w:p><w:r>$r<w:t xml:space="preserve">${esc(text)}</w:t></w:r></w:p>"""
    }

    /** Agrupa líneas en párrafos: un salto vertical mayor que 1,2 líneas inicia párrafo nuevo. */
    internal fun paragraphs(ocr: OcrResult): List<String> {
        if (ocr.lines.isEmpty()) return ocr.text.split(Regex("\\n\\s*\\n")).map { it.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var current = StringBuilder()
        var prev: OcrLine? = null
        for (l in ocr.lines) {
            val p = prev
            if (p != null) {
                val gap = l.box.top - p.box.bottom
                if (gap > p.box.height * 1.2) {
                    out += current.toString().trim(); current = StringBuilder()
                } else current.append(' ')
            }
            current.append(l.text)
            prev = l
        }
        if (current.isNotBlank()) out += current.toString().trim()
        return out.filter { it.isNotEmpty() }
    }
}

/**
 * Hoja de cálculo (.xlsx) mínima: una hoja por página. Cada línea OCR es una fila y se
 * separa en columnas donde hay espacios grandes entre palabras (tablas simples).
 */
object XlsxWriter {
    fun write(pages: List<OcrResult?>, out: File) {
        val n = pages.size.coerceAtLeast(1)
        ZipOutputStream(FileOutputStream(out)).use { z ->
            val overrides = (1..n).joinToString("") {
                """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            }
            z.text("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>$overrides</Types>""")
            z.text("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            val sheets = (1..n).joinToString("") { """<sheet name="Página $it" sheetId="$it" r:id="rId$it"/>""" }
            z.text("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>$sheets</sheets></workbook>""")
            val rels = (1..n).joinToString("") {
                """<Relationship Id="rId$it" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$it.xml"/>"""
            }
            z.text("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$rels</Relationships>""")
            for (i in 1..n) {
                val rows = pages.getOrNull(i - 1)?.let { tableRows(it) } ?: emptyList()
                val xmlRows = rows.mapIndexed { r, cells ->
                    val cs = cells.mapIndexed { c, v -> cell(r + 1, c, v) }.joinToString("")
                    """<row r="${r + 1}">$cs</row>"""
                }.joinToString("")
                z.text("xl/worksheets/sheet$i.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$xmlRows</sheetData></worksheet>""")
            }
        }
    }

    private fun colName(i: Int): String {
        var n = i + 1; val sb = StringBuilder()
        while (n > 0) { val m = (n - 1) % 26; sb.insert(0, ('A' + m)); n = (n - 1) / 26 }
        return sb.toString()
    }

    private val thousandsComma = Regex("^-?\\d{1,3}(,\\d{3})+$")
    private val thousandsDot = Regex("^-?\\d{1,3}(\\.\\d{3}){2,}$")
    private val numberRe = Regex("^-?\\d{1,3}([.,]\\d{3})*([.,]\\d+)?$|^-?\\d+([.,]\\d+)?$")

    private fun cell(row: Int, col: Int, value: String): String {
        val ref = colName(col) + row
        val v = value.trim()
        val num = parseNumber(v)
        return if (num != null) """<c r="$ref"><v>$num</v></c>"""
        else """<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${esc(v)}</t></is></c>"""
    }

    /** Números con formato peruano/latino (1.234,56) o anglosajón (1,234.56). */
    internal fun parseNumber(v: String): String? {
        if (!numberRe.matches(v)) return null
        val lastDot = v.lastIndexOf('.'); val lastComma = v.lastIndexOf(',')
        val normalized = when {
            lastDot >= 0 && lastComma >= 0 ->
                if (lastComma > lastDot) v.replace(".", "").replace(',', '.') else v.replace(",", "")
            lastComma >= 0 -> if (thousandsComma.matches(v)) v.replace(",", "") else v.replace(',', '.')
            lastDot >= 0 && thousandsDot.matches(v) -> v.replace(".", "")
            else -> v
        }
        return normalized.toDoubleOrNull()?.let { normalized }
    }

    /** Separa cada línea en celdas donde el espacio entre palabras supera la altura de la línea. */
    internal fun tableRows(ocr: OcrResult): List<List<String>> =
        ocr.lines.map { line ->
            if (line.words.isEmpty()) listOf(line.text)
            else {
                val cells = ArrayList<String>()
                var cur = StringBuilder(line.words.first().text)
                for (k in 1 until line.words.size) {
                    val gap = line.words[k].box.left - line.words[k - 1].box.right
                    if (gap > line.box.height * 1.0) { cells += cur.toString(); cur = StringBuilder() } else cur.append(' ')
                    cur.append(line.words[k].text)
                }
                cells += cur.toString()
                cells
            }
        }
}

object ZipUtil {
    fun zip(files: List<File>, out: File) {
        ZipOutputStream(FileOutputStream(out)).use { z ->
            val used = HashSet<String>()
            files.forEach { f ->
                var name = f.name
                var k = 2
                while (!used.add(name)) name = "${f.nameWithoutExtension}_${k++}.${f.extension}"
                z.putNextEntry(ZipEntry(name))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
    }
}
