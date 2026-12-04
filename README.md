# Postilla

<p align="center"><strong>A place for things worth sharing.</strong></p>

<p align="center">An independent, open-source Android client for Nostr — social publishing, private conversations, Stories, Lightning and a Nostr Marketplace.</p>

<p align="center">
  <a href="https://github.com/isolabellart/postilla-android">Source</a> ·
  <a href="https://github.com/isolabellart/postilla-android/releases">Releases</a> ·
  <a href="https://github.com/barrydeen/wisp">Wisp</a> ·
  <a href="https://github.com/barrydeen/dark-wisp-android">Dark Wisp</a>
</p>

Postilla is an independently maintained downstream project built on **Dark Wisp for Android**, itself descended from **Wisp**. It preserves that Nostr foundation while developing its own interface, product direction and features. It is not an official release of either upstream project.

## How Postilla differs

Wisp and Dark Wisp already provide much of the underlying Nostr functionality: relay-aware networking, encrypted messaging, remote signing, Lightning, feeds and rich media. Postilla builds on that shared work; it does not claim inherited capabilities as original innovations.

Postilla's own focus is the experience around that foundation:

- **A distinct mobile experience:** an editorial visual identity, redesigned navigation and a more integrated set of everyday tools.
- **Nostr Marketplace:** publish and manage NIP-99 listings (kind 30402), discover products and services, save favourites, react, Zap and comment. NIP-22 support is partial: top-level listing comments are supported, but replies to comments are not yet implemented as NIP-22 threads.
- **Stories:** temporary photo and video posts using the MiaLuna-compatible kind 1418 format, with private sharing of Stories and notes through NIP-17.
- **Translation choices:** on-device translation based on Firefox Translation/Bergamot, with optional DeepL integration.
- **Native background notifications:** a dedicated Android service handles supported Nostr activity. Background delivery for NIP-17 gift-wrapped direct messages remains a known limitation.
- **A more independent Android runtime:** no runtime dependency on Google Play Services, Firebase or ML Kit. Translation can run locally without sending text to an external service; DeepL is optional.

These are product and implementation differences, not a claim that Postilla is universally better than Wisp or Dark Wisp. The projects share a technical lineage and continue to evolve independently.

## Features

- Nostr feeds, profiles, hashtag discovery, search, threads, long-form articles, polls and rich media.
- Publishing, replies, reposts, reactions, bookmarks and drafts.
- NIP-17 encrypted messaging, legacy NIP-04 compatibility, supported media attachments and optional translation.
- Stories, a NIP-99 Marketplace and Lightning through Breez SDK Spark or Nostr Wallet Connect (NIP-47).
- Multiple accounts, local or remote signing, relay preferences, privacy controls and optional Tor routing.
- NIP-53 live activities.

## Protocols and limitations

Nostr support includes NIP-01, 02, 04, 05, 09, 10, 11, 13, 17, 18, 19, 23, 25, 30, 37, 42, 44, 47, 51, 53, 55, 57, 65, 68, 69, 71, 78, 88 and 99, plus Blossom media servers and BOLT-11 invoices. Support is not identical for every NIP: NIP-22 listing comments are partial, and NIP-17 background notification delivery is limited. Event history and delivery depend on the relays used by each account and by other participants.

## Screenshots

These are original captures from Postilla's native Android application. The gallery scales them for display; each JPG is kept at its supplied full resolution. Select an image to open it at full size.

<table align="center">
  <tr>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/home.jpg"><img src="docs/screenshots/readme/home.jpg" alt="Postilla home feed in dark theme" width="240"></a><br>
      <strong>Home · Dark</strong><br><sub>Home feed, Stories and the unified section navigation</sub>
    </td>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/marketplace.jpg"><img src="docs/screenshots/readme/marketplace.jpg" alt="Postilla NIP-99 Marketplace in dark theme" width="240"></a><br>
      <strong>Marketplace · Dark</strong><br><sub>Browse NIP-99 listings and seller information</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/chat.jpg"><img src="docs/screenshots/readme/chat.jpg" alt="Postilla private conversations in dark theme" width="240"></a><br>
      <strong>Chat · Dark</strong><br><sub>Private and classic conversations</sub>
    </td>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/notifiche.jpg"><img src="docs/screenshots/readme/notifiche.jpg" alt="Postilla notifications in dark theme" width="240"></a><br>
      <strong>Notifications · Dark</strong><br><sub>Activity, reactions and account notifications</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/wallet.jpg"><img src="docs/screenshots/readme/wallet.jpg" alt="Postilla Lightning wallet in dark theme" width="240"></a><br>
      <strong>Wallet · Dark</strong><br><sub>Lightning balance, payments and transaction activity</sub>
    </td>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/profile-dark.jpg"><img src="docs/screenshots/readme/profile-dark.jpg" alt="Postilla profile in dark theme" width="240"></a><br>
      <strong>Profile · Dark</strong><br><sub>Identity, posts and personal storefront</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/settings-dark.jpg"><img src="docs/screenshots/readme/settings-dark.jpg" alt="Postilla settings in dark theme" width="240"></a><br>
      <strong>Settings · Dark</strong><br><sub>Interface, relays, privacy and app preferences</sub>
    </td>
    <td align="center" width="50%">
      <a href="docs/screenshots/readme/translation-dark.jpg"><img src="docs/screenshots/readme/translation-dark.jpg" alt="Postilla translation settings in dark theme" width="240"></a><br>
      <strong>Translations · Dark</strong><br><sub>On-device translation and language settings</sub>
    </td>
  </tr>
</table>

## Technology and Android

Native Kotlin app using Jetpack Compose, Material 3, coroutines and Flow, an MVVM-oriented architecture, ObjectBox and OkHttp WebSockets.

- Minimum Android: **8.0 (API 26)** · Target SDK: **35** · Compile SDK: **37**
- Native ABI: **arm64-v8a**
- Production application ID: **`com.isolabellart.darkwispenhanced`**

The production application ID and signing identity are retained from the Dark Wisp Enhanced installation line so existing installations of that app line can receive correctly signed Postilla updates. This does not migrate data from the separate upstream Dark Wisp app.

## Build and contribute

Requirements: JDK 17 and Android SDK 35 or later.

```bash
git clone https://github.com/isolabellart/postilla-android.git
cd postilla-android
./gradlew testStagingUnitTest
./gradlew assembleDebug
./gradlew assembleStaging
./gradlew assembleRelease
```

Release signing material is kept outside the repository. See [RELEASE_SIGNING.md](RELEASE_SIGNING.md), [development guide](docs/DEVELOPMENT.md), [branching model](docs/BRANCHING.md), [CI/CD map](docs/CI_CD.md) and [release process](docs/RELEASE_PROCESS.md). Bug reports, testing and focused contributions are welcome; please describe the validation performed and test user-facing changes on a real device when possible.

## Lineage and license

Postilla is an independent fork of [Dark Wisp for Android](https://github.com/barrydeen/dark-wisp-android), itself based on [Wisp](https://github.com/barrydeen/wisp). It is not affiliated with or endorsed by either upstream project. Distributed under the [MIT License](LICENSE).

<p align="center"><strong>Built with care for the Nostr ecosystem.</strong></p>

---

# Postilla — versione italiana

Un client Android indipendente e open source per Nostr, nato sulle fondamenta di **Dark Wisp per Android**, a sua volta derivato da **Wisp**. Postilla conserva questa base tecnica, ma sviluppa una propria interfaccia, una propria direzione e funzionalità aggiuntive. Non è una versione ufficiale dei progetti originali.

## Cosa distingue Postilla

Wisp e Dark Wisp includono già molte delle fondamenta Nostr: routing dei relay, messaggistica cifrata, firma remota, Lightning, feed e contenuti multimediali. Postilla riconosce questo lavoro ereditato e si distingue per ciò che ha costruito attorno a esso:

- **Esperienza mobile:** identità visiva editoriale, navigazione ripensata e strumenti più integrati.
- **Marketplace Nostr:** annunci NIP-99 (kind 30402), ricerca, preferiti, reazioni, Zap e commenti. I commenti NIP-22 sono parziali: sono supportati quelli di primo livello, non le risposte in thread NIP-22.
- **Storie:** foto e video temporanei nel formato kind 1418 compatibile con MiaLuna, condivisibili in privato tramite NIP-17.
- **Traduzione:** Firefox Translation/Bergamot sul dispositivo, con DeepL come servizio opzionale.
- **Notifiche native:** un servizio Android gestisce le attività Nostr supportate; la consegna in background dei messaggi NIP-17 con gift wrap resta limitata.
- **Runtime più indipendente:** nessuna dipendenza runtime da Google Play Services, Firebase o ML Kit.

Postilla non sostiene di essere migliore di Wisp o Dark Wisp in ogni ambito: i tre progetti condividono una discendenza tecnica e continuano a evolversi autonomamente.

## Funzionalità e protocolli

Feed, profili, hashtag, ricerca, articoli, sondaggi, post multimediali, messaggi cifrati NIP-17 e compatibilità NIP-04, Storie, Marketplace NIP-99, wallet Breez SDK Spark, NWC, Zap, account multipli, firma locale o remota, preferenze relay, controlli per la privacy, Tor opzionale e attività live NIP-53.

Protocolli principali: NIP-01, 02, 04, 05, 09, 10, 11, 13, 17, 18, 19, 23, 25, 30, 37, 42, 44, 47, 51, 53, 55, 57, 65, 68, 69, 71, 78, 88 e 99, oltre a Blossom e BOLT-11. Il supporto NIP-22 è parziale e le notifiche in background per i messaggi NIP-17 sono limitate. Cronologia e consegna dipendono dai relay disponibili.

## Android, compilazione e licenza

Kotlin, Jetpack Compose, Material 3, coroutines/Flow, ObjectBox e WebSocket OkHttp. Android minimo 8.0 (API 26), target SDK 35, compile SDK 37, ABI arm64-v8a. L'application ID di produzione resta `com.isolabellart.darkwispenhanced` per mantenere la continuità degli aggiornamenti firmati della linea Dark Wisp Enhanced; non migra i dati dall'app Dark Wisp originale.

Requisiti: JDK 17 e Android SDK 35 o successivo. Test e build:

```bash
./gradlew testStagingUnitTest
./gradlew assembleDebug
./gradlew assembleStaging
./gradlew assembleRelease
```

Consulta [RELEASE_SIGNING.md](RELEASE_SIGNING.md) e la documentazione in `docs/`. Postilla è distribuita con [licenza MIT](LICENSE).

<p align="center"><strong>Realizzato con cura per l'ecosistema Nostr.</strong></p>
