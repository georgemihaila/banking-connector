package com.example.moneymatterconnector.destination.notion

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
abstract class NotionModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.NOTION)
    abstract fun bindProvider(impl: NotionProvider): DestinationProvider
}
