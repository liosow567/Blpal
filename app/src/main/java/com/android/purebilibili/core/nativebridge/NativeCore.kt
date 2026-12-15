package com.android.purebilibili.core.nativebridge

/**
 * 性能热点原生核心：把播放热路径上的逐像素运算与高频字节格式化下沉到 C++。
 *
 * 设计原则：所有方法均为「尝试 native，失败自动回退 Kotlin」。native 库缺失或
 * ABI 不匹配时，调用方功能完整可用，只是性能回退。这样既守住老设备性能，又不牺牲稳定性。
 */
object NativeCore {

    private val available: Boolean = try {
        System.loadLibrary("blpal-native")
        true
    } catch (t: Throwable) {
        false
    }

    /** native 引擎是否可用（供诊断/日志使用）。 */
    fun isAvailable(): Boolean = available

    /**
     * 逐像素差帧，返回 [0,1] 画面变化率。失败返回 null，由调用方回退 Kotlin 实现。
     */
    fun frameDifference(current: IntArray, previous: IntArray): Float? {
        if (!available || current.isEmpty() || current.size != previous.size) return null
        return try {
            nativeFrameDifference(current, previous)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * 可分离高斯模糊，语义与 Kotlin 侧 AmbientFrameAnalyzer.blur 完全一致。
     * 失败返回 null，由调用方回退 Kotlin 实现。
     */
    fun gaussianBlur(
        pixels: IntArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): IntArray? {
        if (!available || pixels.isEmpty() || width <= 0 || height <= 0) return null
        return try {
            nativeGaussianBlur(pixels, width, height, left, top, right, bottom)
        } catch (t: Throwable) {
            null
        }
    }

    /** 字节数组 → 小写十六进制。失败返回 null。 */
    fun bytesToHex(bytes: ByteArray): String? {
        if (!available) return null
        return try {
            nativeBytesToHex(bytes)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * 黑边检测：返回 {left, top, right, bottom, centerAvg}。失败返回 null。
     */
    fun detectCrop(pixels: IntArray, width: Int, height: Int): IntArray? {
        if (!available || pixels.isEmpty() || width <= 0 || height <= 0) return null
        return try {
            nativeDetectCrop(pixels, width, height)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * 批量计算像素平均相对亮度（UI 渲染热路径：液态玻璃 / 壁纸可读性）。
     * [baseArgb] 为不透明背景色，[applyBase] 为 true 时先按 source-over 合成再算亮度。
     * 失败返回 null，由调用方回退 Kotlin 实现。
     */
    fun averageLuminance(pixels: IntArray, baseArgb: Int, applyBase: Boolean): Float? {
        if (!available || pixels.isEmpty()) return null
        return try {
            nativeAverageLuminance(pixels, baseArgb, applyBase)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * 亮度分带统计，返回 {low(10%), mean, high(90%)}（壁纸取色热路径）。
     * 失败返回 null，由调用方回退 Kotlin 实现。
     */
    fun luminanceBands(pixels: IntArray, baseArgb: Int, applyBase: Boolean): FloatArray? {
        if (!available || pixels.isEmpty()) return null
        return try {
            nativeLuminanceBands(pixels, baseArgb, applyBase)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * 批量统计 ARGB 像素 RGB 各通道极值，返回 {minR,minG,minB,maxR,maxG,maxB}（壁纸取色热路径）。
     * 失败返回 null，由调用方回退 Kotlin 实现。
     */
    fun colorBounds(pixels: IntArray): IntArray? {
        if (!available || pixels.isEmpty()) return null
        return try {
            nativeColorBounds(pixels)
        } catch (t: Throwable) {
            null
        }
    }

    private external fun nativeFrameDifference(current: IntArray, previous: IntArray): Float
    private external fun nativeGaussianBlur(
        pixels: IntArray, width: Int, height: Int,
        left: Int, top: Int, right: Int, bottom: Int,
    ): IntArray
    private external fun nativeBytesToHex(bytes: ByteArray): String
    private external fun nativeDetectCrop(pixels: IntArray, width: Int, height: Int): IntArray
    private external fun nativeAverageLuminance(pixels: IntArray, baseArgb: Int, applyBase: Boolean): Float
    private external fun nativeLuminanceBands(pixels: IntArray, baseArgb: Int, applyBase: Boolean): FloatArray
    private external fun nativeColorBounds(pixels: IntArray): IntArray
}
