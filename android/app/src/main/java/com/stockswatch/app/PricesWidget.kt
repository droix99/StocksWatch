package com.stockswatch.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.ColorFilter
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import java.util.Date

class PricesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PricesWidget()
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Repo.refresh()
    }
}

/** The widget colors for a theme setting; 0 leaves the choice between day and night to the launcher. */
private class Palette(private val theme: Int) {
    val ground = pick(Color.White, Color(0xFF131933))
    val ink = pick(Color(0xFF121833), Color(0xFFECEFFA))
    val soft = pick(Color(0xFF59617F), Color(0xFF9DA6C6))
    val gain = pick(Color(0xFF0A7548), Color(0xFF4ADE9C))
    val loss = pick(Color(0xFFC22B3C), Color(0xFFFF8088))

    private fun pick(day: Color, night: Color) = ColorProvider(if (theme == 2) night else day, if (theme == 1) day else night)
}

private val narrow = DpSize(110.dp, 60.dp)
private val wide = DpSize(230.dp, 60.dp)

class PricesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(narrow, wide))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val state by Repo.state.collectAsState()
            Content(ContextCompat.getContextForLanguage(context), state)
        }
    }

    @Composable
    private fun Content(context: Context, state: AppState) {
        val open = Intent(context, MainActivity::class.java)
        val colors = Palette(state.widgetTheme)
        Column(GlanceModifier.fillMaxSize().appWidgetBackground().background(colors.ground).cornerRadius(24.dp).padding(horizontal = 16.dp).clickable(actionStartActivity(open))) {
            Row(GlanceModifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val time = if (state.updatedAt == 0L) "" else DateFormat.getTimeFormat(context).format(Date(state.updatedAt))
                Text(time, GlanceModifier.defaultWeight(), TextStyle(colors.soft, 12.sp))
                Box(GlanceModifier.size(40.dp).clickable(actionRunCallback<RefreshAction>()), Alignment.CenterEnd) {
                    Image(ImageProvider(R.drawable.ic_refresh), context.getString(R.string.refresh), GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(colors.soft))
                }
            }
            if (state.assets.isEmpty()) {
                Text(context.getString(R.string.widget_empty), style = TextStyle(colors.ink, 14.sp))
            } else {
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(state.assets, { it.symbol.hashCode().toLong() }) { AssetRow(context, state, it, colors) }
                }
            }
        }
    }

    @Composable
    private fun AssetRow(context: Context, state: AppState, a: Asset, colors: Palette) {
        val locale = context.resources.configuration.locales[0]
        val open = Intent(context, MainActivity::class.java).setAction("open:${a.symbol}").putExtra(EXTRA_SYMBOL, a.symbol)
        val tint = if (a.changePct < 0) colors.loss else colors.gain
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 6.dp).clickable(actionStartActivity(open)), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Text(ticker(a), style = TextStyle(colors.ink, 14.sp, FontWeight.Bold), maxLines = 1)
                if (LocalSize.current.width >= wide.width) Text(a.name, style = TextStyle(colors.soft, 12.sp), maxLines = 1)
            }
            if (LocalSize.current.width >= wide.width && a.spark.size > 1) {
                Image(ImageProvider(sparkBitmap(a)), null, GlanceModifier.size(64.dp, 28.dp), colorFilter = ColorFilter.tint(tint))
                Spacer(GlanceModifier.width(12.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(state.price(a)?.let { money(it, state.display, locale) } ?: "–", style = TextStyle(colors.ink, 14.sp, FontWeight.Medium, textAlign = TextAlign.End), maxLines = 1)
                Text(percent(a.changePct, locale), style = TextStyle(tint, 12.sp, textAlign = TextAlign.End), maxLines = 1)
            }
        }
    }

    /** The day's line with a soft area down (or up) to the price it started from. */
    private fun sparkBitmap(a: Asset): Bitmap {
        val w = 192f
        val h = 84f
        val low = minOf(a.spark.min(), a.before)
        val span = (maxOf(a.spark.max(), a.before) - low).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = 4 + (h - 8) * (1 - ((v - low) / span).toFloat())
        val line = Path()
        a.spark.forEachIndexed { i, v ->
            val x = 4 + i * (w - 8) / (a.spark.size - 1)
            if (i == 0) line.moveTo(x, y(v)) else line.lineTo(x, y(v))
        }
        val area = Path(line).apply { lineTo(w - 4, y(a.before)); lineTo(4f, y(a.before)); close() }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        return createBitmap(w.toInt(), h.toInt()).also {
            val canvas = Canvas(it)
            canvas.drawPath(area, paint.apply { alpha = 45 })
            canvas.drawPath(line, paint.apply { alpha = 255; style = Paint.Style.STROKE })
        }
    }
}

/** "BTC-USD" is a Yahoo pair, people know it as BTC. */
fun ticker(a: Asset) = if (a.crypto) a.symbol.substringBefore('-') else a.symbol
