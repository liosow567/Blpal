package com.android.purebilibili.xml

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.purebilibili.core.store.SettingsManager
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.data.repository.VideoRepository
import com.android.purebilibili.databinding.XmlActivityHomeBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * XML + ViewBinding + RecyclerView 复刻版首页。
 * 复用 VideoRepository 数据层与现有分类，不重写任何网络/解析逻辑。
 */
class XmlHomeActivity : AppCompatActivity() {

    private lateinit var binding: XmlActivityHomeBinding
    private lateinit var adapter: XmlVideoAdapter
    private var pageIndex = 1
    private var isLoading = false
    private var hasMore = true

    private val categories = listOf("推荐" to 0, "热门" to 1, "番剧" to 2, "影视" to 3)
    private var currentCategory = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = XmlActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = XmlVideoAdapter { video -> openVideo(video) }
        binding.recyclerView.layoutManager = LinearLayoutManager(this)
        binding.recyclerView.adapter = adapter

        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || isLoading || !hasMore) return
                val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val last = lm.findLastVisibleItemPosition()
                if (last >= adapter.itemCount - 4) loadMore()
            }
        })

        binding.btnSwitchEngine.setOnClickListener {
            SettingsManager.setUiEngine(this, SettingsManager.UiEngine.COMPOSE)
            Toast.makeText(this, "已切换回经典版，即将重启", Toast.LENGTH_SHORT).show()
            restartToCompose()
        }

        setupCategories()
        loadFirstPage()
    }

    private fun setupCategories() {
        binding.categoryTabs.removeAllViews()
        categories.forEachIndexed { index, (name, _) ->
            val tv = TextView(this).apply {
                text = name
                textSize = 14f
                setPadding(28, 12, 28, 12)
                setTextColor(if (index == currentCategory) 0xFFFB7299.toInt() else 0xFF666666.toInt())
                setOnClickListener {
                    if (currentCategory == index) return@setOnClickListener
                    currentCategory = index
                    setupCategories()
                    loadFirstPage()
                }
            }
            binding.categoryTabs.addView(
                tv,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }

    private fun loadFirstPage() {
        pageIndex = 1
        hasMore = true
        binding.statusText.text = "加载中…"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { VideoRepository.getHomeVideos(pageIndex) }
            result.onSuccess { list ->
                adapter.submitList(list)
                binding.statusText.text = if (list.isEmpty()) "暂无内容" else ""
            }.onFailure { e ->
                binding.statusText.text = "加载失败：${e.message ?: "未知错误"}"
            }
        }
    }

    private fun loadMore() {
        isLoading = true
        binding.statusText.text = "加载更多…"
        lifecycleScope.launch {
            val next = pageIndex + 1
            val result = withContext(Dispatchers.IO) { VideoRepository.getHomeVideos(next) }
            result.onSuccess { list ->
                if (list.isEmpty()) {
                    hasMore = false
                    binding.statusText.text = "已加载全部"
                } else {
                    pageIndex = next
                    adapter.appendList(list)
                    binding.statusText.text = ""
                }
            }.onFailure {
                binding.statusText.text = "加载更多失败，上滑重试"
            }
            isLoading = false
        }
    }

    private fun openVideo(video: VideoItem) {
        val bvid = video.bvid.ifBlank { return }
        val intent = Intent(this, XmlVideoActivity::class.java).apply {
            putExtra("bvid", bvid)
            putExtra("cid", video.cid)
            putExtra("title", video.title)
            putExtra("cover", video.pic)
        }
        startActivity(intent)
    }

    private fun restartToCompose() {
        val intent = baseContext.packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(intent)
        finish()
    }
}
