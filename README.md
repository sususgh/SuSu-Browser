# SuSu Browser

Android-first Chromium-based browser with native Kotlin UI, Android System WebView, Google/Bing search, and a Rust download bridge.

## Architecture
- Native Android UI: Kotlin + AndroidX.
- Rendering: Android System WebView (Chromium-based and updated by the device/provider). This is not a bundled full Chromium source build.
- Search: Google and Bing, switchable from the address bar.
- Downloads: JNI bridge to the shared `susu-download-core` crate from [SUSU-Download-Manager](https://github.com/sususgh/SUSU-Download-Manager), pinned to commit `81795da9abc54bc49f5253d83294d65a70514a8c` while its PR is under review.
- Initial target: Android phones, min SDK 26.

## Build
Requirements: JDK 17, Android SDK/NDK, Rust stable, and cargo-ndk.

```bash
cargo install cargo-ndk
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o app/src/main/jniLibs build --manifest-path native/Cargo.toml --release
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## First milestone
The starter implementation provides WebView navigation, Google/Bing search switching, and a direct HTTP(S) download flow that asks the user where to save the file and invokes the shared Rust engine.

Not yet implemented: authenticated downloads carrying WebView cookies, persistent pause/resume/cancel, background download notifications, tab management/persistence, content sniffing, media playlist handling, BT, sync, and production signing. These are not considered complete until implemented and tested.

## Security
- HTTPS certificate errors are not bypassed.
- No JavaScript bridge is exposed to page content.
- Downloads stage in app cache and are copied to the user-selected document URI only after the Rust engine succeeds.
- Never commit signing keys, API keys, or keystore passwords.
