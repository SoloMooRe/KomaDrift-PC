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

enum class AppDistributionType(val labelRu: String) {
    INSTALLED("Установленная (MSI)"),
    PORTABLE("Портативная (Portable)")
}

data class ReleaseUpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val changelog: String,
    val downloadUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val htmlUrl: String,
    val isPortableAsset: Boolean = fileName.endsWith(".zip", ignoreCase = true)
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

    val distributionType: AppDistributionType by lazy { detectDistributionType() }

    val isPortable: Boolean
        get() = distributionType == AppDistributionType.PORTABLE

    fun dismissDialog() {
        if (_state.value !is UpdateUiState.Downloading) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun activeRepoSlug(): String {
        return normalizeRepoSlug(BuildConfig.GITHUB_REPO) ?: DEFAULT_REPO
    }

    suspend fun checkForUpdates(silentIfUpToDate: Boolean = false) {
        val repoSlug = activeRepoSlug()

        if (!silentIfUpToDate) {
            _state.value = UpdateUiState.Checking
        }

        try {
            val release = fetchLatestRelease(repoSlug, preferPortable = isPortable)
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

    private suspend fun fetchLatestRelease(
        repoSlug: String,
        preferPortable: Boolean
    ): ReleaseUpdateInfo? = withContext(Dispatchers.IO) {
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
            parseReleaseJson(body, preferPortable = preferPortable)
        }
    }

    suspend fun downloadUpdate(release: ReleaseUpdateInfo) {
        if (release.downloadUrl.isBlank()) {
            _state.value = UpdateUiState.Error(
                "В релизе ${release.tagName} не найден файл обновления для текущей версии (${distributionType.labelRu})."
            )
            return
        }

        _state.value = UpdateUiState.Downloading(release, 0L, release.sizeBytes)
        try {
            val outFile = withContext(Dispatchers.IO) {
                val updatesDir = AppPaths.updatesDir
                updatesDir.listFiles()?.forEach { it.delete() }
                val safeName = release.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val defaultExt = if (isPortable) "zip" else "msi"
                val target = File(updatesDir, safeName.ifBlank { "KomaDrift-PC-${release.versionName}.$defaultExt" })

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

    fun canAutoApplyPortableZip(): Boolean {
        val exe = getPackagedAppExecutable() ?: return false
        val dir = exe.parentFile ?: return false
        return dir.exists() && dir.canWrite()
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
                    val exe = getPackagedAppExecutable()
                    val appDir = exe?.parentFile
                    if (exe != null && appDir != null && appDir.exists() && appDir.canWrite()) {
                        launchPortableSelfUpdater(
                            zipFile = installerFile,
                            targetDir = appDir,
                            relaunchExe = exe
                        )
                        true
                    } else {
                        AppPaths.openInFileManager(installerFile.parentFile ?: AppPaths.updatesDir)
                        false
                    }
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
            false
        }

        if (launched) {
            onRequestAppExit()
        }
        return launched
    }

    private fun launchPortableSelfUpdater(
        zipFile: File,
        targetDir: File,
        relaunchExe: File
    ) {
        val pid = ProcessHandle.current().pid()
        val scriptFile = File(System.getProperty("java.io.tmpdir"), "komadrift_portable_update.ps1")
        val zipEsc = zipFile.absolutePath.replace("'", "''")
        val targetEsc = targetDir.absolutePath.replace("'", "''")
        val exeEsc = relaunchExe.absolutePath.replace("'", "''")

        val script = """
            ${'$'}ErrorActionPreference = 'SilentlyContinue'
            try {
                ${'$'}p = Get-Process -Id $pid -ErrorAction SilentlyContinue
                if (${'$'}p) { ${'$'}p.WaitForExit(15000) | Out-Null }
            } catch {}
            Start-Sleep -Milliseconds 700
            ${'$'}stage = Join-Path ${'$'}env:TEMP ('komadrift_stage_' + [Guid]::NewGuid().ToString('N'))
            New-Item -ItemType Directory -Force -Path ${'$'}stage | Out-Null
            Expand-Archive -LiteralPath '$zipEsc' -DestinationPath ${'$'}stage -Force
            Get-ChildItem -LiteralPath ${'$'}stage -Force | ForEach-Object {
                Copy-Item -LiteralPath ${'$'}_.FullName -Destination '$targetEsc' -Recurse -Force
            }
            Remove-Item -LiteralPath ${'$'}stage -Recurse -Force -ErrorAction SilentlyContinue
            if (Test-Path '$exeEsc') {
                Start-Process -FilePath '$exeEsc' -WorkingDirectory '$targetEsc'
            }
        """.trimIndent()

        scriptFile.writeText(script, Charsets.UTF_8)
        ProcessBuilder(
            "powershell.exe",
            "-NoProfile",
            "-WindowStyle", "Hidden",
            "-ExecutionPolicy", "Bypass",
            "-File", scriptFile.absolutePath
        ).start()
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

        fun getPackagedAppExecutable(): File? {
            val raw = System.getProperty("jpackage.app-path")?.trim()
            if (raw.isNullOrBlank()) return null
            val f = File(raw)
            return if (f.exists()) f else null
        }

        fun detectDistributionType(): AppDistributionType {
            val appExe = getPackagedAppExecutable() ?: return AppDistributionType.PORTABLE
            val appDir = appExe.parentFile ?: return AppDistributionType.PORTABLE

            // 1. Explicit portable marker written into Portable ZIP releases
            if (File(appDir, "portable.flag").exists()) {
                return AppDistributionType.PORTABLE
            }

            // 2. Check standard MSI installation directories (%LOCALAPPDATA%\KomaDrift PC or %ProgramFiles%\KomaDrift PC)
            val appCanonical = runCatching { appDir.canonicalPath.lowercase() }.getOrDefault(appDir.absolutePath.lowercase())
            val standardInstallRoots = listOfNotNull(
                System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }?.let { File(it, "KomaDrift PC") },
                System.getenv("ProgramFiles")?.takeIf { it.isNotBlank() }?.let { File(it, "KomaDrift PC") },
                System.getenv("ProgramFiles(x86)")?.takeIf { it.isNotBlank() }?.let { File(it, "KomaDrift PC") }
            ).map { runCatching { it.canonicalPath.lowercase() }.getOrDefault(it.absolutePath.lowercase()) }

            if (standardInstallRoots.any { appCanonical == it || appCanonical.startsWith("$it\\") }) {
                return AppDistributionType.INSTALLED
            }

            // 3. Check Windows MSI Uninstall registry entry (supports custom MSI install directory chosen via dirChooser!)
            if (isPathRegisteredInWindowsMsiUninstall(appCanonical)) {
                return AppDistributionType.INSTALLED
            }

            // 4. Otherwise treat as Portable
            return AppDistributionType.PORTABLE
        }

        private fun isPathRegisteredInWindowsMsiUninstall(appDirLower: String): Boolean {
            return try {
                val ps = """
                    ${'$'}paths = @(
                        'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*',
                        'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*',
                        'HKLM:\Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*'
                    )
                    Get-ItemProperty ${'$'}paths -ErrorAction SilentlyContinue |
                        Where-Object { ${'$'}_.DisplayName -like '*KomaDrift*' } |
                        ForEach-Object { ${'$'}_.InstallLocation }
                """.trimIndent()
                val proc = ProcessBuilder("powershell.exe", "-NoProfile", "-Command", ps)
                    .redirectErrorStream(true)
                    .start()
                val out = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
                proc.waitFor()
                out.lines()
                    .map { it.trim().trimEnd('\\', '/').lowercase() }
                    .filter { it.isNotBlank() }
                    .any { loc -> appDirLower == loc || appDirLower.startsWith("$loc\\") }
            } catch (_: Throwable) {
                false
            }
        }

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

        fun parseReleaseJson(rawJson: String, preferPortable: Boolean = false): ReleaseUpdateInfo? {
            val root = JsonParser.parseString(rawJson).asJsonObject
            val tagName = root.str("tag_name")
            if (tagName.isBlank()) return null
            val versionName = tagName.trim().removePrefix("v").removePrefix("V")
            val title = root.str("name").ifBlank { "KomaDrift PC $tagName" }
            val changelog = root.str("body").ifBlank { "Улучшения стабильности и новые функции." }
            val htmlUrl = root.str("html_url")

            data class Candidate(val priority: Int, val name: String, val url: String, val size: Long)
            val candidates = mutableListOf<Candidate>()

            root.getAsJsonArray("assets")?.forEach { el ->
                val asset = el.asJsonObject
                val name = asset.str("name")
                val dl = asset.str("browser_download_url")
                val size = asset.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
                val lower = name.lowercase()
                if (dl.isNotBlank()) {
                    val prio = if (preferPortable) {
                        when {
                            lower.endsWith(".zip") && lower.contains("portable") -> 1
                            lower.endsWith(".zip") -> 2
                            lower.endsWith(".msi") -> 3
                            lower.endsWith(".exe") -> 4
                            else -> 99
                        }
                    } else {
                        when {
                            lower.endsWith(".msi") -> 1
                            lower.endsWith(".exe") -> 2
                            lower.endsWith(".zip") -> 3
                            else -> 99
                        }
                    }
                    if (prio < 99) {
                        candidates.add(Candidate(prio, name, dl, size))
                    }
                }
            }

            val best = candidates.minByOrNull { it.priority }
            val defaultName = if (preferPortable) "KomaDrift-PC-Portable.zip" else "KomaDrift-PC.msi"

            return ReleaseUpdateInfo(
                tagName = tagName,
                versionName = versionName,
                title = title,
                changelog = changelog,
                downloadUrl = best?.url.orEmpty(),
                fileName = best?.name ?: defaultName,
                sizeBytes = best?.size ?: 0L,
                htmlUrl = htmlUrl,
                isPortableAsset = (best?.name ?: defaultName).endsWith(".zip", ignoreCase = true)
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
