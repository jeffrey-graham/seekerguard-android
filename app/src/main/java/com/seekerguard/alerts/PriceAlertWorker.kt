package com.seekerguard.alerts

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.seekerguard.data.SeekerRepository
import com.seekerguard.widget.SeekerGuardWidgetProvider
import java.util.Locale
import java.util.concurrent.TimeUnit

class PriceAlertWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = SeekerRepository(applicationContext)
        val storage = AlertStorage(applicationContext)
        return try {
            val feed = repo.fetchMarketFeed()
            storage.cacheWidgetTelemetry(feed)
            SeekerGuardWidgetProvider.refreshAllWidgets(applicationContext)

            val alerts = storage.loadAlerts()
            for ((idx, rule) in alerts.withIndex()) {
                val matched = feed.pools.firstOrNull { it.mint == rule.mint }
                    ?: feed.rwaStocks.firstOrNull { it.mint == rule.mint }
                    ?: continue

                val priceTriggered = if (rule.triggerAbove) {
                    matched.priceUsd >= rule.targetPriceUsd
                } else {
                    matched.priceUsd <= rule.targetPriceUsd
                }
                val reserveBreach = rule.minReserveFloorUsd > 0.0 && matched.reserveUsd < rule.minReserveFloorUsd

                if (priceTriggered || reserveBreach) {
                    val dir = if (rule.triggerAbove) "crossed above" else "dropped below"
                    val body = if (reserveBreach) {
                        "${rule.symbol} pool liquidity fell to $${String.format(Locale.US, "%,.0f", matched.reserveUsd)} (Verdict: ${matched.security.verdict}). Tap to inspect."
                    } else {
                        "${rule.symbol} $dir $${String.format(Locale.US, "%.4f", rule.targetPriceUsd)} — live $${String.format(Locale.US, "%.4f", matched.priceUsd)} (Data by CoinGecko). Tap to audit & sign."
                    }
                    AlertNotifier.postAlertNotification(
                        context = applicationContext,
                        notificationId = 4100 + idx,
                        title = "SeekerGuard Alert: ${rule.symbol}",
                        body = body,
                        mint = rule.mint,
                    )
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "seekerguard_price_alert_monitor"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<PriceAlertWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}
