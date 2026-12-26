package com.stockswatch.app

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.MathContext
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

const val COFFEE_URL = "https://buymeacoffee.com/zgr0sf6qzi"
const val AUTHOR_URL = "https://www.linkedin.com/in/matejbudja"
const val DOWNLOAD_URL = "https://github.com/droix99/StocksWatch/releases/latest"
const val RELEASE_API = "https://api.github.com/repos/droix99/StocksWatch/releases/latest"

/** Stands in for amounts and quantities while they are hidden. */
private const val HIDDEN = "•••"

private val popular = listOf(
    Hit("BTC-USD", "Bitcoin", true, ""), Hit("ETH-USD", "Ethereum", true, ""), Hit("SOL-USD", "Solana", true, ""),
    Hit("AAPL", "Apple Inc.", false, "NASDAQ"), Hit("NVDA", "NVIDIA Corporation", false, "NASDAQ"),
    Hit("TSLA", "Tesla, Inc.", false, "NASDAQ"), Hit("SAP.DE", "SAP SE", false, "XETRA"), Hit("VOO", "Vanguard S&P 500 ETF", false, "NYSEArca"),
)

@Composable
fun AppScreen(symbol: String?, open: (String?) -> Unit) {
    val state by Repo.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openHere by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(symbol) { // from a notification or the widget
        if (symbol != null) { openHere = symbol; searching = false; open(null) }
    }
    val asset = state.assets.find { it.symbol == openHere }
    when {
        asset != null -> key(asset.symbol) { DetailScreen(state, asset) { openHere = null } }
        searching -> SearchScreen(state, forWallet = tab == 1) { searching = false }
        else -> Scaffold(
            bottomBar = {
                NavigationBar {
                    listOf(R.string.watchlist to R.drawable.ic_trend, R.string.wallet to R.drawable.ic_wallet, R.string.settings to R.drawable.ic_settings)
                        .forEachIndexed { i, (label, icon) ->
                            NavigationBarItem(tab == i, { tab = i }, { AppIcon(icon, null) }, label = { Text(stringResource(label), maxLines = 1) })
                        }
                }
            },
            floatingActionButton = {
                val empty = if (tab == 0) state.assets.isEmpty() else state.holdings.isEmpty()
                if (tab != 2 && !empty) ExtendedFloatingActionButton({ searching = true }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    AppIcon(R.drawable.ic_add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add))
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                when (tab) {
                    0 -> WatchScreen(state, { searching = true }) { openHere = it }
                    1 -> WalletScreen(state, { searching = true }) { openHere = it }
                    else -> SettingsScreen(state)
                }
            }
        }
    }
    if (!state.disclaimerSeen) AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.disclaimer_title)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Text(stringResource(R.string.disclaimer)) } },
        confirmButton = { TextButton({ Repo.update { it.copy(disclaimerSeen = true) } }) { Text(stringResource(R.string.understood)) } },
    )
}

@Composable
private fun Header(title: String, state: AppState) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        CurrencySwitch(state.display)
    }
}

@Composable
private fun EmptyScreen(icon: Int, text: String, onAdd: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(28.dp)), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(44.dp), MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(text, Modifier.padding(vertical = 24.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Button(onAdd) { Text(stringResource(R.string.add)) }
    }
}

/** Makes list rows look like one panel, while each stays a row of its own. */
@Composable
private fun Modifier.grouped(i: Int, last: Int, color: Color = MaterialTheme.colorScheme.surfaceContainerLow): Modifier {
    val top = if (i == 0) 20.dp else 0.dp
    val bottom = if (i == last) 20.dp else 0.dp
    return padding(horizontal = 12.dp).clip(RoundedCornerShape(top, top, bottom, bottom)).background(color)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefreshableList(state: AppState, top: @Composable () -> Unit, assets: List<Asset>, movable: Boolean = false, row: @Composable (Asset) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val failed by Repo.failed.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var dragged by remember { mutableStateOf<String?>(null) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var grabY by remember { mutableFloatStateOf(0f) } // where inside the row the finger holds it
    fun rows() = list.layoutInfo.visibleItemsInfo.filter { it.key is String }
    val drag = Modifier.pointerInput(Unit) {
        val edge = 72.dp.toPx()
        detectDragGesturesAfterLongPress(
            onDragStart = { at ->
                rows().find { at.y.toInt() in it.offset until it.offset + it.size }?.let {
                    fingerY = at.y
                    grabY = at.y - it.offset
                    dragged = it.key as String
                }
            },
            onDragEnd = { dragged = null },
            onDragCancel = { dragged = null },
        ) { change, amount ->
            val key = dragged ?: return@detectDragGesturesAfterLongPress
            change.consume()
            fingerY = change.position.y
            if ((fingerY < edge && amount.y < 0) || (fingerY > size.height - edge && amount.y > 0)) list.dispatchRawDelta(amount.y * 3)
            val shown = rows()
            val order = Repo.state.value.assets.map { it.symbol }
            // After a move the layout is one frame old: acting on it again would move the row back.
            if (shown.map { it.key } != order.filter { s -> shown.any { it.key == s } }) return@detectDragGesturesAfterLongPress
            val me = shown.find { it.key == key } ?: return@detectDragGesturesAfterLongPress
            val middle = (fingerY - grabY + me.size / 2).toInt()
            val over = shown.find { it.key != key && middle in it.offset until it.offset + it.size } ?: return@detectDragGesturesAfterLongPress
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) // do not follow the moved row
            Repo.move(key, over.key as String)
        }
    }
    PullToRefreshBox(busy, { scope.launch { busy = true; try { Repo.refresh() } finally { busy = false } } }, Modifier.fillMaxSize()) {
        LazyColumn(if (movable) Modifier.fillMaxSize().then(drag) else Modifier.fillMaxSize(), list, PaddingValues(bottom = 96.dp), userScrollEnabled = dragged == null) {
            item { top() }
            items(assets, { it.symbol }) {
                val lifted = dragged == it.symbol
                val i = assets.indexOf(it)
                val place = if (!lifted) Modifier.animateItem().grouped(i, assets.lastIndex) else Modifier.zIndex(1f)
                    .graphicsLayer { rows().find { r -> r.key == dragged }?.let { r -> translationY = fingerY - grabY - r.offset } }
                    .grouped(0, 0, MaterialTheme.colorScheme.primaryContainer)
                Column(place) {
                    row(it)
                    if (i < assets.lastIndex && !lifted) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            item {
                if (movable && assets.size > 1) Text(
                    stringResource(R.string.order_hint), Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    if (failed) Text(stringResource(R.string.refresh_failed), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Credit(assets.map { it.source }.distinct().sorted().joinToString(), state.updatedAt)
                }
            }
        }
    }
}

/** Names the source of the prices and their age. */
@Composable
private fun Credit(source: String, updatedAt: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val stamp = Date(updatedAt)
    Text(
        stringResource(R.string.prices_from, source) + if (updatedAt == 0L) "" else
            "\n" + stringResource(R.string.updated, DateFormat.getMediumDateFormat(context).format(stamp) + " " + DateFormat.getTimeFormat(context).format(stamp)),
        modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Shown while a later version waits on GitHub. */
@Composable
private fun NewVersion() {
    val version by Repo.newVersion.collectAsStateWithLifecycle()
    val links = LocalUriHandler.current
    version?.let { Panel(stringResource(R.string.new_version, it), { TextButton({ links.openUri(DOWNLOAD_URL) }) { Text(stringResource(R.string.download)) } }) {} }
}

@Composable
private fun WatchScreen(state: AppState, onAdd: () -> Unit, onOpen: (String) -> Unit) = Column {
    Header(stringResource(R.string.watchlist), state)
    if (state.assets.isEmpty()) return@Column EmptyScreen(R.drawable.ic_trend, stringResource(R.string.empty_watch), onAdd)
    val locale = currentLocale()
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    RefreshableList(state, { NewVersion(); if (state.assets.size > 1) Movers(state.assets, onOpen) }, state.assets, movable = true) { a ->
        val i = state.assets.indexOf(a)
        // The same reordering for TalkBack, where dragging is not practical.
        val moves = listOf(up to i - 1, down to i + 1).mapNotNull { (label, to) ->
            state.assets.getOrNull(to)?.let { CustomAccessibilityAction(label) { Repo.move(a.symbol, it.symbol); true } }
        }
        AssetRow(
            a, state.price(a)?.let { money(it, state.display, locale) } ?: "–", 
            bell = state.alerts.any { it.symbol == a.symbol && !it.triggered }, modifier = Modifier.semantics { customActions = moves },
            left = { Subtitle(a.name) }, middle = { Spark(a, Modifier.size(80.dp, 34.dp)) },
        ) { onOpen(a.symbol) }
    }
}

/** Up to six assets that moved the most, from the best to the worst, around a common zero line. */
@Composable
private fun Movers(assets: List<Asset>, onOpen: (String) -> Unit) = Board {
    val top = assets.sortedByDescending { abs(it.changePct) }.take(6).sortedByDescending { it.changePct }
    val most = top.maxOf { abs(it.changePct) }.coerceAtLeast(0.01)
    val locale = currentLocale()
    val text = with(LocalDensity.current) { 18.sp.toDp() }
    val small = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")
    Text(stringResource(R.string.movers), Modifier.padding(bottom = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth()) {
        top.forEach { a ->
            Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onOpen(a.symbol) }, horizontalAlignment = Alignment.CenterHorizontally) {
                for (up in listOf(true, false)) {
                    if (top.none { (it.changePct >= 0) == up }) continue
                    if (!up) Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)))
                    Column(Modifier.height(text + (4 + 44 * (if (up) top.first().changePct else -top.last().changePct) / most).dp), if (up) Arrangement.Bottom else Arrangement.Top, Alignment.CenterHorizontally) {
                        if ((a.changePct >= 0) != up) return@Column
                        val round = 4.dp
                        val shape = if (up) RoundedCornerShape(topStart = round, topEnd = round) else RoundedCornerShape(bottomStart = round, bottomEnd = round)
                        val value = @Composable { Text(percent(a.changePct, locale, 1), Modifier.padding(horizontal = 2.dp), style = small, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, small.fontSize)) }
                        if (up) value()
                        Spacer(Modifier.size(22.dp, (44 * abs(a.changePct) / most).dp.coerceAtLeast(2.dp)).background(trendColor(a.changePct), shape))
                        if (!up) value()
                    }
                }
                if (top.last().changePct >= 0) Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)))
                Text(ticker(a).substringBefore('.'), Modifier.padding(start = 3.dp, end = 3.dp, top = 6.dp, bottom = 2.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 12.sp))
            }
        }
    }
}

@Composable
private fun Subtitle(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun AssetRow(
    a: Asset, main: String, bell: Boolean = false, modifier: Modifier = Modifier,
    left: @Composable () -> Unit, middle: @Composable () -> Unit, key: Color? = null, onClick: () -> Unit,
) {
    Row(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (key != null) Spacer(Modifier.size(6.dp, 32.dp).background(key, CircleShape))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ticker(a), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (bell) Icon(painterResource(R.drawable.ic_bell), stringResource(R.string.alerts), Modifier.padding(start = 6.dp).size(14.dp), MaterialTheme.colorScheme.primary)
            }
            left()
        }
        middle()
        Column(Modifier.widthIn(min = 88.dp), Arrangement.spacedBy(3.dp), Alignment.End) {
            Text(main, color = movingColor(a.price), fontWeight = FontWeight.SemiBold, maxLines = 1, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum", letterSpacing = 0.sp))
            ChangePill(percent(a.changePct, currentLocale()), a.changePct)
        }
    }
}

/** Colors for the five largest holdings, readable next to each other with color blindness too; the rest share gray. */
private val shares = listOf(0xFF4F86F0, 0xFFC98500, 0xFF9085E9, 0xFF1FA6B8, 0xFFD55181).map { Color(it) }

@Composable
private fun WalletScreen(state: AppState, onAdd: () -> Unit, onOpen: (String) -> Unit) = Column {
    Header(stringResource(R.string.wallet), state)
    if (state.holdings.isEmpty()) return@Column EmptyScreen(R.drawable.ic_wallet, stringResource(R.string.empty_wallet), onAdd)
    val locale = currentLocale()
    val total = state.total
    val change = total - state.totalBefore
    val bought = state.holdings.filter { state.profit(it) != null }
    val sorted = state.holdings.sortedByDescending { state.value(it) ?: 0.0 }
    val largest = sorted.take(shares.size).map { it.symbol }
    val keys = state.assets.map { it.symbol }.filter { it in largest }.zip(shares).toMap() // by list order, so a price move does not swap colors
    fun part(a: Asset) = if (total > 0) (state.value(a) ?: 0.0) / total else 0.0
    val top = @Composable {
        Board {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.total), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton({ Repo.update { it.copy(hideAmounts = !it.hideAmounts) } }) {
                    AppIcon(if (state.hideAmounts) R.drawable.ic_eye_off else R.drawable.ic_eye, stringResource(if (state.hideAmounts) R.string.show_amounts else R.string.hide_amounts), Modifier.size(22.dp))
                }
                if (total > 0) {
                    val text = stringResource(R.string.wallet) + ": " + walletSummary(state, locale, stringResource(R.string.today), stringResource(R.string.since_buy)) + "\n\n" + stringResource(R.string.share_text, DOWNLOAD_URL)
                    ShareButton(stringResource(R.string.share_wallet), text)
                }
            }
            Text(if (state.hideAmounts) HIDDEN else "≈ " + money(total, state.display, locale), Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 1, autoSize = TextAutoSize.StepBased(maxFontSize = 38.sp))
            if (total > 0) {
                Gain(change, state.totalBefore, state, stringResource(R.string.today))
                if (bought.isNotEmpty()) Gain(bought.sumOf { state.profit(it)!! }, bought.sumOf { state.paid(it)!! }, state, stringResource(R.string.since_buy))
                Row(Modifier.padding(top = 14.dp).fillMaxWidth().height(10.dp).clip(CircleShape), Arrangement.spacedBy(2.dp)) {
                    sorted.filter { part(it) > 0.004 }.forEach { Spacer(Modifier.weight(part(it).toFloat()).fillMaxHeight().background(keys[it.symbol] ?: Color.Gray)) }
                }
            }
            if (bought.isNotEmpty() && bought.size < state.holdings.size) Text(stringResource(R.string.cost_missing, bought.size, state.holdings.size), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.holdings.any { state.value(it) == null }) Text(stringResource(R.string.rate_missing), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
    val whole = NumberFormat.getPercentInstance(locale)
    RefreshableList(state, top, sorted) { a ->
        AssetRow(
            a, if (state.hideAmounts) HIDDEN else state.value(a)?.let { money(it, state.display, locale) } ?: "–", key = keys[a.symbol] ?: Color.Gray,
            left = {
                Subtitle((if (state.hideAmounts) "" else quantity(a.qty, locale) + " × ") + (state.price(a)?.let { money(it, state.display, locale) } ?: "–"))
                state.profit(a)?.let {
                    val pct = it / state.paid(a)!! * 100
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { // with a large font the percent moves below, a number never breaks
                        (if (state.hideAmounts) listOf(percent(pct, locale, 1)) else listOf(signedMoney(it, state.display, locale, state.value(a)!!), "(" + percent(pct, locale, 1) + ")")).forEach { part ->
                            Text(part, color = trendColor(pct), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 12.sp))
                        }
                    }
                }
            },
            middle = { Text(whole.format(part(a)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        ) { onOpen(a.symbol) }
    }
}

/** Opens the share sheet of the phone. */
@Composable
private fun ShareButton(label: String, text: String) {
    val context = LocalContext.current
    IconButton({ context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }) {
        AppIcon(R.drawable.ic_share, label, Modifier.size(22.dp))
    }
}

/** A change in percent and money, with what it is measured from at the end. */
@Composable
private fun Gain(amount: Double, from: Double, state: AppState, label: String) {
    val pct = amount / from * 100
    Row(Modifier.padding(vertical = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        ChangePill(percent(pct, currentLocale()), pct, MaterialTheme.typography.labelLarge)
        if (!state.hideAmounts) Text(signedMoney(amount, state.display, currentLocale(), from), style = MaterialTheme.typography.bodyMedium)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
    }
}

@Composable
private fun SearchScreen(state: AppState, forWallet: Boolean, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var text by rememberSaveable { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Hit>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Asset?>(null) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val addFailed = stringResource(R.string.add_failed)
    val owned = state.assets.associateBy { it.symbol }

    LaunchedEffect(text) {
        failed = false
        hits = null
        if (text.isBlank()) return@LaunchedEffect
        delay(350)
        try {
            hits = Yahoo.search(text.trim())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun pick(hit: Hit) {
        val known = owned[hit.symbol]
        if (known != null) {
            if (forWallet) pending = known
            return
        }
        scope.launch {
            loading = hit.symbol
            try {
                val asset = Repo.load(hit)
                if (forWallet) pending = asset else { Repo.put(asset); onClose() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                snack.showSnackbar(addFailed)
            } finally {
                loading = null
            }
        }
    }

    Scaffold(
        Modifier.imePadding(),
        topBar = {
            Row(Modifier.statusBarsPadding().padding(start = 4.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { AppIcon(R.drawable.ic_back, stringResource(R.string.back)) }
                OutlinedTextField(text, { text = it }, Modifier.weight(1f).focusRequester(focus), placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { AppIcon(R.drawable.ic_search, null) }, singleLine = true, shape = MaterialTheme.shapes.extraLarge)
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { padding ->
        val blank = text.isBlank()
        val mine = if (forWallet) state.assets.map { Hit(it.symbol, it.name, it.crypto, "") } else emptyList()
        val shown = if (blank) (mine + popular).distinctBy { it.symbol } else hits
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (blank) item { SectionTitle(stringResource(if (mine.isEmpty()) R.string.popular else R.string.suggestions)) }
            when {
                failed -> item { Text(stringResource(R.string.search_failed), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
                shown == null -> item { Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator() } }
                shown.isEmpty() -> item { Text(stringResource(R.string.no_results), Modifier.padding(20.dp)) }
                else -> itemsIndexed(shown, { _, it -> it.symbol }) { i, hit ->
                    val onList = hit.symbol in owned
                    Row(Modifier.grouped(i, shown.lastIndex).fillMaxWidth().clickable(enabled = loading == null && (forWallet || !onList)) { pick(hit) }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(hit.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(hit.symbol, if (hit.crypto) stringResource(R.string.crypto) else hit.exchange).filter { it.isNotEmpty() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            loading == hit.symbol -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            onList && !forWallet -> Text(stringResource(R.string.on_list), style = MaterialTheme.typography.bodySmall)
                            else -> Icon(painterResource(R.drawable.ic_add), null, Modifier.size(24.dp), MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
    pending?.let { a ->
        QuantityDialog(state, a, { pending = null }) {
            if (it.qty > 0 || a.symbol in owned) Repo.put(it)
            pending = null
            onClose()
        }
    }
}

/** Asks how much is owned and, if known, what was paid. */
@Composable
private fun QuantityDialog(state: AppState, a: Asset, onDismiss: () -> Unit, onSave: (Asset) -> Unit) {
    val locale = currentLocale()
    var qty by rememberSaveable { mutableStateOf(if (a.qty > 0) plain(a.qty) else "") }
    var cost by rememberSaveable { mutableStateOf(if (a.cost > 0) plain(a.cost) else "") }
    val focus = remember { FocusRequester() }
    val currency = if (a.cost > 0) a.costCurrency else state.display // a saved price is never converted behind the user's back
    val owned = parseNumber(qty)
    val paid = if (cost.isBlank()) 0.0 else parseNumber(cost)
    val result = if (owned == null || paid == null) null else a.copy(qty = owned, cost = if (owned > 0) paid else 0.0, costCurrency = currency)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(a.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                NumberField(qty, { qty = it }, stringResource(R.string.quantity), ticker(a), Modifier.focusRequester(focus))
                NumberField(cost, { cost = it }, stringResource(R.string.cost), currency)
                if (result != null) {
                    Text(quantity(result.qty, locale) + " " + ticker(a) + (state.value(result)?.let { " ≈ " + money(it, state.display, locale) } ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (result.qty > 0) state.profit(result)?.let { Gain(it, state.paid(result)!!, state.copy(hideAmounts = false), stringResource(R.string.since_buy)) }
                }
            }
        },
        confirmButton = { TextButton({ onSave(result!!) }, enabled = result != null) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

@Composable
private fun DetailScreen(state: AppState, a: Asset, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val locale = currentLocale()
    val context = LocalContext.current
    var range by rememberSaveable { mutableStateOf(Range.Day) }
    var loaded by remember { mutableStateOf<Pair<Range, Quote>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf("") }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val rate = state.convert(1.0, a.currency)
    val currency = if (rate == null) a.currency else state.display // without an exchange rate the original price still helps
    fun own(amount: Double) = amount * (rate ?: 1.0)
    fun show(amount: Double) = money(amount, currency, locale)
    val price = own(a.price)

    LaunchedEffect(range, state.updatedAt) { // follows every price refresh, the old chart stays until the new one is here
        failed = false
        try {
            loaded = range to Prices.chart(a.symbol, a.crypto, range)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val chart = loaded?.takeIf { it.second.candles.size > 1 && !(failed && it.first != range) }
    val shown = chart?.first ?: Range.Day // without a chart only the change of the day is known
    // shortcut: past prices use today's exchange rate, load a rate history if exact past values matter
    val data = remember(chart, a.price, rate, state.candles) {
        chart?.second?.candles?.let { if (state.candles) it.merged(shown.step) else it }?.endingAt(a.price)
            ?.map { Candle(it.time, own(it.open), own(it.high), own(it.low), own(it.close)) }
    }
    val base = if (shown == Range.Day || data == null) own(a.before) else data.first().open
    var selected by remember(shown, state.candles) { mutableStateOf<Int?>(null) }
    val at = selected?.let { data?.getOrNull(it) }
    val seen = at?.close ?: price
    val change = (seen / base - 1) * 100
    val alerts = state.alerts.filter { it.symbol == a.symbol }
    fun time(seconds: Long, long: Boolean): String {
        val clock = if (DateFormat.is24HourFormat(context)) "Hm" else "hm"
        val skeleton = when (shown) {
            Range.Hours, Range.Day -> clock
            Range.Week -> if (long) "EEEd$clock" else "EEE"
            Range.Month, Range.Quarter, Range.Ytd -> if (long) "EEEdMMM" else "dMMM"
            Range.Year, Range.Years -> if (long) "dMMMyyyy" else "MMMyy"
            Range.All -> if (long) "MMMyyyy" else "MMMyy"
        }
        return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Date(seconds * 1000))
    }
    fun moveOf(pct: Double) = "±" + quantity(pct, locale) + " %"
    fun period(r: Range) = if (r == Range.Day && a.crypto) R.string.last_24h else r.label

    Scaffold(topBar = {
        Row(Modifier.statusBarsPadding().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose) { AppIcon(R.drawable.ic_back, stringResource(R.string.back)) }
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(ticker(a), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Subtitle(a.name)
            }
            CurrencySwitch(state.display)
            IconButton({ dialog = "delete" }) { AppIcon(R.drawable.ic_delete, stringResource(R.string.delete)) }
        }
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            Board {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(show(seen), Modifier.weight(1f).padding(end = 8.dp), color = if (at == null) movingColor(a.price) else Color.Unspecified, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, maxLines = 1, autoSize = TextAutoSize.StepBased(maxFontSize = 38.sp))
                    Segments(
                        listOf(Option(false, stringResource(R.string.chart_line), R.drawable.ic_trend), Option(true, stringResource(R.string.chart_candles), R.drawable.ic_candles)),
                        state.candles,
                    ) { candles -> Repo.update { it.copy(candles = candles) } }
                }
                Row(Modifier.padding(top = 2.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    ChangePill(percent(change, locale, if (change >= 1000) 0 else 2), change, MaterialTheme.typography.labelLarge)
                    Text(signedMoney(seen - base, currency, locale, seen), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text(at?.let { time(it.time, true) } ?: stringResource(period(shown)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, maxLines = 1)
                }
                if (state.candles) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
                    val c = at ?: data?.last()
                    listOf(R.string.price_open to c?.open, R.string.price_high to c?.high, R.string.price_low to c?.low, R.string.price_close to c?.close).forEach { (label, value) ->
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, autoSize = TextAutoSize.StepBased(7.sp, 11.sp))
                            Text(value?.let(::show) ?: "–", style = MaterialTheme.typography.labelMedium, maxLines = 1, autoSize = TextAutoSize.StepBased(7.sp, 12.sp))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(260.dp), Alignment.Center) {
                    if (data != null) {
                        val desc = stringResource(R.string.chart_desc, show(data.minOf { it.low }), show(data.maxOf { it.high }))
                        PriceChart(
                            data, state.candles, base, alerts.filter { !it.triggered && !it.daily }.mapNotNull { state.convert(it.target, it.currency, currency) },
                            revealKey = shown to state.candles, time = { time(it, false) }, selected = selected.takeIf { at != null }, onSelect = { selected = it },
                            modifier = Modifier.fillMaxSize().alpha(if (shown == range) 1f else 0.4f).semantics { contentDescription = desc },
                        )
                    } else if (failed || loaded?.first == range) Text(stringResource(R.string.chart_failed), textAlign = TextAlign.Center)
                    else CircularProgressIndicator()
                }
                Range.entries.chunked(5).forEachIndexed { row, ranges ->
                    Segments(ranges.map { Option(it, stringResource(it.label)) }, range, Modifier.fillMaxWidth().padding(top = if (row == 0) 16.dp else 6.dp), stretch = true) { range = it }
                }
                Credit(setOfNotNull(a.source, chart?.second?.source).joinToString(), if (a.updatedAt > 0) a.updatedAt else state.updatedAt, Modifier.padding(top = 12.dp))
            }

            val quote = chart?.second
            if (quote != null) Panel(stringResource(R.string.price_range)) {
                if (shown != Range.Year) RangeMeter(stringResource(period(shown)), own(minOf(a.price, quote.candles.minOf { it.low })), own(maxOf(a.price, quote.candles.maxOf { it.high })), price, ::show)
                RangeMeter(stringResource(R.string.year_range), own(minOf(a.price, quote.yearLow ?: a.price)), own(maxOf(a.price, quote.yearHigh ?: a.price)), price, ::show)
            }

            val links = LocalUriHandler.current
            Panel(stringResource(R.string.news), { TextButton({ links.openUri(Yahoo.newsUrl(a.symbol)) }) { Text(Yahoo.NAME) } }) {}

            Panel(stringResource(R.string.alerts), { TextButton({ dialog = "alert" }) { Text(stringResource(R.string.add_alert)) } }) {
                alerts.forEach { al ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_bell), null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(if (al.daily) stringResource(R.string.move_by, moveOf(al.target)) else stringResource(if (al.above) R.string.rises_to else R.string.falls_to, money(al.target, al.currency, locale)))
                            val now = state.price(a, al.currency)
                            if (al.daily) Subtitle(stringResource(R.string.now_at, percent(a.changePct, locale)))
                            else if (al.triggered) Text(stringResource(R.string.reached), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            else if (now != null) Subtitle(stringResource(R.string.to_target, percent((al.target / now - 1) * 100, locale, 1)))
                        }
                        IconButton({ Repo.removeAlert(al.id) }) { AppIcon(R.drawable.ic_delete, stringResource(R.string.delete), Modifier.size(20.dp)) }
                    }
                }
                if (alerts.isNotEmpty()) NotificationsOff()
                Text(stringResource(R.string.alert_info, "${state.backgroundMinutes} min"), Modifier.padding(top = if (alerts.isEmpty()) 0.dp else 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Panel(stringResource(R.string.wallet), { TextButton({ dialog = "qty" }) { Text(stringResource(if (a.qty > 0) R.string.edit_quantity else R.string.add_quantity)) } }) {
                if (a.qty > 0) {
                    Text(if (state.hideAmounts) HIDDEN else "≈ " + show(price * a.qty), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (!state.hideAmounts) Subtitle(quantity(a.qty, locale) + " " + ticker(a) + if (a.cost > 0) " · " + stringResource(R.string.cost_at, money(a.cost, a.costCurrency, locale)) else "")
                    state.profit(a)?.let { Spacer(Modifier.height(8.dp)); Gain(it, state.paid(a)!!, state, stringResource(R.string.since_buy)) }
                }
            }
        }
    }

    when (dialog) {
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text(stringResource(R.string.remove_title, a.name)) },
            text = { Text(stringResource(R.string.remove_text)) },
            confirmButton = { TextButton({ Repo.remove(a.symbol); onClose() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ dialog = "" }) { Text(stringResource(R.string.cancel)) } },
        )
        "qty" -> QuantityDialog(state, a, { dialog = "" }) { Repo.setHolding(it); dialog = "" }
        "alert", "move" -> {
            val now = state.price(a)
            val daily = dialog == "move"
            NumberDialog(
                title = stringResource(R.string.add_alert), label = stringResource(if (daily) R.string.daily_move else R.string.target), suffix = if (daily) "%" else state.display,
                top = { Segments(listOf(Option("alert", stringResource(R.string.target)), Option("move", stringResource(R.string.daily_move))), dialog, Modifier.fillMaxWidth().padding(bottom = 12.dp), stretch = true) { dialog = it } },
                quick = if (daily) listOf("3", "5", "10", "20").map { "$it %" to it } else if (now == null) emptyList() else listOf(-10, -5, 5, 10).map { p ->
                    percent(p.toDouble(), locale, 0) to BigDecimal(now * (1 + p / 100.0)).round(MathContext(5)).stripTrailingZeros().toPlainString()
                },
                preview = { t ->
                    if (daily) { if (t > 0) stringResource(R.string.move_by, moveOf(t)) else null }
                    else if (now == null || t <= 0 || t == now) null
                    else stringResource(if (t > now) R.string.rises_to else R.string.falls_to, money(t, state.display, locale))
                },
                onDismiss = { dialog = "" },
            ) { t ->
                Repo.addAlert(a.symbol, !daily && t > now!!, t, daily)
                dialog = ""
                if (Build.VERSION.SDK_INT >= 33 && !canNotify(context)) askPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/** Shows a warning with a way to fix it, only while notifications are blocked. */
@Composable
private fun NotificationsOff() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(canNotify(context)) }
    LifecycleResumeEffect(Unit) { allowed = canNotify(context); onPauseOrDispose {} }
    if (allowed) return
    Surface(Modifier.fillMaxWidth().padding(vertical = 8.dp), RoundedCornerShape(16.dp), MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            Text(stringResource(R.string.notif_off))
            TextButton({ context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text(stringResource(R.string.turn_on)) }
        }
    }
}

@Composable
private fun Choice(title: String, options: List<Option<Int>>, selected: Int, onSelect: (Int) -> Unit) {
    Text(title, Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodyMedium)
    Segments(options, selected, Modifier.fillMaxWidth().padding(bottom = 14.dp), stretch = true, onSelect)
}

/** Saves everything to a file the user picks, and reads it back. */
@Composable
private fun DataPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<AppState?>(null) }
    val saved = stringResource(R.string.exported)
    val wrong = stringResource(R.string.data_failed)
    fun attempt(work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // no space, no access, or not a file of ours
                Log.w("StocksWatch", "Export or import failed: $e")
                Toast.makeText(context, wrong, Toast.LENGTH_LONG).show()
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { file ->
        if (file != null) attempt { Repo.export(file); Toast.makeText(context, saved, Toast.LENGTH_SHORT).show() }
    }
    // Any type, because many file providers do not know .json.
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file -> if (file != null) attempt { found = Repo.read(file) } }

    Panel(stringResource(R.string.data_title)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
            FilledTonalButton({ export.launch("StocksWatch-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()) + ".json") }, Modifier.weight(1f)) { Text(stringResource(R.string.export), maxLines = 1) }
            FilledTonalButton({ import.launch(arrayOf("*/*")) }, Modifier.weight(1f)) { Text(stringResource(R.string.import_file), maxLines = 1) }
        }
        Text(stringResource(R.string.data_info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    found?.let { file ->
        AlertDialog(
            onDismissRequest = { found = null },
            title = { Text(stringResource(R.string.import_title)) },
            text = { Text(stringResource(R.string.import_text, file.assets.size, file.alerts.size)) },
            confirmButton = { TextButton({ found = null; Repo.restore(file) }) { Text(stringResource(R.string.import_file)) } },
            dismissButton = { TextButton({ found = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SettingsScreen(state: AppState, scroll: ScrollState = rememberScrollState()) = Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 24.dp)) {
    Header(stringResource(R.string.settings), state)
    Box(Modifier.padding(horizontal = 12.dp)) { NotificationsOff() }

    var menu by remember { mutableStateOf(false) }
    val current = AppCompatDelegate.getApplicationLocales()[0]?.language
    val system = stringResource(R.string.system_language)
    fun nameOf(tag: String?) = tag?.let { Locale.forLanguageTag(it) }?.let { l -> l.getDisplayLanguage(l).replaceFirstChar { it.titlecase(l) } } ?: system
    Panel(stringResource(R.string.language), { TextButton({ menu = true }) { Text(nameOf(current)) }
        DropdownMenu(menu, { menu = false }) {
            listOf(null, "en", "sl", "hr", "de", "it", "es").forEach { tag ->
                DropdownMenuItem({ Text(nameOf(tag)) }, {
                    menu = false
                    AppCompatDelegate.setApplicationLocales(tag?.let(LocaleListCompat::forLanguageTags) ?: LocaleListCompat.getEmptyLocaleList())
                })
            }
        }
    }) {}

    val themes = listOf(Option(0, stringResource(R.string.theme_system)), Option(1, stringResource(R.string.theme_light)), Option(2, stringResource(R.string.theme_dark)))
    Panel(stringResource(R.string.theme)) {
        Choice(stringResource(R.string.theme_app), themes, state.appTheme, Repo::setAppTheme)
        Choice("Widget", themes, state.widgetTheme) { t -> Repo.update { it.copy(widgetTheme = t) } }
    }

    Panel(stringResource(R.string.refresh_title)) {
        Choice(stringResource(R.string.refresh_app), listOf(Option(60, "1 min"), Option(300, "5 min"), Option(900, "15 min")), state.appSeconds) { s -> Repo.update { it.copy(appSeconds = s) } }
        Choice(stringResource(R.string.refresh_background), listOf(Option(15, "15 min"), Option(30, "30 min"), Option(60, "60 min")), state.backgroundMinutes, Repo::setBackgroundMinutes)
        Text(stringResource(R.string.refresh_info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    DataPanel()
    Panel(stringResource(R.string.share_app), { ShareButton(stringResource(R.string.share_app), stringResource(R.string.share_text, DOWNLOAD_URL)) }) {}

    val links = LocalUriHandler.current
    Panel(stringResource(R.string.sources)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
            for ((name, home) in listOf(Yahoo.NAME to Yahoo.HOME, Binance.NAME to "https://www.binance.com/")) {
                FilledTonalButton({ links.openUri(home) }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp)) { Text(name, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 14.sp)) }
            }
        }
        Text(stringResource(R.string.sources_info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface({ links.openUri(COFFEE_URL) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_coffee, null, Modifier.size(28.dp))
            Column {
                Text("Buy me a coffee", fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.coffee_text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f)
    // The drawer opens below the edge of the screen, so the page follows it down.
    LaunchedEffect(scroll.maxValue) { if (open) scroll.scrollTo(scroll.maxValue) }
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }
                    .semantics { if (open) collapse { open = false; true } else expand { open = true; true } }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.disclaimer_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                AppIcon(R.drawable.ic_expand, null, Modifier.rotate(turn))
            }
            AnimatedVisibility(open) {
                Text(stringResource(R.string.disclaimer), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        val small = MaterialTheme.typography.bodySmall
        val soft = MaterialTheme.colorScheme.onSurfaceVariant
        Text("StocksWatch " + BuildConfig.VERSION_NAME, Modifier.padding(start = 8.dp).weight(1f), soft, style = small)
        Text(stringResource(R.string.author), color = soft, style = small)
        Box(Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { links.openUri(AUTHOR_URL) }.heightIn(min = 48.dp).padding(start = 4.dp, end = 8.dp), Alignment.Center) {
            Text("M. Budja", color = MaterialTheme.colorScheme.primary, style = small, fontWeight = FontWeight.SemiBold, textDecoration = TextDecoration.Underline)
        }
    }
}
