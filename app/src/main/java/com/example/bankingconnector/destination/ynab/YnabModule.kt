package com.example.bankingconnector.destination.ynab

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
abstract class YnabModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.YNAB)
    abstract fun bindProvider(impl: YnabProvider): DestinationProvider
}
