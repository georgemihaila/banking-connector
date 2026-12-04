package com.example.moneymatterconnector.destination.webhook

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
abstract class WebhookModule {

    @Binds
    @IntoMap
    @DestinationKey(DestinationType.WEBHOOK)
    abstract fun bindProvider(impl: WebhookProvider): DestinationProvider
}
