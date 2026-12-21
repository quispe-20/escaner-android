package pe.ecop.escaner.engine.export

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import pe.ecop.escaner.engine.pdf.PdfBuilder
import pe.ecop.escaner.engine.pdf.PdfText
import pe.ecop.escaner.engine.util.BitmapIo

/** Texto plano o Markdown sencillo a PDF A4 (títulos con #, viñetas con - o *). */
object TextToPdf {
    fun write(context: Context, text: String, out: File, title: String? = null) {
        PdfBuilder.init(context)
        val regular = PDType1Font.HELVETICA
        val bold = PDType1Font.HELVETICA_BOLD
        val margin = 56f
        PDDocument().use { doc ->
            title?.let { doc.documentInformation.title = it }
            var page = PDPage(PDRectangle.A4); doc.addPage(page)
            var cs = PDPageContentStream(doc, page)
            var y = PDRectangle.A4.height - margin
            val maxW = PDRectangle.A4.width - 2 * margin

            fun newPage() {
                cs.close()
                page = PDPage(PDRectangle.A4); doc.addPage(page)
                cs = PDPageContentStream(doc, page)
                y = PDRectangle.A4.height - margin
            }

            fun line(t: String, size: Float, b: Boolean, indent: Float = 0f) {
                val font = if (b) bold else regular
                val words = PdfText.encodable(font, t).split(' ')
                var cur = StringBuilder()
                fun flush() {
                    if (y < margin + size) newPage()
                    cs.beginText(); cs.setFont(font, size); cs.newLineAtOffset(margin + indent, y); cs.showText(cur.toString()); cs.endText()
                    y -= size * 1.4f; cur = StringBuilder()
                }
                for (w in words) {
                    val candidate = if (cur.isEmpty()) w else "$cur $w"
                    if (font.getStringWidth(candidate) / 1000f * size > maxW - indent && cur.isNotEmpty()) { flush(); cur.append(w) } else { cur.clear(); cur.append(candidate) }
                }
                flush()
            }

            for (raw in text.lines()) {
                val l = raw.trimEnd()
                when {
                    l.isBlank() -> y -= 8f
                    l.startsWith("### ") -> line(l.removePrefix("### "), 12f, true)
                    l.startsWith("## ") -> line(l.removePrefix("## "), 14f, true)
                    l.startsWith("# ") -> line(l.removePrefix("# "), 18f, true)
                    l.startsWith("- ") || l.startsWith("* ") -> line("• " + l.drop(2), 11f, false, 12f)
                    else -> line(l.replace("**", ""), 11f, false)
                }
            }
            cs.close()
            doc.save(out)
        }
    }
}

/** Presentación PowerPoint (.pptx) mínima: una imagen por diapositiva, sin librerías externas. */
object PptxWriter {
    private const val EMU_PER_PX = 9525L

    fun write(images: List<File>, out: File) {
        require(images.isNotEmpty())
        // Diapositiva 16:9 (12 192 000 × 6 858 000 EMU); la imagen se centra sin deformar.
        val slideW = 12_192_000L; val slideH = 6_858_000L
        ZipOutputStream(FileOutputStream(out)).use { z ->
            fun put(name: String, s: String) { z.putNextEntry(ZipEntry(name)); z.write(s.toByteArray()); z.closeEntry() }
            val n = images.size
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Default Extension="jpeg" ContentType="image/jpeg"/><Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/><Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/><Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/><Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>${(1..n).joinToString("") { """<Override PartName="/ppt/slides/slide$it.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""" }}</Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/></Relationships>""")
            put("ppt/presentation.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst><p:sldIdLst>${(1..n).joinToString("") { """<p:sldId id="${255 + it}" r:id="rId${it + 1}"/>""" }}</p:sldIdLst><p:sldSz cx="$slideW" cy="$slideH"/><p:notesSz cx="6858000" cy="9144000"/></p:presentation>""")
            put("ppt/_rels/presentation.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>${(1..n).joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$it.xml"/>""" }}<Relationship Id="rId${n + 2}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/></Relationships>""")
            put("ppt/slideMasters/slideMaster1.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld><p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/><p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst></p:sldMaster>""")
            put("ppt/slideMasters/_rels/slideMaster1.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/></Relationships>""")
            put("ppt/slideLayouts/slideLayout1.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank"><p:cSld name="En blanco"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld></p:sldLayout>""")
            put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/></Relationships>""")
            put("ppt/theme/theme1.xml", THEME)
            images.forEachIndexed { i, f ->
                val (w, h) = BitmapIo.bounds(f)
                val scale = minOf(slideW.toDouble() / (w * EMU_PER_PX), slideH.toDouble() / (h * EMU_PER_PX))
                val cx = (w * EMU_PER_PX * scale).toLong(); val cy = (h * EMU_PER_PX * scale).toLong()
                val x = (slideW - cx) / 2; val y = (slideH - cy) / 2
                z.putNextEntry(ZipEntry("ppt/media/image${i + 1}.jpeg")); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
                put("ppt/slides/slide${i + 1}.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/><p:pic><p:nvPicPr><p:cNvPr id="2" name="Página ${i + 1}"/><p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed="rId2"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr></p:pic></p:spTree></p:cSld></p:sld>""")
                put("ppt/slides/_rels/slide${i + 1}.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/image${i + 1}.jpeg"/></Relationships>""")
            }
        }
    }

    private const val THEME = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Escaner"><a:themeElements><a:clrScheme name="Escaner"><a:dk1><a:srgbClr val="000000"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1><a:dk2><a:srgbClr val="0F5C6E"/></a:dk2><a:lt2><a:srgbClr val="F6FAFB"/></a:lt2><a:accent1><a:srgbClr val="0F5C6E"/></a:accent1><a:accent2><a:srgbClr val="E39B26"/></a:accent2><a:accent3><a:srgbClr val="4B6268"/></a:accent3><a:accent4><a:srgbClr val="7FCFE0"/></a:accent4><a:accent5><a:srgbClr val="2E7D32"/></a:accent5><a:accent6><a:srgbClr val="C62828"/></a:accent6><a:hlink><a:srgbClr val="0563C1"/></a:hlink><a:folHlink><a:srgbClr val="954F72"/></a:folHlink></a:clrScheme><a:fontScheme name="Escaner"><a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont><a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme><a:fmtScheme name="Escaner"><a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst><a:lnStyleLst><a:ln w="6350"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="12700"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"""
}
