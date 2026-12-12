package com.example.bankingconnector.ui.outbox

import com.example.bankingconnector.data.TransactionRecord
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.ui.components.formatMoney

/**
 * The money sent in [group]: the sum of its expenses, per currency, in the order each currency first appears. Income
 * is not sent money. A transfer is stored as an expense and an income, so only the expense leg counts it once.
 */
fun sentTotalsByCurrency(group: List<TransactionRecord>): Map<String, Long> =
    group.filter { it.type == TxType.EXPENSE }
        .groupBy { it.currency }
        .mapValues { (_, txs) -> txs.sumOf { it.amountMinor } }

/** The day's total as text, such as "RON 12.50" or "RON 12.50 + EUR 3.00"; null when nothing was sent that day. */
fun sentTotalLabel(group: List<TransactionRecord>): String? =
    sentTotalsByCurrency(group).takeIf { it.isNotEmpty() }
        ?.entries?.joinToString(" + ") { (currency, amount) -> formatMoney(amount, currency) }
