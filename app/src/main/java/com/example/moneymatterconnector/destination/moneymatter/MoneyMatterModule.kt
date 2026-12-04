package com.example.moneymatterconnector.destination.moneymatter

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
abstract class MoneyMatterModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.MONEYMATTER)
    abstract fun bindProvider(impl: MoneyMatterProvider): DestinationProvider
}
