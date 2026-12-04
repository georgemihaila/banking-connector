package com.example.moneymatterconnector.destination

import androidx.annotation.StringRes
import com.example.moneymatterconnector.R

/**
 * Every place a transaction can be sent. Only one is active at a time; the others keep their saved
 * credentials and per-destination picks, so switching back restores them. Stored by name.
 */
enum class DestinationType(@param:StringRes val labelRes: Int) {
    MONEYMATTER(R.string.destination_name_moneymatter),
    YNAB(R.string.destination_name_ynab),
    ACTUAL(R.string.destination_name_actual),
    FIREFLY(R.string.destination_name_firefly),
    LUNCH_MONEY(R.string.destination_name_lunch_money),
    GOOGLE_SHEETS(R.string.destination_name_google_sheets),
    NOTION(R.string.destination_name_notion),
    CSV(R.string.destination_name_csv),
    WEBHOOK(R.string.destination_name_webhook),
}
