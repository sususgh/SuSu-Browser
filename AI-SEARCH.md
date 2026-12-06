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


## Stage 2: Connect an AI model and research multiple sources

Open **AI → Configure AI model interface** and enter an OpenAI-compatible API base URL and model name:

- DeepSeek: use an HTTPS API base URL such as `https://api.deepseek.com`, the model name enabled for your account, and your API key.
- Ollama on a trusted LAN: use `http://192.168.x.x:11434/v1` and the exact installed model name; the API key can be empty. The phone and computer must be on the same LAN, and Ollama must listen on the LAN interface. HTTP is accepted only for private IPv4 addresses by the model client.
- Other OpenAI-compatible services: use HTTPS and a base URL ending in the provider's API prefix (commonly `/v1`).

The API key is encrypted with an AES-GCM key held by Android Keystore. It is not written to the project files or sent to the search provider. Model requests use the configured endpoint only.

Choose **AI → AI research: search and synthesize**. The browser searches through the configured SearXNG instance, then attempts to read up to three HTTPS result pages. Each fetch is limited to 1 MB and each extracted text to 3,000 characters. Local/private destinations and redirects are rejected. The model receives the page excerpts, search query, and numbered source links. Failed page reads fall back to the search snippet and are labelled as such in the prompt.

Choose **AI → Analyze current page** to send up to 18,000 characters of visible text from the current WebView page to the configured model. This happens only after the user explicitly selects the action.

**Privacy/security note:** The app manifest permits cleartext traffic to support user-configured LAN Ollama endpoints; the model client itself restricts HTTP model URLs to private IPv4 ranges. Public model endpoints must use HTTPS. The browser's normal WebView can still navigate to HTTP sites, so avoid untrusted networks and do not enter sensitive data into untrusted pages.

**Limitations:** This is bounded page reading, not a full crawler. It reads at most three pages per research run, does not execute page JavaScript, and may not extract content from sites that require login, block automated clients, or render their content dynamically. Source citations identify the pages supplied to the model; the model's claims still need human verification.
