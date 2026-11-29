// 文件路径: app/src/main/java/com/android/purebilibili/GameCenterActivity.kt
package com.android.purebilibili

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * 内置离线小游戏中心。
 *
 * 以独立 Activity + 桌面图标的形式接入，不改动 MainActivity 及现有导航逻辑。
 * 资源位于 app/src/main/assets/games/，全部为纯 ES5 + Canvas，无网络请求，
 * 可在 Android 7.0 (API 24) 的 WebView 上运行。
 */
class GameCenterActivity : Activity() {

    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = WebView(this)
        webView = web
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.settings.cacheMode = WebSettings.LOAD_NO_CACHE
        web.webViewClient = WebViewClient()
        setContentView(web)
        web.loadUrl("file:///android_asset/games/index.html")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val web = webView
        if (web != null && web.canGoBack()) {
            web.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
