package app.ledgerline

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import app.ledgerline.data.Repository
import app.ledgerline.work.DailyWorker

class LedgerlineApp : Application() {
    lateinit var repo: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        repo = Repository(this)
        repo.load()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, "Budget and bill alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Bills coming due, budgets running over, large purchases and low balances"
        })
        DailyWorker.schedule(this)
    }

    companion object {
        const val CHANNEL_ALERTS = "alerts"
    }
}
