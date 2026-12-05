package com.example.bankingconnector.domain

import com.example.bankingconnector.data.TxType
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Currency
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/** A transaction read out of a notification, before it is stored. Amounts are in minor units (cents, bani). */
data class Draft(
    val type: TxType,
    val amountMinor: Long,
    val currency: String,
    val merchant: String?,
    val cardLast4: String?,
)

object RuleEngine {
    private val GROUP_NAMES = listOf("amount", "currency", "merchant", "card", "date")

    /** The compiled pattern, or null when it is not a valid regular expression. */
    fun compileOrNull(pattern: String): Pattern? = try {
        Pattern.compile(pattern)
    } catch (e: PatternSyntaxException) {
        null
    }

    /** The title and text joined, leaving out a blank part. */
    fun notificationText(title: String, text: String, separator: String = " | "): String =
        listOf(title, text).filter { it.isNotBlank() }.joinToString(separator)

    /** Returns the named groups if [pattern] matches [text], otherwise null. Invalid patterns never match. */
    fun match(pattern: String, text: String): Map<String, String>? {
        val compiled = compileOrNull(pattern) ?: return null
        val m = compiled.matcher(text)
        if (!m.find()) return null
        val groups = mutableMapOf<String, String>()
        for (name in GROUP_NAMES) {
            val value = try {
                m.group(name)
            } catch (e: IllegalArgumentException) {
                null // pattern has no such group
            }
            if (!value.isNullOrBlank()) groups[name] = value.trim()
        }
        return groups
    }

    fun isValid(pattern: String): Boolean = compileOrNull(pattern) != null

    /**
     * The transaction a rule read from a notification. Its currency is the rule's currency group when it has one,
     * otherwise the code written beside the amount in [text], otherwise [defaultCurrency].
     */
    fun draft(groups: Map<String, String>, type: TxType, defaultCurrency: String, text: String? = null): Draft? {
        val amount = groups["amount"]?.let(::parseAmountMinor) ?: return null
        return Draft(
            type = type,
            amountMinor = amount,
            currency = groups["currency"]?.uppercase()
                ?: text?.let { currencyNextToAmount(it, groups["amount"]) }
                ?: defaultCurrency,
            merchant = groups["merchant"],
            cardLast4 = groups["card"]?.takeLast(4),
        )
    }

    private val ISO_CODES: Set<String> by lazy { Currency.getAvailableCurrencies().map { it.currencyCode }.toSet() }

    /**
     * The ISO currency code written right after [amount] (or right before it) in [text], such as "USD" in
     * "6.05 USD", or null when there is none. Only a code beside the amount counts, so a balance in another
     * currency elsewhere in the text is not taken as the transaction's currency.
     */
    fun currencyNextToAmount(text: String, amount: String?): String? {
        if (amount.isNullOrBlank()) return null
        val quoted = Regex.escape(amount.trim())
        val after = Regex("(?<![\\d.,])$quoted(?![\\d])\\s*([A-Z]{3})(?![A-Za-z])")
        val before = Regex("(?<![A-Za-z])([A-Z]{3})\\s*(?<![\\d.,])$quoted(?![\\d])")
        val code = after.find(text)?.groupValues?.get(1) ?: before.find(text)?.groupValues?.get(1) ?: return null
        return code.takeIf { it in ISO_CODES }
    }

    /** Checks that an AI-written pattern matches the notification and extracts the expected amount. */
    fun validates(pattern: String, text: String, expectedAmountMinor: Long): Boolean =
        problem(pattern, text, expectedAmountMinor) == null

    /**
     * Why [pattern] cannot be used on [text], written so it can be sent back to Claude; null when it works.
     * With [expectedAmountMinor] the amount group must also read that amount.
     */
    fun problem(pattern: String?, text: String, expectedAmountMinor: Long?): String? {
        if (pattern.isNullOrBlank()) return "it did not include a regular expression"
        if (!isValid(pattern)) return "the regular expression is not valid"
        val groups = match(pattern, text) ?: return "the regular expression does not match the notification text"
        if (expectedAmountMinor == null) return null
        val raw = groups["amount"] ?: return "the regular expression has no (?<amount>...) group"
        return if (parseAmountMinor(raw) == expectedAmountMinor) null
        else "its amount group read \"$raw\" instead of the real amount"
    }

    /**
     * Parses "1.234,56", "1,234.56", "248.15", "120" into minor units.
     * The last separator followed by 1-2 digits is treated as the decimal point.
     */
    fun parseAmountMinor(raw: String): Long? {
        val s = raw.trim().replace(" ", "").replace(" ", "")
        val last = s.indexOfLast { it == '.' || it == ',' }
        val normalized = if (last >= 0 && s.length - last - 1 in 1..2) {
            s.substring(0, last).replace(".", "").replace(",", "") + "." + s.substring(last + 1)
        } else {
            s.replace(".", "").replace(",", "")
        }
        return try {
            BigDecimal(normalized).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (e: RuntimeException) {
            null
        }
    }
}
