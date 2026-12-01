package com.centiox.verdant

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.atStartOfDayIn

/**
 * One repository per process, so the SMS receiver and the open app share the same in-memory
 * ledger: a message recorded in the background appears on screen immediately, and neither side
 * can overwrite the other's changes.
 */
object Ledger {
    @Volatile private var instance: BudgetRepository? = null

    fun repository(app: Application): BudgetRepository =
        instance ?: synchronized(this) { instance ?: BudgetRepository(AndroidBudgetStorage(app)).also { instance = it } }
}

object MpesaSync {
    private const val CHANNEL = "verdant-mpesa"

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun isMpesaSender(address: String?) =
        address != null && address.replace("-", "").contains("MPESA", ignoreCase = true)

    /** Records new confirmations. Returns the entries that were added. */
    suspend fun record(app: Application, bodies: List<String>, notify: Boolean): List<Entry> {
        if (bodies.isEmpty()) return emptyList()
        val repository = Ledger.repository(app)
        var added = emptyList<Entry>()
        var snapshot = BudgetData()
        repository.update { data ->
            snapshot = data
            if (!data.onboarded || !data.smsImport) data
            else {
                val result = data.importMpesaMessages(bodies)
                added = result.added
                result.data
            }
        }
        if (notify && added.isNotEmpty()) notify(app, added, snapshot)
        return added
    }

    /** Reads M-Pesa messages from the inbox since the configured start date. */
    suspend fun scanInbox(app: Application): List<Entry> {
        if (!hasPermission(app)) return emptyList()
        val data = Ledger.repository(app).current()
        if (!data.smsImport) return emptyList()
        val since = data.smsSince ?: (currentMonth() + "-01")
        val sinceMillis =
            kotlinx.datetime.LocalDate.parse(since)
                .atStartOfDayIn(kotlinx.datetime.TimeZone.currentSystemDefault())
                .toEpochMilliseconds()
        val bodies =
            withContext(Dispatchers.IO) {
                val result = mutableListOf<String>()
                app.contentResolver
                    .query(
                        Telephony.Sms.Inbox.CONTENT_URI,
                        arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
                        "${Telephony.Sms.DATE} >= ?",
                        arrayOf(sinceMillis.toString()),
                        "${Telephony.Sms.DATE} ASC",
                    )
                    ?.use { cursor ->
                        while (cursor.moveToNext() && result.size < 5000) {
                            if (isMpesaSender(cursor.getString(0))) cursor.getString(1)?.let(result::add)
                        }
                    }
                result
            }
        return record(app, bodies, notify = false)
    }

    private fun notify(app: Application, added: List<Entry>, data: BudgetData) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "M-Pesa transactions", NotificationManager.IMPORTANCE_LOW)
        )
        val private = data.appLock || data.hideBalances
        val intent =
            Intent(app, MainActivity::class.java)
                .putExtra("openTools", "Sms")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(app, 91, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification =
            NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("M-Pesa recorded")
                .setContentText(if (private) "${added.size} transaction${if (added.size == 1) "" else "s"} added to Verdant." else describeImport(added, data.currency))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build()
        manager.notify(added.first().id.hashCode(), notification)
    }
}

/** Receives incoming SMS and records M-Pesa confirmations as they arrive. */
class MpesaSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // Long confirmations arrive as several parts from the same sender.
        val bodies =
            messages
                .groupBy { it.originatingAddress }
                .filterKeys(MpesaSync::isMpesaSender)
                .values
                .map { parts -> parts.joinToString("") { it.messageBody.orEmpty() } }
        if (bodies.isEmpty()) return
        val app = context.applicationContext as Application
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                MpesaSync.record(app, bodies, notify = true)
            } catch (_: Exception) {
                // The inbox scan on next launch retries anything missed here.
            } finally {
                pending.finish()
            }
        }
    }
}
