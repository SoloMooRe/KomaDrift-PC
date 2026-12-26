package com.mangaflow.app.data.source

import com.mangaflow.app.data.model.CatalogFilter
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.MangaDetails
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
import org.jsoup.nodes.Document
import java.io.IOException
import java.net.URLEncoder

/**
 * WebOfComics (https://webofcomics.top / https://webofcomics.com) comics & manga source.
 * Supports both primary domains with automatic fallback and uses user browser cookies
 * when AntiBot8 verification is active (Accounts -> WebOfComics -> Войти).
 */
class WebOfComicsSource(
    private val client: OkHttpClient
) : MangaSource {

    override val info = SourceInfo(
        id = "webofcomics",
        name = "WebOfComics",
        baseUrl = "https://webofcomics.top",
        loginUrl = "https://webofcomics.top/",
        languages = setOf(MangaLanguage.RU),
        contentType = ContentType.MANGA,
        description = "WebOfComics (.top / .com) — комиксы и манга на русском"
    )

    private val mirrors = listOf("https://webofcomics.top", "https://webofcomics.com")

    @Volatile
    private var activeBaseUrl: String = "https://webofcomics.top"

    override fun cookieDomains(): List<String> = listOf(
        "https://webofcomics.top",
        "https://webofcomics.com",
        "https://img.webofcomics.com",
        "https://imgreserve.webofcomics.com"
    )

    private suspend fun fetchDocument(pathOrUrl: String, isXhr: Boolean = false): Document = withContext(Dispatchers.IO) {
        val candidates = if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            listOf(pathOrUrl)
        } else {
            val cleanPath = "/${pathOrUrl.trimStart('/')}"
            (listOf(activeBaseUrl) + mirrors).distinct().map { "${it.trimEnd('/')}$cleanPath" }
        }

        var lastError: Exception? = null
        var sawBrowserGate = false

        for (url in candidates) {
            val origin = Regex("^(https?://[^/]+)").find(url)?.groupValues?.getOrNull(1) ?: activeBaseUrl
            val builder = Request.Builder()
                .url(url)
                .header("Referer", "$origin/")
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
            if (isXhr) {
                builder.header("X-Requested-With", "XMLHttpRequest")
            }
            try {
                client.newCall(builder.build()).execute().use { resp ->
                    val finalUrl = resp.request.url.toString()
                    val html = resp.body?.string().orEmpty()
                    val isBrowserGate = html.contains("/antibot8/") ||
                        (html.contains("id=\"content\">Loading...</div>") && !html.contains("movie-item") && !html.contains("linkstocomics"))
                    if (isBrowserGate) {
                        sawBrowserGate = true
                        return@use
                    }
                    if (!resp.isSuccessful) {
                        lastError = IOException("WebOfComics HTTP ${resp.code}")
                        return@use
                    }
                    activeBaseUrl = Regex("^(https?://[^/]+)").find(finalUrl)?.groupValues?.getOrNull(1) ?: origin
                    return@withContext Jsoup.parse(html, finalUrl)
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        if (sawBrowserGate) {
            throw IOException(
                "WebOfComics требует проверку браузера. Откройте Меню → Аккаунты → WebOfComics → Войти."
            )
        }
        throw lastError ?: IOException("WebOfComics недоступен")
    }

    override suspend fun getPopular(language: MangaLanguage, page: Int): List<MangaItem> =
        getPopular(language, page, CatalogFilter())

    override suspend fun getPopular(
        language: MangaLanguage,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        if (language == MangaLanguage.EN) return emptyList()

        // Exact sorted DLE filter params expected by WebOfComics (otherwise the server redirects)
        val params = sortedMapOf<String, String>(
            "!cat" to "81",
            "e.age" to "18+,16+",
            "v.genre" to "Эротика",
            "v.genremanga" to "Яой,Юри,Этти,Эротика,Сёнэн-ай,Сёдзё-ай,Омегаверс,Бара,Мужская+беременность",
            "v.tags" to "ЛГБТ"
        )
        val wantsComics = MangaTypeFilter.COMICS in filter.types && MangaTypeFilter.MANGA !in filter.types
        val wantsManga = (MangaTypeFilter.MANGA in filter.types || MangaTypeFilter.MANHWA in filter.types || MangaTypeFilter.MANHUA in filter.types) &&
            MangaTypeFilter.COMICS !in filter.types
        when {
            wantsComics -> params["comicsormanga"] = "Comics"
            wantsManga -> params["comicsormanga"] = "Manga"
        }

        val segmentList = params.map { (k, v) -> "$k=$v" } + listOf("sort=rating", "order=desc")
        val pagePart = if (page > 1) "/page/$page/" else "/"
        val filterPath = "/f/${segmentList.joinToString("/")}$pagePart"

        val primaryItems = runCatching {
            parseCatalogDocument(fetchDocument(filterPath, isXhr = true))
        }.getOrElse { err ->
            if (err.message?.contains("проверку браузера", ignoreCase = true) == true) throw err
            emptyList()
        }
        if (primaryItems.isNotEmpty()) return primaryItems

        // Fallback to standard section listing if XHR filter path returned empty
        val fallbackPath = when {
            wantsComics -> if (page > 1) "/comics/page/$page/" else "/comics/"
            wantsManga -> if (page > 1) "/manga/page/$page/" else "/manga/"
            else -> if (page > 1) "/page/$page/" else "/"
        }
        return parseCatalogDocument(fetchDocument(fallbackPath, isXhr = false))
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
        val trimmed = query.trim()
        if (trimmed.length < 3) return getPopular(language, page, filter)
        val encoded = URLEncoder.encode(trimmed, "UTF-8").replace("+", "%20")
        val pagePart = if (page > 1) "/page/$page/" else "/"
        return parseCatalogDocument(fetchDocument("/search/$encoded$pagePart"))
    }

    private fun extractPostId(href: String): String? {
        val lastSeg = href.substringBefore("?").substringBefore("#").trimEnd('/').substringAfterLast('/')
        return lastSeg.substringBefore('-').toIntOrNull()?.toString()
    }

    private fun parseCatalogDocument(doc: Document): List<MangaItem> {
        return doc.select(".movie-item").mapNotNull { card ->
            val link = card.selectFirst("a.movie-title") ?: return@mapNotNull null
            val absHref = link.absUrl("href").ifBlank { link.attr("href") }
            val postId = extractPostId(absHref) ?: return@mapNotNull null
            val originalTitle = link.ownText().trim()
            val ruTitle = link.selectFirst("div")?.text()?.trim().orEmpty()
            val displayTitle = ruTitle.ifBlank { originalTitle }
            if (displayTitle.isBlank()) return@mapNotNull null

            val img = card.selectFirst(".movie-img img")
            val cover = (img?.absUrl("data-src")?.takeIf { it.isNotBlank() } ?: img?.absUrl("src").orEmpty())
                .replace("/thumbs/", "/")

            MangaItem(
                sourceId = info.id,
                sourceName = info.name,
                id = postId,
                title = displayTitle,
                altTitle = if (!originalTitle.equals(displayTitle, ignoreCase = true)) originalTitle else "",
                coverUrl = cover,
                language = MangaLanguage.RU,
                contentType = ContentType.MANGA,
                extraRef = absHref
            )
        }.distinctBy { it.id }
    }

    override suspend fun getMangaDetails(manga: MangaItem, language: MangaLanguage): MangaDetails {
        val doc = fetchDocument("/index.php?newsid=${manga.id}")

        val original = doc.selectFirst("h1")?.text()?.trim().orEmpty()
        val russian = doc.selectFirst("h2")?.text()?.trim().orEmpty()
        val displayTitle = russian.ifBlank { original }.ifBlank { manga.title }
        val altTitle = original.takeIf { it.isNotBlank() && !it.equals(displayTitle, ignoreCase = true) }
            ?: manga.altTitle

        val coverEl = doc.selectFirst(".m-img img, .fullmobhead img")
        val cover = (coverEl?.absUrl("data-src")?.takeIf { it.isNotBlank() } ?: coverEl?.absUrl("src").orEmpty())
            .replace("/thumbs/", "/")
            .ifBlank { manga.coverUrl }

        val description = doc.selectFirst(".m-desc, .full-text, [itemprop=description]")?.text()?.trim().orEmpty()
            .ifBlank { "Описание отсутствует." }

        val infoScope = doc.selectFirst(".fullmobhead, .m-info, .fmain, article") ?: doc
        val formats = infoScope.select("a[href*=/xfsearch/format], a[href*=/xfsearch/comicsormanga]").eachText()
        val titleType = formats.firstOrNull().orEmpty()
        val genreTags = infoScope.select(
            "a[href*=/xfsearch/genre], a[href*=/xfsearch/genremanga], a[href*=/xfsearch/tags], a[href*=/xfsearch/tag], a[href*=/xfsearch/theme]"
        ).eachText()
        val genres = (formats + genreTags)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(30)

        val status = infoScope.selectFirst("a[href*=/xfsearch/translatestatus], a[href*=/xfsearch/status]")
            ?.text()?.trim().orEmpty()

        val chapterRegex = Regex("""^(\d+)\.\s*гл\.\s*((\d+(?:\.\d+)?).*)$""")
        val chapters = doc.select(".linkstocomics a.forfastnavigation, .linkstocomics a.forfastnavigationALT")
            .mapNotNull { link ->
                val chHref = link.absUrl("href").ifBlank { link.attr("href") }
                val chId = extractPostId(chHref) ?: return@mapNotNull null
                val parts = link.text().trim().split(" - Перевод: ")
                val rawName = parts.firstOrNull().orEmpty().trim()
                val scanlator = parts.drop(1).joinToString(", ").trim()
                val m = chapterRegex.find(rawName)
                val vol = m?.groupValues?.getOrNull(1).orEmpty()
                val num = m?.groupValues?.getOrNull(3).orEmpty()
                    .ifBlank { Regex("([\\d.]+)").find(rawName)?.groupValues?.getOrNull(1).orEmpty() }
                val title = if (m != null) "Том $vol. Глава ${m.groupValues[2]}" else rawName
                ChapterItem(
                    sourceId = info.id,
                    mangaId = manga.id,
                    id = chId,
                    title = title,
                    number = num,
                    volume = vol,
                    language = MangaLanguage.RU,
                    contentType = ContentType.MANGA,
                    scanlator = scanlator
                )
            }
            .distinctBy { it.id }
            .reversed()

        return MangaDetails(
            manga = manga.copy(title = displayTitle, altTitle = altTitle, coverUrl = cover, status = status),
            description = description,
            status = status,
            titleType = titleType,
            genres = genres,
            chapters = chapters
        )
    }

    override suspend fun getChapterPages(chapter: ChapterItem): List<PageItem> {
        val doc = fetchDocument("/index.php?newsid=${chapter.id}")
        return doc.select("#comics img[data-src], #comics img[src]").mapIndexedNotNull { idx, img ->
            val src = img.absUrl("data-src").takeIf { it.isNotBlank() } ?: img.absUrl("src")
            if (src.isBlank()) null
            else PageItem(
                index = idx,
                imageUrl = src,
                referer = "$activeBaseUrl/"
            )
        }
    }
}
