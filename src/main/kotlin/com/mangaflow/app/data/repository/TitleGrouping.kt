package com.mangaflow.app.data.repository

import com.mangaflow.app.data.local.LibraryMangaEntity
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaItem

/**
 * Groups catalog items across multiple sources by original / normalized title
 * when more than one source is active.
 */
object TitleGrouping {
    private val bracketNoise = Regex("\\([^)]*\\)|\\[[^]]*]|\\{[^}]*}")
    private val nonWord = Regex("[^\\p{L}\\p{Nd}\\s]")
    private val multiSpace = Regex("\\s+")
    private val numericPrefix = Regex("^\\d+[-_]+")

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val stripped = bracketNoise.replace(raw, " ")
            .lowercase()
            .replace('ё', 'е')
            .replace("'", "")
            .replace("’", "")
            .replace("`", "")
        return nonWord.replace(stripped, " ")
            .replace(multiSpace, " ")
            .trim()
    }

    fun extractKeys(item: MangaItem): Set<String> {
        val keys = linkedSetOf<String>()

        fun addSplit(raw: String) {
            if (raw.isBlank()) return
            raw.split("/", "|", ";", "\n").forEach { part ->
                val norm = normalize(part)
                if (norm.length >= 3) keys.add(norm)
            }
        }

        // Primary: original / alternative titles
        addSplit(item.altTitle)
        // Secondary: display title
        addSplit(item.title)

        // Tertiary: readable English slug from extraRef or id (e.g. "7965--chainsaw-man" -> "chainsaw man")
        val slugCandidate = item.extraRef.ifBlank { item.id }
            .substringAfterLast('/')
            .removeSuffix(".html")
            .replace(numericPrefix, "")
        if (slugCandidate.any { it in 'a'..'z' || it in 'A'..'Z' } && slugCandidate.length >= 4) {
            // Skip base64-like IDs or UUIDs
            val looksLikeUuid = Regex("^[0-9a-f-]{24,}$", RegexOption.IGNORE_CASE).matches(slugCandidate)
            val looksLikeBase64 = !slugCandidate.contains('-') && !slugCandidate.contains('_') && slugCandidate.length >= 16
            if (!looksLikeUuid && !looksLikeBase64) {
                val slugNorm = normalize(slugCandidate.replace('-', ' ').replace('_', ' '))
                if (slugNorm.length >= 4 && slugNorm.count { it == ' ' } >= 1) {
                    keys.add(slugNorm)
                }
            }
        }

        return keys
    }

    fun titlesMatch(a: MangaItem, b: MangaItem): Boolean {
        val keysA = extractKeys(a)
        val keysB = extractKeys(b)
        if (keysA.isEmpty() || keysB.isEmpty()) return false
        if (keysA.any { it in keysB }) return true

        // Fallback: exact containment for very close original titles (e.g. "Solo Leveling" vs "Solo Leveling Manhwa")
        val origA = normalize(a.altTitle.substringBefore("/").substringBefore("|"))
        val origB = normalize(b.altTitle.substringBefore("/").substringBefore("|"))
        if (origA.length >= 5 && origB.length >= 5 && origA == origB) return true
        return false
    }

    fun primarySearchTerm(item: MangaItem): String {
        val orig = item.altTitle
            .split("/", "|", ";")
            .map { it.trim() }
            .firstOrNull { it.length >= 3 }
        return orig ?: item.title
    }

    /**
     * Groups [items] from multiple sites by shared original/normalized titles using Union-Find.
     * Items from the same site are never collapsed into each other unless identical uniqueKey.
     */
    fun groupByOriginalTitle(items: List<MangaItem>): List<MangaItem> {
        val uniqueItems = items.distinctBy { it.uniqueKey }
        if (uniqueItems.size <= 1) return uniqueItems

        val n = uniqueItems.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                if (ra < rb) parent[rb] = ra else parent[ra] = rb
            }
        }

        val keyToFirstIdx = HashMap<String, MutableList<Int>>()
        for (i in 0 until n) {
            val keys = extractKeys(uniqueItems[i])
            for (k in keys) {
                val bucket = keyToFirstIdx.getOrPut(k) { mutableListOf() }
                for (prevIdx in bucket) {
                    if (uniqueItems[prevIdx].sourceId != uniqueItems[i].sourceId) {
                        union(prevIdx, i)
                        break
                    }
                }
                bucket.add(i)
            }
        }

        val clusters = LinkedHashMap<Int, MutableList<MangaItem>>()
        for (i in 0 until n) {
            val root = find(i)
            clusters.getOrPut(root) { mutableListOf() }.add(uniqueItems[i])
        }

        return clusters.values.map { members ->
            val distinctPerSource = members.distinctBy { it.sourceId }
            val primary = pickBestRepresentative(distinctPerSource)
            val bestAlt = primary.altTitle.ifBlank {
                distinctPerSource.firstNotNullOfOrNull { it.altTitle.takeIf { s -> s.isNotBlank() } }.orEmpty()
            }
            val bestCover = primary.coverUrl.ifBlank {
                distinctPerSource.firstNotNullOfOrNull { it.coverUrl.takeIf { s -> s.isNotBlank() } }.orEmpty()
            }
            val bestRating = primary.rating.ifBlank {
                distinctPerSource.firstNotNullOfOrNull { it.rating.takeIf { s -> s.isNotBlank() } }.orEmpty()
            }
            primary.copy(
                altTitle = bestAlt,
                coverUrl = bestCover,
                rating = bestRating,
                groupedSources = distinctPerSource
            )
        }
    }

    private fun pickBestRepresentative(members: List<MangaItem>): MangaItem {
        return members.maxByOrNull { m ->
            var score = 0
            if (m.coverUrl.isNotBlank()) score += 4
            if (m.title.any { it in '\u0400'..'\u04FF' }) score += 3 // Prefer Russian title if available
            if (m.altTitle.isNotBlank()) score += 2
            if (m.rating.isNotBlank()) score += 1
            score
        } ?: members.first()
    }
}

/**
 * Fast O(1) lookup index matching catalog / search items against the user's Library
 * by exact uniqueKey OR normalized original/alternative title across different sites.
 */
class LibraryStatusIndex(libraryEntries: List<LibraryMangaEntity>) {
    private val byUniqueKey = HashMap<String, LibraryCategory>()
    private val byTitleKey = HashMap<String, LibraryCategory>()

    init {
        val priority = mapOf(
            LibraryCategory.READING to 4,
            LibraryCategory.COMPLETED to 3,
            LibraryCategory.PLANNED to 2,
            LibraryCategory.DROPPED to 1
        )
        fun putWithPriority(map: HashMap<String, LibraryCategory>, key: String, cat: LibraryCategory) {
            val prev = map[key]
            if (prev == null || (priority[cat] ?: 0) > (priority[prev] ?: 0)) {
                map[key] = cat
            }
        }

        libraryEntries.filter { it.inLibrary }.forEach { entity ->
            val cat = entity.category
            byUniqueKey[entity.uniqueKey] = cat
            val keys = TitleGrouping.extractKeys(entity.toMangaItem())
            keys.forEach { k -> putWithPriority(byTitleKey, k, cat) }
        }
    }

    fun findCategory(item: MangaItem): LibraryCategory? {
        byUniqueKey[item.uniqueKey]?.let { return it }
        item.groupedSources.forEach { member ->
            byUniqueKey[member.uniqueKey]?.let { return it }
        }
        for (k in TitleGrouping.extractKeys(item)) {
            byTitleKey[k]?.let { return it }
        }
        for (member in item.groupedSources) {
            for (k in TitleGrouping.extractKeys(member)) {
                byTitleKey[k]?.let { return it }
            }
        }
        return null
    }
}
