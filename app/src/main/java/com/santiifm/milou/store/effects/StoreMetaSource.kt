package com.santiifm.milou.store.effects

import com.santiifm.milou.store.meta.MediaStoreMeta
import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Where the store gets game facts (genre, year, developer, publisher, description) and the popularity that fills the
 * Featured shelf: the media index (`game_meta`, built from the LaunchBox Games Database; [MediaStoreMeta]). A console
 * whose index isn't there yet has no facts, and its pages show what the catalog has. The popularity is never shown:
 * the store has no ratings.
 */
interface StoreMetaSource {
    /** Fetches and imports [consoleId]'s facts if they are missing or old (the media index's own rules). */
    suspend fun ensure(consoleId: String)

    /** The facts known for [keys]; games with none are left out. */
    suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta>

    /** Games by community rating count, most rated first, to fill the Featured shelf after its curated games. */
    suspend fun mostRated(limit: Int): List<GameKey>

    /** Games whose genre or developer (or publisher) matches [query], for Search after the title matches. */
    suspend fun search(query: String, limit: Int): List<GameKey>
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StoreMetaModule {
    @Binds
    abstract fun bindStoreMeta(impl: MediaStoreMeta): StoreMetaSource
}
