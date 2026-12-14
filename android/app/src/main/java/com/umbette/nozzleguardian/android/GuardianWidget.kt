package com.umbette.nozzleguardian.android

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.umbette.nozzleguardian.R
import com.umbette.nozzleguardian.engine.ClimateEngine
import com.umbette.nozzleguardian.engine.IdleTracker
import com.umbette.nozzleguardian.engine.PrinterKind
import com.umbette.nozzleguardian.engine.PrinterProfile
import com.umbette.nozzleguardian.engine.ProFeature
import com.umbette.nozzleguardian.engine.PurgeMode

/**
 * Home-screen widget: idle days of the active printer, when the next purge is due and a
 * "Purge now" button. It reads only stored state (no network), so refreshing is cheap.
 */
class GuardianWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
    }

    companion object {
        private const val WIDGET_NOTIFICATION_ID = 1500
        private const val GREEN = 0xFF22C55E.toInt()
        private const val AMBER = 0xFFF59E0B.toInt()
        private const val MUTED = 0xFF94A3B8.toInt()

        /** Redraws every placed widget; safe to call when none is placed. */
        fun requestUpdate(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching {
                manager.getAppWidgetIds(ComponentName(context, GuardianWidget::class.java))
            }.getOrNull() ?: return
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val store = StateStore(context)
            val ws = store.loadWorkspace()
            val printer = ws.activePrinter ?: ws.printers.firstOrNull()
            val adaptive = store.loadEntitlement().hasAccess(ProFeature.CLIMATE_ADAPTIVE)
            val views = buildViews(context, printer, adaptive)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun buildViews(context: Context, printer: PrinterProfile?, adaptive: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_guardian)
            val openApp = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, openApp)

            if (printer == null || printer.state.printerHost.isBlank()) {
                views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))
                views.setTextViewText(R.id.widget_status, context.getString(R.string.widget_no_printer))
                views.setTextColor(R.id.widget_status, MUTED)
                views.setViewVisibility(R.id.widget_purge, View.GONE)
                return views
            }

            val st = printer.state
            views.setTextViewText(R.id.widget_title, printer.displayName)
            if (st.lastPrinterKind == PrinterKind.LASER) {
                views.setTextViewText(R.id.widget_status, context.getString(R.string.widget_laser))
                views.setTextColor(R.id.widget_status, MUTED)
                views.setViewVisibility(R.id.widget_purge, View.GONE)
                return views
            }

            val threshold = ClimateEngine.effectiveThreshold(st, adaptive).days
            val idle = IdleTracker.idleDays(st)
            val (text, color) = when {
                idle == null -> context.getString(R.string.widget_never_checked) to MUTED
                idle == 0 -> context.getString(R.string.home_idle_today) to GREEN
                idle >= threshold -> context.getString(R.string.home_idle_due, idle) to AMBER
                else -> context.getString(R.string.home_idle_days, idle, threshold - idle) to MUTED
            }
            views.setTextViewText(R.id.widget_status, text)
            views.setTextColor(R.id.widget_status, color)

            val sixTank = st.inkProfile == "cmyk6"
            val mode = if (sixTank) PurgeMode.CMYK6 else PurgeMode.CMYK
            val purgeIntent = Intent(context, PurgeActionReceiver::class.java).apply {
                action = PurgeActions.ACTION_PURGE_NOW
                putExtra(PurgeActions.EXTRA_PRINTER_ID, printer.id)
                putExtra(PurgeActions.EXTRA_MODE, mode.name)
                putExtra(PurgeActions.EXTRA_NOTIFICATION_ID, WIDGET_NOTIFICATION_ID)
            }
            val purgePi = PendingIntent.getBroadcast(
                context,
                printer.id.hashCode(),
                purgeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setViewVisibility(R.id.widget_purge, View.VISIBLE)
            views.setOnClickPendingIntent(R.id.widget_purge, purgePi)
            return views
        }
    }
}
