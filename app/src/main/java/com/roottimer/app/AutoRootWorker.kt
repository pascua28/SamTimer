package com.roottimer.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.work.Worker
import androidx.work.WorkerParameters
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object AutoRootNotif {
    private const val CHANNEL = "auto_root"
    private var channelReady = false

    fun post(context: Context, id: Int, title: String, text: String, ongoing: Boolean = false) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!channelReady) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL, context.getString(R.string.notif_channel),
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
            channelReady = true
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return // silently dropped on 13+ without the grant; the run still happens
        }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_samtimer)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { nm.notify(id, n) }
    }
}

private fun modulesHasKsu(): Boolean = try {
    File("/proc/modules").useLines { lines -> lines.any { it.startsWith("kernelsu ") } }
} catch (_: Exception) {
    false
}

/** Phase 1: wait until local ADB (no Shizuku) or Shizuku's binder is ready. */
class ShizukuWaitWorker(ctx: Context, params: WorkerParameters) :
    Worker(ctx, params) {

    override fun doWork(): Result {
        if (modulesHasKsu()) return Result.success()
        val deadline = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(8)
        while (System.currentTimeMillis() < deadline) {
            if (AdbBridge.isEnabled(applicationContext) && AdbBridge.probe(applicationContext, 2000)) {
                return Result.success()
            }
            if (Shizuku.pingBinder()) return Result.success()
            Thread.sleep(10_000)
        }
        AutoRootNotif.post(
            applicationContext, 1,
            applicationContext.getString(R.string.notif_skip),
            applicationContext.getString(R.string.notif_skip_text)
        )
        // Not a run failure: leave the toggle on for the next boot.
        return Result.failure()
    }
}

/** Phase 2: run the exploit chain via local ADB (if ready) or Shizuku UserService. */
class AutoRootWorker(ctx: Context, params: WorkerParameters) :
    Worker(ctx, params) {

    private fun disableAutoRoot() {
        applicationContext.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(Prefs.AUTO_ROOT, false).apply()
    }

    private fun fail(title: String, text: String): Result {
        AutoRootNotif.post(applicationContext, 1, title, text)
        disableAutoRoot()
        return Result.failure()
    }

    override fun doWork(): Result {
        val ctx = applicationContext
        if (modulesHasKsu()) {
            AutoRootNotif.post(
                ctx, 1,
                ctx.getString(R.string.notif_already),
                ctx.getString(R.string.notif_already_text)
            )
            return Result.success()
        }

        // Prefer local ADB (Shizuku-free) when enabled and reachable.
        if (AdbBridge.isEnabled(ctx) && AdbBridge.probe(ctx, 2000)) {
            if (AdbBridge.isRootedViaAdb(ctx)) {
                AutoRootNotif.post(
                    ctx, 1,
                    ctx.getString(R.string.notif_already),
                    ctx.getString(R.string.notif_already_text)
                )
                return Result.success()
            }
            AutoRootNotif.post(
                ctx, 1,
                ctx.getString(R.string.notif_auto_started),
                ctx.getString(R.string.notif_running_adb), ongoing = true
            )
            val outcome = try {
                AdbExploitRunner.run(ctx) { line ->
                    if (line.contains("KSU control verified") ||
                        line.contains("PARKED_AFTER_SUCCESS") ||
                        line.contains("[ksu]")
                    ) {
                        AutoRootNotif.post(
                            ctx, 1,
                            ctx.getString(R.string.notif_auto_started),
                            line, ongoing = true
                        )
                    }
                }
            } catch (t: Throwable) {
                return fail(
                    ctx.getString(R.string.notif_fail),
                    t.message ?: "local adb error"
                )
            }
            return handleOutcome(
                outcome.first,
                outcome.second,
                shizukuExec = null
            )
        }

        // Fallback: Shizuku UserService (unchanged core flow).
        if (Shizuku.getVersion() < 11 ||
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED
        ) {
            return fail(
                ctx.getString(R.string.notif_fail),
                ctx.getString(R.string.notif_no_perm)
            )
        }

        val latch = CountDownLatch(1)
        var outcome: Pair<Int, Boolean>? = null
        var boundService: IRootService? = null

        val args = Shizuku.UserServiceArgs(
            ComponentName(ctx.packageName, RootService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("roottimer")
            .debuggable(false)
            .version(3)

        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder?.pingBinder() != true) return
                val service = IRootService.Stub.asInterface(binder)
                boundService = service
                val cb = object : IRootCallback.Stub() {
                    override fun onLog(line: String) {
                        if (line.contains("KSU control verified") ||
                            line.contains("PARKED_AFTER_SUCCESS") ||
                            line.contains("[ksu]")
                        ) {
                            AutoRootNotif.post(
                                ctx, 1,
                                ctx.getString(R.string.notif_auto_started),
                                line, ongoing = true
                            )
                        }
                    }

                    override fun onComplete(exitCode: Int, ksuLoaded: Boolean) {
                        outcome = exitCode to ksuLoaded
                        latch.countDown()
                    }
                }
                runCatching { service.runExploit(cb) }
                    .onFailure {
                        outcome = -1 to false
                        latch.countDown()
                    }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                boundService = null
            }
        }

        AutoRootNotif.post(
            ctx, 1,
            ctx.getString(R.string.notif_auto_started),
            ctx.getString(R.string.notif_binding), ongoing = true
        )
        runCatching { Shizuku.bindUserService(args, conn) }
            .onFailure {
                return fail(
                    ctx.getString(R.string.notif_fail),
                    ctx.getString(R.string.notif_bind_fail_fmt, it.message ?: "?")
                )
            }

        if (!latch.await(9, TimeUnit.MINUTES)) {
            runCatching { Shizuku.unbindUserService(args, conn, true) }
            return fail(
                ctx.getString(R.string.notif_fail),
                ctx.getString(R.string.notif_timeout)
            )
        }

        val (code, loaded) = outcome ?: (-1 to false)
        val result = handleOutcome(code, loaded, shizukuExec = boundService?.let { svc ->
            { cmd, timeout -> runCatching { svc.execShell(cmd, timeout) }.getOrDefault("error: shizuku unavailable") }
        })
        runCatching { Shizuku.unbindUserService(args, conn, true) }
        return result
    }

    private fun handleOutcome(
        code: Int,
        loaded: Boolean,
        shizukuExec: ((String, Long) -> String)?,
    ): Result {
        val ctx = applicationContext
        if (!loaded) {
            return fail(
                ctx.getString(R.string.notif_fail_exit_fmt, code),
                ctx.getString(R.string.notif_disabled_hint)
            )
        }

        // Provision local ADB right after root if enabled and not yet set up.
        if (AdbBridge.isEnabled(ctx) && (!AdbBridge.isSetupDone(ctx) || !AdbBridge.probe(ctx, 2000))) {
            val exec: (String) -> String = { cmd ->
                shizukuExec?.invoke(cmd, 15_000L)
                    ?: runCatching { AdbBridge.exec(ctx, cmd, 15_000L) }.getOrDefault("")
            }
            AdbBridge.provision(ctx, exec) {}
        }

        val softReboot = ctx.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
            .getBoolean(Prefs.AUTO_SOFT_REBOOT, false)
        if (softReboot) {
            AutoRootNotif.post(
                ctx, 1,
                ctx.getString(R.string.notif_success),
                ctx.getString(R.string.notif_soft_rebooting),
                ongoing = true
            )
            runCatching { Thread.sleep(1500) }
            val exec: (String, Long) -> String = { cmd, timeout ->
                if (AdbBridge.isEnabled(ctx) && AdbBridge.probe(ctx, 1500)) {
                    runCatching { AdbBridge.exec(ctx, cmd, timeout) }
                        .getOrElse { shizukuExec?.invoke(cmd, timeout) ?: "error: ${it.message}" }
                } else {
                    shizukuExec?.invoke(cmd, timeout) ?: "error: no shell transport"
                }
            }
            SoftRebootHelper.run(exec) {}
        }

        AutoRootNotif.post(
            ctx, 1,
            ctx.getString(R.string.notif_success),
            ctx.getString(R.string.notif_success_text)
        )
        return Result.success()
    }
}
