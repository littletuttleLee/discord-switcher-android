package com.discswitch.app.web

import java.net.URI

/**
 * Provides User-Agent spoofing, internal domain matching, and responsive mobile CSS/JS injection
 * to make Discord Web feel like a native mobile client inside WebView.
 */
object DiscordMobileOptimizer {

    const val DISCORD_APP_URL = "https://discord.com/app"

    // Modern desktop Chrome UA avoids Discord's mobile "Open in App" interstitial wall.
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val INTERNAL_HOST_SUFFIXES = listOf(
        "discord.com",
        "discordapp.com",
        "discord.gg",
        "discord.media",
        "hcaptcha.com",
        "cloudflare.com",
        "recaptcha.net",
        "gstatic.com",
        "accounts.google.com",
        "stripe.com"
    )

    /**
     * Returns true if [url] belongs to Discord or an authentication/captcha domain that should
     * remain inside the account's isolated WebView.
     */
    fun isInternalUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return true
        val lower = url.lowercase()
        if (lower.startsWith("about:") || lower.startsWith("data:") || lower.startsWith("blob:")) {
            return true
        }
        val host = try {
            URI(url).host?.lowercase()
        } catch (_: Exception) {
            null
        } ?: return false

        return INTERNAL_HOST_SUFFIXES.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
    }

    /**
     * Generates the JavaScript snippet injected into Discord Web to toggle mobile-friendly layout.
     */
    fun buildInjectionScript(enabled: Boolean): String {
        if (!enabled) {
            return """
                (function() {
                    const style = document.getElementById('discswitch-mobile-style');
                    if (style) style.remove();
                    const btn = document.getElementById('discswitch-nav-btn');
                    if (btn) btn.remove();
                    const backdrop = document.getElementById('discswitch-backdrop');
                    if (backdrop) backdrop.remove();
                    const sendBtn = document.getElementById('discswitch-send-btn');
                    if (sendBtn) sendBtn.remove();
                    const searchCloseBtn = document.getElementById('discswitch-search-close-btn');
                    if (searchCloseBtn) searchCloseBtn.remove();
                    const lbHeader = document.getElementById('discswitch-lightbox-header');
                    if (lbHeader) lbHeader.remove();
                    document.body.classList.remove('discswitch-mobile-enabled', 'discswitch-drawer-open', 'discswitch-members-open', 'discswitch-search-focused', 'discswitch-lightbox-open');
                })();
            """.trimIndent()
        }

        return """
            (function() {
                if (window.__discSwitchMobileInit) {
                    document.body.classList.add('discswitch-mobile-enabled');
                    if (window.__discSwitchSyncUi) window.__discSwitchSyncUi();
                    return;
                }
                window.__discSwitchMobileInit = true;

                function ensureViewport() {
                    let meta = document.querySelector('meta[name="viewport"]');
                    if (!meta) {
                        meta = document.createElement('meta');
                        meta.name = 'viewport';
                        document.head.appendChild(meta);
                    }
                    meta.content = 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover';
                }

                const css = `
                    html, body {
                        width: 100% !important;
                        max-width: 100% !important;
                        overflow-x: hidden !important;
                        -webkit-tap-highlight-color: transparent;
                    }
                    @media (max-width: 820px) {
                        body.discswitch-mobile-enabled [class*="base_"] {
                            grid-template-columns: [start] 0px [guildsEnd] 0px [channelsEnd] 1fr [end] !important;
                            left: 0 !important;
                            width: 100% !important;
                            max-width: 100% !important;
                        }
                        body.discswitch-mobile-enabled [class*="sidebar_"] {
                            position: fixed !important;
                            top: 0 !important;
                            bottom: 0 !important;
                            left: 0 !important;
                            width: min(312px, 88vw) !important;
                            max-width: 88vw !important;
                            height: 100% !important;
                            max-height: 100% !important;
                            display: flex !important;
                            flex-direction: row !important;
                            align-items: stretch !important;
                            grid-column: auto !important;
                            grid-row: auto !important;
                            grid-template-columns: none !important;
                            grid-template-rows: none !important;
                            z-index: 9001 !important;
                            background: #1E1F22 !important;
                            transform: translateX(-105%) !important;
                            will-change: transform !important;
                            transition: transform 0.2s cubic-bezier(0.2, 0.8, 0.2, 1) !important;
                            box-shadow: 6px 0 24px rgba(0, 0, 0, 0.65) !important;
                            overflow: hidden !important;
                        }
                        body.discswitch-mobile-enabled.discswitch-drawer-open [class*="sidebar_"] {
                            transform: translateX(0) !important;
                        }
                        body.discswitch-mobile-enabled [class*="sidebar_"] [class*="guilds_"],
                        body.discswitch-mobile-enabled [class*="sidebar_"] nav[aria-label*="Servers"] {
                            grid-area: auto !important;
                            position: relative !important;
                            top: auto !important;
                            bottom: auto !important;
                            left: auto !important;
                            transform: none !important;
                            flex: 0 0 72px !important;
                            width: 72px !important;
                            min-width: 72px !important;
                            height: 100% !important;
                            margin-bottom: 0 !important;
                            padding-bottom: 68px !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="sidebar_"] [class*="sidebarList_"] {
                            grid-area: auto !important;
                            flex: 1 1 auto !important;
                            min-width: 0 !important;
                            width: auto !important;
                            height: 100% !important;
                            padding-bottom: 68px !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="sidebar_"] [class*="panels_"] {
                            grid-area: auto !important;
                            position: absolute !important;
                            left: 8px !important;
                            right: 8px !important;
                            bottom: 8px !important;
                            width: auto !important;
                            z-index: 10 !important;
                        }
                        body.discswitch-mobile-enabled [class*="sidebarResizeHandle_"] {
                            display: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="chat_"],
                        body.discswitch-mobile-enabled [class*="container_"] > [class*="chat_"] {
                            width: 100% !important;
                            min-width: 0 !important;
                            max-width: 100% !important;
                        }
                        body.discswitch-mobile-enabled [class*="membersWrap_"] {
                            position: fixed !important;
                            top: 0 !important;
                            bottom: 0 !important;
                            right: 0 !important;
                            width: min(264px, 78vw) !important;
                            min-width: 0 !important;
                            max-width: 78vw !important;
                            height: 100% !important;
                            max-height: 100% !important;
                            z-index: 9001 !important;
                            background: #2B2D31 !important;
                            transform: translateX(105%) !important;
                            will-change: transform !important;
                            transition: transform 0.2s cubic-bezier(0.2, 0.8, 0.2, 1) !important;
                            box-shadow: -6px 0 24px rgba(0, 0, 0, 0.65) !important;
                            overflow-y: auto !important;
                        }
                        body.discswitch-mobile-enabled.discswitch-members-open [class*="membersWrap_"] {
                            transform: translateX(0) !important;
                        }
                        body.discswitch-mobile-enabled [class*="membersWrap_"] [class*="members_"] {
                            width: 100% !important;
                            min-width: 100% !important;
                        }
                        body.discswitch-mobile-enabled [class*="searchResultsWrap_"],
                        body.discswitch-mobile-enabled [class*="threadSidebar_"] {
                            position: fixed !important;
                            top: 0 !important;
                            bottom: 0 !important;
                            right: 0 !important;
                            left: 0 !important;
                            width: 100vw !important;
                            min-width: 0 !important;
                            max-width: 100vw !important;
                            height: 100% !important;
                            z-index: 8900 !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [class*="layer_"] {
                            max-width: 100vw !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [class*="layer_"]:has(
                            [class*="messagesPopoutWrap_"],
                            [class*="browser_"],
                            [class*="resultsGroup_"],
                            [class*="queryContainer_"],
                            [class*="searchFilter"],
                            [class*="recentMentionsPopout_"]
                        ) {
                            left: 8px !important;
                            right: 8px !important;
                            width: calc(100vw - 16px) !important;
                            max-width: calc(100vw - 16px) !important;
                            transform: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [id^="popout_"]:has(
                            [class*="messagesPopoutWrap_"],
                            [class*="browser_"],
                            [class*="resultsGroup_"],
                            [class*="queryContainer_"],
                            [class*="searchFilter"],
                            [class*="recentMentionsPopout_"]
                        ) {
                            width: 100% !important;
                            max-width: 100% !important;
                        }
                        body.discswitch-mobile-enabled [class*="messagesPopoutWrap_"],
                        body.discswitch-mobile-enabled [class*="browser_"],
                        body.discswitch-mobile-enabled [class*="recentMentionsPopout_"],
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [class*="container_"]:has(
                            [class*="resultsGroup_"],
                            [class*="queryContainer_"],
                            [class*="option_"]
                        ) {
                            width: 100% !important;
                            min-width: 0 !important;
                            max-width: 100% !important;
                            max-height: 76vh !important;
                            box-sizing: border-box !important;
                            overflow-x: hidden !important;
                        }
                        body.discswitch-mobile-enabled [class*="messagesPopoutWrap_"] [class*="messagesPopout_"],
                        body.discswitch-mobile-enabled [class*="messagesPopoutWrap_"] [class*="messageGroupWrapper_"] {
                            width: 100% !important;
                            max-width: 100% !important;
                            box-sizing: border-box !important;
                            overflow-x: hidden !important;
                            overflow-wrap: anywhere !important;
                            word-break: break-word !important;
                        }
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="header_"] {
                            padding: 10px 12px !important;
                            gap: 8px !important;
                            min-width: 0 !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="searchBox_"] {
                            flex: 1 1 auto !important;
                            min-width: 0 !important;
                            width: auto !important;
                            margin: 0 !important;
                        }
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="divider_"] {
                            display: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="list_"] {
                            width: 100% !important;
                            max-width: 100% !important;
                            min-width: 0 !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="container_"] {
                            max-width: 100% !important;
                            min-width: 0 !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="left_"] {
                            flex: 1 1 auto !important;
                            min-width: 0 !important;
                            overflow: hidden !important;
                        }
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="right_"],
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="facepile_"],
                        body.discswitch-mobile-enabled [class*="browser_"] [class*="avatars_"] {
                            flex: 0 0 auto !important;
                            width: auto !important;
                            max-width: 120px !important;
                        }
                        /* Hide stuck desktop hover tooltips (e.g. "隱藏成員名單") on mobile touchscreens */
                        body.discswitch-mobile-enabled [role="tooltip"],
                        body.discswitch-mobile-enabled [class*="tooltip_"] {
                            display: none !important;
                        }
                        /* Keep Members toolbar icon visually synced with our right-side drawer state */
                        body.discswitch-mobile-enabled:not(.discswitch-members-open) [class*="toolbar_"] [aria-label*="成員"],
                        body.discswitch-mobile-enabled:not(.discswitch-members-open) [class*="toolbar_"] [aria-label*="Member"] {
                            color: #B5BAC1 !important;
                        }
                        body.discswitch-mobile-enabled.discswitch-members-open [class*="toolbar_"] [aria-label*="成員"],
                        body.discswitch-mobile-enabled.discswitch-members-open [class*="toolbar_"] [aria-label*="Member"] {
                            color: #FFFFFF !important;
                        }
                        /* Hide bottom chat input bar while typing in top Search or Threads search so keyboard doesn't push it up */
                        body.discswitch-mobile-enabled.discswitch-search-focused form[class*="form_"] {
                            display: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="headerWrapper_"] [class*="title_"],
                        body.discswitch-mobile-enabled section[class*="title_"] {
                            padding-left: 48px !important;
                        }
                        body.discswitch-mobile-enabled.discswitch-drawer-open #discswitch-nav-btn,
                        body.discswitch-mobile-enabled.discswitch-members-open #discswitch-nav-btn,
                        body.discswitch-mobile-enabled:has(
                            [class*="searchResultsWrap_"],
                            [class*="threadSidebar_"],
                            [class*="carouselModal_"],
                            [class*="mediaViewerModal_"],
                            [class*="modalCarouselWrapper_"],
                            [class*="layerContainer_"] [class*="backdrop_"]
                        ) #discswitch-nav-btn {
                            opacity: 0 !important;
                            pointer-events: none !important;
                        }
                        /* Search results header & pagination layout */
                        body.discswitch-mobile-enabled [class*="searchResultsWrap_"] [class*="searchHeader_"] {
                            padding: 8px 10px !important;
                            gap: 8px !important;
                            display: flex !important;
                            align-items: center !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="searchResultsWrap_"] [class*="pageControl_"] button,
                        body.discswitch-mobile-enabled [class*="searchResultsWrap_"] [class*="pageButton_"],
                        body.discswitch-mobile-enabled [class*="searchResultsWrap_"] [class*="endButton_"] {
                            white-space: nowrap !important;
                            padding-left: 6px !important;
                            padding-right: 6px !important;
                            font-size: 12px !important;
                        }
                        #discswitch-search-close-btn {
                            width: 34px;
                            height: 34px;
                            min-width: 34px;
                            border-radius: 8px;
                            border: 1px solid rgba(255, 255, 255, 0.14);
                            background: #2B2D31;
                            color: #F2F3F5;
                            font-size: 16px;
                            line-height: 32px;
                            text-align: center;
                            cursor: pointer;
                            flex-shrink: 0;
                            margin-right: 4px;
                        }
                        /* Image lightbox / media viewer modal: keep centered, replace broken desktop top bar with clean mobile header */
                        body.discswitch-mobile-enabled.discswitch-lightbox-open #discswitch-nav-btn {
                            opacity: 0 !important;
                            pointer-events: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [class*="carouselModal_"],
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [class*="mediaViewerModal_"] {
                            max-width: 100vw !important;
                            max-height: 100vh !important;
                            box-sizing: border-box !important;
                        }
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [class*="carouselModal_"] img,
                        body.discswitch-mobile-enabled [class*="layerContainer_"] [class*="mediaViewerModal_"] img {
                            max-width: calc(100vw - 16px) !important;
                            height: auto !important;
                            object-fit: contain !important;
                        }
                        body.discswitch-mobile-enabled .discswitch-lightbox-orig-hidden {
                            visibility: hidden !important;
                            pointer-events: none !important;
                        }
                        body.discswitch-mobile-enabled .discswitch-zoom-ancestor {
                            overflow: visible !important;
                        }
                        #discswitch-lightbox-header {
                            position: fixed;
                            top: 8px;
                            left: 8px;
                            right: 8px;
                            height: 54px;
                            padding: 0 8px;
                            display: flex;
                            flex-direction: row;
                            align-items: center;
                            gap: 10px;
                            box-sizing: border-box;
                            border-radius: 14px;
                            background: rgba(30, 31, 34, 0.94);
                            border: 1px solid rgba(255, 255, 255, 0.12);
                            box-shadow: 0 4px 16px rgba(0, 0, 0, 0.45);
                            z-index: 9010;
                            color: #F2F3F5;
                            font-family: system-ui, -apple-system, sans-serif;
                        }
                        #discswitch-lightbox-header .dslh-btn {
                            width: 38px;
                            height: 38px;
                            min-width: 38px;
                            border-radius: 10px;
                            border: none;
                            background: rgba(255, 255, 255, 0.08);
                            color: #F2F3F5;
                            font-size: 18px;
                            line-height: 38px;
                            text-align: center;
                            padding: 0;
                            cursor: pointer;
                            flex-shrink: 0;
                        }
                        #discswitch-lightbox-header .dslh-btn:active {
                            background: rgba(255, 255, 255, 0.18);
                        }
                        #discswitch-lightbox-header .dslh-avatar {
                            width: 32px;
                            height: 32px;
                            min-width: 32px;
                            border-radius: 50%;
                            object-fit: cover;
                            flex-shrink: 0;
                            background: #383A40;
                        }
                        #discswitch-lightbox-header .dslh-info {
                            flex: 1 1 auto;
                            min-width: 0;
                            display: flex;
                            flex-direction: column;
                            justify-content: center;
                            gap: 1px;
                        }
                        #discswitch-lightbox-header .dslh-top {
                            display: flex;
                            align-items: center;
                            gap: 6px;
                            min-width: 0;
                        }
                        #discswitch-lightbox-header .dslh-name {
                            font-size: 14px;
                            font-weight: 600;
                            color: #F2F3F5;
                            white-space: nowrap;
                            overflow: hidden;
                            text-overflow: ellipsis;
                            min-width: 0;
                        }
                        #discswitch-lightbox-header .dslh-badge {
                            font-size: 10px;
                            font-weight: 700;
                            color: #FFFFFF;
                            background: #5865F2;
                            padding: 1px 5px;
                            border-radius: 4px;
                            white-space: nowrap;
                            flex-shrink: 0;
                            line-height: 14px;
                        }
                        #discswitch-lightbox-header .dslh-time {
                            font-size: 11px;
                            color: #B5BAC1;
                            white-space: nowrap;
                            overflow: hidden;
                            text-overflow: ellipsis;
                        }
                        body.discswitch-mobile-enabled [class*="characterBackground_"],
                        body.discswitch-mobile-enabled [class*="wrapper_"][class*="auth"] {
                            width: 100% !important;
                            max-width: 100% !important;
                            overflow-x: hidden !important;
                            overflow-y: auto !important;
                        }
                        body.discswitch-mobile-enabled [class*="authBox_"] {
                            position: fixed !important;
                            inset: 0 !important;
                            width: 100% !important;
                            min-width: 0 !important;
                            max-width: 100% !important;
                            height: 100% !important;
                            margin: 0 !important;
                            padding: 20px 16px 48px 16px !important;
                            border-radius: 0 !important;
                            box-sizing: border-box !important;
                            overflow-x: hidden !important;
                            overflow-y: auto !important;
                            -webkit-overflow-scrolling: touch !important;
                            touch-action: pan-y !important;
                        }
                        body.discswitch-mobile-enabled [class*="centeringWrapper_"] {
                            width: 100% !important;
                            max-width: 100% !important;
                            display: block !important;
                        }
                        body.discswitch-mobile-enabled [class*="centeringWrapper_"] > [class*="stack_"],
                        body.discswitch-mobile-enabled [class*="centeringWrapper_"] > div {
                            width: 100% !important;
                            max-width: 100% !important;
                            display: flex !important;
                            flex-direction: column !important;
                            align-items: center !important;
                            justify-content: flex-start !important;
                            gap: 24px !important;
                        }
                        body.discswitch-mobile-enabled [class*="mainLoginContainer_"] {
                            width: 100% !important;
                            max-width: 100% !important;
                            flex: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="verticalSeparator_"] {
                            display: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="qrLogin_"] {
                            display: flex !important;
                            flex-direction: column !important;
                            align-items: center !important;
                            justify-content: center !important;
                            flex: none !important;
                            width: 100% !important;
                            max-width: 100% !important;
                            height: auto !important;
                            margin: 4px auto 16px auto !important;
                            padding-top: 20px !important;
                            border-top: 1px solid rgba(255, 255, 255, 0.12) !important;
                            overflow: visible !important;
                        }
                        body.discswitch-mobile-enabled [class*="qrLogin_"] [class*="measurementFill_"],
                        body.discswitch-mobile-enabled [class*="qrLogin_"] [class*="animatedNode_"],
                        body.discswitch-mobile-enabled [class*="qrLoginInner_"] {
                            width: 100% !important;
                            max-width: 300px !important;
                            height: auto !important;
                            display: flex !important;
                            flex-direction: column !important;
                            align-items: center !important;
                            text-align: center !important;
                        }
                        body.discswitch-mobile-enabled [class*="qrLoginInner_"] > [class*="qrCodeContainer_"] {
                            width: 208px !important;
                            height: 208px !important;
                            min-width: 208px !important;
                            min-height: 208px !important;
                            margin-bottom: 20px !important;
                            padding: 0 !important;
                            background: #ffffff !important;
                            border-radius: 12px !important;
                            position: relative !important;
                            display: flex !important;
                            align-items: center !important;
                            justify-content: center !important;
                            overflow: hidden !important;
                        }
                        body.discswitch-mobile-enabled [class*="qrLoginInner_"] [class*="qrCode_"] {
                            position: absolute !important;
                            top: 50% !important;
                            left: 50% !important;
                            transform: translate(-50%, -50%) !important;
                            width: 176px !important;
                            height: 176px !important;
                            padding: 0 !important;
                            margin: 0 !important;
                            background: transparent !important;
                            display: flex !important;
                            align-items: center !important;
                            justify-content: center !important;
                        }
                        body.discswitch-mobile-enabled [class*="qrLoginInner_"] [class*="qrCodeOverlay_"] {
                            position: absolute !important;
                            top: 50% !important;
                            left: 50% !important;
                            transform: translate(-50%, -50%) !important;
                            width: 176px !important;
                            height: 176px !important;
                            padding: 0 !important;
                            margin: 0 !important;
                        }
                    }
                    #discswitch-nav-btn {
                        position: fixed;
                        top: 8px;
                        left: 8px;
                        z-index: 9003;
                        width: 36px;
                        height: 36px;
                        border-radius: 10px;
                        border: 1px solid rgba(255,255,255,0.12);
                        background: rgba(30, 31, 34, 0.94);
                        color: #F2F3F5;
                        font-size: 18px;
                        line-height: 34px;
                        text-align: center;
                        cursor: pointer;
                        box-shadow: 0 2px 6px rgba(0,0,0,0.35);
                        transition: opacity 0.15s ease;
                        display: none;
                    }
                    #discswitch-backdrop {
                        position: fixed;
                        inset: 0;
                        z-index: 9000;
                        background: rgba(0, 0, 0, 0.52);
                        display: none;
                    }
                    body.discswitch-drawer-open #discswitch-backdrop,
                    body.discswitch-members-open #discswitch-backdrop {
                        display: block;
                    }
                    @media (max-width: 820px) {
                        body.discswitch-mobile-enabled [class*="channelTextArea_"].discswitch-has-text [class*="app-launcher-entrypoint"],
                        body.discswitch-mobile-enabled [class*="channelTextArea_"].discswitch-has-text [class*="entryPointButtonContainer_"],
                        body.discswitch-mobile-enabled [class*="channelTextArea_"].discswitch-has-text [class*="entryPoint_"] {
                            display: none !important;
                        }
                        body.discswitch-mobile-enabled [class*="channelTextArea_"]:not(.discswitch-has-text) #discswitch-send-btn {
                            display: none !important;
                        }
                    }
                    #discswitch-send-btn {
                        width: 34px;
                        height: 34px;
                        min-width: 34px;
                        margin: 0 4px 0 4px;
                        padding: 0;
                        border: none;
                        border-radius: 50%;
                        background: #5865F2;
                        color: #ffffff;
                        display: inline-flex;
                        align-items: center;
                        justify-content: center;
                        align-self: center;
                        flex-shrink: 0;
                        cursor: pointer;
                    }
                    #discswitch-send-btn:active {
                        background: #4752C4;
                        transform: scale(0.94);
                    }
                `;

                function ensureStyle() {
                    let style = document.getElementById('discswitch-mobile-style');
                    if (!style) {
                        style = document.createElement('style');
                        style.id = 'discswitch-mobile-style';
                        document.head.appendChild(style);
                    }
                    style.textContent = css;
                }

                function updateSendButtonState() {
                    const textArea = document.querySelector('[class*="channelTextArea_"]');
                    if (!textArea) return;
                    const editor = textArea.querySelector('[role="textbox"][contenteditable="true"]');
                    const rawText = editor ? (editor.textContent || '') : '';
                    const cleanText = rawText.replace(/[\u200B-\u200D\uFEFF\u00A0]/g, '').trim();
                    const hasAttachment = !!textArea.querySelector('[class*="upload_"], [class*="attachment_"]');
                    if (cleanText.length > 0 || hasAttachment) {
                        textArea.classList.add('discswitch-has-text');
                    } else {
                        textArea.classList.remove('discswitch-has-text');
                    }
                }

                function ensureSendButton() {
                    if (!document.body.classList.contains('discswitch-mobile-enabled')) return;
                    if (window.innerWidth > 820) return;
                    const textArea = document.querySelector('[class*="channelTextArea_"]');
                    if (!textArea) return;
                    const buttons = textArea.querySelector('[class*="buttons_"]');
                    if (!buttons) return;

                    if (!buttons.querySelector('#discswitch-send-btn')) {
                        const sendBtn = document.createElement('button');
                        sendBtn.id = 'discswitch-send-btn';
                        sendBtn.type = 'button';
                        sendBtn.setAttribute('aria-label', '傳送訊息');
                        sendBtn.innerHTML = '<svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor"><path d="M2.01 21L23 12 2.01 3 2 10l15 2-15 2z"/></svg>';

                        let lastSendAt = 0;
                        const triggerSend = function(e) {
                            e.preventDefault();
                            e.stopPropagation();
                            const now = Date.now();
                            if (now - lastSendAt < 350) return;
                            lastSendAt = now;

                            const area = sendBtn.closest('[class*="channelTextArea_"]') || document.querySelector('[class*="channelTextArea_"]');
                            const editor = area ? area.querySelector('[role="textbox"][contenteditable="true"]') : null;
                            if (!editor) return;

                            window.__discSwitchLastEditorTap = Date.now();
                            editor.focus();

                            if (window.DiscSwitchBridge && typeof window.DiscSwitchBridge.sendEnterKey === 'function') {
                                window.DiscSwitchBridge.sendEnterKey();
                            } else {
                                const evInit = {
                                    key: 'Enter',
                                    code: 'Enter',
                                    keyCode: 13,
                                    which: 13,
                                    bubbles: true,
                                    cancelable: true
                                };
                                editor.dispatchEvent(new KeyboardEvent('keydown', evInit));
                                editor.dispatchEvent(new KeyboardEvent('keypress', evInit));
                                editor.dispatchEvent(new KeyboardEvent('keyup', evInit));
                            }
                            setTimeout(updateSendButtonState, 120);
                            setTimeout(updateSendButtonState, 350);
                        };

                        sendBtn.addEventListener('touchend', triggerSend, { passive: false });
                        sendBtn.addEventListener('click', triggerSend);
                        buttons.appendChild(sendBtn);
                    }
                    updateSendButtonState();
                }

                function closeAllDrawers() {
                    document.body.classList.remove('discswitch-drawer-open', 'discswitch-members-open');
                    window.__discSwitchLastTappedGuildId = null;
                }

                function ensureControls() {
                    let backdrop = document.getElementById('discswitch-backdrop');
                    if (!backdrop) {
                        backdrop = document.createElement('div');
                        backdrop.id = 'discswitch-backdrop';
                        backdrop.addEventListener('click', closeAllDrawers);
                        document.body.appendChild(backdrop);
                    }

                    let btn = document.getElementById('discswitch-nav-btn');
                    if (!btn) {
                        btn = document.createElement('button');
                        btn.id = 'discswitch-nav-btn';
                        btn.type = 'button';
                        btn.setAttribute('aria-label', '切換伺服器與頻道');
                        btn.textContent = '☰';
                        btn.addEventListener('click', function(e) {
                            e.stopPropagation();
                            const willOpen = !document.body.classList.contains('discswitch-drawer-open');
                            closeAllDrawers();
                            if (willOpen) {
                                document.body.classList.add('discswitch-drawer-open');
                            }
                        });
                        document.body.appendChild(btn);
                    }

                    const isAuthPage = location.pathname.startsWith('/login') ||
                        location.pathname.startsWith('/register');
                    btn.style.display = (!isAuthPage && window.innerWidth <= 820) ? 'block' : 'none';
                    ensureSendButton();
                }

                // Track editor content changes to toggle Send button vs Discord Apps button
                const onEditorContentChange = function(e) {
                    const t = e.target;
                    if (t && t.closest && t.closest('[class*="channelTextArea_"]')) {
                        updateSendButtonState();
                    }
                };
                document.addEventListener('input', onEditorContentChange, true);
                document.addEventListener('keyup', onEditorContentChange, true);
                document.addEventListener('compositionend', onEditorContentChange, true);
                document.addEventListener('paste', function() { setTimeout(updateSendButtonState, 30); }, true);
                document.addEventListener('cut', function() { setTimeout(updateSendButtonState, 30); }, true);

                // Prevent Discord from auto-focusing the message input or Threads search input & popping up
                // the soft keyboard automatically; allow focus normally when the user taps the input box.
                window.__discSwitchLastEditorTap = 0;
                const markEditorTap = function(e) {
                    const t = e.target;
                    if (t && t.closest && t.closest(
                        '[class*="channelTextArea_"], [role="textbox"][contenteditable="true"], ' +
                        '[class*="browser_"] input, [class*="search_"] input, [class*="search_"] [role="combobox"], [class*="search_"] [role="textbox"]'
                    )) {
                        window.__discSwitchLastEditorTap = Date.now();
                    }
                };
                document.addEventListener('touchstart', markEditorTap, { capture: true, passive: true });
                document.addEventListener('pointerdown', markEditorTap, { capture: true, passive: true });

                function shouldBlockAutoFocus(el) {
                    if (!el || !document.body.classList.contains('discswitch-mobile-enabled')) return false;
                    const isChatEditor = el.isContentEditable && el.getAttribute && el.getAttribute('role') === 'textbox';
                    const isThreadsSearch = el.tagName === 'INPUT' && el.closest && !!el.closest('[class*="browser_"]');
                    if (!isChatEditor && !isThreadsSearch) return false;
                    return (Date.now() - (window.__discSwitchLastEditorTap || 0)) > 650;
                }

                if (!HTMLElement.prototype.__discSwitchFocusPatched) {
                    const origFocus = HTMLElement.prototype.focus;
                    HTMLElement.prototype.focus = function(options) {
                        if (shouldBlockAutoFocus(this)) {
                            return;
                        }
                        return origFocus.apply(this, arguments);
                    };
                    HTMLElement.prototype.__discSwitchFocusPatched = true;
                }

                function isSearchLikeElement(el) {
                    if (!el || !el.closest) return false;
                    return !!(el.closest('[class*="search_"]') || (el.tagName === 'INPUT' && el.closest('[class*="browser_"]')));
                }

                document.addEventListener('focusin', function(e) {
                    const t = e.target;
                    if (t && t.isContentEditable && t.getAttribute && t.getAttribute('role') === 'textbox') {
                        ensureSendButton();
                    }
                    if (shouldBlockAutoFocus(t)) {
                        t.blur();
                        return;
                    }
                    if (isSearchLikeElement(t)) {
                        document.body.classList.add('discswitch-search-focused');
                    }
                }, true);

                document.addEventListener('focusout', function(e) {
                    if (!document.body.classList.contains('discswitch-search-focused')) return;
                    setTimeout(function() {
                        if (!isSearchLikeElement(document.activeElement)) {
                            document.body.classList.remove('discswitch-search-focused');
                        }
                    }, 120);
                }, true);

                // Toggle right-side Members drawer on the very first tap of the toolbar Members button
                document.addEventListener('click', function(e) {
                    if (!document.body.classList.contains('discswitch-mobile-enabled')) return;
                    if (window.innerWidth > 820) return;
                    const target = e.target;
                    if (!target || !target.closest) return;

                    const membersBtn = target.closest(
                        '[class*="toolbar_"] [aria-label*="成員"], ' +
                        '[class*="toolbar_"] [aria-label*="Member"]'
                    );
                    if (membersBtn) {
                        const membersWrap = document.querySelector('[class*="membersWrap_"]');
                        const isMounted = !!(membersWrap && membersWrap.childElementCount > 0);
                        if (isMounted) {
                            e.preventDefault();
                            e.stopPropagation();
                            const willOpen = !document.body.classList.contains('discswitch-members-open');
                            closeAllDrawers();
                            if (willOpen) {
                                document.body.classList.add('discswitch-members-open');
                            }
                        } else {
                            // Let Discord mount membersWrap_, and immediately mark drawer open so it slides in on 1st tap
                            closeAllDrawers();
                            document.body.classList.add('discswitch-members-open');
                        }
                        if (membersBtn.blur) membersBtn.blur();
                        return;
                    }
                }, true);

                // Two-tap guild icon close (1st tap opens/keeps guild channel list; 2nd tap on same guild closes drawer)
                // and auto-close on selecting a channel/DM.
                window.__discSwitchLastTappedGuildId = null;
                document.addEventListener('click', function(e) {
                    if (!document.body.classList.contains('discswitch-drawer-open')) return;
                    const target = e.target;
                    if (!target || !target.closest) return;

                    if (target.closest('[class*="guilds_"]')) {
                        const guildItem = target.closest('[data-list-item-id^="guildsnav___"]');
                        const rawId = guildItem ? guildItem.getAttribute('data-list-item-id') : '';
                        const clickedGuildId = rawId
                            ? rawId.replace('guildsnav___', '')
                            : (guildItem ? (guildItem.getAttribute('aria-label') || '') : '');
                        if (!clickedGuildId) return;

                        if (window.__discSwitchLastTappedGuildId === clickedGuildId) {
                            setTimeout(function() {
                                closeAllDrawers();
                            }, 60);
                        } else {
                            window.__discSwitchLastTappedGuildId = clickedGuildId;
                        }
                        return;
                    }

                    const channelHit = target.closest(
                        '[class*="sidebar_"] a[href*="/channels/"], ' +
                        '[class*="sidebar_"] [data-list-item-id^="channels___"], ' +
                        '[class*="sidebar_"] [class*="link_"][role="link"]'
                    );
                    if (channelHit) {
                        setTimeout(function() {
                            closeAllDrawers();
                            if (document.activeElement && document.activeElement.blur) {
                                document.activeElement.blur();
                            }
                            ensureSendButton();
                        }, 120);
                    }
                }, true);

                function sendEscape() {
                    if (window.DiscSwitchBridge && typeof window.DiscSwitchBridge.sendEscapeKey === 'function') {
                        window.DiscSwitchBridge.sendEscapeKey();
                    } else {
                        const ev = new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true, cancelable: true });
                        (document.activeElement || document.body).dispatchEvent(ev);
                    }
                }

                function closeSearchResults() {
                    const clearBtn = document.querySelector(
                        '[class*="search_"] [aria-label*="清除"], ' +
                        '[class*="search_"] [aria-label*="Clear"], ' +
                        '[class*="search_"] [class*="iconContainer_"][role="button"], ' +
                        '[class*="search_"] [class*="iconLayout_"][role="button"]'
                    );
                    if (clearBtn) {
                        clearBtn.click();
                    }
                    const searchInput = document.querySelector('[class*="search_"] [role="combobox"], [class*="search_"] input, [class*="search_"] [role="textbox"]');
                    if (searchInput && searchInput.blur) searchInput.blur();
                    document.body.classList.remove('discswitch-search-focused');
                    sendEscape();
                }

                function ensureSearchCloseButton() {
                    if (!document.body.classList.contains('discswitch-mobile-enabled')) return;
                    if (window.innerWidth > 820) return;
                    const wrap = document.querySelector('[class*="searchResultsWrap_"]');
                    if (!wrap) return;
                    const header = wrap.querySelector('[class*="searchHeader_"]');
                    if (!header || header.querySelector('#discswitch-search-close-btn')) return;

                    const closeBtn = document.createElement('button');
                    closeBtn.id = 'discswitch-search-close-btn';
                    closeBtn.type = 'button';
                    closeBtn.setAttribute('aria-label', '關閉搜尋結果');
                    closeBtn.textContent = '✕';
                    closeBtn.addEventListener('click', function(e) {
                        e.preventDefault();
                        e.stopPropagation();
                        closeSearchResults();
                    });
                    header.insertBefore(closeBtn, header.firstChild);
                }

                // Trigger ensureSearchCloseButton after submitting search or clicking in search popout
                document.addEventListener('keydown', function(e) {
                    if (e.key === 'Enter' && isSearchLikeElement(e.target)) {
                        setTimeout(ensureSearchCloseButton, 250);
                        setTimeout(ensureSearchCloseButton, 700);
                    }
                }, true);
                document.addEventListener('click', function(e) {
                    if (e.target && e.target.closest && e.target.closest('[class*="search_"], [class*="resultsGroup_"], [class*="queryContainer_"]')) {
                        setTimeout(ensureSearchCloseButton, 250);
                        setTimeout(ensureSearchCloseButton, 700);
                    }
                }, true);

                // Android Back button handler: closes topmost overlay/drawer before allowing WebView history goBack()
                window.__discSwitchHandleBack = function() {
                    // 1. Left sidebar or right members drawer
                    if (document.body.classList.contains('discswitch-drawer-open') ||
                        document.body.classList.contains('discswitch-members-open')) {
                        closeAllDrawers();
                        return true;
                    }
                    // 2. Image lightbox / fullscreen modal
                    const lightbox = document.querySelector(
                        '[class*="carouselModal_"], [class*="mediaViewerModal_"], [class*="modalCarouselWrapper_"]'
                    );
                    if (lightbox) {
                        const closeBtn = lightbox.querySelector('[class*="closeButton_"], [aria-label*="關閉"], [aria-label*="Close"]');
                        if (closeBtn) closeBtn.click();
                        sendEscape();
                        const backdrop = document.querySelector('[class*="layerContainer_"] [class*="backdrop_"]');
                        if (backdrop) backdrop.click();
                        removeLightboxHeader();
                        return true;
                    }
                    // 3. Popouts (Threads browser, Pinned messages, Search filter, Inbox, dialogs, context menus)
                    const popout = document.querySelector(
                        '[class*="layerContainer_"] [id^="popout_"], ' +
                        '[class*="layerContainer_"] [role="dialog"], ' +
                        '[class*="messagesPopoutWrap_"], ' +
                        '[class*="browser_"]'
                    );
                    if (popout) {
                        sendEscape();
                        if (document.activeElement && document.activeElement.blur) document.activeElement.blur();
                        document.body.classList.remove('discswitch-search-focused');
                        return true;
                    }
                    // 4. Search results full-screen panel
                    if (document.querySelector('[class*="searchResultsWrap_"]')) {
                        closeSearchResults();
                        return true;
                    }
                    // 5. Thread sidebar panel
                    const threadSidebar = document.querySelector('[class*="threadSidebar_"]');
                    if (threadSidebar) {
                        const closeBtn = threadSidebar.querySelector('[aria-label*="關閉"], [aria-label*="Close"], [class*="closeIcon_"]');
                        if (closeBtn) closeBtn.click();
                        else sendEscape();
                        return true;
                    }
                    // 6. Focused search input
                    if (document.body.classList.contains('discswitch-search-focused')) {
                        if (document.activeElement && document.activeElement.blur) document.activeElement.blur();
                        document.body.classList.remove('discswitch-search-focused');
                        return true;
                    }
                    return false;
                };

                let lightboxWatchTimer = null;
                let lightboxOpenPollTimer = null;
                let zoomedImgEl = null;
                let zoomSurfaceEl = null;
                let zoomHandlers = null;
                let lastZoomGestureAt = 0;

                function unclipZoomAncestors() {
                    document.querySelectorAll('.discswitch-zoom-ancestor').forEach(function(el) {
                        el.classList.remove('discswitch-zoom-ancestor');
                    });
                }

                function resetZoomedImage() {
                    unclipZoomAncestors();
                    if (zoomSurfaceEl && zoomHandlers) {
                        zoomSurfaceEl.removeEventListener('touchstart', zoomHandlers.start, true);
                        zoomSurfaceEl.removeEventListener('touchmove', zoomHandlers.move, true);
                        zoomSurfaceEl.removeEventListener('touchend', zoomHandlers.end, true);
                        zoomSurfaceEl.removeEventListener('click', zoomHandlers.click, true);
                        zoomSurfaceEl.style.touchAction = '';
                    }
                    zoomSurfaceEl = null;
                    zoomHandlers = null;
                    if (zoomedImgEl) {
                        zoomedImgEl.style.transform = '';
                        zoomedImgEl.style.transformOrigin = '';
                        zoomedImgEl.style.touchAction = '';
                        zoomedImgEl.style.transition = '';
                        zoomedImgEl.style.position = '';
                        zoomedImgEl.style.zIndex = '';
                        delete zoomedImgEl.dataset.dslhZoomBound;
                        zoomedImgEl = null;
                    }
                }

                function attachLightboxZoom(activeModal, img) {
                    if (!activeModal || !img || img.dataset.dslhZoomBound === '1') return;
                    resetZoomedImage();
                    img.dataset.dslhZoomBound = '1';
                    zoomedImgEl = img;
                    zoomSurfaceEl = activeModal;

                    // Unclip every ancestor between img and activeModal so zooming expands freely across full viewport
                    let anc = img.parentElement;
                    while (anc && anc !== document.body) {
                        anc.classList.add('discswitch-zoom-ancestor');
                        if (anc === activeModal) break;
                        anc = anc.parentElement;
                    }

                    activeModal.style.touchAction = 'none';
                    img.style.touchAction = 'none';
                    img.style.transformOrigin = 'center center';
                    img.style.willChange = 'transform';

                    let scale = 1;
                    let tx = 0;
                    let ty = 0;
                    let startDist = 0;
                    let startScale = 1;
                    let startX = 0;
                    let startY = 0;
                    let startTx = 0;
                    let startTy = 0;
                    let lastTap = 0;
                    let didGesture = false;

                    function applyTransform(animate) {
                        img.style.transition = animate ? 'transform 0.18s ease-out' : 'none';
                        if (scale <= 1.01) {
                            scale = 1;
                            tx = 0;
                            ty = 0;
                            img.style.position = '';
                            img.style.zIndex = '';
                        } else {
                            // Keep zoomed image above modal siblings but below #discswitch-lightbox-header (9010)
                            if (getComputedStyle(img).position === 'static') {
                                img.style.position = 'relative';
                            }
                            img.style.zIndex = '9002';
                            const rect = img.getBoundingClientRect();
                            const baseW = rect.width / Math.max(scale, 0.01) || window.innerWidth;
                            const baseH = rect.height / Math.max(scale, 0.01) || window.innerHeight * 0.5;
                            const maxPanX = Math.max(60, (baseW * scale - window.innerWidth * 0.6) / 2 + 40);
                            const maxPanY = Math.max(60, (baseH * scale - window.innerHeight * 0.5) / 2 + 40);
                            tx = Math.max(-maxPanX, Math.min(maxPanX, tx));
                            ty = Math.max(-maxPanY, Math.min(maxPanY, ty));
                        }
                        img.style.transform = 'translate3d(' + tx + 'px,' + ty + 'px,0) scale(' + scale + ')';
                    }

                    function getDist(t1, t2) {
                        return Math.hypot(t1.clientX - t2.clientX, t1.clientY - t2.clientY);
                    }

                    function onStart(e) {
                        if (e.target && e.target.closest && e.target.closest('#discswitch-lightbox-header')) return;
                        if (e.touches.length === 2) {
                            e.preventDefault();
                            e.stopPropagation();
                            didGesture = true;
                            lastZoomGestureAt = Date.now();
                            startDist = getDist(e.touches[0], e.touches[1]);
                            startScale = scale;
                        } else if (e.touches.length === 1) {
                            didGesture = false;
                            const now = Date.now();
                            if (e.target === img && now - lastTap < 280) {
                                e.preventDefault();
                                e.stopPropagation();
                                didGesture = true;
                                lastZoomGestureAt = Date.now();
                                scale = scale > 1.2 ? 1 : 2.4;
                                if (scale === 1) { tx = 0; ty = 0; }
                                applyTransform(true);
                                lastTap = 0;
                                return;
                            }
                            lastTap = e.target === img ? now : 0;
                            if (scale > 1.01) {
                                startX = e.touches[0].clientX;
                                startY = e.touches[0].clientY;
                                startTx = tx;
                                startTy = ty;
                            }
                        }
                    }

                    function onMove(e) {
                        if (e.target && e.target.closest && e.target.closest('#discswitch-lightbox-header')) return;
                        if (e.touches.length === 2 && startDist > 0) {
                            e.preventDefault();
                            e.stopPropagation();
                            didGesture = true;
                            lastZoomGestureAt = Date.now();
                            const dist = getDist(e.touches[0], e.touches[1]);
                            scale = Math.max(1, Math.min(4.5, startScale * (dist / startDist)));
                            applyTransform(false);
                        } else if (e.touches.length === 1 && scale > 1.01) {
                            const dx = e.touches[0].clientX - startX;
                            const dy = e.touches[0].clientY - startY;
                            if (Math.abs(dx) > 3 || Math.abs(dy) > 3) {
                                e.preventDefault();
                                e.stopPropagation();
                                didGesture = true;
                                lastZoomGestureAt = Date.now();
                                tx = startTx + dx;
                                ty = startTy + dy;
                                applyTransform(false);
                            }
                        }
                    }

                    function onEnd(e) {
                        if (didGesture) {
                            lastZoomGestureAt = Date.now();
                        }
                        if (e.touches.length < 2) {
                            startDist = 0;
                        }
                        if (scale <= 1.03) {
                            scale = 1;
                            tx = 0;
                            ty = 0;
                            applyTransform(true);
                        }
                    }

                    function onClick(e) {
                        if (e.target && e.target.closest && e.target.closest('#discswitch-lightbox-header')) return;
                        // Swallow stray backdrop click right after pinching/panning or while zoomed in
                        if (Date.now() - lastZoomGestureAt < 380 || scale > 1.05) {
                            e.preventDefault();
                            e.stopPropagation();
                        }
                    }

                    zoomHandlers = { start: onStart, move: onMove, end: onEnd, click: onClick };
                    activeModal.addEventListener('touchstart', onStart, { capture: true, passive: false });
                    activeModal.addEventListener('touchmove', onMove, { capture: true, passive: false });
                    activeModal.addEventListener('touchend', onEnd, { capture: true, passive: true });
                    activeModal.addEventListener('click', onClick, true);
                }

                function stopLightboxTimers() {
                    if (lightboxOpenPollTimer) {
                        clearInterval(lightboxOpenPollTimer);
                        lightboxOpenPollTimer = null;
                    }
                    if (lightboxWatchTimer) {
                        clearInterval(lightboxWatchTimer);
                        lightboxWatchTimer = null;
                    }
                }

                function removeLightboxHeader() {
                    stopLightboxTimers();
                    resetZoomedImage();
                    const existing = document.getElementById('discswitch-lightbox-header');
                    if (existing) existing.remove();
                    document.querySelectorAll('.discswitch-lightbox-orig-hidden').forEach(function(el) {
                        el.classList.remove('discswitch-lightbox-orig-hidden');
                    });
                    document.body.classList.remove('discswitch-lightbox-open');
                }

                function findActiveLightboxLayer() {
                    const layers = document.querySelectorAll('[class*="layerContainer_"]');
                    for (let i = layers.length - 1; i >= 0; i--) {
                        const layer = layers[i];
                        if (!layer.childElementCount) continue;
                        if (layer.querySelector('[id^="popout_"]')) continue;
                        const style = getComputedStyle(layer);
                        if (style.display === 'none' || style.visibility === 'hidden') continue;
                        const hasClose = !!layer.querySelector('[aria-label*="關閉"], [aria-label*="Close"], [class*="closeButton_"]');
                        if (!hasClose) continue;
                        // Must contain either a fullscreen backdrop OR a large media image/video
                        const backdrop = layer.querySelector('[class*="backdrop_"], [class*="scrim_"]');
                        let hasLargeMedia = !!layer.querySelector('video');
                        if (!hasLargeMedia) {
                            const imgs = layer.querySelectorAll('img');
                            for (let k = 0; k < imgs.length; k++) {
                                const im = imgs[k];
                                if (im.src && im.src.indexOf('/avatars/') !== -1) continue;
                                const r = im.getBoundingClientRect();
                                if (r.width >= 80 && r.height >= 80) {
                                    hasLargeMedia = true;
                                    break;
                                }
                            }
                        }
                        if (hasLargeMedia || (backdrop && backdrop.getBoundingClientRect().height >= window.innerHeight * 0.5)) {
                            return layer;
                        }
                    }
                    return null;
                }

                function cleanBadgeText(badgeEl) {
                    if (!badgeEl) return '';
                    const clone = badgeEl.cloneNode(true);
                    clone.querySelectorAll('svg, [aria-hidden="true"], [class*="hiddenVisually_"]').forEach(function(n) { n.remove(); });
                    let txt = (clone.textContent || '').replace(/[✓\s]+/g, ' ').trim();
                    if (txt.indexOf('應用') !== -1) return '應用';
                    if (/\bAPP\b/i.test(txt)) return 'APP';
                    if (/\bBOT\b/i.test(txt)) return 'BOT';
                    return txt.slice(0, 8);
                }

                function cleanTimeText(timeEl) {
                    if (!timeEl) return '';
                    const clone = timeEl.cloneNode(true);
                    clone.querySelectorAll('[class*="hiddenVisually_"]').forEach(function(n) { n.remove(); });
                    let txt = (clone.textContent || '').replace(/^[\s—–-]+/, '').trim();
                    // Avoid duplicate full date appended to short time (e.g. "凌晨1:472026年12月31日...")
                    const shortMatch = txt.match(/^((?:上午|下午|凌晨|早上|中午|晚上)?\s*\d{1,2}:\d{2}(?:\s*[AP]M)?)/i);
                    if (shortMatch) return shortMatch[1].trim();
                    return txt.split(/\n/)[0].trim().slice(0, 24);
                }

                function fixImageLightboxLayout() {
                    if (!document.body.classList.contains('discswitch-mobile-enabled') || window.innerWidth > 820) {
                        removeLightboxHeader();
                        return false;
                    }
                    const activeModal = findActiveLightboxLayer();
                    if (!activeModal) {
                        removeLightboxHeader();
                        return false;
                    }
                    document.body.classList.add('discswitch-lightbox-open');

                    const closeBtn = activeModal.querySelector('[aria-label*="關閉"], [aria-label*="Close"], [class*="closeButton_"]');
                    const badgeEl = activeModal.querySelector('[class*="botTag_"]');
                    const timeEl = activeModal.querySelector('time, [class*="timestamp_"]');
                    const avatarImg = activeModal.querySelector('img[src*="/avatars/"], img[class*="avatar_"]');

                    let authorName = '';
                    const explicitName = activeModal.querySelector('[class*="username_"], [class*="authorName_"]');
                    if (explicitName && explicitName.textContent) {
                        authorName = explicitName.textContent.trim();
                    } else if (badgeEl && badgeEl.parentElement) {
                        const clone = badgeEl.parentElement.cloneNode(true);
                        clone.querySelectorAll('[class*="botTag_"], time, [class*="timestamp_"], svg, [class*="hiddenVisually_"]').forEach(function(n) { n.remove(); });
                        authorName = (clone.textContent || '').trim();
                    }

                    const badgeText = cleanBadgeText(badgeEl);
                    const timeText = cleanTimeText(timeEl);
                    const avatarSrc = avatarImg ? avatarImg.src : '';

                    // Find the largest preview image for both pinch-to-zoom and Open Original button
                    let previewImg = null;
                    let mediaUrl = '';
                    let bestArea = 0;
                    activeModal.querySelectorAll('img').forEach(function(img) {
                        if (img === avatarImg) return;
                        if (img.src && img.src.indexOf('/avatars/') !== -1) return;
                        const r = img.getBoundingClientRect();
                        const area = r.width * r.height;
                        if (area > bestArea) {
                            bestArea = area;
                            previewImg = img;
                            mediaUrl = img.src;
                        }
                    });

                    if (previewImg) {
                        attachLightboxZoom(activeModal, previewImg);
                    }

                    // Hide Discord's broken overflowing desktop top bar (keep in DOM so closeBtn.click() still works)
                    const anchor = badgeEl || timeEl || closeBtn;
                    if (closeBtn && anchor) {
                        const containsLargeMedia = function(el) {
                            const imgs = el.querySelectorAll('img, video');
                            for (let k = 0; k < imgs.length; k++) {
                                const im = imgs[k];
                                if (im === avatarImg) continue;
                                if (im.tagName === 'VIDEO') return true;
                                if (im.src && (im.src.indexOf('attachments') !== -1 || im.src.indexOf('media.discordapp') !== -1)) return true;
                                const mr = im.getBoundingClientRect();
                                if (mr.width >= 100 && mr.height >= 100) return true;
                            }
                            return false;
                        };
                        let bar = closeBtn.parentElement;
                        while (bar && bar !== activeModal && !bar.contains(anchor)) {
                            bar = bar.parentElement;
                        }
                        while (bar && bar.parentElement && bar.parentElement !== activeModal && bar.parentElement !== document.body && !containsLargeMedia(bar.parentElement)) {
                            bar = bar.parentElement;
                        }
                        if (bar && bar !== activeModal && bar !== document.body && !containsLargeMedia(bar)) {
                            bar.classList.add('discswitch-lightbox-orig-hidden');
                        } else if (closeBtn.parentElement && closeBtn.parentElement !== activeModal && !containsLargeMedia(closeBtn.parentElement)) {
                            closeBtn.parentElement.classList.add('discswitch-lightbox-orig-hidden');
                        }
                    }

                    // Render our clean, zero-overflow mobile header bar
                    let header = document.getElementById('discswitch-lightbox-header');
                    if (!header) {
                        header = document.createElement('div');
                        header.id = 'discswitch-lightbox-header';
                        document.body.appendChild(header);
                    }
                    const sig = [authorName, badgeText, timeText, avatarSrc, mediaUrl].join('|');
                    if (header.dataset.dslhSig !== sig) {
                        header.dataset.dslhSig = sig;
                        header.innerHTML = '';

                        const closeUi = document.createElement('button');
                        closeUi.className = 'dslh-btn';
                        closeUi.type = 'button';
                        closeUi.setAttribute('aria-label', '關閉圖片預覽');
                        closeUi.textContent = '✕';
                        closeUi.addEventListener('click', function(e) {
                            e.preventDefault();
                            e.stopPropagation();
                            const curModal = findActiveLightboxLayer() || activeModal;
                            const realClose = curModal ? curModal.querySelector('[aria-label*="關閉"], [aria-label*="Close"], [class*="closeButton_"]') : null;
                            if (realClose) realClose.click();
                            sendEscape();
                            const bd = curModal ? curModal.querySelector('[class*="backdrop_"], [class*="scrim_"]') : null;
                            if (bd) bd.click();
                            removeLightboxHeader();
                        });
                        header.appendChild(closeUi);

                        if (avatarSrc) {
                            const av = document.createElement('img');
                            av.className = 'dslh-avatar';
                            av.src = avatarSrc;
                            av.alt = '';
                            header.appendChild(av);
                        }

                        const info = document.createElement('div');
                        info.className = 'dslh-info';
                        const topRow = document.createElement('div');
                        topRow.className = 'dslh-top';

                        if (authorName) {
                            const nameEl = document.createElement('span');
                            nameEl.className = 'dslh-name';
                            nameEl.textContent = authorName;
                            topRow.appendChild(nameEl);
                        }
                        if (badgeText) {
                            const bEl = document.createElement('span');
                            bEl.className = 'dslh-badge';
                            bEl.textContent = '✓ ' + badgeText;
                            topRow.appendChild(bEl);
                        }
                        if (topRow.childElementCount > 0) {
                            info.appendChild(topRow);
                        }
                        if (timeText) {
                            const tEl = document.createElement('div');
                            tEl.className = 'dslh-time';
                            tEl.textContent = timeText;
                            info.appendChild(tEl);
                        }
                        header.appendChild(info);

                        if (mediaUrl) {
                            const openBtn = document.createElement('button');
                            openBtn.className = 'dslh-btn';
                            openBtn.type = 'button';
                            openBtn.setAttribute('aria-label', '開啟原圖');
                            openBtn.textContent = '↗';
                            openBtn.addEventListener('click', function(e) {
                                e.preventDefault();
                                e.stopPropagation();
                                window.open(mediaUrl, '_blank');
                            });
                            header.appendChild(openBtn);
                        }
                    }

                    // Lightweight self-stopping watcher while lightbox is open so closing by ANY means removes the bar immediately
                    if (!lightboxWatchTimer) {
                        lightboxWatchTimer = setInterval(function() {
                            if (!findActiveLightboxLayer()) {
                                removeLightboxHeader();
                            }
                        }, 180);
                    }
                    return true;
                }

                function startLightboxOpenWatch() {
                    if (lightboxOpenPollTimer) {
                        clearInterval(lightboxOpenPollTimer);
                        lightboxOpenPollTimer = null;
                    }
                    let ticks = 0;
                    lightboxOpenPollTimer = setInterval(function() {
                        ticks++;
                        const found = fixImageLightboxLayout();
                        // Keep polling briefly after mount so lazy-loaded image/metadata populates cleanly
                        if (found && ticks >= 18) {
                            clearInterval(lightboxOpenPollTimer);
                            lightboxOpenPollTimer = null;
                        } else if (ticks >= 45) {
                            clearInterval(lightboxOpenPollTimer);
                            lightboxOpenPollTimer = null;
                        }
                    }, 40);
                }

                // Trigger fast lightbox detection after clicking an image or close watcher when tapping inside open lightbox
                document.addEventListener('click', function(e) {
                    const t = e.target;
                    if (!t) return;
                    if (t.closest && t.closest('#discswitch-lightbox-header')) return;
                    if (t.tagName === 'IMG' || (t.closest && t.closest('a[href*="discordapp"], [class*="imageWrapper_"], [class*="clickableWrapper_"]'))) {
                        if (!document.body.classList.contains('discswitch-lightbox-open')) {
                            startLightboxOpenWatch();
                        }
                    } else if (document.body.classList.contains('discswitch-lightbox-open')) {
                        setTimeout(fixImageLightboxLayout, 80);
                    }
                }, true);

                let bootstrapTimer = null;
                function scheduleEditorBootstrap() {
                    if (bootstrapTimer) {
                        clearInterval(bootstrapTimer);
                        bootstrapTimer = null;
                    }
                    let attempts = 0;
                    const maxAttempts = 60; // up to 12s on cold start, stops immediately once mounted
                    const tick = function() {
                        attempts++;
                        ensureControls();
                        ensureSearchCloseButton();
                        fixImageLightboxLayout();
                        const hasSendBtn = !!document.getElementById('discswitch-send-btn');
                        if (hasSendBtn) {
                            updateSendButtonState();
                            clearInterval(bootstrapTimer);
                            bootstrapTimer = null;
                            // Re-check after Discord hydrates saved drafts from localStorage
                            setTimeout(updateSendButtonState, 300);
                            setTimeout(updateSendButtonState, 900);
                            setTimeout(updateSendButtonState, 2000);
                        } else if (attempts >= maxAttempts) {
                            clearInterval(bootstrapTimer);
                            bootstrapTimer = null;
                        }
                    };
                    tick();
                    if (!document.getElementById('discswitch-send-btn')) {
                        bootstrapTimer = setInterval(tick, 200);
                    }
                }

                const syncAfterRoute = function() {
                    scheduleEditorBootstrap();
                };

                window.__discSwitchSyncUi = function() {
                    ensureViewport();
                    ensureStyle();
                    document.body.classList.add('discswitch-mobile-enabled');
                    syncAfterRoute();
                };

                window.__discSwitchSyncUi();
                window.addEventListener('resize', ensureControls, { passive: true });
                window.addEventListener('popstate', syncAfterRoute);

                if (!history.__discSwitchPatched) {
                    const origPush = history.pushState;
                    const origReplace = history.replaceState;
                    history.pushState = function() {
                        const r = origPush.apply(this, arguments);
                        syncAfterRoute();
                        return r;
                    };
                    history.replaceState = function() {
                        const r = origReplace.apply(this, arguments);
                        syncAfterRoute();
                        return r;
                    };
                    history.__discSwitchPatched = true;
                }
            })();
        """.trimIndent()
    }

    /**
     * Queries the current Discord WebView for channel title, URL, and editor readiness.
     */
    fun buildChannelStatusScript(): String = """
        (function() {
            try {
                const url = window.location.href || '';
                const path = window.location.pathname || '';
                const isLogin = path.startsWith('/login') || path.startsWith('/register');
                const editor = document.querySelector('[class*="channelTextArea_"] [role="textbox"][contenteditable="true"]');
                const hasEditor = !!editor;
                const isDomReady = document.readyState !== 'loading';
                let title = (document.title || '')
                    .replace(/^\(\d+\+?\)\s*/, '')
                    .replace(/\s*[-–|]\s*Discord\s*$/i, '')
                    .trim();
                if (!title || title.toLowerCase() === 'discord') {
                    const h1 = document.querySelector('[class*="chat_"] h1[class*="title_"], main h1[class*="title_"]');
                    if (h1 && h1.textContent) {
                        title = h1.textContent.trim();
                    } else {
                        title = '';
                    }
                }
                return JSON.stringify({
                    ready: isDomReady && hasEditor,
                    hasEditor: hasEditor,
                    isLogin: isLogin,
                    channelLabel: title,
                    url: url
                });
            } catch (e) {
                return JSON.stringify({
                    ready: false,
                    hasEditor: false,
                    isLogin: false,
                    channelLabel: '',
                    url: ''
                });
            }
        })();
    """.trimIndent()

    /**
     * Focuses Discord's Slate.js chat editor and selects all existing contents so Slate
     * registers an active selection before text insertion.
     */
    fun buildFocusEditorScript(): String = """
        (function() {
            try {
                const editor = document.querySelector('[class*="channelTextArea_"] [role="textbox"][contenteditable="true"]');
                if (!editor) return 'NO_EDITOR';
                window.__discSwitchLastEditorTap = Date.now();
                editor.focus();
                const sel = window.getSelection();
                if (sel) {
                    const range = document.createRange();
                    range.selectNodeContents(editor);
                    sel.removeAllRanges();
                    sel.addRange(range);
                }
                return 'FOCUSED';
            } catch (e) {
                return 'ERROR';
            }
        })();
    """.trimIndent()

    /**
     * Inserts text into Discord's Slate.js chat editor via a synthetic ClipboardEvent('paste')
     * so Slate updates its internal React state and clears the placeholder, with execCommand fallback.
     */
    fun buildInsertTextScript(text: String): String {
        val quoted = org.json.JSONObject.quote(text)
        return """
            (function() {
                try {
                    const msg = $quoted;
                    const editor = document.querySelector('[class*="channelTextArea_"] [role="textbox"][contenteditable="true"]');
                    if (!editor) return 'NO_EDITOR';
                    window.__discSwitchLastEditorTap = Date.now();
                    editor.focus();
                    const sel = window.getSelection();
                    if (sel && sel.rangeCount === 0) {
                        const range = document.createRange();
                        range.selectNodeContents(editor);
                        sel.addRange(range);
                    }
                    let handled = false;
                    try {
                        const dt = new DataTransfer();
                        dt.setData('text/plain', msg);
                        const pasteEv = new ClipboardEvent('paste', {
                            clipboardData: dt,
                            bubbles: true,
                            cancelable: true
                        });
                        editor.dispatchEvent(pasteEv);
                        handled = pasteEv.defaultPrevented;
                    } catch (_) {
                        handled = false;
                    }
                    const currentClean = (editor.textContent || '').replace(/[\u200B-\u200D\uFEFF]/g, '');
                    if (!handled && (msg.length > 0 && currentClean.length === 0)) {
                        try {
                            document.execCommand('insertText', false, msg);
                        } catch (_) {}
                    }
                    return 'OK';
                } catch (e) {
                    return 'ERROR';
                }
            })();
        """.trimIndent()
    }
}
