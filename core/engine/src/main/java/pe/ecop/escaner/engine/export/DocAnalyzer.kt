package pe.ecop.escaner.engine.export

import java.text.Normalizer

/** Datos encontrados en el texto de un documento. */
data class ExtractedFields(
    val type: String,
    val ruc: List<String> = emptyList(),
    val dni: List<String> = emptyList(),
    val dates: List<String> = emptyList(),
    val amounts: List<String> = emptyList(),
    val total: String? = null,
    val series: String? = null,
    val emails: List<String> = emptyList(),
    val phones: List<String> = emptyList(),
) {
    fun isEmpty() = ruc.isEmpty() && dni.isEmpty() && dates.isEmpty() && amounts.isEmpty() && emails.isEmpty() && phones.isEmpty() && series == null

    fun summary(): List<Pair<String, String>> = buildList {
        add("Tipo" to type)
        series?.let { add("Serie y número" to it) }
        if (ruc.isNotEmpty()) add("RUC" to ruc.joinToString(", "))
        if (dni.isNotEmpty()) add("DNI" to dni.joinToString(", "))
        if (dates.isNotEmpty()) add("Fechas" to dates.joinToString(", "))
        total?.let { add("Total" to it) }
        if (amounts.isNotEmpty()) add("Importes" to amounts.take(8).joinToString(", "))
        if (emails.isNotEmpty()) add("Correos" to emails.joinToString(", "))
        if (phones.isNotEmpty()) add("Teléfonos" to phones.joinToString(", "))
    }
}

/**
 * Clasificación y extracción por reglas, 100 % local (sin modelos ni servidores).
 * Pensado para documentos peruanos: RUC, DNI, comprobantes SUNAT, soles.
 */
object DocAnalyzer {

    private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

    private val types = listOf(
        "Factura" to listOf("factura electronica", "factura"),
        "Boleta" to listOf("boleta de venta", "boleta"),
        "Nota de crédito" to listOf("nota de credito"),
        "Guía de remisión" to listOf("guia de remision"),
        "Recibo" to listOf("recibo por honorarios", "recibo"),
        "Orden de compra" to listOf("orden de compra"),
        "Cotización" to listOf("cotizacion", "proforma"),
        "Contrato" to listOf("contrato", "clausula", "las partes"),
        "Certificado" to listOf("certificado", "certifica que"),
        "DNI" to listOf("documento nacional de identidad", "reniec"),
        "Pasaporte" to listOf("pasaporte", "passport"),
        "Constancia" to listOf("constancia"),
        "Carta" to listOf("atentamente", "senor", "de mi consideracion"),
        "Informe" to listOf("informe", "conclusiones"),
        "Plano" to listOf("escala", "lamina", "plano"),
    )

    fun classify(text: String): String {
        val t = plain(text)
        return types.maxByOrNull { (_, keys) -> keys.sumOf { k -> Regex("\\b${Regex.escape(k)}\\b").findAll(t).count() * (k.length) } }
            ?.takeIf { (_, keys) -> keys.any { t.contains(it) } }?.first ?: "Documento"
    }

    private val rucRe = Regex("\\b(10|15|16|17|20)\\d{9}\\b")
    private val dniRe = Regex("(?i)(?:dni|d\\.n\\.i\\.?|documento)[^0-9]{0,15}(\\d{8})\\b")
    private val dateRe = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4})\\b|\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
    private val amountRe = Regex("(?i)(?:s/\\.?|us\\$|\\$|pen|usd)\\s*([0-9]{1,3}(?:[,.][0-9]{3})*(?:[.,][0-9]{2})?)")
    private val totalRe = Regex("(?i)(?:importe\\s+)?total(?:\\s+a\\s+pagar)?\\s*[:]?\\s*(?:s/\\.?|us\\$|\\$)?\\s*([0-9]{1,3}(?:[,.][0-9]{3})*[.,][0-9]{2})")
    private val seriesRe = Regex("\\b([FBEP][A-Z0-9]{3})\\s*[-–]\\s*(\\d{1,8})\\b")
    private val emailRe = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val phoneRe = Regex("(?<!\\d)(?:\\+?51\\s?)?(9\\d{2}\\s?\\d{3}\\s?\\d{3}|0?1\\s?\\d{3}\\s?\\d{4})(?!\\d)")

    /** RUC válido según el dígito verificador de SUNAT. */
    fun validRuc(ruc: String): Boolean {
        if (ruc.length != 11 || !ruc.all { it.isDigit() }) return false
        val w = intArrayOf(5, 4, 3, 2, 7, 6, 5, 4, 3, 2)
        val sum = (0 until 10).sumOf { (ruc[it] - '0') * w[it] }
        val check = (11 - sum % 11).let { if (it == 10) 0 else if (it == 11) 1 else it }
        return check == ruc[10] - '0'
    }

    fun extract(text: String): ExtractedFields {
        val dates = dateRe.findAll(text).mapNotNull { m ->
            val g = m.groupValues
            if (g[4].isNotEmpty()) "${g[4]}-${g[5]}-${g[6]}"
            else {
                val d = g[1].toInt(); val mo = g[2].toInt(); var y = g[3].toInt()
                if (y < 100) y += 2000
                if (d in 1..31 && mo in 1..12 && y in 1950..2100) "%04d-%02d-%02d".format(y, mo, d) else null
            }
        }.distinct().take(6).toList()
        val series = seriesRe.find(text)?.let { "${it.groupValues[1]}-${it.groupValues[2]}" }
        return ExtractedFields(
            type = classify(text),
            ruc = rucRe.findAll(text).map { it.value }.filter { validRuc(it) }.distinct().toList(),
            dni = dniRe.findAll(text).map { it.groupValues[1] }.distinct().toList(),
            dates = dates,
            amounts = amountRe.findAll(text).map { it.value.trim() }.distinct().toList(),
            total = totalRe.findAll(text).lastOrNull()?.groupValues?.get(1),
            series = series,
            emails = emailRe.findAll(text).map { it.value }.distinct().toList(),
            phones = phoneRe.findAll(text).map { it.groupValues[1].replace(" ", "") }.distinct().toList(),
        )
    }

    /** Nombre sugerido: «Factura F001-123 2026-12-20». */
    fun suggestTitle(f: ExtractedFields): String =
        listOfNotNull(f.type, f.series, f.dates.firstOrNull()).joinToString(" ")

    /** Contacto vCard 3.0 a partir del texto de una tarjeta de visita. */
    fun vCard(text: String): String {
        val f = extract(text)
        val lines = text.lines().map { it.trim() }.filter { it.length >= 3 }
        // El nombre suele ser la primera línea con solo letras y 2–4 palabras.
        val name = lines.firstOrNull { l -> l.split(" ").size in 2..4 && l.all { it.isLetter() || it == ' ' || it == '.' } } ?: lines.firstOrNull().orEmpty()
        val org = lines.firstOrNull { plain(it).let { p -> p.contains("s.a.c") || p.contains("sac") || p.contains("e.i.r.l") || p.contains("s.a.") || p.contains("srl") || p.contains("ingenier") } }
        return buildString {
            appendLine("BEGIN:VCARD"); appendLine("VERSION:3.0")
            appendLine("FN:${name.replace(",", " ")}")
            org?.let { appendLine("ORG:$it") }
            f.phones.forEach { appendLine("TEL;TYPE=CELL:$it") }
            f.emails.forEach { appendLine("EMAIL:$it") }
            appendLine("NOTE:${text.replace("\n", " / ").take(400)}")
            append("END:VCARD")
        }
    }
}
