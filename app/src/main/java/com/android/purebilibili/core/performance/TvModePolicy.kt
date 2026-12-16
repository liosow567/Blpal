package com.android.purebilibili.core.performance

import android.content.Context
import android.content.res.Configuration
import android.os.Build

/**
 * 电视模式（同一 APK 内的一种「操作 / 显示模式」，不是单独版本）。
 *
 * 目标：
 * - 在电视 / 大屏设备上，以「完整版客户端」形态运行（保留网页端全部功能），
 *   针对远距离观看做字体、弹幕、卡片尺寸的合理放大，并支持鼠标 / 遥控器操作。
 * - 电视多为 Android TV 低性能 + 大屏 60Hz，天然适合 [LegacyDevicePerformance] 的降级策略；
 *   电视模式开启时强制走低开销路径，消除 idle 重绘卡顿。
 *
 * 三态：
 * - [MODE_AUTO]（默认）：自动识别电视 / 大屏设备后开启。
 * - [MODE_ON]：强制开启（普通手机也可体验大屏布局）。
 * - [MODE_OFF]：强制关闭。
 *
 * 该对象在 Application 启动与用户切换设置时同步内存缓存，Compose / 纯函数层只读缓存值，
 * 保证全应用行为一致、零反射开销。
 */
object TvModePolicy {
    const val MODE_AUTO = 0
    const val MODE_ON = 1
    const val MODE_OFF = 2

    /** 用户偏好（自动 / 开 / 关）。 */
    @Volatile
    var preference: Int = MODE_AUTO
        private set

    /** 最终是否启用电视模式（偏好 + 设备检测的结果）。 */
    @Volatile
    var isTvModeActive: Boolean = false
        private set

    // ===== 电视模式显示系数（远场观看友好） =====

    /** 全局 UI 密度放大：元素更大、触控目标更宽，适配鼠标/遥控器点击。 */
    const val TV_UI_DENSITY_MULTIPLIER = 1.12f

    /** 字体放大倍率（在用户字号档位之上叠加）。 */
    const val TV_FONT_MULTIPLIER = 1.12f

    /** 弹幕字号放大倍率（远距离仍可读；与用户弹幕字号设置相乘后 clamp）。 */
    const val TV_DANMAKU_FONT_MULTIPLIER = 1.2f

    /** 大屏判定阈值：smallestWidth >= 600dp 视为大屏（平板 / 电视）。 */
    private const val LARGE_SCREEN_SW_DP = 600

    /** 检测当前设备是否为电视 / 大屏。 */
    fun detectTelevision(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
        if (uiMode == Configuration.UI_MODE_TYPE_TELEVISION) return true
        // 无触摸屏且大屏，视为电视 / 机顶盒（Android TV 常见形态）。
        val sw = context.resources.configuration.smallestScreenWidthDp
        val hasTouch = context.packageManager?.hasSystemFeature("android.hardware.touchscreen") == true
        return sw >= LARGE_SCREEN_SW_DP && !hasTouch
    }

    /** 依据偏好与设备检测，计算最终是否启用，并写入内存缓存。 */
    fun apply(context: Context, mode: Int) {
        preference = mode
        isTvModeActive = when (mode) {
            MODE_ON -> true
            MODE_OFF -> false
            else -> detectTelevision(context)
        }
        // 电视模式强制走低开销路径（大屏 60Hz + 远场，重绘收益低、卡顿明显）。
        LegacyDevicePerformance.setTvModeForced(isTvModeActive)
    }

    /** 从持久化值初始化（Application 启动调用）。 */
    fun initialize(context: Context, mode: Int) = apply(context, mode)

    /** 当前有效的 UI 密度倍率（电视模式 > 1）。 */
    fun effectiveUiDensityMultiplier(): Float =
        if (isTvModeActive) TV_UI_DENSITY_MULTIPLIER else 1f

    /** 当前有效的字体倍率（电视模式 > 1）。 */
    fun effectiveFontMultiplier(): Float =
        if (isTvModeActive) TV_FONT_MULTIPLIER else 1f

    /** 当前有效的弹幕字号倍率（电视模式 > 1）。 */
    fun effectiveDanmakuFontMultiplier(): Float =
        if (isTvModeActive) TV_DANMAKU_FONT_MULTIPLIER else 1f

    /**
     * 是否抑制软键盘（IME）自动弹出。
     *
     * 电视模式以遥控器 / 鼠标 / 外接键盘操作为主，屏幕软键盘既无必要又会遮挡远场画面，
     * 更会在无 GMS 的 Android TV 上因焦点落到输入框时反复弹出。这里作为全局闸门：
     * 电视模式激活时，所有输入框的「自动 requestFocus + show」路径都应跳过。
     * 只读内存缓存，零 Context / 反射开销，可在任意线程与 Compose 中调用。
     */
    fun shouldSuppressIme(): Boolean = isTvModeActive

    /** 是否 Android TV（用于设置页副标题展示检测结论）。 */
    fun isAndroidTv(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK ==
            Configuration.UI_MODE_TYPE_TELEVISION

    @Suppress("unused")
    private val sdkInt: Int get() = Build.VERSION.SDK_INT
}
