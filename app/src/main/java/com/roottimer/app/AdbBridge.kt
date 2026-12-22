package com.roottimer.app

import android.content.Context
import android.util.Base64
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Local ADB shell transport on 127.0.0.1:2071, ported from Time-My-Galaxy.
 * Once provisioned via root (during the first run with Shizuku), adbd trusts
 * this app's key and persist.adb.tcp.port keeps the listener alive across
 * reboots — allowing SamTimer to run completely without Shizuku.
 */
object AdbBridge {
    const val PORT = 2071
    private const val HOST = "127.0.0.1"
    private const val PREFS = "adb_transport"
    private const val PREF_ENABLED = "enabled"
    private const val PREF_SETUP_DONE = "setup_done"
    private const val PING_TTL_MS = 5_000L
    private const val FAIL_BACKOFF_MS = 60_000L
    private const val SETUP_SCRIPT_PATH = "/data/local/tmp/samtimer_adb_setup.sh"
    private const val SETUP_LOG_PATH = "/data/local/tmp/samtimer_adb_setup.log"

    @Volatile private var cachedKey: AdbKey? = null
    @Volatile private var pingedAt = 0L
    @Volatile private var pingOk = false
    @Volatile private var failedAt = 0L

    @Synchronized
    internal fun key(context: Context): AdbKey {
        return cachedKey ?: AdbKey.load(context.applicationContext).also { cachedKey = it }
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(PREF_ENABLED, true)

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_ENABLED, value).apply()
        invalidate()
    }

    fun isSetupDone(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(PREF_SETUP_DONE, false)

    fun setSetupDone(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(PREF_SETUP_DONE, value).apply()
    }

    fun isBackedOff(): Boolean = System.currentTimeMillis() - failedAt < FAIL_BACKOFF_MS

    fun noteFailure() {
        failedAt = System.currentTimeMillis()
        invalidate()
    }

    fun clearBackoff() {
        failedAt = 0L
    }

    fun invalidate() {
        pingedAt = 0L
        pingOk = false
    }

    fun listening(): Boolean {
        val now = System.currentTimeMillis()
        if (now - pingedAt < PING_TTL_MS) return pingOk
        val ok = try {
            Socket().use { s ->
                s.connect(InetSocketAddress(HOST, PORT), 400)
                true
            }
        } catch (_: IOException) {
            false
        }
        pingOk = ok
        pingedAt = now
        return ok
    }

    /** Full TCP + CNXN/AUTH handshake to verify this app's key is trusted. */
    fun probe(context: Context, timeoutMs: Int = 2000): Boolean {
        if (!isEnabled(context)) return false
        return try {
            AdbClient.connect(HOST, PORT, key(context), timeoutMs).use {
                pingOk = true
                pingedAt = System.currentTimeMillis()
                failedAt = 0L
                true
            }
        } catch (_: Throwable) {
            pingOk = false
            pingedAt = System.currentTimeMillis()
            false
        }
    }

    fun exec(context: Context, command: String, timeoutMs: Long = 15_000L): String {
        if (!isEnabled(context)) throw IOException("local adb mode is disabled")
        if (!listening()) throw IOException("local adb port $PORT is not listening")
        return try {
            AdbClient.connect(HOST, PORT, key(context), 2000).use { client ->
                client.exec(command, timeoutMs)
            }
        } catch (e: IOException) {
            noteFailure()
            throw e
        }
    }

    fun execStream(
        context: Context,
        command: String,
        timeoutMs: Long,
        onLine: (String) -> Unit,
        shouldStopWaiting: () -> Boolean = { false },
    ): Boolean {
        if (!isEnabled(context)) throw IOException("local adb mode is disabled")
        return try {
            AdbClient.connect(HOST, PORT, key(context), 2500).use { client ->
                client.execStream(command, timeoutMs, onLine, shouldStopWaiting)
            }
        } catch (e: IOException) {
            noteFailure()
            throw e
        }
    }

    fun isRootedViaAdb(context: Context): Boolean = try {
        val out = exec(context, "cat /proc/modules 2>/dev/null", 5_000L)
        out.lineSequence().any { it.startsWith("kernelsu ") }
    } catch (_: Throwable) {
        false
    }

    fun canUseNow(context: Context): Boolean =
        isEnabled(context) && !isBackedOff() && listening()

    /**
     * Detached script that enables persist.adb.tcp.port, restarts adbd if needed,
     * waits for port 2071 to listen, then writes this app's public key to
     * /data/misc/adb/adb_keys. Must run detached via setsid because restarting
     * adbd stops Shizuku.
     */
    internal fun setupScript(key: AdbKey): String {
        val line = key.publicLine()
        val body = buildString {
            append("#!/system/bin/sh\n")
            append("setprop persist.adb.tcp.port ").append(PORT).append('\n')
            append("setprop service.adb.tcp.port ").append(PORT).append('\n')
            append("if ! ss -ltn 2>/dev/null | grep -q ':").append(PORT).append("'; then\n")
            append("  stop adbd\n")
            append("  sleep 2\n")
            append("  start adbd\n")
            append("  sleep 2\n")
            append("  pidof adbd >/dev/null 2>&1 || start adbd\n")
            append("  n=0\n")
            append("  while ! ss -ltn 2>/dev/null | grep -q ':").append(PORT).append("'; do\n")
            append("    sleep 1\n")
            append("    n=$((n+1))\n")
            append("    [ \$n -ge 12 ] && break\n")
            append("  done\n")
            append("fi\n")
            append("K=/data/misc/adb/adb_keys\n")
            append("mkdir -p /data/misc/adb\n")
            append("touch \"\$K\"\n")
            append("grep -qxF \"").append(line).append("\" \"\$K\" 2>/dev/null || echo \"").append(line).append("\" >> \"\$K\"\n")
            append("chown system:shell \"\$K\" 2>/dev/null\n")
            append("chmod 0640 \"\$K\" 2>/dev/null\n")
            append("restorecon \"\$K\" 2>/dev/null\n")
            append("echo \"port=\$(getprop service.adb.tcp.port) persist=\$(getprop persist.adb.tcp.port) keys=\$(wc -l < \"\$K\") samtimer=\$(grep -c ").append(AdbKey.COMMENT).append(" \"\$K\")\" > ").append(SETUP_LOG_PATH).append('\n')
        }
        val b64 = Base64.encodeToString(body.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        return "echo $b64 | base64 -d > $SETUP_SCRIPT_PATH" +
            "; chmod 755 $SETUP_SCRIPT_PATH" +
            "; setsid /system/bin/sh $SETUP_SCRIPT_PATH </dev/null >/dev/null 2>&1 &"
    }

    fun setupLogCommand(): String = "cat $SETUP_LOG_PATH 2>/dev/null"

    fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"

    /**
     * Provisions local ADB using an already-obtained root context (`su -c`).
     * [execViaShizuku] executes the detached launcher command through Shizuku
     * (or null if we want to run it through local ADB itself).
     */
    fun provision(
        context: Context,
        execShell: (String) -> String,
        onLog: (String) -> Unit,
    ): Boolean {
        if (!isEnabled(context)) return false
        if (isSetupDone(context) && probe(context, 2000)) {
            onLog("[i] local adb: already active on 127.0.0.1:$PORT")
            return true
        }
        return try {
            val k = key(context)
            onLog("[*] configuring local adb on 127.0.0.1:$PORT (no Shizuku needed after setup)...")
            runCatching { execShell("su -c ${shellQuote(setupScript(k))}") }
            invalidate()
            var up = false
            for (i in 0 until 25) {
                try {
                    Thread.sleep(800)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
                if (probe(context, 2000)) {
                    up = true
                    break
                }
            }
            if (up) {
                setSetupDone(context, true)
                val info = runCatching { exec(context, setupLogCommand(), 5_000L).trim() }.getOrDefault("")
                onLog(
                    "[+] local adb ready on 127.0.0.1:$PORT — persists across reboots" +
                        if (info.isEmpty()) "" else " (${info.replace('\n', ' ')})"
                )
                true
            } else {
                onLog("[!] local adb did not answer yet — Shizuku stays available")
                false
            }
        } catch (t: Throwable) {
            onLog("[!] local adb setup failed: ${t.message}")
            false
        }
    }
}
