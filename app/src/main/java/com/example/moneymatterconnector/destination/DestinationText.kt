package com.example.moneymatterconnector.destination

import android.content.Context
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Text for messages built outside a screen: destination names, and formatted strings that name one. */
interface DestinationText {
    fun nameOf(type: DestinationType): String
    fun format(@StringRes id: Int, vararg args: Any): String
}

@Singleton
class AndroidDestinationText @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : DestinationText {
    override fun nameOf(type: DestinationType): String = context.getString(type.labelRes)
    override fun format(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)
}
