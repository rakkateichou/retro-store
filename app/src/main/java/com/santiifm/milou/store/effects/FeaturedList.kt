package com.santiifm.milou.store.effects

import android.content.Context
import android.util.Log
import com.google.gson.JsonParser
import com.santiifm.milou.store.catalog.VersionGrouper
import com.santiifm.milou.store.model.GameKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The store's curated Featured games (`assets/featured.json`, seeded with the mockup's sixteen), in order. The catalog
 * has no popularity data; [StoreMetaSource.mostRated] fills the shelf after these once the media index is there.
 */
@Singleton
class FeaturedList @Inject constructor(@param:ApplicationContext private val context: Context) {
    val keys: List<GameKey> by lazy {
        try {
            context.assets.open(ASSET).bufferedReader().use { parse(it.readText()) }
        } catch (e: Exception) {
            Log.w(TAG, "No featured games: ${e.message}")
            emptyList()
        }
    }

    companion object {
        private const val TAG = "FeaturedList"
        const val ASSET = "featured.json"

        /** `{"featured": [{"consoleId": "...", "title": "No-Intro title"}, ...]}`: entries without both are skipped. */
        fun parse(json: String): List<GameKey> {
            val list = JsonParser.parseString(json).asJsonObject.getAsJsonArray("featured") ?: return emptyList()
            return list.mapNotNull { e ->
                val o = e.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                val console = o.get("consoleId")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                val title = o.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                if (console.isEmpty() || title.isEmpty()) null else GameKey(console, VersionGrouper.titleKey(title))
            }.distinct()
        }
    }
}
