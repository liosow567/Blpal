package com.android.purebilibili.app

import android.content.Context
import android.os.Build
import com.android.purebilibili.core.lifecycle.BackgroundManager
import com.android.purebilibili.core.lifecycle.BackgroundMemoryTrimPlan
import com.android.purebilibili.core.lifecycle.resolveBackgroundMemoryTrimPlan as resolveTrimPlan
import com.android.purebilibili.core.util.AnalyticsHelper
import com.android.purebilibili.core.util.CrashReporter

internal object PureApplicationRuntimeConfig {
    const val TAG: String = "PureApplication"

    fun shouldBlockStartupForHomeVisualDefaultsMigration(): Boolean = false

    fun shouldDeferPlaylistRestoreAtStartup(): Boolean = true

    fun shouldDeferTelemetryInitAtStartup(): Boolean = true

    fun deferredNonCriticalStartupDelayMs(): Long = 900L

    fun shouldRequestDex2OatProfileInstall(sdkInt: Int): Boolean = sdkInt >= Build.VERSION_CODES.N

    fun dex2OatProfileInstallDelayMs(): Long = 2_500L

    fun resolveImageMemoryCachePercent(): Double = 0.10

    /** 老设备判定：系统低RAM 或 堆上限<=256MB 或 Android<=9。4GB老平板isLowRamDevice常为false。 */
    fun isLegacyLowEndDevice(memoryClassMb: Int, sdkInt: Int, isLowRamDevice: Boolean): Boolean =
        isLowRamDevice || memoryClassMb <= 256 || sdkInt <= 28

    /**
     * 是否启用系统级窗口背景模糊(Haze 平台背景)。
     * 该效果在 Android 9 电视/4GB 老机上会让首页 idle 阶段 draw/animation 持续超期,
     * 卡顿率显著升高。老设备直接关闭,用静态/半透明背景替代,肉眼差异小但流畅度提升明显。
     */
    fun shouldEnablePlatformBackdropBlur(context: android.content.Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        return !isLegacyLowEndDevice(am.memoryClass, Build.VERSION.SDK_INT, am.isLowRamDevice)
    }

    fun resolveImageMemoryCacheMaxBytes(memoryClassMb: Int, isLowRamDevice: Boolean): Long {
        val proportionalBudget = (
            memoryClassMb.coerceAtLeast(1).toLong() * 1024 * 1024 * resolveImageMemoryCachePercent()
        ).toLong()
        // App cache budgets, not Android 17's process limits. Leave room for video and danmaku.
        // 4GB老设备优化：为视频/弹幕/Compose留出更多堆空间，减少GC抖动
        val legacyDevice = isLegacyLowEndDevice(memoryClassMb, android.os.Build.VERSION.SDK_INT, isLowRamDevice)
        val absoluteLimit = (if (legacyDevice) 20L else 64L) * 1024 * 1024
        return minOf(proportionalBudget, absoluteLimit)
    }

    fun resolveBackgroundMemoryTrimPlan(level: Int): BackgroundMemoryTrimPlan {
        return resolveTrimPlan(level)
    }

    fun resolveImageMemoryCacheTrimLevel(level: Int): Int? {
        return resolveTrimPlan(level).imageCacheTrimLevel
    }

    fun shouldClearImageMemoryCacheOnTrimLevel(level: Int): Boolean {
        return resolveTrimPlan(level).clearImageMemoryCache
    }

    fun shouldNotifyPlayerHeavyOptimizationOnTrimLevel(level: Int): Boolean {
        return resolveTrimPlan(level).notifyPlayerHeavyOptimization
    }

    fun shouldRequestIdlePlaybackReleaseOnTrimLevel(level: Int): Boolean {
        return resolveTrimPlan(level).requestIdlePlaybackRelease
    }

    fun shouldReleaseDerivedCachesOnTrimLevel(level: Int): Boolean {
        return resolveTrimPlan(level).releaseDerivedCaches
    }

    fun shouldReleaseIdleNetworkConnectionsOnTrimLevel(level: Int): Boolean {
        return resolveTrimPlan(level).releaseIdleNetworkConnections
    }

    fun createTelemetryBackgroundStateListener(): BackgroundManager.BackgroundStateListener =
        TelemetryBackgroundStateListener

    internal object TelemetryBackgroundStateListener : BackgroundManager.BackgroundStateListener {
        override fun onEnterBackground() {
            AnalyticsHelper.onAppBackground()
            CrashReporter.setAppForegroundState(false)
        }

        override fun onEnterForeground() {
            AnalyticsHelper.onAppForeground()
            CrashReporter.setAppForegroundState(true)
        }
    }
}
