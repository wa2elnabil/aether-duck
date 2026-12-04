package com.aetherproxy.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aetherproxy.app.AetherApp
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

class SubscriptionUpdateWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = runCatching { (applicationContext as AetherApp).container }.getOrNull()
            ?: return Result.success()
        val now = System.currentTimeMillis()
        val globalHours = container.store.settings.value.autoUpdateHours
        if (globalHours <= 0) return Result.success()
        container.store.subscriptions.value
            .filterNot { it.isManual }
            .filter { subscription ->
                val effectiveHours = subscription.updateIntervalHours.takeIf { it > 0 } ?: globalHours
                now - subscription.updatedAt >= TimeUnit.HOURS.toMillis(effectiveHours.toLong())
            }
            .forEach { subscription ->
                val refreshed = try {
                    container.subscriptionRepository.refreshSubscription(subscription.id)
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                if (refreshed) {
                    try {
                        val protectedId = container.store.selectedProfile()?.id
                            .takeIf { container.vpnController.status.value.isActive }
                        container.postUpdatePipeline.run(
                            subscription.id,
                            container.store.settings.value,
                            protectedId
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the successful subscription refresh; a later worker can retest.
                    }
                }
            }
        return Result.success()
    }
}

object SubscriptionScheduler {
    private const val NAME = "aether-subscription-update"

    fun apply(context: Context, hours: Int, providerIntervals: List<Int> = emptyList()) {
        val manager = WorkManager.getInstance(context)
        if (hours <= 0) {
            manager.cancelUniqueWork(NAME)
            return
        }
        val providerMinimum = providerIntervals.filter { it > 0 }.minOrNull()
        val effectiveScheduleHours = minOf(hours, providerMinimum ?: hours).coerceAtLeast(1)
        val request = PeriodicWorkRequestBuilder<SubscriptionUpdateWorker>(effectiveScheduleHours.toLong(), TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
