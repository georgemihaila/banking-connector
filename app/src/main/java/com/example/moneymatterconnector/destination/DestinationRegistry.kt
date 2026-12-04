package com.example.moneymatterconnector.destination

import javax.inject.Inject
import javax.inject.Singleton

/** Looks up the destination providers and builds destinations from their saved settings. */
@Singleton
class DestinationRegistry @Inject constructor(
    private val providers: Map<DestinationType, @JvmSuppressWildcards DestinationProvider>,
    private val settings: DestinationSettings,
) {
    /** The destination transactions go to now. */
    val activeType: DestinationType get() = settings.activeDestination

    fun provider(type: DestinationType): DestinationProvider? = providers[type]

    /** True when every required field of [type] has a value. */
    fun isConfigured(type: DestinationType): Boolean {
        val provider = providers[type] ?: return false
        val values = settings.config(type)
        return provider.fields.filter { it.required }.all { !values[it.key].isNullOrBlank() }
    }

    /** The destination built from its saved settings, or null when it is not set up. */
    fun forType(type: DestinationType): Destination? {
        val provider = providers[type] ?: return null
        if (!isConfigured(type)) return null
        return provider.create(settings.config(type), memoFor(type))
    }

    /** The active destination, or null when it is not set up. */
    fun active(): Destination? = forType(activeType)

    private fun memoFor(type: DestinationType): DestinationMemo = object : DestinationMemo {
        override fun get(key: String): String? = settings.memoValue(type, key)
        override fun put(key: String, value: String?) = settings.setMemoValue(type, key, value)
    }
}
