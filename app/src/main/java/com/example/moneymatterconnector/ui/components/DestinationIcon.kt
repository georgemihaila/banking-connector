package com.example.moneymatterconnector.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.destination.DestinationType

/**
 * A destination's icon: its Material icon in the destination's accent color, on a tinted circle.
 * The accent is lifted toward white on dark surfaces so it stays readable.
 *
 * Sizes in use: 24.dp next to a status pill, 40.dp (default) in list rows, 56.dp at the top of a settings page.
 * The icon is decorative; the destination's name is always shown next to it.
 */
@Composable
fun DestinationIcon(type: DestinationType, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val tint = if (dark) lerp(type.accent, Color.White, 0.35f) else type.accent
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(tint.copy(alpha = if (dark) 0.25f else 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = type.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.55f),
        )
    }
}
