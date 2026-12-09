package com.umbette.nozzleguardian.android

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.umbette.nozzleguardian.R
import com.umbette.nozzleguardian.engine.DormancyEngine
import com.umbette.nozzleguardian.engine.PurgeMode
import com.umbette.nozzleguardian.engine.WorkspaceEngine

/**
 * "Purge now" action on the inactivity reminder: a manual purge the user starts
 * from the notification (free tier), executed by a one-off worker.
 */
object PurgeActions {
    const val ACTION_PURGE_NOW = "com.umbette.nozzleguardian.action.PURGE_NOW"
    const val EXTRA_PRINTER_ID = "printer_id"
    const val EXTRA_MODE = "mode"
    const val EXTRA_NOTIFICATION_ID = "notification_id"

    fun purgeNowAction(context: Context, printerId: String, mode: PurgeMode, notificationId: Int): NotificationCompat.Action {
        val intent = Intent(context, PurgeActionReceiver::class.java).apply {
            action = ACTION_PURGE_NOW
            putExtra(EXTRA_PRINTER_ID, printerId)
            putExtra(EXTRA_MODE, mode.name)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(0, context.getString(R.string.notif_action_purge_now), pi).build()
    }
}

class PurgeActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PurgeActions.ACTION_PURGE_NOW) return
        val printerId = intent.getStringExtra(PurgeActions.EXTRA_PRINTER_ID) ?: return
        val mode = intent.getStringExtra(PurgeActions.EXTRA_MODE) ?: return
        val notifId = intent.getIntExtra(PurgeActions.EXTRA_NOTIFICATION_ID, 0)
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(notifId)
        val req = OneTimeWorkRequestBuilder<ManualPurgeWorker>()
            .setInputData(workDataOf(PurgeActions.EXTRA_PRINTER_ID to printerId, PurgeActions.EXTRA_MODE to mode))
            .build()
        WorkManager.getInstance(context).enqueue(req)
    }
}

class ManualPurgeWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val printerId = inputData.getString(PurgeActions.EXTRA_PRINTER_ID) ?: return Result.failure()
        val mode = runCatching { PurgeMode.valueOf(inputData.getString(PurgeActions.EXTRA_MODE) ?: "") }.getOrNull()
            ?: return Result.failure()
        val store = StateStore(applicationContext)
        val ws = store.loadWorkspace()
        val printer = ws.printers.firstOrNull { it.id == printerId } ?: return Result.failure()
        val st = printer.state
        val client = LanPrinterClient(applicationContext, store)
        val outcome = client.dispatchPurge(host = st.printerHost, port = st.printerPort, mode = mode, printerState = st)
        if (outcome.success) {
            val next = printer.copy(state = DormancyEngine.markPurgeExecuted(st, mode))
            store.saveWorkspace(WorkspaceEngine.upsertPrinter(ws, next, setActive = ws.activePrinterId == printer.id))
            NotificationHelper.showAlert(
                applicationContext,
                applicationContext.getString(R.string.notif_manual_purge_ok_title),
                applicationContext.getString(R.string.banner_purge_ok, "${printer.displayName} • ${mode.name}"),
                notificationId = 1400,
            )
        } else {
            NotificationHelper.showAlert(
                applicationContext,
                applicationContext.getString(R.string.notif_manual_purge_fail_title),
                applicationContext.getString(R.string.banner_purge_fail, "${printer.displayName}: ${outcome.message}"),
                notificationId = 1400,
            )
        }
        return Result.success()
    }
}
