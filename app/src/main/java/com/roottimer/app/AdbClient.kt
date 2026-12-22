package com.roottimer.app

import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32

/**
 * Minimal ADB wire protocol client for local uid-2000 shell execution
 * (CNXN, AUTH, OPEN "shell:", WRTE/OKAY/CLSE), ported from Time-My-Galaxy
 * with an added streaming exec overload for live terminal output.
 */
internal class AdbClient private constructor(private val socket: Socket) : Closeable {

    private val input = DataInputStream(socket.getInputStream())
    private val output: OutputStream = socket.getOutputStream()
    private val header = ByteArray(24)
    private var headerLen = 0
    private var pending: Packet? = null
    private var pendingGot = 0
    private var nextLocal = 1

    private class Packet(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private fun authenticate(key: AdbKey) {
        send(
            CNXN, VERSION, MAX_DATA,
            "host::features=shell_v2,cmd,stat_v2\u0000".toByteArray(StandardCharsets.UTF_8)
        )
        repeat(8) {
            val packet = read()
            if (packet.command == CNXN) return
            if (packet.command != AUTH) {
                throw IOException("adb: wanted CNXN or AUTH, got 0x${Integer.toHexString(packet.command)}")
            }
            when (packet.arg0) {
                AUTH_TOKEN -> send(AUTH, AUTH_SIGNATURE, 0, key.sign(packet.data))
                AUTH_RSAPUBLICKEY -> {
                    val blob = key.publicBlob
                    val payload = ByteArray(blob.size + 1)
                    System.arraycopy(blob, 0, payload, 0, blob.size)
                    send(AUTH, AUTH_RSAPUBLICKEY, 0, payload)
                }
                else -> throw IOException("adb: unknown AUTH type ${packet.arg0}")
            }
        }
        throw IOException("adb: authentication did not complete")
    }

    @Synchronized
    fun exec(command: String, timeoutMs: Long): String {
        val out = StringBuilder()
        execRaw(command, timeoutMs) { chunk -> out.append(chunk) }
        return out.toString()
    }

    /**
     * Runs [command] over "shell:" and delivers complete lines to [onLine]
     * as they arrive. Returns true if the remote stream closed normally, or
     * false if [timeoutMs] elapsed (the socket is closed without sending SIGKILL
     * to remote processes that might need to stay parked).
     */
    @Synchronized
    fun execStream(
        command: String,
        timeoutMs: Long,
        onLine: (String) -> Unit,
        shouldReturnEarlyOnTimeout: () -> Boolean = { false },
    ): Boolean {
        val lineBuf = StringBuilder()
        val finished = execRaw(command, timeoutMs, onTimeoutCheck = shouldReturnEarlyOnTimeout) { chunk ->
            for (ch in chunk) {
                if (ch == '\n') {
                    onLine(lineBuf.toString().trimEnd('\r'))
                    lineBuf.setLength(0)
                } else {
                    lineBuf.append(ch)
                }
            }
        }
        if (lineBuf.isNotEmpty()) {
            onLine(lineBuf.toString().trimEnd('\r'))
        }
        return finished
    }

    private fun execRaw(
        command: String,
        timeoutMs: Long,
        onTimeoutCheck: () -> Boolean = { false },
        onChunk: (String) -> Unit,
    ): Boolean {
        val local = nextLocal++
        send(OPEN, local, 0, "shell:$command\u0000".toByteArray(StandardCharsets.UTF_8))
        var remote = -1
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0) {
                return false
            }
            socket.soTimeout = minOf(left, 5000L).toInt()
            val packet = try {
                read()
            } catch (_: SocketTimeoutException) {
                if (onTimeoutCheck()) return false
                continue
            }
            if (packet.arg1 != local) continue
            when (packet.command) {
                OKAY -> if (remote < 0) remote = packet.arg0
                WRTE -> {
                    onChunk(String(packet.data, StandardCharsets.UTF_8))
                    send(OKAY, if (remote < 0) packet.arg0 else remote, local, EMPTY)
                }
                CLSE -> return true
            }
        }
    }

    @Synchronized
    private fun send(command: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val crc = CRC32()
        crc.update(data, 0, data.size)
        val buffer = ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(command).putInt(arg0).putInt(arg1).putInt(data.size)
            .putInt(crc.value.toInt()).putInt(command.inv())
        buffer.put(data)
        output.write(buffer.array())
        output.flush()
    }

    private fun read(): Packet {
        if (pending == null) {
            while (headerLen < header.size) {
                val n = input.read(header, headerLen, header.size - headerLen)
                if (n < 0) throw IOException("adb: connection closed")
                headerLen += n
            }
            headerLen = 0
            val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val command = buffer.int
            val arg0 = buffer.int
            val arg1 = buffer.int
            val length = buffer.int
            buffer.int // payload crc, unchecked
            val magic = buffer.int
            if (command.inv() != magic) throw IOException("adb: bad packet magic")
            if (length < 0 || length > MAX_DATA * 2) {
                throw IOException("adb: bad payload length $length")
            }
            pending = Packet(command, arg0, arg1, ByteArray(length))
            pendingGot = 0
        }
        val packet = pending!!
        while (pendingGot < packet.data.size) {
            val n = input.read(packet.data, pendingGot, packet.data.size - pendingGot)
            if (n < 0) throw IOException("adb: connection closed")
            pendingGot += n
        }
        pending = null
        pendingGot = 0
        return packet
    }

    override fun close() {
        runCatching { socket.close() }
    }

    companion object {
        private const val CNXN = 0x4e584e43
        private const val AUTH = 0x48545541
        private const val OPEN = 0x4e45504f
        private const val OKAY = 0x59414b4f
        private const val WRTE = 0x45545257
        private const val CLSE = 0x45534c43
        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3
        private const val MAX_DATA = 1024 * 1024
        private const val VERSION = 0x01000001
        private val EMPTY = ByteArray(0)

        fun connect(host: String, port: Int, key: AdbKey, timeoutMs: Int): AdbClient {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                socket.soTimeout = timeoutMs
                socket.tcpNoDelay = true
            } catch (e: IOException) {
                runCatching { socket.close() }
                throw e
            }
            val client = AdbClient(socket)
            try {
                client.authenticate(key)
            } catch (e: IOException) {
                client.close()
                throw e
            } catch (e: Exception) {
                client.close()
                throw IOException("adb auth: ${e.message ?: e.javaClass.simpleName}", e)
            }
            return client
        }
    }
}
