package app.ledgerline.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import app.ledgerline.LedgerlineApp
import app.ledgerline.R
import app.ledgerline.core.Alerts
import app.ledgerline.core.BankSync
import app.ledgerline.ui.MainActivity
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Twice a day: refresh linked accounts, then notify about new alerts (each alert is sent once). */
class DailyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as LedgerlineApp
        val repo = app.repo
        val current = repo.loadNow()
        val outcome = BankSync.syncAll(current)
        // If the app changed something while we were syncing, skip this round; the next run picks it up.
        repo.updateNow { d -> if (d === current) outcome.data else d }
        notifyNew(applicationContext, repo.data.value.let { Alerts.compute(it, LocalDate.now()) })
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<DailyWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("daily-sync", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun notifyNew(ctx: Context, alerts: List<app.ledgerline.core.Alert>) {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                android.os.Build.VERSION.SDK_INT >= 33) return
            val prefs = ctx.getSharedPreferences("notified", Context.MODE_PRIVATE)
            val sent = prefs.getStringSet("ids", emptySet())!!.toMutableSet()
            val nm = NotificationManagerCompat.from(ctx)
            val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            alerts.filter { it.id !in sent && !it.id.startsWith("review-") }.take(5).forEach { a ->
                val n = NotificationCompat.Builder(ctx, LedgerlineApp.CHANNEL_ALERTS)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(a.title)
                    .setContentText(a.body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(a.body))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
                try { nm.notify(a.id.hashCode(), n) } catch (e: SecurityException) { return }
                sent += a.id
            }
            prefs.edit().putStringSet("ids", sent.toList().takeLast(400).toSet()).apply()
        }
    }
}
