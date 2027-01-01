package com.discswitch.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.EditText
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.discswitch.app.data.AccountRepository
import com.discswitch.app.data.DiscordAccount
import com.discswitch.app.databinding.ActivityMainBinding
import com.discswitch.app.ui.AccountAdapter
import com.discswitch.app.ui.SyncAccountAdapter
import com.discswitch.app.ui.SyncAccountRow
import com.discswitch.app.web.AccountChannelStatus
import com.discswitch.app.web.ChannelReadiness
import com.discswitch.app.web.DiscordWebViewFactory
import com.discswitch.app.web.WebViewHostCallbacks
import com.discswitch.app.web.WebViewPoolManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity(), WebViewHostCallbacks {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: AccountRepository
    private lateinit var webViewPool: WebViewPoolManager
    private lateinit var accountAdapter: AccountAdapter
    private lateinit var syncAccountAdapter: SyncAccountAdapter

    private val mainHandler = Handler(Looper.getMainLooper())
    private var hideHudRunnable: Runnable? = null
    private var prewarmScheduled = false

    private var isSyncSessionActive = false
    private var syncOriginAccountId: String? = null
    private val syncSelectedAccountIds = linkedSetOf<String>()
    private var latestSyncStatuses: Map<String, AccountChannelStatus> = emptyMap()
    private var isSyncSending = false

    private val syncPollRunnable = object : Runnable {
        override fun run() {
            if (binding.syncSendPanel.visibility != View.VISIBLE) return
            pollSyncAccountStatuses()
            mainHandler.postDelayed(this, 800L)
        }
    }

    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingFileCallback
        pendingFileCallback = null
        if (callback == null) return@registerForActivityResult

        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        callback.onReceiveValue(uris)
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val request = pendingWebPermissionRequest
        pendingWebPermissionRequest = null
        if (request == null) return@registerForActivityResult

        if (granted) {
            request.grant(request.resources)
        } else {
            request.deny()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = AccountRepository(this)
        webViewPool = WebViewPoolManager(this, binding.webViewContainer, this)

        applySystemBarInsets()
        setupDrawerUi()
        setupSyncSendUi()
        setupBackNavigation()
        checkMultiProfileSupport()

        val activeAccount = repository.getActiveAccount()
        switchToAccount(activeAccount, showHud = true, isLaunch = true)

        // Fallback trigger so background preloading starts even if initial page load takes longer
        mainHandler.postDelayed({ scheduleBackgroundPrewarmIfNeeded() }, 3500L)
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    private fun setupDrawerUi() {
        binding.pullLayout.attachDrawer(binding.drawerPanel, binding.drawerScrim)

        accountAdapter = AccountAdapter(
            onSelect = { account ->
                val isSwitchingDifferent = account.id != webViewPool.activeAccountId
                switchToAccount(account, showHud = isSwitchingDifferent)
                binding.pullLayout.closeDrawer()
            },
            onMoreOptions = { account, anchor ->
                showAccountOptionsMenu(account, anchor)
            }
        )

        binding.rvAccounts.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = accountAdapter
        }

        binding.btnOpenSyncSend.setOnClickListener {
            binding.pullLayout.closeDrawer()
            openSyncSendPanel()
        }

        binding.btnAddAccount.setOnClickListener {
            showAddAccountDialog()
        }

        binding.btnReload.setOnClickListener {
            webViewPool.reloadActive()
            binding.pullLayout.closeDrawer()
        }

        binding.btnCloseDrawer.setOnClickListener {
            binding.pullLayout.closeDrawer()
        }

        binding.switchMobileOpt.isChecked = repository.isMobileOptimizationEnabled
        binding.switchMobileOpt.setOnCheckedChangeListener { _, isChecked ->
            repository.isMobileOptimizationEnabled = isChecked
            webViewPool.applyMobileOptimizationToAll(isChecked)
        }

        binding.switchPullHint.isChecked = repository.showSubtlePullHint
        updatePullHintVisibility()
        binding.switchPullHint.setOnCheckedChangeListener { _, isChecked ->
            repository.showSubtlePullHint = isChecked
            updatePullHintVisibility()
        }

        binding.switchPreloadAccounts.isChecked = repository.isPreloadAccountsEnabled
        binding.switchPreloadAccounts.setOnCheckedChangeListener { _, isChecked ->
            repository.isPreloadAccountsEnabled = isChecked
            if (isChecked) {
                webViewPool.prewarmAccounts(repository.getAccounts())
            } else {
                webViewPool.cancelPendingPrewarms()
            }
        }
    }

    private fun updatePullHintVisibility() {
        binding.subtlePullIndicator.visibility =
            if (repository.showSubtlePullHint) View.VISIBLE else View.GONE
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.pullLayout.isDrawerOpen) {
                    binding.pullLayout.closeDrawer()
                    return
                }
                if (binding.syncSendPanel.visibility == View.VISIBLE) {
                    if (!isSyncSending) {
                        closeSyncSendPanelAndReturnToOrigin()
                    }
                    return
                }
                val activeWebView = webViewPool.getActiveWebView()
                if (activeWebView == null) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    return
                }
                activeWebView.evaluateJavascript(
                    "(function(){ return window.__discSwitchHandleBack ? window.__discSwitchHandleBack() : false; })();"
                ) { result ->
                    if (result == "true") return@evaluateJavascript
                    if (webViewPool.canGoBack()) {
                        webViewPool.goBack()
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun checkMultiProfileSupport() {
        if (!DiscordWebViewFactory.isMultiProfileSupported()) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.multi_profile_unsupported_title)
                .setMessage(R.string.multi_profile_unsupported_message)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    private fun switchToAccount(
        account: DiscordAccount,
        showHud: Boolean = true,
        isLaunch: Boolean = false
    ) {
        val wasReady = webViewPool.isAccountReady(account.id)
        repository.setActiveAccountId(account.id)
        webViewPool.switchToAccount(account)
        refreshAccountList()
        if (showHud) {
            showSwitchHud(account, wasReady, isLaunch)
        }
    }

    private fun showSwitchHud(
        account: DiscordAccount,
        isReady: Boolean,
        isLaunch: Boolean = false
    ) {
        hideHudRunnable?.let { mainHandler.removeCallbacks(it) }

        val badgeColor = runCatching { Color.parseColor(account.colorHex) }
            .getOrDefault(Color.parseColor("#5865F2"))
        binding.tvSwitchHudAvatar.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(badgeColor)
        }
        binding.tvSwitchHudAvatar.text = account.initials()
        binding.tvSwitchHudTitle.text = getString(
            if (isLaunch) R.string.launch_hud_title else R.string.switch_hud_title,
            account.name
        )
        binding.tvSwitchHudSubtitle.text = getString(
            if (isReady) R.string.switch_hud_ready else R.string.switch_hud_loading
        )

        val hud = binding.switchHudCard
        hud.animate().cancel()
        hud.alpha = 0f
        hud.scaleX = 0.94f
        hud.scaleY = 0.94f
        hud.visibility = View.VISIBLE
        hud.bringToFront()
        hud.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(150L)
            .start()

        val hideTask = Runnable {
            hud.animate()
                .alpha(0f)
                .scaleX(0.96f)
                .scaleY(0.96f)
                .setDuration(240L)
                .withEndAction { hud.visibility = View.GONE }
                .start()
        }
        hideHudRunnable = hideTask
        mainHandler.postDelayed(hideTask, 1200L)
    }

    private fun scheduleBackgroundPrewarmIfNeeded() {
        if (prewarmScheduled || !repository.isPreloadAccountsEnabled) return
        prewarmScheduled = true
        webViewPool.prewarmAccounts(repository.getAccounts())
    }

    private fun refreshAccountList() {
        val accounts = repository.getAccounts()
        val active = repository.getActiveAccount()
        accountAdapter.submitList(accounts, active.id)
        binding.tvCurrentAccountSummary.text = getString(R.string.current_account_label, active.name)
    }

    private fun showAddAccountDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.account_name_hint)
            setSingleLine(true)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.add_account_title)
            .setView(input)
            .setPositiveButton(R.string.action_add) { _, _ ->
                val created = repository.addAccount(input.text?.toString().orEmpty())
                switchToAccount(created)
                binding.pullLayout.closeDrawer()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showAccountOptionsMenu(account: DiscordAccount, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, R.string.action_rename)
        popup.menu.add(0, 2, 1, R.string.action_delete)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    showRenameAccountDialog(account)
                    true
                }
                2 -> {
                    confirmDeleteAccount(account)
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showRenameAccountDialog(account: DiscordAccount) {
        val input = EditText(this).apply {
            setText(account.name)
            setSelection(account.name.length)
            setSingleLine(true)
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.rename_account_title)
            .setView(input)
            .setPositiveButton(R.string.action_save) { _, _ ->
                repository.updateAccount(account.id, input.text?.toString().orEmpty())
                refreshAccountList()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun confirmDeleteAccount(account: DiscordAccount) {
        if (repository.getAccounts().size <= 1) {
            Toast.makeText(this, R.string.cannot_delete_last_account, Toast.LENGTH_SHORT).show()
            return
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.delete_account_title)
            .setMessage(getString(R.string.delete_account_message, account.name))
            .setPositiveButton(R.string.action_delete) { _, _ ->
                val deleted = repository.deleteAccount(account.id)
                if (deleted != null) {
                    webViewPool.removeAndDeleteProfile(deleted)
                    val nextActive = repository.getActiveAccount()
                    switchToAccount(nextActive)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // --- WebViewHostCallbacks ---

    override fun isMobileOptimizationEnabled(): Boolean = repository.isMobileOptimizationEnabled

    override fun getInitialUrl(accountId: String): String =
        repository.getLastChannelUrl(accountId) ?: com.discswitch.app.web.DiscordMobileOptimizer.DISCORD_APP_URL

    override fun onChannelUrlChanged(accountId: String, url: String) {
        repository.saveLastChannelUrl(accountId, url)
    }

    override fun onAccountPageLoaded(accountId: String) {
        webViewPool.markAccountLoaded(accountId)
        if (accountId == webViewPool.activeAccountId) {
            scheduleBackgroundPrewarmIfNeeded()
        }
    }

    override fun onProgressChanged(accountId: String, progress: Int) {
        if (accountId != webViewPool.activeAccountId) return
        binding.progressBar.apply {
            if (progress in 1..99) {
                visibility = View.VISIBLE
                setProgress(progress, true)
            } else {
                visibility = View.GONE
            }
        }
    }

    override fun onOpenExternalUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    override fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: WebChromeClient.FileChooserParams
    ): Boolean {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = filePathCallback
        return try {
            fileChooserLauncher.launch(fileChooserParams.createIntent())
            true
        } catch (_: Exception) {
            pendingFileCallback = null
            false
        }
    }

    override fun onWebPermissionRequest(request: PermissionRequest) {
        val needsAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
        if (!needsAudio) {
            request.deny()
            return
        }
        val hasAudio = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (hasAudio) {
            request.grant(request.resources)
        } else {
            pendingWebPermissionRequest = request
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // --- Multi-Account Sync Send ---

    private fun setupSyncSendUi() {
        syncAccountAdapter = SyncAccountAdapter(
            onSwitchChannelClick = { account ->
                if (isSyncSending) return@SyncAccountAdapter
                mainHandler.removeCallbacks(syncPollRunnable)
                hideKeyboard()
                binding.syncSendPanel.visibility = View.GONE
                val isSwitchingDifferent = account.id != webViewPool.activeAccountId
                switchToAccount(account, showHud = isSwitchingDifferent)
            },
            onToggleSelected = { account, isSelected ->
                if (isSelected) {
                    syncSelectedAccountIds.add(account.id)
                } else {
                    syncSelectedAccountIds.remove(account.id)
                }
                updateSyncSendActionState()
            }
        )

        binding.rvSyncAccounts.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = syncAccountAdapter
        }

        binding.btnCloseSyncSend.setOnClickListener {
            if (!isSyncSending) {
                closeSyncSendPanelAndReturnToOrigin()
            }
        }

        binding.btnSyncSendAll.setOnClickListener {
            onSyncSendClicked()
        }

        binding.etSyncMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateSyncSendActionState()
            }
        })
    }

    private fun openSyncSendPanel() {
        val accounts = repository.getAccounts()
        if (!isSyncSessionActive) {
            isSyncSessionActive = true
            syncOriginAccountId = webViewPool.activeAccountId ?: repository.getActiveAccount().id
            syncSelectedAccountIds.clear()
            accounts.forEach { syncSelectedAccountIds.add(it.id) }
        } else {
            // Keep existing selections, and auto-select any newly added accounts
            val validIds = accounts.map { it.id }.toSet()
            syncSelectedAccountIds.retainAll(validIds)
        }

        binding.btnOpenSyncSend.setText(R.string.action_return_sync_send)
        binding.syncSendPanel.visibility = View.VISIBLE
        binding.syncSendPanel.bringToFront()

        webViewPool.ensureAllAccountsCreated(accounts)
        refreshSyncSendUi()

        mainHandler.removeCallbacks(syncPollRunnable)
        mainHandler.post(syncPollRunnable)
    }

    private fun closeSyncSendPanelAndReturnToOrigin() {
        mainHandler.removeCallbacks(syncPollRunnable)
        hideKeyboard()
        binding.syncSendPanel.visibility = View.GONE
        isSyncSessionActive = false
        binding.btnOpenSyncSend.setText(R.string.action_open_sync_send)

        val originId = syncOriginAccountId
        syncOriginAccountId = null
        if (originId != null && originId != webViewPool.activeAccountId) {
            val originAccount = repository.getAccounts().firstOrNull { it.id == originId }
            if (originAccount != null) {
                switchToAccount(originAccount, showHud = true)
            }
        }
    }

    private fun pollSyncAccountStatuses() {
        val accounts = repository.getAccounts()
        webViewPool.queryAllAccountStatuses(accounts) { statuses ->
            if (binding.syncSendPanel.visibility != View.VISIBLE) return@queryAllAccountStatuses
            latestSyncStatuses = statuses
            refreshSyncSendUi()
        }
    }

    private fun refreshSyncSendUi() {
        val accounts = repository.getAccounts()
        val rows = accounts.map { account ->
            SyncAccountRow(
                account = account,
                status = latestSyncStatuses[account.id]
                    ?: AccountChannelStatus(account.id, ChannelReadiness.NOT_CREATED),
                isSelected = syncSelectedAccountIds.contains(account.id)
            )
        }
        syncAccountAdapter.submitList(rows)
        updateSyncSendActionState(rows)
    }

    private fun updateSyncSendActionState(cachedRows: List<SyncAccountRow>? = null) {
        val accounts = repository.getAccounts()
        val rows = cachedRows ?: accounts.map { account ->
            SyncAccountRow(
                account = account,
                status = latestSyncStatuses[account.id]
                    ?: AccountChannelStatus(account.id, ChannelReadiness.NOT_CREATED),
                isSelected = syncSelectedAccountIds.contains(account.id)
            )
        }
        val selectedCount = rows.count { it.isSelected }
        val readySelectedCount = rows.count {
            it.isSelected && it.status.readiness == ChannelReadiness.READY
        }
        val hasText = !binding.etSyncMessage.text.isNullOrBlank()

        binding.tvSyncSendSummary.text = getString(
            R.string.sync_send_summary,
            readySelectedCount,
            selectedCount
        )
        binding.btnSyncSendAll.isEnabled = !isSyncSending && hasText && readySelectedCount > 0
        binding.btnSyncSendAll.text = if (isSyncSending) {
            getString(R.string.sync_send_sending)
        } else {
            getString(R.string.sync_send_button, readySelectedCount)
        }
    }

    private fun onSyncSendClicked() {
        if (isSyncSending) return
        val message = binding.etSyncMessage.text?.toString()?.trimEnd().orEmpty()
        if (message.isBlank()) return

        val accounts = repository.getAccounts()
        val selectedAccounts = accounts.filter { syncSelectedAccountIds.contains(it.id) }
        val readyAccountIds = selectedAccounts
            .filter { latestSyncStatuses[it.id]?.readiness == ChannelReadiness.READY }
            .map { it.id }

        if (readyAccountIds.isEmpty()) {
            Toast.makeText(this, R.string.sync_send_result_none, Toast.LENGTH_SHORT).show()
            return
        }

        val unreadySelectedCount = selectedAccounts.size - readyAccountIds.size
        if (unreadySelectedCount > 0) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.sync_unready_confirm_title)
                .setMessage(
                    getString(
                        R.string.sync_unready_confirm_message,
                        unreadySelectedCount,
                        readyAccountIds.size
                    )
                )
                .setPositiveButton(
                    getString(R.string.sync_unready_confirm_positive, readyAccountIds.size)
                ) { _, _ ->
                    executeSyncSend(readyAccountIds, message)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        } else {
            executeSyncSend(readyAccountIds, message)
        }
    }

    private fun executeSyncSend(targetAccountIds: List<String>, message: String) {
        isSyncSending = true
        updateSyncSendActionState()
        binding.etSyncMessage.clearFocus()
        hideKeyboard()

        webViewPool.sendMessageToAccounts(targetAccountIds, message) { successCount, skippedCount ->
            isSyncSending = false
            binding.etSyncMessage.text?.clear()
            closeSyncSendPanelAndReturnToOrigin()
            hideKeyboard()

            val toastText = when {
                successCount == 0 -> getString(R.string.sync_send_result_none)
                skippedCount == 0 -> getString(R.string.sync_send_result_success, successCount)
                else -> getString(R.string.sync_send_result_partial, successCount, skippedCount)
            }
            Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        val target = currentFocus ?: binding.etSyncMessage
        imm.hideSoftInputFromWindow(target.windowToken, 0)
    }

    override fun onResume() {
        super.onResume()
        webViewPool.onResume()
        if (binding.syncSendPanel.visibility == View.VISIBLE) {
            mainHandler.removeCallbacks(syncPollRunnable)
            mainHandler.post(syncPollRunnable)
        }
    }

    override fun onPause() {
        super.onPause()
        mainHandler.removeCallbacks(syncPollRunnable)
        webViewPool.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        webViewPool.destroyAll()
        super.onDestroy()
    }
}
