# SuSu Browser

Android-first Chromium-based browser with native Kotlin UI, Android System WebView, Google/Bing search, a Rust download bridge, and built-in privacy protection.

## Architecture
- Native Android UI: Kotlin + AndroidX.
- Rendering: Android System WebView (Chromium-based and updated by the device/provider). This is not a bundled full Chromium source build.
- Search: Google and Bing, switchable from the address bar.
- Downloads: JNI bridge to the shared `susu-download-core` crate from [SUSU-Download-Manager](https://github.com/sususgh/SUSU-Download-Manager), pinned to commit `81795da9abc54bc49f5253d83294d65a70514a8c` while its PR is under review.
- Protection: on-device domain filtering using the domain-rule subset of the open-source [AdGuard DNS filter](https://github.com/AdguardTeam/AdGuardSDNSFilter) plus the [URLhaus hostfile](https://urlhaus.abuse.ch/). Rules are cached locally and can be refreshed from the shield menu.
- Browser safety: Android WebView Safe Browsing is enabled; TLS certificate errors are always cancelled; mixed content and third-party cookies are disabled.
- Initial target: Android phones, min SDK 26.

## Protection scope and privacy
- Blocks matching ad/tracker/malware domains for WebView navigations and subresource requests.
- Supports domain-wide AdGuard DNS rules, exception rules, and hosts-file entries. Cosmetic hiding and arbitrary scriptlet rules are deliberately not claimed as supported.
- Safe Browsing checks known unsafe URLs; URLhaus adds a second threat-domain source. Neither source guarantees detection of every malicious site.
- Filter downloads are processed and cached on-device. This module does not upload browsing history or page contents.
- HTTPS is protected by normal certificate validation and Safe Browsing. The browser does **not** decrypt HTTPS traffic, install a user CA, or perform man-in-the-middle inspection.
- The shield menu toggles blocking, refreshes lists, shows session block counts, and clears history/cache/cookies.
- Domain-level filtering cannot remove first-party ads served from the same host as page content and may occasionally break a site.

## Build
Requirements: JDK 17, Android SDK/NDK, Rust stable, and cargo-ndk.

```bash
cargo install cargo-ndk
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
(cd native && cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../app/src/main/jniLibs build --release)
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## First milestone
The starter implementation provides WebView navigation, Google/Bing search, direct HTTP(S) downloads, and first-pass ad/tracker/threat domain filtering with Safe Browsing and strict TLS error handling.

Not yet implemented: authenticated downloads carrying WebView cookies, persistent pause/resume/cancel, background notifications, tab management/persistence, content sniffing, media playlist handling, BT, sync, full cosmetic/scriptlet ad filtering, per-site allowlists, production signing, and real-device security validation.



### AI model and multi-source research

Configure an OpenAI-compatible model endpoint in **AI → Configure AI model interface**. DeepSeek uses HTTPS; Ollama can be reached over a trusted private LAN using its `/v1` endpoint (HTTP is limited by the model client to private IPv4 addresses). API keys are encrypted with Android Keystore. AI research reads up to three HTTPS search-result pages with strict size limits and asks the configured model to synthesize evidence with numbered source links. See [AI-SEARCH.md](AI-SEARCH.md) for setup and security details.

## AI-friendly web search (0.2.0 development)

The browser now includes an **AI** toolbar action with:
- Configurable SearXNG JSON search. Bring your own trusted HTTPS SearXNG instance; no paid search API or hard-coded third-party endpoint is used.
- Search results with titles, snippets, and original source URLs; selecting a result opens it in the existing protected WebView.
- Current-page extraction into Markdown with title, canonical page URL, and up to 24,000 characters of visible page text.
- One-tap clipboard export and Android share-sheet handoff to DeepSeek or another AI client.

### Configure

1. Deploy or choose a SearXNG instance that you trust and enable its JSON search format.
2. In SuSu Browser, tap **AI → Configure search service** and enter its HTTPS base URL.
3. Tap **AI → AI web search** to search. Select a result to open it.
4. Tap **AI → Extract current page for AI** to copy/share the page context.

The browser does not silently upload browsing history or page contents to an AI provider. Search queries are sent only to the SearXNG instance explicitly configured by the user. Page extraction runs in the current WebView and is exported only after the user requests it.

This milestone provides AI-ready retrieval and context export; it does not yet invoke a model automatically or provide a hosted search backend. A local or self-hosted model can consume the exported Markdown.

## Security
- HTTPS certificate errors are never bypassed.
- No JavaScript bridge or TLS interception is used.
- No user-installed root CA is required.
- Never commit signing keys, API keys, or keystore passwords.
