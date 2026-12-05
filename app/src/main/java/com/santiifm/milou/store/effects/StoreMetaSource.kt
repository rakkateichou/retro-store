package com.santiifm.milou.store.effects

import com.santiifm.milou.store.model.GameKey
import com.santiifm.milou.store.model.GameMeta
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where the store gets game facts (genre, year, developer, publisher, description) and the popularity that fills the
 * Featured shelf. The media index (`game_meta`, built from the LaunchBox Games Database) provides them; until it is
 * there, [NoStoreMeta] knows nothing and the pages show what the catalog has. The popularity is never shown: the store
 * has no ratings.
 */
interface StoreMetaSource {
    /** The facts known for [keys]; games with none are left out. */
    suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta>

    /** Games by community rating count, most rated first, to fill the Featured shelf after its curated games. */
    suspend fun mostRated(limit: Int): List<GameKey>

    /** Games whose genre or developer (or publisher) matches [query], for Search after the title matches. */
    suspend fun search(query: String, limit: Int): List<GameKey>
}

/** No facts source yet: every field stays empty. */
@Singleton
class NoStoreMeta @Inject constructor() : StoreMetaSource {
    override suspend fun meta(keys: Collection<GameKey>): Map<GameKey, GameMeta> = emptyMap()
    override suspend fun mostRated(limit: Int): List<GameKey> = emptyList()
    override suspend fun search(query: String, limit: Int): List<GameKey> = emptyList()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StoreMetaModule {
    /** The media index replaces this binding with its `game_meta` reader. */
    @Binds
    abstract fun bindStoreMeta(impl: NoStoreMeta): StoreMetaSource
}
