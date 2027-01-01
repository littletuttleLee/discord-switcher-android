package com.discswitch.app.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.discswitch.app.data.DiscordAccount

interface WebViewHostCallbacks {
    fun isMobileOptimizationEnabled(): Boolean
    fun getInitialUrl(accountId: String): String
    fun onChannelUrlChanged(accountId: String, url: String)
    fun onAccountPageLoaded(accountId: String)
    fun onProgressChanged(accountId: String, progress: Int)
    fun onOpenExternalUrl(url: String)
    fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams
    ): Boolean
    fun onWebPermissionRequest(request: PermissionRequest)
}

private class DiscSwitchJsBridge(private val webView: WebView) {
    @JavascriptInterface
    fun sendEnterKey() {
        webView.post {
            webView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            webView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    @JavascriptInterface
    fun sendEscapeKey() {
        webView.post {
            webView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE))
            webView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
        }
    }
}

/**
 * Creates isolated WebView instances bound to per-account AndroidX WebKit Profiles.
 */
object DiscordWebViewFactory {

    fun isMultiProfileSupported(): Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    @SuppressLint("SetJavaScriptEnabled")
    fun create(
        context: Context,
        account: DiscordAccount,
        callbacks: WebViewHostCallbacks
    ): WebView {
        val webView = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#1E1F22"))
            overScrollMode = WebView.OVER_SCROLL_NEVER
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }

        // Bind isolated WebView profile BEFORE loading any URL or touching cookies.
        if (isMultiProfileSupported()) {
            WebViewCompat.setProfile(webView, account.profileName)
            val profileCookieManager = WebViewCompat.getProfile(webView).cookieManager
            profileCookieManager.setAcceptCookie(true)
            profileCookieManager.setAcceptThirdPartyCookies(webView, true)
        } else {
            val defaultCookieManager = CookieManager.getInstance()
            defaultCookieManager.setAcceptCookie(true)
            defaultCookieManager.setAcceptThirdPartyCookies(webView, true)
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = DiscordMobileOptimizer.DESKTOP_USER_AGENT
        }

        webView.addJavascriptInterface(DiscSwitchJsBridge(webView), "DiscSwitchBridge")

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            WebSettingsCompat.setWebAuthenticationSupport(
                webView.settings,
                WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_APP
            )
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                return if (DiscordMobileOptimizer.isInternalUrl(url)) {
                    false
                } else {
                    callbacks.onOpenExternalUrl(url)
                    true
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (!url.isNullOrBlank()) {
                    callbacks.onChannelUrlChanged(account.id, url)
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                injectMobileOptimization(view, url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank()) {
                    callbacks.onChannelUrlChanged(account.id, url)
                }
                injectMobileOptimization(view, url)
                callbacks.onAccountPageLoaded(account.id)
            }

            private fun injectMobileOptimization(view: WebView?, url: String?) {
                if (view != null && DiscordMobileOptimizer.isInternalUrl(url)) {
                    val script = DiscordMobileOptimizer.buildInjectionScript(
                        callbacks.isMobileOptimizationEnabled()
                    )
                    view.evaluateJavascript(script, null)
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                callbacks.onProgressChanged(account.id, newProgress)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (filePathCallback == null || fileChooserParams == null) return false
                return callbacks.onShowFileChooser(filePathCallback, fileChooserParams)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request != null) {
                    callbacks.onWebPermissionRequest(request)
                }
            }
        }

        webView.loadUrl(callbacks.getInitialUrl(account.id))
        return webView
    }
}
