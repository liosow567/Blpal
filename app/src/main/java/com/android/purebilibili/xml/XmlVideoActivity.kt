package com.android.purebilibili.xml

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import com.android.purebilibili.databinding.XmlActivityVideoBinding
import com.android.purebilibili.feature.video.danmaku.DanmakuManager
import com.android.purebilibili.feature.video.viewmodel.VideoPlaybackViewModel

/**
 * XML + ViewBinding 复刻版视频播放页。
 * 复用现有 ExoPlayer 内核、VideoPlaybackViewModel 取流/续播逻辑与 DanmakuRenderView 弹幕引擎，
 * 不重写播放与弹幕逻辑；仅用 Media3 PlayerView 自带控件替代 Compose Overlay。
 */
class XmlVideoActivity : AppCompatActivity() {

    private lateinit var binding: XmlActivityVideoBinding
    private var exoPlayer: ExoPlayer? = null
    private lateinit var viewModel: VideoPlaybackViewModel
    private var danmakuManager: DanmakuManager? = null
    private var danmakuVisible = true

    private lateinit var bvid: String
    private var cid: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = XmlActivityVideoBinding.inflate(layoutInflater)
        setContentView(binding.root)

        bvid = intent.getStringExtra("bvid").orEmpty()
        cid = intent.getLongExtra("cid", 0L)
        val title = intent.getStringExtra("title").orEmpty()
        binding.videoTitle.text = title.ifBlank { bvid }
        if (bvid.isBlank()) {
            Toast.makeText(this, "视频地址无效", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        viewModel = ViewModelProvider(this)[VideoPlaybackViewModel::class.java]
        viewModel.initWithContext(this)

        setupPlayer()
        setupDanmaku()
        setupControls()

        // 复用续播：把入口传入的进度交给 ViewModel
        val resumeMs = intent.getLongExtra("resumePositionMs", 0L)
        viewModel.loadVideo(bvid = bvid, cid = cid, fallbackResumePositionMs = resumeMs)
    }

    private fun setupPlayer() {
        val player = ExoPlayer.Builder(this).build()
        exoPlayer = player
        binding.playerView.player = player
        viewModel.attachPlayer(player)
    }

    private fun setupDanmaku() {
        try {
            val manager = DanmakuManager.createSession(this, lifecycleScope)
            danmakuManager = manager
            manager.attachView(binding.danmakuView)
            exoPlayer?.let { manager.attachPlayer(it) }
            // 低端/电视设备限制弹幕帧率到 30fps（与 Compose 版同策略）
            binding.danmakuView.setRendererTargetFps(30)
            // 弹幕数据在视频加载后由 ViewModel 获取，这里尝试按 cid 拉取
            if (cid > 0L) {
                manager.loadDanmaku(cid = cid, aid = 0L, durationMs = 0L, bvid = bvid)
            }
        } catch (t: Throwable) {
            // 弹幕引擎初始化失败不应导致播放页崩溃，降级为无弹幕播放
            binding.danmakuView.visibility = View.GONE
        }
    }

    private fun setupControls() {
        binding.btnDanmakuToggle.setOnClickListener {
            danmakuVisible = !danmakuVisible
            binding.danmakuView.visibility = if (danmakuVisible) View.VISIBLE else View.GONE
            binding.btnDanmakuToggle.text = if (danmakuVisible) "弹幕开" else "弹幕关"
        }
        binding.btnBack.setOnClickListener { finish() }
    }

    override fun onDestroy() {
        danmakuManager?.let { runCatching { it.release() } }
        danmakuManager = null
        binding.playerView.player = null
        exoPlayer?.release()
        exoPlayer = null
        super.onDestroy()
    }
}
