package com.android.purebilibili.core.nativebridge

import android.webkit.JavascriptInterface
import org.json.JSONArray

/**
 * 注入到小游戏 WebView 的 JS Bridge。
 * 游戏 JS 通过 window.BlpalNative 调用 C++/JNI 数值引擎。
 * 所有方法都捕获异常并返回安全默认值，绝不因 native 问题导致游戏崩溃。
 */
class GameBridge {

    @JavascriptInterface
    fun engineVersion(): String = GameMath.version()

    @JavascriptInterface
    fun isNative(): Boolean = GameMath.isNativeAvailable()

    /**
     * 离线收益结算。
     * @param levelsJson JSON 数组字符串，如 "[3,5,2]"
     * @param ratesJson JSON 数组字符串
     * @param growthsJson JSON 数组字符串
     */
    @JavascriptInterface
    fun computeOffline(
        elapsedSec: Long,
        levelsJson: String,
        ratesJson: String,
        growthsJson: String,
        globalMult: Double,
    ): Double = try {
        GameMath.computeOffline(
            elapsedSec,
            toIntArray(levelsJson),
            toDoubleArray(ratesJson),
            toDoubleArray(growthsJson),
            globalMult,
        )
    } catch (t: Throwable) {
        0.0
    }

    @JavascriptInterface
    fun upgradeCost(baseCost: Double, growth: Double, level: Int): Double = try {
        GameMath.upgradeCost(baseCost, growth, level)
    } catch (t: Throwable) {
        0.0
    }

    @JavascriptInterface
    fun prestigeGain(totalResources: Double): Double = try {
        GameMath.prestigeGain(totalResources)
    } catch (t: Throwable) {
        0.0
    }

    @JavascriptInterface
    fun archiveChecksum(data: String): Long = try {
        GameMath.archiveChecksum(data)
    } catch (t: Throwable) {
        0L
    }

    private fun toIntArray(json: String): IntArray {
        val arr = JSONArray(json)
        return IntArray(arr.length()) { arr.getInt(it) }
    }

    private fun toDoubleArray(json: String): DoubleArray {
        val arr = JSONArray(json)
        return DoubleArray(arr.length()) { arr.getDouble(it) }
    }
}
