package com.example.moneymatterconnector.destination.csv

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
abstract class CsvModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.CSV)
    abstract fun bindProvider(impl: CsvProvider): DestinationProvider
}
