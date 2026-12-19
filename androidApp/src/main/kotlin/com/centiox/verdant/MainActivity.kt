package com.centiox.verdant

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class BudgetViewModel(private val app: Application) : AndroidViewModel(app) {
    val repository = Ledger.repository(app)
    private val stagedExport = AndroidBudgetStorage(app, "verdant-export.vdb", false)
    private val imported = MutableStateFlow<String?>(null)
    val importedBackup = imported.asStateFlow()
    var unlocked by mutableStateOf(false)

    fun consumeImport() {
        imported.value = null
    }

    fun saveDraft(draft: EntryDraft?) {
        viewModelScope.launch {
            try {
                repository.updateDraft(draft)
            } catch (_: Exception) {
                Toast.makeText(app, "Draft could not be saved", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun stageExport(payload: String, ready: () -> Unit) =
        viewModelScope.launch {
            try {
                stagedExport.write(payload)
                ready()
            } catch (_: Exception) {
                Toast.makeText(app, "Could not prepare export", Toast.LENGTH_LONG).show()
            }
        }

    fun cancelExport() {
        viewModelScope.launch { stagedExport.delete() }
    }

    fun exportTo(uri: Uri) =
        viewModelScope.launch {
            try {
                // Persisted encrypted staging survives process death while the document picker is
                // open.
                val payload =
                    stagedExport.read() ?: error("Choose Export again; this request expired.")
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                        it.write(payload)
                    } ?: error("Could not open destination.")
                }
                if (payload.trimStart().startsWith('{'))
                    repository.update { it.copy(lastBackupDate = today().toString()) }
                stagedExport.delete()
                Toast.makeText(app, "Export saved", Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Toast.makeText(app, "Export failed. Your ledger is unchanged.", Toast.LENGTH_LONG)
                    .show()
            }
        }

    fun importFrom(uri: Uri) =
        viewModelScope.launch {
            try {
                val text =
                    withContext(Dispatchers.IO) {
                        app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                            val result = StringBuilder()
                            val buffer = CharArray(8192)
                            while (true) {
                                val n = reader.read(buffer)
                                if (n < 0) break
                                require(result.length + n <= 40_000_000) { "File is too large." }
                                result.append(buffer, 0, n)
                            }
                            result.toString()
                        } ?: error("Could not read this file.")
                    }
                imported.value = text
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(
                        app,
                        e.message ?: "Import failed. Your ledger is unchanged.",
                        Toast.LENGTH_LONG,
                    )
                    .show()
            }
        }
}

class MainActivity : FragmentActivity() {
    private val model by viewModels<BudgetViewModel>()
    private var quickAdd by mutableStateOf<String?>(null)
    private var tools by mutableStateOf<String?>(null)
    private var editEntry by mutableStateOf<String?>(null)
    private var barsDark: Boolean? = null
    private var lastSynced: BudgetData? = null
    private var widgetRefresh: kotlinx.coroutines.Job? = null

    /** Coalesces bursts of changes (imports, bulk edits) into one widget refresh. */
    private fun refreshWidgetSoon() {
        widgetRefresh?.cancel()
        widgetRefresh =
            lifecycleScope.launch {
                delay(1_500)
                QuickEntryWidget.refresh(applicationContext)
            }
    }
    private val receipts by lazy { ReceiptStore(application) }

    private fun applySystemBars(data: BudgetData) {
        val dark =
            when (data.theme) {
                "light" -> false
                "system" ->
                    (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
                else -> true
            }
        if (barsDark == dark) return
        barsDark = dark
        enableEdgeToEdge(
            statusBarStyle =
                if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle =
                if (dark) SystemBarStyle.dark(android.graphics.Color.BLACK)
                else SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE),
        )
    }

    /** Asks for an M-Pesa statement PDF password with a plain system dialog. */
    private fun askPassword(retry: Boolean, done: (String?) -> Unit) {
        val field =
            android.widget.EditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                hint = "Statement password"
            }
        val padding = (20 * resources.displayMetrics.density).toInt()
        android.app.AlertDialog.Builder(this)
            .setTitle(if (retry) "Wrong password — try again" else "Statement password")
            .setMessage("Safaricom sends the password for your M-Pesa statement by SMS.")
            .setView(android.widget.FrameLayout(this).apply { setPadding(padding, 0, padding, 0); addView(field) })
            .setPositiveButton("Open") { _, _ -> done(field.text.toString()) }
            .setNegativeButton("Cancel") { _, _ -> done(null) }
            .setOnCancelListener { done(null) }
            .show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readShortcuts(intent)
    }

    private fun readShortcuts(intent: Intent) {
        quickAdd = intent.getStringExtra("quickAdd")?.takeIf { it in listOf("income", "expense") }
        editEntry = intent.getStringExtra("editEntry")?.takeIf { it.length <= 80 }
        tools =
            intent.getStringExtra("openTools")?.takeIf {
                it in
                    planningTitles.keys
            }
    }

    private fun authenticate(result: (Boolean) -> Unit) {
        val mask =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (
            BiometricManager.from(this).canAuthenticate(mask) != BiometricManager.BIOMETRIC_SUCCESS
        ) {
            Toast.makeText(
                    this,
                    "Set up a device screen lock or biometric authentication in Android settings first.",
                    Toast.LENGTH_LONG,
                )
                .show()
            result(false)
            return
        }
        val prompt =
            BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(
                        value: BiometricPrompt.AuthenticationResult
                    ) {
                        model.unlocked = true
                        result(true)
                    }

                    override fun onAuthenticationError(code: Int, message: CharSequence) {
                        result(false)
                    }
                },
            )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Verdant")
                .setSubtitle("Use your device biometric or screen-lock credential")
                .setAllowedAuthenticators(mask)
                .build()
        )
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.unlocked = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readShortcuts(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK),
        )
        setContent {
            val imported by model.importedBackup.collectAsState()
            val data by model.repository.data.collectAsState()
            var initiallyLoaded by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                runCatching { model.repository.load() }
                initiallyLoaded = true
            }
            val export =
                rememberLauncherForActivityResult(
                    ActivityResultContracts.CreateDocument("application/octet-stream")
                ) { uri ->
                    if (uri != null) model.exportTo(uri) else model.cancelExport()
                }
            val restore =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) model.importFrom(uri)
                }
            val permission =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            val scope = rememberCoroutineScope()
            var photoCallback by remember { mutableStateOf<((String?) -> Unit)?>(null) }
            val photo =
                rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    val done = photoCallback
                    photoCallback = null
                    if (uri == null) done?.invoke(null)
                    else
                        scope.launch {
                            val id =
                                try {
                                    receipts.save(uri)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    ErrorLog.record("receipt photo", e)
                                    Toast.makeText(this@MainActivity, "Could not add that photo.", Toast.LENGTH_SHORT).show()
                                    null
                                }
                            done?.invoke(id)
                        }
                }
            var pendingPdf by remember { mutableStateOf<ByteArray?>(null) }
            val pdfExport =
                rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
                    val bytes = pendingPdf
                    pendingPdf = null
                    if (uri != null && bytes != null)
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("Could not open destination.") }
                                Toast.makeText(this@MainActivity, "Statement saved", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                ErrorLog.record("pdf export", e)
                                Toast.makeText(this@MainActivity, "Could not save the statement.", Toast.LENGTH_LONG).show()
                            }
                        }
                }
            var statementCallback by remember { mutableStateOf<((String?) -> Unit)?>(null) }
            fun readStatement(uri: android.net.Uri, password: String?, retry: Boolean) {
                scope.launch {
                    try {
                        val text = StatementReader.read(application, uri, password)
                        statementCallback?.invoke(text)
                        statementCallback = null
                    } catch (e: StatementReader.PasswordNeeded) {
                        askPassword(retry = password != null) { entered ->
                            if (entered == null) {
                                statementCallback?.invoke(null)
                                statementCallback = null
                            } else readStatement(uri, entered, true)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ErrorLog.record("statement import", e)
                        Toast.makeText(this@MainActivity, "Could not read that statement.", Toast.LENGTH_LONG).show()
                        statementCallback?.invoke(null)
                        statementCallback = null
                    }
                }
            }
            val statement =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri == null) {
                        statementCallback?.invoke(null)
                        statementCallback = null
                    } else readStatement(uri, null, false)
                }
            var smsCallback by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
            val smsPermission =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
                    val granted = result.values.all { it }
                    smsCallback?.invoke(granted)
                    smsCallback = null
                    if (granted && android.os.Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                    )
                        permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            val platform = remember {
                PlatformServices(
                    supportsLock = true,
                    authenticate = ::authenticate,
                    update = { next ->
                        val previous = lastSynced
                        lastSynced = next
                        applySystemBars(next)
                        // Each side effect runs only when what it depends on actually changed.
                        if (previous == null || previous.reminders != next.reminders)
                            ReminderWorker.schedule(applicationContext, next)
                        if (previous == null || previous.backgroundColor != next.backgroundColor)
                            getSharedPreferences("verdant-native", MODE_PRIVATE)
                                .edit()
                                .putString("accent", next.backgroundColor)
                                .apply()
                        if (
                            previous == null ||
                                previous.transactions !== next.transactions ||
                                previous.accounts !== next.accounts ||
                                previous.budgets !== next.budgets ||
                                previous.hideBalances != next.hideBalances ||
                                previous.appLock != next.appLock ||
                                previous.currency != next.currency ||
                                previous.backgroundColor != next.backgroundColor
                        )
                            refreshWidgetSoon()
                        if (
                            (previous == null || previous.reminders != next.reminders) &&
                            next.reminders &&
                                android.os.Build.VERSION.SDK_INT >= 33 &&
                                ContextCompat.checkSelfPermission(
                                    this,
                                    android.Manifest.permission.POST_NOTIFICATIONS,
                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                        ) {
                            val prefs = getSharedPreferences("verdant-native", MODE_PRIVATE)
                            if (!prefs.getBoolean("askedNotifications", false)) {
                                prefs.edit().putBoolean("askedNotifications", true).apply()
                                permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                    haptic = {
                        window.decorView.performHapticFeedback(
                            android.view.HapticFeedbackConstants.KEYBOARD_TAP
                        )
                    },
                    pinWidget = { QuickEntryWidget.pin(this) },
                    saveDraft = model::saveDraft,
                    smsSupported = true,
                    requestSmsAccess = { done ->
                        if (MpesaSync.hasPermission(this)) done(true)
                        else {
                            smsCallback = done
                            smsPermission.launch(
                                arrayOf(android.Manifest.permission.READ_SMS, android.Manifest.permission.RECEIVE_SMS)
                            )
                        }
                    },
                    name = "Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}",
                    pickPhoto = { done ->
                        photoCallback = done
                        photo.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    loadPhoto = { id -> runCatching { receipts.load(id) }.getOrNull() },
                    deletePhoto = { id -> receipts.delete(id) },
                    exportPdf = { doc ->
                        scope.launch {
                            try {
                                pendingPdf = withContext(Dispatchers.Default) { PdfStatement.render(doc) }
                                pdfExport.launch(doc.fileName)
                            } catch (e: Exception) {
                                ErrorLog.record("pdf render", e)
                                Toast.makeText(this@MainActivity, "Could not create the statement.", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    importStatement = { done ->
                        statementCallback = done
                        statement.launch(arrayOf("application/pdf", "text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "application/octet-stream"))
                    },
                    scanMpesaInbox = {
                        val added = MpesaSync.scanInbox(application)
                        if (added.isNotEmpty())
                            Toast.makeText(
                                    this,
                                    describeImport(added, model.repository.data.value.currency),
                                    Toast.LENGTH_LONG,
                                )
                                .show()
                    },
                    openNotificationSettings = {
                        startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                        )
                    },
                )
            }
            val locked = data.appLock && !model.unlocked
            SideEffect {
                if (data.appLock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            val pages = rememberSaveableStateHolder()
            if (initiallyLoaded && !locked)
                pages.SaveableStateProvider("unlocked-ledger") {
                    App(
                        model.repository,
                        onExport = { payload ->
                            model.stageExport(payload) {
                                export.launch(
                                    "verdant-${today()}.${if (payload.startsWith("Verdant diagnostics")) "txt" else if (payload.trimStart().startsWith('{')) "json" else "csv"}"
                                )
                            }
                        },
                        onImport = {
                            restore.launch(
                                arrayOf(
                                    "application/json",
                                    "text/*",
                                    "application/octet-stream",
                                    "application/vnd.ms-excel",
                                )
                            )
                        },
                        backHandler = { enabled, action -> BackHandler(enabled, action) },
                        externalBackup = imported,
                        onExternalBackupConsumed = model::consumeImport,
                        rootModifier = Modifier.semantics { testTagsAsResourceId = true },
                        platform = platform,
                        quickAddType = quickAdd,
                        onQuickAddConsumed = {
                            quickAdd = null
                            intent.removeExtra("quickAdd")
                        },
                        requestedTools = tools,
                        onRequestedToolsConsumed = {
                            tools = null
                            intent.removeExtra("openTools")
                        },
                        requestedEdit = editEntry,
                        onRequestedEditConsumed = {
                            editEntry = null
                            intent.removeExtra("editEntry")
                        },
                    )
                }
            else
                VerdantTheme(data) {
                    Column(
                        Modifier.fillMaxSize()
                            .background(HomeBackground)
                            .safeDrawingPadding()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Outlined.Spa, null, Modifier.size(48.dp), Lime)
                        Spacer(Modifier.height(24.dp))
                        Text(
                            if (locked) "Your ledger is locked." else "Opening your ledger…",
                            fontSize = 24.sp,
                        )
                        if (locked) {
                            Spacer(Modifier.height(24.dp))
                            PrimaryButton("Unlock", { authenticate {} })
                            BackHandler { finish() }
                        }
                    }
                }
        }
    }
}
