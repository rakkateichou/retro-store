package com.santiifm.milou.store.meta

import com.santiifm.milou.data.local.MilouDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Milou r: the game facts' DAO, provided here rather than in upstream's DatabaseModule. */
@Module
@InstallIn(SingletonComponent::class)
object MediaModule {
    @Provides
    fun provideGameMetaDao(db: MilouDatabase): GameMetaDao = db.gameMetaDao()
}
