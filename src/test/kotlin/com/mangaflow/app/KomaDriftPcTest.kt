package com.mangaflow.app

import com.mangaflow.app.data.model.ChapterItem
import com.mangaflow.app.data.model.ContentType
import com.mangaflow.app.data.model.LibraryCategory
import com.mangaflow.app.data.model.MangaLanguage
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
    fun sourceRegistryIncludesAllMangaAndRanobeSources() {
        val registry = SourceRegistry(OkHttpClient())
        val allIds = registry.getAllInfo().map { it.id }.toSet()

        val ruManga = registry.getActiveSources(allIds, MangaLanguage.RU, ContentType.MANGA).map { it.info.id }
        assertTrue("mangalib" in ruManga)
        assertTrue("hentailib" in ruManga)
        assertTrue("slashlib" in ruManga)
        assertTrue("remanga" in ruManga)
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
    fun updateVersionComparisonAndWindowsAssetPriorityWork() {
        assertTrue(AppUpdateManager.isNewerVersion("1.0.1", "1.0.0"))
        assertTrue(AppUpdateManager.isNewerVersion("v1.10.0", "1.2.0"))
        assertTrue(AppUpdateManager.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(AppUpdateManager.isNewerVersion("1.0.0", "1.0.0"))
        assertFalse(AppUpdateManager.isNewerVersion("0.9.9", "1.0.0"))

        assertEquals("SoloMooRe/KomaDrift-PC", AppUpdateManager.normalizeRepoSlug("https://github.com/SoloMooRe/KomaDrift-PC.git"))
        assertEquals("SoloMooRe/KomaDrift-PC", AppUpdateManager.normalizeRepoSlug("SoloMooRe/KomaDrift-PC"))
        assertNull(AppUpdateManager.normalizeRepoSlug("invalid-repo"))

        // Prefers .msi over .zip when both exist in GitHub Release
        val sampleJson = """
            {
              "tag_name": "v1.1.0",
              "name": "KomaDrift PC v1.1.0",
              "body": "- Новые источники и улучшения для ПК",
              "html_url": "https://github.com/SoloMooRe/KomaDrift-PC/releases/tag/v1.1.0",
              "assets": [
                {
                  "name": "KomaDrift-PC-Portable-1.1.0.zip",
                  "size": 75000000,
                  "browser_download_url": "https://github.com/SoloMooRe/KomaDrift-PC/releases/download/v1.1.0/KomaDrift-PC-Portable-1.1.0.zip"
                },
                {
                  "name": "KomaDrift-PC-1.1.0.msi",
                  "size": 68000000,
                  "browser_download_url": "https://github.com/SoloMooRe/KomaDrift-PC/releases/download/v1.1.0/KomaDrift-PC-1.1.0.msi"
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateManager.parseReleaseJson(sampleJson)
        assertNotNull(parsed)
        assertEquals("1.1.0", parsed!!.versionName)
        assertEquals("KomaDrift-PC-1.1.0.msi", parsed.fileName)
        assertEquals(68000000L, parsed.sizeBytes)
        assertTrue(parsed.downloadUrl.endsWith(".msi"))
    }
}
