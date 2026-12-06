// 文件路径: app/src/main/java/com/android/purebilibili/GameCenterActivity.kt
package com.android.purebilibili

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.android.purebilibili.core.nativebridge.GameBridge

/**
 * 内置离线小游戏中心（应用内入口，不占桌面图标）。
 *
 * - 资源位于 app/src/main/assets/games/，纯 ES5 + Canvas，无网络请求，兼容 Android 7 (API 24)。
 * - 通过 window.BlpalNative 注入 C++/JNI 数值引擎，用于放置游戏的离线收益结算。
 * - 支持遥控器：方向键 / D-Pad 移动焦点、确认、返回均转发给 WebView。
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
        setContentView(web)
        web.loadUrl("file:///android_asset/games/index.html")
    }

    /**
     * 遥控器 / 键盘按键转发给 WebView。
     * 方向键、DPad、确认键交给页面做焦点导航；返回键交给页面处理（可关闭弹窗）。
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BACK -> {
                webView?.let { web ->
                    if (event.action == KeyEvent.ACTION_DOWN) {
                        web.dispatchKeyEvent(event)
                    }
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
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
