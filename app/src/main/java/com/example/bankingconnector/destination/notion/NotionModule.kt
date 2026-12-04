package com.example.bankingconnector.destination.notion

import com.example.bankingconnector.destination.DestinationKey
import com.example.bankingconnector.destination.DestinationProvider
import com.example.bankingconnector.destination.DestinationType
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
