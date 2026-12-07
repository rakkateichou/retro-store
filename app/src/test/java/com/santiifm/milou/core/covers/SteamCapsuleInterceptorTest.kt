package com.santiifm.milou.core.covers

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

class SteamCapsuleInterceptorTest {
    @Test fun `a missing high resolution Steam cover uses the standard asset with the same revision`() {
        val seen = mutableListOf<String>()
        val root = "https://shared.fastly.steamstatic.com/store_item_assets/steam/apps/346110/"
        val client = OkHttpClient.Builder().addInterceptor(SteamCapsuleInterceptor()).addInterceptor { chain ->
            val request = chain.request()
            seen += request.url.toString()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (seen.size == 1) 404 else 200)
                .message("test").body("cover".toResponseBody()).build()
        }.build()
        val high = root + "library_600x900_2x.jpg?t=123"
        client.newCall(Request.Builder().url(high).build()).execute().use { assertEquals(200, it.code) }
        assertEquals(listOf(high, root + "library_600x900.jpg?t=123"), seen)
    }
}
