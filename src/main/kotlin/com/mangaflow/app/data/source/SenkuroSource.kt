package com.mangaflow.app.data.source

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class SenkuroSource(
    private val client: OkHttpClient
) : MangaSource {

    override val info = SourceInfo(
        id = "senkuro",
        name = "Senkuro",
        baseUrl = "https://senkuro.me",
        loginUrl = "https://senkuro.me/signin",
        languages = setOf(MangaLanguage.RU),
        contentType = ContentType.MANGA,
        supportsTokenAuth = true,
        description = "Senkuro.me — современная база манги, манхвы и маньхуа (GraphQL API)"
    )

    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val apiUrl = "https://api.senkuro.me/graphql"

    override fun cookieDomains(): List<String> = listOf(
        "https://senkuro.me",
        "https://api.senkuro.me"
    )

    private suspend fun executeGraphQL(
        operationName: String,
        query: String,
        variables: Map<String, Any?>
    ): JsonObject = withContext(Dispatchers.IO) {
        val payload = gson.toJson(
            mapOf(
                "operationName" to operationName,
                "query" to query,
                "variables" to variables
            )
        )
        val req = Request.Builder()
            .url(apiUrl)
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("App-Id", "4026531840100")
            .header("App-Version", "060626")
            .header("Origin", "https://senkuro.me")
            .header("Referer", "https://senkuro.me/")
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Senkuro HTTP ${resp.code}")
            }
            val root = JsonParser.parseString(body).asJsonObject
            val data = root.obj("data")
            if (data != null) return@withContext data
            val errMsg = root.getAsJsonArray("errors")
                ?.firstOrNull()?.asJsonObject?.str("message")
                .orEmpty()
            throw IOException(errMsg.ifBlank { "Пустой ответ от Senkuro API" })
        }
    }

    override suspend fun getPopular(language: MangaLanguage, page: Int): List<MangaItem> =
        getPopular(language, page, CatalogFilter())

    override suspend fun getPopular(
        language: MangaLanguage,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        return queryCatalog(query = null, page = page, filter = filter)
    }

    override suspend fun search(query: String, language: MangaLanguage, page: Int): List<MangaItem> =
        search(query, language, page, CatalogFilter())

    override suspend fun search(
        query: String,
        language: MangaLanguage,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        return queryCatalog(query = query.trim().ifBlank { null }, page = page, filter = filter)
    }

    private suspend fun queryCatalog(
        query: String?,
        page: Int,
        filter: CatalogFilter
    ): List<MangaItem> {
        val offset = ((page - 1).coerceAtLeast(0)) * PAGE_SIZE
        val variables = mutableMapOf<String, Any?>(
            "query" to query,
            "orderBy" to mapOf("direction" to "DESC", "field" to "POPULARITY_SCORE"),
            "offset" to offset
        )

        fun mapType(t: MangaTypeFilter): String = when (t) {
            MangaTypeFilter.MANGA -> "MANGA"
            MangaTypeFilter.MANHWA -> "MANHWA"
            MangaTypeFilter.MANHUA -> "MANHUA"
            MangaTypeFilter.COMICS -> "COMICS"
            MangaTypeFilter.OEL -> "OEL_MANGA"
            MangaTypeFilter.RUMANGA -> "RU_MANGA"
        }
        val mappedIncludeTypes = filter.types.map(::mapType)
        val mappedExcludeTypes = filter.excludedTypes.map(::mapType)
        if (mappedIncludeTypes.isNotEmpty() || mappedExcludeTypes.isNotEmpty()) {
            variables["type"] = mapOf("include" to mappedIncludeTypes, "exclude" to mappedExcludeTypes)
        }

        val data = executeGraphQL(
            operationName = "searchTachiyomiManga",
            query = SEARCH_QUERY,
            variables = variables
        )
        val mangas = data.obj("mangaTachiyomiSearch")?.getAsJsonArray("mangas") ?: return emptyList()
        return mangas.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            parseSearchItem(el.asJsonObject)
        }
    }

    private fun parseSearchItem(obj: JsonObject): MangaItem? {
        val id = obj.str("id")
        val slug = obj.str("slug")
        if (id.isBlank()) return null

        val titles = obj.getAsJsonArray("titles")
        val ruTitle = findLocalizedText(titles, "RU")
        val enTitle = findLocalizedText(titles, "EN")
        val origName = obj.obj("originalName")?.str("content").orEmpty()
        val anyTitle = titles?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.str("content").orEmpty()

        val displayTitle = ruTitle.ifBlank { enTitle.ifBlank { origName.ifBlank { anyTitle } } }
        if (displayTitle.isBlank()) return null

        val altParts = linkedSetOf<String>()
        if (origName.isNotBlank() && !origName.equals(displayTitle, ignoreCase = true)) altParts.add(origName)
        if (enTitle.isNotBlank() && !enTitle.equals(displayTitle, ignoreCase = true)) altParts.add(enTitle)
        obj.getAsJsonArray("alternativeNames")?.forEach { altEl ->
            if (altEl.isJsonObject) {
                val c = altEl.asJsonObject.str("content").trim()
                if (c.isNotBlank() && !c.equals(displayTitle, ignoreCase = true)) altParts.add(c)
            }
        }

        val coverUrl = obj.obj("cover")?.obj("original")?.str("url").orEmpty()
        return MangaItem(
            sourceId = info.id,
            sourceName = info.name,
            id = id,
            title = displayTitle,
            altTitle = altParts.take(3).joinToString(" / "),
            coverUrl = coverUrl,
            language = MangaLanguage.RU,
            contentType = ContentType.MANGA,
            extraRef = slug
        )
    }

    override suspend fun getMangaDetails(manga: MangaItem, language: MangaLanguage): MangaDetails {
        val infoData = executeGraphQL(
            operationName = "fetchTachiyomiManga",
            query = DETAILS_QUERY,
            variables = mapOf("mangaId" to manga.id)
        )
        val detailObj = infoData.obj("mangaTachiyomiInfo")

        val updatedManga = if (detailObj != null) {
            val parsed = parseSearchItem(detailObj)
            if (parsed != null) {
                manga.copy(
                    title = parsed.title.ifBlank { manga.title },
                    altTitle = parsed.altTitle.ifBlank { manga.altTitle },
                    coverUrl = parsed.coverUrl.ifBlank { manga.coverUrl },
                    extraRef = parsed.extraRef.ifBlank { manga.extraRef }
                )
            } else manga
        } else manga

        val localizations = detailObj?.getAsJsonArray("localizations")
        val description = findLocalizedDesc(localizations, "RU")
            .ifBlank { findLocalizedDesc(localizations, "EN") }
            .ifBlank { "Описание отсутствует." }

        val author = detailObj?.getAsJsonArray("mainStaff")
            ?.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                el.asJsonObject.obj("person")?.str("name")?.takeIf { it.isNotBlank() }
            }
            ?.distinct()
            ?.joinToString(", ")
            .orEmpty()

        val status = when (detailObj?.str("status")) {
            "FINISHED" -> "Завершён"
            "ONGOING" -> "Онгоинг"
            "ANNOUNCE" -> "Анонс"
            "HIATUS" -> "Приостановлен"
            "CANCELLED" -> "Отменён"
            else -> manga.status
        }

        val titleType = when (detailObj?.str("type")?.uppercase()) {
            "MANHWA" -> "Манхва"
            "MANHUA" -> "Маньхуа"
            "MANGA" -> "Манга"
            "COMICS" -> "Комикс"
            "OEL_MANGA" -> "OEL-манга"
            "RU_MANGA" -> "Руманга"
            else -> ""
        }

        val genres = buildList {
            if (titleType.isNotBlank()) add(titleType)
            detailObj?.getAsJsonArray("labels")
                ?.mapNotNull { el ->
                    if (!el.isJsonObject) return@mapNotNull null
                    val lTitles = el.asJsonObject.getAsJsonArray("titles")
                    findLocalizedText(lTitles, "RU")
                        .ifBlank { findLocalizedText(lTitles, "EN") }
                        .ifBlank { el.asJsonObject.str("slug") }
                        .takeIf { it.isNotBlank() }
                }
                ?.let { addAll(it) }
        }.distinct()

        val chaptersData = executeGraphQL(
            operationName = "fetchTachiyomiChapters",
            query = CHAPTERS_QUERY,
            variables = mapOf("mangaId" to manga.id)
        )
        val chObj = chaptersData.obj("mangaTachiyomiChapters")
        val teamMap = mutableMapOf<String, String>()
        chObj?.getAsJsonArray("teams")?.forEach { el ->
            if (el.isJsonObject) {
                val t = el.asJsonObject
                val tid = t.str("id")
                val tname = t.str("name")
                if (tid.isNotBlank() && tname.isNotBlank()) teamMap[tid] = tname
            }
        }

        val chapters = chObj?.getAsJsonArray("chapters")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val c = el.asJsonObject
            val chId = c.str("id")
            if (chId.isBlank()) return@mapNotNull null
            val num = c.str("number")
            val vol = c.str("volume")
            val name = c.str("name")
            val date = c.str("createdAt").take(10)
            val scanlator = c.getAsJsonArray("teamIds")
                ?.mapNotNull { tidEl -> teamMap[tidEl.asString] }
                ?.joinToString(", ")
                .orEmpty()
            ChapterItem(
                sourceId = info.id,
                mangaId = manga.id,
                id = chId,
                title = name,
                number = num,
                volume = vol,
                language = MangaLanguage.RU,
                contentType = ContentType.MANGA,
                scanlator = scanlator,
                date = date,
                extraRef = c.str("slug")
            )
        }.orEmpty()

        return MangaDetails(
            manga = updatedManga,
            description = description,
            author = author,
            status = status,
            titleType = titleType,
            genres = genres,
            chapters = chapters
        )
    }

    override suspend fun getChapterPages(chapter: ChapterItem): List<PageItem> {
        val data = executeGraphQL(
            operationName = "fetchTachiyomiChapterPages",
            query = PAGES_QUERY,
            variables = mapOf(
                "mangaId" to chapter.mangaId,
                "chapterId" to chapter.id
            )
        )
        val pages = data.obj("mangaTachiyomiChapterPages")?.getAsJsonArray("pages") ?: return emptyList()
        return pages.mapIndexedNotNull { idx, el ->
            if (!el.isJsonObject) return@mapIndexedNotNull null
            val url = el.asJsonObject.str("url")
            if (url.isBlank()) null
            else PageItem(index = idx, imageUrl = url, referer = "https://senkuro.me/")
        }
    }

    private fun findLocalizedText(arr: JsonArray?, lang: String): String {
        if (arr == null) return ""
        for (el in arr) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            if (o.str("lang").equals(lang, ignoreCase = true)) {
                val c = o.str("content").trim()
                if (c.isNotBlank()) return c
            }
        }
        return ""
    }

    private fun findLocalizedDesc(arr: JsonArray?, lang: String): String {
        if (arr == null) return ""
        for (el in arr) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            if (o.str("lang").equals(lang, ignoreCase = true)) {
                val d = o.str("description").trim()
                if (d.isNotBlank()) return d
            }
        }
        return ""
    }

    companion object {
        private const val PAGE_SIZE = 10

        private const val SEARCH_QUERY = """
            query searchTachiyomiManga(
              ${'$'}query: String,
              ${'$'}type: MangaTachiyomiSearchTypeFilter,
              ${'$'}orderBy: MangaTachiyomiOrder,
              ${'$'}offset: Int
            ) {
              mangaTachiyomiSearch(
                query: ${'$'}query,
                type: ${'$'}type,
                orderBy: ${'$'}orderBy,
                offset: ${'$'}offset
              ) {
                mangas {
                  id
                  slug
                  originalName { lang content }
                  titles { lang content }
                  alternativeNames { lang content }
                  cover { original { url } }
                }
              }
            }
        """

        private const val DETAILS_QUERY = """
            query fetchTachiyomiManga(${'$'}mangaId: ID!) {
              mangaTachiyomiInfo(mangaId: ${'$'}mangaId) {
                id
                slug
                originalName { lang content }
                titles { lang content }
                alternativeNames { lang content }
                localizations { lang description }
                type
                status
                labels {
                  slug
                  titles { lang content }
                }
                cover { original { url } }
                mainStaff {
                  roles
                  person { name }
                }
              }
            }
        """

        private const val CHAPTERS_QUERY = """
            query fetchTachiyomiChapters(${'$'}mangaId: ID!) {
              mangaTachiyomiChapters(mangaId: ${'$'}mangaId) {
                message
                chapters {
                  id
                  slug
                  branchId
                  name
                  teamIds
                  number
                  volume
                  createdAt
                }
                teams {
                  id
                  slug
                  name
                }
              }
            }
        """

        private const val PAGES_QUERY = """
            query fetchTachiyomiChapterPages(${'$'}mangaId: ID!, ${'$'}chapterId: ID!) {
              mangaTachiyomiChapterPages(mangaId: ${'$'}mangaId, chapterId: ${'$'}chapterId) {
                pages { url }
              }
            }
        """
    }
}
