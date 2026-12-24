package com.mangaflow.app.data.model

enum class ContentType(val key: String, val labelRu: String) {
    MANGA("manga", "Манга"),
    RANOBE("ranobe", "Ранобэ");

    companion object {
        fun fromKey(key: String?): ContentType =
            entries.firstOrNull { it.key == key } ?: MANGA
    }
}

enum class MangaLanguage(val code: String, val labelRu: String, val badge: String) {
    ALL("all", "Все (RU + EN)", "RU/EN"),
    RU("ru", "Русский", "RU"),
    EN("en", "English", "EN")
}

enum class MangaTypeFilter(val key: String, val labelRu: String) {
    MANGA("manga", "Манга"),
    MANHWA("manhwa", "Манхва"),
    MANHUA("manhua", "Маньхуа"),
    COMICS("comics", "Комикс"),
    OEL("oel", "OEL-манга"),
    RUMANGA("rumanga", "Руманга")
}

enum class MangaGenreFilter(val key: String, val labelRu: String) {
    ACTION("action", "Экшен"),
    FANTASY("fantasy", "Фэнтези"),
    ADVENTURE("adventure", "Приключения"),
    ROMANCE("romance", "Романтика"),
    COMEDY("comedy", "Комедия"),
    DRAMA("drama", "Драма"),
    MARTIAL_ARTS("martial_arts", "Боевые искусства"),
    ISEKAI("isekai", "Исекай"),
    SCHOOL("school", "Школа"),
    SLICE_OF_LIFE("slice_of_life", "Повседневность"),
    SHONEN("shonen", "Сёнэн"),
    SEINEN("seinen", "Сэйнэн"),
    SHOJO("shojo", "Сёдзё"),
    JOSEI("josei", "Дзёсэй"),
    PSYCHOLOGY("psychology", "Психология"),
    DETECTIVE("detective", "Детектив"),
    THRILLER("thriller", "Триллер"),
    HORROR("horror", "Ужасы"),
    MYSTERY("mystery", "Мистика"),
    SCIFI("scifi", "Фантастика"),
    SUPERNATURAL("supernatural", "Сверхъестественное"),
    HISTORY("history", "История"),
    SPORT("sport", "Спорт"),
    HAREM("harem", "Гарем"),
    ECCHI("ecchi", "Этти"),
    TRAGEDY("tragedy", "Трагедия")
}

data class CatalogFilter(
    val types: Set<MangaTypeFilter> = emptySet(),
    val excludedTypes: Set<MangaTypeFilter> = emptySet(),
    val genres: Set<MangaGenreFilter> = emptySet(),
    val excludedGenres: Set<MangaGenreFilter> = emptySet()
) {
    val isEmpty: Boolean
        get() = types.isEmpty() && excludedTypes.isEmpty() && genres.isEmpty() && excludedGenres.isEmpty()
    val activeCount: Int
        get() = types.size + excludedTypes.size + genres.size + excludedGenres.size
}

enum class LibraryCategory(val key: String, val labelRu: String) {
    READING("reading", "Читаю"),
    PLANNED("planned", "В планах"),
    COMPLETED("completed", "Прочитано"),
    DROPPED("dropped", "Брошено");

    companion object {
        fun fromKey(key: String?): LibraryCategory =
            entries.firstOrNull { it.key == key } ?: PLANNED
    }
}

enum class ReaderMode(val key: String, val labelRu: String) {
    VERTICAL("webtoon", "Вертикальный"),
    HORIZONTAL("ltr", "Горизонтальный");

    companion object {
        fun fromKey(key: String?): ReaderMode = when (key?.lowercase()) {
            "ltr", "rtl", "horizontal" -> HORIZONTAL
            else -> VERTICAL
        }

        private val verticalKeywords = listOf(
            "манхва", "manhwa", "маньхуа", "manhua",
            "вебтун", "webtoon", "long strip", "длинная полоса",
            "web comic", "webcomic", "веб-манга", "веб-комикс", "в цвете", "full color"
        )
        private val mangaKeywords = listOf("манга", "manga")

        /**
         * Determines the preferred reading mode when "Автопереключение манга / манхва" is enabled:
         * - Manhwa / Manhua / Webtoon / Long Strip -> VERTICAL
         * - Manga -> HORIZONTAL
         */
        fun detectForTitle(
            titleType: String = "",
            genres: List<String> = emptyList(),
            altTitle: String = "",
            fallback: ReaderMode = VERTICAL
        ): ReaderMode {
            val typeLower = titleType.lowercase().trim()
            val genresLower = genres.map { it.lowercase().trim() }

            if (typeLower.isNotBlank()) {
                if (verticalKeywords.any { it in typeLower }) return VERTICAL
                if (mangaKeywords.any { it == typeLower || it in typeLower }) {
                    val isExplicitWebtoon = genresLower.any { g ->
                        "вебтун" in g || "webtoon" in g || "long strip" in g || "длинная полоса" in g
                    }
                    return if (isExplicitWebtoon) VERTICAL else HORIZONTAL
                }
            }

            if (genresLower.any { g -> verticalKeywords.any { kw -> kw in g } }) {
                return VERTICAL
            }
            if (genresLower.any { g -> mangaKeywords.any { kw -> g == kw } }) {
                return HORIZONTAL
            }

            if (altTitle.any { it in '\uAC00'..'\uD7AF' }) {
                return VERTICAL // Korean Hangul -> Manhwa
            }
            if (altTitle.any { it in '\u3040'..'\u30FF' }) {
                return HORIZONTAL // Japanese Kana -> Manga
            }

            return fallback
        }
    }
}

enum class NovelTheme(val key: String, val labelRu: String) {
    DARK("dark", "Тёмная"),
    SEPIA("sepia", "Сепия"),
    LIGHT("light", "Светлая");

    companion object {
        fun fromKey(key: String?): NovelTheme =
            entries.firstOrNull { it.key == key } ?: DARK
    }
}

data class SourceInfo(
    val id: String,
    val name: String,
    val baseUrl: String,
    val loginUrl: String,
    val languages: Set<MangaLanguage>,
    val contentType: ContentType = ContentType.MANGA,
    val isAdult: Boolean = false,
    val supportsDirectLogin: Boolean = false,
    val supportsTokenAuth: Boolean = false,
    val description: String = ""
) {
    val languageLabel: String
        get() = when {
            languages.contains(MangaLanguage.RU) && languages.contains(MangaLanguage.EN) -> "RU / EN"
            languages.contains(MangaLanguage.RU) -> "RU"
            else -> "EN"
        }
}

data class MangaItem(
    val sourceId: String,
    val sourceName: String,
    val id: String,
    val title: String,
    val altTitle: String = "",
    val coverUrl: String,
    val language: MangaLanguage,
    val contentType: ContentType = ContentType.MANGA,
    val rating: String = "",
    val status: String = "",
    val extraRef: String = "",
    val groupedSources: List<MangaItem> = emptyList()
) {
    val uniqueKey: String get() = "$sourceId::$id"
}

data class MangaDetails(
    val manga: MangaItem,
    val description: String,
    val author: String = "",
    val status: String = "",
    val titleType: String = "",
    val genres: List<String> = emptyList(),
    val chapters: List<ChapterItem> = emptyList()
)

data class ChapterItem(
    val sourceId: String,
    val mangaId: String,
    val id: String,
    val title: String,
    val number: String,
    val volume: String = "",
    val language: MangaLanguage = MangaLanguage.RU,
    val contentType: ContentType = ContentType.MANGA,
    val scanlator: String = "",
    val date: String = "",
    val isPaid: Boolean = false,
    val extraRef: String = ""
) {
    val uniqueKey: String get() = "$sourceId::$mangaId::$id"

    val displayTitle: String
        get() {
            val base = buildString {
                if (volume.isNotBlank() && volume != "0") {
                    append("Том $volume ")
                }
                if (number.isNotBlank()) {
                    append("Глава $number")
                } else if (title.isNotBlank()) {
                    append(title)
                } else {
                    append("Глава")
                }
            }.trim()
            return if (title.isNotBlank() && !base.contains(title, ignoreCase = true) && number.isNotBlank()) {
                "$base — $title"
            } else {
                base
            }
        }
}

data class PageItem(
    val index: Int,
    val imageUrl: String,
    val localPath: String? = null,
    val referer: String? = null
)

data class ImageServerOption(
    val id: String,
    val label: String,
    val url: String = ""
)

sealed class ChapterContent {
    data class Pages(val pages: List<PageItem>, val isOffline: Boolean) : ChapterContent()
    data class NovelText(val title: String, val paragraphs: List<String>, val isOffline: Boolean) : ChapterContent()
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED
}

data class DownloadTaskState(
    val chapterKey: String,
    val mangaKey: String,
    val mangaTitle: String,
    val chapterTitle: String,
    val currentPage: Int,
    val totalPages: Int,
    val status: DownloadStatus,
    val error: String? = null
)
