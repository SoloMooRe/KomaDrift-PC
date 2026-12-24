package com.mangaflow.app.data.update

import com.google.gson.JsonParser
import com.mangaflow.app.BuildConfig
import com.mangaflow.app.data.local.AppPaths
import com.mangaflow.app.data.local.AppPreferences
import com.mangaflow.app.data.source.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.net.URI

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val changelog: String,
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val htmlUrl: String
)

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data class UpToDate(val currentVersion: String) : UpdateUiState()
    data class Available(val release: ReleaseUpdateInfo) : UpdateUiState()
    data class Downloading(
        val release: ReleaseUpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState() {
        val progress: Float
            get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    }
    data class ReadyToInstall(val release: ReleaseUpdateInfo, val installerFile: File) : UpdateUiState()
    data class Error(val message: String) : UpdateUiState()
}

class AppUpdateManager(
    private val client: OkHttpClient,
    private val preferences: AppPreferences,
    private val onRequestAppExit: () -> Unit = {}
) {
    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val _hasBadgeUpdate = MutableStateFlow(false)
    val hasBadgeUpdate: StateFlow<Boolean> = _hasBadgeUpdate.asStateFlow()

    fun dismissDialog() {
        if (_state.value !is UpdateUiState.Downloading) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun activeRepoSlug(): String {
        val saved = normalizeRepoSlug(preferences.githubRepo.value)
        return saved ?: normalizeRepoSlug(BuildConfig.GITHUB_REPO) ?: DEFAULT_REPO
    }

    suspend fun checkForUpdates(silentIfUpToDate: Boolean = false) {
        val repoSlug = activeRepoSlug()

        if (!silentIfUpToDate) {
            _state.value = UpdateUiState.Checking
        }

        try {
            val release = fetchLatestRelease(repoSlug)
            if (release == null) {
                _hasBadgeUpdate.value = false
                if (!silentIfUpToDate) {
                    _state.value = UpdateUiState.Error("В репозитории $repoSlug пока нет опубликованных релизов.")
                }
                return
            }

            if (isNewerVersion(release.versionName, BuildConfig.VERSION_NAME)) {
                _hasBadgeUpdate.value = true
                _state.value = UpdateUiState.Available(release)
            } else {
                _hasBadgeUpdate.value = false
                if (!silentIfUpToDate) {
                    _state.value = UpdateUiState.UpToDate(BuildConfig.VERSION_NAME)
                }
            }
        } catch (e: Exception) {
            if (!silentIfUpToDate) {
                _state.value = UpdateUiState.Error(e.message ?: "Ошибка проверки обновлений")
            }
        }
    }

    private suspend fun fetchLatestRelease(repoSlug: String): ReleaseUpdateInfo? = withContext(Dispatchers.IO) {
        val url = "https://api.github.com/repos/$repoSlug/releases/latest"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            if (resp.code == 404) return@withContext null
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("GitHub API вернул HTTP ${resp.code}")
            }
            parseReleaseJson(body)
        }
    }

    suspend fun downloadUpdate(release: ReleaseUpdateInfo) {
        if (release.downloadUrl.isBlank()) {
            _state.value = UpdateUiState.Error(
                "В релизе ${release.tagName} не найден установочный файл Windows (.msi / .exe / .zip)."
            )
            return
        }

        _state.value = UpdateUiState.Downloading(release, 0L, release.sizeBytes)
        try {
            val outFile = withContext(Dispatchers.IO) {
                val updatesDir = AppPaths.updatesDir
                updatesDir.listFiles()?.forEach { it.delete() }
                val safeName = release.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val target = File(updatesDir, safeName.ifBlank { "KomaDrift-PC-${release.versionName}.msi" })

                val req = Request.Builder()
                    .url(release.downloadUrl)
                    .header("Accept", "application/octet-stream")
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Ошибка загрузки обновления (HTTP ${resp.code})")
                    }
                    val body = resp.body ?: throw IllegalStateException("Пустой файл обновления")
                    val total = body.contentLength().takeIf { it > 0L } ?: release.sizeBytes
                    var downloaded = 0L
                    var lastEmit = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(target).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 100L || downloaded == total) {
                                    lastEmit = now
                                    _state.value = UpdateUiState.Downloading(release, downloaded, total)
                                }
                            }
                        }
                    }
                }
                target
            }

            _state.value = UpdateUiState.ReadyToInstall(release, outFile)
        } catch (e: Exception) {
            _state.value = UpdateUiState.Error(e.message ?: "Не удалось скачать обновление")
        }
    }

    fun launchInstallerAndExit(installerFile: File): Boolean {
        if (!installerFile.exists()) return false
        val nameLower = installerFile.name.lowercase()
        val launched = try {
            when {
                nameLower.endsWith(".msi") -> {
                    ProcessBuilder("msiexec", "/i", installerFile.absolutePath).start()
                    true
                }
                nameLower.endsWith(".exe") -> {
                    ProcessBuilder(installerFile.absolutePath).start()
                    true
                }
                nameLower.endsWith(".zip") -> {
                    AppPaths.openInFileManager(installerFile.parentFile ?: AppPaths.updatesDir)
                    true
                }
                else -> {
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(installerFile)
                        true
                    } else false
                }
            }
        } catch (_: Throwable) {
            AppPaths.openInFileManager(installerFile.parentFile ?: AppPaths.updatesDir)
        }

        if (launched && (nameLower.endsWith(".msi") || nameLower.endsWith(".exe"))) {
            onRequestAppExit()
        }
        return launched
    }

    fun openReleasePage(url: String) {
        if (url.isBlank()) return
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI(url))
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val DEFAULT_REPO = "SoloMooRe/KomaDrift-PC"

        fun normalizeRepoSlug(raw: String): String? {
            val cleaned = raw.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
                .removeSuffix(".git")
                .trim('/')
            val parts = cleaned.split("/")
            if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) return null
            val validPattern = Regex("^[A-Za-z0-9_.-]+$")
            if (!validPattern.matches(parts[0]) || !validPattern.matches(parts[1])) return null
            return "${parts[0]}/${parts[1]}"
        }

        fun parseReleaseJson(rawJson: String): ReleaseUpdateInfo? {
            val root = JsonParser.parseString(rawJson).asJsonObject
            val tagName = root.str("tag_name")
            if (tagName.isBlank()) return null
            val versionName = tagName.trim().removePrefix("v").removePrefix("V")
            val title = root.str("name").ifBlank { "KomaDrift PC $tagName" }
            val changelog = root.str("body").ifBlank { "Улучшения стабильности и новые функции." }
            val htmlUrl = root.str("html_url")

            // Priority for Windows PC: .msi > .exe > .zip
            data class Candidate(val priority: Int, val name: String, val url: String, val size: Long)
            val candidates = mutableListOf<Candidate>()

            root.getAsJsonArray("assets")?.forEach { el ->
                val asset = el.asJsonObject
                val name = asset.str("name")
                val dl = asset.str("browser_download_url")
                val size = asset.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
                val lower = name.lowercase()
                if (dl.isNotBlank()) {
                    val prio = when {
                        lower.endsWith(".msi") -> 1
                        lower.endsWith(".exe") -> 2
                        lower.endsWith(".zip") -> 3
                        else -> 99
                    }
                    if (prio < 99) {
                        candidates.add(Candidate(prio, name, dl, size))
                    }
                }
            }

            val best = candidates.minByOrNull { it.priority }

            return ReleaseUpdateInfo(
                tagName = tagName,
                versionName = versionName,
                title = title,
                changelog = changelog,
                downloadUrl = best?.url.orEmpty(),
                fileName = best?.name ?: "KomaDrift-PC.msi",
                sizeBytes = best?.size ?: 0L,
                htmlUrl = htmlUrl
            )
        }

        fun isNewerVersion(remote: String, current: String): Boolean {
            val rParts = parseVersionParts(remote)
            val cParts = parseVersionParts(current)
            val maxLen = maxOf(rParts.size, cParts.size)
            for (i in 0 until maxLen) {
                val r = rParts.getOrElse(i) { 0 }
                val c = cParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun parseVersionParts(version: String): List<Int> {
            val clean = version.trim().removePrefix("v").removePrefix("V").substringBefore("-")
            return clean.split(".").map { part ->
                Regex("^\\d+").find(part)?.value?.toIntOrNull() ?: 0
            }
        }
    }
}
