package com.example.bankingconnector.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.bankingconnector.R

/** The app-wide snackbar host. BankingConnectorApp provides it; every scaffold here shows it. */
val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState> {
    error("No SnackbarHostState provided")
}

/**
 * Scaffold for the five tab screens. A compact header, so the list starts near the top of the screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopLevelScaffold(
    title: String,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    if (subtitle == null) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                    } else {
                        Column {
                            Text(title, style = MaterialTheme.typography.titleLarge)
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = actions,
            )
        },
        floatingActionButton = floatingActionButton,
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(LocalSnackbarHostState.current) },
        content = content,
    )
}

/** Scaffold for pages opened from a tab (settings details, rule editor, simulate). Back arrow, actions and an optional bottom bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubPageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                actions = actions,
            )
        },
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(LocalSnackbarHostState.current) },
        content = content,
    )
}

/**
 * Padding for a scrolling list inside a scaffold: the scaffold's insets (bars, edge-to-edge) plus the
 * side and bottom margins used across the app. Pass it as `contentPadding` instead of padding the list.
 */
@Composable
fun listContentPadding(inner: PaddingValues, extraTop: Dp = 8.dp, extraBottom: Dp = 16.dp): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues.Absolute(
        left = inner.calculateLeftPadding(direction) + 16.dp,
        top = inner.calculateTopPadding() + extraTop,
        right = inner.calculateRightPadding(direction) + 16.dp,
        bottom = inner.calculateBottomPadding() + extraBottom,
    )
}

/** A scrolling form inside a sub-page: the page's inset, then the fields with a fixed gap between them. */
@Composable
fun FormColumn(
    padding: PaddingValues,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** The Save action in a sub-page's top bar. */
@Composable
fun SaveAction(enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(enabled = enabled, onClick = onClick) { Text(stringResource(R.string.action_save)) }
}
