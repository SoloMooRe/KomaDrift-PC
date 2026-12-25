package com.mangaflow.app.data.network

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.SourceFetchResult
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Scale
import com.mangaflow.app.data.local.AppPaths
import com.mangaflow.app.data.local.AppPreferences
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.CubicResampler
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt

object NetworkConstants {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
}

class NetworkModule(
    private val preferences: AppPreferences
) {
    val cookieJar = WebViewCookieJar()

    private val headersInterceptor = Interceptor { chain ->
        val original = chain.request()
        val host = original.url.host.lowercase()
        val activeUserAgent = preferences.getBrowserUserAgent().ifBlank { NetworkConstants.USER_AGENT }
        val builder = original.newBuilder()
            .header("User-Agent", activeUserAgent)

        when {
            host.contains("cdnlibs.org") || host.contains("imglib.info") ||
                host.contains("cdnrulib.link") || host.contains("hentaicdn.org") ||
                host.contains("mangalib.me") || host.contains("hentailib.me") ||
                host.contains("ranobelib.me") || host.contains("slashlib.me") -> {
                val siteId = original.header("Site-Id")
                val defaultRef = when (siteId) {
                    "4" -> "https://hentailib.me/"
                    "3" -> "https://ranobelib.me/"
                    "2" -> "https://slashlib.me/"
                    else -> if (host.contains("hentaicdn")) "https://hentailib.me/" else "https://mangalib.me/"
                }
                if (original.header("Referer") == null) builder.header("Referer", defaultRef)
                if (original.header("Origin") == null && host.contains("api.")) {
                    builder.header("Origin", defaultRef.trimEnd('/'))
                }
                val tokenSource = when (siteId) {
                    "4" -> "hentailib"
                    "3" -> "ranobelib"
                    "2" -> "slashlib"
                    else -> "mangalib"
                }
                val token = preferences.getBearerToken(tokenSource)
                    .ifBlank { preferences.getBearerToken("mangalib") }
                if (token.isNotBlank() && original.header("Authorization") == null) {
                    builder.header("Authorization", "Bearer $token")
                }
            }
            host.contains("remanga.org") || host.contains("reimg") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://remanga.org/")
                val token = preferences.getBearerToken("remanga")
                if (token.isNotBlank() && original.header("Authorization") == null) {
                    builder.header("Authorization", "Bearer $token")
                }
            }
            host.contains("mangadex.org") -> {
                val token = preferences.getBearerToken("mangadex")
                if (token.isNotBlank() && original.header("Authorization") == null) {
                    builder.header("Authorization", "Bearer $token")
                }
            }
            host.contains("zazaza.me") || host.contains("one-way.work") ||
                host.contains("rmr.rocks") || host.contains("readmanga") ||
                host.contains("selfmanga.live") || host.contains("seimanga.me") ||
                host.contains("mintmanga") || host.contains("librebook.me") ||
                host.contains("selflib.me") || host.contains("grouple.co") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://a.zazaza.me/")
            }
            host.contains("mangabuff.ru") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://mangabuff.ru/")
            }
            host.contains("senkuro.me") || host.contains("senkuro.net") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://senkuro.me/")
                val token = preferences.getBearerToken("senkuro")
                if (token.isNotBlank() && original.header("Authorization") == null) {
                    builder.header("Authorization", "Bearer $token")
                }
            }
            host.contains("com-x.life") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://com-x.life/")
            }
            host.contains("webofcomics.com") || host.contains("webofcomics.top") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://webofcomics.top/")
            }
            host.contains("mangapill.com") || host.contains("readdetectiveconan") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://mangapill.com/")
            }
            host.contains("weebcentral.com") || host.contains("compsci88.com") || host.contains("lowee.us") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://weebcentral.com/")
            }
            host.contains("freewebnovel.com") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://freewebnovel.com/")
            }
            host.contains("novelbin") -> {
                if (original.header("Referer") == null) builder.header("Referer", "https://novelbin.com/")
            }
        }

        chain.proceed(builder.build())
    }

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .addInterceptor(headersInterceptor)
        .connectTimeout(14, TimeUnit.SECONDS)
        .readTimeout(24, TimeUnit.SECONDS)
        .writeTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val imageLoader: ImageLoader = ImageLoader.Builder(PlatformContext.INSTANCE)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            add(HighQualitySkiaDecoder.Factory())
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(PlatformContext.INSTANCE, 0.30)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(AppPaths.imageCacheDir.toOkioPath())
                .maxSizeBytes(400L * 1024L * 1024L)
                .build()
        }
        .build()
}

/**
 * Replaces Coil 3.0.4's default SkiaImageDecoder (which downscales with SamplingMode.DEFAULT = nearest-neighbor).
 * - Decodes 1:1 untouched when Size.ORIGINAL fits within maxBitmapSize (crisp full-res manga scans).
 * - Uses trilinear mipmapping (FilterMode.LINEAR + MipmapMode.LINEAR) whenever downscaling is required.
 */
private class HighQualitySkiaDecoder(
    private val source: ImageSource,
    private val options: Options
) : Decoder {

    override suspend fun decode(): DecodeResult {
        val bytes = source.source().use { it.readByteArray() }
        val skiaImage = Image.makeFromEncoded(bytes)
        try {
            val srcW = skiaImage.width.coerceAtLeast(1)
            val srcH = skiaImage.height.coerceAtLeast(1)
            val (outW, outH) = computeTargetDimensions(srcW, srcH)

            val bitmap = Bitmap()
            bitmap.allocN32Pixels(outW, outH)
            Canvas(bitmap).use { canvas ->
                val sampling = when {
                    outW == srcW && outH == srcH -> FilterMipmap(FilterMode.NEAREST, MipmapMode.NONE)
                    outW < srcW || outH < srcH -> FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
                    else -> CubicResampler(0f, 0.5f)
                }
                canvas.drawImageRect(
                    image = skiaImage,
                    src = Rect.makeWH(srcW.toFloat(), srcH.toFloat()),
                    dst = Rect.makeWH(outW.toFloat(), outH.toFloat()),
                    samplingMode = sampling,
                    paint = null,
                    strict = true
                )
            }
            bitmap.setImmutable()
            return DecodeResult(
                image = bitmap.asImage(),
                isSampled = outW < srcW || outH < srcH
            )
        } finally {
            skiaImage.close()
        }
    }

    private fun computeTargetDimensions(srcW: Int, srcH: Int): Pair<Int, Int> {
        val maxW = (options.maxBitmapSize.width as? Dimension.Pixels)?.px ?: 4096
        val maxH = (options.maxBitmapSize.height as? Dimension.Pixels)?.px ?: 4096

        val reqW = (options.size.width as? Dimension.Pixels)?.px
        val reqH = (options.size.height as? Dimension.Pixels)?.px

        var scale = when {
            reqW != null && reqH != null -> {
                val sx = reqW.toDouble() / srcW.toDouble()
                val sy = reqH.toDouble() / srcH.toDouble()
                if (options.scale == Scale.FILL) max(sx, sy) else min(sx, sy)
            }
            reqW != null -> reqW.toDouble() / srcW.toDouble()
            reqH != null -> reqH.toDouble() / srcH.toDouble()
            else -> 1.0
        }

        if (options.precision == Precision.INEXACT) {
            scale = scale.coerceAtMost(1.0)
        }

        val maxScale = min(maxW.toDouble() / srcW.toDouble(), maxH.toDouble() / srcH.toDouble())
        if (maxScale < scale) {
            scale = maxScale
        }

        val outW = (srcW * scale).roundToInt().coerceIn(1, maxW)
        val outH = (srcH * scale).roundToInt().coerceIn(1, maxH)
        return outW to outH
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader
        ): Decoder = HighQualitySkiaDecoder(result.source, options)
    }
}
