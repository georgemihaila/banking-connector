package com.example.moneymatterconnector.domain

import com.example.moneymatterconnector.data.TxType
import java.math.BigDecimal
import java.math.RoundingMode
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

    /** Returns the named groups if [pattern] matches [text], otherwise null. Invalid patterns never match. */
    fun match(pattern: String, text: String): Map<String, String>? {
        val compiled = try {
            Pattern.compile(pattern)
        } catch (e: PatternSyntaxException) {
            return null
        }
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

    fun isValid(pattern: String): Boolean = try {
        Pattern.compile(pattern)
        true
    } catch (e: PatternSyntaxException) {
        false
    }

    fun draft(groups: Map<String, String>, type: TxType, defaultCurrency: String): Draft? {
        val amount = groups["amount"]?.let(::parseAmountMinor) ?: return null
        return Draft(
            type = type,
            amountMinor = amount,
            currency = groups["currency"]?.uppercase() ?: defaultCurrency,
            merchant = groups["merchant"],
            cardLast4 = groups["card"]?.takeLast(4),
        )
    }

    /** Checks that an AI-written pattern matches the notification and extracts the expected amount. */
    fun validates(pattern: String, text: String, expectedAmountMinor: Long): Boolean {
        val groups = match(pattern, text) ?: return false
        return groups["amount"]?.let(::parseAmountMinor) == expectedAmountMinor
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
