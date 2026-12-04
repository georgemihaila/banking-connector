package com.example.bankingconnector.destination.moneymatter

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
abstract class MoneyMatterModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.MONEYMATTER)
    abstract fun bindProvider(impl: MoneyMatterProvider): DestinationProvider
}
