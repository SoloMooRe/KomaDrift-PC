package com.mangaflow.app

import com.google.gson.JsonParser
import com.mangaflow.app.data.local.LibImportSite
import com.mangaflow.app.data.local.MangaLibImporter
import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaItem
import com.mangaflow.app.data.model.MangaLanguage
import com.mangaflow.app.data.model.ReaderMode
import com.mangaflow.app.data.network.CapturedCookie
import com.mangaflow.app.data.network.DesktopBrowserAuth
import com.mangaflow.app.data.repository.TitleGrouping
import com.mangaflow.app.data.source.SourceRegistry
import com.mangaflow.app.data.update.AppUpdateManager
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KomaDriftPcTest {

    @Test
    fun libraryCategoriesMatchRequiredRussianLabels() {
        assertEquals("Читаю", LibraryCategory.READING.labelRu)
        assertEquals("В планах", LibraryCategory.PLANNED.labelRu)
        assertEquals("Прочитано", LibraryCategory.COMPLETED.labelRu)
        assertEquals("Брошено", LibraryCategory.DROPPED.labelRu)
        assertEquals(LibraryCategory.DROPPED, LibraryCategory.fromKey("dropped"))
        assertEquals(LibraryCategory.PLANNED, LibraryCategory.fromKey("unknown"))
    }

    @Test
    fun readerModesAreVerticalAndHorizontalWithLegacyCompat() {
        assertEquals(2, ReaderMode.entries.size)
        assertEquals(ReaderMode.VERTICAL, ReaderMode.fromKey("webtoon"))
        assertEquals(ReaderMode.VERTICAL, ReaderMode.fromKey("btt"))
        assertEquals(ReaderMode.HORIZONTAL, ReaderMode.fromKey("ltr"))
        assertEquals(ReaderMode.HORIZONTAL, ReaderMode.fromKey("rtl"))
    }

    @Test
    fun chapterDisplayTitleFormatsVolumeAndNumber() {
        val ch = ChapterItem(
            sourceId = "mangalib",
            mangaId = "7965--chainsaw-man",
            id = "223269",
            title = "Собака и бензопила",
            number = "1",
            volume = "1"
        )
        assertEquals("Том 1 Глава 1 — Собака и бензопила", ch.displayTitle)
    }

    @Test
    fun sourceRegistryIncludesSenkuroComXAndAllSources() {
        val registry = SourceRegistry(OkHttpClient())
        val allIds = registry.getAllInfo().map { it.id }.toSet()

        val ruManga = registry.getActiveSources(allIds, MangaLanguage.RU, ContentType.MANGA).map { it.info.id }
        assertTrue("mangalib" in ruManga)
        assertTrue("hentailib" in ruManga)
        assertTrue("slashlib" in ruManga)
        assertTrue("remanga" in ruManga)
        assertTrue("senkuro" in ruManga)
        assertTrue("comx" in ruManga)
        assertTrue("mangabuff" in ruManga)
        assertTrue("readmanga" in ruManga)
        assertTrue("seimanga" in ruManga)
        assertTrue("selfmanga" in ruManga)
        assertTrue("mintmanga" in ruManga)
        assertTrue("ranobelib" !in ruManga)

        val ruRanobe = registry.getActiveSources(allIds, MangaLanguage.RU, ContentType.RANOBE).map { it.info.id }
        assertTrue("ranobelib" in ruRanobe)
        assertTrue("librebook" in ruRanobe)
        assertTrue("selflib" in ruRanobe)
        assertTrue("freewebnovel" !in ruRanobe)

        val enRanobe = registry.getActiveSources(allIds, MangaLanguage.EN, ContentType.RANOBE).map { it.info.id }
        assertTrue("freewebnovel" in enRanobe)
        assertTrue("novelbin" in enRanobe)
    }

    @Test
    fun updateSelectsMsiForInstalledAndZipForPortable() {
        assertTrue(AppUpdateManager.isNewerVersion("1.2.0", "1.1.0"))
        assertTrue(AppUpdateManager.isNewerVersion("v1.10.0", "1.2.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.2.0", "1.2.0"))
        assertNull(AppUpdateManager.normalizeRepoSlug("invalid-repo"))

        val sampleJson = """
            {
              "tag_name": "v1.2.0",
              "name": "KomaDrift PC v1.2.0",
              "body": "- Новые источники и группировка",
              "html_url": "https://github.com/SoloMooRe/KomaDrift-PC/releases/tag/v1.2.0",
              "assets": [
                {
                  "name": "KomaDrift-PC-Portable-1.2.0.zip",
                  "size": 124000000,
                  "browser_download_url": "https://github.com/SoloMooRe/KomaDrift-PC/releases/download/v1.2.0/KomaDrift-PC-Portable-1.2.0.zip"
                },
                {
                  "name": "KomaDrift-PC-1.2.0.msi",
                  "size": 125000000,
                  "browser_download_url": "https://github.com/SoloMooRe/KomaDrift-PC/releases/download/v1.2.0/KomaDrift-PC-1.2.0.msi"
                }
              ]
            }
        """.trimIndent()

        val installed = AppUpdateManager.parseReleaseJson(sampleJson, preferPortable = false)
        assertNotNull(installed)
        assertEquals("KomaDrift-PC-1.2.0.msi", installed!!.fileName)
        assertFalse(installed.isPortableAsset)

        val portable = AppUpdateManager.parseReleaseJson(sampleJson, preferPortable = true)
        assertNotNull(portable)
        assertEquals("KomaDrift-PC-Portable-1.2.0.zip", portable!!.fileName)
        assertTrue(portable.isPortableAsset)
    }

    @Test
    fun titleGroupingMergesSameOriginalTitleAcrossSources() {
        val items = listOf(
            MangaItem(
                sourceId = "mangalib",
                sourceName = "MangaLib",
                id = "7965--chainsaw-man",
                title = "Человек-бензопила",
                altTitle = "Chainsaw Man",
                coverUrl = "https://img/csm1.jpg",
                language = MangaLanguage.RU
            ),
            MangaItem(
                sourceId = "senkuro",
                sourceName = "Senkuro",
                id = "MANGA:123",
                title = "Человек-бензопила",
                altTitle = "Chainsaw Man / チェンソーマン",
                coverUrl = "https://img/csm2.jpg",
                language = MangaLanguage.RU
            ),
            MangaItem(
                sourceId = "mangadex",
                sourceName = "MangaDex",
                id = "uuid-csm",
                title = "Chainsaw Man",
                altTitle = "",
                coverUrl = "https://img/csm3.jpg",
                language = MangaLanguage.EN
            ),
            MangaItem(
                sourceId = "remanga",
                sourceName = "ReManga",
                id = "solo-leveling",
                title = "Поднятие уровня в одиночку",
                altTitle = "Solo Leveling",
                coverUrl = "https://img/sl.jpg",
                language = MangaLanguage.RU
            )
        )

        val grouped = TitleGrouping.groupByOriginalTitle(items)
        assertEquals(2, grouped.size)
        val csmGroup = grouped.first { it.title == "Человек-бензопила" }
        assertEquals(3, csmGroup.groupedSources.size)
        assertEquals(setOf("mangalib", "senkuro", "mangadex"), csmGroup.groupedSources.map { it.sourceId }.toSet())
    }

    @Test
    fun mangalibImporterMapsFavoritesToCompletedAndParsesBookmarks() {
        assertEquals(LibraryCategory.READING, MangaLibImporter.mapMangaLibStatus(1))
        assertEquals(LibraryCategory.PLANNED, MangaLibImporter.mapMangaLibStatus(2))
        assertEquals(LibraryCategory.DROPPED, MangaLibImporter.mapMangaLibStatus(3))
        assertEquals(LibraryCategory.COMPLETED, MangaLibImporter.mapMangaLibStatus(4))
        assertEquals(LibraryCategory.COMPLETED, MangaLibImporter.mapMangaLibStatus(5))
        assertEquals(LibraryCategory.COMPLETED, MangaLibImporter.mapMangaLibStatus(99, "Любимые"))

        val mangalibJson = """
            [
              {
                "status": 5,
                "media": {
                  "slug_url": "285--tower-of-god",
                  "rus_name": "Башня Бога",
                  "eng_name": "Tower of God",
                  "site": 1,
                  "cover": { "default": "https://cover.cdnlibs.org/tog.jpg" },
                  "status": { "label": "Онгоинг" }
                }
              },
              {
                "status": 1,
                "media": {
                  "slug_url": "7965--chainsaw-man",
                  "rus_name": "Человек-бензопила",
                  "eng_name": "Chainsaw Man",
                  "site": 1,
                  "cover": { "default": "https://cover.cdnlibs.org/csm.jpg" },
                  "status": { "label": "Онгоинг" }
                }
              }
            ]
        """.trimIndent()
        val arr = JsonParser.parseString(mangalibJson).asJsonArray
        val parsed = MangaLibImporter.parseMangaLibBookmarkArray(arr, LibImportSite.MANGALIB)
        assertEquals(2, parsed.size)
        assertEquals("mangalib::285--tower-of-god", parsed[0].uniqueKey)
        assertEquals("Башня Бога", parsed[0].title)
        assertEquals(LibraryCategory.COMPLETED, parsed[0].category)
        assertEquals(LibraryCategory.READING, parsed[1].category)
    }

    @Test
    fun desktopBrowserAuthExtractsTokensAndFiltersCookies() {
        val storageJson = """
            {
              "auth": "{\"token\":{\"access_token\":\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.testtoken\"},\"auth\":{\"id\":42,\"username\":\"SoloMooRe\"}}"
            }
        """.trimIndent()
        val (token, username) = DesktopBrowserAuth.extractTokenFromStorageJson(storageJson)
        assertEquals("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.testtoken", token)
        assertEquals("SoloMooRe", username)

        val cookies = listOf(
            CapturedCookie(name = "session", value = "abc", domain = ".mangalib.me"),
            CapturedCookie(name = "other", value = "xyz", domain = ".google.com")
        )
        val filtered = DesktopBrowserAuth.filterCookiesForDomains(cookies, listOf("https://mangalib.me"))
        assertEquals(1, filtered.size)
        assertEquals("session", filtered[0].name)

        assertTrue(
            DesktopBrowserAuth.detectAutoLoginSuccess(
                sourceId = "mangalib",
                currentUrl = "https://mangalib.me/ru/",
                siteCookies = filtered,
                extractedToken = token
            )
        )
        assertFalse(
            DesktopBrowserAuth.detectAutoLoginSuccess(
                sourceId = "mangalib",
                currentUrl = "https://mangalib.me/ru/auth/login",
                siteCookies = filtered,
                extractedToken = ""
            )
        )

        val vivaldi = DesktopBrowserAuth.extractExeFromShellCommand(
            "\"C:\\Users\\Moore\\AppData\\Local\\Vivaldi\\Application\\vivaldi.exe\" --single-argument %1"
        )
        assertNotNull(vivaldi)
        assertEquals("vivaldi.exe", vivaldi!!.name)
        assertTrue(DesktopBrowserAuth.isChromiumBrowserExe(vivaldi))
        assertEquals("Vivaldi (по умолчанию)", DesktopBrowserAuth.friendlyBrowserName(vivaldi, isDefault = true))

        val firefox = DesktopBrowserAuth.extractExeFromShellCommand(
            "\"C:\\Program Files\\Mozilla Firefox\\firefox.exe\" -osint -url \"%1\""
        )
        assertNotNull(firefox)
        assertFalse(DesktopBrowserAuth.isChromiumBrowserExe(firefox!!))
    }
}
