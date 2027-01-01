package com.discswitch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRepositoryTest {

    private class InMemoryStore : KeyValueStore {
        private val strings = mutableMapOf<String, String?>()
        private val booleans = mutableMapOf<String, Boolean>()

        override fun getString(key: String, defaultValue: String?): String? =
            if (strings.containsKey(key)) strings[key] else defaultValue

        override fun putString(key: String, value: String?) {
            strings[key] = value
        }

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            booleans[key] ?: defaultValue

        override fun putBoolean(key: String, value: Boolean) {
            booleans[key] = value
        }
    }

    @Test
    fun initializesWithDefaultMainAccount() {
        val repo = AccountRepository(InMemoryStore())
        val accounts = repo.getAccounts()

        assertEquals(1, accounts.size)
        assertEquals("主帳號", accounts.first().name)
        assertEquals(accounts.first().id, repo.getActiveAccount().id)
    }

    @Test
    fun addSwitchRenameAndDeleteAccounts() {
        val repo = AccountRepository(InMemoryStore())
        val main = repo.getActiveAccount()

        val alt = repo.addAccount("遊戲小號")
        assertEquals(2, repo.getAccounts().size)
        assertTrue(alt.profileName.startsWith("disc_profile_"))

        repo.setActiveAccountId(alt.id)
        assertEquals(alt.id, repo.getActiveAccount().id)

        val updated = repo.updateAccount(alt.id, "工作帳號")
        assertNotNull(updated)
        assertEquals("工作帳號", repo.getActiveAccount().name)

        // Deleting active account falls back to remaining account
        val deleted = repo.deleteAccount(alt.id)
        assertNotNull(deleted)
        assertEquals(1, repo.getAccounts().size)
        assertEquals(main.id, repo.getActiveAccount().id)

        // Cannot delete the last remaining account
        assertNull(repo.deleteAccount(main.id))
        assertEquals(1, repo.getAccounts().size)
    }

    @Test
    fun persistsUiPreferences() {
        val repo = AccountRepository(InMemoryStore())
        assertTrue(repo.isMobileOptimizationEnabled)
        assertTrue(repo.showSubtlePullHint)

        repo.isMobileOptimizationEnabled = false
        repo.showSubtlePullHint = false

        assertFalse(repo.isMobileOptimizationEnabled)
        assertFalse(repo.showSubtlePullHint)
    }

    @Test
    fun remembersLastChannelUrlPerAccountIndependently() {
        val repo = AccountRepository(InMemoryStore())
        val main = repo.getActiveAccount()
        val alt = repo.addAccount("小號")

        val mainUrl = "https://discord.com/channels/111111/222222"
        val altUrl = "https://discord.com/channels/@me/999999"

        repo.saveLastChannelUrl(main.id, mainUrl)
        repo.saveLastChannelUrl(alt.id, altUrl)
        // Non-channel URLs should be ignored and not overwrite saved channel
        repo.saveLastChannelUrl(main.id, "https://discord.com/login")
        repo.saveLastChannelUrl(alt.id, "https://discord.com/app")

        assertEquals(mainUrl, repo.getLastChannelUrl(main.id))
        assertEquals(altUrl, repo.getLastChannelUrl(alt.id))

        // Deleting an account clears its remembered channel URL
        repo.deleteAccount(alt.id)
        assertNull(repo.getLastChannelUrl(alt.id))
        assertEquals(mainUrl, repo.getLastChannelUrl(main.id))
    }
}
