package com.santiifm.milou.di

import com.santiifm.milou.data.library.VitaInstaller
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Milou r: lets the Vita3K storage row in Settings move the PS Vita installs on once the owner gives the grant. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface VitaEntryPoint {
    fun vitaInstaller(): VitaInstaller
}
