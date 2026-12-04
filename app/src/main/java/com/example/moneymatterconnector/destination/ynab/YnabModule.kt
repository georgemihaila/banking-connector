package com.example.moneymatterconnector.destination.ynab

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
abstract class YnabModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.YNAB)
    abstract fun bindProvider(impl: YnabProvider): DestinationProvider
}
