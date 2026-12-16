package com.bytedance.danmaku.render.engine

/**
 * 弹幕渲染帧节奏控制。
 *
 * 默认不设置目标帧间隔（0）：Choreographer 有多少 vsync 就渲染多少帧，
 * 保持高端设备（90/120Hz）的顺滑度。低端 / 电视设备可由宿主注入目标帧间隔
 * （如 33ms ≈ 30fps），把文字光栅化开销直接减半，消除 ≥100ms 长帧。
 */
internal class RenderFrameCadence {
    private var lastFrameNs: Long? = null

    /** 目标帧间隔（纳秒）。0 或负数表示不节流。 */
    @Volatile
    var targetFrameIntervalNs: Long = 0L
        set(value) {
            field = if (value > 0L) value else 0L
            // 节流参数变化时丢弃上次时间戳，避免切换瞬间卡住一帧。
            lastFrameNs = null
        }

    fun shouldRender(frameTimeNs: Long): Boolean {
        val last = lastFrameNs ?: return true
        val interval = targetFrameIntervalNs
        if (interval <= 0L) return frameTimeNs > last
        // 允许 1ms 容差，避免 60Hz→30fps 因 vsync 抖动而隔帧漏掉。
        return frameTimeNs - last >= interval - 1_000_000L
    }

    fun onFrame(frameTimeNs: Long) { lastFrameNs = frameTimeNs }

    fun reset() { lastFrameNs = null }
}
