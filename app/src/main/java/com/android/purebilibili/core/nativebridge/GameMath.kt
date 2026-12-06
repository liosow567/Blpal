package com.android.purebilibili.core.nativebridge

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

/**
 * 放置游戏数值引擎：C++/JNI 实现计算热点，Kotlin 提供安全兜底。
 *
 * native 库加载失败（例如某些极老设备缺少对应 ABI）时，自动退回 Kotlin 实现，
 * 保证游戏永远可玩。所有方法都是纯函数，线程安全。
 */
object GameMath {

    private val nativeLoaded: Boolean = try {
        System.loadLibrary("blpal-native")
        true
    } catch (t: Throwable) {
        false
    }

    fun isNativeAvailable(): Boolean = nativeLoaded

    fun version(): String = if (nativeLoaded) {
        try { nativeVersion() } catch (t: Throwable) { "kotlin-fallback" }
    } else {
        "kotlin-fallback"
    }

    /**
     * 离线收益：产能按秒复利增长，返回总产出。
     */
    fun computeOffline(
        elapsedSec: Long,
        levels: IntArray,
        rates: DoubleArray,
        growths: DoubleArray,
        globalMult: Double,
    ): Double {
        if (nativeLoaded) {
            try {
                return nativeComputeOffline(elapsedSec, levels, rates, growths, globalMult)
            } catch (t: Throwable) {
                // 落到 Kotlin 兜底
            }
        }
        return computeOfflineFallback(elapsedSec, levels, rates, growths, globalMult)
    }

    private fun computeOfflineFallback(
        elapsedSec: Long,
        levels: IntArray,
        rates: DoubleArray,
        growths: DoubleArray,
        globalMult: Double,
    ): Double {
        if (elapsedSec <= 0) return 0.0
        var basePerSec = 0.0
        for (i in levels.indices) {
            val l = levels[i]
            if (l <= 0) continue  // 未解锁的建筑不产出
            val g = growths[i].coerceAtLeast(1.0)
            basePerSec += rates[i] * g.pow(l)
        }
        basePerSec *= if (globalMult > 0) globalMult else 1.0
        val q = 1.0006
        val exponent = elapsedSec * kotlin.math.ln(q)
        return if (exponent > 40.0) {
            basePerSec * 2.5e6
        } else {
            val qt = Math.exp(exponent)
            basePerSec * (qt - 1.0) / (q - 1.0)
        }
    }

    fun upgradeCost(baseCost: Double, growth: Double, level: Int): Double {
        if (nativeLoaded) {
            try { return nativeUpgradeCost(baseCost, growth, level) } catch (t: Throwable) {}
        }
        return ceil(baseCost * growth.coerceAtLeast(1.0).pow(level.coerceAtLeast(0)))
    }

    fun prestigeGain(totalResources: Double): Double {
        if (nativeLoaded) {
            try { return nativePrestigeGain(totalResources) } catch (t: Throwable) {}
        }
        if (totalResources <= 0) return 0.0
        return floor(1.2 * totalResources.pow(0.55))
    }

    fun archiveChecksum(data: String): Long {
        if (nativeLoaded) {
            try { return nativeArchiveChecksum(data) } catch (t: Throwable) {}
        }
        var hash = 14695981039346656037UL
        for (b in data.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (b.toULong() and 0xFFu)
            hash *= 1099511628211UL
        }
        return hash.toLong()
    }

    // ---------- JNI 声明 ----------
    private external fun nativeVersion(): String
    private external fun nativeComputeOffline(
        elapsedSec: Long,
        levels: IntArray,
        rates: DoubleArray,
        growths: DoubleArray,
        globalMult: Double,
    ): Double
    private external fun nativeUpgradeCost(baseCost: Double, growth: Double, level: Int): Double
    private external fun nativePrestigeGain(totalResources: Double): Double
    private external fun nativeArchiveChecksum(data: String): Long
}
