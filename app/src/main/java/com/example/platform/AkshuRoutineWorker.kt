package com.example.platform

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.AkshuApplication
import com.example.domain.MessageSender
import com.example.domain.MessageSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

private const val TAG = "AkshuWorker"
private const val MAINTENANCE_UNIQUE_NAME = "akshu_periodic_maintenance"
private const val OFFLINE_SYNC_UNIQUE_NAME = "akshu_offline_prompt_sync"

/**
 * WorkManager worker that performs offline database maintenance and refreshes cached weather.
 */
class AkshuMaintenanceWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AkshuApplication ?: return Result.failure()
        val container = app.container
        return try {
            val pruned = container.assistantRepository.pruneOldLogs(days = 30)
            val prefs = container.preferencesRepository.preferencesFlow.first()
            if (container.deviceControlRepository.isOnline() && !prefs.offlineOnlyMode) {
                container.weatherRepository.refreshWeather(
                    cityName = prefs.weatherCity,
                    latitude = prefs.weatherLat,
                    longitude = prefs.weatherLon
                )
            }
            container.assistantRepository.logCommand(
                command = "Background Maintenance",
                result = "Pruned $pruned old log entries.",
                executionMode = "WORKMANAGER",
                success = true
            )
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Maintenance worker failed", e)
            Result.retry()
        }
    }
}

/**
 * WorkManager worker constrained to NetworkType.CONNECTED that processes queued offline prompts
 * once internet access returns.
 */
class OfflinePromptSyncWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? AkshuApplication ?: return Result.failure()
        val container = app.container
        return try {
            val prefs = container.preferencesRepository.preferencesFlow.first()
            if (prefs.offlineOnlyMode) return Result.success()

            val pending = container.assistantRepository.getPendingOfflineMessages()
            for (msg in pending) {
                val reply = container.aiRepository.generateSingleReply(msg.text)
                if (reply.isNotBlank()) {
                    container.assistantRepository.updateMessage(
                        id = msg.id,
                        text = msg.text,
                        source = MessageSource.LOCAL_ENGINE,
                        actionLabel = "SYNCED",
                        isPendingSync = false
                    )
                    container.assistantRepository.saveMessage(
                        sender = MessageSender.ASSISTANT,
                        text = reply,
                        source = MessageSource.GEMINI_CLOUD,
                        actionLabel = "SYNCED REPLY"
                    )
                }
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Offline prompt sync failed", e)
            Result.retry()
        }
    }
}

class RoutineScheduler(context: Context) {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    fun schedulePeriodicMaintenance() {
        val request = PeriodicWorkRequestBuilder<AkshuMaintenanceWorker>(12, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .build()
            )
            .build()
        workManager.enqueueUniquePeriodicWork(
            MAINTENANCE_UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun runMaintenanceNow() {
        val request = OneTimeWorkRequestBuilder<AkshuMaintenanceWorker>().build()
        workManager.enqueueUniqueWork(
            "${MAINTENANCE_UNIQUE_NAME}_now",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun enqueueOfflinePromptSync() {
        val request = OneTimeWorkRequestBuilder<OfflinePromptSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        workManager.enqueueUniqueWork(
            OFFLINE_SYNC_UNIQUE_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun observeMaintenanceState(): Flow<String> {
        return workManager.getWorkInfosForUniqueWorkFlow(MAINTENANCE_UNIQUE_NAME)
            .map { infos ->
                when (infos.firstOrNull()?.state) {
                    WorkInfo.State.RUNNING -> "Running"
                    WorkInfo.State.ENQUEUED -> "Scheduled (12h)"
                    WorkInfo.State.SUCCEEDED -> "Completed"
                    WorkInfo.State.FAILED -> "Failed"
                    WorkInfo.State.BLOCKED -> "Waiting"
                    WorkInfo.State.CANCELLED -> "Paused"
                    null -> "Not scheduled"
                }
            }
    }
}
