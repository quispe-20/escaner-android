package pe.ecop.escaner.ui.common

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import pe.ecop.escaner.domain.model.DocumentSummary

object Formats {
    private val locale = Locale("es", "PE")

    fun date(millis: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(millis))

    fun size(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(locale, "%.0f KB", bytes / 1024.0)
        else -> String.format(locale, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    fun pages(n: Int): String = if (n == 1) "1 página" else "$n páginas"

    fun documentLine(doc: DocumentSummary): String =
        "${date(doc.updatedAt)} · ${pages(doc.pageCount)} · ${size(doc.sizeBytes)}"
}
