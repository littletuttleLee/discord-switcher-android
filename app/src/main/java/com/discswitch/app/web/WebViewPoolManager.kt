package com.discswitch.app.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.webkit.ProfileStore
import com.discswitch.app.data.DiscordAccount

/**
 * Maintains warm WebView instances per account with staggered background preloading
 * so switching accounts is instantaneous even right after cold-starting the app.
 */
class WebViewPoolManager(
    private val context: Context,
    private val container: ViewGroup,
    private val callbacks: WebViewHostCallbacks
) {
    private val webViews = linkedMapOf<String, WebView>()
    private val loadedAccountIds = hashSetOf<String>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingPrewarmRunnables = mutableListOf<Runnable>()

    var activeAccountId: String? = null
        private set

    fun switchToAccount(account: DiscordAccount): WebView {
        val target = getOrCreateWebView(account)

        webViews.forEach { (id, view) ->
            if (id == account.id) {
                view.visibility = View.VISIBLE
                view.bringToFront()
                view.onResume()
            } else {
                // Keep INVISIBLE (not GONE) so Chromium maintains layout & live session without blocking touches.
                view.visibility = View.INVISIBLE
            }
        }
        activeAccountId = account.id
        return target
    }

    private fun getOrCreateWebView(account: DiscordAccount): WebView {
        return webViews.getOrPut(account.id) {
            DiscordWebViewFactory.create(context, account, callbacks).also { created ->
                created.visibility = View.INVISIBLE
                container.addView(created)
            }
        }
    }

    /**
     * Staggers background WebView creation for inactive accounts after the active account boots,
     * avoiding cold-start CPU/network contention while making subsequent account switches instant.
     */
    fun prewarmAccounts(accounts: List<DiscordAccount>, maxBackgroundCount: Int = 3) {
        cancelPendingPrewarms()
        val candidates = accounts
            .filter { it.id != activeAccountId && !webViews.containsKey(it.id) }
            .take(maxBackgroundCount)

        candidates.forEachIndexed { index, account ->
            val delayMs = 1200L + (index * 1800L)
            val task = Runnable {
                if (!webViews.containsKey(account.id)) {
                    getOrCreateWebView(account)
                    // Keep active WebView on top
                    activeAccountId?.let { webViews[it]?.bringToFront() }
                }
            }
            pendingPrewarmRunnables.add(task)
            mainHandler.postDelayed(task, delayMs)
        }
    }

    fun cancelPendingPrewarms() {
        pendingPrewarmRunnables.forEach { mainHandler.removeCallbacks(it) }
        pendingPrewarmRunnables.clear()
    }

    fun markAccountLoaded(accountId: String) {
        loadedAccountIds.add(accountId)
    }

    fun isAccountReady(accountId: String): Boolean =
        webViews.containsKey(accountId) && loadedAccountIds.contains(accountId)

    fun getActiveWebView(): WebView? = activeAccountId?.let { webViews[it] }

    fun reloadActive() {
        getActiveWebView()?.reload()
    }

    fun canGoBack(): Boolean = getActiveWebView()?.canGoBack() == true

    fun goBack() {
        getActiveWebView()?.goBack()
    }

    fun applyMobileOptimizationToAll(enabled: Boolean) {
        val script = DiscordMobileOptimizer.buildInjectionScript(enabled)
        webViews.values.forEach { webView ->
            webView.evaluateJavascript(script, null)
        }
    }

    fun removeAndDeleteProfile(account: DiscordAccount) {
        val existing = webViews.remove(account.id)
        loadedAccountIds.remove(account.id)
        if (existing != null) {
            container.removeView(existing)
            existing.stopLoading()
            existing.loadUrl("about:blank")
            existing.destroy()
        }
        if (activeAccountId == account.id) {
            activeAccountId = null
        }
        if (DiscordWebViewFactory.isMultiProfileSupported()) {
            runCatching {
                ProfileStore.getInstance().deleteProfile(account.profileName)
            }
        }
    }

    fun onResume() {
        getActiveWebView()?.onResume()
    }

    fun onPause() {
        webViews.values.forEach { it.onPause() }
    }

    fun destroyAll() {
        cancelPendingPrewarms()
        webViews.values.forEach { webView ->
            container.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        webViews.clear()
        loadedAccountIds.clear()
        activeAccountId = null
    }
}
