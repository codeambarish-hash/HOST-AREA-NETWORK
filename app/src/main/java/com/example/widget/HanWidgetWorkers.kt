package com.example.widget

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.local.NetworkTransport
import com.example.data.local.room.HanDatabase
import com.example.data.local.room.HanDiagnosticsRepository
import com.example.data.telemetry.AndroidNetworkMonitor
import com.example.data.telemetry.HanError
import com.example.data.telemetry.NetworkStatusNotificationTracker
import com.example.data.telemetry.SpeedTestEngine
import com.example.data.telemetry.toHanError
import kotlinx.coroutines.CancellationException
import java.util.Locale

class HanWidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val measureDelta = inputData.getBoolean(HanWidgetUpdater.KEY_MEASURE_DELTA, false)
        return runCatching {
            HanWidgetUpdater.updateAllWidgets(applicationContext, measureFreshDelta = measureDelta)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

/**
 * Fallback WorkManager worker for executing the genuine 8s download + 8s upload speed test
 * when foreground service launch is unavailable. Never emits intermediate speed readings.
 */
class HanWidgetSpeedTestWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return HanWidgetSpeedTestRunner.executeAndPersist(applicationContext, showToast = false)
            .let { Result.success() }
    }
}

/**
 * Shared runner used by both HanSpeedTestWidgetService and HanWidgetSpeedTestWorker.
 * Runs exact 8-second Download + 8-second Upload measurements, computes arithmetic mean,
 * saves immutable records to local Room database, refreshes all widgets, and emits short feedback.
 */
object HanWidgetSpeedTestRunner {

    suspend fun executeAndPersist(
        context: Context,
        showToast: Boolean,
        onPhaseUpdate: ((String) -> Unit)? = null
    ): Boolean {
        val appContext = context.applicationContext
        val prefs = HanWidgetPreferences(appContext)
        val monitor = AndroidNetworkMonitor(appContext)
        val initialSnap = monitor.captureSnapshot()

        if (initialSnap.isAirplaneModeOn && !initialSnap.isOnline) {
            prefs.isSpeedTestRunning = false
            prefs.lastSpeedTestStatusMessage = "Airplane Mode on"
            HanWidgetNotificationHelper.showShortFeedback(appContext, "Airplane Mode on", showToast = showToast)
            HanWidgetUpdater.updateAllWidgets(appContext, overrideStatusMessage = "Airplane Mode on")
            return false
        }
        if (!initialSnap.isOnline || initialSnap.transport == NetworkTransport.NONE) {
            prefs.isSpeedTestRunning = false
            prefs.lastSpeedTestStatusMessage = "No internet"
            HanWidgetNotificationHelper.showShortFeedback(appContext, "No internet connection", showToast = showToast)
            HanWidgetUpdater.updateAllWidgets(appContext, overrideStatusMessage = "No internet")
            return false
        }

        prefs.isSpeedTestRunning = true
        prefs.lastSpeedTestStatusMessage = "Testing…"
        HanWidgetUpdater.updateAllWidgets(appContext, overrideStatusMessage = "Testing…")

        return try {
            val engine = SpeedTestEngine()
            val result = engine.runFullTest(
                pingHost = "1.1.1.1",
                runPing = true,
                runDownload = true,
                runUpload = true,
                maxDurationSeconds = 16L,
                currentTransportProvider = { monitor.captureSnapshot().transport }
            ) { phase, _, _, _, _ ->
                // Strictly hide intermediate Mbps readings; report only concise phase text
                onPhaseUpdate?.invoke(phase.label)
            }

            val endSnap = monitor.captureSnapshot()
            val now = System.currentTimeMillis()
            val db = HanDatabase.getInstance(appContext)
            val diagRepo = HanDiagnosticsRepository(
                db.signalDiagnosticDao(),
                db.speedTestDao(),
                db.networkEventDao()
            )

            result.fold(
                onSuccess = { summary ->
                    val netTypeLabel = HanDiagnosticsRepository.normalizeNetworkType(endSnap.transport)
                    val summaryLine = buildString {
                        append("Widget Speed Test on $netTypeLabel: ")
                        append("Down ${summary.downloadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "Unavailable"}, ")
                        append("Up ${summary.uploadMbps?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "Unavailable"}")
                        summary.pingMs?.let { append(", Ping ${String.format(Locale.US, "%.1f ms", it)}") }
                    }

                    runCatching {
                        diagRepo.insertSpeedTest(
                            HanDiagnosticsRepository.createSpeedTestEntity(
                                snapshot = endSnap,
                                summary = summary,
                                status = "COMPLETED",
                                endpointLabel = summary.endpointLabel,
                                timestampMillis = now
                            )
                        )
                        diagRepo.insertDiagnostic(
                            HanDiagnosticsRepository.createDiagnosticEntity(
                                snapshot = endSnap,
                                speedSummary = summary,
                                diagnosticSummary = summaryLine,
                                timestampMillis = now
                            )
                        )
                    }

                    val alert = NetworkStatusNotificationTracker.evaluateSpeedTestSuccess(summary)
                    prefs.isSpeedTestRunning = false
                    prefs.lastSpeedTestStatusMessage = alert.message
                    prefs.lastSpeedTestFeedbackMillis = now
                    HanWidgetNotificationHelper.showShortFeedback(appContext, alert.message, showToast = showToast)
                    HanWidgetUpdater.updateAllWidgets(appContext, measureFreshDelta = false, overrideStatusMessage = alert.message)
                    true
                },
                onFailure = { err ->
                    val hanError = err.toHanError("speed test")
                    val alert = NetworkStatusNotificationTracker.evaluateSpeedTestError(hanError, endSnap)
                    runCatching {
                        diagRepo.insertSpeedTest(
                            HanDiagnosticsRepository.createSpeedTestEntity(
                                snapshot = endSnap,
                                summary = null,
                                status = "FAILED: ${alert.message}",
                                endpointLabel = SpeedTestEngine.DEFAULT_ENDPOINT.label,
                                timestampMillis = now
                            )
                        )
                    }
                    prefs.isSpeedTestRunning = false
                    prefs.lastSpeedTestStatusMessage = alert.message
                    prefs.lastSpeedTestFeedbackMillis = now
                    HanWidgetNotificationHelper.showShortFeedback(appContext, alert.message, showToast = showToast)
                    HanWidgetUpdater.updateAllWidgets(appContext, overrideStatusMessage = alert.message)
                    false
                }
            )
        } catch (_: CancellationException) {
            prefs.isSpeedTestRunning = false
            prefs.lastSpeedTestStatusMessage = "Test interrupted"
            HanWidgetNotificationHelper.showShortFeedback(appContext, "Test interrupted", showToast = showToast)
            HanWidgetUpdater.updateAllWidgets(appContext, overrideStatusMessage = "Test interrupted")
            false
        } catch (t: Throwable) {
            val hanError = t.toHanError("speed test")
            val msg = if (hanError is HanError.NoActiveNetwork) "No internet" else "Test failed"
            prefs.isSpeedTestRunning = false
            prefs.lastSpeedTestStatusMessage = msg
            HanWidgetNotificationHelper.showShortFeedback(appContext, msg, showToast = showToast)
            HanWidgetUpdater.updateAllWidgets(appContext, overrideStatusMessage = msg)
            false
        }
    }
}
