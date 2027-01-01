package com.discswitch.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

interface KeyValueStore {
    fun getString(key: String, defaultValue: String?): String?
    fun putString(key: String, value: String?)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

class SharedPrefsKeyValueStore(private val prefs: SharedPreferences) : KeyValueStore {
    override fun getString(key: String, defaultValue: String?): String? =
        prefs.getString(key, defaultValue)

    override fun putString(key: String, value: String?) {
        prefs.edit().putString(key, value).apply()
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }
}

/**
 * Manages persisted Discord account profiles, active account selection, and UI preferences.
 */
class AccountRepository(private val store: KeyValueStore) {

    constructor(context: Context) : this(
        SharedPrefsKeyValueStore(
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    fun getAccounts(): List<DiscordAccount> {
        val raw = store.getString(KEY_ACCOUNTS, null)
        if (raw.isNullOrBlank()) {
            val defaultAccount = DiscordAccount(
                id = "main_default",
                name = "主帳號",
                profileName = "disc_profile_main_default",
                colorHex = DiscordAccount.DEFAULT_COLORS[0]
            )
            saveAccounts(listOf(defaultAccount))
            setActiveAccountId(defaultAccount.id)
            return listOf(defaultAccount)
        }

        val result = mutableListOf<DiscordAccount>()
        val array = JSONArray(raw)
        for (i in 0 until array.length()) {
            result.add(DiscordAccount.fromJson(array.getJSONObject(i)))
        }
        return if (result.isEmpty()) {
            store.putString(KEY_ACCOUNTS, null)
            getAccounts()
        } else {
            result
        }
    }

    fun getActiveAccount(): DiscordAccount {
        val accounts = getAccounts()
        val activeId = store.getString(KEY_ACTIVE_ACCOUNT_ID, null)
        return accounts.firstOrNull { it.id == activeId } ?: accounts.first().also {
            setActiveAccountId(it.id)
        }
    }

    fun setActiveAccountId(accountId: String) {
        store.putString(KEY_ACTIVE_ACCOUNT_ID, accountId)
    }

    fun addAccount(name: String, colorHex: String? = null): DiscordAccount {
        val accounts = getAccounts().toMutableList()
        val resolvedColor = colorHex ?: DiscordAccount.DEFAULT_COLORS[
            accounts.size % DiscordAccount.DEFAULT_COLORS.size
        ]
        val newAccount = DiscordAccount(
            name = name.trim().ifEmpty { "帳號 ${accounts.size + 1}" },
            colorHex = resolvedColor
        )
        accounts.add(newAccount)
        saveAccounts(accounts)
        return newAccount
    }

    fun updateAccount(accountId: String, newName: String, newColorHex: String? = null): DiscordAccount? {
        val accounts = getAccounts().toMutableList()
        val index = accounts.indexOfFirst { it.id == accountId }
        if (index == -1) return null
        val existing = accounts[index]
        val updated = existing.copy(
            name = newName.trim().ifEmpty { existing.name },
            colorHex = newColorHex ?: existing.colorHex
        )
        accounts[index] = updated
        saveAccounts(accounts)
        return updated
    }

    /**
     * Deletes an account if more than one account exists.
     * Returns the deleted [DiscordAccount] or null if deletion is blocked/not found.
     */
    fun deleteAccount(accountId: String): DiscordAccount? {
        val accounts = getAccounts().toMutableList()
        if (accounts.size <= 1) return null
        val index = accounts.indexOfFirst { it.id == accountId }
        if (index == -1) return null
        val removed = accounts.removeAt(index)
        saveAccounts(accounts)
        store.putString(lastUrlKey(accountId), null)
        if (store.getString(KEY_ACTIVE_ACCOUNT_ID, null) == accountId) {
            setActiveAccountId(accounts.first().id)
        }
        return removed
    }

    fun getLastChannelUrl(accountId: String): String? {
        val saved = store.getString(lastUrlKey(accountId), null)
        return if (isRememberableChannelUrl(saved)) saved else null
    }

    fun saveLastChannelUrl(accountId: String, url: String?) {
        if (isRememberableChannelUrl(url)) {
            store.putString(lastUrlKey(accountId), url)
        }
    }

    var isMobileOptimizationEnabled: Boolean
        get() = store.getBoolean(KEY_MOBILE_OPT_ENABLED, true)
        set(value) = store.putBoolean(KEY_MOBILE_OPT_ENABLED, value)

    var showSubtlePullHint: Boolean
        get() = store.getBoolean(KEY_SHOW_PULL_HINT, true)
        set(value) = store.putBoolean(KEY_SHOW_PULL_HINT, value)

    var isPreloadAccountsEnabled: Boolean
        get() = store.getBoolean(KEY_PRELOAD_ACCOUNTS, true)
        set(value) = store.putBoolean(KEY_PRELOAD_ACCOUNTS, value)

    private fun lastUrlKey(accountId: String): String = "$KEY_LAST_URL_PREFIX$accountId"

    private fun saveAccounts(accounts: List<DiscordAccount>) {
        val array = JSONArray()
        accounts.forEach { array.put(it.toJson()) }
        store.putString(KEY_ACCOUNTS, array.toString())
    }

    companion object {
        private const val PREFS_NAME = "discswitch_prefs"
        private const val KEY_ACCOUNTS = "accounts_json"
        private const val KEY_ACTIVE_ACCOUNT_ID = "active_account_id"
        private const val KEY_MOBILE_OPT_ENABLED = "mobile_opt_enabled"
        private const val KEY_SHOW_PULL_HINT = "show_pull_hint"
        private const val KEY_PRELOAD_ACCOUNTS = "preload_accounts_enabled"
        private const val KEY_LAST_URL_PREFIX = "last_channel_url_"

        private val CHANNEL_URL_REGEX =
            Regex("^https://discord\\.com/channels/(@me|\\d+)(/\\d+)?(\\?.*)?$")

        fun isRememberableChannelUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            return CHANNEL_URL_REGEX.matches(url)
        }
    }
}
