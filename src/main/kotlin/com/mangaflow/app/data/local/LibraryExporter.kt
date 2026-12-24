package com.mangaflow.app.data.local

import com.google.gson.GsonBuilder
import com.mangaflow.app.data.model.LibraryCategory
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class LibraryExportFormat(
    val label: String,
    val extension: String,
    val filterDescription: String
) {
    JSON("JSON (полный бэкап)", "json", "JSON файлы (*.json)|*.json"),
    CSV("CSV (таблица Excel)", "csv", "CSV таблицы (*.csv)|*.csv"),
    TXT("TXT (список по категориям)", "txt", "Текстовые файлы (*.txt)|*.txt")
}

private data class ExportedTitleDto(
    val title: String,
    val altTitle: String,
    val category: String,
    val categoryKey: String,
    val contentType: String,
    val sourceId: String,
    val sourceName: String,
    val id: String,
    val language: String,
    val author: String,
    val status: String,
    val genres: List<String>,
    val lastReadChapter: String,
    val coverUrl: String,
    val addedAt: String,
    val lastReadAt: String
)

private data class ExportedLibraryEnvelope(
    val app: String = "KomaDrift PC",
    val exportedAt: String,
    val count: Int,
    val titles: List<ExportedTitleDto>
)

object LibraryExporter {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val isoFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return ""
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault()).format(isoFormatter)
    }

    fun buildContent(items: List<LibraryMangaEntity>, format: LibraryExportFormat): String {
        return when (format) {
            LibraryExportFormat.JSON -> buildJson(items)
            LibraryExportFormat.CSV -> buildCsv(items)
            LibraryExportFormat.TXT -> buildTxt(items)
        }
    }

    fun exportToFile(items: List<LibraryMangaEntity>, format: LibraryExportFormat, targetFile: File): File {
        targetFile.parentFile?.mkdirs()
        val content = buildContent(items, format)
        if (format == LibraryExportFormat.CSV) {
            // UTF-8 BOM so Excel opens Cyrillic cleanly without garbled encoding
            val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
            targetFile.writeBytes(bom + content.toByteArray(Charsets.UTF_8))
        } else {
            targetFile.writeText(content, Charsets.UTF_8)
        }
        return targetFile
    }

    private fun buildJson(items: List<LibraryMangaEntity>): String {
        val dtos = items.map { e ->
            ExportedTitleDto(
                title = e.title,
                altTitle = e.altTitle,
                category = e.category.labelRu,
                categoryKey = e.categoryKey,
                contentType = e.contentType.labelRu,
                sourceId = e.sourceId,
                sourceName = e.sourceName,
                id = e.mangaId,
                language = e.languageCode,
                author = e.author,
                status = e.status,
                genres = e.genresCsv.split(",").map { it.trim() }.filter { it.isNotBlank() },
                lastReadChapter = e.lastReadChapterTitle.orEmpty(),
                coverUrl = e.coverUrl,
                addedAt = formatTimestamp(e.addedAt),
                lastReadAt = formatTimestamp(e.lastReadAt)
            )
        }
        val envelope = ExportedLibraryEnvelope(
            exportedAt = LocalDateTime.now().format(isoFormatter),
            count = dtos.size,
            titles = dtos
        )
        return gson.toJson(envelope)
    }

    private fun csvEscape(value: String): String {
        val clean = value.replace("\r", " ").replace("\n", " ")
        return if (clean.contains(';') || clean.contains(',') || clean.contains('"')) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    private fun buildCsv(items: List<LibraryMangaEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("Название;Оригинальное название;Категория;Тип;Сайт;Язык;Автор;Статус;Последняя глава;Добавлено;Последнее чтение")
        items.forEach { e ->
            val cols = listOf(
                e.title,
                e.altTitle,
                e.category.labelRu,
                e.contentType.labelRu,
                e.sourceName,
                e.languageCode.uppercase(),
                e.author,
                e.status,
                e.lastReadChapterTitle.orEmpty(),
                formatTimestamp(e.addedAt),
                formatTimestamp(e.lastReadAt)
            )
            sb.appendLine(cols.joinToString(";") { csvEscape(it) })
        }
        return sb.toString()
    }

    private fun buildTxt(items: List<LibraryMangaEntity>): String {
        val sb = StringBuilder()
        sb.appendLine("KomaDrift PC — Экспорт библиотеки (${LocalDateTime.now().format(isoFormatter)})")
        sb.appendLine("Всего тайтлов: ${items.size}")
        sb.appendLine()
        val grouped = items.groupBy { it.category }
        LibraryCategory.entries.forEach { cat ->
            val list = grouped[cat].orEmpty()
            if (list.isNotEmpty()) {
                sb.appendLine("=== ${cat.labelRu} (${list.size}) ===")
                list.forEachIndexed { idx, e ->
                    val alt = if (e.altTitle.isNotBlank() && e.altTitle != e.title) " / ${e.altTitle}" else ""
                    val lastCh = e.lastReadChapterTitle?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                    sb.appendLine("${idx + 1}. ${e.title}$alt [${e.sourceName}, ${e.contentType.labelRu}]$lastCh")
                }
                sb.appendLine()
            }
        }
        return sb.toString()
    }
}
