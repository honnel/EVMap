package net.vonforst.evmap.notifications

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.map
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import net.vonforst.evmap.api.availability.AvailabilityRepository
import net.vonforst.evmap.model.ChargeLocation
import net.vonforst.evmap.model.Chargepoint
import net.vonforst.evmap.storage.AppDatabase
import java.time.Duration
import java.time.Instant

/**
 * Checks the real-time status of a single charger for a limited time and shows a notification as
 * soon as one of the selected chargepoints becomes available.
 *
 * This runs as a foreground service, because periodic background work can only run every 15 minutes
 * and is deferred even further when the device is idle.
 */
class AvailabilityWatchWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {
    private val notifications = AvailabilityNotifications(applicationContext)

    override suspend fun doWork(): Result {
        val dataSource = inputData.getString(KEY_DATA_SOURCE) ?: return Result.failure()
        val watchKeys = inputData.getStringArray(KEY_CHARGEPOINTS)?.toSet()
            ?: return Result.failure()
        val deadline = Instant.ofEpochMilli(inputData.getLong(KEY_DEADLINE, 0))
        val charger = AppDatabase.getInstance(applicationContext).chargeLocationsDao()
            .getChargeLocationsById(listOf(inputData.getLong(KEY_CHARGER_ID, 0)), dataSource, 0)
            .firstOrNull() ?: return Result.failure()

        try {
            setForeground(createForegroundInfo(charger))
        } catch (e: IllegalStateException) {
            // Android does not allow starting a foreground service if the work is resumed while the
            // app is in the background, e.g. after a reboot. Continue as normal background work.
            Log.w(TAG, "could not start foreground service", e)
        }

        val availabilityRepo = AvailabilityRepository(applicationContext)
        val available = waitUntilAvailable(watchKeys, deadline, CHECK_INTERVAL) {
            try {
                availabilityRepo.getAvailability(charger).data
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // e.g. unexpected response format: keep watching, the next check may succeed
                Log.w(TAG, "could not check availability", e)
                null
            }
        }
        if (available != null) {
            notifications.showAvailable(charger, available)
        } else {
            notifications.showEnded(charger)
        }
        return Result.success()
    }

    private fun createForegroundInfo(charger: ChargeLocation): ForegroundInfo {
        val stopIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification = notifications.watching(charger, stopIntent)
        val notificationId = AvailabilityNotifications.notificationId(charger)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        private const val TAG = "AvailabilityWatchWorker"
        private const val KEY_CHARGER_ID = "chargerId"
        private const val KEY_DATA_SOURCE = "dataSource"
        private const val KEY_CHARGEPOINTS = "chargepoints"
        private const val KEY_DEADLINE = "deadline"

        private val CHECK_INTERVAL: Duration = Duration.ofMinutes(5)

        /**
         * Android 15+ stops foreground services of type dataSync after 6 hours per day
         */
        val WATCH_DURATION: Duration = Duration.ofHours(4)

        private fun workName(charger: ChargeLocation) =
            "AvailabilityWatch/${charger.dataSource}/${charger.id}"

        /**
         * Start watching. The charger needs to be stored in the database already.
         */
        fun start(context: Context, charger: ChargeLocation, chargepoints: List<Chargepoint>) {
            AvailabilityNotifications(context).dismissResult(charger)
            val request = OneTimeWorkRequestBuilder<AvailabilityWatchWorker>()
                .setInputData(
                    workDataOf(
                        KEY_CHARGER_ID to charger.id,
                        KEY_DATA_SOURCE to charger.dataSource,
                        KEY_CHARGEPOINTS to chargepoints.map { it.watchKey }.toTypedArray(),
                        KEY_DEADLINE to Instant.now().plus(WATCH_DURATION).toEpochMilli()
                    )
                ).build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(workName(charger), ExistingWorkPolicy.REPLACE, request)
        }

        fun stop(context: Context, charger: ChargeLocation) {
            WorkManager.getInstance(context).cancelUniqueWork(workName(charger))
        }

        fun isWatching(context: Context, charger: ChargeLocation): LiveData<Boolean> =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData(workName(charger))
                .map { infos -> infos.any { !it.state.isFinished } }
    }
}
