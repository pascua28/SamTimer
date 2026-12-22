package com.roottimer.app

/**
 * Triggers a KernelSU userspace soft reboot (`ksud soft-reboot`), ported from
 * Time-My-Galaxy. Keeps the kernel and loaded KernelSU module alive while
 * restarting Android's userspace framework.
 */
object SoftRebootHelper {
    private const val STAGED_KSUD = "/data/local/tmp/samtimer/ksud"
    private const val ADB_KSUD = "/data/adb/ksud"

    /**
     * Runs `ksud soft-reboot` via the provided [execShell] transport (either
     * local ADB or Shizuku UserService). Returns true if the command was
     * dispatched without error.
     */
    fun run(
        execShell: (command: String, timeoutMs: Long) -> String,
        onLog: (String) -> Unit,
    ): Boolean {
        return try {
            val id = execShell("su -c ${AdbBridge.shellQuote("id")}", 20_000L).trim()
            onLog("[*] su -c id: $id")
            if (!id.contains("uid=0")) {
                onLog("[-] soft reboot needs root; su did not return uid=0")
                return false
            }
            val binary = when {
                execShell(
                    "test -x ${AdbBridge.shellQuote(STAGED_KSUD)} && echo yes || echo no",
                    15_000L
                ).contains("yes") -> STAGED_KSUD
                execShell(
                    "su -c ${AdbBridge.shellQuote("test -x $ADB_KSUD && echo yes || echo no")}",
                    15_000L
                ).contains("yes") -> ADB_KSUD
                else -> null
            }
            if (binary == null) {
                onLog("[-] soft reboot: no ksud binary found")
                return false
            }
            onLog("[*] soft reboot: $binary soft-reboot")
            onLog("[i] restarting userspace; kernel & root stay loaded")
            val out = execShell(
                "su -c ${AdbBridge.shellQuote("$binary soft-reboot")}",
                30_000L
            ).trim()
            if (out.contains("failed", ignoreCase = true) ||
                out.contains("denied", ignoreCase = true) ||
                out.startsWith("error:")
            ) {
                onLog("[!] soft reboot output: $out")
                false
            } else {
                if (out.isNotEmpty()) onLog(out)
                true
            }
        } catch (t: Throwable) {
            onLog("[-] soft reboot failed: ${t.message}")
            false
        }
    }
}
