# SuSu Browser AI Search

## Design

AI search is an opt-in feature built into the existing Android browser. It reuses the current Android System WebView (Chromium provided by the device), the existing Kotlin application shell, and the existing content blocker. The Rust download JNI module is intentionally unchanged.

## Search provider

The first provider is SearXNG's JSON API. The user must configure a trusted HTTPS instance in the browser. The app does not ship a hard-coded public instance, API key, paid search dependency, or default third-party endpoint.

Request shape:

```http
GET /search?q=<url-encoded-query>&format=json&language=auto&safesearch=0
Accept: application/json
```

The client accepts HTTP(S) result URLs, caps the visible list at 30 entries, applies connection/read timeouts, and reports provider errors to the UI.

## Page-to-AI handoff

The user explicitly chooses **Extract current page for AI**. The browser reads visible page text from the active WebView, captures the document title and current URL, truncates the text to 24,000 characters, and formats it as Markdown. It copies the context to the clipboard and offers the Android share sheet.

No automatic page upload or background browsing-history collection is performed.

## Current limitations

- No automatic LLM invocation yet; the extracted Markdown is handed to the user's chosen AI app.
- No crawler service or SearXNG hosting is bundled. The user configures their own instance.
- Search results are provider output and must be treated as untrusted web content.
- The current extraction captures visible text, not images, tables as structured data, or dynamically loaded content outside the rendered page.
- A later milestone can add a local OpenAI-compatible endpoint (Ollama / DeepSeek) and a bounded fetch queue with per-domain limits.

## Validation

The GitHub Actions Android workflow is the build gate. The change should be considered unverified until the workflow produces a successful APK artifact and the APK is exercised on a physical Android device.
