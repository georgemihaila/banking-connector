package com.example.moneymatterconnector.destination.firefly

import com.example.moneymatterconnector.destination.DestinationKey
import com.example.moneymatterconnector.destination.DestinationProvider
import com.example.moneymatterconnector.destination.DestinationType
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
abstract class FireflyModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.FIREFLY)
    abstract fun bindProvider(impl: FireflyProvider): DestinationProvider
}
