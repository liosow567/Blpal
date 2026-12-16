package com.android.purebilibili.core.performance

import android.content.Context
import android.os.Build
import com.android.purebilibili.core.ui.adaptive.MotionTier

/**
 * 全局「老设备 / 低性能」性能策略集中开关。
 *
 * 设计目标（用户诉求）：
 * - 对 4GB 老设备 / Android 9 电视这类机器：关闭一切「纯装饰性、持续重绘」的重效果
 *   （首页无限轮播、大面积模糊、底栏无限呼吸动画、逐帧亮度采样、壁纸模糊），
 *   从根源上消除首页 idle 阶段 draw/animation 持续超期导致的卡顿。
 * - 对新设备：把能用的硬件能力全部打开，不做阉割。
 *
 * 该对象在 Application 启动时通过 [detect] 一次性判定并缓存，之后各处 Compose 只读缓存值，
 * 保证全应用行为一致、零反射开销。
 */
object LegacyDevicePerformance {
    /** 是否在低性能设备上运行（Android<=9 / 低 RAM / 堆上限<=256MB）。 */
    @Volatile
    var isLowEndDevice: Boolean = false
        private set

    /** 是否已初始化。 */
    @Volatile
    var initialized: Boolean = false
        private set

    /** 电视模式是否强制降级（大屏远场观看，关闭持续重绘的重效果）。 */
    @Volatile
    private var tvModeForced: Boolean = false

    fun detect(context: Context) {
        if (initialized) return
        val am = context.getSystemService(Context.ACTIVITY_SERVICE)
            as? android.app.ActivityManager
        val memoryClass = am?.memoryClass ?: 192
        val lowRam = am?.isLowRamDevice == true
        isLowEndDevice = lowRam || memoryClass <= 256 || Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
        initialized = true
    }

    /** 电视模式开关：开启后所有重效果按低性能设备处理。 */
    fun setTvModeForced(enabled: Boolean) {
        tvModeForced = enabled
    }

    /** 是否应按低开销路径运行（低性能设备 或 电视模式）。 */
    private val shouldDegrade: Boolean get() = isLowEndDevice || tvModeForced

    /**
     * 弹幕渲染目标帧率上限。老设备/电视降到 30fps（文字光栅化开销减半，消除长帧）；
     * 新设备返回 0 表示跟随系统 vsync（60/90/120Hz 全速）。
     */
    val danmakuTargetFps: Int get() = if (shouldDegrade) 30 else 0

    // ===== 各高开销特效的开关（老设备一律降级，新设备全开） =====

    /** 首页顶部 hero 是否允许自动轮播（无限动画，老设备/电视关闭以消除 idle 重绘）。 */
    val allowHeroAutoAdvance: Boolean get() = !shouldDegrade

    /** 是否允许大面积软件模糊（48dp 氛围层、壁纸模糊等）。 */
    val allowHeavyBlur: Boolean get() = !shouldDegrade

    /** 是否允许逐帧亮度采样（PixelCopy 每帧采样，老设备/电视关闭）。 */
    val allowLuminanceSampling: Boolean get() = !shouldDegrade

    /** 是否允许底栏选中图标无限呼吸动画。 */
    val allowDecorativeLoop: Boolean get() = !shouldDegrade

    /** 首页氛围层模糊半径（老设备/电视用 0，直接展示小图拉伸的柔和效果）。 */
    val heroAmbientBlurDp: Float get() = if (shouldDegrade) 0f else 48f

    /** 壁纸模糊上限（老设备/电视强制 0）。 */
    fun clampWallpaperBlur(requestedDp: Float): Float =
        if (shouldDegrade) 0f else requestedDp

    /** REQ-X-03：老设备/电视默认使用最低动画档（关闭转场变形/模糊），新设备保持系统判定档位。 */
    fun clampMotionTier(tier: MotionTier): MotionTier =
        if (shouldDegrade) MotionTier.Reduced else tier
}
