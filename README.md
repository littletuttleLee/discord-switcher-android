# DiscSwitch

An Android multi-account Discord WebView container (`com.discswitch.app`) with a hidden top-edge pull-down account switcher, per-account isolated Chromium profiles, and mobile UI optimizations.

## Current Status

- **Version**: `1.3.5` (`versionCode = 21`)
- **Min / Target / Compile SDK**: `26` / `35` / `35`
- **Core Stack**: Kotlin, AndroidX WebKit (`MULTI_PROFILE`, `WEB_AUTHENTICATION`), Material 3, ViewBinding, Gradle 8.8

## Features

- **Isolated Multi-Account Switching**: Uses `WebViewCompat.setProfile()` so each account keeps separate cookies, `localStorage`, and IndexedDB. Warm WebViews are kept alive (`View.INVISIBLE`) with staggered background preloading (`WebViewPoolManager`).
- **Hidden Top-Edge Pull-Down Switcher**: `TopEdgePullLayout` intercepts downward drags just below the status bar (`paddingTop + 42dp`) to open/close the account switcher drawer without interfering with Android's notification shade.
- **Per-Account Memory & HUD**: Independently remembers each account's last visited `/channels/...` URL and displays a centered account HUD card on app launch and account switch.
- **Discord Web Mobile Optimization** (`DiscordMobileOptimizer.kt`):
  - Single-column responsive login screen with unclipped, centered QR code login (`208×208` white quiet-zone container) and smooth touch scrolling.
  - Collapsible left server+channel drawer overriding Discord's CSS `subgrid` layout, with two-tap active-guild close and auto-close on channel tap.
  - Right-side slide-out Members drawer (`membersWrap_`) synced with toolbar icon color and hidden stuck desktop hover tooltips.
  - Responsive clamped popouts for Pinned Messages, Threads browser (auto-focus suppressed), Search filters, and full-width Search results with injected close (`✕`) button.
  - Dynamic Send (`➤`) ↔ Discord Apps button toggle using native `@JavascriptInterface` (`DiscSwitchBridge.sendEnterKey()`) so sending uses trusted `KEYCODE_ENTER`.
  - Anti-auto-keyboard focus guard for chat input and Threads search input.
  - Android Back button priority chain (`__discSwitchHandleBack`) closes drawers, lightbox, popouts, search results, and thread sidebars before navigating browser history.
  - Custom mobile image lightbox header (`#discswitch-lightbox-header`) showing close button, avatar, sender/bot name, clean `✓ 應用` badge, timestamp, and open-original (`↗`) button, plus full-layer pinch-to-zoom (`1x–4.5x`), panning, and double-tap zoom (`2.4x`) with ancestor overflow unclipping.

## Project Structure

```text
app/src/main/java/com/discswitch/app/
├── MainActivity.kt                  # App shell, insets, Back routing, HUD, dialogs
├── data/
│   ├── DiscordAccount.kt            # Account model & JSON serialization
│   └── AccountRepository.kt         # Persisted accounts, preferences, per-account last channel URL
├── ui/
│   ├── TopEdgePullLayout.kt         # Custom top-edge hidden pull-down gesture container
│   └── AccountAdapter.kt            # Switcher drawer RecyclerView adapter
└── web/
    ├── DiscordMobileOptimizer.kt    # UA spoofing, URL allowlist, injected mobile CSS/JS
    ├── DiscordWebViewFactory.kt     # Multi-Profile WebView setup & DiscSwitchJsBridge
    └── WebViewPoolManager.kt        # Warm WebView pool & staggered background preloading
```

## Build & Test

Ensure `local.properties` points to your Android SDK (`sdk.dir=/path/to/android-sdk`), then run:

```bash
gradle testDebugUnitTest assembleDebug --no-daemon
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Known Platform Notes

- **Passkeys / WebAuthn on Android WebView**: Android OS restricts third-party WebViews from accessing `discord.com` passkeys unless listed in `discord.com/.well-known/assetlinks.json`. Use QR Code login or Authenticator App / 2FA code for initial sign-in; sessions persist per profile afterward.
