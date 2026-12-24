package com.stockswatch.app

import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

const val CHANNEL = "alerts"
const val EXTRA_SYMBOL = "symbol"

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        applyTheme(this, Repo.state.value.appTheme)
        createChannel(this)
        schedulePrices(this, Repo.state.value.backgroundMinutes, ExistingPeriodicWorkPolicy.KEEP)
    }
}

fun applyTheme(context: Context, theme: Int) {
    // Android 12+ also uses it for the launch screen, so a dark app does not open with a white flash.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(UiModeManager::class.java).setApplicationNightMode(theme)
    else AppCompatDelegate.setDefaultNightMode(if (theme == 0) AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM else theme)
}

fun schedulePrices(context: Context, minutes: Int, policy: ExistingPeriodicWorkPolicy) {
    val work = PeriodicWorkRequestBuilder<PriceWorker>(minutes.toLong(), TimeUnit.MINUTES)
        .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("prices", policy, work)
}

class PriceWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Repo.refresh()
        return Result.success() // a failed check simply waits for the next period
    }
}

/** Also called when the language changes, to rename the channel. */
fun createChannel(context: Context) {
    val name = ContextCompat.getContextForLanguage(context).getString(R.string.alerts)
    context.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_HIGH))
}

fun canNotify(context: Context): Boolean {
    val nm = NotificationManagerCompat.from(context)
    return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

/** False when notifications are off, so that the alert stays armed. */
@SuppressLint("MissingPermission") // canNotify covers it
fun notifyAlert(context: Context, state: AppState, alert: Alert): Boolean {
    if (!canNotify(context)) return false
    val asset = state.assets.first { it.symbol == alert.symbol }
    val c = ContextCompat.getContextForLanguage(context)
    val locale = c.resources.configuration.locales[0]
    val open = Intent(context, MainActivity::class.java).putExtra(EXTRA_SYMBOL, alert.symbol)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val text = if (alert.daily) c.getString(
        R.string.notif_move, percent(asset.changePct, locale), c.getString(if (asset.crypto) R.string.last_24h else R.string.today),
        state.price(asset)?.let { money(it, state.display, locale) } ?: money(asset.price, asset.currency, locale),
    ) else c.getString(
        if (alert.above) R.string.notif_rose else R.string.notif_fell,
        money(alert.target, alert.currency, locale),
        money(state.price(asset, alert.currency)!!, alert.currency, locale),
    )
    NotificationManagerCompat.from(context).notify(
        alert.id.hashCode(),
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_trend)
            .setContentTitle(asset.name)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(context, alert.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .build(),
    )
    return true
}
