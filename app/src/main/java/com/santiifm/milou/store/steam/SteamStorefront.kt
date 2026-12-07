package com.santiifm.milou.store.steam

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Valve's public store metadata, addressed by app ID. Call on IO, in batches of up to 50. */
@Singleton
class SteamStorefront @Inject constructor() {
    private val client = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build()

    internal fun details(id: Int): JsonObject? {
        val url = "https://store.steampowered.com/api/appdetails".toHttpUrl().newBuilder()
            .addQueryParameter("appids", id.toString()).addQueryParameter("cc", "US").addQueryParameter("l", "english")
            .addQueryParameter("filters", "basic,screenshots,movies,developers,publishers,genres").build()
        return client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Steam returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty Steam response")
            try {
                JsonParser.parseReader(body.charStream()).asJsonObject.getAsJsonObject(id.toString())?.getAsJsonObject("data")
            } catch (e: RuntimeException) {
                throw IOException("Invalid Steam game details", e)
            }
        }
    }

    internal fun items(ids: List<Int>, fields: Map<String, Any>): Map<Int, JsonObject> {
        val input = mapOf("ids" to ids.map { mapOf("appid" to it) },
            "context" to mapOf("language" to "english", "country_code" to "US"), "data_request" to fields)
        val url = "https://api.steampowered.com/IStoreBrowseService/GetItems/v1/".toHttpUrl().newBuilder()
            .addQueryParameter("input_json", Gson().toJson(input)).build()
        return client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Steam returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("Empty Steam response")
            try {
                val items = JsonParser.parseReader(body.charStream()).asJsonObject.getAsJsonObject("response")
                    ?.getAsJsonArray("store_items") ?: throw IOException("Missing Steam items")
                items.mapNotNull { element ->
                    val item = element.asJsonObject
                    item.get("id")?.asInt?.let { it to item }
                }.toMap()
            } catch (e: RuntimeException) {
                throw IOException("Invalid Steam store response", e)
            }
        }
    }
}
