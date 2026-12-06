package com.android.purebilibili.feature.home.components

import android.content.Intent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.android.purebilibili.GameCenterActivity
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.AppSurfaceTokens
import com.android.purebilibili.core.ui.components.AppCard
import com.android.purebilibili.core.ui.components.AppCardDefaults
import com.android.purebilibili.core.ui.components.AppCardShape
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppText

/**
 * 首页常驻「内置小游戏」入口卡片。点击直接打开 GameCenterActivity（含星海灯塔放置游戏与经典小游戏）。
 *
 * - 遥控器：onClick + focusable 使其在 D-Pad 焦点导航中可达，获得焦点时图标高亮。
 * - 老设备：无动画、无图片解码，纯矢量图标 + 文本，开销可忽略。
 */
@Composable
fun GameEntryCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }

    AppCard(
        colors = AppCardDefaults.colors(containerColor = AppSurfaceTokens.surfaceContainer()),
        shape = AppCardShape.Uniform(16.dp),
        onClick = { context.startActivity(Intent(context, GameCenterActivity::class.java)) },
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacingTokens.Large, vertical = 4.dp)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .semantics { contentDescription = "打开内置小游戏" },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(
                imageVector = Icons.Outlined.SportsEsports,
                contentDescription = null,
                tint = if (focused) AppContentColors.accent() else AppContentColors.secondaryText(),
                modifier = Modifier.size(28.dp),
            )
            AppText(
                text = "内置小游戏",
                style = MaterialTheme.typography.titleSmall,
                color = AppContentColors.primaryText(),
                modifier = Modifier.weight(1f),
            )
            AppText(
                text = "放置养成 · 5 款经典 · 离线可玩",
                style = MaterialTheme.typography.bodySmall,
                color = AppContentColors.secondaryText(),
            )
        }
    }
}
