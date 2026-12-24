package com.mangaflow.app.data.network

import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import com.mangaflow.app.data.local.AppPaths
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private data class StoredCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val expiresAt: Long = 253402300799999L,
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val hostOnly: Boolean = false
) {
    fun toOkHttpCookie(): Cookie? = try {
        val b = Cookie.Builder()
            .name(name)
            .value(value)
            .path(path)
            .expiresAt(expiresAt)
        if (hostOnly) b.hostOnlyDomain(domain) else b.domain(domain)
        if (secure) b.secure()
        if (httpOnly) b.httpOnly()
        b.build()
    } catch (_: Throwable) {
        null
    }

    companion object {
        fun from(c: Cookie) = StoredCookie(
            name = c.name,
            value = c.value,
            domain = c.domain,
            path = c.path,
            expiresAt = c.expiresAt,
            secure = c.secure,
            httpOnly = c.httpOnly,
            hostOnly = c.hostOnly
        )
    }
}

/**
 * Persistent disk-backed CookieJar for KomaDrift PC.
 * Saves site session cookies in %APPDATA%\KomaDriftPC\cookies.json and supports
 * importing cookies pasted from a desktop browser for authenticated site access.
 */
class WebViewCookieJar(
    private val fileProvider: () -> File = { AppPaths.cookiesFile }
) : CookieJar {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val lock = Any()
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    init {
        loadFromDisk()
    }

    private fun loadFromDisk() {
        val file = fileProvider()
        try {
            if (!file.exists() || file.length() == 0L) return
            val type = object : TypeToken<List<StoredCookie>>() {}.type
            val list: List<StoredCookie> = gson.fromJson(file.readText(Charsets.UTF_8), type) ?: return
            val now = System.currentTimeMillis()
            list.forEach { sc ->
                if (sc.expiresAt > now) {
                    val cookie = sc.toOkHttpCookie() ?: return@forEach
                    val bucket = store.getOrPut(cookie.domain.lowercase()) { mutableListOf() }
                    bucket.removeAll { it.name == cookie.name && it.path == cookie.path }
                    bucket.add(cookie)
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun persistToDisk() {
        synchronized(lock) {
            val file = fileProvider()
            try {
                val now = System.currentTimeMillis()
                val all = store.values.flatten()
                    .filter { it.expiresAt > now }
                    .map { StoredCookie.from(it) }
                file.parentFile?.mkdirs()
                file.writeText(gson.toJson(all), Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            cookies.forEach { cookie ->
                val domainKey = cookie.domain.lowercase()
                val list = store.getOrPut(domainKey) { mutableListOf() }
                list.removeAll { it.name == cookie.name && it.path == cookie.path }
                if (cookie.expiresAt > now && cookie.value.isNotEmpty()) {
                    list.add(cookie)
                }
            }
        }
        persistToDisk()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<Cookie>()
        synchronized(lock) {
            store.values.forEach { list ->
                val iter = list.iterator()
                while (iter.hasNext()) {
                    val c = iter.next()
                    if (c.expiresAt <= now) {
                        iter.remove()
                    } else if (c.matches(url)) {
                        result.add(c)
                    }
                }
            }
        }
        return result
    }

    /**
     * Imports a raw browser `Cookie` header string (e.g. `name1=val1; name2=val2`)
     * for one or more site URLs/domains so authenticated OkHttp requests include them.
     */
    fun importCookieHeader(rawCookieHeader: String, urls: List<String>): Int {
        val cleaned = rawCookieHeader.trim()
            .removePrefix("Cookie:")
            .removePrefix("cookie:")
            .trim()
        if (cleaned.isBlank()) return 0

        val pairs = cleaned.split(";")
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else {
                    val k = part.substring(0, idx).trim()
                    val v = part.substring(idx + 1).trim()
                    if (k.isBlank()) null else k to v
                }
            }
        if (pairs.isEmpty()) return 0

        val expires = System.currentTimeMillis() + 365L * 24L * 60L * 60L * 1000L
        var imported = 0
        synchronized(lock) {
            urls.forEach { rawUrl ->
                val httpUrl = (if (rawUrl.startsWith("http")) rawUrl else "https://$rawUrl").toHttpUrlOrNull()
                    ?: return@forEach
                val host = httpUrl.host.lowercase()
                val rootDomain = extractRootDomain(host)
                val list = store.getOrPut(rootDomain) { mutableListOf() }
                pairs.forEach { (k, v) ->
                    try {
                        val cookie = Cookie.Builder()
                            .name(k)
                            .value(v)
                            .domain(rootDomain)
                            .path("/")
                            .expiresAt(expires)
                            .build()
                        list.removeAll { it.name == cookie.name && it.path == cookie.path }
                        list.add(cookie)
                        imported++
                    } catch (_: Throwable) {
                    }
                }
            }
        }
        persistToDisk()
        return imported
    }

    /**
     * Imports full browser cookies captured via Chrome DevTools Protocol (preserving HttpOnly, Secure, domain, path, expires).
     */
    fun importCapturedCookies(cookies: List<CapturedCookie>): Int {
        if (cookies.isEmpty()) return 0
        val now = System.currentTimeMillis()
        var imported = 0
        synchronized(lock) {
            cookies.forEach { cap ->
                if (cap.name.isBlank() || cap.expiresAtMs <= now) return@forEach
                val rawDomain = cap.domain.trim()
                val hostOnly = !rawDomain.startsWith(".")
                val cleanDomain = rawDomain.trimStart('.').lowercase()
                if (cleanDomain.isBlank()) return@forEach
                try {
                    val builder = Cookie.Builder()
                        .name(cap.name)
                        .value(cap.value)
                        .path(cap.path.ifBlank { "/" })
                        .expiresAt(cap.expiresAtMs)
                    if (hostOnly) builder.hostOnlyDomain(cleanDomain) else builder.domain(cleanDomain)
                    if (cap.secure) builder.secure()
                    if (cap.httpOnly) builder.httpOnly()
                    val cookie = builder.build()
                    val list = store.getOrPut(cleanDomain) { mutableListOf() }
                    list.removeAll { it.name == cookie.name && it.path == cookie.path }
                    list.add(cookie)
                    imported++
                } catch (_: Throwable) {
                }
            }
        }
        persistToDisk()
        return imported
    }

    fun hasCookiesFor(url: String): Boolean {
        val httpUrl = (if (url.startsWith("http")) url else "https://$url").toHttpUrlOrNull() ?: return false
        return loadForRequest(httpUrl).isNotEmpty()
    }

    fun clearCookiesForDomains(domains: List<String>) {
        synchronized(lock) {
            domains.forEach { raw ->
                val host = (if (raw.startsWith("http")) raw else "https://$raw").toHttpUrlOrNull()?.host?.lowercase()
                    ?: raw.lowercase()
                val root = extractRootDomain(host)
                store.keys.filter { it == host || it == root || it.endsWith(".$root") || host.endsWith(".$it") }
                    .forEach { store.remove(it) }
            }
        }
        persistToDisk()
    }

    private fun extractRootDomain(host: String): String {
        val parts = host.split(".")
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts.last()}" else host
    }
}
