package com.example.moneymatterconnector.destination

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LunchDining
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Webhook
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.moneymatterconnector.R

/**
 * Every place a transaction can be sent. Only one is active at a time; the others keep their saved
 * credentials and per-destination picks, so switching back restores them. Stored by name.
 *
 * [icon] and [accent] are how a destination is shown in lists and headers (see `DestinationIcon`). The icons are
 * generic Material icons that suggest each destination; they are not brand logos.
 */
enum class DestinationType(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    /** A mid-tone color that reads on both light and dark surfaces. Not a brand color. */
    val accent: Color,
) {
    MONEYMATTER(R.string.destination_name_moneymatter, Icons.Filled.AccountBalanceWallet, Color(0xFF3F51B5)),
    YNAB(R.string.destination_name_ynab, Icons.Filled.Savings, Color(0xFF1E88E5)),
    ACTUAL(R.string.destination_name_actual, Icons.Filled.PieChart, Color(0xFF7E57C2)),
    FIREFLY(R.string.destination_name_firefly, Icons.Filled.LocalFireDepartment, Color(0xFFF4511E)),
    LUNCH_MONEY(R.string.destination_name_lunch_money, Icons.Filled.LunchDining, Color(0xFFE0A000)),
    GOOGLE_SHEETS(R.string.destination_name_google_sheets, Icons.Filled.TableChart, Color(0xFF2E9E4F)),
    NOTION(R.string.destination_name_notion, Icons.Filled.Description, Color(0xFF607D8B)),
    CSV(R.string.destination_name_csv, Icons.Filled.InsertDriveFile, Color(0xFF8D6E63)),
    WEBHOOK(R.string.destination_name_webhook, Icons.Filled.Webhook, Color(0xFF00ACC1)),
}
