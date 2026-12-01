# Translation providers

Postilla exposes two selectable translation providers from **Settings → Translations**.

## Mozilla / Firefox Translations (Bergamot)

Postilla integrates the Android SDK **Foxlet Translate 0.5.0**, which wraps the Bergamot engine used by Firefox Translations and downloads the official Mozilla translation models.

- Upstream project: https://github.com/yinvoke/foxlet-translate
- Pinned release: https://github.com/yinvoke/foxlet-translate/releases/tag/v0.5.0
- AAR: `foxlet-v0.5.0.aar`
- SHA-256: `5dbb384907d69c2aba129fd15dba30dda94ede0fa556dc6a167d041ee479ec0e`
- Runtime ABI: `arm64-v8a`
- Runtime requirement: Android 9 / API 28 or later. Postilla retains its lower app minSdk, but does not load this engine below API 28.
- Model files are downloaded on demand from Mozilla's Firefox Settings attachment host, checked against the size and SHA-256 values in the model catalog, and stored in app-private storage.
- Translation inference runs locally. Text being translated is not sent to Mozilla or to a translation server. Network access is used only to download model files.
- The source language is selected by the user. DeepL continues to detect the source language automatically.

The Foxlet project identifies its original wrapper code as MIT, Bergamot translator components as MPL-2.0, and Mozilla model weights as MPL-2.0. Its AAR carries third-party license material and source references under `io/github/yinvoker/foxlet/licenses/`. Preserve those notices and the corresponding source availability when redistributing the APK. The Foxlet project is independent and is not an official Mozilla product or an endorsement by Mozilla.

## DeepL

DeepL remains an optional online provider. The user supplies and stores their own API key locally. Translation text is sent to DeepL only when the user explicitly requests a translation while DeepL is selected.

## Selection and storage

- The selected provider and target language are stored in Postilla preferences.
- Mozilla also stores a source-language choice; the default is English.
- Mozilla models are stored under the application's private no-backup directory and can be removed from the Translations settings screen.
- DeepL credentials remain in the existing secure key store.
- The original Nostr event or DM is never modified by translation.
