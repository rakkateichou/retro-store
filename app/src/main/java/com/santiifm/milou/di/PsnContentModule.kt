package com.santiifm.milou.di

import com.santiifm.milou.data.local.MilouDatabase
import com.santiifm.milou.data.local.dao.PsnContentDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Milou r: the PS Vita catalog's DAO, provided here rather than in upstream's DatabaseModule. */
@Module
@InstallIn(SingletonComponent::class)
object PsnContentModule {
    @Provides
    fun providePsnContentDao(db: MilouDatabase): PsnContentDao = db.psnContentDao()
}
