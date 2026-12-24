package com.stockswatch.app

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// Green (tertiary) and red (error) are kept for price movement; everything else in the interface is blue.
private val light = lightColorScheme(
    primary = Color(0xFF3346C8), onPrimary = Color.White, primaryContainer = Color(0xFFE0E5FF), onPrimaryContainer = Color(0xFF17246F),
    secondary = Color(0xFF3346C8), secondaryContainer = Color(0xFFE0E5FF), onSecondaryContainer = Color(0xFF17246F),
    tertiary = Color(0xFF0A7548), error = Color(0xFFC22B3C),
    background = Color(0xFFF2F4F9), onBackground = Color(0xFF121833),
    surface = Color(0xFFF2F4F9), onSurface = Color(0xFF121833), onSurfaceVariant = Color(0xFF59617F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE6E9F3),
    outline = Color(0xFF8189A6), outlineVariant = Color(0xFFE3E6F0),
)
private val dark = darkColorScheme(
    primary = Color(0xFFB3BEFF), onPrimary = Color(0xFF17246F), primaryContainer = Color(0xFF28336F), onPrimaryContainer = Color(0xFFE0E5FF),
    secondary = Color(0xFFB3BEFF), secondaryContainer = Color(0xFF28336F), onSecondaryContainer = Color(0xFFE0E5FF),
    tertiary = Color(0xFF4ADE9C), error = Color(0xFFFF8088),
    background = Color(0xFF0A0E1C), onBackground = Color(0xFFECEFFA),
    surface = Color(0xFF0A0E1C), onSurface = Color(0xFFECEFFA), onSurfaceVariant = Color(0xFF9DA6C6),
    surfaceContainerLowest = Color(0xFF0A0E1C), surfaceContainerLow = Color(0xFF131933), surfaceContainer = Color(0xFF10152B),
    surfaceContainerHigh = Color(0xFF1A2142), surfaceContainerHighest = Color(0xFF232B52),
    outline = Color(0xFF6A7396), outlineVariant = Color(0xFF232A4A),
)

/** The dark blue panel for the main figure and chart, the same in both themes. Its secondary color marks alert targets. */
private val board = dark.copy(
    surface = Color(0xFF151C42), onSurface = Color.White, onSurfaceVariant = Color(0xFFAEB7DC),
    secondary = Color(0xFFFFC857), outlineVariant = Color(0xFF29325F), surfaceContainerHighest = Color(0xFF232C5C),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(if (isSystemInDarkTheme()) dark else light, content = content)

@Composable
fun Board(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = MaterialTheme(board) {
    Surface(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), RoundedCornerShape(28.dp), board.surface, board.onSurface) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

/** A plain white section with a title and an optional action beside it. */
@Composable
fun Panel(title: String, action: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = if (action == null) 16.dp else 6.dp, bottom = if (action == null) 16.dp else 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = if (action == null) 8.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                action?.invoke()
            }
            content()
        }
    }

@Composable
fun trendColor(change: Double): Color = when {
    abs(change) < 0.005 -> MaterialTheme.colorScheme.onSurfaceVariant
    change < 0 -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.tertiary
}

/** A signed change on a soft tint of its color. */
@Composable
fun ChangePill(text: String, change: Double, style: TextStyle = MaterialTheme.typography.labelMedium) {
    val color = trendColor(change)
    Text(
        text, Modifier.background(color.copy(alpha = 0.13f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color, style = style.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.SemiBold, maxLines = 1,
    )
}

/** The text color for a price: it flashes green or red when the price moves, then fades back. */
@Composable
fun movingColor(price: Double): Color {
    var last by remember { mutableDoubleStateOf(price) }
    var up by remember { mutableStateOf(true) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(price) {
        if (price == last) return@LaunchedEffect
        up = price > last
        last = price
        flash.snapTo(1f)
        flash.animateTo(0f, tween(1800))
    }
    return lerp(MaterialTheme.colorScheme.onSurface, trendColor(if (up) 1.0 else -1.0), flash.value)
}

@Composable
fun currentLocale() = LocalConfiguration.current.locales[0]

@Composable
fun AppIcon(@DrawableRes id: Int, label: String?, modifier: Modifier = Modifier.size(24.dp)) =
    Icon(painterResource(id), label, modifier)

/** One choice out of a few. With an icon the label is only read aloud. */
data class Option<T>(val value: T, val label: String, @param:DrawableRes val icon: Int? = null)

@Composable
fun <T> Segments(options: List<Option<T>>, selected: T, modifier: Modifier = Modifier, stretch: Boolean = false, onSelect: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.background(colors.surfaceContainerHighest, RoundedCornerShape(14.dp)).padding(3.dp).selectableGroup()) {
        options.forEach { o ->
            val on = o.value == selected
            Box(
                (if (stretch) Modifier.weight(1f) else Modifier).heightIn(min = 40.dp).widthIn(min = 44.dp).clip(RoundedCornerShape(11.dp))
                    .background(if (on) colors.primary else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onSelect(o.value) }.padding(horizontal = 8.dp),
                Alignment.Center,
            ) {
                val ink = if (on) colors.onPrimary else colors.onSurfaceVariant
                if (o.icon != null) Icon(painterResource(o.icon), o.label, Modifier.size(20.dp), ink)
                else Text(o.label, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
fun CurrencySwitch(selected: String) =
    Segments(listOf(Option("USD", "USD"), Option("EUR", "EUR")), selected) { code -> Repo.update { it.copy(display = code) } }

/** Where [now] stands between the lowest and the highest price. */
@Composable
fun RangeMeter(label: String, low: Double, high: Double, now: Double, show: (Double) -> String) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(vertical = 8.dp).semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(12.dp)) {
            val r = size.height / 2
            val x = r + (size.width - 2 * r) * (if (high > low) ((now - low) / (high - low)).toFloat().coerceIn(0f, 1f) else 0.5f)
            fun bar(color: Color, to: Float) = drawLine(color, Offset(r / 2, r), Offset(to, r), 6.dp.toPx(), StrokeCap.Round)
            bar(colors.surfaceContainerHighest, size.width - r / 2)
            bar(colors.primary.copy(alpha = 0.35f), x)
            drawCircle(colors.surfaceContainerLow, r + 2.dp.toPx(), Offset(x, r))
            drawCircle(colors.primary, r, Offset(x, r))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            for (v in listOf(low, high)) Text(show(v), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun NumberField(text: String, onText: (String) -> Unit, label: String, suffix: String?, modifier: Modifier = Modifier) = OutlinedTextField(
    text, onText, modifier.fillMaxWidth(),
    label = { Text(label) },
    suffix = suffix?.let { { Text(it) } },
    singleLine = true,
    isError = text.isNotEmpty() && parseNumber(text) == null,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
)

/** Asks for a number. [quick] are labels with the text they fill in; [preview] says what the typed number means; null means it cannot be saved. Another [label] starts over. */
@Composable
fun NumberDialog(
    title: String,
    label: String,
    suffix: String,
    quick: List<Pair<String, String>> = emptyList(),
    top: @Composable () -> Unit = {},
    preview: @Composable (Double) -> String?,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    var text by rememberSaveable(label) { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val number = parseNumber(text)
    val meaning = number?.let { preview(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                top()
                NumberField(text, { text = it }, label, suffix, Modifier.focusRequester(focus))
                if (quick.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(6.dp)) {
                    quick.forEach { (label, value) ->
                        Surface({ text = value }, Modifier.weight(1f), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                            Text(label, Modifier.padding(vertical = 10.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                Text(meaning.orEmpty(), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton({ onSave(number!!) }, enabled = meaning != null) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
