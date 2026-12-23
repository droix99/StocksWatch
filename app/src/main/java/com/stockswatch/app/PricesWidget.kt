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
import androidx.compose.ui.graphics.toArgb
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

private val ground = ColorProvider(Color.White, Color(0xFF17201C))
private val ink = ColorProvider(Color(0xFF14201B), Color(0xFFE9F0EC))
private val soft = ColorProvider(Color(0xFF5B6962), Color(0xFF9DACA4))
private val gain = ColorProvider(Color(0xFF117A50), Color(0xFF5FD3A0))
private val loss = ColorProvider(Color(0xFFC0392F), Color(0xFFFF8A80))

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
        Column(GlanceModifier.fillMaxSize().appWidgetBackground().background(ground).cornerRadius(24.dp).padding(horizontal = 16.dp).clickable(actionStartActivity(open))) {
            Row(GlanceModifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val time = if (state.updatedAt == 0L) "" else DateFormat.getTimeFormat(context).format(Date(state.updatedAt))
                Text(time, GlanceModifier.defaultWeight(), TextStyle(soft, 12.sp))
                Box(GlanceModifier.size(40.dp).clickable(actionRunCallback<RefreshAction>()), Alignment.CenterEnd) {
                    Image(ImageProvider(R.drawable.ic_refresh), context.getString(R.string.refresh), GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(soft))
                }
            }
            if (state.assets.isEmpty()) {
                Text(context.getString(R.string.widget_empty), style = TextStyle(ink, 14.sp))
            } else {
                LazyColumn(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    items(state.assets, { it.symbol.hashCode().toLong() }) { AssetRow(context, state, it) }
                }
            }
        }
    }

    @Composable
    private fun AssetRow(context: Context, state: AppState, a: Asset) {
        val locale = context.resources.configuration.locales[0]
        val open = Intent(context, MainActivity::class.java).setAction("open:${a.symbol}").putExtra(EXTRA_SYMBOL, a.symbol)
        val tint = if (a.changePct < 0) loss else gain
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 6.dp).clickable(actionStartActivity(open)), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Text(ticker(a), style = TextStyle(ink, 14.sp, FontWeight.Bold), maxLines = 1)
                if (LocalSize.current.width >= wide.width) Text(a.name, style = TextStyle(soft, 12.sp), maxLines = 1)
            }
            if (LocalSize.current.width >= wide.width && a.spark.size > 1) {
                Image(ImageProvider(sparkBitmap(a.spark)), null, GlanceModifier.size(56.dp, 24.dp), colorFilter = ColorFilter.tint(tint))
                Spacer(GlanceModifier.width(12.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(state.price(a)?.let { money(it, state.display, locale) } ?: "–", style = TextStyle(ink, 14.sp, FontWeight.Medium, textAlign = TextAlign.End), maxLines = 1)
                Text(percent(a.changePct, locale), style = TextStyle(tint, 12.sp, textAlign = TextAlign.End), maxLines = 1)
            }
        }
    }

    private fun sparkBitmap(values: List<Double>): Bitmap {
        val w = 112f
        val h = 48f
        val low = values.min()
        val span = (values.max() - low).takeIf { it > 0 } ?: 1.0
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = 3 + i * (w - 6) / (values.size - 1)
            val y = 3 + (h - 6) * (1 - ((v - low) / span).toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.Black.toArgb()
        }
        return createBitmap(w.toInt(), h.toInt()).also { Canvas(it).drawPath(path, paint) }
    }
}

/** "BTC-USD" is a Yahoo pair, people know it as BTC. */
fun ticker(a: Asset) = if (a.crypto) a.symbol.substringBefore('-') else a.symbol
