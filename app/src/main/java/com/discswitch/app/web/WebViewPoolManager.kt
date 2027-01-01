package com.discswitch.app.web

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.webkit.ProfileStore
import com.discswitch.app.data.DiscordAccount
import org.json.JSONObject
import org.json.JSONTokener

enum class ChannelReadiness {
    NOT_CREATED,
    LOADING,
    NO_CHANNEL_OR_LOGIN,
    READY
}

data class AccountChannelStatus(
    val accountId: String,
    val readiness: ChannelReadiness,
    val channelLabel: String = "",
    val url: String = ""
)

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
                view.alpha = 1f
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

    /**
     * Ensures all accounts have an active WebView created so they can report channel status
     * and participate in multi-account sync send.
     */
    fun ensureAllAccountsCreated(accounts: List<DiscordAccount>) {
        val missing = accounts.filter { !webViews.containsKey(it.id) }
        missing.forEachIndexed { index, account ->
            val delayMs = index * 350L
            val task = Runnable {
                if (!webViews.containsKey(account.id)) {
                    getOrCreateWebView(account)
                    activeAccountId?.let { webViews[it]?.bringToFront() }
                }
            }
            pendingPrewarmRunnables.add(task)
            mainHandler.postDelayed(task, delayMs)
        }
    }

    fun queryAllAccountStatuses(
        accounts: List<DiscordAccount>,
        onComplete: (Map<String, AccountChannelStatus>) -> Unit
    ) {
        if (accounts.isEmpty()) {
            onComplete(emptyMap())
            return
        }
        val results = linkedMapOf<String, AccountChannelStatus>()
        var remaining = accounts.size

        fun finishOne(status: AccountChannelStatus) {
            results[status.accountId] = status
            remaining--
            if (remaining <= 0) {
                onComplete(results)
            }
        }

        val script = DiscordMobileOptimizer.buildChannelStatusScript()
        accounts.forEach { account ->
            val view = webViews[account.id]
            if (view == null) {
                finishOne(AccountChannelStatus(account.id, ChannelReadiness.NOT_CREATED))
                return@forEach
            }
            view.evaluateJavascript(script) { raw ->
                val status = parseChannelStatus(account.id, raw)
                finishOne(status)
            }
        }
    }

    private fun parseChannelStatus(accountId: String, raw: String?): AccountChannelStatus {
        val isPageLoaded = loadedAccountIds.contains(accountId)
        if (raw.isNullOrBlank() || raw == "null") {
            return AccountChannelStatus(
                accountId = accountId,
                readiness = if (isPageLoaded) ChannelReadiness.NO_CHANNEL_OR_LOGIN else ChannelReadiness.LOADING
            )
        }
        return try {
            val unwrapped = JSONTokener(raw).nextValue()
            val json = when (unwrapped) {
                is String -> JSONObject(unwrapped)
                is JSONObject -> unwrapped
                else -> JSONObject(raw)
            }
            val ready = json.optBoolean("ready", false)
            val hasEditor = json.optBoolean("hasEditor", false)
            val isLogin = json.optBoolean("isLogin", false)
            val label = json.optString("channelLabel", "")
            val url = json.optString("url", "")

            val readiness = when {
                ready && hasEditor -> ChannelReadiness.READY
                isLogin -> ChannelReadiness.NO_CHANNEL_OR_LOGIN
                isPageLoaded && !hasEditor -> ChannelReadiness.NO_CHANNEL_OR_LOGIN
                else -> ChannelReadiness.LOADING
            }
            AccountChannelStatus(accountId, readiness, label, url)
        } catch (_: Exception) {
            AccountChannelStatus(
                accountId = accountId,
                readiness = if (isPageLoaded) ChannelReadiness.NO_CHANNEL_OR_LOGIN else ChannelReadiness.LOADING
            )
        }
    }

    /**
     * Sequentially injects [message] into each target account's Discord editor and dispatches
     * KEYCODE_ENTER so Slate.js submits the message reliably even for background WebViews.
     */
    fun sendMessageToAccounts(
        accountIds: List<String>,
        message: String,
        onComplete: (successCount: Int, skippedCount: Int) -> Unit
    ) {
        if (accountIds.isEmpty()) {
            onComplete(0, 0)
            return
        }

        val queue = ArrayDeque(accountIds)
        var successCount = 0
        var skippedCount = 0
        val focusScript = DiscordMobileOptimizer.buildFocusEditorScript()
        val insertScript = DiscordMobileOptimizer.buildInsertTextScript(message)

        fun processNext() {
            val accountId = queue.removeFirstOrNull()
            if (accountId == null) {
                activeAccountId?.let { webViews[it]?.bringToFront() }
                onComplete(successCount, skippedCount)
                return
            }

            val view = webViews[accountId]
            if (view == null) {
                skippedCount++
                mainHandler.post { processNext() }
                return
            }

            val wasVisible = view.visibility == View.VISIBLE
            if (!wasVisible) {
                view.alpha = 0f
                view.visibility = View.VISIBLE
            }
            view.onResume()
            view.requestFocus()

            view.evaluateJavascript(focusScript) { focusRaw ->
                val focusResult = focusRaw?.trim('"')
                if (focusResult != "FOCUSED") {
                    if (!wasVisible) {
                        view.visibility = View.INVISIBLE
                        view.alpha = 1f
                    }
                    skippedCount++
                    mainHandler.postDelayed({ processNext() }, 50L)
                    return@evaluateJavascript
                }

                mainHandler.postDelayed({
                    view.evaluateJavascript(insertScript) { rawResult ->
                        val result = rawResult?.trim('"')
                        if (result == "OK") {
                            mainHandler.postDelayed({
                                view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                                view.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                                successCount++
                                mainHandler.postDelayed({
                                    if (!wasVisible) {
                                        view.visibility = View.INVISIBLE
                                        view.alpha = 1f
                                    }
                                    processNext()
                                }, 180L)
                            }, 80L)
                        } else {
                            if (!wasVisible) {
                                view.visibility = View.INVISIBLE
                                view.alpha = 1f
                            }
                            skippedCount++
                            mainHandler.postDelayed({ processNext() }, 50L)
                        }
                    }
                }, 80L)
            }
        }

        processNext()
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
