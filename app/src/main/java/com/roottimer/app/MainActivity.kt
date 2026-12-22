package com.roottimer.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.roottimer.app.ui.Accent
import com.roottimer.app.ui.Danger
import com.roottimer.app.ui.RootScreen
import com.roottimer.app.ui.RootTimerColors
import com.roottimer.app.ui.Sky
import com.roottimer.app.ui.Surface1
import com.roottimer.app.ui.TextMuted
import com.roottimer.app.ui.TextPrimary
import com.roottimer.app.ui.TextSecondary
import com.roottimer.app.ui.Warn
import rikka.shizuku.Shizuku
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {

    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private var runStartElapsed = 0L

    // ── Compose state ────────────────────────────────────────────────
    private var versionName by mutableStateOf("1.2")
    private var rootLabel by mutableStateOf("")
    private var rootDetail by mutableStateOf(" ")
    private var rootDot by mutableStateOf(TextSecondary)
    private var isRootedState by mutableStateOf(false)
    private var shizukuLabel by mutableStateOf("")
    private var shizukuDot by mutableStateOf(TextSecondary)
    private var adbLabel by mutableStateOf("")
    private var adbDot by mutableStateOf(TextMuted)
    private var adbActive by mutableStateOf(false)
    private var runLabel by mutableStateOf("")
    private var runEnabled by mutableStateOf(false)
    private var isRunning by mutableStateOf(false)
    private var statusText by mutableStateOf("")
    private var statusColor by mutableStateOf(TextSecondary)
    private var autoRoot by mutableStateOf(false)
    private var autoSoftReboot by mutableStateOf(false)
    private var adbMode by mutableStateOf(true)
    private var safeMode by mutableStateOf(false)
    private var showRunConfirm by mutableStateOf(false)
    private var showAutoConfirm by mutableStateOf(false)
    private var showSoftRebootConfirm by mutableStateOf(false)
    private var showAutoSoftRebootConfirm by mutableStateOf(false)
    private val logs = mutableStateListOf<String>()

    private var boundService: IRootService? = null
    private var boundArgs: Shizuku.UserServiceArgs? = null
    private var runRequested = false
    @Volatile private var adbProbeInFlight = false

    private val elapsedTicker = object : Runnable {
        override fun run() {
            if (!isRunning || runStartElapsed <= 0L) return
            val sec = ((SystemClock.elapsedRealtime() - runStartElapsed) / 1000L).coerceAtLeast(0L)
            val fmt = String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
            runLabel = getString(R.string.run_running, fmt)
            main.postDelayed(this, 1000)
        }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQ_PERM &&
                grantResult == PackageManager.PERMISSION_GRANTED
            ) {
                main.post {
                    appendLog(getString(R.string.log_granted))
                    ensureBound()
                    refreshTransportState()
                }
            } else {
                main.post {
                    appendLog(getString(R.string.log_permission_denied))
                    if (!adbActive) {
                        setStatus(getString(R.string.status_permission_denied), Danger)
                    }
                    refreshTransportState()
                }
            }
        }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        main.post {
            shizukuLabel = getString(R.string.shizuku_connected)
            shizukuDot = Accent
            refreshRunButton()
            if (checkPermission()) ensureBound() else runCatching {
                Shizuku.requestPermission(REQ_PERM)
            }
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        main.post {
            shizukuLabel = getString(R.string.shizuku_dead)
            shizukuDot = Danger
            boundService = null
            if (!adbActive) {
                setStatus(getString(R.string.status_shizuku_dead), Danger)
            }
            refreshRunButton()
        }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder?.pingBinder() != true) return
            val service = IRootService.Stub.asInterface(binder)
            boundService = service
            if (runRequested) {
                runRequested = false
                launchViaShizuku(service)
            } else {
                main.post { updateRootBadge() }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
        }
    }

    private fun ensureBound() {
        if (boundService != null || !checkPermission()) return
        val args = Shizuku.UserServiceArgs(
            ComponentName(packageName, RootService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("roottimer")
            .debuggable(false)
            .version(3)
        boundArgs = args
        runCatching { Shizuku.bindUserService(args, conn) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.2"
        }.getOrDefault("1.2")

        val prefs = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
        autoRoot = prefs.getBoolean(Prefs.AUTO_ROOT, false)
        autoSoftReboot = prefs.getBoolean(Prefs.AUTO_SOFT_REBOOT, false)
        safeMode = prefs.getBoolean(Prefs.SAFE_MODE, false)
        adbMode = AdbBridge.isEnabled(this)

        rootLabel = getString(R.string.root_checking)
        shizukuLabel = getString(R.string.shizuku_checking)
        adbLabel = getString(if (adbMode) R.string.adb_pending else R.string.adb_off)
        runLabel = getString(R.string.run_root)

        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)

        if (Shizuku.pingBinder()) {
            shizukuLabel = getString(R.string.shizuku_connected)
            shizukuDot = Accent
        } else {
            shizukuLabel = getString(R.string.shizuku_waiting)
            shizukuDot = Warn
        }

        refreshAdbStatusAsync()
        updateRootBadge()
        refreshRunButton()

        setContent {
            MaterialTheme(colorScheme = RootTimerColors) {
                val showSetupBtn = adbMode && isRootedState && !adbActive && !isRunning &&
                    (boundService != null || adbActive)

                RootScreen(
                    versionName = versionName,
                    rootLabel = rootLabel,
                    rootDetail = rootDetail,
                    rootDot = rootDot,
                    isRooted = isRootedState,
                    shizukuLabel = shizukuLabel,
                    shizukuDot = shizukuDot,
                    adbLabel = adbLabel,
                    adbDot = adbDot,
                    adbActive = adbActive,
                    showAdbSetupButton = showSetupBtn,
                    statusText = statusText,
                    statusColor = statusColor,
                    runLabel = runLabel,
                    runEnabled = runEnabled,
                    isRunning = isRunning,
                    autoRoot = autoRoot,
                    autoSoftReboot = autoSoftReboot,
                    adbMode = adbMode,
                    safeMode = safeMode,
                    logs = logs,
                    onRun = { showRunConfirm = true },
                    onSoftRebootNow = { showSoftRebootConfirm = true },
                    onSetupAdbNow = { setupAdbManually() },
                    onAutoToggle = { checked ->
                        if (checked) showAutoConfirm = true
                        else {
                            autoRoot = false
                            getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                                .edit().putBoolean(Prefs.AUTO_ROOT, false).apply()
                            appendLog(getString(R.string.log_auto_off))
                        }
                    },
                    onAutoSoftRebootToggle = { checked ->
                        if (checked) showAutoSoftRebootConfirm = true
                        else {
                            autoSoftReboot = false
                            getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                                .edit().putBoolean(Prefs.AUTO_SOFT_REBOOT, false).apply()
                            appendLog(getString(R.string.log_soft_reboot_off))
                        }
                    },
                    onAdbModeToggle = { checked ->
                        adbMode = checked
                        AdbBridge.setEnabled(this, checked)
                        if (checked) {
                            appendLog(getString(R.string.log_adb_on))
                            refreshAdbStatusAsync()
                        } else {
                            adbActive = false
                            adbLabel = getString(R.string.adb_off)
                            adbDot = TextMuted
                            appendLog(getString(R.string.log_adb_off))
                        }
                        refreshRunButton()
                    },
                    onSafeToggle = { checked ->
                        safeMode = checked
                        getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                            .edit().putBoolean(Prefs.SAFE_MODE, checked).apply()
                        if (checked) appendLog("safe mode: next run blocks modules + script dirs")
                        else appendLog("safe mode off: next run restores modules + script dirs")
                    },
                    onCopyLogs = { copyLogsToClipboard() },
                    onClearLogs = { logs.clear() },
                )

                if (showRunConfirm) {
                    val alreadyRooted = isRootedState
                    AlertDialog(
                        onDismissRequest = { showRunConfirm = false },
                        containerColor = Surface1,
                        title = {
                            Text(
                                stringResource(
                                    if (alreadyRooted) R.string.dialog_rerun_title
                                    else R.string.dialog_run_title
                                ),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                            )
                        },
                        text = {
                            Text(
                                stringResource(
                                    if (alreadyRooted) R.string.dialog_rerun_msg
                                    else R.string.dialog_run_msg
                                ),
                                color = TextSecondary,
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showRunConfirm = false
                                startRun()
                            }) {
                                Text(
                                    stringResource(R.string.dialog_confirm_run),
                                    fontWeight = FontWeight.Bold,
                                    color = if (adbActive && !alreadyRooted) Sky else Accent,
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showRunConfirm = false }) {
                                Text(stringResource(R.string.dialog_cancel), color = TextSecondary)
                            }
                        },
                    )
                }

                if (showAutoConfirm) {
                    AlertDialog(
                        onDismissRequest = {
                            showAutoConfirm = false
                            autoRoot = false
                        },
                        containerColor = Surface1,
                        title = {
                            Text(
                                stringResource(R.string.dialog_auto_title),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                            )
                        },
                        text = {
                            Text(stringResource(R.string.dialog_auto_msg), color = TextSecondary)
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showAutoConfirm = false
                                autoRoot = true
                                getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                                    .edit().putBoolean(Prefs.AUTO_ROOT, true).apply()
                                appendLog(getString(R.string.log_auto_on))
                                requestNotifPermissionIfNeeded()
                            }) {
                                Text(
                                    stringResource(R.string.dialog_auto_confirm),
                                    fontWeight = FontWeight.Bold,
                                    color = Accent,
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                showAutoConfirm = false
                                autoRoot = false
                            }) {
                                Text(stringResource(R.string.dialog_cancel), color = TextSecondary)
                            }
                        },
                    )
                }

                if (showAutoSoftRebootConfirm) {
                    AlertDialog(
                        onDismissRequest = {
                            showAutoSoftRebootConfirm = false
                            autoSoftReboot = false
                        },
                        containerColor = Surface1,
                        title = {
                            Text(
                                stringResource(R.string.dialog_auto_soft_reboot_title),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                            )
                        },
                        text = {
                            Text(
                                stringResource(R.string.dialog_auto_soft_reboot_msg),
                                color = TextSecondary,
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showAutoSoftRebootConfirm = false
                                autoSoftReboot = true
                                getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
                                    .edit().putBoolean(Prefs.AUTO_SOFT_REBOOT, true).apply()
                                appendLog(getString(R.string.log_soft_reboot_on))
                            }) {
                                Text(
                                    stringResource(R.string.dialog_auto_confirm),
                                    fontWeight = FontWeight.Bold,
                                    color = Warn,
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                showAutoSoftRebootConfirm = false
                                autoSoftReboot = false
                            }) {
                                Text(stringResource(R.string.dialog_cancel), color = TextSecondary)
                            }
                        },
                    )
                }

                if (showSoftRebootConfirm) {
                    AlertDialog(
                        onDismissRequest = { showSoftRebootConfirm = false },
                        containerColor = Surface1,
                        title = {
                            Text(
                                stringResource(R.string.dialog_soft_reboot_title),
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                            )
                        },
                        text = {
                            Text(
                                stringResource(R.string.dialog_soft_reboot_msg),
                                color = TextSecondary,
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                showSoftRebootConfirm = false
                                triggerSoftRebootNow()
                            }) {
                                Text(
                                    stringResource(R.string.dialog_soft_reboot_confirm),
                                    fontWeight = FontWeight.Bold,
                                    color = Warn,
                                )
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showSoftRebootConfirm = false }) {
                                Text(stringResource(R.string.dialog_cancel), color = TextSecondary)
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        main.post(badgePoller)
    }

    override fun onPause() {
        super.onPause()
        main.removeCallbacks(badgePoller)
    }

    override fun onDestroy() {
        super.onDestroy()
        main.removeCallbacks(elapsedTicker)
        runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionResultListener) }
        boundArgs?.let { runCatching { Shizuku.unbindUserService(it, conn, true) } }
    }

    private val badgePoller = object : Runnable {
        override fun run() {
            refreshAdbStatusAsync()
            updateRootBadge()
            main.postDelayed(this, 3000)
        }
    }

    private fun refreshTransportState() {
        refreshAdbStatusAsync()
        updateRootBadge()
        refreshRunButton()
    }

    private fun refreshAdbStatusAsync() {
        if (!adbMode) {
            adbActive = false
            adbLabel = getString(R.string.adb_off)
            adbDot = TextMuted
            return
        }
        if (adbProbeInFlight || running.get()) return
        adbProbeInFlight = true
        Thread({
            val listening = AdbBridge.listening()
            val ready = listening && AdbBridge.probe(this, 1500)
            main.post {
                adbProbeInFlight = false
                if (!adbMode) return@post
                adbActive = ready
                when {
                    ready -> {
                        adbLabel = getString(R.string.adb_ready)
                        adbDot = Sky
                        if (statusText.isBlank() ||
                            statusText == getString(R.string.status_shizuku_start)
                        ) {
                            setStatus(getString(R.string.status_adb_ready), Sky)
                        }
                    }
                    AdbBridge.isSetupDone(this) -> {
                        adbLabel = getString(R.string.adb_waiting)
                        adbDot = Warn
                    }
                    else -> {
                        adbLabel = getString(R.string.adb_pending)
                        adbDot = TextSecondary
                    }
                }
                if (!Shizuku.pingBinder() && !ready && statusText.isBlank()) {
                    setStatus(getString(R.string.status_shizuku_start), Warn)
                }
                refreshRunButton()
            }
        }, "adb-status").start()
    }

    private fun refreshRunButton() {
        if (isRunning) {
            runEnabled = false
            return
        }
        val shizukuReady = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        runEnabled = adbActive || shizukuReady
        runLabel = when {
            isRootedState -> getString(R.string.run_reroot)
            adbActive -> getString(R.string.run_root_adb)
            else -> getString(R.string.run_root)
        }
    }

    private fun updateRootBadge() {
        if (running.get()) return
        Thread({
            val rooted: Boolean? = try {
                File("/proc/modules").useLines { lines ->
                    lines.any { it.startsWith("kernelsu ") }
                }
            } catch (_: Exception) {
                null
            } ?: if (adbActive) {
                runCatching {
                    AdbBridge.exec(this, "cat /proc/modules 2>/dev/null", 4_000L)
                        .lineSequence().any { it.startsWith("kernelsu ") }
                }.getOrNull()
            } else {
                null
            } ?: runCatching {
                boundService?.isRooted()
            }.getOrNull()

            main.post {
                if (running.get()) return@post
                when (rooted) {
                    true -> {
                        isRootedState = true
                        rootLabel = getString(R.string.root_rooted)
                        rootDetail = getString(R.string.root_rooted_detail)
                        rootDot = Accent
                    }
                    false -> {
                        isRootedState = false
                        rootLabel = getString(R.string.root_not_rooted)
                        rootDetail = getString(R.string.root_not_detail)
                        rootDot = TextSecondary
                    }
                    null -> {
                        isRootedState = false
                        rootLabel = getString(R.string.root_unknown)
                        rootDetail = getString(R.string.root_unknown_detail)
                        rootDot = Warn
                    }
                }
                refreshRunButton()
            }
        }, "root-badge").start()
    }

    private fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF
            )
        }
    }

    private fun startRun() {
        val remain = bootSettleRemainingMs()
        if (remain > 0) {
            waitBootSettle(remain)
            return
        }
        if (!running.compareAndSet(false, true)) return
        isRunning = true
        runEnabled = false
        runStartElapsed = SystemClock.elapsedRealtime()
        main.post(elapsedTicker)
        logs.clear()
        appendLog(getString(R.string.log_run_started))

        // Prefer local ADB (completely Shizuku-free!) when enabled and active.
        if (adbMode && adbActive) {
            launchViaAdb()
            return
        }

        // Otherwise use the existing Shizuku UserService flow.
        runRequested = true
        if (Shizuku.getVersion() >= 11 && !checkPermission()) {
            setStatus(getString(R.string.status_requesting), Warn)
            runCatching { Shizuku.requestPermission(REQ_PERM) }
                .onFailure {
                    runRequested = false
                    finishRunUi()
                    appendLog("error: ${it.message}")
                    setStatus(getString(R.string.status_request_failed), Danger)
                }
            return
        }
        val svc = boundService
        if (svc != null) {
            runRequested = false
            launchViaShizuku(svc)
        } else {
            ensureBound()
        }
    }

    private fun launchViaAdb() {
        setStatus(getString(R.string.status_running_adb), Sky)
        Thread({
            val (exitCode, ksuLoaded) = try {
                AdbExploitRunner.run(this) { line ->
                    main.post { appendLog(line) }
                }
            } catch (t: Throwable) {
                main.post { appendLog("error: ${t.message}") }
                1 to false
            }
            handleRunCompletion(exitCode, ksuLoaded, shizukuService = null)
        }, "adb-runner").start()
    }

    private fun bootSettleRemainingMs(): Long {
        val at = getSharedPreferences(Prefs.NAME, MODE_PRIVATE)
            .getLong(Prefs.BOOT_AT_ELAPSED, -1L)
        if (at < 0) return 0L
        val delta = SystemClock.elapsedRealtime() - at
        return if (delta in 0 until BOOT_SETTLE_MS) BOOT_SETTLE_MS - delta else 0L
    }

    private fun waitBootSettle(remainMs: Long) {
        isRunning = true
        runEnabled = false
        runStartElapsed = 0L
        runLabel = getString(R.string.run_running, "${(remainMs + 999) / 1000}s")
        appendLog(getString(R.string.log_settle_wait, (remainMs + 999) / 1000))
        Thread {
            var left = remainMs
            while (left > 0) {
                main.post {
                    setStatus(getString(R.string.status_settle_fmt, (left + 999) / 1000), Warn)
                }
                val step = minOf(1_000L, left)
                Thread.sleep(step)
                left -= step
            }
            main.post {
                appendLog(getString(R.string.log_settle_done))
                isRunning = false
                updateRootBadge()
                startRun()
            }
        }.start()
    }

    private fun checkPermission(): Boolean =
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED

    private fun launchViaShizuku(service: IRootService) {
        setStatus(getString(R.string.status_running), Warn)
        val cb = object : IRootCallback.Stub() {
            override fun onLog(line: String) {
                main.post { appendLog(line) }
            }

            override fun onComplete(exitCode: Int, ksuLoaded: Boolean) {
                Thread({
                    handleRunCompletion(exitCode, ksuLoaded, shizukuService = service)
                }, "post-root").start()
            }
        }
        runCatching { service.runExploit(cb) }
            .onFailure {
                main.post {
                    appendLog("error: ${it.message}")
                    setStatus(getString(R.string.status_error), Danger)
                    finishRunUi()
                }
            }
    }

    /** Runs post-root hooks (provision local ADB, then optional auto soft reboot) on a worker thread. */
    private fun handleRunCompletion(
        exitCode: Int,
        ksuLoaded: Boolean,
        shizukuService: IRootService?,
    ) {
        main.post {
            appendLog(getString(R.string.log_exit_fmt, exitCode, ksuLoaded))
            when {
                ksuLoaded -> {
                    appendLog(getString(R.string.log_root_ok))
                    setStatus(getString(R.string.status_root_ok), Accent)
                }
                exitCode == 0 -> {
                    appendLog(getString(R.string.log_unverified))
                    setStatus(getString(R.string.status_done_unverified), Warn)
                }
                else -> {
                    appendLog(getString(R.string.log_failed))
                    setStatus(getString(R.string.status_failed_fmt, exitCode), Danger)
                }
            }
        }

        if (ksuLoaded) {
            // 1. Provision local ADB (Shizuku-free mode) first while root & Shizuku are live.
            if (adbMode && (!AdbBridge.isSetupDone(this) || !AdbBridge.probe(this, 1500))) {
                val exec: (String) -> String = { cmd ->
                    runCatching {
                        shizukuService?.execShell(cmd, 15_000L)
                            ?: AdbBridge.exec(this, cmd, 15_000L)
                    }.getOrDefault("")
                }
                val ok = AdbBridge.provision(this, exec) { line ->
                    main.post { appendLog(line) }
                }
                if (ok) {
                    main.post {
                        adbActive = true
                        adbLabel = getString(R.string.adb_ready)
                        adbDot = Sky
                    }
                }
            }

            // 2. Optional auto soft reboot (uses local ADB if ready, else Shizuku).
            if (autoSoftReboot) {
                main.post {
                    setStatus(getString(R.string.status_soft_rebooting), Warn)
                }
                runCatching { Thread.sleep(1500) }
                val exec: (String, Long) -> String = { cmd, timeout ->
                    if (AdbBridge.isEnabled(this) && AdbBridge.probe(this, 1500)) {
                        runCatching { AdbBridge.exec(this, cmd, timeout) }
                            .getOrElse {
                                runCatching { shizukuService?.execShell(cmd, timeout) }
                                    .getOrNull() ?: "error: ${it.message}"
                            }
                    } else {
                        runCatching { shizukuService?.execShell(cmd, timeout) }
                            .getOrNull() ?: "error: no shell transport"
                    }
                }
                SoftRebootHelper.run(exec) { line ->
                    main.post { appendLog(line) }
                }
            }
        }

        main.post {
            finishRunUi()
            updateRootBadge()
            refreshAdbStatusAsync()
        }
    }

    private fun setupAdbManually() {
        val svc = boundService ?: return
        if (!running.compareAndSet(false, true)) return
        isRunning = true
        runEnabled = false
        setStatus("Configuring local ADB…", Sky)
        Thread({
            val ok = AdbBridge.provision(
                context = this,
                execShell = { cmd -> runCatching { svc.execShell(cmd, 15_000L) }.getOrDefault("") },
                onLog = { line -> main.post { appendLog(line) } }
            )
            main.post {
                if (ok) {
                    adbActive = true
                    adbLabel = getString(R.string.adb_ready)
                    adbDot = Sky
                    setStatus(getString(R.string.status_adb_ready), Sky)
                }
                finishRunUi()
                refreshAdbStatusAsync()
            }
        }, "adb-setup").start()
    }

    private fun triggerSoftRebootNow() {
        if (isRunning) return
        setStatus(getString(R.string.status_soft_rebooting), Warn)
        Thread({
            val exec: (String, Long) -> String = { cmd, timeout ->
                if (adbMode && AdbBridge.probe(this, 1500)) {
                    runCatching { AdbBridge.exec(this, cmd, timeout) }
                        .getOrElse {
                            runCatching { boundService?.execShell(cmd, timeout) }
                                .getOrNull() ?: "error: ${it.message}"
                        }
                } else {
                    runCatching { boundService?.execShell(cmd, timeout) }
                        .getOrNull() ?: "error: no shell transport"
                }
            }
            SoftRebootHelper.run(exec) { line ->
                main.post { appendLog(line) }
            }
        }, "soft-reboot").start()
    }

    private fun finishRunUi() {
        running.set(false)
        isRunning = false
        runStartElapsed = 0L
        main.removeCallbacks(elapsedTicker)
        refreshRunButton()
    }

    private fun copyLogsToClipboard() {
        val text = logs.joinToString("\n")
        if (text.isEmpty()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("SamTimer Log", text))
        setStatus(getString(R.string.status_copied), Accent)
    }

    private fun appendLog(line: String) {
        if (logs.size > 4000) return
        logs.add(line)
    }

    private fun setStatus(text: String, color: Color) {
        statusText = text
        statusColor = color
    }

    companion object {
        private const val REQ_PERM = 101
        private const val REQ_NOTIF = 102
        /** Auto-root and manual runs both hold this long after boot_completed. */
        private const val BOOT_SETTLE_MS = 180_000L
    }
}
