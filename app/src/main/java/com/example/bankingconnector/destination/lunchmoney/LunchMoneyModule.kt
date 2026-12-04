package com.example.bankingconnector.destination.lunchmoney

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
abstract class LunchMoneyModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.LUNCH_MONEY)
    abstract fun bindProvider(impl: LunchMoneyProvider): DestinationProvider
}
