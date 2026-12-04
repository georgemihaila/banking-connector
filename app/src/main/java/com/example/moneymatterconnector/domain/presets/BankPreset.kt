package com.example.moneymatterconnector.domain.presets

import com.example.moneymatterconnector.data.TxType

/**
 * Default rules for one banking app, so a user can import them instead of writing regular expressions. A preset is
 * data only: nothing is saved until the user imports it on the Apps screen.
 *
 * See docs/contributing-presets.md for how to add one.
 */
data class BankPreset(
    /** The Android application id of the bank's app, e.g. "com.example.bank". */
    val packageName: String,
    val displayName: String,
    /** ISO 3166 country code, if the bank is country-specific. */
    val country: String? = null,
    /** A region within the country, if useful. */
    val region: String? = null,
    /** A short note for maintainers, such as the app version the patterns were checked against. Not shown to users. */
    val maintainerNote: String? = null,
    val rules: List<PresetRule>,
)

/**
 * One default rule. [pattern] is a Java regular expression with the same named groups the rule engine reads:
 * `amount` (required), and optionally `currency`, `merchant`, `card` and `date`.
 */
data class PresetRule(
    val pattern: String,
    val type: TxType,
    /** A short description of what the rule catches, shown to the user before import. */
    val description: String,
    /** Example notifications the pattern must match. At least one. */
    val samples: List<PresetSample>,
)

/**
 * An example notification and what the rule should read from it. Checked by the unit tests, so the expectations
 * are the real values. Personal data must be removed before it is committed.
 */
data class PresetSample(
    val text: String,
    /** The amount as the notification writes it, such as "44.00" or "1.234,50". */
    val amount: String,
    /** The expected currency code, such as "RON". Null leaves the currency unchecked. */
    val currency: String? = null,
    /** The expected merchant name. Null leaves the merchant unchecked. */
    val merchant: String? = null,
)
