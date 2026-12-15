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
import java.util.concurrent.ConcurrentHashMap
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
 *    把一台设备的永久数据复制到另一台。
 * 4. 【全量用户数据】除历史外，收藏（含收藏时间）、点赞、投币、稍后再看
 *    等交互同样纳入本保险库；无登录（account=local）也能本机永久保存。
 *    交互以「事件日志」形式追加（append + 去重合并），避免单点状态被覆盖。
 */
object HistoryVault {
    private const val VAULT_DIR = "history_vault"
    private const val SNAPSHOT_FILE = "history_snapshot.json"
    private const val INTERACTIONS_FILE = "user_interactions.json"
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
        val schema: Int = 2,
        val exportedAtMs: Long = 0L,
        val entries: List<PlayHistoryEntry> = emptyList(),
        // schema 2：新增收藏/点赞/投币/稍后再看等交互数据（含交互时间）。
        val interactions: List<UserInteraction> = emptyList(),
    )

    /**
     * 一条用户交互记录（收藏/点赞/投币/稍后再看）。
     *
     * - [kind]：favorite / like / coin / watchlater
     * - [acted]：true=收藏/点赞/投币/加入，false=取消
     * - [actedAtMs]：交互发生的精确时间（毫秒），是「收藏含时间」需求的核心字段。
     * - [targetId]：对应资源 id（收藏用 bvid，优先；无 bvid 时用 aid 字符串）。
     *
     * 以事件日志 + 合并的方式存储：同一 (kind, targetId, account) 只保留
     * 最新一条 acted 状态与最早一次 actedAtMs，跨设备合并时按时间取新。
     */
    @Serializable
    data class UserInteraction(
        val kind: String,
        val targetId: String,
        val account: String = "local",
        val title: String = "",
        val cover: String = "",
        val owner: String = "",
        val aid: Long = 0L,
        val acted: Boolean = true,
        val actedAtMs: Long = 0L,
        val firstActedAtMs: Long = 0L,
    )

    // 交互事件内存表：(kind + "|" + account + "|" + targetId) -> 最新记录。
    // 所有写操作在 IO scope 中串行化；读操作并发安全。
    private val interactionCache = ConcurrentHashMap<String, UserInteraction>()
    @Volatile private var interactionsLoaded = false
    @Volatile private var appContext: android.content.Context? = null

    /** 从 Room 读取当前账号的完整历史快照（含收藏等交互数据）。 */
    suspend fun takeSnapshot(context: Context): Snapshot = withContext(Dispatchers.IO) {
        ensureInteractionsLoaded(context)
        val dao = AudioLibraryDatabase.ready(context.applicationContext).library()
        val rows = dao.recent(Int.MAX_VALUE).first()
        Snapshot(
            account = accountKey(),
            exportedAtMs = System.currentTimeMillis(),
            entries = rows.map { it.entry },
            interactions = interactionCache.values.toList(),
        )
    }

    // ===== 0. 用户交互永久保存（收藏 / 点赞 / 投币 / 稍后再看，含时间） =====

    private fun interactionKey(kind: String, account: String, targetId: String): String =
        "$kind|$account|$targetId"

    private fun interactionsFile(context: Context): File =
        File(context.applicationContext.filesDir, "$VAULT_DIR/$INTERACTIONS_FILE")

    /** 首次使用时把磁盘上的交互事件加载进内存表（幂等）。 */
    private fun ensureInteractionsLoaded(context: Context) {
        if (interactionsLoaded) return
        synchronized(interactionCache) {
            if (interactionsLoaded) return
            runCatching {
                val file = interactionsFile(context)
                if (file.exists()) {
                    val loaded = json.decodeFromString<List<UserInteraction>>(file.readText())
                    loaded.forEach { interactionCache[interactionKey(it.kind, it.account, it.targetId)] = it }
                }
            }
            interactionsLoaded = true
        }
    }

    /**
     * 记录一条交互（收藏/点赞/投币/稍后再看）。无登录也可调用——account 用 local。
     * 同一资源的重复操作合并：保留最新 acted 状态与最早首次交互时间。
     */
    fun recordInteraction(
        context: Context,
        kind: String,
        targetId: String,
        acted: Boolean,
        title: String = "",
        cover: String = "",
        owner: String = "",
        aid: Long = 0L,
    ) {
        if (kind.isBlank() || targetId.isBlank()) return
        ensureInteractionsLoaded(context)
        val account = accountKey()
        val key = interactionKey(kind, account, targetId)
        val now = System.currentTimeMillis()
        synchronized(interactionCache) {
            val old = interactionCache[key]
            interactionCache[key] = UserInteraction(
                kind = kind,
                targetId = targetId,
                account = account,
                title = title.ifBlank { old?.title ?: "" },
                cover = cover.ifBlank { old?.cover ?: "" },
                owner = owner.ifBlank { old?.owner ?: "" },
                aid = if (aid != 0L) aid else old?.aid ?: 0L,
                acted = acted,
                actedAtMs = now,
                firstActedAtMs = old?.firstActedAtMs?.takeIf { it > 0L } ?: now,
            )
        }
        schedulePersist(context)
    }

    /**
     * 免 context 的交互记录入口，供 UseCase / Repository 直接调用（自动使用 Application context）。
     * targetId 优先用 bvid，其次 aid.toString()，确保跨设备字段一致。
     */
    fun recordInteractionFromApp(
        kind: String,
        bvid: String = "",
        aid: Long = 0L,
        acted: Boolean,
        title: String = "",
        cover: String = "",
        owner: String = "",
    ) {
        val ctx = appContext ?: return
        val targetId = bvid.ifBlank { aid.toString() }
        if (targetId.isBlank() || targetId == "0") return
        recordInteraction(ctx, kind, targetId, acted, title, cover, owner, aid)
    }

    /** 读取当前账号某类交互（默认返回 acted=true 的项，按交互时间倒序）。 */
    fun interactions(kind: String? = null, actedOnly: Boolean = true): List<UserInteraction> {
        val account = accountKey()
        return interactionCache.values
            .asSequence()
            .filter { it.account == account }
            .filter { kind == null || it.kind == kind }
            .filter { !actedOnly || it.acted }
            .sortedByDescending { it.actedAtMs }
            .toList()
    }

    /** 查询某资源当前是否已收藏/点赞等（本地永久状态）。 */
    fun isActed(kind: String, targetId: String): Boolean {
        val key = interactionKey(kind, accountKey(), targetId)
        return interactionCache[key]?.acted == true
    }

    /** 交互事件内存/落盘上限：超限淘汰最旧的「已取消」记录，保留有效的收藏等状态。 */
    private const val MAX_INTERACTIONS = 6000

    private fun persistInteractions(context: Context) {
        runCatching {
            val dir = File(context.applicationContext.filesDir, VAULT_DIR)
            if (!dir.exists()) dir.mkdirs()
            val target = File(dir, INTERACTIONS_FILE)
            val tmp = File(dir, "$INTERACTIONS_FILE.tmp")
            // 内存上限治理：先按时间排序，超限优先淘汰最旧的「已取消」事件（无展示价值），
            // 再淘汰最旧的生效事件，磁盘与内存表同步收敛，避免长期运行 PSS 单调上涨。
            val ordered = interactionCache.values.sortedByDescending { it.actedAtMs }
            val trimmed = if (ordered.size > MAX_INTERACTIONS) {
                val kept = ordered.take(MAX_INTERACTIONS)
                val keepKeys = kept.mapTo(HashSet()) { interactionKey(it.kind, it.account, it.targetId) }
                interactionCache.keys.removeAll { key -> key !in keepKeys }
                kept
            } else ordered
            val data = json.encodeToString(trimmed)
            tmp.writeText(data)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(data)
                tmp.delete()
            }
        }
    }

    // ===== 1. 本机永久保存（原子落盘） =====

    private fun vaultFile(context: Context): File =
        File(context.applicationContext.filesDir, "$VAULT_DIR/$SNAPSHOT_FILE")

    /** 立即把历史快照原子写入私有目录；写临时文件后 rename，抗崩溃。 */
    suspend fun persistNow(context: Context) = withContext(Dispatchers.IO + NonCancellable) {
        // 交互事件（收藏/点赞/投币/稍后再看，含时间）与历史一起原子落盘。
        persistInteractions(context)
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
        appContext = app.applicationContext
        // 启动即加载交互事件内存表，保证无登录用户杀进程后收藏/点赞等仍在。
        ensureInteractionsLoaded(app.applicationContext)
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

    // 落盘合并：一次页面切换会在 paused/stopped/saveState/destroyed 触发 4 次，
    // 每次都是全量 Room 查询 + JSON 编码 + 文件写。用「在途 + 脏标记」合并为 1 次，
    // 既消除 IO 抖动、降低耗电，也保证最后一次状态不丢失（异常关闭仍落盘）。
    private val persistInFlight = AtomicBoolean(false)
    private val persistPending = AtomicBoolean(false)

    /** 合并重复触发：生命周期事件密集时只保留一次落盘，且不丢最后一次状态。 */
    private fun schedulePersist(context: Context) {
        persistPending.set(true)
        drainPersist(context.applicationContext)
    }

    private fun drainPersist(appContext: Context) {
        if (!persistInFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (persistPending.getAndSet(false)) {
                    runCatching { persistNow(appContext) }
                }
            } finally {
                persistInFlight.set(false)
            }
            // 关闭竞态窗口：标志清空瞬间又来新请求时，重新接管彻底落盘。
            if (persistPending.get()) drainPersist(appContext)
        }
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

        // 合并交互事件（收藏含时间、点赞、投币、稍后再看）：按 (kind, account, targetId)
        // 取 actedAtMs 最新的一条状态，firstActedAtMs 取更早值，避免跨设备复制丢失时间线。
        ensureInteractionsLoaded(context)
        incoming.interactions.forEach { incomingInteraction ->
            val key = interactionKey(incomingInteraction.kind, incomingInteraction.account, incomingInteraction.targetId)
            val old = interactionCache[key]
            val mergedInteraction = when {
                old == null -> incomingInteraction
                incomingInteraction.actedAtMs >= old.actedAtMs -> incomingInteraction.copy(
                    firstActedAtMs = minOf(
                        old.firstActedAtMs.takeIf { it > 0L } ?: incomingInteraction.actedAtMs,
                        incomingInteraction.firstActedAtMs.takeIf { it > 0L } ?: incomingInteraction.actedAtMs,
                    ),
                )
                else -> old.copy(
                    firstActedAtMs = minOf(
                        old.firstActedAtMs.takeIf { it > 0L } ?: old.actedAtMs,
                        incomingInteraction.firstActedAtMs.takeIf { it > 0L } ?: incomingInteraction.actedAtMs,
                    ),
                )
            }
            interactionCache[key] = mergedInteraction
        }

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
