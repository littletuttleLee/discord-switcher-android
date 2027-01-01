package com.discswitch.app.web

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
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
     * Sequentially focuses each target account's Discord editor via a real native tap, pastes
     * [message] from the system clipboard using trusted Ctrl+V (so Slate.js updates its internal
     * React state and clears the placeholder), verifies acceptance, and dispatches KEYCODE_ENTER.
     * Restores the user's previous clipboard contents once finished.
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

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val previousClip = runCatching { clipboard?.primaryClip }.getOrNull()
        runCatching {
            clipboard?.setPrimaryClip(ClipData.newPlainText("discswitch_sync", message))
        }

        val queue = ArrayDeque(accountIds)
        var successCount = 0
        var skippedCount = 0
        val focusScript = DiscordMobileOptimizer.buildFocusEditorScript()
        val textStateScript = DiscordMobileOptimizer.buildEditorTextStateScript()

        fun restoreClipboard() {
            if (clipboard == null) return
            runCatching {
                if (previousClip != null) {
                    clipboard.setPrimaryClip(previousClip)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    clipboard.clearPrimaryClip()
                }
            }
        }

        fun finishView(view: WebView, wasVisible: Boolean) {
            if (!wasVisible) {
                view.visibility = View.INVISIBLE
                view.alpha = 1f
            }
        }

        lateinit var processNext: () -> Unit

        fun submitAndNext(view: WebView, wasVisible: Boolean, didAcceptText: Boolean) {
            if (!didAcceptText) {
                finishView(view, wasVisible)
                skippedCount++
                mainHandler.postDelayed({ processNext() }, 60L)
                return
            }
            dispatchKey(view, KeyEvent.KEYCODE_ENTER)
            successCount++
            mainHandler.postDelayed({
                finishView(view, wasVisible)
                processNext()
            }, 240L)
        }

        fun verifyAndSubmit(view: WebView, wasVisible: Boolean, retriedPaste: Boolean) {
            view.evaluateJavascript(textStateScript) { rawState ->
                val (hasText, hasPlaceholder) = parseEditorTextState(rawState)
                val accepted = hasText && !hasPlaceholder
                if (accepted) {
                    submitAndNext(view, wasVisible, true)
                } else if (!retriedPaste) {
                    // Fallback to KEYCODE_PASTE in case Ctrl+V wasn't consumed on this WebView build.
                    dispatchKey(view, KeyEvent.KEYCODE_PASTE)
                    mainHandler.postDelayed({
                        verifyAndSubmit(view, wasVisible, true)
                    }, 160L)
                } else {
                    // Only submit if editor actually has text; otherwise skip to avoid stuck DOM state.
                    submitAndNext(view, wasVisible, hasText)
                }
            }
        }

        fun pasteAndVerify(view: WebView, wasVisible: Boolean) {
            dispatchCtrlKey(view, KeyEvent.KEYCODE_V)
            mainHandler.postDelayed({
                verifyAndSubmit(view, wasVisible, false)
            }, 160L)
        }

        processNext = {
            val accountId = queue.removeFirstOrNull()
            if (accountId == null) {
                activeAccountId?.let { webViews[it]?.bringToFront() }
                mainHandler.postDelayed({ restoreClipboard() }, 150L)
                onComplete(successCount, skippedCount)
            } else {
                val view = webViews[accountId]
                if (view == null) {
                    skippedCount++
                    mainHandler.post { processNext() }
                } else {
                    val wasVisible = view.visibility == View.VISIBLE
                    if (!wasVisible) {
                        view.alpha = 0f
                        view.visibility = View.VISIBLE
                    }
                    view.onResume()
                    view.requestFocus()

                    view.evaluateJavascript(focusScript) { focusRaw ->
                        val focusInfo = parseFocusInfo(focusRaw)
                        if (focusInfo == null || focusInfo.status != "FOCUSED") {
                            finishView(view, wasVisible)
                            skippedCount++
                            mainHandler.postDelayed({ processNext() }, 60L)
                            return@evaluateJavascript
                        }

                        // Dispatch a real native tap inside the Discord editor so Chromium establishes
                        // genuine ImeAdapter/Slate focus and active selection before pasting.
                        dispatchNativeTap(view, focusInfo.x, focusInfo.y)

                        mainHandler.postDelayed({
                            if (focusInfo.hasText) {
                                dispatchCtrlKey(view, KeyEvent.KEYCODE_A)
                                mainHandler.postDelayed({
                                    dispatchKey(view, KeyEvent.KEYCODE_DEL)
                                    mainHandler.postDelayed({
                                        pasteAndVerify(view, wasVisible)
                                    }, 60L)
                                }, 40L)
                            } else {
                                pasteAndVerify(view, wasVisible)
                            }
                        }, 120L)
                    }
                }
            }
        }

        processNext()
    }

    private data class FocusInfo(
        val status: String,
        val x: Double,
        val y: Double,
        val hasText: Boolean
    )

    private fun parseFocusInfo(raw: String?): FocusInfo? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return try {
            val unwrapped = JSONTokener(raw).nextValue()
            val json = when (unwrapped) {
                is String -> JSONObject(unwrapped)
                is JSONObject -> unwrapped
                else -> return null
            }
            FocusInfo(
                status = json.optString("status", ""),
                x = json.optDouble("x", 0.0),
                y = json.optDouble("y", 0.0),
                hasText = json.optBoolean("hasText", false)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseEditorTextState(raw: String?): Pair<Boolean, Boolean> {
        if (raw.isNullOrBlank() || raw == "null") return Pair(false, true)
        return try {
            val unwrapped = JSONTokener(raw).nextValue()
            val json = when (unwrapped) {
                is String -> JSONObject(unwrapped)
                is JSONObject -> unwrapped
                else -> return Pair(false, true)
            }
            Pair(json.optBoolean("hasText", false), json.optBoolean("hasPlaceholder", true))
        } catch (_: Exception) {
            Pair(false, true)
        }
    }

    private fun dispatchNativeTap(view: WebView, cssX: Double, cssY: Double) {
        val density = view.resources.displayMetrics.density
        val maxX = (view.width - 1).coerceAtLeast(1).toFloat()
        val maxY = (view.height - 1).coerceAtLeast(1).toFloat()
        val px = (cssX * density).toFloat().coerceIn(1f, maxX)
        val py = (cssY * density).toFloat().coerceIn(1f, maxY)
        val now = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, px, py, 0)
        val up = MotionEvent.obtain(now, now + 20L, MotionEvent.ACTION_UP, px, py, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    private fun dispatchCtrlKey(view: WebView, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        view.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        view.dispatchKeyEvent(KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    private fun dispatchKey(view: WebView, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        view.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        view.dispatchKeyEvent(KeyEvent(now, now + 10L, KeyEvent.ACTION_UP, keyCode, 0))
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
