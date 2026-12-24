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
 * WebOfComics (https://webofcomics.com) comics & manga source.
 * Uses standard HTML/DLE catalog endpoints and user session cookies when browser verification is active.
 */
class WebOfComicsSource(
    private val client: OkHttpClient
) : MangaSource {

    override val info = SourceInfo(
        id = "webofcomics",
        name = "WebOfComics",
        baseUrl = "https://webofcomics.com",
        loginUrl = "https://webofcomics.com/",
        languages = setOf(MangaLanguage.RU),
        contentType = ContentType.MANGA,
        description = "WebOfComics.com — комиксы и манга на русском"
    )

    override fun cookieDomains(): List<String> = listOf(
        "https://webofcomics.com",
        "https://img.webofcomics.com",
        "https://imgreserve.webofcomics.com"
    )

    private suspend fun fetchDocument(url: String, isXhr: Boolean = false): Document = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("Referer", "${info.baseUrl}/")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
        if (isXhr) {
            builder.header("X-Requested-With", "XMLHttpRequest")
        }
        client.newCall(builder.build()).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            val html = resp.body?.string().orEmpty()
            val isBrowserGate = html.contains("/antibot8/") ||
                (html.contains("id=\"content\">Loading...</div>") && !html.contains("movie-item") && !html.contains("linkstocomics"))
            if (isBrowserGate) {
                throw IOException(
                    "WebOfComics требует проверку браузера. Откройте Меню → Аккаунты → WebOfComics → Войти, чтобы пройти проверку в окне браузера."
                )
            }
            if (!resp.isSuccessful) {
                throw IOException("WebOfComics HTTP ${resp.code}")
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
        if (language == MangaLanguage.EN) return emptyList()
        val parts = mutableListOf("!cat=81", "e.age=18+,16+")
        val wantsComics = MangaTypeFilter.COMICS in filter.types && MangaTypeFilter.MANGA !in filter.types
        val wantsManga = (MangaTypeFilter.MANGA in filter.types || MangaTypeFilter.MANHWA in filter.types || MangaTypeFilter.MANHUA in filter.types) &&
            MangaTypeFilter.COMICS !in filter.types
        when {
            wantsComics -> parts.add("comicsormanga=Comics")
            wantsManga -> parts.add("comicsormanga=Manga")
        }
        parts.add("sort=rating")
        parts.add("order=desc")
        val pagePart = if (page > 1) "/page/$page/" else "/"
        val url = "${info.baseUrl}/f/${parts.joinToString("/")}$pagePart"
        return parseCatalogDocument(fetchDocument(url, isXhr = true))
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
        val url = "${info.baseUrl}/search/$encoded$pagePart"
        return parseCatalogDocument(fetchDocument(url))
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
        val url = "${info.baseUrl}/index.php?newsid=${manga.id}"
        val doc = fetchDocument(url)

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

        val genres = doc.select(".mi-item a[href*=/xfsearch/genre], .fullmobhead a[href*=/xfsearch/genre]")
            .eachText()
            .distinct()

        val status = doc.selectFirst(".mi-item a[href*=/xfsearch/translatestatus], .mi-item a[href*=/xfsearch/status]")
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
            genres = genres,
            chapters = chapters
        )
    }

    override suspend fun getChapterPages(chapter: ChapterItem): List<PageItem> {
        val url = "${info.baseUrl}/index.php?newsid=${chapter.id}"
        val doc = fetchDocument(url)
        return doc.select("#comics img[data-src], #comics img[src]").mapIndexedNotNull { idx, img ->
            val src = img.absUrl("data-src").takeIf { it.isNotBlank() } ?: img.absUrl("src")
            if (src.isBlank()) null
            else PageItem(
                index = idx,
                imageUrl = src,
                referer = "${info.baseUrl}/"
            )
        }
    }
}
