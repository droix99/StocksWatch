package com.stockswatch.app

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF7FE0B5), onPrimary = Color(0xFF00382A),
        primaryContainer = Color(0xFF1D4D3C), onPrimaryContainer = Color(0xFFC6F5DE),
        secondary = Color(0xFF7FE0B5), secondaryContainer = Color(0xFF26352E), onSecondaryContainer = Color(0xFFD5E8DE),
        background = Color(0xFF0D1311), onBackground = Color(0xFFE9F0EC),
        surface = Color(0xFF0D1311), onSurface = Color(0xFFE9F0EC), onSurfaceVariant = Color(0xFF9DACA4),
        surfaceContainerLow = Color(0xFF141C19), surfaceContainer = Color(0xFF17201C),
        surfaceContainerHigh = Color(0xFF1D2824), surfaceContainerHighest = Color(0xFF26322D),
        outline = Color(0xFF6D7C74), outlineVariant = Color(0xFF26322D), error = Color(0xFFFF8A80),
    ) else lightColorScheme(
        primary = Color(0xFF0E6B4F), onPrimary = Color.White,
        primaryContainer = Color(0xFFCDEBDD), onPrimaryContainer = Color(0xFF00382A),
        secondary = Color(0xFF0E6B4F), secondaryContainer = Color(0xFFDDEBE3), onSecondaryContainer = Color(0xFF14352A),
        background = Color(0xFFF6F8F5), onBackground = Color(0xFF14201B),
        surface = Color(0xFFF6F8F5), onSurface = Color(0xFF14201B), onSurfaceVariant = Color(0xFF5B6962),
        surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFEDF1ED),
        surfaceContainerHigh = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFE2E8E3),
        outline = Color(0xFF7A8981), outlineVariant = Color(0xFFDFE6E1), error = Color(0xFFC0392F),
    )
    MaterialTheme(scheme, content = content)
}

@Composable
fun trendColor(change: Double): Color = when {
    change < 0 -> MaterialTheme.colorScheme.error
    isSystemInDarkTheme() -> Color(0xFF5FD3A0)
    else -> Color(0xFF117A50)
}

@Composable
fun currentLocale() = LocalConfiguration.current.locales[0]

@Composable
fun AppIcon(@DrawableRes id: Int, label: String?, modifier: Modifier = Modifier.size(24.dp)) =
    Icon(painterResource(id), label, modifier)

@Composable
fun Badge(text: String, size: Dp = 40.dp) {
    Box(Modifier.size(size).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
        Text(text.take(1), color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun CurrencySwitch(selected: String, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier) {
        listOf("USD", "EUR").forEachIndexed { i, code ->
            SegmentedButton(
                selected = selected == code,
                onClick = { Repo.update { it.copy(display = code) } },
                shape = SegmentedButtonDefaults.itemShape(i, 2),
                icon = {},
            ) { Text(code, maxLines = 1) }
        }
    }
}

/** A price line. With [fill] it also gets a soft area under it. */
@Composable
fun PriceLine(values: List<Double>, color: Color, modifier: Modifier, fill: Boolean = false) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val stroke = (if (fill) 2.5.dp else 1.5.dp).toPx()
        val low = values.min()
        val span = (values.max() - low).takeIf { it > 0 } ?: 1.0
        val points = values.mapIndexed { i, v ->
            Offset(i * size.width / (values.size - 1), stroke + (size.height - 2 * stroke) * (1 - ((v - low) / span).toFloat()))
        }
        val line = Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
        }
        if (fill) {
            val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
        }
        drawPath(line, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Asks for a number. [preview] says what the typed number means; null means it cannot be saved. */
@Composable
fun NumberDialog(
    title: String,
    label: String,
    initial: String = "",
    suffix: String? = null,
    preview: @Composable (Double) -> String?,
    onDismiss: () -> Unit,
    onSave: (Double) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val number = parseNumber(text)
    val meaning = number?.let { preview(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    text, { text = it }, Modifier.focusRequester(focus),
                    label = { Text(label) },
                    suffix = suffix?.let { { Text(it) } },
                    singleLine = true,
                    isError = text.isNotEmpty() && number == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(meaning.orEmpty(), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton({ onSave(number!!) }, enabled = meaning != null) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}
