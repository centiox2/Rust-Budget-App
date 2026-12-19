package com.centiox.verdant

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home-screen widget: balance, today's safe spend, M-Pesa fees and quick-entry buttons. */
class QuickEntryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext as Application
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val data = runCatching { Ledger.repository(app).current() }.getOrNull()
                ids.forEach { id -> manager.updateAppWidget(id, views(context, data)) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun views(context: Context, data: BudgetData?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.quick_entry_widget)
            val accent =
                themeAccent(
                    context.getSharedPreferences("verdant-native", Context.MODE_PRIVATE).getString("accent", DEFAULT_BACKGROUND)
                        ?: DEFAULT_BACKGROUND
                )
            views.setTextColor(R.id.widget_title, accent.toArgb())
            if (data == null || !data.onboarded) {
                views.setTextViewText(R.id.widget_balance, "Set up Verdant")
                views.setTextViewText(R.id.widget_today, "")
                views.setTextViewText(R.id.widget_fees, "")
            } else if (data.appLock || data.hideBalances) {
                views.setTextViewText(R.id.widget_balance, "••••")
                views.setTextViewText(R.id.widget_today, "Balances hidden")
                views.setTextViewText(R.id.widget_fees, "")
            } else {
                val balance = data.accounts.sumOf { data.accountBalance(it.id) }
                views.setTextViewText(R.id.widget_balance, money(balance, data.currency))
                val period = data.period(today())
                val limits = data.limitsFor(period)
                val left = limits.values.sum() - limits.keys.sumOf { data.periodSpending(period, it) }
                val days = (period.end.toEpochDays() - today().toEpochDays()).toInt().coerceAtLeast(1)
                views.setTextViewText(
                    R.id.widget_today,
                    if (limits.isEmpty()) "No budget set" else if (left <= 0) "Budget used up" else "${money(left / days, data.currency)} safe today",
                )
                val fees = data.index.month(currentMonth()).sumOf { it.fee?.amount ?: 0L }
                views.setTextViewText(R.id.widget_fees, if (fees > 0) "${money(fees, data.currency)} fees this month" else "")
            }
            listOf("expense" to R.id.widget_expense, "income" to R.id.widget_income).forEachIndexed { index, (type, view) ->
                val intent =
                    Intent(context, MainActivity::class.java)
                        .setAction("com.centiox.verdant.QUICK_$type")
                        .putExtra("quickAdd", type)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                views.setOnClickPendingIntent(
                    view,
                    PendingIntent.getActivity(context, index + 50, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
            }
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            views.setOnClickPendingIntent(
                R.id.widget_balance,
                PendingIntent.getActivity(context, 60, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
            return views
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, QuickEntryWidget::class.java))
            if (ids.isNotEmpty())
                context.sendBroadcast(
                    Intent(context, QuickEntryWidget::class.java)
                        .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                )
        }

        fun pin(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            if (manager.isRequestPinAppWidgetSupported)
                manager.requestPinAppWidget(ComponentName(context, QuickEntryWidget::class.java), null, null)
            else Toast.makeText(context, "Add Verdant from your launcher's widgets list.", Toast.LENGTH_LONG).show()
        }
    }
}
