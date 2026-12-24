package com.mangaflow.app.data.local

import com.google.gson.JsonArray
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
     * Maps MangaLib bookmark folder status ID / name to KomaDrift library category:
     * - 1 (Читаю) -> READING
     * - 2 (В планах) -> PLANNED
     * - 3 (Брошено) -> DROPPED
     * - 4 (Прочитано) -> COMPLETED
     * - 5 (Любимые) -> COMPLETED ("Прочитано")
     */
    fun mapMangaLibStatus(statusId: Int, folderName: String = ""): LibraryCategory {
        return when (statusId) {
            1 -> LibraryCategory.READING
            2 -> LibraryCategory.PLANNED
            3 -> LibraryCategory.DROPPED
            4 -> LibraryCategory.COMPLETED
            5 -> LibraryCategory.COMPLETED // Любимые -> Прочитано
            else -> {
                val lower = folderName.lowercase()
                when {
                    "любим" in lower || "избран" in lower || "favorit" in lower ||
                        "прочитан" in lower || "заверш" in lower || "completed" in lower -> LibraryCategory.COMPLETED
                    "брошен" in lower || "dropped" in lower -> LibraryCategory.DROPPED
                    "план" in lower || "отлож" in lower || "planned" in lower || "буду" in lower -> LibraryCategory.PLANNED
                    else -> LibraryCategory.READING
                }
            }
        }
    }

    private fun buildRequest(
        url: String,
        site: LibImportSite,
        bearerTokenOverride: String? = null
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Site-Id", site.siteId.toString())
            .header("Origin", site.baseUrl)
            .header("Referer", "${site.baseUrl}/")
            .header("Accept", "application/json")
            .get()
        if (!bearerTokenOverride.isNullOrBlank()) {
            builder.header("Authorization", "Bearer ${bearerTokenOverride.trim()}")
        }
        return builder.build()
    }

    suspend fun fetchAuthenticatedUser(
        client: OkHttpClient,
        bearerTokenOverride: String? = null
    ): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val req = buildRequest("$API_BASE/auth/me", LibImportSite.MANGALIB, bearerTokenOverride)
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
            onProgress("Загрузка папок ${site.sourceName}...")
            val folderNames = fetchFolderNames(client, userId, site)

            var page = 1
            val maxPages = 200
            while (page <= maxPages) {
                onProgress("${site.sourceName}: страница $page (найдено ${collected.size})...")
                val url = "$API_BASE/bookmarks?user_id=$userId&status=0&page=$page"
                val req = buildRequest(url, site)

                val pageBody = client.newCall(req).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        throw IOException("Нет доступа к закладкам. Попробуйте заново войти в аккаунт MangaLib.")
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
}
