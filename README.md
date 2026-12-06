# 🟠 Postilla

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
- **Nostr Marketplace:** publish and manage NIP-99 listings (kind 30402), search for products and services, save favourites, react and Zap. Discussions use NIP-22 (kind 1111), including nested replies linked to the original listing.
- **Stories:** temporary photo and video posts in the MiaLuna-compatible kind 1418 format, with text overlays and cards linking to shared posts. Stories and notes can be privately shared with selected contacts through NIP-17; delivery is confirmed against the recipient's published kind-10050 inbox relays. Optional private view receipts use kind 1417. When replying to a Story, playback pauses while writing and until relay delivery is confirmed, and the reply composer remains visible above the Android keyboard. If no relay confirms delivery, Postilla reports the failure and keeps the reply available for retry.
- **Translation choices:** on-device translation based on Firefox Translation/Bergamot, with optional DeepL integration.
- **Android system notifications:** an optional persistent foreground service connects directly to configured Nostr relays and posts alerts in the Android notification shade — no Firebase Cloud Messaging or external push gateway. It covers mentions, replies and comments (including NIP-22), reactions, reposts, zaps, direct messages and selected NIP-29 groups. NIP-17 alerts use the account's published kind-10050 DM inbox relay list. Sender details can be shown when local decryption or compatible silent NIP-55 remote decryption is available; otherwise Postilla falls back to a generic alert. Private-message text is never shown in notification previews. Android permissions, network and relay availability, battery restrictions or an explicit force-stop can interrupt delivery.
- **A more independent Android runtime:** Firefox Translation/Bergamot runs on-device without sending text to a translation server. DeepL is optional and remote.

These are product and implementation differences, not a claim that Postilla is universally better than Wisp or Dark Wisp. The projects share a technical lineage and continue to evolve independently.

## Features

- Nostr feeds, profiles, hashtag discovery, search, threads, long-form articles, polls, rich media and NIP-29 group chats.
- Publishing, replies, reposts, reactions, bookmarks and drafts.
- NIP-17 encrypted messaging, legacy NIP-04 compatibility, supported media attachments and optional translation.
- Stories, a NIP-99 Marketplace and Lightning through Breez SDK Spark or Nostr Wallet Connect (NIP-47).
- Multiple accounts, local or remote signing, relay preferences, privacy controls and optional Tor routing.
- NIP-53 live activities.

## Protocols and limitations

Nostr support includes NIP-01, 02, 04, 05, 09, 10, 11, 13, 17, 18, 19, 22, 23, 25, 29, 30, 37, 42, 44, 47, 51, 53, 55, 57, 65, 68, 69, 71, 78, 88 and 99, plus Blossom media servers and BOLT-11 invoices. NIP-22 addressable-root discussions support nested replies, including Marketplace listing threads. Background NIP-17 notifications require the account's published kind-10050 inbox relay list; identifying the sender also requires local decryption or a remote signer that supports silent NIP-44 decryption. When that is unavailable, Postilla can still display a generic DM alert. All background delivery remains dependent on relay reachability, Android notification permission and battery/background restrictions. Event history and delivery depend on the relays used by each account and by other participants.

## Screenshots

<table align="center">
  <tr>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/01-home-feed.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/01-home-feed.jpg" alt="Postilla home feed" width="240"></a>
    </td>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/02-profile.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/02-profile.jpg" alt="Postilla profile" width="240"></a>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/03-marketplace.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/03-marketplace.jpg" alt="Postilla Nostr Marketplace" width="240"></a>
    </td>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/04-notifications.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/04-notifications.jpg" alt="Postilla notifications" width="240"></a>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/05-chat.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/05-chat.jpg" alt="Postilla private chat" width="240"></a>
    </td>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/06-wallet.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/06-wallet.jpg" alt="Postilla Lightning wallet" width="240"></a>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/07-settings.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/07-settings.jpg" alt="Postilla settings" width="240"></a>
    </td>
    <td align="center" width="50%">
      <a href="fastlane/metadata/android/en-US/images/zapstore/08-translations.jpg"><img src="fastlane/metadata/android/en-US/images/zapstore/08-translations.jpg" alt="Postilla translations" width="240"></a>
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

Requirements: JDK 17 and Android SDK 37 (the project's compile SDK).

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
- **Marketplace Nostr:** pubblicazione e gestione di annunci NIP-99 (kind 30402), ricerca di prodotti e servizi, preferiti, reazioni e Zap. Le discussioni usano NIP-22 (kind 1111) e supportano risposte annidate collegate all'annuncio originale.
- **Storie:** foto e video temporanei nel formato kind 1418 compatibile con MiaLuna, con sovrapposizioni di testo e schede che rimandano ai post condivisi. Storie e note si possono inviare privatamente a contatti selezionati tramite NIP-17; la consegna è confermata dai relay inbox kind 10050 pubblicati dal destinatario. Le ricevute private di visualizzazione sono opzionali (kind 1417). Quando si risponde a una Storia, la riproduzione resta in pausa durante la scrittura e fino alla conferma del relay; il campo di risposta resta visibile sopra la tastiera Android. Se nessun relay conferma la consegna, Postilla segnala l'errore e conserva la risposta per un nuovo tentativo.
- **Traduzione:** Firefox Translation/Bergamot sul dispositivo, con DeepL come servizio opzionale.
- **Notifiche Android di sistema:** un servizio persistente in primo piano si collega direttamente ai relay Nostr e pubblica avvisi nella tendina delle notifiche Android, senza Firebase Cloud Messaging o gateway push esterni. Copre menzioni, risposte e commenti (compreso NIP-22), reazioni, repost, Zap, messaggi privati e gruppi NIP-29 selezionati. Gli avvisi NIP-17 usano la lista personale pubblicata dei relay DM (kind 10050); per mostrare il mittente servono la decifratura locale o un signer remoto compatibile con la decifratura silenziosa NIP-55. Quando non è disponibile, l'avviso resta generico. Il testo dei messaggi privati non compare nelle anteprime. Permessi Android, rete e disponibilità dei relay, restrizioni della batteria o un Force stop possono interrompere la consegna.
- **Runtime Android più indipendente:** Firefox Translation/Bergamot traduce sul dispositivo senza inviare il testo a un server di traduzione. DeepL è opzionale e remoto.

Postilla non sostiene di essere migliore di Wisp o Dark Wisp in ogni ambito: i tre progetti condividono una discendenza tecnica e continuano a evolversi autonomamente.

## Funzionalità e protocolli

Feed, profili, hashtag, ricerca, articoli, sondaggi, post multimediali, messaggi cifrati NIP-17 e compatibilità NIP-04, gruppi NIP-29, Storie, Marketplace NIP-99, wallet Breez SDK Spark, NWC, Zap, account multipli, firma locale o remota, preferenze relay, controlli per la privacy, Tor opzionale e attività live NIP-53.

Protocolli principali: NIP-01, 02, 04, 05, 09, 10, 11, 13, 17, 18, 19, 22, 23, 25, 29, 30, 37, 42, 44, 47, 51, 53, 55, 57, 65, 68, 69, 71, 78, 88 e 99, oltre a Blossom e BOLT-11. Le discussioni NIP-22 su radici indirizzabili, inclusi gli annunci Marketplace, supportano risposte annidate. Le notifiche NIP-17 in background richiedono la lista personale pubblicata dei relay DM (kind 10050); per identificare il mittente serve anche la decifratura locale o un signer remoto compatibile con la decifratura silenziosa NIP-44. In assenza di questa capacità l'avviso può restare generico. La consegna dipende inoltre da relay raggiungibili, permessi Android e restrizioni di batteria o background. Cronologia e consegna dipendono dai relay disponibili.

## Android, compilazione e licenza

Kotlin, Jetpack Compose, Material 3, coroutines/Flow, ObjectBox e WebSocket OkHttp. Android minimo 8.0 (API 26), target SDK 35, compile SDK 37, ABI arm64-v8a. L'application ID di produzione resta `com.isolabellart.darkwispenhanced` per mantenere la continuità degli aggiornamenti firmati della linea Dark Wisp Enhanced; non migra i dati dall'app Dark Wisp originale.

Requisiti: JDK 17 e Android SDK 37 (compile SDK del progetto). Test e build:

```bash
./gradlew testStagingUnitTest
./gradlew assembleDebug
./gradlew assembleStaging
./gradlew assembleRelease
```

Consulta [RELEASE_SIGNING.md](RELEASE_SIGNING.md) e la documentazione in `docs/`. Postilla è distribuita con [licenza MIT](LICENSE).

<p align="center"><strong>Realizzato con cura per l'ecosistema Nostr.</strong></p>
