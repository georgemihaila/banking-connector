package com.example.bankingconnector.destination.csv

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
abstract class CsvModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.CSV)
    abstract fun bindProvider(impl: CsvProvider): DestinationProvider
}
