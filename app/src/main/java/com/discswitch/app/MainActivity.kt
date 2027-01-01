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
import android.view.View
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
import com.discswitch.app.web.DiscordWebViewFactory
import com.discswitch.app.web.WebViewHostCallbacks
import com.discswitch.app.web.WebViewPoolManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class MainActivity : AppCompatActivity(), WebViewHostCallbacks {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repository: AccountRepository
    private lateinit var webViewPool: WebViewPoolManager
    private lateinit var accountAdapter: AccountAdapter

    private val mainHandler = Handler(Looper.getMainLooper())
    private var hideHudRunnable: Runnable? = null
    private var prewarmScheduled = false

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

    override fun onResume() {
        super.onResume()
        webViewPool.onResume()
    }

    override fun onPause() {
        super.onPause()
        webViewPool.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        webViewPool.destroyAll()
        super.onDestroy()
    }
}
