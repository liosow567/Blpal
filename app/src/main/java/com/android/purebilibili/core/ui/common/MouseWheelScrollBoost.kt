package com.android.purebilibili.core.ui.common

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 鼠标 / 触控板滚轮滑动增强。
 *
 * Compose Foundation 对鼠标滚轮的默认处理是「每格滚动固定且偏小的像素」，
 * 在电视大屏、车机、外接鼠标的设备上表现为「滚一下几乎不动、要滚很多格」。
 * 这里只对滚轮事件放大垂直步长并即时 scrollBy，不影响触摸拖拽、惯性 fling 和遥控器焦点滚动。
 *
 * 注意：awaitPointerEventScope 属于 restricted suspending scope，不能在其内部调用外部
 * suspend 函数，因此滚动通过外部的 [CoroutineScope] 投递执行（与项目内 pager 手势一致）。
 */
fun Modifier.mouseWheelScrollBoost(
    state: ScrollableState,
    enabled: Boolean = true,
): Modifier = composed {
    if (!enabled) return@composed this
    val scrollScope = rememberCoroutineScope()
    val boost = if (com.android.purebilibili.core.performance.LegacyDevicePerformance.isLowEndDevice) 1.6f else 2.2f
    pointerInput(state, boost) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type != PointerEventType.Scroll) continue
                val scroll = event.changes.firstOrNull()?.scrollDelta
                if (scroll == null || scroll.y == 0f) continue
                // 只放大纵向滚轮；横向滚轮交给 Compose 默认处理。
                val px = scroll.y * boost
                // 阈值降到 0.1f：触控板细腻滑动的小增量不再被丢弃，滚动更跟手；
                // 极低噪声（<0.1）仍过滤，避免静止时的浮点抖动触发滚动。
                if (abs(px) < 0.1f) continue
                scrollScope.launch {
                    state.scroll(MutatePriority.UserInput) { scrollBy(px) }
                }
                event.changes.forEach { it.consume() }
            }
        }
    }
}
