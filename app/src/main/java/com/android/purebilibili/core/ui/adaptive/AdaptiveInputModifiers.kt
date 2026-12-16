package com.android.purebilibili.core.ui.adaptive

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.android.purebilibili.core.util.LocalAppWindowAdaptiveInfo

/** Lightweight pointer-only lift used by card surfaces on mouse/trackpad devices. */
@Composable
internal fun Modifier.adaptiveCardHoverEffect(
    shape: Shape,
    enabled: Boolean = resolveInputDevicePolicy(LocalAppWindowAdaptiveInfo.current).enableHoverEffects,
    hoverShadowElevation: Dp = 10.dp,
): Modifier {
    if (!enabled) return this

    val interactionSource = remember { MutableInteractionSource() }
    val hovered = interactionSource.collectIsHoveredAsState()
    // 老设备/电视：阴影 elevation 动画在 Android 8-9 需离屏缓冲与阴影重绘，
    // 叠加卡片模糊背景采样会造成 hovering 时明显卡顿。降级路径只保留轻量 scale，
    // 直接禁用阴影动画（静态 0），保留 hover 反馈但消除昂贵重绘。
    val animateShadow = !com.android.purebilibili.core.performance.LegacyDevicePerformance.isLowEndDevice &&
        !com.android.purebilibili.core.performance.TvModePolicy.isTvModeActive
    val transition = updateTransition(
        targetState = hovered.value,
        label = "adaptiveCardHover",
    )
    val scale = transition.animateFloat(
        transitionSpec = {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "adaptiveCardHoverScale",
    ) { isHovered -> if (isHovered) 1.025f else 1f }
    val shadowElevationDp = transition.animateFloat(
        transitionSpec = {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        },
        label = "adaptiveCardHoverShadow",
    ) { isHovered -> if (animateShadow && isHovered) hoverShadowElevation.value else 0f }

    return hoverable(interactionSource = interactionSource)
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            shadowElevation = shadowElevationDp.value.dp.toPx()
            this.shape = shape
            clip = false
        }
}
