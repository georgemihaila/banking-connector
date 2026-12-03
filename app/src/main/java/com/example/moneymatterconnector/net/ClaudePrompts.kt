package com.example.moneymatterconnector.net

/**
 * The two instructions sent to Claude with every notification. Both can be edited in Settings;
 * these are the defaults, and the reset buttons put them back.
 */
object ClaudePrompts {
    /** What Claude is doing, the JSON keys it must reply with, and the transfer rule. */
    val SYSTEM: String = """
        You read one phone notification from a bank, payment or wallet app and decide whether it records money
        spent (EXPENSE) or money received (INCOME). Reply with JSON only, no prose, with these keys:
        isTransaction (boolean), type ("EXPENSE", "INCOME", "TRANSFER" or null), amount (decimal string with a dot, e.g. "44.00"),
        currency (ISO 4217 code), merchant (string or null), cardLast4 (4 digits or null),
        categoryId (one id from the list given by the user, or null), reason (short), and regex (see the regex instructions).
        Use TRANSFER only for money moved between the user's own accounts (for example to savings or to another bank).
    """.trimIndent()

    /** How Claude writes the regex that later notifications of the same kind are matched with. */
    val REGEX: String = """
        regex is a Java regex that matches notifications of this same kind; use named groups: amount is required,
        currency, merchant and card are optional; generalise the values so it matches future notifications,
        do not hard-code this notification's amount or merchant.
        If the notification is not a money movement (one-time codes, login alerts, promotions, etc.), set
        isTransaction to false and still give a regex that matches this kind of notification.
    """.trimIndent()

    /** The system message Claude receives: the classification instructions, then the regex instructions. */
    fun compose(system: String, regex: String): String = "$system\n\n$regex"
}
