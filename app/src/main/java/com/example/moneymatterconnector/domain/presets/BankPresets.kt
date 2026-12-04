package com.example.moneymatterconnector.domain.presets

/**
 * The bank presets that ship with the app. Each bank lives in its own file under `banks/` and is added to [all].
 * See docs/contributing-presets.md.
 *
 * A bank file looks like this (this one is an example and is not registered):
 * ```
 * val ExampleBankPreset = BankPreset(
 *     packageName = "com.example.bank",
 *     displayName = "Example Bank",
 *     country = "RO",
 *     rules = listOf(
 *         PresetRule(
 *             pattern = """Paid (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3}) at (?<merchant>[^.]+)""",
 *             type = TxType.EXPENSE,
 *             description = "Card payments",
 *             samples = listOf(
 *                 PresetSample(
 *                     text = "Paid 44.00 RON at EXAMPLE SHOP.",
 *                     amount = "44.00",
 *                     currency = "RON",
 *                     merchant = "EXAMPLE SHOP",
 *                 ),
 *             ),
 *         ),
 *     ),
 * )
 * ```
 * Then add `ExampleBankPreset` to the list below.
 */
object BankPresets {
    /** Every registered preset. The list starts empty: no bank's patterns ship until they have been checked. */
    val all: List<BankPreset> = listOf()

    /** The preset for [packageName], or null when no preset covers that app. */
    fun forPackage(packageName: String, presets: List<BankPreset> = all): BankPreset? =
        presets.firstOrNull { it.packageName == packageName }
}
