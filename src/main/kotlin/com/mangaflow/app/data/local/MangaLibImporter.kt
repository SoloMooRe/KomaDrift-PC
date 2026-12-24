package com.mangaflow.app.data.local

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.source.obj
import com.mangaflow.app.data.source.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

enum class LibImportSite(
    val siteId: Int,
    val sourceId: String,
    val sourceName: String,
    val baseUrl: String,
    val contentType: ContentType
) {
    MANGALIB(1, "mangalib", "MangaLib", "https://mangalib.me", ContentType.MANGA),
    RANOBELIB(3, "ranobelib", "RanobeLib", "https://ranobelib.me", ContentType.RANOBE),
    HENTAILIB(4, "hentailib", "HentaiLib", "https://hentailib.me", ContentType.MANGA),
    SLASHLIB(2, "slashlib", "SlashLib", "https://slashlib.me", ContentType.MANGA);

    companion object {
        fun fromSiteId(id: Int): LibImportSite = entries.firstOrNull { it.siteId == id } ?: MANGALIB
    }
}

data class LibraryImportSummary(
    val added: Int,
    val updated: Int,
    val skipped: Int,
    val profileLabel: String = ""
) {
    val totalProcessed: Int get() = added + updated + skipped
}

object MangaLibImporter {
    private const val API_BASE = "https://api.cdnlibs.org/api"

    /**
     * Extracts numeric MangaLib user ID from a raw ID ("12345") or profile URL
     * (e.g. "https://mangalib.me/ru/user/12345", "https://lib.social/user/12345?tab=bookmarks").
     */
    fun parseUserIdFromInput(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (Regex("^\\d+$").matches(trimmed)) return trimmed
        val userMatch = Regex("/user/(\\d+)", RegexOption.IGNORE_CASE).find(trimmed)
        if (userMatch != null) return userMatch.groupValues[1]
        val queryMatch = Regex("user_id=(\\d+)", RegexOption.IGNORE_CASE).find(trimmed)
        if (queryMatch != null) return queryMatch.groupValues[1]
        return null
    }

    fun mapMangaLibStatus(statusId: Int, folderName: String = ""): LibraryCategory {
        return when (statusId) {
            1 -> LibraryCategory.READING
            2 -> LibraryCategory.PLANNED
            3 -> LibraryCategory.DROPPED
            4 -> LibraryCategory.COMPLETED
            5 -> LibraryCategory.READING // Любимые
            else -> {
                val lower = folderName.lowercase()
                when {
                    "прочитан" in lower || "заверш" in lower || "completed" in lower -> LibraryCategory.COMPLETED
                    "брошен" in lower || "dropped" in lower -> LibraryCategory.DROPPED
                    "план" in lower || "отлож" in lower || "planned" in lower || "буду" in lower -> LibraryCategory.PLANNED
                    else -> LibraryCategory.READING
                }
            }
        }
    }

    private fun buildRequest(url: String, site: LibImportSite): Request {
        return Request.Builder()
            .url(url)
            .header("Site-Id", site.siteId.toString())
            .header("Origin", site.baseUrl)
            .header("Referer", "${site.baseUrl}/")
            .header("Accept", "application/json")
            .get()
            .build()
    }

    suspend fun fetchAuthenticatedUser(client: OkHttpClient): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val req = buildRequest("$API_BASE/auth/me", LibImportSite.MANGALIB)
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                val data = JsonParser.parseString(body).asJsonObject.obj("data") ?: return@withContext null
                val id = data.get("id")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
                val username = data.str("username").ifBlank { "ID $id" }
                if (id.isNotBlank()) id to username else null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchProfileUsername(client: OkHttpClient, userId: String): String? = withContext(Dispatchers.IO) {
        try {
            val req = buildRequest("$API_BASE/user/$userId", LibImportSite.MANGALIB)
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                val data = JsonParser.parseString(body).asJsonObject.obj("data") ?: return@withContext null
                data.str("username").takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchFolderNames(client: OkHttpClient, userId: String, site: LibImportSite): Map<Int, String> =
        withContext(Dispatchers.IO) {
            try {
                val req = buildRequest("$API_BASE/bookmarks/folder/$userId", site)
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyMap()
                    val body = resp.body?.string().orEmpty()
                    val arr = JsonParser.parseString(body).asJsonObject.getAsJsonArray("data")
                        ?: return@withContext emptyMap()
                    val map = mutableMapOf<Int, String>()
                    arr.forEach { el ->
                        if (el.isJsonObject) {
                            val o = el.asJsonObject
                            val id = o.get("id")?.takeIf { !it.isJsonNull }?.asInt
                            val name = o.str("name")
                            if (id != null && name.isNotBlank()) map[id] = name
                        }
                    }
                    map
                }
            } catch (_: Exception) {
                emptyMap()
            }
        }

    suspend fun fetchBookmarksFromMangaLib(
        client: OkHttpClient,
        userId: String,
        sites: Set<LibImportSite>,
        onProgress: (String) -> Unit = {}
    ): List<LibraryMangaEntity> = withContext(Dispatchers.IO) {
        val activeSites = sites.ifEmpty { setOf(LibImportSite.MANGALIB) }
        val collected = LinkedHashMap<String, LibraryMangaEntity>()

        for (site in activeSites) {
            onProgress("Загрузка списка папок ${site.sourceName}...")
            val folderNames = fetchFolderNames(client, userId, site)

            var page = 1
            val maxPages = 200
            while (page <= maxPages) {
                onProgress("${site.sourceName}: страница $page (найдено ${collected.size})...")
                val url = "$API_BASE/bookmarks?user_id=$userId&status=0&page=$page"
                val req = buildRequest(url, site)

                val pageBody = client.newCall(req).execute().use { resp ->
                    if (resp.code == 403) {
                        throw IOException("Закладки пользователя закрыты настройками приватности. Войдите в аккаунт MangaLib в Меню → Аккаунты или откройте список в профиле.")
                    }
                    if (resp.code == 404) {
                        throw IOException("Пользователь с ID $userId не найден на ${site.sourceName}.")
                    }
                    if (!resp.isSuccessful) {
                        throw IOException("${site.sourceName} вернул HTTP ${resp.code}")
                    }
                    resp.body?.string().orEmpty()
                }

                val root = JsonParser.parseString(pageBody).asJsonObject
                val dataArr = root.getAsJsonArray("data")
                if (dataArr == null || dataArr.size() == 0) break

                val parsedOnPage = parseMangaLibBookmarkArray(dataArr, site, folderNames)
                parsedOnPage.forEach { entity ->
                    collected.putIfAbsent(entity.uniqueKey, entity)
                }

                val meta = root.obj("meta")
                val links = root.obj("links")
                val hasNextFromMeta = meta?.get("next_page_url")?.let { el ->
                    when {
                        el.isJsonNull -> false
                        el.isJsonPrimitive && el.asJsonPrimitive.isBoolean -> el.asBoolean
                        el.isJsonPrimitive && el.asJsonPrimitive.isString -> el.asString.isNotBlank()
                        else -> false
                    }
                }
                val hasNextFromLinks = links?.get("next")?.let { !it.isJsonNull && it.asString.isNotBlank() } == true
                val hasNext = hasNextFromMeta ?: hasNextFromLinks
                if (!hasNext) break

                page++
                delay(120L)
            }
        }

        collected.values.toList()
    }

    fun parseMangaLibBookmarkArray(
        dataArr: JsonArray,
        defaultSite: LibImportSite = LibImportSite.MANGALIB,
        folderNames: Map<Int, String> = emptyMap()
    ): List<LibraryMangaEntity> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<LibraryMangaEntity>()

        for (el in dataArr) {
            if (!el.isJsonObject) continue
            val row = el.asJsonObject
            val media = row.obj("media") ?: row

            val slugUrl = media.str("slug_url").ifBlank { media.str("slug") }
            if (slugUrl.isBlank()) continue

            val rusName = media.str("rus_name")
            val name = media.str("name")
            val engName = media.str("eng_name")
            val displayTitle = rusName.ifBlank { name.ifBlank { engName } }
            if (displayTitle.isBlank()) continue

            val altTitle = engName.ifBlank { if (!name.equals(displayTitle, ignoreCase = true)) name else "" }

            val coverObj = media.obj("cover")
            val coverUrl = coverObj?.str("default")?.ifBlank {
                coverObj.str("md").ifBlank { coverObj.str("thumbnail") }
            }.orEmpty().ifBlank { media.str("coverUrl") }

            val siteId = media.get("site")?.takeIf { !it.isJsonNull }?.asInt ?: defaultSite.siteId
            val resolvedSite = LibImportSite.fromSiteId(siteId)
            val statusId = row.get("status")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asInt ?: 1
            val folderName = folderNames[statusId].orEmpty()
            val category = mapMangaLibStatus(statusId, folderName)
            val mangaStatus = media.obj("status")?.str("label").orEmpty()
            val uniqueKey = "${resolvedSite.sourceId}::$slugUrl"

            result.add(
                LibraryMangaEntity(
                    uniqueKey = uniqueKey,
                    sourceId = resolvedSite.sourceId,
                    sourceName = resolvedSite.sourceName,
                    mangaId = slugUrl,
                    title = displayTitle,
                    altTitle = altTitle,
                    coverUrl = coverUrl,
                    languageCode = MangaLanguage.RU.code,
                    contentTypeKey = resolvedSite.contentType.key,
                    categoryKey = category.key,
                    status = mangaStatus,
                    extraRef = slugUrl,
                    inLibrary = true,
                    addedAt = now
                )
            )
        }
        return result
    }

    /**
     * Parses a JSON file exported from either KomaDrift PC or MangaLib/Lib.Social bookmarks.
     */
    fun parseJsonFile(rawJson: String): List<LibraryMangaEntity> {
        val trimmed = rawJson.trim().removePrefix("\uFEFF")
        if (trimmed.isBlank()) return emptyList()
        val parsed = JsonParser.parseString(trimmed)

        if (parsed.isJsonArray) {
            return parseMangaLibBookmarkArray(parsed.asJsonArray)
        }
        if (!parsed.isJsonObject) return emptyList()
        val root = parsed.asJsonObject

        // 1. KomaDrift PC export envelope: { "app": "KomaDrift PC", "titles": [...] }
        val titlesArr = root.getAsJsonArray("titles")
        if (titlesArr != null) {
            val now = System.currentTimeMillis()
            return titlesArr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val o = el.asJsonObject
                val sourceId = o.str("sourceId").ifBlank { "mangalib" }
                val sourceName = o.str("sourceName").ifBlank { "MangaLib" }
                val id = o.str("id").ifBlank { o.str("slug_url") }
                val title = o.str("title").ifBlank { o.str("rus_name") }
                if (id.isBlank() || title.isBlank()) return@mapNotNull null

                val catKey = o.str("categoryKey").takeIf { it.isNotBlank() }
                    ?: mapCategoryLabel(o.str("category")).key
                val contentTypeKey = if (o.str("contentType").contains("ранобэ", ignoreCase = true) ||
                    sourceId in setOf("ranobelib", "librebook", "selflib", "freewebnovel", "novelbin")
                ) {
                    ContentType.RANOBE.key
                } else {
                    ContentType.MANGA.key
                }
                val genres = o.getAsJsonArray("genres")?.mapNotNull { it.asString.takeIf(String::isNotBlank) }
                    ?.joinToString(",").orEmpty()

                LibraryMangaEntity(
                    uniqueKey = "$sourceId::$id",
                    sourceId = sourceId,
                    sourceName = sourceName,
                    mangaId = id,
                    title = title,
                    altTitle = o.str("altTitle"),
                    coverUrl = o.str("coverUrl"),
                    languageCode = o.str("language").ifBlank { MangaLanguage.RU.code },
                    contentTypeKey = contentTypeKey,
                    categoryKey = catKey,
                    author = o.str("author"),
                    status = o.str("status"),
                    genresCsv = genres,
                    extraRef = id,
                    inLibrary = true,
                    addedAt = now,
                    lastReadChapterTitle = o.str("lastReadChapter").takeIf { it.isNotBlank() }
                )
            }
        }

        // 2. MangaLib API response format: { "data": [ ... ] } or { "bookmarks": [ ... ] }
        val dataArr = root.getAsJsonArray("data") ?: root.getAsJsonArray("bookmarks")
        if (dataArr != null) {
            return parseMangaLibBookmarkArray(dataArr)
        }

        return emptyList()
    }

    private fun mapCategoryLabel(label: String): LibraryCategory {
        val lower = label.lowercase()
        return when {
            "читаю" in lower || "reading" in lower -> LibraryCategory.READING
            "прочитан" in lower || "completed" in lower -> LibraryCategory.COMPLETED
            "брошен" in lower || "dropped" in lower -> LibraryCategory.DROPPED
            else -> LibraryCategory.PLANNED
        }
    }
}
