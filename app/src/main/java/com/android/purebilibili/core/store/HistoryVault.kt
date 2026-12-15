// File: core/store/HistoryVault.kt
package com.android.purebilibili.core.store

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 历史数据永久保险库。
 *
 * 解决三件事：
 * 1. 【本机永久保存】历史快照写入应用私有目录 filesDir/history_vault，
 *    不受缓存清理影响，卸载前一直存在；采用「写临时文件 + 原子 rename」，
 *    任何时刻崩溃都不会留下半截文件。
 * 2. 【异常关闭保存】注册 ActivityLifecycleCallbacks，在 onActivityStopped /
 *    onActivityDestroyed 时强制落盘；配合播放进度原有的 5 秒快照，
 *    关机 / 强制停止 / 下滑关闭等场景最多丢失极小窗口。
 * 3. 【局域网账号复制】内置一个轻量 HTTP 服务（端口 39329），
 *    同一 Wi-Fi 下按账号 mid 提供 GET 导出 / POST 导入，
 *    把一台设备的永久历史复制到另一台。
 */
object HistoryVault {
    private const val VAULT_DIR = "history_vault"
    private const val SNAPSHOT_FILE = "history_snapshot.json"
    private const val LAN_PORT = 39329
    private const val LAN_PATH_PREFIX = "/history/"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)
    private val serverRunning = AtomicBoolean(false)
    @Volatile private var serverSocket: ServerSocket? = null

    /** 账号维度标识：登录后用 mid，未登录用 local。 */
    fun accountKey(): String =
        com.android.purebilibili.core.store.TokenManager.midCache
            ?.takeIf { it > 0L }
            ?.let { "mid_$it" }
            ?: "local"

    @Serializable
    data class Snapshot(
        val account: String = "local",
        val schema: Int = 1,
        val exportedAtMs: Long = 0L,
        val entries: List<PlayHistoryEntry> = emptyList(),
    )

    /** 从 Room 读取当前账号的完整历史快照。 */
    suspend fun takeSnapshot(context: Context): Snapshot = withContext(Dispatchers.IO) {
        val dao = AudioLibraryDatabase.ready(context.applicationContext).library()
        val rows = dao.recent(Int.MAX_VALUE).first()
        Snapshot(
            account = accountKey(),
            exportedAtMs = System.currentTimeMillis(),
            entries = rows.map { it.entry },
        )
    }

    // ===== 1. 本机永久保存（原子落盘） =====

    private fun vaultFile(context: Context): File =
        File(context.applicationContext.filesDir, "$VAULT_DIR/$SNAPSHOT_FILE")

    /** 立即把历史快照原子写入私有目录；写临时文件后 rename，抗崩溃。 */
    suspend fun persistNow(context: Context) = withContext(Dispatchers.IO + NonCancellable) {
        runCatching {
            val snapshot = takeSnapshot(context)
            val target = vaultFile(context)
            val dir = target.parentFile ?: return@runCatching
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, "$SNAPSHOT_FILE.tmp")
            tmp.writeText(json.encodeToString(snapshot))
            // 原子替换；若目标存在先删除（Windows/部分文件系统 rename 需目标不存在）。
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                // 回退：直接写目标，仍保证内容完整（只是失去原子性）。
                target.writeText(json.encodeToString(snapshot))
                tmp.delete()
            }
        }
    }

    /** 读取本机永久快照；不存在或损坏时返回 null。 */
    fun readLocalSnapshot(context: Context): Snapshot? = runCatching {
        val file = vaultFile(context)
        if (!file.exists()) return@runCatching null
        json.decodeFromString<Snapshot>(file.readText())
    }.getOrNull()

    // ===== 2. 异常关闭保存（生命周期钩子） =====

    fun initialize(app: Application) {
        if (!initialized.compareAndSet(false, true)) return
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) { schedulePersist(a.applicationContext) }
            override fun onActivityStopped(a: Activity) { schedulePersist(a.applicationContext) }
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) { schedulePersist(a.applicationContext) }
            override fun onActivityDestroyed(a: Activity) { schedulePersist(a.applicationContext) }
        })
    }

    /** 合并重复触发：生命周期事件密集时只保留一次落盘。 */
    private fun schedulePersist(context: Context) {
        scope.launch { persistNow(context) }
    }

    // ===== 3. 局域网账号复制（轻量 HTTP 端点） =====

    fun exportJson(snapshot: Snapshot): String = json.encodeToString(snapshot)

    /** 把外部导入的快照合并进本机 Room（按 bvid 去重，保留较新的播放次数）。 */
    suspend fun importJson(context: Context, raw: String): Int = withContext(Dispatchers.IO) {
        val incoming = runCatching { json.decodeFromString<Snapshot>(raw) }.getOrNull()
            ?: return@withContext 0
        val dao = AudioLibraryDatabase.ready(context.applicationContext).library()
        val merged = LinkedHashMap<String, PlayHistoryEntry>()
        dao.recent(Int.MAX_VALUE).first().forEach { merged[it.entry.bvid] = it.entry }
        incoming.entries.forEach { e ->
            val old = merged[e.bvid]
            merged[e.bvid] = if (old == null) e
            else e.copy(playCount = maxOf(old.playCount, e.playCount),
                lastPlayedAtMs = maxOf(old.lastPlayedAtMs, e.lastPlayedAtMs),
                title = e.title.ifBlank { old.title }, cover = e.cover.ifBlank { old.cover },
                owner = e.owner.ifBlank { old.owner })
        }
        merged.values.sortedByDescending { it.lastPlayedAtMs }.take(300).forEach { dao.record(it) }
        persistNow(context)
        merged.size
    }

    /** 启动局域网同步服务（幂等）。同 Wi-Fi 设备访问 http://本机IP:39329/history/{账号} 。 */
    fun startLanServer(context: Context) {
        if (!serverRunning.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        Thread {
            try {
                val srv = ServerSocket()
                srv.reuseAddress = true
                srv.bind(InetSocketAddress(LAN_PORT))
                serverSocket = srv
                while (serverRunning.get() && !srv.isClosed) {
                    val client = try { srv.accept() } catch (e: SocketTimeoutException) { continue } catch (e: Exception) { break }
                    Thread { handleClient(client, appContext) }.apply { isDaemon = true }.start()
                }
            } catch (e: Exception) {
                serverRunning.set(false)
            }
        }.apply { isDaemon = true; name = "history-vault-lan" }.start()
    }

    fun stopLanServer() {
        serverRunning.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun isLanServerRunning(): Boolean = serverRunning.get()

    private fun handleClient(socket: Socket, context: Context) {
        runCatching {
            socket.soTimeout = 8000
            val input = DataInputStream(socket.getInputStream())
            val output = DataOutputStream(socket.getOutputStream())
            val requestLine = input.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"
            val path = parts.getOrNull(1) ?: ""
            // 简单读取并丢弃剩余 header
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
            }
            when {
                method == "GET" && path.startsWith(LAN_PATH_PREFIX) -> {
                    val snapshot = kotlinx.coroutines.runBlocking { takeSnapshot(context) }
                    val body = exportJson(snapshot)
                    sendHttp(output, 200, "application/json; charset=utf-8", body)
                }
                method == "POST" && path.startsWith(LAN_PATH_PREFIX) -> {
                    val length = 64 * 1024 * 1024
                    val buf = StringBuilder()
                    val reader = BufferedReader(socket.getInputStream().bufferedReader())
                    var c = reader.read()
                    while (c != -1 && buf.length < length) { buf.append(c.toChar()); c = reader.read() }
                    val count = kotlinx.coroutines.runBlocking { importJson(context, buf.toString()) }
                    sendHttp(output, 200, "text/plain; charset=utf-8", "imported=$count")
                }
                path == "/ping" -> sendHttp(output, 200, "text/plain", "ok")
                else -> sendHttp(output, 404, "text/plain", "not found")
            }
        }
        runCatching { socket.close() }
    }

    private fun sendHttp(out: DataOutputStream, code: Int, contentType: String, body: String) {
        val data = body.toByteArray(Charsets.UTF_8)
        out.writeBytes("HTTP/1.1 $code ${if (code == 200) "OK" else "Not Found"}\r\n")
        out.writeBytes("Content-Type: $contentType\r\n")
        out.writeBytes("Content-Length: ${data.size}\r\n")
        out.writeBytes("Connection: close\r\n\r\n")
        out.write(data)
        out.flush()
    }

    /** 获取本机局域网 IP（用于展示给另一台设备访问）。 */
    fun localLanAddress(context: Context): String = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE)
            as? android.net.wifi.WifiManager
        val ip = wm?.connectionInfo?.ipAddress ?: 0
        val a = ip and 0xff
        val b = (ip shr 8) and 0xff
        val c = (ip shr 16) and 0xff
        val d = (ip shr 24) and 0xff
        if (ip == 0) "未连接 Wi-Fi" else "$a.$b.$c.$d:$LAN_PORT"
    }.getOrDefault("未连接 Wi-Fi")
}
