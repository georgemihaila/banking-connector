package com.example.bankingconnector.destination.sheets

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
abstract class GoogleSheetsModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.GOOGLE_SHEETS)
    abstract fun bindProvider(impl: GoogleSheetsProvider): DestinationProvider
}
