package com.example.bankingconnector.ui.components

import com.example.bankingconnector.data.TransactionRecord
import android.content.Context
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.util.LruCache
import com.example.bankingconnector.R
import com.example.bankingconnector.data.TxType
import com.example.bankingconnector.ui.theme.AmountStyle
import com.example.bankingconnector.ui.theme.extendedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Calendar
import java.util.Currency
import java.util.Date
import java.util.Locale

// ---- Money -------------------------------------------------------------------------------------

/** Formats minor units (cents, bani) in the currency's own precision, e.g. "RON 12.50". */
fun formatMoney(amountMinor: Long, currencyCode: String): String = try {
    val currency = Currency.getInstance(currencyCode)
    val major = BigDecimal.valueOf(Math.abs(amountMinor), currency.defaultFractionDigits)
    NumberFormat.getCurrencyInstance(Locale.getDefault()).apply { this.currency = currency }.format(major)
} catch (e: IllegalArgumentException) {
    "$currencyCode " + BigDecimal.valueOf(Math.abs(amountMinor), 2).toPlainString()
}

/** Money in or out: income is green with a plus, everything else is red with a minus sign. */
@Composable
fun AmountText(
    amountMinor: Long,
    currencyCode: String,
    type: TxType,
    modifier: Modifier = Modifier,
    style: TextStyle = AmountStyle,
) {
    val color = when (type) {
        TxType.INCOME -> extendedColors.income
        TxType.EXPENSE, TxType.TRANSFER -> extendedColors.expense
        TxType.IGNORE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val sign = if (type == TxType.INCOME) "+" else "−"
    Text(
        text = sign + formatMoney(amountMinor, currencyCode),
        style = style,
        color = color,
        modifier = modifier,
    )
}

// ---- Status ------------------------------------------------------------------------------------

enum class Tone { NEUTRAL, PRIMARY, SUCCESS, WARNING, ERROR }

/**
 * A small tonal label, for statuses such as "Sent", "Needs approval" or "Trusted". Each tone also has its own icon,
 * so the status does not depend on the colour alone.
 */
@Composable
fun StatusPill(label: String, modifier: Modifier = Modifier, tone: Tone = Tone.NEUTRAL) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        Tone.NEUTRAL -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
        Tone.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
        Tone.SUCCESS -> scheme.primaryContainer.copy(alpha = 0.6f) to extendedColors.success
        Tone.WARNING -> extendedColors.warningContainer to extendedColors.onWarningContainer
        Tone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
    }
    val icon = when (tone) {
        Tone.NEUTRAL, Tone.PRIMARY -> Icons.Filled.Circle
        Tone.SUCCESS -> Icons.Filled.CheckCircle
        Tone.WARNING -> Icons.Filled.Schedule
        Tone.ERROR -> Icons.Filled.ErrorOutline
    }
    Surface(modifier = modifier, shape = CircleShape, color = container, contentColor = content) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(4.dp))
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

// ---- App icons ---------------------------------------------------------------------------------

/** Icons are decoded once and kept, so scrolling a long list does not reload them. */
private val iconCache = LruCache<String, ImageBitmap>(64)

/** The source app's icon, or a neutral placeholder while it loads or when the app is gone. */
@Composable
fun AppIcon(packageName: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(initialValue = iconCache.get(packageName), packageName) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadIcon(context, packageName) }
            if (loaded != null) iconCache.put(packageName, loaded)
            value = loaded
        }
    }
    val bitmap = icon
    Box(
        modifier = modifier
            .size(size)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(size / 4)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(size / 8),
            )
        } else {
            Icon(
                Icons.Filled.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size / 2),
            )
        }
    }
}

private fun loadIcon(context: Context, pkg: String): ImageBitmap? = try {
    context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
} catch (e: PackageManager.NameNotFoundException) {
    null
}

// ---- Layout helpers ----------------------------------------------------------------------------

/** Icon, title and optional body and action, for lists with nothing in them yet. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The icon sits in a tonal circle, so an empty page still has a clear focal point.
        Box(
            Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        body?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        action?.let {
            Column(Modifier.padding(top = 8.dp)) { it() }
        }
    }
}

/** Header for a group inside a list, such as a settings group or an outbox section. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/**
 * Sticky day header for lists: "Today", "Yesterday", or the date. [total], when given, is shown in parentheses after
 * the day, such as "Today (RON 12.50)".
 */
@Composable
fun DayHeader(startOfDayMillis: Long, modifier: Modifier = Modifier, total: String? = null) {
    val today = startOfDay(System.currentTimeMillis())
    val days = Math.round((today - startOfDayMillis) / DAY_MS.toDouble())
    val day = when (days) {
        0L -> stringResource(R.string.day_today)
        1L -> stringResource(R.string.day_yesterday)
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(startOfDayMillis))
    }
    Text(
        text = if (total == null) day else "$day ($total)",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Groups already-sorted items by calendar day, keeping their order. */
fun <T> groupByDay(items: List<T>, timeOf: (T) -> Long): List<Pair<Long, List<T>>> =
    items.groupBy { startOfDay(timeOf(it)) }.toList()

fun startOfDay(ms: Long): Long = Calendar.getInstance().run {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    timeInMillis
}

/** "5 min ago", "2 hr ago", "Yesterday". Callers handle the never-happened case themselves. */
fun relativeTime(ms: Long, now: Long = System.currentTimeMillis()): String =
    DateUtils.getRelativeTimeSpanString(ms, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()

/** Clock time for a row, e.g. "14:05" or "3 Dec 14:05" depending on the locale. */
fun shortDateTime(ms: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

/** Changes each time the screen comes back to the foreground, so status read from the system stays fresh. */
@Composable
fun rememberResumeKey(): Int {
    val lifecycleOwner = LocalLifecycleOwner.current
    var key by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) key++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return key
}

private const val DAY_MS = 86_400_000L

/** Money for a transaction; see the amount-and-type overload above. */
@Composable
fun AmountText(
    tx: TransactionRecord,
    modifier: Modifier = Modifier,
    style: TextStyle = AmountStyle,
) = AmountText(tx.amountMinor, tx.currency, tx.type, modifier, style)

/** The merchant of a transaction, or "Unknown merchant" when none was read. */
@Composable
fun merchantLabel(tx: TransactionRecord?): String = tx?.merchant ?: stringResource(R.string.unknown_merchant)

/** A relative time, or "Never" when [ms] is 0, meaning nothing has happened yet. */
@Composable
fun relativeTimeOrNever(ms: Long, now: Long = System.currentTimeMillis()): String =
    if (ms == 0L) stringResource(R.string.time_never) else relativeTime(ms, now)
