package com.discswitch.app.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordMobileOptimizerTest {

    @Test
    fun internalUrlsStayInsideWebView() {
        assertTrue(DiscordMobileOptimizer.isInternalUrl("https://discord.com/app"))
        assertTrue(DiscordMobileOptimizer.isInternalUrl("https://discord.com/channels/@me"))
        assertTrue(DiscordMobileOptimizer.isInternalUrl("https://canary.discord.com/login"))
        assertTrue(DiscordMobileOptimizer.isInternalUrl("https://challenges.cloudflare.com/turnstile"))
        assertTrue(DiscordMobileOptimizer.isInternalUrl("https://newassets.hcaptcha.com/captcha"))
        assertTrue(DiscordMobileOptimizer.isInternalUrl("about:blank"))
    }

    @Test
    fun externalUrlsOpenOutsideWebView() {
        assertFalse(DiscordMobileOptimizer.isInternalUrl("https://www.youtube.com/watch?v=123"))
        assertFalse(DiscordMobileOptimizer.isInternalUrl("https://github.com/octocat"))
        assertFalse(DiscordMobileOptimizer.isInternalUrl("https://notdiscord.com/login"))
    }

    @Test
    fun injectionScriptReflectsEnabledState() {
        val enabledScript = DiscordMobileOptimizer.buildInjectionScript(true)
        assertTrue(enabledScript.contains("discswitch-mobile-style"))
        assertTrue(enabledScript.contains("discswitch-nav-btn"))

        val disabledScript = DiscordMobileOptimizer.buildInjectionScript(false)
        assertTrue(disabledScript.contains("style.remove()"))
        assertTrue(disabledScript.contains("classList.remove"))
    }

    @Test
    fun channelStatusAndEditorScriptsAreValid() {
        val statusScript = DiscordMobileOptimizer.buildChannelStatusScript()
        assertTrue(statusScript.contains("channelLabel"))
        assertTrue(statusScript.contains("hasEditor"))

        val focusScript = DiscordMobileOptimizer.buildFocusEditorScript()
        assertTrue(focusScript.contains("FOCUSED"))
        assertTrue(focusScript.contains("getBoundingClientRect"))

        val stateScript = DiscordMobileOptimizer.buildEditorTextStateScript()
        assertTrue(stateScript.contains("hasPlaceholder"))
        assertTrue(stateScript.contains("hasText"))
    }
}
