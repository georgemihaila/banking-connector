package com.example.bankingconnector.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.example.bankingconnector.R
import com.example.bankingconnector.data.NotifStatus
import com.example.bankingconnector.data.ReviewMode
import com.example.bankingconnector.data.TxState
import com.example.bankingconnector.data.TxType

@Composable
@ReadOnlyComposable
fun notifStatusLabel(status: NotifStatus): String = stringResource(
    when (status) {
        NotifStatus.NEW -> R.string.status_new
        NotifStatus.IGNORED -> R.string.status_ignored
        NotifStatus.UNCLASSIFIED -> R.string.status_needs_attention
        NotifStatus.DUPLICATE -> R.string.status_duplicate
        NotifStatus.TRANSACTION -> R.string.status_transaction
    }
)

fun notifStatusTone(status: NotifStatus): Tone = when (status) {
    NotifStatus.NEW -> Tone.PRIMARY
    NotifStatus.IGNORED, NotifStatus.DUPLICATE -> Tone.NEUTRAL
    NotifStatus.UNCLASSIFIED -> Tone.WARNING
    NotifStatus.TRANSACTION -> Tone.SUCCESS
}

@Composable
@ReadOnlyComposable
fun txStateLabel(state: TxState): String = stringResource(
    when (state) {
        TxState.PENDING_REVIEW -> R.string.state_pending_review
        TxState.QUEUED -> R.string.state_queued
        TxState.SENT -> R.string.state_sent
        TxState.REJECTED -> R.string.state_rejected
    }
)

@Composable
@ReadOnlyComposable
fun txTypeLabel(type: TxType): String = stringResource(
    when (type) {
        TxType.EXPENSE -> R.string.type_expense
        TxType.INCOME -> R.string.type_income
        TxType.TRANSFER -> R.string.type_transfer
        TxType.IGNORE -> R.string.type_ignore
    }
)

@Composable
@ReadOnlyComposable
fun reviewModeLabel(mode: ReviewMode): String = stringResource(
    when (mode) {
        ReviewMode.AUTO_TRUSTED -> R.string.review_auto_trusted
        ReviewMode.ALWAYS_REVIEW -> R.string.review_always_review
        ReviewMode.ALWAYS_AUTO -> R.string.review_always_auto
    }
)
