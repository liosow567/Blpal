package com.android.purebilibili.xml

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil3.ImageLoader
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import com.android.purebilibili.data.model.response.VideoItem
import com.android.purebilibili.databinding.XmlItemVideoCardBinding
import com.android.purebilibili.core.util.FormatUtils

/**
 * XML 复刻版首页卡片流 Adapter。
 * 复用现有 VideoItem 数据模型与 Coil3 图片加载，不重写任何网络逻辑。
 */
class XmlVideoAdapter(
    private val onVideoClick: (VideoItem) -> Unit,
) : RecyclerView.Adapter<XmlVideoAdapter.VideoViewHolder>() {

    private val items = mutableListOf<VideoItem>()

    fun submitList(newItems: List<VideoItem>) {
        val oldSize = items.size
        items.clear()
        items.addAll(newItems)
        if (newItems.size >= oldSize) {
            notifyItemRangeChanged(0, newItems.size)
        } else {
            notifyDataSetChanged()
        }
    }

    fun appendList(more: List<VideoItem>) {
        val start = items.size
        items.addAll(more)
        notifyItemRangeInserted(start, more.size)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VideoViewHolder {
        val binding = XmlItemVideoCardBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return VideoViewHolder(binding)
    }

    override fun onBindViewHolder(holder: VideoViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class VideoViewHolder(
        private val binding: XmlItemVideoCardBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(video: VideoItem) {
            binding.title.text = video.title.ifBlank { "（无标题）" }
            binding.upName.text = buildString {
                append("UP：").append(video.owner.name.ifBlank { "未知" })
            }
            binding.stats.text = buildString {
                append(formatCount(video.stat.view)).append(" 播放 · ")
                append(formatCount(video.stat.danmaku)).append(" 弹幕")
            }
            if (video.duration > 0) {
                binding.duration.visibility = View.VISIBLE
                binding.duration.text = formatDuration(video.duration)
            } else {
                binding.duration.visibility = View.GONE
            }
            loadCover(binding.cover, FormatUtils.fixImageUrl(video.pic), video.bvid)
            binding.root.setOnClickListener { onVideoClick(video) }
        }
    }

    /** 用 coil3 核心 API 手动加载封面（不依赖 coil-view 扩展，复用全局 ImageLoader 与 okhttp 栈）。 */
    private fun loadCover(imageView: ImageView, url: String, cacheKey: String) {
        if (url.isBlank()) {
            imageView.setImageDrawable(null)
            return
        }
        val context = imageView.context
        val loader: ImageLoader = context.imageLoader
        val request = ImageRequest.Builder(context)
            .data(url)
            .memoryCacheKey(cacheKey)
            .target { image ->
                imageView.setImageDrawable(image.asDrawable(context.resources))
            }
            .build()
        loader.enqueue(request)
    }

    private fun formatCount(n: Int): String = when {
        n >= 10000 -> "${n / 10000}万"
        else -> n.toString()
    }

    private fun formatDuration(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return "%02d:%02d".format(m, s)
    }
}
