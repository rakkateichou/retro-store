package com.santiifm.milou.core.covers

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

/** Milou r: the HTTP client the box art is loaded with (Coil's network fetcher). */
object CoverHttp {
    fun client(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(LibretroSymlinkInterceptor())
        .addInterceptor(SteamCapsuleInterceptor())
        .build()
}

/** Some Steam listings advertise a high-resolution capsule that the CDN has already removed. */
internal class SteamCapsuleInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val url = request.url
        val name = url.pathSegments.last()
        if (response.code !in listOf(404, 410) || url.host != "shared.fastly.steamstatic.com" ||
            !url.encodedPath.startsWith("/store_item_assets/steam/") || !name.endsWith("_2x.jpg")) return response
        response.close()
        val regular = url.newBuilder().setPathSegment(url.pathSegments.lastIndex, name.removeSuffix("_2x.jpg") + ".jpg").build()
        return chain.proceed(request.newBuilder().url(regular).build())
    }
}

/**
 * Milou r: follows libretro-thumbnails' symlinks to the image.
 *
 * The repositories keep many box arts as git symlinks, one image for several names: "Daxter (USA) (En,Fr,De,Es,It).png"
 * links to "Daxter (USA).png", and so do the covers of Final Fantasy VII, Crash Bandicoot, Spyro and Tekken 3 for
 * PlayStation. raw.githubusercontent.com serves a symlink as a short text file holding the target's path, so Coil got
 * text instead of a PNG and the game had no cover. thumbnails.libretro.com doesn't have these names at all.
 */
class LibretroSymlinkInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        var response = chain.proceed(request)
        repeat(MAX_HOPS) {
            val target = symlinkTarget(request.url, response) ?: return response
            response.close()
            request = request.newBuilder().url(target).build()
            response = chain.proceed(request)
        }
        return response
    }

    companion object {
        /** Links to links exist; a loop must not go on forever. */
        const val MAX_HOPS = 4

        /** Where a symlink [response] for [url] points, or null when it is something else (an image, an error). */
        fun symlinkTarget(url: HttpUrl, response: Response): HttpUrl? {
            if (url.host != "raw.githubusercontent.com" || !response.isSuccessful) return null
            if (!url.encodedPath.endsWith(".png", ignoreCase = true)) return null
            val body = response.body ?: return null
            if (body.contentType()?.type == "image") return null
            if (body.contentLength() > MAX_LINK_BYTES) return null
            val text = response.peekBody(MAX_LINK_BYTES + 1L).string().trim()
            if (text.length > MAX_LINK_BYTES || '\n' in text || !text.endsWith(".png", ignoreCase = true)) return null
            // The link's path is relative to the link's folder ("Daxter (USA).png", "../Named_Boxarts/X.png").
            val segments = url.pathSegments.dropLast(1).toMutableList()
            for (part in text.split('/')) when (part) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments += part
            }
            return url.newBuilder().encodedPath("/").apply { segments.forEach { addPathSegment(it) } }.build()
        }

        private const val MAX_LINK_BYTES = 512
    }
}
