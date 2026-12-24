package com.mangaflow.app.data.network

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mangaflow.app.data.local.AppPaths
import com.mangaflow.app.data.local.MangaLibImporter
import com.mangaflow.app.data.source.obj
import com.mangaflow.app.data.source.str
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class CapturedCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val expiresAtMs: Long = 253402300799999L,
    val secure: Boolean = false,
    val httpOnly: Boolean = false
)

data class BrowserAuthCapture(
    val cookies: List<CapturedCookie>,
    val bearerToken: String = "",
    val username: String = "",
    val currentUrl: String = ""
)

class ActiveBrowserLoginHandle {
    private val finishRequested = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)
    private val processRef = AtomicReference<Process?>(null)
    private val browserWsRef = AtomicReference<String?>(null)

    internal fun attach(process: Process, browserWsUrl: String?) {
        processRef.set(process)
        if (!browserWsUrl.isNullOrBlank()) {
            browserWsRef.set(browserWsUrl)
        }
    }

    fun requestFinishNow() {
        finishRequested.set(true)
    }

    fun requestCancel() {
        cancelRequested.set(true)
        try {
            processRef.get()?.destroy()
        } catch (_: Throwable) {
        }
    }

    internal fun isFinishRequested(): Boolean = finishRequested.get()
    internal fun isCancelRequested(): Boolean = cancelRequested.get()
}

/**
 * Automated desktop browser login powered by the locally installed Chromium browser
 * (Microsoft Edge / Google Chrome / Brave / Yandex / Vivaldi / Opera) over Chrome DevTools Protocol (CDP).
 *
 * Launches a clean, isolated popup window (`--app=...` + dedicated `--user-data-dir` inside KomaDrift's data dir)
 * so the user signs in normally (including VK, Google, Telegram, 2FA), and KomaDrift PC automatically captures
 * cookies (including HttpOnly) and localStorage Bearer tokens with zero manual copy-pasting.
 */
class DesktopBrowserAuth(
    private val appHttpClient: OkHttpClient
) {
    private val cdpHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    companion object {
        private val LIB_SOURCE_IDS = setOf("mangalib", "ranobelib", "hentailib", "slashlib")
        private val GROUPLE_SOURCE_IDS = setOf("readmanga", "seimanga", "selfmanga", "mintmanga", "librebook", "selflib")

        fun findChromiumBrowser(): Pair<String, File>? {
            val programFiles = System.getenv("ProgramFiles").orEmpty()
            val programFilesX86 = System.getenv("ProgramFiles(x86)").orEmpty()
            val localAppData = System.getenv("LOCALAPPDATA").orEmpty()

            val candidates = listOf(
                "Microsoft Edge" to "$programFilesX86\\Microsoft\\Edge\\Application\\msedge.exe",
                "Microsoft Edge" to "$programFiles\\Microsoft\\Edge\\Application\\msedge.exe",
                "Microsoft Edge" to "$localAppData\\Microsoft\\Edge\\Application\\msedge.exe",
                "Google Chrome" to "$programFiles\\Google\\Chrome\\Application\\chrome.exe",
                "Google Chrome" to "$programFilesX86\\Google\\Chrome\\Application\\chrome.exe",
                "Google Chrome" to "$localAppData\\Google\\Chrome\\Application\\chrome.exe",
                "Brave" to "$programFiles\\BraveSoftware\\Brave-Browser\\Application\\brave.exe",
                "Brave" to "$localAppData\\BraveSoftware\\Brave-Browser\\Application\\brave.exe",
                "Yandex Browser" to "$localAppData\\Yandex\\YandexBrowser\\Application\\browser.exe",
                "Vivaldi" to "$localAppData\\Vivaldi\\Application\\vivaldi.exe",
                "Opera" to "$localAppData\\Programs\\Opera\\opera.exe"
            )

            for ((name, path) in candidates) {
                if (path.isNotBlank()) {
                    val file = File(path)
                    if (file.isFile) return name to file
                }
            }

            // Fallback: check Windows Registry App Paths for msedge.exe / chrome.exe
            val regTargets = listOf(
                "Microsoft Edge" to "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\msedge.exe",
                "Google Chrome" to "HKLM\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\chrome.exe",
                "Google Chrome" to "HKCU\\SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\App Paths\\chrome.exe"
            )
            for ((name, regKey) in regTargets) {
                val resolved = queryRegistryDefaultValue(regKey)
                if (resolved != null && resolved.isFile) return name to resolved
            }
            return null
        }

        private fun queryRegistryDefaultValue(regKey: String): File? {
            return try {
                val proc = ProcessBuilder("reg", "query", regKey, "/ve")
                    .redirectErrorStream(true)
                    .start()
                val out = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
                proc.waitFor(2, TimeUnit.SECONDS)
                val match = Regex("REG_SZ\\s+(.+\\.exe)", RegexOption.IGNORE_CASE).find(out)
                match?.groupValues?.getOrNull(1)?.trim()?.trim('"')?.let { File(it) }
            } catch (_: Throwable) {
                null
            }
        }

        fun extractTokenFromStorageJson(storageJson: String): Pair<String, String> {
            if (storageJson.isBlank()) return "" to ""
            return try {
                val root = JsonParser.parseString(storageJson).asJsonObject
                var token = ""
                var username = ""

                // 1. SocialLib (`auth` key in localStorage): { token: { access_token }, auth: { username } }
                val authRaw = root.str("auth")
                if (authRaw.startsWith("{")) {
                    runCatching {
                        val authObj = JsonParser.parseString(authRaw).asJsonObject
                        val tok = authObj.obj("token")?.str("access_token").orEmpty()
                            .ifBlank { authObj.str("access_token") }
                            .ifBlank { authObj.str("token") }
                        if (tok.length > 16) token = tok
                        val uname = authObj.obj("auth")?.str("username").orEmpty()
                            .ifBlank { authObj.obj("user")?.str("username").orEmpty() }
                            .ifBlank { authObj.str("username") }
                        if (uname.isNotBlank()) username = uname
                    }
                }

                // 2. Direct token keys (ReManga, Senkuro, generic SPAs)
                if (token.isBlank()) {
                    val directKeys = listOf("access_token", "accessToken", "token", "jwt", "auth_token", "authToken")
                    for (k in directKeys) {
                        val v = root.str(k).trim().removeSurrounding("\"")
                        if (v.length > 16 && !v.startsWith("{")) {
                            token = v.removePrefix("Bearer ").removePrefix("bearer ").trim()
                            break
                        }
                    }
                }

                // 3. MangaDex / OIDC keys (`oidc.user:...`)
                if (token.isBlank()) {
                    for ((k, el) in root.entrySet()) {
                        if (k.startsWith("oidc.user:", ignoreCase = true) || k.contains("auth", ignoreCase = true)) {
                            val rawVal = if (el.isJsonPrimitive) el.asString else ""
                            if (rawVal.startsWith("{")) {
                                runCatching {
                                    val nested = JsonParser.parseString(rawVal).asJsonObject
                                    val tok = nested.str("access_token")
                                        .ifBlank { nested.obj("token")?.str("access_token").orEmpty() }
                                    if (tok.length > 16) token = tok
                                    if (username.isBlank()) {
                                        username = nested.obj("profile")?.str("preferred_username").orEmpty()
                                            .ifBlank { nested.obj("user")?.str("username").orEmpty() }
                                    }
                                }
                            }
                            if (token.isNotBlank()) break
                        }
                    }
                }

                // 4. Optional username fallback from `user` localStorage JSON
                if (username.isBlank()) {
                    val userRaw = root.str("user")
                    if (userRaw.startsWith("{")) {
                        runCatching {
                            val uObj = JsonParser.parseString(userRaw).asJsonObject
                            username = uObj.str("username").ifBlank { uObj.str("name") }
                        }
                    }
                }

                token to username
            } catch (_: Throwable) {
                "" to ""
            }
        }

        fun filterCookiesForDomains(
            allCookies: List<CapturedCookie>,
            targetDomains: List<String>
        ): List<CapturedCookie> {
            val rootHosts = targetDomains.mapNotNull { raw ->
                val cleaned = raw.lowercase()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .substringBefore("/")
                    .substringBefore(":")
                    .trimStart('.')
                if (cleaned.isBlank()) null else extractRootDomain(cleaned)
            }.toSet()

            if (rootHosts.isEmpty()) return allCookies

            return allCookies.filter { cookie ->
                val cDomain = cookie.domain.lowercase().trimStart('.')
                val cRoot = extractRootDomain(cDomain)
                cRoot in rootHosts || rootHosts.any { cDomain == it || cDomain.endsWith(".$it") }
            }
        }

        fun detectAutoLoginSuccess(
            sourceId: String,
            currentUrl: String,
            siteCookies: List<CapturedCookie>,
            extractedToken: String
        ): Boolean {
            val lowerUrl = currentUrl.lowercase()
            val cookieMap = siteCookies.associate { it.name.lowercase() to it.value }

            return when (sourceId) {
                in LIB_SOURCE_IDS -> {
                    extractedToken.length > 20
                }
                "remanga" -> {
                    val hasTok = extractedToken.length > 20 || (cookieMap["token"]?.length ?: 0) > 20
                    hasTok && !lowerUrl.contains("/signin") && !lowerUrl.contains("/login")
                }
                "senkuro" -> {
                    val hasTok = extractedToken.length > 20 ||
                        (cookieMap["access_token"]?.length ?: 0) > 16 ||
                        (cookieMap["token"]?.length ?: 0) > 16 ||
                        (cookieMap["refresh_token"]?.length ?: 0) > 16
                    hasTok && !lowerUrl.contains("/signin") && !lowerUrl.contains("/login")
                }
                "mangadex" -> {
                    extractedToken.length > 20
                }
                in GROUPLE_SOURCE_IDS -> {
                    val hasRemember = cookieMap.keys.any {
                        it.contains("remember") || it == "grouple_remember_me" || it == "auth"
                    }
                    hasRemember && !lowerUrl.contains("/internal/auth")
                }
                "mangabuff" -> {
                    val hasRemember = cookieMap.keys.any { it.startsWith("remember_web_") }
                    hasRemember && !lowerUrl.contains("/login")
                }
                "comx" -> {
                    val uid = cookieMap["dle_user_id"].orEmpty()
                    uid.isNotBlank() && uid != "0" && uid != "deleted"
                }
                else -> {
                    // For generic cookie sites, auto-detect if user left /login with a strong auth cookie
                    val hasAuthCookie = cookieMap.keys.any {
                        it.contains("remember") || it.contains("auth") || it.contains("token") || it.contains("logged")
                    }
                    hasAuthCookie && !lowerUrl.contains("/login") && !lowerUrl.contains("/signin")
                }
            }
        }

        private fun extractRootDomain(host: String): String {
            val parts = host.split(".")
            return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts.last()}" else host
        }
    }

    /**
     * Launches a dedicated Edge/Chrome popup window on [loginUrl], polls via CDP until login completes
     * automatically (or user clicks finish), captures all site cookies + Bearer tokens + username,
     * closes the popup cleanly, and returns [BrowserAuthCapture].
     */
    suspend fun runInteractiveLogin(
        sourceId: String,
        loginUrl: String,
        cookieDomains: List<String>,
        handle: ActiveBrowserLoginHandle,
        onStatus: (String) -> Unit
    ): Result<BrowserAuthCapture> = withContext(Dispatchers.IO) {
        val browser = findChromiumBrowser()
            ?: return@withContext Result.failure(
                IllegalStateException("На ПК не найден Microsoft Edge или Google Chrome для встроенного окна входа.")
            )
        val (browserName, browserExe) = browser
        val port = ServerSocket(0).use { it.localPort }
        val profileDir = File(AppPaths.dataDir, "browser_auth_profile").apply { mkdirs() }

        onStatus("Запуск окна входа ($browserName)...")

        val process = try {
            ProcessBuilder(
                browserExe.absolutePath,
                "--app=about:blank",
                "--remote-debugging-port=$port",
                "--remote-allow-origins=*",
                "--user-data-dir=${profileDir.absolutePath}",
                "--window-size=560,760",
                "--no-first-run",
                "--no-default-browser-check",
                "--disable-default-apps"
            ).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return@withContext Result.failure(
                IllegalStateException("Не удалось запустить $browserName: ${e.message}")
            )
        }

        handle.attach(process, null)
        var browserCdp: CdpClient? = null

        try {
            // Wait up to 10s for CDP endpoint to come online
            val browserWsUrl = waitForBrowserWsUrl(port, process, handle)
                ?: return@withContext if (handle.isCancelRequested()) {
                    Result.failure(InterruptedException("Вход отменён"))
                } else {
                    Result.failure(
                        IllegalStateException(
                            "Не удалось подключиться к окну $browserName. Закройте ранее открытое окно входа KomaDrift и попробуйте снова."
                        )
                    )
                }

            handle.attach(process, browserWsUrl)
            browserCdp = CdpClient(cdpHttpClient, browserWsUrl)

            // Clear only the target site's previous cookies so switching accounts / re-login works cleanly
            // while keeping user's Google/VK/Telegram OAuth sessions intact!
            clearTargetSiteCookies(browserCdp, cookieDomains)

            // Navigate the opened app window to loginUrl
            val initialPageWs = findPrimaryPageTarget(port)?.second
            if (initialPageWs != null) {
                runCatching {
                    val pageCdp = CdpClient(cdpHttpClient, initialPageWs)
                    try {
                        // Also clear localStorage on target page only after navigation if needed
                        pageCdp.send("Page.navigate", JsonObject().apply { addProperty("url", loginUrl) })
                    } finally {
                        pageCdp.close()
                    }
                }
            }

            onStatus("Войдите в аккаунт в открывшемся окне $browserName — сессия подхватится автоматически.")

            var lastSnapshot: BrowserAuthCapture? = null
            val expandedDomains = buildExpandedDomains(sourceId, cookieDomains)

            while (isActive && !handle.isCancelRequested()) {
                val alive = process.isAlive
                if (!alive) {
                    // User closed the browser window manually — accept last valid snapshot if we already saw auth!
                    val snap = lastSnapshot
                    if (snap != null && (snap.bearerToken.isNotBlank() || snap.cookies.isNotEmpty())) {
                        val enriched = enrichCaptureWithApiProfile(sourceId, snap)
                        if (enriched.bearerToken.isNotBlank() ||
                            detectAutoLoginSuccess(sourceId, enriched.currentUrl, enriched.cookies, enriched.bearerToken)
                        ) {
                            return@withContext Result.success(enriched)
                        }
                    }
                    return@withContext Result.failure(InterruptedException("Окно входа закрыто до завершения авторизации."))
                }

                val capture = runCatching {
                    captureCurrentState(port, browserCdp, expandedDomains)
                }.getOrNull()

                if (capture != null) {
                    lastSnapshot = capture

                    if (handle.isFinishRequested()) {
                        onStatus("Сохранение сессии...")
                        val enriched = enrichCaptureWithApiProfile(sourceId, capture)
                        if (enriched.cookies.isEmpty() && enriched.bearerToken.isBlank()) {
                            return@withContext Result.failure(
                                IllegalStateException("Сессия сайта не найдена. Убедитесь, что вы вошли в аккаунт на сайте.")
                            )
                        }
                        return@withContext Result.success(enriched)
                    }

                    if (detectAutoLoginSuccess(sourceId, capture.currentUrl, capture.cookies, capture.bearerToken)) {
                        onStatus("Авторизация обнаружена — проверка профиля...")
                        val enriched = enrichCaptureWithApiProfile(sourceId, capture)
                        // For Lib sites, confirm token works with /api/auth/me before closing
                        if (sourceId in LIB_SOURCE_IDS && enriched.username.isBlank()) {
                            // Give the SPA one more second to settle if token wasn't accepted yet
                            delay(900L)
                            val retry = runCatching { captureCurrentState(port, browserCdp, expandedDomains) }.getOrNull()
                            val retryEnriched = if (retry != null) enrichCaptureWithApiProfile(sourceId, retry) else enriched
                            if (retryEnriched.bearerToken.isNotBlank()) {
                                return@withContext Result.success(retryEnriched)
                            }
                        } else {
                            return@withContext Result.success(enriched)
                        }
                    }
                }

                delay(1000L)
            }

            Result.failure(InterruptedException("Вход отменён"))
        } finally {
            runCatching { browserCdp?.send("Browser.close") }
            runCatching { browserCdp?.close() }
            delay(250L)
            if (process.isAlive) {
                runCatching { process.destroy() }
                delay(250L)
                if (process.isAlive) {
                    runCatching { process.destroyForcibly() }
                }
            }
        }
    }

    private fun buildExpandedDomains(sourceId: String, cookieDomains: List<String>): List<String> {
        return when (sourceId) {
            in LIB_SOURCE_IDS -> (cookieDomains + listOf(
                "https://mangalib.me",
                "https://ranobelib.me",
                "https://hentailib.me",
                "https://slashlib.me",
                "https://lib.social",
                "https://auth.lib.social",
                "https://api.cdnlibs.org"
            )).distinct()
            in GROUPLE_SOURCE_IDS -> (cookieDomains + listOf(
                "https://grouple.co",
                "https://a.zazaza.me",
                "https://1.seimanga.me",
                "https://1.selfmanga.live",
                "https://2.mintmanga.one",
                "https://1.librebook.me",
                "https://1.selflib.me"
            )).distinct()
            else -> cookieDomains
        }
    }

    private suspend fun waitForBrowserWsUrl(
        port: Int,
        process: Process,
        handle: ActiveBrowserLoginHandle
    ): String? {
        repeat(40) {
            if (!process.isAlive || handle.isCancelRequested()) return null
            val ws = runCatching {
                val req = Request.Builder().url("http://127.0.0.1:$port/json/version").get().build()
                cdpHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null
                    else JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject.str("webSocketDebuggerUrl")
                        .takeIf { it.isNotBlank() }
                }
            }.getOrNull()
            if (ws != null) return ws
            delay(250L)
        }
        return null
    }

    private fun listPageTargets(port: Int): List<Pair<String, String>> {
        return runCatching {
            val req = Request.Builder().url("http://127.0.0.1:$port/json/list").get().build()
            cdpHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val arr = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonArray
                arr.mapNotNull { el ->
                    val o = el.asJsonObject
                    if (o.str("type") != "page") return@mapNotNull null
                    val url = o.str("url")
                    val ws = o.str("webSocketDebuggerUrl")
                    if (ws.isBlank()) null else url to ws
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun findPrimaryPageTarget(port: Int): Pair<String, String>? {
        val pages = listPageTargets(port)
        return pages.firstOrNull { !it.first.startsWith("devtools://") && !it.first.startsWith("chrome-extension://") }
            ?: pages.firstOrNull()
    }

    private suspend fun clearTargetSiteCookies(browserCdp: CdpClient, targetDomains: List<String>) {
        runCatching {
            val all = fetchAllCookies(browserCdp)
            val toDelete = filterCookiesForDomains(all, targetDomains)
            for (c in toDelete) {
                browserCdp.send(
                    "Network.deleteCookies",
                    JsonObject().apply {
                        addProperty("name", c.name)
                        addProperty("domain", c.domain)
                        addProperty("path", c.path)
                    }
                )
            }
        }
    }

    private suspend fun fetchAllCookies(browserCdp: CdpClient): List<CapturedCookie> {
        val resp = browserCdp.send("Storage.getCookies")
        val arr = resp.obj("result")?.getAsJsonArray("cookies") ?: JsonArray()
        val result = mutableListOf<CapturedCookie>()
        for (el in arr) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            val name = o.str("name")
            val value = o.str("value")
            val domain = o.str("domain")
            if (name.isBlank() || domain.isBlank()) continue
            val expiresSec = o.get("expires")?.takeIf { !it.isJsonNull }?.asDouble ?: -1.0
            val expiresMs = if (expiresSec > 0.0) {
                (expiresSec * 1000.0).toLong()
            } else {
                System.currentTimeMillis() + 180L * 24L * 60L * 60L * 1000L
            }
            result.add(
                CapturedCookie(
                    name = name,
                    value = value,
                    domain = domain,
                    path = o.str("path").ifBlank { "/" },
                    expiresAtMs = expiresMs,
                    secure = o.get("secure")?.takeIf { !it.isJsonNull }?.asBoolean == true,
                    httpOnly = o.get("httpOnly")?.takeIf { !it.isJsonNull }?.asBoolean == true
                )
            )
        }
        return result
    }

    private suspend fun captureCurrentState(
        port: Int,
        browserCdp: CdpClient,
        targetDomains: List<String>
    ): BrowserAuthCapture {
        val allCookies = fetchAllCookies(browserCdp)
        val siteCookies = filterCookiesForDomains(allCookies, targetDomains)

        var currentUrl = ""
        var bearerToken = ""
        var username = ""

        val pages = listPageTargets(port).filter { (url, _) ->
            url.startsWith("http://") || url.startsWith("https://")
        }
        if (pages.isNotEmpty()) {
            currentUrl = pages.first().first
        }

        // Inspect localStorage on matching site tabs for Bearer token & username
        val rootHosts = targetDomains.mapNotNull { raw ->
            val h = raw.lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/")
            val parts = h.split(".")
            if (parts.size >= 2) "${parts[parts.size - 2]}.${parts.last()}" else null
        }.toSet()

        for ((url, pageWs) in pages) {
            val matchesDomain = rootHosts.any { url.lowercase().contains(it) }
            if (!matchesDomain) continue
            currentUrl = url
            val storageJson = runCatching { readLocalStorageJson(pageWs) }.getOrDefault("")
            if (storageJson.isNotBlank()) {
                val (tok, uname) = extractTokenFromStorageJson(storageJson)
                if (tok.isNotBlank() && bearerToken.isBlank()) bearerToken = tok
                if (uname.isNotBlank() && username.isBlank()) username = uname
            }
            if (bearerToken.isNotBlank()) break
        }

        // Also check cookie-stored JWTs (e.g. ReManga `token`, Senkuro `access_token`)
        if (bearerToken.isBlank()) {
            val tokenCookie = siteCookies.firstOrNull {
                it.name.equals("access_token", ignoreCase = true) ||
                    it.name.equals("token", ignoreCase = true)
            }
            if (tokenCookie != null && tokenCookie.value.length > 20) {
                bearerToken = tokenCookie.value
            }
        }

        return BrowserAuthCapture(
            cookies = siteCookies,
            bearerToken = bearerToken,
            username = username,
            currentUrl = currentUrl
        )
    }

    private suspend fun readLocalStorageJson(pageWsUrl: String): String {
        val pageCdp = CdpClient(cdpHttpClient, pageWsUrl)
        return try {
            val js = """
                (function() {
                    try {
                        var out = {};
                        for (var i = 0; i < localStorage.length; i++) {
                            var k = localStorage.key(i);
                            var v = localStorage.getItem(k);
                            if (v && v.length < 16384) out[k] = v;
                        }
                        return JSON.stringify(out);
                    } catch (e) {
                        return "{}";
                    }
                })()
            """.trimIndent()
            val resp = pageCdp.send(
                "Runtime.evaluate",
                JsonObject().apply {
                    addProperty("expression", js)
                    addProperty("returnByValue", true)
                }
            )
            resp.obj("result")?.obj("result")?.str("value").orEmpty()
        } finally {
            pageCdp.close()
        }
    }

    private suspend fun enrichCaptureWithApiProfile(
        sourceId: String,
        capture: BrowserAuthCapture
    ): BrowserAuthCapture {
        if (sourceId in LIB_SOURCE_IDS && capture.bearerToken.isNotBlank()) {
            val me = MangaLibImporter.fetchAuthenticatedUser(appHttpClient, bearerTokenOverride = capture.bearerToken)
            if (me != null) {
                return capture.copy(username = me.second)
            }
        }
        return capture
    }
}

private class CdpClient(
    httpClient: OkHttpClient,
    wsUrl: String
) {
    private val seq = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JsonObject>>()
    private val connected = CompletableDeferred<Unit>()
    private val ws: WebSocket

    init {
        val req = Request.Builder().url(wsUrl).build()
        ws = httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connected.complete(Unit)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runCatching {
                    val obj = JsonParser.parseString(text).asJsonObject
                    val id = obj.get("id")?.takeIf { !it.isJsonNull }?.asInt ?: return
                    pending.remove(id)?.complete(obj)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connected.completeExceptionally(t)
                pending.values.forEach { it.completeExceptionally(t) }
                pending.clear()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                pending.values.forEach { it.cancel() }
                pending.clear()
            }
        })
    }

    suspend fun send(method: String, params: JsonObject = JsonObject(), timeoutMs: Long = 4000L): JsonObject {
        withTimeout(timeoutMs) { connected.await() }
        val id = seq.getAndIncrement()
        val deferred = CompletableDeferred<JsonObject>()
        pending[id] = deferred
        val payload = JsonObject().apply {
            addProperty("id", id)
            addProperty("method", method)
            add("params", params)
        }
        if (!ws.send(payload.toString())) {
            pending.remove(id)
            throw IllegalStateException("CDP WebSocket closed before sending $method")
        }
        return withTimeout(timeoutMs) { deferred.await() }
    }

    fun close() {
        runCatching { ws.close(1000, "done") }
        pending.values.forEach { it.cancel() }
        pending.clear()
    }
}
