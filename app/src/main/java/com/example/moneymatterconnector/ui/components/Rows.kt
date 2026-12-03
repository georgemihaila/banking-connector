package com.example.moneymatterconnector.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.ui.theme.extendedColors

/** Secondary text: hints, captions and explanations under a control. */
@Composable
fun MutedText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    Text(text, modifier = modifier, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The outcome of a check: a green or red banner with an icon and the message. */
@Composable
fun ResultText(message: String, ok: Boolean) {
    Surface(
        color = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                contentDescription = null,
                tint = if (ok) extendedColors.success else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(12.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (ok) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

/**
 * Makes a row clickable when [onClick] is given, and responds to a long press when [onLongClick] is given.
 * Without either, the row is inert.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.clickableIf(onClick: (() -> Unit)?, onLongClick: (() -> Unit)? = null): Modifier = when {
    onLongClick != null -> combinedClickable(onClick = onClick ?: {}, onLongClick = onLongClick)
    onClick == null -> this
    else -> clickable(onClick = onClick)
}

/**
 * A list row drawn as a rounded card with the shared row colours. Pass [onClick] to make the whole row
 * tappable. Used by every list of records, apps, rules and settings.
 */
@Composable
fun CardListItem(
    headline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    overline: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        headlineContent = headline,
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickableIf(onClick, onLongClick),
        colors = rowColors(),
        overlineContent = overline,
        leadingContent = leading,
        supportingContent = supporting,
        trailingContent = trailing,
    )
}

/**
 * Adds an empty-state message as the only item of a lazy list, when [show] is true.
 * The texts are string resource ids, resolved inside the item so no call is made while building the list.
 */
fun LazyListScope.emptyStateItem(show: Boolean, icon: ImageVector, @StringRes title: Int, @StringRes body: Int? = null) {
    if (show) item {
        EmptyState(
            icon = icon,
            title = stringResource(title),
            body = body?.let { stringResource(it) },
        )
    }
}
