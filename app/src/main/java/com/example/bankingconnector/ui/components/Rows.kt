package com.example.bankingconnector.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.bankingconnector.ui.theme.extendedColors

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

/** Gap under a row that is part of a group: a little between rows of one group, a full gap after the group. */
private val RowGap = 2.dp
private val GroupGap = 8.dp
private val GroupCorner = 16.dp
private val InnerCorner = 4.dp

/**
 * Where a row sits in a group of rows that share one container. The outer corners of the group are rounded, the
 * inner ones are close to square, and the rows are a couple of dp apart.
 */
enum class GroupPosition(val top: Dp, val bottom: Dp, val gapBelow: Dp) {
    ALONE(GroupCorner, GroupCorner, GroupGap),
    FIRST(GroupCorner, InnerCorner, RowGap),
    MIDDLE(InnerCorner, InnerCorner, RowGap),
    LAST(InnerCorner, GroupCorner, GroupGap),
}

/** The position of the row at [index] in a group of [count] rows. */
fun groupPositionOf(index: Int, count: Int): GroupPosition = when {
    count <= 1 -> GroupPosition.ALONE
    index == 0 -> GroupPosition.FIRST
    index == count - 1 -> GroupPosition.LAST
    else -> GroupPosition.MIDDLE
}

/**
 * The gap under a grouped row. Callers add it on the outside of the row (and of any swipe background), so the
 * row's own container ends exactly at the row.
 */
fun Modifier.groupGap(position: GroupPosition): Modifier = padding(bottom = position.gapBelow)

/** The rounded shape of a row in a group, or the single-card shape when [position] is null. */
fun groupShapeOf(position: GroupPosition?): Shape = RoundedCornerShape(
    topStart = position?.top ?: GroupCorner,
    topEnd = position?.top ?: GroupCorner,
    bottomStart = position?.bottom ?: GroupCorner,
    bottomEnd = position?.bottom ?: GroupCorner,
)

/**
 * Lays out [items] as one group in a lazy list: each row is given its [GroupPosition], so [CardListItem] can round
 * the group's outside corners. The list should not add its own spacing between these rows.
 */
fun <T> LazyListScope.groupedItems(
    items: List<T>,
    key: (T) -> Any,
    content: @Composable LazyItemScope.(T, GroupPosition) -> Unit,
) {
    itemsIndexed(items, key = { _, item -> key(item) }) { index, item ->
        content(item, groupPositionOf(index, items.size))
    }
}

/**
 * A list row drawn on the shared row colour. Pass [onClick] to make the whole row tappable. Used by every list of
 * records, apps, rules and settings. With a [position] the row is part of a group (see [groupedItems]); without one it
 * is a single card and adds no spacing of its own.
 */
@Composable
fun CardListItem(
    headline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    position: GroupPosition? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    overline: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(groupShapeOf(position))
            .background(scheme.surfaceContainerLow)
            .clickableIf(onClick, onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(Modifier.padding(end = 12.dp)) { leading() }
        }
        Column(Modifier.weight(1f)) {
            if (overline != null) {
                CompositionLocalProvider(
                    LocalContentColor provides scheme.onSurfaceVariant,
                    LocalTextStyle provides MaterialTheme.typography.labelSmall,
                ) { overline() }
            }
            CompositionLocalProvider(
                LocalContentColor provides scheme.onSurface,
                LocalTextStyle provides MaterialTheme.typography.bodyLarge,
            ) { headline() }
            if (supporting != null) {
                CompositionLocalProvider(
                    LocalContentColor provides scheme.onSurfaceVariant,
                    LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                ) { Box(Modifier.padding(top = 2.dp)) { supporting() } }
            }
        }
        if (trailing != null) {
            Box(Modifier.padding(start = 12.dp)) { trailing() }
        }
    }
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
