package com.example.bankingconnector.net

/** A price in US dollars per million tokens. */
data class ModelPrice(val inputPerMillion: Double, val outputPerMillion: Double)

/**
 * What each model costs, from Anthropic's pricing page (standard rates: not batch, not cache, not regional). A model
 * missing here has no price, so Settings shows its tokens without a cost. Update these when Anthropic changes them;
 * the Anthropic console remains the figure you are billed by.
 *
 * Claude Haiku 5.5 has two rates by prompt size. The app's prompts are far below 100,000 tokens, so the lower rate is
 * used.
 */
object ClaudePricing {
    val PRICES: Map<String, ModelPrice> = mapOf(
        "claude-fable-5-2" to ModelPrice(inputPerMillion = 8.0, outputPerMillion = 40.0),
        "claude-opus-5-5" to ModelPrice(inputPerMillion = 4.0, outputPerMillion = 20.0),
        "claude-sonnet-5-5" to ModelPrice(inputPerMillion = 2.0, outputPerMillion = 10.0),
        "claude-haiku-5-5" to ModelPrice(inputPerMillion = 0.10, outputPerMillion = 0.50),
    )

    /** The estimated cost in US dollars of the given tokens, or null when [model] has no price in [prices]. */
    fun cost(
        model: String,
        inputTokens: Long,
        outputTokens: Long,
        prices: Map<String, ModelPrice> = PRICES,
    ): Double? {
        val price = prices[model] ?: return null
        return inputTokens * price.inputPerMillion / TOKENS_PER_MILLION +
            outputTokens * price.outputPerMillion / TOKENS_PER_MILLION
    }

    private const val TOKENS_PER_MILLION = 1_000_000.0
}
