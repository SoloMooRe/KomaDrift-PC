package com.mangaflow.app.data.local

import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaItem
import com.mangaflow.app.data.model.MangaLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

data class LibraryMangaEntity(
    val uniqueKey: String,
    val sourceId: String,
    val sourceName: String,
    val mangaId: String,
    val title: String,
    val altTitle: String = "",
    val coverUrl: String,
    val localCoverPath: String? = null,
    val languageCode: String,
    val contentTypeKey: String = ContentType.MANGA.key,
    val categoryKey: String,
    val description: String = "",
    val author: String = "",
    val status: String = "",
    val genresCsv: String = "",
    val extraRef: String = "",
    val inLibrary: Boolean = true,
    val addedAt: Long = System.currentTimeMillis(),
    val lastReadAt: Long = 0L,
    val lastReadChapterId: String? = null,
    val lastReadChapterTitle: String? = null,
    val watchNewChapters: Boolean = false,
    val knownChapterCount: Int = 0,
    val lastKnownChapterNumber: Double = -1.0,
    val newChaptersCount: Int = 0
) {
    fun toMangaItem(): MangaItem = MangaItem(
        sourceId = sourceId,
        sourceName = sourceName,
        id = mangaId,
        title = title,
        altTitle = altTitle,
        coverUrl = localCoverPath?.takeIf { it.isNotBlank() } ?: coverUrl,
        language = MangaLanguage.entries.firstOrNull { it.code == languageCode } ?: MangaLanguage.RU,
        contentType = contentType,
        status = status,
        extraRef = extraRef
    )

    val category: LibraryCategory
        get() = LibraryCategory.fromKey(categoryKey)

    val contentType: ContentType
        get() = ContentType.fromKey(contentTypeKey)
}

data class ChapterProgressEntity(
    val chapterKey: String,
    val mangaKey: String,
    val chapterId: String,
    val lastPage: Int = 0,
    val totalPages: Int = 0,
    val isRead: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class DownloadedChapterEntity(
    val chapterKey: String,
    val mangaKey: String,
    val sourceId: String,
    val mangaId: String,
    val mangaTitle: String,
    val chapterId: String,
    val chapterTitle: String,
    val chapterNumber: String,
    val chapterVolume: String,
    val languageCode: String,
    val contentTypeKey: String = ContentType.MANGA.key,
    val directoryPath: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val downloadedAt: Long = System.currentTimeMillis()
) {
    val contentType: ContentType
        get() = ContentType.fromKey(contentTypeKey)
}

interface LibraryDao {
    fun observeLibrary(): Flow<List<LibraryMangaEntity>>
    fun observeAllEntries(): Flow<List<LibraryMangaEntity>>
    fun observeManga(uniqueKey: String): Flow<LibraryMangaEntity?>
    suspend fun getAllInLibrary(): List<LibraryMangaEntity>
    suspend fun getAllWatchedForUpdates(): List<LibraryMangaEntity>
    suspend fun getManga(uniqueKey: String): LibraryMangaEntity?
    suspend fun upsert(entity: LibraryMangaEntity)
    suspend fun updateCategory(uniqueKey: String, categoryKey: String)
    suspend fun removeFromLibrary(uniqueKey: String)
    suspend fun updateLastRead(uniqueKey: String, timestamp: Long, chapterId: String, chapterTitle: String)
    suspend fun updateLocalCover(uniqueKey: String, path: String)
    suspend fun updateChapterWatchState(
        uniqueKey: String,
        watchNewChapters: Boolean,
        knownChapterCount: Int,
        lastKnownChapterNumber: Double,
        newChaptersCount: Int,
        status: String? = null
    )
}

interface ProgressDao {
    fun observeAll(): Flow<List<ChapterProgressEntity>>
    fun observeForManga(mangaKey: String): Flow<List<ChapterProgressEntity>>
    suspend fun getReadChapterIdsForManga(mangaKey: String): Set<String>
    suspend fun getProgress(chapterKey: String): ChapterProgressEntity?
    suspend fun upsert(entity: ChapterProgressEntity)
}

interface DownloadDao {
    fun observeAll(): Flow<List<DownloadedChapterEntity>>
    fun observeForManga(mangaKey: String): Flow<List<DownloadedChapterEntity>>
    suspend fun getForManga(mangaKey: String): List<DownloadedChapterEntity>
    suspend fun getByChapterKey(chapterKey: String): DownloadedChapterEntity?
    suspend fun upsert(entity: DownloadedChapterEntity)
    suspend fun deleteByChapterKey(chapterKey: String)
    suspend fun deleteForManga(mangaKey: String)
}

class MangaDatabase private constructor(initialDbFile: File) {
    private val dbLock = Any()
    private var activeDbFile: File = initialDbFile
    private var connection: Connection = openConnection(initialDbFile)

    private val libraryChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 32)
    private val progressChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 32)
    private val downloadChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 32)

    init {
        createTables()
    }

    private fun openConnection(dbFile: File): Connection {
        dbFile.parentFile?.mkdirs()
        Class.forName("org.sqlite.JDBC")
        return DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
    }

    private fun createTables() {
        synchronized(dbLock) {
            connection.createStatement().use { st ->
                st.execute("PRAGMA journal_mode=WAL;")
                st.execute("PRAGMA synchronous=NORMAL;")
                st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS library_manga (
                        uniqueKey TEXT PRIMARY KEY NOT NULL,
                        sourceId TEXT NOT NULL,
                        sourceName TEXT NOT NULL,
                        mangaId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        altTitle TEXT NOT NULL DEFAULT '',
                        coverUrl TEXT NOT NULL,
                        localCoverPath TEXT,
                        languageCode TEXT NOT NULL,
                        contentTypeKey TEXT NOT NULL DEFAULT 'manga',
                        categoryKey TEXT NOT NULL,
                        description TEXT NOT NULL DEFAULT '',
                        author TEXT NOT NULL DEFAULT '',
                        status TEXT NOT NULL DEFAULT '',
                        genresCsv TEXT NOT NULL DEFAULT '',
                        extraRef TEXT NOT NULL DEFAULT '',
                        inLibrary INTEGER NOT NULL DEFAULT 1,
                        addedAt INTEGER NOT NULL,
                        lastReadAt INTEGER NOT NULL DEFAULT 0,
                        lastReadChapterId TEXT,
                        lastReadChapterTitle TEXT,
                        watchNewChapters INTEGER NOT NULL DEFAULT 0,
                        knownChapterCount INTEGER NOT NULL DEFAULT 0,
                        lastKnownChapterNumber REAL NOT NULL DEFAULT -1.0,
                        newChaptersCount INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                // Backwards-compatible migration for existing databases
                val existingCols = mutableSetOf<String>()
                st.executeQuery("PRAGMA table_info(library_manga);").use { rs ->
                    while (rs.next()) {
                        existingCols.add(rs.getString("name").lowercase())
                    }
                }
                if ("watchnewchapters" !in existingCols) {
                    st.execute("ALTER TABLE library_manga ADD COLUMN watchNewChapters INTEGER NOT NULL DEFAULT 0;")
                }
                if ("knownchaptercount" !in existingCols) {
                    st.execute("ALTER TABLE library_manga ADD COLUMN knownChapterCount INTEGER NOT NULL DEFAULT 0;")
                }
                if ("lastknownchapternumber" !in existingCols) {
                    st.execute("ALTER TABLE library_manga ADD COLUMN lastKnownChapterNumber REAL NOT NULL DEFAULT -1.0;")
                }
                if ("newchapterscount" !in existingCols) {
                    st.execute("ALTER TABLE library_manga ADD COLUMN newChaptersCount INTEGER NOT NULL DEFAULT 0;")
                }
                st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS chapter_progress (
                        chapterKey TEXT PRIMARY KEY NOT NULL,
                        mangaKey TEXT NOT NULL,
                        chapterId TEXT NOT NULL,
                        lastPage INTEGER NOT NULL DEFAULT 0,
                        totalPages INTEGER NOT NULL DEFAULT 0,
                        isRead INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                st.execute("CREATE INDEX IF NOT EXISTS idx_progress_manga ON chapter_progress(mangaKey);")
                st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS downloaded_chapters (
                        chapterKey TEXT PRIMARY KEY NOT NULL,
                        mangaKey TEXT NOT NULL,
                        sourceId TEXT NOT NULL,
                        mangaId TEXT NOT NULL,
                        mangaTitle TEXT NOT NULL,
                        chapterId TEXT NOT NULL,
                        chapterTitle TEXT NOT NULL,
                        chapterNumber TEXT NOT NULL,
                        chapterVolume TEXT NOT NULL,
                        languageCode TEXT NOT NULL,
                        contentTypeKey TEXT NOT NULL DEFAULT 'manga',
                        directoryPath TEXT NOT NULL,
                        pageCount INTEGER NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        downloadedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                st.execute("CREATE INDEX IF NOT EXISTS idx_downloads_manga ON downloaded_chapters(mangaKey);")
            }
        }
    }

    /**
     * Safely checkpoints WAL, copies the SQLite database to [newDbFile], switches the live JDBC
     * connection, and rewrites stored offline paths from [oldDownloadsRoot] to [newDownloadsRoot].
     */
    suspend fun relocateTo(
        newDbFile: File,
        oldDownloadsRoot: File,
        newDownloadsRoot: File
    ) = withContext(Dispatchers.IO) {
        synchronized(dbLock) {
            val oldCanonical = runCatching { activeDbFile.canonicalFile }.getOrDefault(activeDbFile)
            val newCanonical = runCatching { newDbFile.canonicalFile }.getOrDefault(newDbFile)
            if (oldCanonical == newCanonical) return@synchronized

            try {
                connection.createStatement().use { st ->
                    st.execute("PRAGMA wal_checkpoint(TRUNCATE);")
                }
            } catch (_: Throwable) {
            }
            try {
                connection.close()
            } catch (_: Throwable) {
            }

            newDbFile.parentFile?.mkdirs()
            if (activeDbFile.exists()) {
                activeDbFile.copyTo(newDbFile, overwrite = true)
            }

            activeDbFile = newDbFile
            connection = openConnection(newDbFile)
            createTables()

            val oldPrefix = oldDownloadsRoot.absolutePath
            val newPrefix = newDownloadsRoot.absolutePath
            if (oldPrefix != newPrefix) {
                connection.prepareStatement(
                    "UPDATE downloaded_chapters SET directoryPath = REPLACE(directoryPath, ?, ?) WHERE directoryPath LIKE ?"
                ).use { ps ->
                    ps.setString(1, oldPrefix)
                    ps.setString(2, newPrefix)
                    ps.setString(3, "$oldPrefix%")
                    ps.executeUpdate()
                }
                connection.prepareStatement(
                    "UPDATE library_manga SET localCoverPath = REPLACE(localCoverPath, ?, ?) WHERE localCoverPath LIKE ?"
                ).use { ps ->
                    ps.setString(1, oldPrefix)
                    ps.setString(2, newPrefix)
                    ps.setString(3, "$oldPrefix%")
                    ps.executeUpdate()
                }
            }
        }
        libraryChanges.tryEmit(Unit)
        progressChanges.tryEmit(Unit)
        downloadChanges.tryEmit(Unit)
        Unit
    }

    private fun <T> observeWithTrigger(trigger: MutableSharedFlow<Unit>, query: () -> T): Flow<T> = flow {
        emit(query())
        trigger.collect {
            emit(query())
        }
    }.flowOn(Dispatchers.IO)

    private fun ResultSet.toLibraryEntity() = LibraryMangaEntity(
        uniqueKey = getString("uniqueKey"),
        sourceId = getString("sourceId"),
        sourceName = getString("sourceName"),
        mangaId = getString("mangaId"),
        title = getString("title"),
        altTitle = getString("altTitle") ?: "",
        coverUrl = getString("coverUrl"),
        localCoverPath = getString("localCoverPath"),
        languageCode = getString("languageCode"),
        contentTypeKey = getString("contentTypeKey") ?: ContentType.MANGA.key,
        categoryKey = getString("categoryKey"),
        description = getString("description") ?: "",
        author = getString("author") ?: "",
        status = getString("status") ?: "",
        genresCsv = getString("genresCsv") ?: "",
        extraRef = getString("extraRef") ?: "",
        inLibrary = getInt("inLibrary") != 0,
        addedAt = getLong("addedAt"),
        lastReadAt = getLong("lastReadAt"),
        lastReadChapterId = getString("lastReadChapterId"),
        lastReadChapterTitle = getString("lastReadChapterTitle"),
        watchNewChapters = getInt("watchNewChapters") != 0,
        knownChapterCount = getInt("knownChapterCount"),
        lastKnownChapterNumber = getDouble("lastKnownChapterNumber"),
        newChaptersCount = getInt("newChaptersCount")
    )

    private fun ResultSet.toProgressEntity() = ChapterProgressEntity(
        chapterKey = getString("chapterKey"),
        mangaKey = getString("mangaKey"),
        chapterId = getString("chapterId"),
        lastPage = getInt("lastPage"),
        totalPages = getInt("totalPages"),
        isRead = getInt("isRead") != 0,
        updatedAt = getLong("updatedAt")
    )

    private fun ResultSet.toDownloadEntity() = DownloadedChapterEntity(
        chapterKey = getString("chapterKey"),
        mangaKey = getString("mangaKey"),
        sourceId = getString("sourceId"),
        mangaId = getString("mangaId"),
        mangaTitle = getString("mangaTitle"),
        chapterId = getString("chapterId"),
        chapterTitle = getString("chapterTitle"),
        chapterNumber = getString("chapterNumber"),
        chapterVolume = getString("chapterVolume"),
        languageCode = getString("languageCode"),
        contentTypeKey = getString("contentTypeKey") ?: ContentType.MANGA.key,
        directoryPath = getString("directoryPath"),
        pageCount = getInt("pageCount"),
        sizeBytes = getLong("sizeBytes"),
        downloadedAt = getLong("downloadedAt")
    )

    private val libraryDaoImpl = object : LibraryDao {
        override fun observeLibrary(): Flow<List<LibraryMangaEntity>> = observeWithTrigger(libraryChanges) {
            synchronized(dbLock) {
                val list = mutableListOf<LibraryMangaEntity>()
                connection.prepareStatement(
                    "SELECT * FROM library_manga WHERE inLibrary = 1 ORDER BY lastReadAt DESC, addedAt DESC"
                ).use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) list.add(rs.toLibraryEntity())
                    }
                }
                list
            }
        }

        override fun observeAllEntries(): Flow<List<LibraryMangaEntity>> = observeWithTrigger(libraryChanges) {
            synchronized(dbLock) {
                val list = mutableListOf<LibraryMangaEntity>()
                connection.prepareStatement(
                    "SELECT * FROM library_manga ORDER BY lastReadAt DESC, addedAt DESC"
                ).use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) list.add(rs.toLibraryEntity())
                    }
                }
                list
            }
        }

        override fun observeManga(uniqueKey: String): Flow<LibraryMangaEntity?> = observeWithTrigger(libraryChanges) {
            getMangaSync(uniqueKey)
        }

        private fun getMangaSync(uniqueKey: String): LibraryMangaEntity? = synchronized(dbLock) {
            connection.prepareStatement("SELECT * FROM library_manga WHERE uniqueKey = ? LIMIT 1").use { ps ->
                ps.setString(1, uniqueKey)
                ps.executeQuery().use { rs ->
                    if (rs.next()) rs.toLibraryEntity() else null
                }
            }
        }

        override suspend fun getAllInLibrary(): List<LibraryMangaEntity> = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                val list = mutableListOf<LibraryMangaEntity>()
                connection.prepareStatement(
                    "SELECT * FROM library_manga WHERE inLibrary = 1 ORDER BY CASE WHEN lastReadAt > addedAt THEN lastReadAt ELSE addedAt END DESC"
                ).use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) list.add(rs.toLibraryEntity())
                    }
                }
                list
            }
        }

        override suspend fun getAllWatchedForUpdates(): List<LibraryMangaEntity> = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                val list = mutableListOf<LibraryMangaEntity>()
                connection.prepareStatement(
                    "SELECT * FROM library_manga WHERE watchNewChapters = 1 ORDER BY lastReadAt DESC"
                ).use { ps ->
                    ps.executeQuery().use { rs ->
                        while (rs.next()) list.add(rs.toLibraryEntity())
                    }
                }
                list
            }
        }

        override suspend fun getManga(uniqueKey: String): LibraryMangaEntity? = withContext(Dispatchers.IO) {
            getMangaSync(uniqueKey)
        }

        override suspend fun upsert(entity: LibraryMangaEntity) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    """
                    INSERT OR REPLACE INTO library_manga (
                        uniqueKey, sourceId, sourceName, mangaId, title, altTitle, coverUrl, localCoverPath,
                        languageCode, contentTypeKey, categoryKey, description, author, status, genresCsv,
                        extraRef, inLibrary, addedAt, lastReadAt, lastReadChapterId, lastReadChapterTitle,
                        watchNewChapters, knownChapterCount, lastKnownChapterNumber, newChaptersCount
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { ps ->
                    ps.setString(1, entity.uniqueKey)
                    ps.setString(2, entity.sourceId)
                    ps.setString(3, entity.sourceName)
                    ps.setString(4, entity.mangaId)
                    ps.setString(5, entity.title)
                    ps.setString(6, entity.altTitle)
                    ps.setString(7, entity.coverUrl)
                    ps.setString(8, entity.localCoverPath)
                    ps.setString(9, entity.languageCode)
                    ps.setString(10, entity.contentTypeKey)
                    ps.setString(11, entity.categoryKey)
                    ps.setString(12, entity.description)
                    ps.setString(13, entity.author)
                    ps.setString(14, entity.status)
                    ps.setString(15, entity.genresCsv)
                    ps.setString(16, entity.extraRef)
                    ps.setInt(17, if (entity.inLibrary) 1 else 0)
                    ps.setLong(18, entity.addedAt)
                    ps.setLong(19, entity.lastReadAt)
                    ps.setString(20, entity.lastReadChapterId)
                    ps.setString(21, entity.lastReadChapterTitle)
                    ps.setInt(22, if (entity.watchNewChapters) 1 else 0)
                    ps.setInt(23, entity.knownChapterCount)
                    ps.setDouble(24, entity.lastKnownChapterNumber)
                    ps.setInt(25, entity.newChaptersCount)
                    ps.executeUpdate()
                }
            }
            libraryChanges.tryEmit(Unit)
            Unit
        }

        override suspend fun updateCategory(uniqueKey: String, categoryKey: String) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    "UPDATE library_manga SET categoryKey = ?, inLibrary = 1 WHERE uniqueKey = ?"
                ).use { ps ->
                    ps.setString(1, categoryKey)
                    ps.setString(2, uniqueKey)
                    ps.executeUpdate()
                }
            }
            libraryChanges.tryEmit(Unit)
            Unit
        }

        override suspend fun removeFromLibrary(uniqueKey: String) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    "UPDATE library_manga SET inLibrary = 0 WHERE uniqueKey = ?"
                ).use { ps ->
                    ps.setString(1, uniqueKey)
                    ps.executeUpdate()
                }
            }
            libraryChanges.tryEmit(Unit)
            Unit
        }

        override suspend fun updateLastRead(
            uniqueKey: String,
            timestamp: Long,
            chapterId: String,
            chapterTitle: String
        ) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    "UPDATE library_manga SET lastReadAt = ?, lastReadChapterId = ?, lastReadChapterTitle = ? WHERE uniqueKey = ?"
                ).use { ps ->
                    ps.setLong(1, timestamp)
                    ps.setString(2, chapterId)
                    ps.setString(3, chapterTitle)
                    ps.setString(4, uniqueKey)
                    ps.executeUpdate()
                }
            }
            libraryChanges.tryEmit(Unit)
            Unit
        }

        override suspend fun updateLocalCover(uniqueKey: String, path: String) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    "UPDATE library_manga SET localCoverPath = ? WHERE uniqueKey = ?"
                ).use { ps ->
                    ps.setString(1, path)
                    ps.setString(2, uniqueKey)
                    ps.executeUpdate()
                }
            }
            libraryChanges.tryEmit(Unit)
            Unit
        }

        override suspend fun updateChapterWatchState(
            uniqueKey: String,
            watchNewChapters: Boolean,
            knownChapterCount: Int,
            lastKnownChapterNumber: Double,
            newChaptersCount: Int,
            status: String?
        ) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                if (!status.isNullOrBlank()) {
                    connection.prepareStatement(
                        """
                        UPDATE library_manga
                        SET watchNewChapters = ?, knownChapterCount = ?, lastKnownChapterNumber = ?, newChaptersCount = ?, status = ?
                        WHERE uniqueKey = ?
                        """.trimIndent()
                    ).use { ps ->
                        ps.setInt(1, if (watchNewChapters) 1 else 0)
                        ps.setInt(2, knownChapterCount)
                        ps.setDouble(3, lastKnownChapterNumber)
                        ps.setInt(4, newChaptersCount)
                        ps.setString(5, status)
                        ps.setString(6, uniqueKey)
                        ps.executeUpdate()
                    }
                } else {
                    connection.prepareStatement(
                        """
                        UPDATE library_manga
                        SET watchNewChapters = ?, knownChapterCount = ?, lastKnownChapterNumber = ?, newChaptersCount = ?
                        WHERE uniqueKey = ?
                        """.trimIndent()
                    ).use { ps ->
                        ps.setInt(1, if (watchNewChapters) 1 else 0)
                        ps.setInt(2, knownChapterCount)
                        ps.setDouble(3, lastKnownChapterNumber)
                        ps.setInt(4, newChaptersCount)
                        ps.setString(5, uniqueKey)
                        ps.executeUpdate()
                    }
                }
            }
            libraryChanges.tryEmit(Unit)
            Unit
        }
    }

    private val progressDaoImpl = object : ProgressDao {
        override fun observeAll(): Flow<List<ChapterProgressEntity>> =
            observeWithTrigger(progressChanges) {
                synchronized(dbLock) {
                    val list = mutableListOf<ChapterProgressEntity>()
                    connection.prepareStatement("SELECT * FROM chapter_progress").use { ps ->
                        ps.executeQuery().use { rs ->
                            while (rs.next()) list.add(rs.toProgressEntity())
                        }
                    }
                    list
                }
            }

        override fun observeForManga(mangaKey: String): Flow<List<ChapterProgressEntity>> =
            observeWithTrigger(progressChanges) {
                synchronized(dbLock) {
                    val list = mutableListOf<ChapterProgressEntity>()
                    connection.prepareStatement("SELECT * FROM chapter_progress WHERE mangaKey = ?").use { ps ->
                        ps.setString(1, mangaKey)
                        ps.executeQuery().use { rs ->
                            while (rs.next()) list.add(rs.toProgressEntity())
                        }
                    }
                    list
                }
            }

        override suspend fun getReadChapterIdsForManga(mangaKey: String): Set<String> = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                val set = HashSet<String>()
                connection.prepareStatement(
                    "SELECT chapterId FROM chapter_progress WHERE mangaKey = ? AND isRead = 1"
                ).use { ps ->
                    ps.setString(1, mangaKey)
                    ps.executeQuery().use { rs ->
                        while (rs.next()) {
                            rs.getString("chapterId")?.let { set.add(it) }
                        }
                    }
                }
                set
            }
        }

        override suspend fun getProgress(chapterKey: String): ChapterProgressEntity? = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement("SELECT * FROM chapter_progress WHERE chapterKey = ? LIMIT 1").use { ps ->
                    ps.setString(1, chapterKey)
                    ps.executeQuery().use { rs ->
                        if (rs.next()) rs.toProgressEntity() else null
                    }
                }
            }
        }

        override suspend fun upsert(entity: ChapterProgressEntity) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    """
                    INSERT OR REPLACE INTO chapter_progress (
                        chapterKey, mangaKey, chapterId, lastPage, totalPages, isRead, updatedAt
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { ps ->
                    ps.setString(1, entity.chapterKey)
                    ps.setString(2, entity.mangaKey)
                    ps.setString(3, entity.chapterId)
                    ps.setInt(4, entity.lastPage)
                    ps.setInt(5, entity.totalPages)
                    ps.setInt(6, if (entity.isRead) 1 else 0)
                    ps.setLong(7, entity.updatedAt)
                    ps.executeUpdate()
                }
            }
            progressChanges.tryEmit(Unit)
            Unit
        }
    }

    private val downloadDaoImpl = object : DownloadDao {
        private fun getAllSync(): List<DownloadedChapterEntity> = synchronized(dbLock) {
            val list = mutableListOf<DownloadedChapterEntity>()
            connection.prepareStatement("SELECT * FROM downloaded_chapters ORDER BY downloadedAt DESC").use { ps ->
                ps.executeQuery().use { rs ->
                    while (rs.next()) list.add(rs.toDownloadEntity())
                }
            }
            list
        }

        private fun getForMangaSync(mangaKey: String): List<DownloadedChapterEntity> = synchronized(dbLock) {
            val list = mutableListOf<DownloadedChapterEntity>()
            connection.prepareStatement(
                "SELECT * FROM downloaded_chapters WHERE mangaKey = ? ORDER BY downloadedAt DESC"
            ).use { ps ->
                ps.setString(1, mangaKey)
                ps.executeQuery().use { rs ->
                    while (rs.next()) list.add(rs.toDownloadEntity())
                }
            }
            list
        }

        override fun observeAll(): Flow<List<DownloadedChapterEntity>> =
            observeWithTrigger(downloadChanges) { getAllSync() }

        override fun observeForManga(mangaKey: String): Flow<List<DownloadedChapterEntity>> =
            observeWithTrigger(downloadChanges) { getForMangaSync(mangaKey) }

        override suspend fun getForManga(mangaKey: String): List<DownloadedChapterEntity> = withContext(Dispatchers.IO) {
            getForMangaSync(mangaKey)
        }

        override suspend fun getByChapterKey(chapterKey: String): DownloadedChapterEntity? = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement("SELECT * FROM downloaded_chapters WHERE chapterKey = ? LIMIT 1").use { ps ->
                    ps.setString(1, chapterKey)
                    ps.executeQuery().use { rs ->
                        if (rs.next()) rs.toDownloadEntity() else null
                    }
                }
            }
        }

        override suspend fun upsert(entity: DownloadedChapterEntity) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement(
                    """
                    INSERT OR REPLACE INTO downloaded_chapters (
                        chapterKey, mangaKey, sourceId, mangaId, mangaTitle, chapterId, chapterTitle,
                        chapterNumber, chapterVolume, languageCode, contentTypeKey, directoryPath,
                        pageCount, sizeBytes, downloadedAt
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { ps ->
                    ps.setString(1, entity.chapterKey)
                    ps.setString(2, entity.mangaKey)
                    ps.setString(3, entity.sourceId)
                    ps.setString(4, entity.mangaId)
                    ps.setString(5, entity.mangaTitle)
                    ps.setString(6, entity.chapterId)
                    ps.setString(7, entity.chapterTitle)
                    ps.setString(8, entity.chapterNumber)
                    ps.setString(9, entity.chapterVolume)
                    ps.setString(10, entity.languageCode)
                    ps.setString(11, entity.contentTypeKey)
                    ps.setString(12, entity.directoryPath)
                    ps.setInt(13, entity.pageCount)
                    ps.setLong(14, entity.sizeBytes)
                    ps.setLong(15, entity.downloadedAt)
                    ps.executeUpdate()
                }
            }
            downloadChanges.tryEmit(Unit)
            Unit
        }

        override suspend fun deleteByChapterKey(chapterKey: String) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement("DELETE FROM downloaded_chapters WHERE chapterKey = ?").use { ps ->
                    ps.setString(1, chapterKey)
                    ps.executeUpdate()
                }
            }
            downloadChanges.tryEmit(Unit)
            Unit
        }

        override suspend fun deleteForManga(mangaKey: String) = withContext(Dispatchers.IO) {
            synchronized(dbLock) {
                connection.prepareStatement("DELETE FROM downloaded_chapters WHERE mangaKey = ?").use { ps ->
                    ps.setString(1, mangaKey)
                    ps.executeUpdate()
                }
            }
            downloadChanges.tryEmit(Unit)
            Unit
        }
    }

    fun libraryDao(): LibraryDao = libraryDaoImpl
    fun progressDao(): ProgressDao = progressDaoImpl
    fun downloadDao(): DownloadDao = downloadDaoImpl

    fun close() {
        synchronized(dbLock) {
            try {
                connection.close()
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: MangaDatabase? = null

        fun getInstance(dbFile: File = AppPaths.databaseFile): MangaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MangaDatabase(dbFile).also { INSTANCE = it }
            }
        }
    }
}
