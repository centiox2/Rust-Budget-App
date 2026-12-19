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
        instance
            ?: synchronized(this) {
                instance
                    ?: BudgetRepository(AndroidBudgetStorage(app), AndroidBudgetStorage(app, "verdant-real.vdb", false)).also { instance = it }
            }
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
            // In sample mode the inbox scan on exit records these into the real ledger instead.
            if (!data.onboarded || !data.smsImport || data.sampleMode) data
            else {
                val result = data.importMpesaMessages(bodies)
                added = result.added
                result.data
            }
        }
        if (notify && added.isNotEmpty()) notify(app, added, snapshot)
        if (added.isNotEmpty()) QuickEntryWidget.refresh(app)
        return added
    }

    /** Reads M-Pesa messages from the inbox since the configured start date. */
    suspend fun scanInbox(app: Application): List<Entry> {
        if (!hasPermission(app)) return emptyList()
        val data = Ledger.repository(app).current()
        if (!data.smsImport || data.sampleMode) return emptyList()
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
        var added = emptyList<Entry>()
        Ledger.repository(app).update { current ->
            if (!current.onboarded || !current.smsImport || current.sampleMode) current
            else current.scanMpesaInbox(bodies).also { added = it.added }.data
        }
        if (added.isNotEmpty()) QuickEntryWidget.refresh(app)
        return added
    }

    const val ACTION_CATEGORY = "com.centiox.verdant.SET_CATEGORY"
    const val ACTION_NOTE = "com.centiox.verdant.ADD_NOTE"
    const val NOTE_KEY = "note"

    private fun allowed(app: Application) =
        android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Two likely categories for a quick re-file, most-used first, excluding the current one. */
    private fun suggestions(data: BudgetData, entry: Entry): List<String> {
        val recent = data.transactions.filter { it.type == entry.type && it.category != entry.category && it.category != FEE_CATEGORY }
        val ranked = recent.groupingBy { it.category }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        return (ranked + listOf("Groceries", "Transport", "Dining", "Utilities")).filter { it != entry.category && it in data.activeCategories() }.distinct().take(2)
    }

    fun notify(app: Application, added: List<Entry>, data: BudgetData, filed: String? = null) {
        if (!allowed(app)) return
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "M-Pesa transactions", NotificationManager.IMPORTANCE_LOW))
        val private = data.appLock || data.hideBalances
        val single = added.singleOrNull()
        val open =
            Intent(app, MainActivity::class.java)
                .apply { if (single != null) putExtra("editEntry", single.id) else putExtra("openTools", "Sms") }
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val id = (single?.id ?: added.first().id).hashCode()
        val builder =
            NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(
                    when (filed) {
                        null -> "M-Pesa recorded"
                        "note saved" -> "Note saved"
                        else -> "Filed under $filed"
                    }
                )
                .setContentText(
                    if (private) "${added.size} transaction${if (added.size == 1) "" else "s"} added to Verdant."
                    else describeImport(added, data.currency) + (single?.let { " · ${it.category}" } ?: "")
                )
                .setContentIntent(PendingIntent.getActivity(app, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        // Quick edits without opening the app (not offered while the app is locked).
        if (single != null && !data.appLock && single.type != "transfer" && filed == null) {
            suggestions(data, single).forEachIndexed { i, category ->
                val intent =
                    Intent(app, NotificationActionReceiver::class.java)
                        .setAction(ACTION_CATEGORY)
                        .putExtra("entry", single.id)
                        .putExtra("category", category)
                        .putExtra("notification", id)
                builder.addAction(0, category, PendingIntent.getBroadcast(app, id * 4 + i, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            val reply = androidx.core.app.RemoteInput.Builder(NOTE_KEY).setLabel("Note for ${single.title}").build()
            val noteIntent =
                Intent(app, NotificationActionReceiver::class.java).setAction(ACTION_NOTE).putExtra("entry", single.id).putExtra("notification", id)
            builder.addAction(
                NotificationCompat.Action.Builder(
                        0,
                        "Add note",
                        PendingIntent.getBroadcast(app, id * 4 + 3, noteIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE),
                    )
                    .addRemoteInput(reply)
                    .build()
            )
        }
        manager.notify(id, builder.build())
    }
}

/** Handles the category and note buttons on M-Pesa notifications. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as Application
        val entryId = intent.getStringExtra("entry") ?: return
        val notificationId = intent.getIntExtra("notification", 0)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                var updated: Entry? = null
                var snapshot = BudgetData()
                Ledger.repository(app).update { data ->
                    val entry = data.transactions.firstOrNull { it.id == entryId } ?: return@update data
                    val next =
                        when (intent.action) {
                            MpesaSync.ACTION_CATEGORY -> {
                                val category = intent.getStringExtra("category")?.takeIf { it in data.allCategories() } ?: return@update data
                                // Learn the payee, as an edit in the app would.
                                data.copy(
                                    transactions = data.transactions.map { if (it.id == entryId) it.copy(category = category, splits = emptyList()) else it },
                                    payeeCategories = data.payeeCategories + (entry.title.lowercase().take(100) to category),
                                )
                            }
                            MpesaSync.ACTION_NOTE -> {
                                val note = androidx.core.app.RemoteInput.getResultsFromIntent(intent)?.getCharSequence(MpesaSync.NOTE_KEY)?.toString()?.trim().orEmpty()
                                if (note.isEmpty()) return@update data
                                data.copy(transactions = data.transactions.map { if (it.id == entryId) it.copy(note = (it.note + if (it.note.isBlank()) "" else " · ").plus(note).take(1000)) else it })
                            }
                            else -> data
                        }
                    updated = next.transactions.firstOrNull { it.id == entryId }
                    snapshot = next
                    next
                }
                updated?.let { e ->
                    MpesaSync.notify(app, listOf(e), snapshot, filed = if (intent.action == MpesaSync.ACTION_CATEGORY) e.category else "note saved")
                } ?: app.getSystemService(NotificationManager::class.java).cancel(notificationId)
            } catch (e: Exception) {
                ErrorLog.record("notification action", e)
            } finally {
                pending.finish()
            }
        }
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
            } catch (e: Exception) {
                // The inbox scan on next launch retries anything missed here.
                ErrorLog.record("SMS receiver", e)
            } finally {
                pending.finish()
            }
        }
    }
}
