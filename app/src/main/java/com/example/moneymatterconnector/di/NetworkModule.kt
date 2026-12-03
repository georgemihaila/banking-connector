package com.example.moneymatterconnector.di

import android.content.Context
import com.example.moneymatterconnector.data.Settings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideHttpClient(): OkHttpClient = OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build()

    @Provides
    @Singleton
    fun provideSettings(@ApplicationContext context: Context): Settings = Settings(context)
}
