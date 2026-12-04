package com.example.bankingconnector.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Calls [onLoadMore] when the list is scrolled within [threshold] rows of its end and [enabled] is true. The list
 * keeps asking while it stays near the end, so a page that does not move the end out of reach loads the next one too.
 */
@Composable
fun LazyListState.LoadMoreWhenNearEnd(enabled: Boolean, threshold: Int = 10, onLoadMore: () -> Unit) {
    // The total changes when a page arrives, which is what makes the effect run again.
    val nearEndKey by remember(this, threshold) {
        derivedStateOf {
            val info = layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            if (info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 1 - threshold) info.totalItemsCount else -1
        }
    }
    val latestOnLoadMore by rememberUpdatedState(onLoadMore)
    LaunchedEffect(nearEndKey, enabled) {
        if (enabled && nearEndKey >= 0) latestOnLoadMore()
    }
}

/** A spinner at the end of a list while its next page loads. Nothing when [show] is false. */
fun LazyListScope.pageLoadingItem(show: Boolean) {
    if (show) item {
        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.padding(4.dp))
        }
    }
}
