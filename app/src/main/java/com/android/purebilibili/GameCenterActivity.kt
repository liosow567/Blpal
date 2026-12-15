// 文件路径: app/src/main/java/com/android/purebilibili/GameCenterActivity.kt
package com.android.purebilibili

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import com.android.purebilibili.core.nativebridge.GameBridge

/**
 * 内置离线小游戏中心（应用内入口，不占桌面图标）。
 *
 * - 资源位于 app/src/main/assets/games/，纯 ES5 + Canvas，无网络请求，兼容 Android 7 (API 24)。
 * - 通过 window.BlpalNative 注入 C++/JNI 数值引擎，用于放置游戏的离线收益结算。
 * - 支持遥控器：方向键 / D-Pad 移动焦点、确认；返回键可关闭页面弹窗，无弹窗时退出游戏。
 * - 顶部常驻「关闭游戏」按钮，确保任何情况下都能退出（含触屏无返回键设备）。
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
        // 放置游戏用 localStorage 存档，需要允许文件域存储
        web.settings.databaseEnabled = true
        web.webViewClient = WebViewClient()
        web.addJavascriptInterface(GameBridge(), "BlpalNative")
        web.loadUrl("file:///android_asset/games/index.html")

        // 用 FrameLayout 承载 WebView + 常驻关闭按钮，保证一定能退出游戏。
        val root = FrameLayout(this)
        root.addView(
            web,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        val closeButton = Button(this).apply {
            text = "✕ 关闭游戏"
            textSize = 13f
            alpha = 0.85f
            setOnClickListener { finish() }
        }
        val closeParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            topMargin = 12
            rightMargin = 12
        }
        root.addView(closeButton, closeParams)
        setContentView(root)
    }

    /**
     * 遥控器 / 键盘按键转发给 WebView：方向键 / DPad / 确认键交给页面做焦点导航。
     * 返回键不再无脑吞掉：先给页面一次处理机会（关闭弹窗/返回上级），页面未处理则退出 Activity。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
                webView?.let { web ->
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        web.dispatchKeyEvent(event)
                    }
                    return true
                }
            }
            KeyEvent.KEYCODE_BACK -> {
                if (event.action == KeyEvent.ACTION_UP) {
                    exitGameIfPageCannotHandle()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * 询问页面是否有需要优先关闭的弹窗（约定页面暴露 window.__blpalGameBack 返回 true 表示已处理）。
     * 页面未暴露该钩子或返回 false 时直接退出。异步回调里切回主线程执行 finish。
     */
    private fun exitGameIfPageCannotHandle() {
        val web = webView
        if (web == null) {
            finish()
            return
        }
        val probe = "(function(){try{" +
            "if(typeof window.__blpalGameBack==='function'&&window.__blpalGameBack()){return 1;}" +
            "return 0;}catch(e){return 0;}})()"
        web.evaluateJavascript(probe) { result ->
            val handled = result?.trim() == "1"
            if (!handled) {
                web.post { finish() }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        exitGameIfPageCannotHandle()
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
