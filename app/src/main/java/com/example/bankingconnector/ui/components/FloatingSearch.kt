package com.example.bankingconnector.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.bankingconnector.R

/** Width of the open search field. Narrow enough to sit beside the Add rule button on a small phone. */
private val FieldWidth = 248.dp

/**
 * A search control for the corner of a screen. Collapsed, it is a small button with a search icon. Tapped, it
 * turns into a text field with a close button. Closing it, or the Back gesture, collapses it again and clears
 * [query].
 *
 * Stateless: the caller keeps [query] and [expanded], and updates them from [onQueryChange] and [onExpandedChange].
 * Place it where a floating button goes, such as the scaffold's floating action button slot.
 */
@Composable
fun FloatingSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.search),
) {
    val focus = LocalFocusManager.current
    fun close() {
        onQueryChange("")
        onExpandedChange(false)
        focus.clearFocus()
    }
    BackHandler(enabled = expanded) { close() }

    // Set only by a tap on the search button. A field that comes back on screen (after a tab change) must not take focus.
    var focusOnOpen by remember { mutableStateOf(false) }

    AnimatedContent(
        targetState = expanded,
        modifier = modifier,
        contentAlignment = Alignment.CenterEnd,
        transitionSpec = {
            (fadeIn() + expandHorizontally(expandFrom = Alignment.End)) togetherWith
                (fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End))
        },
        label = "floating search",
    ) { open ->
        if (open) {
            SearchField(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = placeholder,
                onClose = { close() },
                focusOnOpen = focusOnOpen,
                onFocusTaken = { focusOnOpen = false },
            )
        } else {
            FloatingActionButton(onClick = {
                focusOnOpen = true
                onExpandedChange(true)
            }) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search))
            }
        }
    }
}

/** The open state: a rounded text field with the query, and a close button at its end. Takes focus when shown. */
@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onClose: () -> Unit,
    focusOnOpen: Boolean,
    onFocusTaken: () -> Unit,
) {
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    // Opening the search puts the cursor in the field, so typing starts at once. Only a tap on the button does this.
    LaunchedEffect(Unit) {
        if (focusOnOpen) {
            requester.requestFocus()
            onFocusTaken()
        }
    }
    // Leaving the screen releases focus, so the keyboard does not come back when the screen does.
    DisposableEffect(Unit) { onDispose { focus.clearFocus() } }

    Surface(
        modifier = Modifier.width(FieldWidth).height(56.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().focusRequester(requester),
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.search_close))
            }
        }
    }
}
