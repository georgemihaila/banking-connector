package com.example.moneymatterconnector.destination

import org.junit.Assert.assertEquals
import org.junit.Test

class DestinationTypeIconTest {

    @Test
    fun everyDestinationHasADistinctIcon() {
        val names = DestinationType.entries.map { it.icon.name }
        assertEquals(DestinationType.entries.size, names.distinct().size)
    }

    @Test
    fun everyDestinationHasADistinctAccent() {
        val accents = DestinationType.entries.map { it.accent }
        assertEquals(DestinationType.entries.size, accents.distinct().size)
    }
}
