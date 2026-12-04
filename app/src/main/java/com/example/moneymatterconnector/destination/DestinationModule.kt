package com.example.moneymatterconnector.destination

import com.example.moneymatterconnector.data.Settings
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Binds the destination layer's interfaces to their implementations. Each destination adds its own module. */
@Module
@InstallIn(SingletonComponent::class)
abstract class DestinationModule {

    @Binds
    abstract fun bindSettings(impl: Settings): DestinationSettings

    @Binds
    abstract fun bindText(impl: AndroidDestinationText): DestinationText
}
