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

    /**
     * Merges library entries sharing the same normalized original title across different sites
     * into a single unified card so there are never duplicate entries for the same work.
     */
    fun deduplicateLibraryEntries(entries: List<LibraryMangaEntity>): List<GroupedLibraryEntry> {
        val active = entries.filter { it.inLibrary }
        if (active.size <= 1) return active.map { GroupedLibraryEntry(it, listOf(it)) }

        val n = active.size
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

        val keyToFirstIdx = HashMap<String, Int>()
        for (i in 0 until n) {
            val keys = extractKeys(active[i].toMangaItem())
            for (k in keys) {
                val prev = keyToFirstIdx[k]
                if (prev != null) {
                    union(prev, i)
                } else {
                    keyToFirstIdx[k] = i
                }
            }
        }

        val clusters = LinkedHashMap<Int, MutableList<LibraryMangaEntity>>()
        for (i in 0 until n) {
            clusters.getOrPut(find(i)) { mutableListOf() }.add(active[i])
        }

        return clusters.values.map { members ->
            val primary = members.maxByOrNull { e ->
                var score = 0
                if (e.lastReadAt > 0L) score += 8
                if (e.localCoverPath?.isNotBlank() == true) score += 4
                if (e.coverUrl.isNotBlank()) score += 3
                if (e.title.any { it in '\u0400'..'\u04FF' }) score += 2
                if (e.altTitle.isNotBlank()) score += 1
                score
            } ?: members.first()

            val mergedAlt = primary.altTitle.ifBlank {
                members.firstNotNullOfOrNull { it.altTitle.takeIf(String::isNotBlank) }.orEmpty()
            }
            val mergedCover = primary.coverUrl.ifBlank {
                members.firstNotNullOfOrNull { it.coverUrl.takeIf(String::isNotBlank) }.orEmpty()
            }
            val latestRead = members.maxByOrNull { it.lastReadAt }
            val mergedPrimary = primary.copy(
                altTitle = mergedAlt,
                coverUrl = mergedCover,
                addedAt = members.minOf { it.addedAt },
                lastReadAt = maxOf(primary.lastReadAt, latestRead?.lastReadAt ?: 0L),
                lastReadChapterId = primary.lastReadChapterId ?: latestRead?.lastReadChapterId,
                lastReadChapterTitle = primary.lastReadChapterTitle ?: latestRead?.lastReadChapterTitle,
                watchNewChapters = members.any { it.watchNewChapters },
                knownChapterCount = members.maxOf { it.knownChapterCount },
                lastKnownChapterNumber = members.maxOf { it.lastKnownChapterNumber },
                newChaptersCount = members.maxOf { it.newChaptersCount }
            )
            GroupedLibraryEntry(primary = mergedPrimary, members = members)
        }
    }
}

data class GroupedLibraryEntry(
    val primary: LibraryMangaEntity,
    val members: List<LibraryMangaEntity>
) {
    val allKeys: Set<String> get() = members.map { it.uniqueKey }.toSet()
    val distinctSourceCount: Int get() = members.map { it.sourceId }.distinct().size
    val newChaptersCount: Int get() = members.maxOfOrNull { it.newChaptersCount } ?: 0
}

/**
 * Fast O(1) lookup index matching catalog / search items against the user's Library
 * (and tracked ongoing titles with new chapters) by exact uniqueKey OR normalized original/alternative title.
 */
class LibraryStatusIndex(allEntries: List<LibraryMangaEntity>) {
    private val byUniqueKey = HashMap<String, LibraryMangaEntity>()
    private val byTitleKey = HashMap<String, LibraryMangaEntity>()
    private val newCountByUniqueKey = HashMap<String, Int>()
    private val newCountByTitleKey = HashMap<String, Int>()

    init {
        val priority = mapOf(
            LibraryCategory.READING to 4,
            LibraryCategory.COMPLETED to 3,
            LibraryCategory.PLANNED to 2,
            LibraryCategory.DROPPED to 1
        )
        fun putWithPriority(map: HashMap<String, LibraryMangaEntity>, key: String, entity: LibraryMangaEntity) {
            val prev = map[key]
            val prevP = prev?.let { priority[it.category] ?: 0 } ?: -1
            val nextP = priority[entity.category] ?: 0
            if (prev == null || nextP > prevP || (nextP == prevP && entity.lastReadAt > prev.lastReadAt)) {
                map[key] = entity
            }
        }

        allEntries.forEach { entity ->
            val keys = TitleGrouping.extractKeys(entity.toMangaItem())
            if (entity.inLibrary) {
                byUniqueKey[entity.uniqueKey] = entity
                keys.forEach { k -> putWithPriority(byTitleKey, k, entity) }
            }
            if (entity.newChaptersCount > 0) {
                val prevU = newCountByUniqueKey[entity.uniqueKey] ?: 0
                if (entity.newChaptersCount > prevU) {
                    newCountByUniqueKey[entity.uniqueKey] = entity.newChaptersCount
                }
                keys.forEach { k ->
                    val prevT = newCountByTitleKey[k] ?: 0
                    if (entity.newChaptersCount > prevT) {
                        newCountByTitleKey[k] = entity.newChaptersCount
                    }
                }
            }
        }
    }

    fun findMatchingEntity(item: MangaItem): LibraryMangaEntity? {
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

    fun findCategory(item: MangaItem): LibraryCategory? = findMatchingEntity(item)?.category

    fun findNewChaptersCount(item: MangaItem): Int {
        var best = newCountByUniqueKey[item.uniqueKey] ?: 0
        item.groupedSources.forEach { member ->
            best = maxOf(best, newCountByUniqueKey[member.uniqueKey] ?: 0)
        }
        for (k in TitleGrouping.extractKeys(item)) {
            best = maxOf(best, newCountByTitleKey[k] ?: 0)
        }
        for (member in item.groupedSources) {
            for (k in TitleGrouping.extractKeys(member)) {
                best = maxOf(best, newCountByTitleKey[k] ?: 0)
            }
        }
        return best
    }
}
