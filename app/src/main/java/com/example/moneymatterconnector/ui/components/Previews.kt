package com.example.moneymatterconnector.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.destination.DestinationType
import com.example.moneymatterconnector.ui.theme.MoneymatterConnectorTheme

// Light and dark previews for the shared components. Android Studio shows them in the Preview pane.

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StatusPillPreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill("Transaction", tone = Tone.SUCCESS)
                StatusPill("Needs attention", tone = Tone.WARNING)
                StatusPill("Error", tone = Tone.ERROR)
                StatusPill("Neutral")
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AmountTextPreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountText(125_000, "RON", TxType.INCOME)
                AmountText(4_250, "RON", TxType.EXPENSE)
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EmptyStatePreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        Surface {
            EmptyState(
                icon = Icons.Filled.DoneAll,
                title = "All caught up",
                body = "Expenses Claude found for the first time show up here.",
            )
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SectionTitlePreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            SectionTitle("Monitored (3)")
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DestinationIconPreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DestinationType.entries.chunked(5).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { DestinationIcon(it, size = 40.dp) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    DestinationIcon(DestinationType.YNAB, size = 24.dp)
                    DestinationIcon(DestinationType.YNAB, size = 40.dp)
                    DestinationIcon(DestinationType.YNAB, size = 56.dp)
                }
            }
        }
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FloatingSearchPreview() {
    MoneymatterConnectorTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FloatingSearch(query = "", onQueryChange = {}, expanded = false, onExpandedChange = {})
                FloatingSearch(query = "grocer", onQueryChange = {}, expanded = true, onExpandedChange = {})
            }
        }
    }
}
