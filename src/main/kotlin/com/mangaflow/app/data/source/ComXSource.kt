package com.mangaflow.app.data.source

import com.google.gson.JsonParser
import com.mangaflow.app.data.model.CatalogFilter
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.ImageServerOption
import com.mangaflow.app.data.model.MangaDetails
import com.mangaflow.app.data.model.MangaItem
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.model.PageItem
import com.mangaflow.app.data.model.SourceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.IOException
import java.net.URLEncoder

/**
 * Com-X (https://com-x.life) manga & comics source.
 * Uses standard HTML/DLE endpoints + user cookies (if the site activates a browser check,
 * users can sign in via Accounts -> Com-X).
 */
class ComXSource(
    private val client: OkHttpClient
) : MangaSource {

    override val info = SourceInfo(
        id = "comx",
        name = "Com-X",
        baseUrl = "https://com-x.life",
        loginUrl = "https://com-x.life/",
        languages = setOf(MangaLanguage.RU),
        contentType = ContentType.MANGA,
        description = "Com-X.life — комиксы, манга и манхва на русском"
    )

    override fun cookieDomains(): List<String> = listOf(
        "https://com-x.life",
        "https://img.com-x.life",
        "https://rus.com-x.life"
    )

    override suspend fun getAvailableImageServers(): List<ImageServerOption> = listOf(
        ImageServerOption(id = "rus", label = "RU-сервер (rus.com-x.life)", url = "https://rus.com-x.life"),
        ImageServerOption(id = "global", label = "Основной (img.com-x.life)", url = "https://img.com-x.life")
    )

    private suspend fun fetchDocument(url: String, postBody: FormBody? = null): Document = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("Referer", "${info.baseUrl}/")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
        if (postBody != null) {
            builder.post(postBody)
        } else {
            builder.get()
        }

        client.newCall(builder.build()).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val html = resp.body?.string().orEmpty()
            if (finalUrl.contains("/_c?") || (html.contains("name=\"robots\" content=\"noindex,nofollow\"") && html.length < 30000 && !html.contains("dle-content"))) {
                throw IOException(
                    "Com-X требует проверку браузера. Откройте Меню → Аккаунты → Com-X → Войти, чтобы пройти проверку в окне браузера."
                )
            }
            if (resp.code == 403) {
                throw IOException("Com-X: доступ ограничен (HTTP 403). Попробуйте войти через Меню → Аккаунты → Com-X.")
            }
            if (!resp.isSuccessful) {
                throw IOException("Com-X HTTP ${resp.code}")
            }
            Jsoup.parse(html, finalUrl)
        }
    }

    override suspend fun getPopular(language: MangaLanguage, page: Int): List<MangaItem> =
        getPopular(language, page, CatalogFilter())

    override suspend fun getPopular(
        language: MangaLanguage,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        val url = if (page <= 1) {
            "${info.baseUrl}/comix-read/"
        } else {
            "${info.baseUrl}/comix-read/page/$page/"
        }
        val body = FormBody.Builder()
            .add("dlenewssortby", "rating")
            .add("dledirection", "desc")
            .add("set_new_sort", "dle_sort_cat_1")
            .add("set_direction_sort", "dle_direction_cat_1")
            .build()
        return parseCatalogDocument(fetchDocument(url, body))
    }

    override suspend fun search(query: String, language: MangaLanguage, page: Int): List<MangaItem> =
        search(query, language, page, CatalogFilter())

    override suspend fun search(
        query: String,
        language: MangaLanguage,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return getPopular(language, page, filter)
        val encoded = URLEncoder.encode(trimmed, "UTF-8").replace("+", "%20")
        val url = "${info.baseUrl}/search/$encoded/page/$page/"
        return parseCatalogDocument(fetchDocument(url))
    }

    private fun parseCatalogDocument(doc: Document): List<MangaItem> {
        return doc.select("#dle-content > .readed, .readed").mapNotNull { el ->
            val link = el.selectFirst(".readed__title > a, .readed__title a") ?: return@mapNotNull null
            val href = link.attr("href").trim()
            val path = href.removePrefix(info.baseUrl)
            if (path.isBlank()) return@mapNotNull null

            val rawTitle = link.ownText().trim().ifBlank { link.text().trim() }
            val parts = rawTitle.replace(" / ", " | ").split(" | ").map { it.trim() }.filter { it.isNotBlank() }
            val ruTitle = parts.lastOrNull() ?: rawTitle
            val origTitle = if (parts.size > 1) parts.first() else ""

            val imgEl = el.selectFirst("img")
            val cover = imgEl?.absUrl("data-src")?.takeIf { it.isNotBlank() }
                ?: imgEl?.absUrl("src").orEmpty()

            MangaItem(
                sourceId = info.id,
                sourceName = info.name,
                id = path,
                title = ruTitle,
                altTitle = origTitle,
                coverUrl = cover,
                language = MangaLanguage.RU,
                contentType = ContentType.MANGA
            )
        }.distinctBy { it.id }
    }

    override suspend fun getMangaDetails(manga: MangaItem, language: MangaLanguage): MangaDetails {
        val url = if (manga.id.startsWith("http")) manga.id else "${info.baseUrl}/${manga.id.trimStart('/')}"
        val doc = fetchDocument(url)

        val title = doc.selectFirst("header.page__header h1, h1")?.text()?.trim().orEmpty().ifBlank { manga.title }
        val origTitle = doc.selectFirst(".page__title-original")?.text()?.trim().orEmpty().ifBlank { manga.altTitle }
        val posterImg = doc.selectFirst("div.page__poster img")
        val cover = posterImg?.absUrl("data-src")?.takeIf { it.isNotBlank() }
            ?: posterImg?.absUrl("src").orEmpty().ifBlank { manga.coverUrl }

        val description = doc.selectFirst("div.page__text")?.text()?.trim().orEmpty()
            .ifBlank { "Описание отсутствует." }
        val author = listOfNotNull(
            getPageListItem(doc, "Автор"),
            getPageListItem(doc, "Художник")
        ).distinct().joinToString(", ")
        val status = getPageListItem(doc, "Статус").orEmpty()
        val genres = doc.select("div.page__tags a").eachText().distinct()

        val chapters = parseChapters(doc, manga.id)
        return MangaDetails(
            manga = manga.copy(title = title, altTitle = origTitle, coverUrl = cover, status = status),
            description = description,
            author = author,
            status = status,
            genres = genres,
            chapters = chapters
        )
    }

    private fun getPageListItem(doc: Document, label: String): String? {
        val li = doc.selectFirst(".page__list > li:has(> div:contains($label))") ?: return null
        return (li.selectFirst("a")?.text() ?: li.ownText()).trim().takeIf { it.isNotBlank() }
    }

    private fun parseChapters(doc: Document, mangaId: String): List<ChapterItem> {
        if (doc.selectFirst(".message-info__content:contains(не имеют доступа)") != null) {
            throw IOException("Com-X: требуется вход в аккаунт для просмотра глав (Меню → Аккаунты → Com-X).")
        }

        // Primary: parse embedded window.__DATA__ JSON using balanced-brace extraction
        // (avoids breaking on semicolons inside HTML entities like &amp; or extra window.* statements!)
        val dataScript = doc.select("script")
            .map { it.data() }
            .firstOrNull { it.contains("window.__DATA__") }

        if (dataScript != null) {
            val jsonRaw = extractBalancedJsonObject(dataScript, "window.__DATA__")
            if (jsonRaw != null) {
                runCatching {
                    val root = JsonParser.parseString(jsonRaw).asJsonObject
                    val comicId = root.get("news_id")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                        .ifBlank { Regex("^/?(\\d+)-").find(mangaId.trimStart('/'))?.groupValues?.getOrNull(1).orEmpty() }
                    val chaptersArr = root.getAsJsonArray("chapters")
                    if (chaptersArr != null && chaptersArr.size() > 0) {
                        val parsed = chaptersArr.mapNotNull { el ->
                            if (!el.isJsonObject) return@mapNotNull null
                            val ch = el.asJsonObject
                            val chId = ch.get("id")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                            if (chId.isBlank()) return@mapNotNull null
                            val rawName = Parser.unescapeEntities(ch.str("title"), false)
                                .replace(Regex("\\s{2,}"), " ")
                                .trim()
                            val numVal = ch.get("number")?.takeIf { !it.isJsonNull }?.asDouble ?: 0.0
                            val numStr = if (numVal > 0.0) {
                                if (numVal % 1.0 == 0.0) numVal.toInt().toString() else numVal.toString()
                            } else {
                                Regex("(?:Глава|#|№)\\s*([\\d.]+)", RegexOption.IGNORE_CASE)
                                    .find(rawName)?.groupValues?.getOrNull(1)
                                    ?: Regex("([\\d.]+)").find(rawName)?.groupValues?.getOrNull(1).orEmpty()
                            }
                            val date = ch.str("date")
                            ChapterItem(
                                sourceId = info.id,
                                mangaId = mangaId,
                                id = "/reader/$comicId/$chId",
                                title = rawName,
                                number = numStr,
                                language = MangaLanguage.RU,
                                contentType = ContentType.MANGA,
                                date = date
                            )
                        }
                        if (parsed.isNotEmpty()) return parsed
                    }
                }
            }
        }

        // Fallback: parse direct HTML chapter links if site rendered them in DOM
        val seen = HashSet<String>()
        return doc.select("a[href*=/reader/]").mapNotNull { a ->
            val href = a.attr("href").trim().removePrefix(info.baseUrl)
            if (href.isBlank() || !seen.add(href)) return@mapNotNull null
            val rawName = a.text().replace(Regex("\\s{2,}"), " ").trim()
            if (rawName.isBlank()) return@mapNotNull null
            val numStr = Regex("(?:Глава|#|№)\\s*([\\d.]+)", RegexOption.IGNORE_CASE)
                .find(rawName)?.groupValues?.getOrNull(1)
                ?: Regex("([\\d.]+)").find(rawName)?.groupValues?.getOrNull(1).orEmpty()
            ChapterItem(
                sourceId = info.id,
                mangaId = mangaId,
                id = href,
                title = rawName,
                number = numStr,
                language = MangaLanguage.RU,
                contentType = ContentType.MANGA
            )
        }
    }

    override suspend fun getChapterPages(chapter: ChapterItem): List<PageItem> =
        getChapterPages(chapter, null)

    override suspend fun getChapterPages(chapter: ChapterItem, preferredServerId: String?): List<PageItem> {
        val url = if (chapter.id.startsWith("http")) chapter.id else "${info.baseUrl}/${chapter.id.trimStart('/')}"
        val doc = fetchDocument(url)
        if (doc.html().contains("Выпуск был удален по требованию правообладателя")) {
            throw IOException("Выпуск удалён по требованию правообладателя на Com-X.")
        }
        val dataScript = doc.select("script")
            .map { it.data() }
            .firstOrNull { it.contains("window.__DATA__") }
            ?: throw IOException("Не найдены данные страниц Com-X")

        val jsonRaw = extractBalancedJsonObject(dataScript, "window.__DATA__")
            ?: throw IOException("Не удалось разобрать данные страниц Com-X")

        val root = JsonParser.parseString(jsonRaw).asJsonObject
        val hostGlobal = root.str("host").ifBlank { "img.com-x.life" }
        val hostRu = root.str("host_ru").ifBlank { "rus.com-x.life" }
        val chosenHost = when (preferredServerId) {
            "global" -> hostGlobal
            "rus" -> hostRu
            else -> hostRu.ifBlank { hostGlobal }
        }
        val images = root.getAsJsonArray("images") ?: return emptyList()
        return images.mapIndexedNotNull { idx, el ->
            val path = el.asString.trim()
            if (path.isBlank()) null
            else PageItem(
                index = idx,
                imageUrl = "https://$chosenHost/comix/$path",
                referer = "${info.baseUrl}/"
            )
        }
    }

    companion object {
        /**
         * Extracts the balanced `{ ... }` JSON object assigned after [marker] (e.g. `window.__DATA__ = {...};`),
         * safely handling semicolons/braces inside quoted JSON strings and HTML entities like `&amp;`.
         */
        fun extractBalancedJsonObject(script: String, marker: String): String? {
            val markerIdx = script.indexOf(marker)
            if (markerIdx < 0) return null
            val startBrace = script.indexOf('{', markerIdx + marker.length)
            if (startBrace < 0) return null

            var depth = 0
            var inString = false
            var escaped = false
            for (i in startBrace until script.length) {
                val c = script[i]
                if (inString) {
                    if (escaped) {
                        escaped = false
                    } else if (c == '\\') {
                        escaped = true
                    } else if (c == '"') {
                        inString = false
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> depth++
                        '}' -> {
                            depth--
                            if (depth == 0) {
                                return script.substring(startBrace, i + 1)
                            }
                        }
                    }
                }
            }
            return null
        }
    }
}
