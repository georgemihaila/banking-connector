package com.example.moneymatterconnector.net

import com.example.moneymatterconnector.data.TxType
import kotlinx.serialization.Serializable

@Serializable
data class Category(val id: String, val name: String, val parentId: String? = null)

@Serializable
data class Account(val id: String, val name: String)

/** What Claude returns for one notification. Field names match the JSON the system prompt asks for. */
@Serializable
data class Classification(
    val isTransaction: Boolean = false,
    val type: String? = null,
    val amount: String? = null,
    val currency: String? = null,
    val merchant: String? = null,
    val cardLast4: String? = null,
    val categoryId: String? = null,
    val regex: String? = null,
    val reason: String? = null,
) {
    /** The transaction type Claude named, or null when it named none of expense, income or transfer. */
    fun txType(): TxType? = when (type?.uppercase()) {
        "EXPENSE" -> TxType.EXPENSE
        "INCOME" -> TxType.INCOME
        "TRANSFER" -> TxType.TRANSFER
        else -> null
    }
}
