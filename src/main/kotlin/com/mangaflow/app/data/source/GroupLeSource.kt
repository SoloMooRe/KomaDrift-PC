package com.mangaflow.app.data.source

import com.google.gson.JsonParser
import com.mangaflow.app.data.model.CatalogFilter
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.MangaDetails
import com.mangaflow.app.data.model.MangaGenreFilter
import com.mangaflow.app.data.model.MangaItem
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.model.MangaTypeFilter
import com.mangaflow.app.data.model.PageItem
import com.mangaflow.app.data.model.SourceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URLEncoder

/**
 * Unified GroupLe / ReadManga ecosystem adapter powering:
 * - ReadManga  (readmanga.club -> a.zazaza.me)
 * - SeiManga   (1.seimanga.me)
 * - SelfManga  (1.selfmanga.live)
 * - MintManga  (2.mintmanga.one / 1.seimanga.me mirror)
 * - LibreBook  (1.librebook.me - RU Ranobe / Books)
 * - SelfLib    (1.selflib.me   - RU Ranobe / Samizdat)
 */
class GroupLeSource(
    private val client: OkHttpClient,
    private val mirrors: List<String>,
    override val info: SourceInfo
) : MangaSource {

    @Volatile
    private var activeBaseUrl: String = info.baseUrl.trimEnd('/')

    @Volatile
    private var cachedUserHash: String = ""

    private val siteHeaders: Map<String, String>
        get() = mapOf(
            "Referer" to "$activeBaseUrl/",
            "Accept" to "text/html,application/xhtml+xml,application/json,*/*"
        )

    private suspend fun getHtmlWithFinalUrl(url: String): Pair<String, String> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(url)
            .header("Referer", "$activeBaseUrl/")
            .header("Accept", "text/html,application/xhtml+xml,application/json,*/*")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} for $finalUrl")
            }
            finalUrl to body
        }
    }

    private fun extractOrigin(url: String): String {
        val m = Regex("^(https?://[^/]+)", RegexOption.IGNORE_CASE).find(url)
        return m?.groupValues?.getOrNull(1)?.trimEnd('/') ?: activeBaseUrl
    }

    private fun extractUserHash(html: String): String? {
        val m = Regex("""user_hash\s*=\s*['"]([^'"]+)['"]""").find(html)
        val hash = m?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (hash.isNotBlank() && hash != "none") {
            cachedUserHash = hash
            return hash
        }
        return cachedUserHash.takeIf { it.isNotBlank() }
    }

    override fun cookieDomains(): List<String> =
        (mirrors + listOf(info.baseUrl, "https://3.grouple.co")).distinct()

    private suspend fun getWithMirrorFallback(path: String): String {
        val candidates = (listOf(activeBaseUrl) + mirrors).distinct()
        var lastErr: Exception? = null
        for (base in candidates) {
            try {
                val url = "${base.trimEnd('/')}$path"
                val html = client.getString(url, mapOf("Referer" to "${base.trimEnd('/')}/"))
                if (html.isNotBlank() && !html.contains("NOT FOUND")) {
                    activeBaseUrl = base.trimEnd('/')
                    return html
                }
            } catch (e: Exception) {
                lastErr = e
            }
        }
        throw lastErr ?: IllegalStateException("Сайт ${info.name} недоступен")
    }

    private fun buildFilterParams(filter: CatalogFilter): String {
        if (filter.isEmpty) return ""
        val sb = StringBuilder()
        filter.types.forEach { t ->
            val id = when (t) {
                MangaTypeFilter.MANGA -> 9451
                MangaTypeFilter.MANHWA -> 3001
                MangaTypeFilter.MANHUA -> 3002
                MangaTypeFilter.COMICS -> 3515
                MangaTypeFilter.OEL -> 9577
                MangaTypeFilter.RUMANGA -> 9577
            }
            sb.append("&elements=").append(id)
        }
        filter.genres.forEach { g ->
            val id = genreToGroupLeId(g)
            sb.append("&elements=").append(id)
        }
        filter.excludedTypes.forEach { t ->
            val id = typeToGroupLeId(t)
            sb.append("&excludeElements=").append(id)
        }
        filter.excludedGenres.forEach { g ->
            val id = genreToGroupLeId(g)
            sb.append("&excludeElements=").append(id)
        }
        return sb.toString()
    }

    private fun typeToGroupLeId(t: MangaTypeFilter): Int = when (t) {
        MangaTypeFilter.MANGA -> 9451
        MangaTypeFilter.MANHWA -> 3001
        MangaTypeFilter.MANHUA -> 3002
        MangaTypeFilter.COMICS -> 3515
        MangaTypeFilter.OEL -> 9577
        MangaTypeFilter.RUMANGA -> 9577
    }

    private fun genreToGroupLeId(g: MangaGenreFilter): Int = when (g) {
        MangaGenreFilter.ACTION -> 2155
        MangaGenreFilter.MARTIAL_ARTS -> 2143
        MangaGenreFilter.HAREM -> 2142
        MangaGenreFilter.DETECTIVE -> 2152
        MangaGenreFilter.JOSEI -> 2158
        MangaGenreFilter.DRAMA -> 2118
        MangaGenreFilter.HISTORY -> 2119
        MangaGenreFilter.ISEKAI -> 9450
        MangaGenreFilter.COMEDY -> 2136
        MangaGenreFilter.MYSTERY -> 10292
        MangaGenreFilter.SCIFI -> 2133
        MangaGenreFilter.SLICE_OF_LIFE -> 2135
        MangaGenreFilter.ADVENTURE -> 2130
        MangaGenreFilter.PSYCHOLOGY -> 2144
        MangaGenreFilter.ROMANCE -> 2121
        MangaGenreFilter.SUPERNATURAL -> 2159
        MangaGenreFilter.SHOJO -> 2122
        MangaGenreFilter.SHONEN -> 2134
        MangaGenreFilter.SPORT -> 2129
        MangaGenreFilter.SEINEN -> 2138
        MangaGenreFilter.TRAGEDY -> 2153
        MangaGenreFilter.THRILLER -> 2150
        MangaGenreFilter.HORROR -> 2125
        MangaGenreFilter.FANTASY -> 2131
        MangaGenreFilter.SCHOOL -> 2127
        MangaGenreFilter.ECCHI -> 2149
    }

    override suspend fun getPopular(language: MangaLanguage, page: Int): List<MangaItem> =
        getPopular(language, page, CatalogFilter())

    override suspend fun getPopular(
        language: MangaLanguage,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        if (language == MangaLanguage.EN) return emptyList()
        val offset = ((page - 1).coerceAtLeast(0)) * 50
        val extra = buildFilterParams(filter)
        try {
            val raw = getWithMirrorFallback("/api/catalog/search?sortType=POPULARITY&offset=$offset$extra")
            val parsed = parseCatalogApi(raw)
            if (parsed.isNotEmpty() || !filter.isEmpty) return parsed
        } catch (_: Exception) {
        }
        if (page > 1 || !filter.isEmpty) return emptyList()
        val html = getWithMirrorFallback("/")
        return parseCards(html)
    }

    override suspend fun search(query: String, language: MangaLanguage, page: Int): List<MangaItem> =
        search(query, language, page, CatalogFilter())

    override suspend fun search(
        query: String,
        language: MangaLanguage,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        if (language == MangaLanguage.EN) return emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val offset = ((page - 1).coerceAtLeast(0)) * 50
        val extra = buildFilterParams(filter)
        try {
            val raw = getWithMirrorFallback("/api/catalog/search?q=$encoded&offset=$offset$extra")
            val parsed = parseCatalogApi(raw)
            if (parsed.isNotEmpty() || !filter.isEmpty) return parsed
        } catch (_: Exception) {
        }
        if (page > 1) return emptyList()
        val raw = getWithMirrorFallback("/search/suggestion?query=$encoded")
        return parseSuggestions(raw)
    }

    private fun parseCatalogApi(raw: String): List<MangaItem> {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return emptyList()
        val root = JsonParser.parseString(trimmed).asJsonObject
        val arr = root.getAsJsonArray("list") ?: return emptyList()
        val items = mutableListOf<MangaItem>()
        for (el in arr) {
            if (!el.isJsonObject) continue
            val obj = el.asJsonObject
            val elemId = obj.obj("elementId")
            val slug = elemId?.str("linkName").orEmpty().trimStart('/')
            val title = obj.str("name").trim()
            if (slug.isBlank() || title.isBlank()) continue

            val coverRaw = obj.str("picUrl")
            val cover = when {
                coverRaw.isBlank() -> ""
                coverRaw.startsWith("http://") || coverRaw.startsWith("https://") -> coverRaw
                coverRaw.startsWith("//") -> "https:$coverRaw"
                else -> "$activeBaseUrl/${coverRaw.trimStart('/')}"
            }
            val rateRaw = obj.obj("rating")?.str("rate").orEmpty()
            val rating = rateRaw.toDoubleOrNull()?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty()
            val status = obj.obj("category")?.str("name").orEmpty()

            items.add(
                MangaItem(
                    sourceId = info.id,
                    sourceName = info.name,
                    id = slug,
                    title = title,
                    coverUrl = cover,
                    language = MangaLanguage.RU,
                    contentType = info.contentType,
                    rating = rating,
                    status = status,
                    extraRef = "$activeBaseUrl/$slug"
                )
            )
        }
        return items
    }

    private fun parseSuggestions(raw: String): List<MangaItem> {
        val root = JsonParser.parseString(raw).asJsonObject
        val arr = root.getAsJsonArray("suggestions") ?: return emptyList()
        val items = mutableListOf<MangaItem>()
        for (el in arr) {
            val obj = el.asJsonObject
            val link = obj.str("link")
            if (link.isBlank() || link.startsWith("/person") || link.startsWith("/list")) continue
            val lowerLink = link.lowercase()
            if ("findanime" in lowerLink || "doramatv" in lowerLink || "grouple.co/person" in lowerLink) continue
            val fullOrRel = if (link.startsWith("http")) link else "$activeBaseUrl$link"
            val slug = link.substringAfter("://").substringAfter("/", link).trimStart('/').substringBefore("?")
            val title = obj.str("value")
            if (title.isBlank()) continue
            val thumb = obj.str("thumbnail")
            val rate = obj.str("rate").take(3)
            val altNames = obj.getAsJsonArray("names")?.firstOrNull()?.asString.orEmpty()
            items.add(
                MangaItem(
                    sourceId = info.id,
                    sourceName = info.name,
                    id = slug,
                    title = title,
                    altTitle = altNames,
                    coverUrl = thumb,
                    language = MangaLanguage.RU,
                    contentType = info.contentType,
                    rating = rate,
                    extraRef = fullOrRel
                )
            )
        }
        return items
    }

    private fun parseCards(html: String): List<MangaItem> {
        val doc = Jsoup.parse(html, activeBaseUrl)
        val seen = HashSet<String>()
        val items = mutableListOf<MangaItem>()

        // Modern GroupLe cards: a.entity-card-tile
        for (tile in doc.select("a.entity-card-tile, div.tile")) {
            val linkEl = if (tile.tagName() == "a") tile else tile.selectFirst("a[href]") ?: continue
            val href = linkEl.attr("href")
            if (href.isBlank() || href.startsWith("#") || href.contains("/list") || href.contains("/internal")) continue
            val absUrl = linkEl.absUrl("href").ifBlank { "$activeBaseUrl$href" }
            val slug = href.removePrefix(activeBaseUrl).trimStart('/').substringBefore("?")
            if (slug.isBlank() || slug.contains("/") || !seen.add(slug)) continue

            val img = tile.selectFirst("img")
            val cover = img?.attr("data-src")?.ifBlank { img.attr("data-original") }
                ?.ifBlank { img.attr("src") }.orEmpty()
            val title = tile.selectFirst(".entity-card-tile__title, h3 a, h3")?.text()?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: img?.attr("alt")?.trim()?.takeIf { it.isNotBlank() }
                ?: continue
            val rating = tile.selectFirst("app-user-rating-value span, .rating-badge span, .compact-rate")?.text()?.trim().orEmpty()

            items.add(
                MangaItem(
                    sourceId = info.id,
                    sourceName = info.name,
                    id = slug,
                    title = title,
                    coverUrl = cover,
                    language = MangaLanguage.RU,
                    contentType = info.contentType,
                    rating = rating,
                    extraRef = absUrl
                )
            )
        }
        return items
    }

    override suspend fun getMangaDetails(manga: MangaItem, language: MangaLanguage): MangaDetails {
        val slug = manga.id.trimStart('/')
        val candidateUrls = buildList {
            if (manga.extraRef.startsWith("http")) add(manga.extraRef)
            add("$activeBaseUrl/$slug")
            mirrors.forEach { m -> add("${m.trimEnd('/')}/$slug") }
            if (info.id == "seimanga" || info.id == "mintmanga") {
                add("https://2.mintmanga.one/$slug")
                add("https://1.seimanga.me/$slug")
                add("https://a.zazaza.me/$slug")
            }
        }.distinct()

        var resolvedUrl = candidateUrls.first()
        var html = ""
        var lastError: Exception? = null
        for (candidate in candidateUrls) {
            try {
                val (finalUrl, body) = getHtmlWithFinalUrl(candidate)
                if (body.isNotBlank() && !body.contains("[404]")) {
                    resolvedUrl = finalUrl
                    html = body
                    break
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        if (html.isBlank()) {
            throw lastError ?: IOException("Тайтл не найден на ${info.name}")
        }

        val resolvedOrigin = extractOrigin(resolvedUrl)
        val userHash = extractUserHash(html)
        val chapterQuery = if (!userHash.isNullOrBlank()) "?d=$userHash&mtr=true" else "?mtr=true"
        val doc = Jsoup.parse(html, resolvedUrl)

        val description = doc.selectFirst(".manga-description, [itemprop=description], .subject-description")
            ?.text()?.trim().orEmpty()
        val author = doc.select(".elem_author a, .elem_screenwriter a").eachText().joinToString(", ")
        val metaRoot = doc.selectFirst(".subject-meta, .leftContent, .expandable-content") ?: doc
        val categories = metaRoot.select(".elem_category a, a.element-link[href*=/list/category/]").eachText()
        val formats = metaRoot.select(".elem_format a, a.element-link[href*=/list/format/]").eachText()
        val titleType = categories.firstOrNull().orEmpty().ifBlank { formats.firstOrNull().orEmpty() }
        val genres = (
            categories +
                formats +
                metaRoot.select(".elem_genre a, .elem_tag a, a.element-link[href*=/list/genre/], a.element-link[href*=/list/tag/]").eachText()
            )
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(30)
        val status = metaRoot.select(".subject-meta p, p.elementList, .badge")
            .map { it.text().trim() }
            .firstOrNull { t ->
                val l = t.lowercase()
                l.startsWith("перевод:") || l.startsWith("выпуск:") || l.startsWith("статус:") ||
                    l == "продолжается" || l == "завершен" || l == "завершён" || l == "онгоинг" || l == "заморожен"
            }
            ?.substringAfter(":")?.trim()
            ?.ifBlank { null }
            ?: manga.status
        val cover = doc.selectFirst(".picture-fotorama img, .subject-cover img, meta[property=og:image]")
            ?.let { it.attr("data-full").ifBlank { it.attr("src") }.ifBlank { it.attr("content") } }
            .orEmpty().ifBlank { manga.coverUrl }

        val seenCh = HashSet<String>()
        val chapters = mutableListOf<ChapterItem>()
        for (a in doc.select("a.chapter-link, a[href*=/vol]")) {
            val href = a.attr("href")
            if (!href.contains("/vol")) continue
            val cleanHref = href.substringBefore("?")
            val abs = a.absUrl("href").substringBefore("?").ifBlank { "$resolvedOrigin/${cleanHref.trimStart('/')}" }
            if (!seenCh.add(cleanHref)) continue
            val text = a.text().trim()
            val volMatch = Regex("/vol([^/]+)/([^/?#]+)").find(cleanHref)
            val vol = volMatch?.groupValues?.getOrNull(1).orEmpty()
            val chNum = volMatch?.groupValues?.getOrNull(2).orEmpty()
            val isPaid = a.hasClass("chapter-paid") || a.selectFirst(".fa-coins, .fa-lock") != null
            chapters.add(
                ChapterItem(
                    sourceId = info.id,
                    mangaId = manga.id,
                    id = cleanHref.trimStart('/'),
                    title = text,
                    number = chNum,
                    volume = vol,
                    language = MangaLanguage.RU,
                    contentType = info.contentType,
                    isPaid = isPaid,
                    extraRef = "$abs$chapterQuery"
                )
            )
        }

        return MangaDetails(
            manga = manga.copy(coverUrl = cover, status = status, contentType = info.contentType, extraRef = resolvedUrl),
            description = description.ifBlank { "Описание отсутствует." },
            author = author,
            status = status,
            titleType = titleType,
            genres = genres,
            chapters = chapters
        )
    }

    private suspend fun fetchChapterHtml(chapter: ChapterItem): Pair<String, String> {
        val hashParam = cachedUserHash.takeIf { it.isNotBlank() }?.let { "d=$it&mtr=true" } ?: "mtr=true"
        val primaryUrl = chapter.extraRef.ifBlank { "$activeBaseUrl/${chapter.id}?$hashParam" }
            .replace("?mtr=1", "?$hashParam")
            .replace("&mtr=1", "&$hashParam")
        val pathOnly = "/${chapter.id.trimStart('/')}?$hashParam"

        val candidates = buildList {
            add(primaryUrl)
            mirrors.forEach { m -> add("${m.trimEnd('/')}$pathOnly") }
            if (info.id == "seimanga" || info.id == "mintmanga") {
                add("https://2.mintmanga.one$pathOnly")
                add("https://1.seimanga.me$pathOnly")
                add("https://a.zazaza.me$pathOnly")
            }
        }.distinct()

        var lastErr: Exception? = null
        for (url in candidates) {
            try {
                return getHtmlWithFinalUrl(url)
            } catch (e: Exception) {
                lastErr = e
            }
        }
        val msg = lastErr?.message.orEmpty()
        if (msg.contains("404")) {
            throw IOException(
                "Глава на ${info.name} требует входа в аккаунт (HTTP 404). Войдите в Меню → Аккаунты → ${info.name} или выберите другой сайт."
            )
        }
        throw lastErr ?: IOException("Не удалось загрузить главу с ${info.name}")
    }

    override suspend fun getChapterPages(chapter: ChapterItem): List<PageItem> {
        if (info.contentType == ContentType.RANOBE) return emptyList()
        val (finalUrl, html) = fetchChapterHtml(chapter)
        val refOrigin = extractOrigin(finalUrl)

        // Parse rm_h.readerInit(chapterInfo, [['https://server/', '', 'path/1.jpg?...', w, h, ''], ...])
        val initIdx = html.indexOf("rm_h.readerInit")
        if (initIdx < 0) return emptyList()
        val arrStart = html.indexOf("[[", initIdx)
        val arrEnd = html.indexOf("]]", arrStart)
        if (arrStart < 0 || arrEnd < 0) return emptyList()
        val block = html.substring(arrStart, arrEnd + 2)

        val tupleRegex = Regex("""\[['"]([^'"]*)['"],\s*['"]([^'"]*)['"],\s*['"]([^'"]+)['"]""")
        val pages = mutableListOf<PageItem>()
        tupleRegex.findAll(block).forEachIndexed { idx, match ->
            val server = match.groupValues[1]
            val prefix = match.groupValues[2]
            val path = match.groupValues[3]
            var fullUrl = when {
                path.startsWith("http://") || path.startsWith("https://") -> path
                else -> "${server.trimEnd('/')}/${prefix.trim('/')}${if (prefix.isNotBlank()) "/" else ""}${path.trimStart('/')}"
            }
            if (!fullUrl.contains("://")) {
                fullUrl = "https:${if (fullUrl.startsWith("//")) fullUrl else "//$fullUrl"}"
            }
            // one-way.work returns HTTP 300 redirect stub if token query params are sent; stripping query returns HTTP 200 image!
            if (fullUrl.contains("one-way.work", ignoreCase = true)) {
                fullUrl = fullUrl.substringBefore("?")
            }
            fullUrl = fullUrl.replace("//resh", "//h")
            pages.add(PageItem(index = idx, imageUrl = fullUrl, referer = "$refOrigin/"))
        }
        return pages
    }

    override suspend fun getChapterText(chapter: ChapterItem): List<String> {
        val (finalUrl, html) = fetchChapterHtml(chapter)
        val doc = Jsoup.parse(html, finalUrl)
        val container = doc.selectFirst(".b-chapter-content__main, .b-chapter-content, #chapterText, .chapter-text")
            ?: doc.body()
        container.select("script, style, .ad, .co_ba, .comments").remove()
        val paragraphs = container.select("p, h2, h3, blockquote")
            .map { it.text().trim() }
            .filter { it.length > 1 }
        return if (paragraphs.isNotEmpty()) {
            paragraphs
        } else {
            container.text().split("\n").map { it.trim() }.filter { it.isNotBlank() }
        }
    }
}
