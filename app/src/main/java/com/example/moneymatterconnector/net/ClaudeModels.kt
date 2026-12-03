package com.example.moneymatterconnector.net

/** The Claude models offered in Settings, by the IDs the API takes. */
object ClaudeModels {
    val ALL: List<String> = listOf(
        "claude-fable-5-2",
        "claude-opus-5-5",
        "claude-sonnet-5-5",
        "claude-haiku-5-5",
    )

    /**
     * The dropdown choices. A model saved earlier that is not in [ALL] is kept at the top, so editing
     * the page never silently replaces it.
     */
    fun options(current: String): List<Pair<String?, String>> {
        val models = if (current.isBlank() || current in ALL) ALL else listOf(current) + ALL
        return models.map { it to it }
    }
}
