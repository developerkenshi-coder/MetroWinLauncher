# MetroGram nel launcher (tappa 9)

MetroGram è un client Telegram a sé (`com.metrowin.metrogram`, repository `developerkenshi-coder/MetroGram-Project`, clone in `../MetroGram`). Il launcher ha solo la tile «MetroGram»: spiega cos'è, lo scarica da GitHub **su richiesta**, lo installa, poi lo apre e ne mostra i non letti.

## Cosa fa

- **Tile stock `metrogram`** (`MetroCatalog`, `MiniApps`, `Glyph.MetroGram`: aeroplanino di carta in una riga, non il logo di Telegram).
  - MetroGram **non** installato: apre la pagina informativa (`metrogram/MetroGramActivity`, mini app, `exported=false`).
  - MetroGram installato: la voce è quella dell'app vera (`AppRepository`: la mini app lascia il posto all'app trovata per pacchetto) e la tile la apre. La chiave del numero è `com.metrowin.metrogram`, la stessa della tile di terze parti.
- **Pagina** (`MetroGramScreen`): cos'è, a che serve, cosa offre, API di Telegram, serve un account, download facoltativo da GitHub; sempre visibile il link a `releases/latest` nel browser; poi fonte, nome del file, dimensione e versione **prima** del download; due pulsanti, «Torna indietro» e «Scarica». Stati: controllo, nessuna release (non è un errore), rete assente, limite di GitHub, scaricamento con percentuale e «Annulla», verifica, installazione, errore con «Riprova», già installato («Apri» e, con una release più nuova, «Aggiorna»). Testi nelle 6 lingue in `strings_metrogram.xml`.
- **Logica** (`data/MetroGram.kt`, senza interfaccia, provata dai test): `parse`, `lookup`, `fetch`, `check`, `page`, e `MetroGramFlow`, l'unico download che può girare (continua se la pagina si gira o si lascia).

## Flusso

1. Aprendo la pagina: **una** richiesta a `https://api.github.com/repos/developerkenshi-coder/MetroGram-Project/releases/latest` (nient'altro viene inviato; user agent del launcher come per gli aggiornamenti). Nessuna release (404, o release senza APK e `.sha256`) = «non c'è ancora»; 403/429 = limite di GitHub; rete assente.
2. «Scarica» (mai in automatico): se Android non lascia installare al launcher, spiega e apre `ACTION_MANAGE_UNKNOWN_APP_SOURCES`; al ritorno si preme di nuovo. Altrimenti: `MetroGram-<versione>.apk.sha256`, poi l'APK in `cacheDir/metrogram/` (con `Http.download`, `.part` e rinomina), avanzamento, annulla.
3. Controlli prima di installare, **in quest'ordine** (`MetroGram.check`): sha256 del file = quello del `.sha256` della release; il pacchetto dentro l'APK è `com.metrowin.metrogram` (e Android riesce a leggerlo e a verificarne la firma: `getPackageArchiveInfo`); una chiave è fissata; l'APK ha **un solo** firmatario e la sua impronta SHA-256 è `METROGRAM_CERT_SHA256`; la versione non scende rispetto a quella installata. Qualunque rifiuto: nulla viene installato e il file è cancellato.
4. Installazione con `UpdateInstaller.install` (`PackageInstaller`, stesso codice dell'aggiornamento del launcher e di F-Droid): conferma di sistema dell'utente. L'esito arriva a `UpdateResultReceiver`, che avvisa `MetroGramFlow.installEnded`. La pagina si aggiorna anche all'arrivo di `PACKAGE_ADDED/REPLACED/REMOVED` e al ritorno in primo piano.
5. File temporaneo sempre cancellato alla fine (`finally`), anche su errore o annullamento.

## Sicurezza

- Solo https; `MetroGram.mayReach` ammette: `api.github.com` **solo** al percorso `/repos/developerkenshi-coder/MetroGram-Project/releases/latest`; `github.com` **solo** sotto `/developerkenshi-coder/MetroGram-Project/releases/download/`; `objects.githubusercontent.com` e `release-assets.githubusercontent.com` (gli indirizzi firmati dove GitHub sposta i file). Controllato di nuovo a ogni reindirizzamento (`Http`, max 3); niente `user@host`. Gli URL degli asset che la release dichiara devono già essere sotto quel percorso, sennò la release è scartata.
- Limite 150 MB (`MAX_APK_BYTES`; il debug di MetroGram pesa 74 MB), il file deve avere **esattamente** la dimensione dichiarata dalla release; connessione 8 s, lettura 20 s.
- Nessun identificativo, nessuna analisi: solo le due richieste a GitHub. Niente in automatico: non c'è controllo in background né notifica.
- **Chiave fissata, mai «qualsiasi firma»**: `data/MetroGramKey.kt`, costante `METROGRAM_CERT_SHA256`, impostata. Con la costante vuota (o non di 64 cifre esadecimali) il download funziona e il file viene controllato, ma l'installazione è **rifiutata** con «la chiave di firma di MetroGram non è ancora configurata nel launcher». I due-punti e le maiuscole non contano.
- **Testo dei messaggi mai sulla tile**: `ThirdPartyTiles.publish` scarta titolo e testo pubblicati dal pacchetto `com.metrowin.metrogram` e tiene solo il numero (MetroGram pubblica già solo il numero: è una seconda cintura). Provato da `MetroGramTest`.

## Come è stata impostata l'impronta

1. Crea la chiave di MetroGram e fai la prima release come in `../MetroGram/docs/rilascio.md` (`keytool`, `keystore.properties`, `scripts/release.sh`).
2. `scripts/release.sh` stampa `Signing certificate SHA-256: <64 cifre>`. In alternativa, dalla release scaricata: `apksigner verify --print-certs MetroGram-<versione>.apk` (riga «certificate SHA-256 digest»), o `keytool -list -v -keystore ~/chiavi/metrogram.jks -alias metrogram | grep SHA-256`.
3. Incolla quel valore in `app/src/main/java/com/metrowin/launcher/data/MetroGramKey.kt`:
   ```kotlin
   const val METROGRAM_CERT_SHA256 = "AB:CD:…"   // o in minuscolo, senza due-punti
   ```
   e costruisci una nuova versione del launcher. L'impronta deve essere sempre la stessa a ogni release di MetroGram; se la chiave cambia, il launcher rifiuta (e anche Android rifiuta di sovrascrivere).
4. La release su GitHub deve avere **due file** con questi nomi esatti (quelli per singolo processore sono ignorati): `MetroGram-<versione>.apk` e `MetroGram-<versione>.apk.sha256` (contenuto `<sha256>  MetroGram-<versione>.apk`, come lo scrive `release.sh`), tag `v<versione>`, non bozza e non pre-release. `/releases/latest` di GitHub ignora già bozze e pre-release.

## Non letti sulla tile (le «Richieste per la tappa 9» di `../MetroGram/docs/notifiche.md`)

| # | Richiesta | Decisione |
|---|---|---|
| 1 | La tile usa `com.metrowin.metrogram` come chiave | Fatto: la voce installata ha quel pacchetto, e il numero è un badge come per le altre tile con contatori (`ThirdPartyTiles.counts`). |
| 2 | Interruttore delle tile di terze parti | Di base è **acceso** (`thirdPartyTiles`). Se è spento e MetroGram è installato, la pagina lo dice e apre Impostazioni › Riquadri vivi (l'interruttore lo cambia l'utente lì: la pagina non scrive le impostazioni, che il `LauncherViewModel` tiene in memoria e riscriverebbe). **Aperto**: con l'interruttore spento e MetroGram installato la tile apre direttamente MetroGram, quindi la pagina (e l'avviso) non si vede; l'avviso compare solo se si arriva alla pagina da un'installazione o da un aggiornamento. |
| 3 | Autorità e permesso della build normale | Nessuna modifica: una build con `-PidSuffix` ha un'altra autorità e un altro permesso e MetroGram non la vede. Va saputo, non si cambia. |
| 4 | `PUBLISH_TILE` se MetroGram è installato prima del launcher | Lasciato `normal` (come dice `tile-sdk.md`: Android concede un permesso normale anche a un'app già installata quando compare l'app che lo definisce; **non provato in pulito**, vedi «Prove»). Se il numero non compare, si reinstalla MetroGram. |
| 5 | Il numero è in chiaro nelle preferenze del launcher (`metrowin_tiles.xml`) | Accettato: è solo un numero (testo scartato), già documentato in `cifratura.md`. |
| 6 | `clear` alla disinstallazione | Fatto: a ogni caricamento dell'elenco app (`AppRepository.load`), se MetroGram non c'è e c'è un numero pubblicato, il numero è tolto (`TileFeed.clear`). |
| 7 | In modo «solo con l'app aperta» il numero resta quello dell'ultima volta | Scelta: si mostra com'è (è il numero dell'ultima volta che MetroGram era aperto). Non si invecchia né si nasconde. |

## Prove

**Eseguite davvero** (JVM e emulatore `Medium_Phone`, build di debug):

- `MetroGramTest` (18) e `MetroGramScreenTest` (12), tutti verdi. Con un finto `Http` (nessuna rete): release valida e scartata (bozza, pre-release, host o repository sbagliato, nome sbagliato, senza `.sha256`, troppo grande); indirizzi ammessi e rifiutati; `lookup` (200, nessuna release, 403/429, 500, rete assente); `fetch` (riuscito, reindirizzamento al CDN di GitHub, reindirizzamento a un host estraneo rifiutato, checksum assente, dimensione diversa, annullamento senza file lasciati); `check` (checksum sbagliato, pacchetto sbagliato, **chiave non configurata**, **firma sbagliata**, due firmatari, **versione più vecchia**, ordine dei controlli); stati della pagina; pagina «nessuna release» con «Torna indietro» che chiude, rete assente, release con fonte/file/dimensione/versione, «Scarica» senza il permesso di installare (spiega e non scarica), MetroGram installato con «Apri» e «Aggiorna»; download intero con checksum sbagliato e con file che non è MetroGram (rifiutati, file cancellato); la tile senza MetroGram apre la pagina; il numero pubblicato da MetroGram diventa il badge e le parole scartate; interruttore spento = `turned off by the user`; numero tolto quando MetroGram non c'è più.
- Emulatore: build di debug del launcher installata; la voce «MetroGram» (aeroplanino) compare nella ricerca; la pagina, nello stato «nessuna release» **contro GitHub vero** (il repository non è pubblicato: 404, nessun errore mostrato) con i due pulsanti «Torna indietro» e «Riprova»; «Torna indietro» ritorna a Start. Poi ho installato l'APK di debug di MetroGram: la voce diventa quella dell'app vera (una sola, senza doppione) e **la tile apre `com.metrowin.metrogram/.telegram.TelegramActivity`**; con la sua modalità dimostrativa il launcher ha ricevuto `count` 4 poi 5, titolo e testo vuoti, e la tile fissata su Start mostra il badge «5»; disinstallato MetroGram, il numero è sparito dal launcher e la tile è tornata alla pagina.
- `testDebugUnitTest` e `assembleDebug` completi (vedi il rapporto finale per l'esito).

**Non provato:**

- **Il download vero da GitHub**: non esiste nessuna release e il repository non è pubblicato. Provati solo la richiesta `releases/latest` (404 vero) e il flusso con finto `Http`.
- **L'installazione con una firma vera**: la chiave non esiste e la costante è vuota; il rifiuto è provato (`check`, e il flusso intero), l'accettazione con un APK vero firmato no. `MetroGram.inspect` (`getPackageArchiveInfo` con `GET_SIGNING_CERTIFICATES`) non è stato eseguito su un APK vero (Robolectric lo dà nullo su un file finto); va provato alla prima release. Anche la conferma di sistema (`PackageInstaller`) e il giro «Installa app sconosciute» sono codice già usato per l'aggiornamento del launcher e per F-Droid, non rieseguito qui.
- Il caso «MetroGram installato **prima** del launcher»: su emulatore ho tolto il launcher con `pm uninstall -k` e rimesso, e `PUBLISH_TILE` risultava concesso, ma il pacchetto tolto con `-k` resta noto al sistema: **non è una prova in pulito**.
- Lingue diverse dall'inglese sulla pagina (solo controllate le chiavi: stessi nomi nelle 6 lingue, e il test delle traduzioni).
- Temi chiari e look Glass/Droid della pagina; telefono vero.

## Rischi aperti

- Finché la costante è vuota, «Scarica» scarica fino a ~decine di MB per poi rifiutare l'installazione: è voluto (richiesta dell'utente), ma sulla rete a consumo costa. Quando la chiave sarà fissata non c'è più il problema.
- F-Droid: il launcher porta sul telefono un APK non costruito da F-Droid; va dichiarato e valutato (vedi `../fdroid/GUIDA.md`).
- Il limite di richieste anonime dell'API di GitHub (60 l'ora per indirizzo IP) può dare «limite raggiunto» dietro un IP condiviso; la pagina lo dice e si riprova.

## Scheda, tile e animazioni

- La pagina è una scheda Store: icona, peso, "informazioni / screenshot / novità" (le novità sono il testo della release). Gli screenshot (`prj_metrogram_*`) vengono dalla demo di MetroGram e servono anche ad "Altri progetti".
- La tile va sulla Start una sola volta (`metrogram_pinned`).
- MetroGram (da 0.2.1) pubblica anche nome chat e anteprima. Il launcher li accetta solo se MetroGram è firmata con la chiave fissata, li tiene solo in memoria e li nasconde se MetroGram è nel blocco app.
- Aeroplanino (`ui/anim/PaperPlane.kt`): arriva con un messaggio, parte quando è tutto letto, atterra dopo l'installazione; decolla nella schermata di avvio. Fermo con le animazioni ridotte.
