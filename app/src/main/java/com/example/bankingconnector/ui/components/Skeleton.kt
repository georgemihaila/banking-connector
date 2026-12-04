package com.example.bankingconnector.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/** Placeholder rows shown while a list's first page loads, so the page does not sit blank. */
fun LazyListScope.skeletonRows(count: Int = 5) {
    items(count) { index -> SkeletonRow(groupPositionOf(index, count)) }
}

/** One placeholder row, pulsing softly until the real content replaces it. */
@Composable
fun SkeletonRow(position: GroupPosition? = null) {
    val pulse = rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeleton-alpha",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(bottom = position?.gapBelow ?: 0.dp)
            .clip(groupShapeOf(position))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .height(44.dp)
            .alpha(pulse.value),
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.6f)
                .height(14.dp)
                .clip(groupShapeOf(null))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
    }
}
