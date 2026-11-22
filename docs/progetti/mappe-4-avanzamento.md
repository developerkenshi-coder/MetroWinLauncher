# Avanzamento Mappe 4

Una sezione per sessione. Regole: `mappe-2-brief.md`, `mappe-3-brief.md`, `mappe-4-brief.md`.

## T1 Prestazioni, disegno, struttura, lint e StrictMode (MT1–MT20, MT94, MT95)

File nuovi in `maps/`: `MapsLayers.kt` (`LayerCache`, `PinsLayer`, `CulledLines`, `OverlayEnv`, costruttori dei gruppi di overlay, `runWhileActive`), `MapsViewModel.kt` (`MapsViewModel`, `MapsRestore`), `MapsShare.kt` (condivisione immagine e file, tolta da `MapsScreen.kt`). Cambiati: `MapsSupport.kt` (`ArtCache`), `MapsGeo.kt` (`simplify`, `metersPerPixel`, `overlaps`, `boxOf`), `MapsTracks.kt` e `MapsFiles.kt` (lettura a flusso con tetti), `MapsTransit.kt` (cache delle polilinee), `MapsTransitLive.kt` (`LiveIndex`), `MapsTiles.kt` (RAM e `onTrimMemory`), `MapsActivity.kt` (StrictMode), `MapsScreen.kt`. Altri: `app/src/main/baseline-prof.txt`, `tools/maps-bench.sh`. Test nuovi: `MapsPerfTest` (17), `MapsLintTest` (6).

| Voce | Stato | Note |
|---|---|---|
| 1 cache bitmap segnaposto | fatta | `ArtCache` (96 voci, LRU) per `tile`, `bubble`, `startRing`, `finishFlag` e `labelled` (con chiave); chiave = tipo, testo, colore, contrasto, densità |
| 2 raggruppa a zoom bassi | già fatta | `Geo.cluster` per i preferiti (> 20); i risultati sono al massimo 20–40 e ora in un solo overlay (MT3) |
| 3 un overlay per i risultati | fatta | `PinsLayer`: disegno e tocco in un solo passaggio (l'ultimo disegnato prende il tocco). Provata: 20 farmacie, tocco su una apre la scheda |
| 4 semplifica le polilinee | fatta | `Geo.simplify` (Douglas-Peucker, piano locale), tolleranza 0,7 pixel dello zoom successivo, solo sopra 400 punti; vale per contorno e linea semplice e per le alternative; le viste con indici (pendenza, strada, parte già fatta, a piedi dopo parcheggio) restano a punti pieni |
| 5 ricostruisci solo gli overlay cambiati | fatta | `LayerCache`: 14 gruppi (base, via, tracce, percorso, mezzi, auto+stazione, tempi, preferiti, Casa/Lavoro/auto, tappe, risultati, scelto, fuoco), ognuno rifatto solo se cambiano le sue chiavi. Un passo di guida rifà solo la linea del percorso |
| 6 riquadro dei tracciati | fatta (tracce) | `MyLine` calcola il riquadro una volta (in IO); `CulledLines` disegna solo quelle che toccano la vista. I percorsi salvati non sono disegnati sulla mappa (solo quello scelto): niente da scartare |
| 7 ferma il ciclo con lo schermo spento | fatta | i due cicli di Esplora (stato ogni 250 ms e scorrimento del pallino ogni 50 ms) girano dentro `runWhileActive`: si annullano con ON_STOP e ripartono con ON_START. I mezzi (`LiveVehicles`) già usavano `repeatOnLifecycle(RESUMED)`. Test: il ciclo si ferma e riparte |
| 8 misura avvio e fotogrammi | fatta (script) | `tools/maps-bench.sh startup [N]` (`am start -W`) e `frames [S]` (`dumpsys gfxinfo`, con NOPAN=1 per la guida). Emulatore: avvio a freddo mediana 585 ms; fotogrammi senza senso su emulatore (69% lenti). Non provata su telefono vero |
| 9 baseline profile e R8 per osmdroid | fatta (profilo) | aggiunte al profilo le righe `org/osmdroid/**`; regole R8: non servono (osmdroid non ne porta e la build release di prima funziona; riprovata: Mappe parte, cerca, percorso, rotazione) |
| 10 GPX a flusso | fatta | `MapsTracks.parse(InputStream/File)` e `MapsFiles.linePoints(...)` con `XmlPullParser` su flusso; i file sul telefono (tracce, unione, ritaglio, statistiche) si leggono dal disco senza `Tracks.text` (un file registrato e troncato si legge fin dove arriva) |
| 11 tetti nei parser | fatta | GPX: 30 MB e 200.000 punti (`GpxTooBig`, messaggio `mt_file_too_big` in 6 lingue) per importazione di percorso e di tracce; per i luoghi (GPX/KML/GeoJSON) restano 2 MB (`readText`, ora dice «troppo grande» invece di «0 luoghi») e 2000 luoghi |
| 12 polilinee di Transitous | fatta | la decodifica era già in IO (`Transit.plan`, `Live.parse`); aggiunta la cache per testo e precisione (256, LRU): i tratti che tornano ogni minuto non si decodificano di nuovo |
| 13 interpolazione dei mezzi | fatta | `LiveIndex` (corse ordinate nel tempo, ricerca binaria del tratto) e `Seg.pointAt` (distanze cumulate, ricerca binaria); costruiti in IO alla risposta. Test: stessi mezzi e stesse posizioni di una scansione di riferimento su 300 corse casuali; 20.000 corse in meno di 0,4 s |
| 14 stato `@Stable`, `derivedStateOf` | parziale | `derivedStateOf` per posizione, barra dati e guida già c'erano; `compose_stability.conf` e strong skipping già attivi: annotare i tipi di Mappe non cambia nulla (non hanno `equals`). Il guadagno vero è MT5 e MT7. Manca: spezzare lo stato in contenitori (dipende da MT15/16 completi) |
| 15 spezzare `MapsScreen.kt` | parziale | tolti gli overlay (≈ 140 righe, in `MapsLayers.kt`) e la condivisione (`MapsShare.kt`): 1700 → 1630 righe. Manca: i controller per area (ricerca, percorso, navigazione, finestre, foglio). Ogni funzione locale legge e scrive una ventina di stati della funzione: serve prima un contenitore di stato (la parte grande di MT16) |
| 16 ViewModel | parziale | `MapsViewModel` tiene luogo scelto, piano e pagina (le tre cose che l'utente vede e riprende). Manca: percorsi, risultati, opzioni di pagina, finestre, ecc. (restano in `remember`) |
| 17 stato salvato (`SavedStateHandle`) | fatta (per luogo, piano, pagina) | `MapsRestore` codifica i tre in JSON (con `MapsStore.encode`) nel `SavedStateHandle`; test di andata e ritorno e del ViewModel con handle. Non provata a schermo: `am kill` non uccide il processo (resta in vita), serve «non conservare le attività» o un vero kill |
| 18 rotazione senza ricreare la MapView | già fatta | `MapsActivity` ha `configChanges` con orientation, screenSize, smallestScreenSize, screenLayout (un test lo controlla). Provata sull'emulatore: dopo la rotazione restano luogo, foglio, pagina Vai e mappa |
| 19 `onTrimMemory` | fatta (tessere e figure) | `ComponentCallbacks2`: da livello 10 svuota `ArtCache`; da 15 a 19 e da 40 svuota le tessere in RAM (`clearTileCache`). Non rilascia la `MapView` (si ricreerebbe da capo e perderebbe la posizione) |
| 20 tetto RAM delle tessere | fatta | `cacheMapTileOvershoot` = metà della classe di memoria meno 30, tra 0 e 64 (0 su telefono con poca RAM): osmdroid porta da solo la cache a quanto serve per lo schermo, questo è il tetto di quel che aggiunge. Sui telefoni con memoria buona sale da 0: scorrimento più fluido, fino a 16 MB in più |
| 94 lint | fatta | `MapsLintTest`: niente `Thread.sleep(` fuori dal cancello di Nominatim, niente `HttpURLConnection`, `SafeHttp.get` solo in funzioni «Blocking» di `MapsNet`/`Transit`, ogni chiamata di rete fuori da lì sotto `Dispatchers.IO` o in funzione «Blocking». Provato con un file di prova che sbaglia: il test fallisce |
| 95 StrictMode | fatta | `MapsStrict.enable` in `MapsActivity.onCreate`, solo se l'app è debuggable (`FLAG_DEBUGGABLE`, uguale a `BuildConfig.DEBUG` ma senza attivare `buildConfig`), solo `penaltyLog`; un test controlla che non ci sia altro StrictMode, né `penaltyDeath` |

### Scelte
- Nessun interruttore nuovo, nessuna libreria. Una stringa nuova (`mt_file_too_big`, 6 lingue).
- Il comportamento visibile non cambia; i gruppi di overlay riusano gli stessi `Marker` e `Polyline` finché le chiavi sono uguali.
- `labelled` con chiave solo per i risultati (la scelta ha il suo `remember`).
- Il cicli di Esplora restano a 250 ms e 50 ms quando lo schermo è acceso: fermarli anche da fermi cambierebbe lo scorrimento del pallino.

### Test
Verdi: `*Maps*`, `*Settings*`, `*TranslationsTest` (2176 prove, 0 errori; include `MapsPerfTest` e `MapsLintTest` nuovi). Emulatore (release 26.11.10B): Mappe parte (585 ms a freddo), ricerca «Duomo», scheda, percorso, 20 farmacie con tocco, rotazione e ritorno con luogo e pagina Vai, 34 mezzi sulla mappa; nessun crash nel log.

### Rischi aperti
- Il tocco sul segnaposto dei risultati ora è del `PinsLayer`: il rettangolo è quello dell'immagine con l'etichetta, come un `Marker`.
- Gruppi in cache: un nuovo stato letto dentro un gruppo e non messo nelle sue chiavi non lo aggiorna. Le chiavi sono elencate accanto a ogni gruppo in `MapsScreen.kt`.
- MT17 non provata a schermo; MT8 non provata su telefono vero.

## T2 Rete, dati, archiviazione (MT21–MT48)

File nuovi in `maps/`: `MapsNetCore.kt` (`NetCore`: l'unico punto per cui passa ogni richiesta di Mappe; `Backoff`, `NetRunner`, `Pauses`, `SingleFlight`, `DiskCache`, `NetState`, `Timeouts`, `netIo`), `MapsDb.kt` (`MapsDb` SQLite, `MapsMigrations`), `MapsSafe.kt` (`Sealer`, `MapsBackup`, `MapsSpace`, `MapsClean`), `MapsAtomic.kt` (`AtomicText`), `MapsDataUi.kt` (finestra «Dati sul telefono»). Cambiati: `data/SafeHttp.kt` (`fetch`, `Reply`, `Cancel`, gzip, `Retry-After`, `http` solo localhost), `MapsData.kt` (`MapsNet` passa da `NetCore`; `MapsServers.route2`; `MapsStore` su SQLite, contatori, cifratura; opzioni `MeteredStop` e `EncryptSpecial`), `MapsTransit.kt`, `MapsTransitLive.kt`, `MapsTiles.kt`, `MapsActivity.kt`, `MapsScreen.kt`, `MapsDialogs.kt`, `MapsPlaceMedia.kt`, `MapsJourney.kt`, `MapsTracks.kt`, `MapsSupport.kt`, `AndroidManifest.xml` + `res/xml/network_security_config.xml`, `MiniInfoTable.kt`, `tools/maps-check-servers.sh`, fixture in `app/src/test/resources/maps/`. Test nuovi: `MapsNetTest` (33), `MapsDataSafeTest` (22); `MapsLintTest` adattato.

| Voce | Stato | Note |
|---|---|---|
| 21 retry con backoff e jitter, `Retry-After` | fatta | tre tentativi, attesa 0,3–9 s (esponenziale, metà–una volta e mezza), `Retry-After` se più lungo, tetto di 15 s in tutto; ritenta 429/502/503/504 e «nessuna connessione»; mai su 4xx né su un redirect a un altro host |
| 22 429 e 503 | fatta | 429 senza attesa = pausa di 60 s del servizio; attesa del server oltre 10 s = pausa per quel tempo; 503 dopo i tentativi = pausa di 20 s. Un toast dice «Il server ha chiesto una pausa» (`NetCore.problems`, raccolto da `MapsActivity`) |
| 23 annulla le richieste in volo | fatta | `netIo` al posto di `withContext(Dispatchers.IO)` in tutte le chiamate di rete: la cancellazione chiude la connessione (`SafeHttp.Cancel`) e interrompe l'attesa. Una ricerca, un percorso o «vicino a me» nuovi annullano il precedente (`netJob`; nella finestra di ricerca la ricerca nuova non aspetta più la vecchia) |
| 24 single-flight | fatta | stesso indirizzo in volo = una richiesta sola; se la prima non dà nulla (fallita, annullata) le altre la rifanno |
| 25 cache su disco con scadenza | fatta | `DiskCache` in `cacheDir/maps_net`, 6 MB, file con nome = hash dell'indirizzo; ricerca/indirizzo/vicino 24 h, percorsi 6 h, quote 7 giorni. Solo con «cronologia» accesa (le risposte contengono ciò che hai cercato). Mezzi: restano i 5 minuti in memoria di prima (dati vivi) |
| 26 `Accept-Encoding` | fatta | `gzip` esplicito su ogni richiesta di `SafeHttp.fetch/get` (vale per tutto il launcher), decodificato a mano con il tetto sui byte già decompressi. Provato con un server locale |
| 27 client condiviso | valutata, nessun cambio | `HttpURLConnection` di Android è già OkHttp con il suo pool: la connessione torna nel pool se la risposta è letta fino in fondo, e lo è. Niente libreria nuova |
| 28 timeout adattivi | fatta | Wi-Fi/cavo 8 s, dati mobili 12 s, link lento (< 2 Mbit/s) 20 s (`NetState`, `Timeouts.adaptive`) |
| 29 rete a consumo | fatta | opzione nuova `MeteredStop` («Nessuna richiesta su rete a consumo», gruppo Mappa e dati, spenta, «i»): ferma ricerca, percorsi, mezzi, quote e anche le tessere; ciò che è già tenuto si vede. `WifiOnly` (solo tessere) è com'era |
| 30 contatore per servizio | fatta | `MapsStore.countRequest`: oggi e in tutto per Nominatim, OSRM, Transitous, Open-Meteo (solo numeri `cnt_<servizio>_day/n/t`), mostrato nel gruppo Mappa e dati delle Opzioni con «Azzera» |
| 31 captive portal / HTML | fatta | risposta HTML o con tipo `text/html`, o redirect a un altro host, al posto del JSON: nessuna risposta e toast «La rete chiede un accesso» |
| 32 convalida con campi opzionali | fatta | OSRM: una rotta senza i campi che servono salta e le altre restano; `distance` mancante si calcola dalla linea, `steps`/`waypoints` sono opzionali, un passo guasto salta; MOTIS: un viaggio, una partenza, un tratto dei mezzi guasti saltano; risposta con forma sconosciuta = toast «formato che la mappa non conosce» |
| 33 fixture reali | fatta | 7 risposte vere (Nominatim ricerca e reverse, OSRM, Open-Meteo, MOTIS plan, stoptimes, map/trips; Duomo di Milano, liste accorciate a 8 elementi) in `app/src/test/resources/maps/`, registrate con `tools/maps-check-servers.sh record` (User-Agent `MetroWinLauncher/26.11.10B (+…)`, Nominatim a 1,2 s) e lette dai parser nei test |
| 34 controllo settimanale | fatta | `tools/maps-check-servers.sh`: 7 richieste, confronta nomi e tipi dei campi con le fixture; esce 1 se un campo non c'è più. Non gira da solo. Lanciato due volte (record e confronto): tutto «ok» |
| 35 secondo server OSRM | fatta | `MapsServers.route2`, campo in Opzioni › Server tuoi; si usa solo se il primo non risponde (un «nessuna strada» del primo è una risposta) |
| 36 solo https, `http` su localhost | fatta | `MapsServers.clean` e `SafeHttp.fetch(localHttp)` accettano `http` solo per `localhost`, `127.0.0.1`; `network_security_config.xml` permette il chiaro solo lì (nessun altro host). Valgono anche per le tessere di un server tuo |
| 37 migrazioni con `schema_version` | fatta | `MapsMigrations` nel file `metrowin_maps`: passo 0→1 SQLite, 1→2 toglie dalle prefs la cronologia già copiata. Un passo che non riesce non conta e non cambia nulla; riprova al prossimo avvio |
| 38 salvataggio atomico | fatta | `AtomicText` (file temporaneo, `fsync`, rename atomico) per viaggi, tracce salvate intere, cache di rete; foto con `.part` e rename; preferiti in una transazione SQLite. La registrazione di una traccia in corso resta un file in coda (per natura incrementale) |
| 39 backup con checksum e anteprima | fatta | Opzioni › Dati sul telefono: «Salva una copia» (JSON con SHA-256 dei dati) e «Ripristina da una copia»: anteprima di cosa aggiunge, poi «Aggiungi ai miei dati» (non sostituisce nulla). Dentro: luoghi, elenchi, percorsi salvati, Casa e Lavoro. Il backup del launcher (`BackupPrefs`) è com'era |
| 40 SQLite | fatta (parziale sui dati) | `maps.db`: preferiti, segni degli elenchi, ricerche recenti, luoghi visti. Percorsi salvati, etichette, tracce e viaggi restano com'erano (prefs e file). Migrazione dai dati di ora con lettura di controllo; vecchi `favorites` e `list_icons` restano nelle prefs per una versione (copia di sicurezza, non letta); `recents` e `viewed` si tolgono (storico). Se il file SQLite non si apre o è rovinato, o una lista non si legge, restano in uso le prefs; il gestore di errore standard di Android cancellerebbe il file rovinato: sostituito con uno che non lo tocca |
| 41 indice a griglia | parziale | celle da 0,01° (≈ 1,1 km) in `fav`, `MapsStore.favoritesNear(lat, lon, m)` provata contro la scansione completa su 410 luoghi; nessuna schermata di ora filtra i preferiti per distanza, quindi non è ancora usata a schermo. Non attraversa la linea del cambio data |
| 42 compattazione e temporanei | parziale | `MapsClean` all'apertura: toglie `.tmp` e `.part` più vecchi di un'ora (mappe, tracce, media, cache) e fa `VACUUM` del file SQLite al massimo una volta a settimana. Compattare le tracce: saltata, toccherebbe i dati dell'utente senza un guadagno misurabile |
| 43 quote di spazio | fatta | Opzioni › Dati sul telefono: tessere (tetto `cacheMb`, c'era), foto e note vocali (tetto 200 MB insieme, un'aggiunta oltre il tetto è rifiutata con un messaggio), risposte tenute; pulizia guidata: svuota risposte, «libera spazio» (le più vecchie), cancella tutte le foto / note (con conferma al secondo tocco) |
| 44 LRU tessere con tetto | già fatta | `cacheMb` (50–500 MB), potatura osmdroid a tre quarti, «Elimina scadute» (`purgeOld`) |
| 45 cifratura facoltativa | fatta (parziale) | `EncryptSpecial` («Casa e Lavoro cifrati», Privacy, spenta, «i»): AES-GCM con la chiave Keystore di `SecureStore`, prefisso `enc1:`. Passaggio in entrambe le direzioni in un solo passo, con lettura di controllo di ogni testo prima di scrivere; se qualcosa fallisce non cambia nulla; con la chiave persa lo spegnimento si rifiuta e non tocca il testo. Tracce non cifrate: la registrazione le scrive a pezzi e tutti i lettori (elenco, statistiche, condivisione, GPX a flusso) le leggono dal file |
| 46 `dataExtractionRules` | già fatta | `res/xml/data_extraction_rules.xml` esclude file, database, preferenze ed esterno da cloud e trasferimento; `allowBackup="false"` |
| 47 nomi non indovinabili per foto e note | fatta | la cartella è `SHA-256(segreto del telefono + punto)`; il vecchio nome a coordinate si rinomina al primo uso, senza perdere il file. La cancellazione resta alla pulizia all'avvio (`PlaceMedia.prune`): un luogo tolto e riportato con «Annulla» non perde la foto |
| 48 pulizia dopo importazione fallita | fatta | `copyBounded` toglie il `.part` anche se la lettura si interrompe; `MapsClean` toglie quelli rimasti (processo morto) dopo un'ora |

### Scelte
- Un'opzione nuova per la rete a consumo invece di allargare `WifiOnly`: chi l'aveva accesa per le tessere non si trova la ricerca ferma. Due opzioni nuove in tutto, spente, con «i» (6 lingue), nei documenti dei permessi, nei README, in `docs/impostazioni-mappa.md` e nel testo privacy dell'app.
- Cache su disco solo con la cronologia accesa: contiene indirizzi cercati.
- Dati di Mappe: i vecchi preferiti restano nelle prefs come copia di sicurezza (rischio: un preferito tolto resta nella copia non letta fino al prossimo schema).
- Nessuna libreria nuova.

### Test
Verdi: `*Maps*`, `*Settings*`, `*TranslationsTest` (2231 prove, 0 errori). `MapsDataSafeTest` parte dai dati di 26.11.10B scritti come li scriveva quella versione (preferiti con categoria, colore, nota, telefono, orari; ricerche; visti; segni degli elenchi; Casa): dopo il passaggio tutto è uguale; lista illeggibile, luogo che non si decodifica, file SQLite rovinato: schema fermo a 0 e dati vecchi in uso; passo ripetibile; indice contro scansione completa. `MapsNetTest`: parser sulle risposte vere, campi mancanti, retry/backoff/pausa con script, single-flight con thread, un server locale per gzip, 503 con `Retry-After`, redirect, HTML, annullamento (la connessione si chiude prima che il server risponda), disco con scadenza e tetto, `http` solo su localhost. Emulatore (Android 16, release): installato prima l'APK vecchio `MetroWinLauncher-26.11.10B.apk`, salvati 2 luoghi e creata la lista «Da provare» (con 4 «visti di recente»), poi il nuovo sopra con `install -r`: luoghi, lista e visti sono ancora lì (migrazione vera). Con il nuovo: ricerca «Duomo Milano», percorso a piedi con istruzioni, mezzi (5 corse della linea 1, con i mezzi accesi), contatore nelle Opzioni (Nominatim 1, OSRM 1); nessun crash nel log. Prima della prova ho fatto `pm clear` dell'app sull'emulatore (poi permesso di posizione dato di nuovo). Non provate a schermo: pausa su 429, portale, cifratura (solo test), copia e ripristino.

### Richieste nuove ai server
Nessuna in più: meno richieste di prima (cache su disco, single-flight, pausa su 429/503, rete a consumo). Nuove solo con un guasto: fino a 2 tentativi in più per richiesta fallita (attesa crescente, `Retry-After` rispettato, tetto di 15 s). Lo script `tools/maps-check-servers.sh` fa 7 richieste a mano (Nominatim una al secondo).

### Rischi aperti
- Il toast dei problemi di rete si somma al messaggio di errore di prima (due toast in fila).
- La copia di sicurezza dei vecchi preferiti nelle prefs (vedi sopra) va tolta con uno schema 3 alla prossima versione.
- Il tetto di 6 MB e le durate della cache sono scelte mie, non misurate.
- Cifratura delle tracce non fatta; migrazione di percorsi salvati e viaggi a SQLite non fatta.

## T3 GPS e navigazione (MT49–MT72)

File nuovi in `maps/`: `MapsGps.kt` (`Gps`, `FixFilter`, `RestWatch`, `SignalWatch`, `GpsHealth`, `GpsNote`, `ClosedRoads`), `MapsSpeech.kt` (`Speech`: testi vocali con ICU). Cambiati: `MapsNav.kt` (`NavMath.match`, `countOff`, `pickReroute`, `uturnSeconds`, `Follower`, `decode` con convalida), `MapsNavSession.kt`, `MapsSupport.kt` (`GpsFirstProvider`, `LocationDot.resting`), `MapsScreen.kt`, `MapsChrome.kt` (`GpsBanner`), `MapsNavUi.kt` (chip «Strada chiusa»), `MapsSheet.kt` (`stepText(spoken)`), `MapsData.kt` (`routeUrl`/`answer` con `bearing`), `TrackService.kt`, stringhe `mt3_*` in 6 lingue, testo «i» di `nav_notification`, `DOCUMENTAZIONE.md`, README en/it, `impostazioni-mappa.md`. Nuovi: `tools/maps-gpx-replay.sh`, test `MapsGpsTest` (33), `GpxReplay` (utilità di test), 3 prove in `MapsFitTest`. Nessuna opzione nuova, nessuna libreria, nessun permesso nuovo.

| Voce | Stato | Note |
|---|---|---|
| 49 Kalman | fatta | `FixFilter`: un numero per asse, sotto 3 m/s, con predizione su velocità e direzione (nessun ritardo da pedone). Test: fermo (errore < 60%), pedone (errore minore, ritardo < 2 m) |
| 50 scarto accuratezza e salti | fatta | accuratezza oltre 100/60/40 m a < 2 / < 10 / più m/s; salto oltre 70 m/s + accuratezze; dopo 4 scarti di fila il nuovo posto è creduto. Solo fix `gps`; rete e simulati passano. Vale per il pallino (in `GpsFirstProvider`) e per la guida |
| 51 `GnssStatus` | fatta | `GpsHealth`: 1–3 satelliti usati, o nessun fix da 10 s; la riga compare dopo 8 s e sparisce dopo 4 s buoni (non lampeggia). Riga nella striscia di guida e, con «segui», sotto la ricerca. Sull'emulatore i satelliti usati sono 0: contati come «nessuna lettura» (corretto dopo la prova, non rimontato su emulatore) |
| 52 sosta | fatta | `RestWatch`: sotto 0,5 m/s per 20 s; `LocationDot.glide` si ferma e il ciclo aspetta 500 ms |
| 53 frequenza adattiva | fatta | a riposo `GpsFirstProvider` chiede il GPS ogni 5 s, poi torna com'era al primo movimento. In guida resta `NavMath.gps` |
| 54 provider on/off | fatta | `onProviderEnabled` richiede il provider (osmdroid non lo faceva), `onProviderDisabled` aggiorna lo stato; riga «GPS spento, ultima posizione» e l'ultima posizione resta. Anche la guida riparte con il GPS; aggiunti i metodi che prima mancavano ai `LocationListener` |
| 55 `bearingAccuracy`/`speedAccuracy` | fatta | `Gps.trustHeading`: velocità ≥ 1 m/s, direzione entro 30°, errore di velocità ≤ metà velocità. Decide rotazione della mappa, inclinazione del pallino, direzione per il map-matching e per la richiesta di ricalcolo. Test a tabella |
| 56 quota sul mare | fatta | `Gps.altitude`: `mslAltitudeMeters` da Android 14, ripiego su quota ellissoidale; usata nel GPX registrato |
| 57 GPS simulato | fatta | `GpxReplay` (test: GPX → `Location` con velocità e direzione) e `tools/maps-gpx-replay.sh file.gpx [passo] [seriale]` (`adb emu geo fix` con velocità in nodi). Provato sull'emulatore |
| 58 regressione map-matching | fatta (tracce disegnate a mano) | non ci sono tracce registrate: nei test sono costruiti in metri tunnel, strada che torna accanto a sé stessa, rotonda (con rumore di 4 m), svincolo non preso. Non provata con tracce vere su telefono |
| 59 map-matching a probabilità | parziale | `NavMath.match`: costo = distanza (in accuratezze) + differenza di direzione (σ 40°) + tetto di avanzamento (nessun balzo oltre velocità × tempo × 2 + 150 m). Manca: le altre strade (non ci sono sul telefono): vede solo la linea del percorso |
| 60 isteresi | già fatta (3 fix di fila) | era in `onFix`; ora in `NavMath.countOff`/`Follower`, con test (2 fuori e rientro non ricalcola, 3 sì, accuratezza ≥ 100 m non conta). Emulatore: 2 fix fuori strada = nessun ricalcolo, poi nuovo percorso |
| 61 tunnel | fatta | `Follower.blind`: dopo 3 s senza fix, sopra 3 m/s, la posizione avanza sulla linea alla velocità di prima, al massimo 2 minuti; riga «posizione stimata». Test con buco di 30 s. Non provata su telefono |
| 62 servizio in primo piano | fatta | c'era, ma solo con l'opzione notifica: ora ogni guida vera lo avvia (`FOREGROUND_SERVICE_LOCATION`, tipo `location`, già nel manifest), con notifica di una riga «Guida attiva» e «Termina»; l'opzione decide se ci sono svolta, strada e arrivo. Doze: servizio di posizione in primo piano, senza wake lock. «i» in 6 lingue, DOCUMENTAZIONE, README. Provata: la notifica c'è in guida e sparisce con «Termina» |
| 63 precisa/approssimata | fatta | guida e tracce chiedono la precisa (messaggio e richiesta di nuovo); con solo l'approssimata la mappa usa la rete, la guida usa `network`, la riga «posizione approssimata» tocca per chiedere la precisa |
| 64 «solo durante l'uso» | fatta | nessun `ACCESS_BACKGROUND_LOCATION` (test); `Tracks.command` non lancia più se Android rifiuta; `begin()` copre il permesso tolto (toast, file vuoto cancellato); `show()` non lancia |
| 65 plurali ICU | fatta | `Speech` con `android.icu.text.MessageFormat`: metri, chilometri, piedi, miglia (plurale) e uscita della rotonda (ordinale), in 6 lingue; frase intera da `mp_nav_in`. L'ordine strada dopo la manovra resta quello delle stringhe esistenti. Test a tabella in 6 lingue |
| 66 controllo TTS | fatta | `NavVoice` dice una volta, con istruzioni, se manca il motore o la lingua; la guida continua senza voce. Test con `ShadowTextToSpeech` |
| 67 focus audio | già fatta | `AudioFocusRequest` `GAIN_TRANSIENT_MAY_DUCK`, uso «guida di navigazione», rilasciato a fine frase o errore. Aggiunto solo un test |
| 68 test a tabella annunci | fatta | 20 casi (0, 14, 30, 40, 60 m/s) + una volta sola per passo + vicina senza lontana |
| 69 `nav.json` corrotto | fatta | `decode` rifiuta anche file che si leggono ma non si possono seguire (senza linea, senza passi, passo fuori limite: prima `start` poteva lanciare); salvataggio con `AtomicText`. Test: 15 file rovinati e `NavSession.restore` vuoto/rotto/assente |
| 70 escludi il tratto percorso | fatta (limite) | la richiesta porta `bearings=<direzione>,45` e `continue_straight=true` solo al primo tentativo; senza direzione di fiducia non c'è. Limite: il server pubblico non esclude un tratto, solo orienta la partenza |
| 71 inversioni a U | fatta (limite) | tra le alternative: 45 s per ogni inversione nei primi 6 passi, 60 s se si parte contromano (> 120° dalla direzione). Il server pubblico non ha penalità sue |
| 72 strade chiuse | parziale | chip «Strada chiusa» in guida: segna un punto 120 m avanti, 12 ore, file `closed.json`; il ricalcolo scarta le alternative che passano entro 30 m, e dice se non ce n'è una libera. Manca il blocco nella richiesta: OSRM (anche personale) non ha `exclude` per punto o area, solo per classi |

### Scelte
- Nessuna opzione nuova: la guida in primo piano è la funzione stessa (senza, a schermo spento Android ferma la posizione). L'opzione notifica ora sceglie solo quanto mostra la notifica (spenta di base: una riga senza strada né destinazione).
- Il filtro sta nel provider e nella guida, non nello schermo: un solo punto per ciascun consumatore di fix.
- Le stringhe sono corte (la riga di posizione ha tre righe al massimo): `MapsFit*` ha trovato tagli con le prime, accorciate.

### Test
Verdi: `*Maps*`, `*Settings*`, `*TranslationsTest`, `*BackgroundManifestTest` (`MapsGpsTest` 33 prove, `MapsFit*` con le nuove 3). Emulatore (release, Android 16): percorso in auto Milano Centrale → Duomo, guida avviata, 331 fix da `tools/maps-gpx-replay.sh` (14 m/s): il pallino avanza, le istruzioni cambiano, distanza e arrivo scendono, voce senza errori nel log, nessun crash. Fuori strada: 2 fix = nessuna reazione, dopo altri fix nuovo percorso (distanza e istruzioni nuove, prima manovra in avanti). La notifica in primo piano compare e sparisce con «Termina». Il percorso del replay (richiesto a parte) differiva da quello dell'app, quindi un ricalcolo è avvenuto già durante il tragitto. «Segnale GPS debole» è comparso in guida sull'emulatore (satelliti usati 0): corretto nel codice e coperto dal commento, non riprovato (nuova build non rifatta).

### Rischi aperti
- Soglie scelte da me, non misurate su strada: 100/60/40 m, 70 m/s, 8 s e 4 s del segnale, 20 s di sosta, 120 m del punto chiuso, tolleranza di 45° del `bearings`.
- Il `bearings` può dare «nessun percorso» su strade a senso unico: dal secondo tentativo non c'è. Il server pubblico non è stato provato su casi di strade a senso unico.
- Tunnel (MT61) e strade chiuse (MT72) non provati su telefono; il filtro di Kalman non su un pedone vero.
- La notifica di guida ora c'è sempre, anche con l'opzione spenta: cambia ciò che l'utente vede (scritto nell'«i», nei documenti e nei README).

## T4 Mezzi, privacy, test, salute e documento tecnico (MT73–MT93, MT96–MT100) e verifiche rimaste

File nuovi: `maps/MapsHealth.kt` (`MapsHealth`, `NetEntry`, `NavCrash`), `maps/MapsHealthUi.kt` (`HealthDialog`), `docs/tecnico-mappe.md`, `tools/maps-energy.sh`, `tools/maps-e2e.sh`, test `MapsLayersTest`, `MapsSafetyTest`, `MapsLoadTest`, `screens/MapsScreensTest` (+ 6 prove nuove in `MapsFitTest`). Cambiati: `MapsLayers.kt` (`OverlayState`, `OverlayInputs`, `OverlayActions`, `LayerGroups`: i gruppi e le loro chiavi ora stanno qui), `MapsScreen.kt` (usa `LayerGroups`; l'effetto parte quando `OverlayInputs` cambia), `MapsTransit*.kt`, `MapsTransitAlarm.kt`, `MapsNews.kt`, `MapsData.kt` (3 opzioni, `SafeClock`), `MapsGeo.kt`, `MapsFiles.kt`, `MapsTracks.kt`, `MapsSupport.kt`, `MapsNetCore.kt`, `MapsNavSession.kt`, `MapsDialogs.kt`, `MapsPages.kt`, `MapsListsUi.kt`, manifest (il ricevitore delle sveglie ascolta anche `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED`), stringhe `mt4_*` e `infom_maps_{log,round,secure}` in 6 lingue, README en/it, `DOCUMENTAZIONE.md`, `impostazioni-mappa.md`.

### Verifiche rimaste
- **(a) «Segnale GPS debole»**: APK release ricostruito e installato; percorso Centrale → Duomo (OSRM), guida avviata, `tools/maps-gpx-replay.sh` per 64 s (214 punti): 8 letture dello schermo, la riga «GPS signal weak» non compare mai; distanza e istruzioni avanzano; nessun crash nel log. **Chiusa, nessuna correzione.**
- **(b) cache dei gruppi di overlay**: letti i 13 gruppi. Chiavi giuste in tutti. Unico buco: l'effetto che ricompone gli overlay aveva una lista di chiavi sua, senza `style` e `jr.station` (che i gruppi `base` e `carleg` usano). Corretto: ora l'effetto parte quando cambia `OverlayInputs` (data class con tutti gli stati letti). `MapsLayersTest` (4 prove): ogni gruppo gira contro una spia dello stato; ciò che il costruttore legge deve stare nelle chiavi; cambiando ogni stato il gruppo si rifà se e solo se lo stato è nelle sue chiavi; ogni stato nuovo di `OverlayState` richiede il suo caso. Provato con una chiave tolta di proposito: il test fallisce. Emulatore: risultati di una categoria (farmacie, poi benzina: i segni cambiano), selezione di un luogo (segno rosso e scheda), percorso con linea e foglio, cambio stile (Standard, Ciclabile, Standard), strato sentieri acceso e spento, tema scuro (mappa scura con linea, bandiera e pallino; vedi rischi): gli overlay si aggiornano. Percorso con più alternative non provato a schermo (la richiesta ne dava una); coperto dal test del gruppo `times`/`route`.

### Voci
| Voce | Stato | Note |
|---|---|---|
| 73 ora locale del fermata | fatta | `tz` letto dal feed (`TStop`, `TDeparture`); `TransitLogic.mark`, `clockParts`: ora nel fuso della fermata + nome del fuso (EST, GMT) quando non è quello del telefono, in seconda riga piccola (`TimeText`). Test su feed vero e su più fusi |
| 74 ora legale nelle sveglie | fatta | gli istanti restano assoluti; `pickTime` e `serviceEnd` con `ZonedDateTime` nel fuso della fermata; test nelle notti del cambio (ora che non esiste, ora doppia, 04:00 dopo il ritorno all'ora solare) |
| 75 deduplica linee | fatta | linee con lo stesso nome e aziende diverse sono due linee (ultima corsa, ritardi passati, avvisi di cancellazione e ritardo); nelle fermate vicine il nome prende l'azienda solo se c'è il doppione. Le chiavi senza doppione restano come prima |
| 76 corse dopo mezzanotte | fatta | «+1» accanto all'ora (giorno alla fermata, non al telefono) in tabelloni, viaggi e testo dei promemoria |
| 77 pre-carica «più tardi» | fatta | guardando l'ultimo viaggio dell'elenco la pagina seguente si chiede una volta (`TransitSession.preload`), tenuta 5 minuti; il tocco è subito. Una richiesta in più dichiarata nei documenti. Test: stesso indirizzo del tocco; non provata a schermo |
| 78 sveglie dopo riavvio, `canScheduleExactAlarms` | fatta | `AlarmBook` (`alarms.json`), `TransitAlarmReceiver` rimette quelle future dopo riavvio o aggiornamento; se Android non dà la sveglia esatta la mappa lo dice (`mt4_alarm_inexact`). Test Robolectric: scrivi, riavvia, rimetti, cancella, suona |
| 79 tetti con orologio sicuro | fatta | `SafeClock`: dentro un avvio conta il tempo del telefono (data cambiata di oltre 1 h non creduta), con il numero di avvii; dopo un riavvio la data si crede ma non torna indietro di più di 2 giorni. Vale per contatori, tetto dei mezzi in movimento e delle notizie. Limite: non protegge da una data cambiata a telefono spento |
| 80 registro delle richieste | fatta | `MapsHealth`: ultime 200 (ora, servizio, endpoint senza query con ogni parte a cifre come «…», codice, ms, byte); in memoria, su file con l'opzione `RequestLog` (spenta); visibile e svuotabile in «Salute di Mappe». Vale per tutti i servizi, non solo Transitous |
| 81 niente coordinate nei log | già fatta + test | `maps/` non scrive mai sul log; `MapsSafetyTest` vieta `Log.`, `println`, `printStackTrace`, `Diagnostics.` in `maps/` |
| 82 `FLAG_SECURE` | fatta | opzione `SecureScreen` (Privacy, spenta): in guida, su Salvati, con la scheda di Casa o Lavoro (`secureNeeded`) |
| 83, 84 arrotonda la posizione | fatta | una sola opzione `RoundPosition` (Privacy, spenta): 3 decimali nei link condivisi (luogo, elenco, «apri in altra app») e nel centro del riquadro mandato per «vicino a me»/«nei dintorni»; i risultati si riordinano per la distanza vera. Non tocca file, coordinate copiate, percorsi |
| 85 link in ingresso | fatta | `Geo.linkOk`: max 2000 caratteri, schema geo/http/https, host di siti di mappe (OSM, Apple, Google con paese, goo.gl), niente utente@host; testo condiviso max 4000 |
| 86 nomi importati | fatta | `Names.clean`: via controlli, direzione e caratteri invisibili, spazi uniti, 80 caratteri per i nomi e 300 per le note, senza spezzare coppie; anche l'etichetta dei link |
| 87 XML sicuro | fatta | `SafeXml.parser()` senza DOCTYPE (`FEATURE_PROCESS_DOCDECL` spento) per GPX, KML e tracce; test con XXE (`file:///etc/passwd`) e «billion laughs» |
| 88 file rotti | fatta | `MapsSafetyTest`: ogni campione (GPX, KML, GeoJSON, traccia) tagliato in ogni punto e con 300 modifiche a caso con seme fisso, più numeri strani (NaN, 1e999, fuori scala), Plus Code e link rotti: mai un errore, mai un punto fuori dalla Terra |
| 89 test Compose in 3 temi | parziale | non immagini di riferimento (servirebbe un confronto di immagini fragile fra macchine e font, senza libreria nuova): `MapsScreens{Classic,ClassicLight,Glass,Droid}Test` disegnano Esplora, Vai, Salvati (pieno e vuoto) e controllano le parti per tag, nessun taglio o parola spezzata, nessun testo fuori schermo |
| 90 prova dell'emulatore | fatta | `tools/maps-e2e.sh`: cerca, risultato, Indicazioni, Percorso, Avvia, Termina, con `uiautomator` (testo/descrizione, niente coordinate); 10 passi provati ok su emulatore |
| 91 MapsFit ai dialoghi nuovi | fatta | Salute di Mappe (con richieste, con registro, vuota), le 3 opzioni nuove, tabellone con fuso e «+1»; 6 lingue × 4 grandezze. Vedi rischi: `OptionsDialog` intero ha etichette vecchie che spezzano una parola |
| 92 carico | fatta | `MapsLoadTest` (JVM, non telefono): 5000 preferiti scrittura 228 ms, lettura 35 ms, raggruppamento 4 ms, vicini 3 ms; i doppioni 506 ms a ogni ridisegno (ora calcolati una volta per elenco, `remember`); 200 tracce da 500 punti scrittura 436 ms, 40 `info` 136 ms, 30 linee per la mappa 88 ms, tutte e 200 319 ms; 50 viaggi scrittura 93 ms, elenco 69 ms (tetto di 50 rispettato) |
| 93 accessibilità | parziale | gli stessi test: ogni cosa che si tocca ≥ 48 dp, con etichetta, nell'ordine del focus = ordine di lettura. Corretti in Mappe: bottoni `Wide` e chip (`PageChip` di Mappe, minimo 48 dp: i chip erano 35 dp), campi di Vai, righe «recenti», icona dell'elenco, righe fermata. Non toccati: quadrati dei colori (40 dp, sei da 48 non entrano in 320 dp), le altre finestre non nei test |
| 96 energia | fatta (script) | `tools/maps-energy.sh [minuti] [gpx]`: batteria e riga `Uid` di `batterystats` prima e dopo; provata su emulatore (nessun modello di consumo: righe vuote). Non provata su telefono |
| 97 Salute di Mappe | fatta | Opzioni › Mappa e dati › «Salute di Mappe»: conteggi, richieste, errori e tempi per servizio, memoria, figure in cache, registro |
| 98 segnala un errore | fatta | un tocco: testo con versione, Android, conteggi, tempi, ultime 30 richieste e le prime righe dell'ultimo crash ripulite da numeri con decimali, da condividere (mai inviato da solo); test: nessuna coordinata |
| 99 eccezioni in guida | fatta | `NavCrash`: gestore messo davanti a quello che c'è (poi `CrashLog` e Android: il crash non è nascosto); in guida salva `nav.json` e lascia un segno; al riavvio la guida riprende e dice «Mappe si è chiusa durante la guida». Test del gestore e del segno; non provato con un crash vero |
| 100 documento tecnico | fatta | `docs/tecnico-mappe.md`: architettura, flussi (richiesta, guida), tetti di rete, dati, mezzi e sveglie, test, come aggiungere |

### Scelte
- Tre opzioni nuove, tutte spente (`RequestLog` in Mappa e dati, `RoundPosition` e `SecureScreen` in Privacy), con «i» in 6 lingue, righe in `impostazioni-mappa.md`, README, `DOCUMENTAZIONE.md`. Nessuna libreria, nessuna richiesta nuova tranne la pagina «più tardi» anticipata (MT77).
- Il minimo di 48 dp è un `PageChip` e un `Wide` di Mappe (stesso nome, nel pacchetto `maps`): i chip delle altre pagine del launcher non cambiano. Cambia l'aspetto di Mappe (chip più alti).
- Il registro tiene solo il percorso dell'endpoint: le parti con cifre (coordinate, id) diventano «…».
- `LayerGroups` rende testabile la cache; `MapsScreen.kt` perde il blocco degli overlay.

### Test
Verdi: `*Maps*`, `*Settings*`, `*TranslationsTest`, `*BackgroundManifestTest` (2511 prove, 0 errori; `check-translations.py` ok). Nuovi: `MapsLayersTest` 4, `MapsSafetyTest` 28, `MapsLoadTest` 3, `MapsScreens*` 16, `MapsFit*` +6 per lingua/grandezza. APK release 26.11.10B ricostruito e provato sull'emulatore (e2e, guida simulata, overlay).

### Rischi aperti
- Con lo stile scuro (CARTO) le tessere dell'emulatore mostrano «API KEY REQUIRED»: il server dello stile ora vuole una chiave (non toccato, fuori da questa sessione).
- `OptionsDialog` intero in `MapsFit` spezza una parola in etichette vecchie a 1,3× e oltre in de/es/fr/it/pt (`MetroToggle`, componente condiviso): non incluso nei test, da sistemare con la sessione grafica.
- Quadrati dei colori a 40 dp; `MapsScreens` copre solo Esplora (barra in alto), Vai e Salvati; MT77, MT78 (reboot vero), MT99 (crash vero), MT96 e MT92 non provati su telefono; i tempi di MT92 sono della JVM.
- `SafeClock` non vede una data cambiata a telefono spento; `BOOT_COMPLETED` ora ha un secondo ricevitore del launcher.
- La pagina «più tardi» anticipata è una richiesta in più (dichiarata nei documenti).

## G1 Mappa, segnaposto, ricerca, controlli, foglio e scheda (MG1–MG45, MG94–MG96)

File nuovi in `maps/`: `MapsStyle.kt` (palette Metro di sistema, scala 12/14/16/20/24/32/42, `TOUCH_DP`, colore per categoria, `ink` bianco/nero a 4,5:1), `MapsPlaceUi.kt` (quattro quadrati, fascia, stato orari colorato, barre dei giorni, riga info, mini mappa, credito OSM, `EmptyState`). Cambiati: `MapsSupport.kt` (`pin`, `PinSize`, `SquarePulse`, freccia di `LocationDot`, `MetroScale`, `zoomBlur`, `labelled` con alone chiaro/scuro), `MapsTiles.kt` (`MapFilters`, `FadingTiles`, stili Metro e Scuro), `MapsChrome.kt` (ricerca 56 dp, chip, `MapsBar`, `MeState`, `ZoomBadge`), `MapsSheet.kt`, `MapsLayers.kt`, `MapsPlaces.kt` (`OpeningHours.week/status`), `MapsDialogs.kt`, `MapsScreen.kt`. Test: `MapsStyleTest` (5), `MapsLookTest` (19), `MapsFit*` (nuovi: opzioni, scheda con orari, in caricamento, senza telefono, risultati a gruppi e vuoti, stato vuoto, barra, numero di zoom, chip, ricerca ridotta, pulsanti). Opzioni nuove (gruppo Look, 6 lingue, «i», docs): `search_shrink` (spenta), `cascade` (accesa).

**CARTO scuro (MG15).** Verificato con una richiesta sola: `a.basemaps.cartocdn.com/dark_all/10/544/361.png` risponde 200 ma l'immagine dice «API KEY REQUIRED». Tolto il server: lo stile `dark` (stesso id, la scelta salvata resta) usa le tessere standard di OSM con un `ColorMatrix` (inversione + rotazione della tinta di 180°): acqua blu, strade chiare, nessuna richiesta in più, stessa cache. Anche «Tessere scure col tema scuro» e la mappa di sera in navigazione usano il filtro. Stringhe, «i», privacy, `DOCUMENTAZIONE.md` e `impostazioni-mappa.md` senza CARTO; test che lo cerca in 6 lingue.
**OptionsDialog (finestra Opzioni).** Con testo > 1,15× ogni interruttore va su due righe (etichetta a tutta larghezza, interruttore sotto): `MetroToggle` condiviso invariato. Test `optionsDialog` in `MapsFit` (4 grandezze × 6 lingue, verde).

| Voce | Stato | Note |
|---|---|---|
| 94 scala tipografica | fatta | `MapsStyle.T12..T42`, `snap`; usata nel codice toccato (foglio, chip, ricerca, barra, scheda, righe). Il resto di Mappe (G2) la prende da qui |
| 95 palette Metro | fatta | 16 colori WP, un solo file; `MAP_COLORS`, `ALT_COLORS`, `SLOPE_COLORS`, `ROAD_COLORS`, `TILT_COLORS`, `AGE_COLORS`, colori dei mezzi e `LATE` ora li citano |
| 96 contrasto 4,5:1 | fatta | `MapsStyle.ink` (bianco finché regge 4,5:1, poi nero); test su tutta la palette; segnaposto, chip, tessere e righe lo usano |
| 1 segnaposto Metro | fatta | `pin`: quadrato con numero e punta, àncora sulla punta, in `ArtCache`; risultati, preferiti, Casa/Lavoro, tappe, parcheggi |
| 2 pittogrammi e 3 misure | fatta | `PinSize` piccolo/medio/grande secondo lo zoom (nelle chiavi dei gruppi); colore per categoria (`kindColor`) |
| 3 alone etichette | già fatta, rifinita | alone sottile; chiaro/scuro secondo la mappa |
| 4 pulsazione quadrata | fatta | `SquarePulse`: 3 volte, poi non disegna né chiede nulla; fermo con «riduci animazioni» |
| 5 pallino | fatta | freccia con bordo bianco in movimento (non a riposo da 20 s), cono da fermo |
| 6 cerchio tratteggiato | fatta | |
| 7 scala | fatta | barra 4 dp, testo 14 dp, chiaro sulla mappa scura, sale col foglio; un tocco cambia km/miglia (opzione `miles`) |
| 8 zoom | fatta | bordo 2 dp; pressione lunga = suggerimento (toast) |
| 9 bussola | fatta | quadrato che gira, angolo d'accento al nord; un tocco riporta a nord |
| 10 numero di zoom | fatta | `ZoomBadge` durante il pizzico e dopo i pulsanti, 0,9 s |
| 11 sfocatura | parziale | solo ai pulsanti di zoom, Android 12+, non con «riduci animazioni»; non per il pizzico (costo a ogni frame) |
| 12 tessere mancanti | fatta | quadretti nei toni del tema |
| 13 dissolvenza 150 ms | fatta | `FadingTiles` (da 35% a pieno), si ridisegna solo mentre una tessera entra |
| 14 stile Metro | parziale | stile «Metro»: tessere standard con colori piatti e tinta d'accento (filtro). Strade e blocchi veri richiedono tessere vettoriali: nessun servizio, nessuna libreria |
| 15 filtro per tema | fatta | scuro (inversione), accento (già c'era), chiaro invariato |
| 16 alto contrasto | parziale | filtro di contrasto e saturazione; niente strade più spesse né testo bordato (sono tessere raster) |
| 17 rilievo | saltata | `tile.waymarkedtrails.org/hillshading/` risponde 404 (provato); altri server di rilievo = servizio nuovo |
| 18 ricerca 56 dp | fatta | lente, microfono (se attivo), bordo che si ispessisce al tocco |
| 19, 20 chip | fatta | quadrato col pittogramma, conteggio e spunta, pieno d'accento se i risultati sono di quel tipo |
| 21 ricerca che si riduce | fatta | opzione `search_shrink`, solo al trascinamento con il dito |
| 22 livelli | fatta | miniatura dello stile in uso |
| 23 «Io» | fatta | grigio / accento / pieno con freccia (nuovo pittogramma `arrow`) |
| 24 «Indicazioni» | fatta | la freccia scorre alla pressione |
| 25 barra in basso | parziale | `MapsBar` piatta con barra d'accento sotto la voce attiva; icone del set condiviso (non toccato); con la barra Retro resta quella condivisa |
| 26 barra nascosta | fatta | in navigazione e a foglio aperto (luogo, percorso, mezzi, risultati) |
| 27 maniglia e bordo | già fatta | |
| 28 rimbalzo e tatto | fatta | molla alle 3 altezze, scatto tattile al cambio; secco con «riduci animazioni» |
| 29 intestazione fissa | fatta | nome piccolo in alto quando il grande è uscito (scheda luogo) |
| 30 titolo 32 sp | fatta | |
| 31 fascia | fatta | foto del luogo salvato con gradiente, o riquadro del colore della categoria con il pittogramma |
| 32 quattro quadrati | fatta | Indicazioni (pieno), Salva, Condividi, Chiama (tre senza telefono); vanno su due righe se non c'è posto |
| 33 barre dei giorni | fatta | oggi in accent; `OpeningHours.week` |
| 34 «Aperto · chiude alle 22:00» | fatta | verde / arancio (entro l'ora) / rosso; giorno e ora; `OpeningHours.status` |
| 35 righe info | fatta | quadrato d'accento col segno, tocco inclinato; indirizzo (copia), telefono, sito (solo il nome, una riga), posta |
| 36 mini mappa | fatta | tessere zoom 15 già in uso (cache o stesso server), al massimo ~6, mai prelievo di massa; un tocco la allunga; segue il filtro della mappa |
| 37 credito OSM | fatta | riga con link alla pagina della licenza |
| 38 riquadro numerato | fatta | stesso colore e numero del segnaposto |
| 39 Vicino / Più lontano | fatta | soglia 1 km, solo se ci sono entrambi |
| 40 cascata | parziale | `appear` già c'era; ora disattivabile (opzione `cascade`) |
| 41 stato vuoto | fatta | `EmptyState` (risultati senza corrispondenze con «Mostra tutti», ricerca senza risultati); riusabile da G2 per Salvati |
| 42 scheletri | già fatta | riquadri pulsanti; ora anche per l'indirizzo che arriva (max 6 s) |
| 43 barra di progresso | già fatta | `MetroProgressBar` |
| 44 toast | parziale | banner con icona già c'era; la coda ordinata no (è il toast condiviso del launcher: un messaggio sostituisce l'altro) |
| 45 dialoghi | parziale | `DialogFrame` è già a tutta larghezza; titolo ora 24 sp; pulsanti affiancati non fatti nei dialoghi a un solo pulsante |

**Scelte.** Il disegno vale sul resto: il segnaposto selezionato è un quadrato Metro grande (colore di categoria, rosso se senza), non un pallino. Il pallino «dot» resta solo per l'anteprima del profilo. `onAccentInt` e le tessere/legenda ora usano `MapsStyle.ink`. Nessun commit, versione e «novità» non toccate.
**Non provato.** Pinch con due dita (l'emulatore non lo fa), sfocatura dello zoom, dissolvenza a occhio, barra Retro, TalkBack; schermo grande a 2 colonne (G2, MG97).

## G2 Vai, Salvati, percorso, navigazione, mezzi, impostazioni, schermi (MG46–MG93, MG97–MG100)

File nuovi in `maps/`: `MapsMotion.kt` (durate 200/250/350 ms e curva Windows Phone in un posto solo, `spec`/`open`/`close` che rispettano `LocalReduceMotion`), `MapsGuide.kt` (guida con illustrazioni, legenda con i segnaposto veri, introduzione del primo avvio). Cambiati: `MapsPages.kt` (`MapPivot`, `GoRouteButton`, binario Da/A, tile Casa e Lavoro, tile delle liste, lettere), `MapsLayers.kt`, `MapsSupport.kt` (partenza/arrivo, `dotPath`, ritaglio per Start), `MapsRoute.kt`, `MapsSheet.kt`, `MapsNavUi.kt`, `MapsTransitUi.kt`, `MapsTransitLive.kt`, `MapsNews.kt`/`MapsNewsUi.kt` (`NewsIcon`), `MapsGlyphs.kt` (nuovi segni: alert, works, strike, breakdown, cancel, clock, lock, look, data), `MapsDialogs.kt` (`OptionsDialog`), `MapsChrome.kt` (barra), `MapsScreen.kt`, `data/MiniTiles.kt`. Stringhe nuove (6 lingue): `mg_live`, `mg_timetable`, `mg_opt_find`, `mg_group_on`, `mg_sends`, `minilive_map`; cambiata `mp2_leg_ends`. Nessuna opzione nuova (quindi niente righe in `docs/impostazioni-mappa.md`); nessuna richiesta di rete nuova; versione e «novità» non toccate.

| Voce | Stato | Note |
|---|---|---|
| 46 pivot Vai/Salvati | fatta | `MapPivot`: `HorizontalPager` + `PivotHeader` (titoli grandi, scorrimento con il dito, tocco sul titolo) |
| 47 Da/A tratteggiato | fatta | binario a sinistra: quadrato vuoto in alto, pieno in basso, linea tratteggiata (`rail`); con testo grande il binario sparisce |
| 48 tappe trascinabili | fatta | maniglia a 6 quadratini, il numero («Tappa 1») sopra il nome; il trascinamento c'era già |
| 49 quattro riquadri dei modi | già fatta | `ModeSelector` con il tempo sotto l'icona (opzione `ModeTimes`) |
| 50 «Percorso» fisso | fatta | `GoRouteButton` 56 dp in fondo alla pagina Vai quando c'è un arrivo |
| 51 opzioni con altezza animata | fatta | `AnimatedVisibility` con `MapsMotion.open/close` |
| 52 Casa e Lavoro a piastrelle | parziale | piastrelle grandi con segno e tempo; il tempo è una **stima** («≈», linea d'aria +30% al passo del modo): un percorso vero per ogni piastrella sarebbero richieste di rete in più |
| 53 liste a riquadri | fatta | riquadro di colore con segno e conteggio; si apre con la rotazione turnstile (solo in apertura: si chiude con il chip «‹ Salvati»); durante ricerca e selezione le liste restano come prima |
| 54 stella e swipe | fatta | stella piena sui salvati (tocco = toglie, «Annulla» la rimette), vuota sui «visti di recente» (tocco = salva); swipe rosso Metro |
| 55 intestazioni a lettera | parziale | lettere grandi e striscia di salto a destra con ordine per nome e 12 luoghi o più; la striscia scorre con la sezione (non è fissa sullo schermo) e le lettere sono più basse di 48 dp |
| 56 linea 6 dp | fatta | 6 dp con bordo bianco di 2 dp; alternative grigie tratteggiate (5 dp), anche nelle righe e nei tempi |
| 57 frecce | già fatta | `RouteArrows` ogni ~110 dp di schermo (non ogni N metri: a ogni zoom se ne vedono) |
| 58 partenza e arrivo | fatta | quadrato pieno con bordo bianco / quadrato a scacchi |
| 59 tappe con tratteggio | fatta | prima del percorso una linea tratteggiata unisce le tappe; i segnaposto numerati c'erano |
| 60 tratti | fatta | a piedi puntinato (`dotPath`), auto continuo, mezzi del colore della linea, tratti a piedi dei mezzi puntinati |
| 61 etichetta del tempo | già fatta | `timeLayers`, toccabile; ora grigia sulle alternative |
| 62 tempo enorme | fatta | 42 sp (32 con testo grande) e «Arrivo alle…» leggero accanto (`SheetHeader.aside`) |
| 63 profilo | fatta | era piatto con cursore; aggiunto il quadrato sulla linea dove sta il dito |
| 64 icone grandi | fatta | segno di manovra 40 dp in quadrato d'accento di 48 dp |
| 65 istruzione corrente | fatta | evidenziata; le passate in grigio |
| 66 striscia | già fatta | freccia 64 dp, distanza 44 sp, strada 20 sp |
| 67 corsie | già fatta | frecce disegnate, valide in chiaro |
| 68 cartello del limite | parziale | cartello tondo bianco con anello rosso, **solo con il limite scelto dall'utente**: non ci sono dati dei limiti delle strade |
| 69 velocità | fatta | riquadro 72 dp in basso (dal lato opposto ai pulsanti), rosso sopra il limite |
| 70 tre riquadri | fatta | arrivo, durata, distanza su riquadri |
| 71 arrivo con spunta | fatta | spunta che si disegna in 350 ms, intera subito con «riduci animazioni» |
| 72 notte | parziale | striscia scurita (55% di nero) e testo meno luminoso con la mappa scura di sera; **non** cambia la luminosità dello schermo (è un'impostazione del sistema) |
| 73 inclinazione | già fatta | mappa ruotata nel senso di marcia e posizione sotto il centro (`setMapCenterOffset`); osmdroid non ha l'inclinazione 3D: niente di più |
| 74 ricalcolo | fatta | banda che scorre sotto la striscia, lampo bianco quando arriva il percorso nuovo; ferma con «riduci animazioni» |
| 75 ruota dell'ora | fatta | `MetroTimePicker` del launcher in una finestra (`TimeWheelDialog`) al posto di `TimePickerDialog`; la finestra è disegnata fuori dalla pagina che scorre (dentro, la ruota va in crash: altezza infinita) |
| 76 righe viaggio | fatta | partenza grande (24 sp con testo grande), durata a destra, linee in riquadri |
| 77 linea di fermate | fatta | linea verticale nel colore della linea, quadrati alle fermate, orari a sinistra |
| 78 reale/orario | fatta | `LiveMark`: quadrato che pulsa 3 volte e «In tempo reale», o grigio «Da orario»; nel dettaglio, nel tabellone |
| 79 ritardo/anticipo | fatta | orologio rosso con «+3», verde con «-2» (`Transit.delayText`) |
| 80 tabellone | fatta | ora in colonna a sinistra (88 dp, minimo), poi linea e destinazione; con testo grande la destinazione va sotto |
| 81 mezzi in movimento | fatta | quadrato col numero e freccia ruotata nel senso di marcia (dalla linea); con la mappa ruotata anche il testo ruota (come prima) |
| 82 scia | fatta | tre minuti precedenti, linea che sfuma |
| 83 Notizie a griglia | fatta | riquadro grande + 2 colonne; una colonna con testo grande o parole lunghe; nei riquadri a metà il testo compare quando si apre |
| 84 icone per tipo | fatta | `NewsIcon`: parola della compagnia (`effect`) o parole del testo nelle 6 lingue (sciopero, lavori/deviazione, guasto), cancellata, in ritardo |
| 85 semaforo | fatta | tre quadrati rosso/giallo/verde, acceso quello giusto; nessuno se il feed non dà tempi reali |
| 86 titoli di gruppo | fatta | 24 sp in accent; gli interruttori restano in colonna a destra |
| 87 icona e valore | fatta | segno del gruppo e «3 di 8 attive» |
| 88 ⚠ invia dati | fatta | segno di avviso arancione davanti alle 8 opzioni che mandano dati (`MapsOption.sendsData`), descritto a TalkBack |
| 89 ricerca nelle opzioni | fatta | campo in cima, parole evidenziate; con la ricerca niente pulsanti di gruppo |
| 90 guida a schede | parziale | 3 schede con illustrazione piatta e tre quadrati; si cambia scheda con «Avanti», non con lo scorrimento |
| 91 legenda | fatta | segnaposto, partenza, arrivo, Casa/Lavoro/auto disegnati dallo stesso codice della mappa; linee con bordo, tratteggio |
| 92 curva e durate | fatta | `MapsMotion` (200/250/350 ms, curva `Motion.Decelerate`); usata da animazioni nuove e dalla cascata; la molla del foglio e i 120 ms della pressione restano (non sono durate) |
| 93 pressione | parziale | chip già con `metroPress`; i segnaposto dei risultati (`PinsLayer`) rientrano al 88% mentre il dito è sopra; gli altri `Marker` di osmdroid (preferiti, Casa) no |
| 97 foglio a sinistra | fatta | 400 dp (60% dello schermo se più stretto) con bordo, schermo largo o orizzontale |
| 98 orizzontale | fatta | barra con segno e parola affiancati (48 dp); Da e A su una riga (da 560 dp, senza tappe) |
| 99 riquadro Start | parziale | faccia `Picture` del riquadro Mappe: il ritaglio della mappa vista per ultima, scritto alla chiusura solo con l'interruttore del riquadro acceso e lo schermo non segreto, in cache; il riquadro lo gira insieme alle altre facce. Spento di base come gli altri. Non provato sullo Start dell'emulatore |
| 100 primo avvio | fatta | 9 quadrati entrano dai lati e si compongono, segno al centro e nome sotto, 1,4 s, tocco per saltare; una volta (`seen("intro")`), mai per chi ha già visto la guida; con «riduci animazioni» non compare |

**Scelte.** Il disegno vale sul resto: il binario Da/A e le etichette sopra i valori tolgono larghezza ai pulsanti, quindi con testo grande il binario sparisce e i pulsanti vanno sotto le parole. Il pivot è un vero `HorizontalPager` (le due pagine sono composte solo quando si vedono). `ALT_COLORS` ha un solo colore (grigio): le alternative non si distinguono più dal colore ma dal tempo sulla linea. `finishFlag` e `startRing` hanno tenuto il nome ma disegnano quadrati.
**Test.** `MapsFit*` (27 classi: 6 lingue × 4 grandezze, più due orizzontali 1000×900 dp): 14 prove nuove (pivot, pulsante fisso, opzioni aperte, Salvati con piastrelle/lettere/lista aperta, striscia in ricalcolo di notte, velocità, ruote dell'ora, segni di tempo reale, dettaglio con linea di fermate, notizie a griglia, guida, legenda, ricerca nelle opzioni); le prove di prima tengono. `MapsG2Test` (10): segni delle notizie nelle 6 lingue, anticipo, durate, direzione e scia di un mezzo, opzioni con ⚠, trascinamento, faccia del riquadro Start. Eseguiti: `*Maps*`, `*Settings*`, `*TranslationsTest`, `*MiniTile*`, `*Start*` (3718 prove, tutte verdi), `tools/check-translations.py`.
**Provato su emulatore** (release, Milano finta): Vai (con mezzi), Salvati, percorso con bordo e frecce, guida simulata (striscia scura di notte, velocità, tre riquadri), mezzi con dettaglio e linea di fermate, ruota dell'ora, Notizie e Linee, Opzioni, Legenda, orizzontale (barra, foglio a sinistra, Da/A in riga). **Non provato**: alternative grigie (il percorso di prova ne aveva una), notizie con avvisi veri (Milano non ne pubblica), spunta dell'arrivo, ricalcolo, introduzione del primo avvio, faccia con la mappa sullo Start, schermo grande 600 dp, TalkBack.
**Rischi aperti.** La striscia di lettere e i tempi stimati di Casa/Lavoro sono approssimazioni; sullo schermo del percorso in navigazione il riquadro della velocità si sovrappone alla barra della scala (resta sotto, non copre pulsanti); `MapsFit` orizzontale usa un'altezza fittizia di 900 dp.

## F1 F-Droid: icone, righe, griglia, pivot, ricerca, filtri, categorie, novità, dettaglio (FG1–FG50, FG84–FG86)

File nuovi in `fdroid/`: `FdStyle.kt` (FG84–86: stati, accent per il testo piccolo, scala, colore dominante, giorni, motivo di «Per te»; riusa `maps/MapsStyle` senza copiarla), `FdHome.kt` (riquadri delle categorie, app del giorno, caroselli, gruppi della ricerca, pagina intera), `FdShots.kt` (schede a pivot, riquadri dei fatti, banda del download, screenshot a carosello e a schermo intero). Cambiati: `FdroidLists.kt` (icona, riga, cella, lista, rail, scheletro, pillole, riquadro A–E), `FdroidScreen.kt`, `FdroidPages.kt` (chip dei filtri, ordine, scheda rapida, opzioni), `FdroidDetail.kt`, `FdImages.kt` (colore dominante, `peek`), `FdStore.kt` (`gridCols`), `FdGuardUi.kt`, `FdUpdatesPage.kt`, `FdListsUi.kt` (stati vuoti), 14 stringhe nuove in 6 lingue, `docs/DOCUMENTAZIONE.md`. Test nuovi: `FdStyleTest` (17), `FdFitTest` (17 prove × 24 classi: 6 lingue × testo 1, 1,3, 1,6, 2), `FdListLoadTest` (3: 4000 app finte).

| Voce | Stato | Note |
|---|---|---|
| 1 fondo nel colore dominante | fatta (senza ombra interna) | `FdStyle.dominant` su un bitmap di 16×16 px, il colore più frequente tra quelli con colore (grigi e trasparenze sono sfondo), calcolato una volta e salvato in `fd_tones` (SharedPreferences, un intero per icona), niente richieste in più; fondo al 28% e bordo di 1 dp. L'ombra interna è saltata: regola «niente ombre» |
| 2 segnaposto lettera + pittogramma | fatta | lettera grande e segno della prima categoria (`FdStyle.categoryGlyph`, un carattere, non un'icona vettoriale) |
| 3 dissolvenza e rimbalzo 0,9→1 | fatta | solo se l'icona arriva dopo il primo disegno (`FdImages.peek` non la trova): molla con rimbalzo, non parte con «riduci animazioni» |
| 4 maschera a quadrato | già fatta | nessuna icona ha cerchio o angoli arrotondati |
| 5 icona 96 dp con bordo di 1 px | fatta | intestazione del dettaglio (si riduce scorrendo, F115) |
| 6 riga: icona 56, nome 20 Light, 2 righe, versione e dimensione a destra | parziale | icona 36/48/56 dp secondo la densità, nome 20 Light, riassunto a 2 righe. Versione e dimensione restano sotto il nome (opzioni «versione» e «dimensione», spente di base): a destra stringerebbero il nome con testo grande |
| 7 pillole di stato | fatta | `FdPill`: Installata (accent), Aggiornamento (ambra), Nuova (verde), Ignorata (grigio), non compatibile (rosso), testo nero o bianco per 4,5:1 (`FdStyle.ink`) |
| 8 barra accent per l'aggiornamento | fatta | 3 dp a sinistra della riga |
| 9 scudo/triangolo per tracker e anti-feature | parziale | triangolo arancio «⚠ nome +n» per ogni anti-feature; «✓ nessun accesso a internet» in verde al posto dello scudo (nessun carattere di scudo che tutti i font abbiano) |
| 10 ultimo aggiornamento relativo | fatta | «◷ 2 giorni fa» sotto il riassunto (non nella densità compatta) |
| 11 riquadro A–E | fatta | `FdGrade` nella riga, solo per le app con permessi o anti-feature note. Regola già in `FdGuard.privacyGrade` (permessi a rischio alto per gruppo + anti-feature, −1 senza internet) con il suo test in `FdSecurityListsTest`; qui i colori A–E (`FdStyle.grade`) con test di contrasto |
| 12 swipe con icone che crescono | parziale | già fatto (F106): destra preferita, sinistra ignora; ora la stella e il segno di stop crescono con il dito. Non installa: l'installazione resta con la conferma |
| 13 pressione lunga con zoom dell'icona | fatta | la scheda rapida ha l'icona da 96 dp e il riassunto |
| 14 righe alternate | fatta | tinta al 7% sulle righe dispari |
| 15 densità 72/64/52 | fatta | altezza minima 72/64/52 dp con icona 56/48/36 (Opzioni › Densità, F102) |
| 16 griglia a riquadri quadrati | fatta | `FdCell`: icona grande (fino a 96 dp) su riquadro, stato nell'angolo con segno e colore |
| 17 griglia 2/3/4 colonne con interruttore | fatta | `FdStore.gridCols` (Opzioni › Colonne della griglia, come la densità: solo nella finestra Opzioni, nessuna riga in Impostazioni perché non è un interruttore) e chip «Griglia/Elenco» nella pagina Novità e nella ricerca |
| 18 riquadri vivi con screenshot | saltata | richiede di scaricare screenshot per l'elenco: una richiesta di rete in più per app (vietato). Il «Live» è di F2 (FG94) |
| 19 lettera grande e rail con evidenziazione | fatta | intestazioni a 32 sp in accent; la lettera sotto il dito è piena d'accent |
| 20 bolla con la lettera | fatta | riquadro 64 dp con la lettera a 42 sp accanto al rail |
| 21 scheletri con scorrimento orizzontale | fatta | banda più chiara che scorre ogni 1,8 s, letta solo nel disegno; ferma con «riduci animazioni» |
| 22 stati vuoti con pittogramma | fatta | `FdEmpty` (72 sp) per Novità, Installate, Aggiornamenti, Preferiti, Ricerca |
| 23 banda accent con percentuale e velocità | parziale | la barra e i byte c'erano; aggiunta la velocità media («… · 2,1 MB/s») dopo 2 s. La barra è quella di sistema Metro, non una banda più sottile |
| 24 titoli del pivot con pagina vicina | già fatta | `HubPager` (panorama): titolo che scorre più lento e un pezzo della pagina dopo |
| 25 contatori sul pivot | parziale | numero accanto ai titoli «Aggiornamenti» e «Download»; non pillola: il titolo del pivot è una stringa del componente comune |
| 26 barra con Cerca, Filtro, Ordina, Altro | già fatta | aggiunto il segno «attivo» anche alla ricerca aperta |
| 27 «F-DROID» con sottotitolo e conteggio | parziale | titolo grande già in `HubPager`; la riga del catalogo («Catalogo del … · N app») ora è in accent |
| 28 ricerca con lente e ×, suggerimenti a chip | fatta | lente a sinistra, × per svuotare, chip con «⌕» |
| 29 evidenziazione del testo trovato | già fatta | F68 |
| 30 risultati raggruppati | parziale | prima Categorie e Sviluppatori che le parole nominano, poi App; i sviluppatori vengono dai risultati (non da tutto il catalogo), un tocco cerca `by:` con la parola più lunga del nome (`by:` conosce una parola sola) |
| 31 microfono con onda animata | saltata | il riconoscimento è un'attività di sistema: l'app non sa quando ascolta, e un'onda finta sarebbe un inganno |
| 32 filtri a tutta pagina con «Mostra N» | fatta | `FdFullPage` (finestra a schermo intero); N è il numero della lista che l'utente vedrà |
| 33 chip rimovibili e «Azzera» | fatta | un chip per filtro, un tocco lo toglie |
| 34 ordina con freccia che ruota | fatta | la freccia dell'ordine gira di 180° (istantanea con «riduci animazioni») |
| 35–37 categorie a riquadri, colore stabile, «Tutte» su due colonne | fatte | colore dalla palette Metro con hash dell'id, segno bianco o nero (4,5:1), nome, numero |
| 38 icone minuscole delle 3 app più recenti | fatta | `newestByCategory`: un solo passaggio sulla lista già letta; tre icone da 20 dp |
| 39 app del giorno con screenshot sfocato | parziale | app del giorno in grande (`ofTheDay`, stessa per tutto il giorno, con icona, senza anti-feature, installabile); sfondo = colore dominante dell'icona, non uno screenshot (sarebbe una richiesta in più) |
| 40 caroselli | fatta | «Aggiunte» e «Aggiornate di recente», 14 icone da 72 dp, nelle schede Nuove e Aggiornate senza filtri |
| 41 intestazioni di giorno | fatta | Oggi, Ieri, Questa settimana, poi mese e anno |
| 42 «Per te» con motivazione | parziale | «Come X, che usi»: l'app installata che condivide più categorie (`FdStyle.likeness`); è la sola ragione che si calcola in locale |
| 43 intestazione del dettaglio | fatta | icona 96, nome 32 Light, sviluppatore in accent, versione e pacchetto |
| 44 pulsante principale a tutta larghezza | parziale | a tutta larghezza e cambia testo (Installa, Aggiorna, Apri); «e apri» è una riga sotto. Non cambia con lo scorrimento (la barra con Installa compatto è FG61, di F2) |
| 45 installa diventa barra di progresso | fatta | `FdBand`: banda piena d'accent al 60% con percentuale, velocità e tempo scritti sopra, poi compare «Apri» (era già così a fine installazione) |
| 46 quattro riquadri di fatti | fatta | dimensione, versione, aggiornamento, licenza, 2×2 |
| 47 schede come pivot con barra accent | fatta | `FdTabs` (tag `fd:tab:N` invariati) |
| 48 screenshot in carosello con quadratini | fatta | bordo netto di 1 dp e un quadratino per immagine |
| 49 screenshot a schermo intero | fatta | `FdShotViewer`: due dita per ingrandire (1–5×), un dito sposta se ingrandita, swipe laterale tra le immagini, trascina in basso per chiudere. Usa la cache già scaricata. Provato a mano solo la parte di disegno; i gesti non hanno test (Robolectric non li riproduce bene) |
| 50 «Leggi tutto» animato | fatta | `animateContentSize` (non con «riduci animazioni»); link accent senza sottolineatura (già) |
| 84 palette di stati | fatta | `FdStyle.update/fresh/warn/muted` (colori di sistema Metro di `MapsStyle`); `readable()` li porta a 4,5:1 sul tema chiaro e scuro; test su tutti e due i fondi |
| 85 varianti dell'accent | fatta | `accentText()`/`readable()`: test con tutti i 16 colori della palette su nero e bianco |
| 86 scala tipografica unica, interlinea 1,4 | fatta | `FdStyle.SCALE` = scala di Maps (test di uguaglianza), `FdStyle.line()` per le descrizioni lunghe. I testi già scritti a mano con altre misure (15, 17, 13 sp) non sono stati toccati: sono ovunque nel codice di F-Droid |

### Scelte
- Colori e scala da `MapsStyle` senza spostarlo: `FdStyle` lo usa (è `internal`, stesso modulo). `FdColors` ora punta a `FdStyle`.
- Nessuna opzione nuova tranne le colonne della griglia: pillole, riquadro A–E, righe alternate e colore dominante sono sempre accesi (non cambiano che cosa si può fare e non mandano dati).
- La riga ha 10 dp a sinistra per la barra dell'aggiornamento; le intestazioni restano a filo.
- `FdRow` non cambia firma (le righe alternate sono nel contenitore di `FdList`).

### Test
Verdi `*Fd*`, `*Fdroid*`, `*Settings*`, `*TranslationsTest`, `*MiniInfo*` (788 prove, 0 errori; dentro `FdStyleTest`, `FdFitTest` 408 prove, `FdListLoadTest`). Emulatore (release, catalogo vero di 5003 app scaricato dentro l'app): Novità con app del giorno e caroselli, elenco, griglia, categorie a riquadri anche con testo 1,6, ricerca con gruppi, filtri a pagina intera con «Mostra N» e chip, dettaglio con schede e riquadri; tema scuro (il chiaro è coperto dai test di contrasto, non guardato a schermo); screenshot del dettaglio non provati a schermo (opzione spenta, serve rete); 4000 app finte: la lista disegna al più 40 righe e il primo fotogramma in Robolectric è sotto 0,3 s, i titoli di 4000 app si fanno in 0,03 s. Nel `FdFitTest` due prove (Opzioni e pannello dei filtri) ignorano le parole con trattino: ci sono rotture di parola già prima (le etichette «anti-funzionalità», «Shizuku-Werkzeuge»), in IT, FR, ES, PT, DE, anche a testo normale. Non sono state corrette: sono stringhe e componente `MetroToggle` comuni.

### Rischi aperti
- Rotture di parola nelle etichette lunghe dei commutatori (sopra).
- I gesti dello schermo intero (pizzico, trascinamento) non hanno prova automatica.
- Il carattere «◷», «⚠», «⌕» dipende dal font del telefono; provati sull'emulatore.

## F2 F-Droid: dettaglio, installazione, aggiornamenti, depositi, opzioni, tema, schermi (FG51–FG100)

File nuovi in `fdroid/`: `FdG2.kt` (regole pure: segmenti del rischio, salute, lunghezze delle barre, «Nuovo», QR di un deposito, ordine della coda, gruppi delle opzioni; `FdG2Text`: prima frase, hash a gruppi, servizio delle donazioni), `FdDetailUi.kt` (riquadri anti-feature, barra del rischio, intestazioni dei permessi, linea del tempo, note, riquadro hash, griglia correlate, link, donazioni, barra in alto), `FdInstallFx.kt` (tre quadrati, errore, spunta, dettagli), `FdFx.kt` (`FdSwitch` a due righe, quadrati di passo, barra a segmenti, spunta che si disegna, segno offline, cascata, «torna su», barre piatte, semaforo della guardia), `FdTileArt.kt` (immagine della faccia del riquadro Start). Cambiati: `FdroidDetail`, `FdroidLists`, `FdroidPages`, `FdUpdatesPage`, `FdGuardUi`, `FdDiagUi`, `FdroidScreen`, `FdTransfers` (`rank`, `move`), `FdStore` (opzione `one_hand`, `lastVisit`), `FdShortcuts`, `FdDownloadService`, `FdBackground`, `ui/components/PullRefresh.kt` (parametro `orbit`, gli altri usi invariati), `data/AppShortcuts.kt` + `AppContextMenu.kt` (icona della scorciatoia), `data/MiniTiles.kt`, `Glyph.FDroid` (+ `Glyphs`, `MetroCatalog`, `Shortcuts`, `AppListScreen`, `AppSearch`), `ic_stat_fdroid` e tre `ic_fd_*`. Stringhe nuove in 6 lingue (`strings_fdroid_g2.xml`, `infom_fd_one_hand`), `MiniInfoTable`, `docs/DOCUMENTAZIONE.md`, `docs/impostazioni-mappa.md`. Nessuna libreria, nessun permesso, nessuna richiesta di rete nuova, nessun campo in `LauncherSettings`.

| Voce | Stato | Note |
|---|---|---|
| 51 anti-feature a riquadri | fatta | arancio, rosso per le peggiori; un tocco apre la spiegazione |
| 52 rischio a 3 segmenti | fatta | `FdRiskBar` |
| 53 permessi per famiglia | fatta | quadrato d'accento 48 dp con segno, nome, conteggio |
| 54 versioni su linea del tempo | fatta | `FdRail`: punto quadrato, linea, note a scomparsa |
| 55 installata / consigliata | fatta | due pillole di colori diversi |
| 56 firma e hash | fatta | riquadro a larghezza fissa, gruppi di 8, «Copiato» sul riquadro (più il messaggio di prima) |
| 57 correlate a 2 colonne | fatta | `FdCell` in due colonne |
| 58 link a riquadri | fatta | etichetta e host in piccolo (a capo ai punti) |
| 59 donazioni | fatta | segno e colore del servizio dalla palette Metro; non i loghi |
| 60 transizione dalla lista | già fatta (parziale) | `TurnstileHost` c'era; l'icona che vola non è stata fatta |
| 61 barra in alto | fatta | compare dopo 160 dp di scorrimento, con icona e pulsante compatto |
| 62 sfumatura dell'icona | fatta | colore dominante al 16% |
| 63 tre quadrati | fatta | scarico/verifico/installo, quello in corso si riempie |
| 64 progresso a segmenti | fatta | 20 segmenti, «12 MB di 48 MB · velocità · tempo» |
| 65 errore | fatta | quadrato rosso con «!», causa, «Riprova», «Dettagli» (finestra) |
| 66 «Installata» | parziale | spunta che si disegna sì; la vibrazione c'era già (`done_feedback`) |
| 67 coda riordinabile | fatta | ▲▼ per i download in attesa; pausa e ripresa c'erano |
| 68 notifica | parziale | icona monocromatica propria, colore dell'accent, Pausa e Annulla (già); niente «Riprendi» (il servizio si ferma con la pausa) |
| 69 Aggiornamenti: intestazione | fatta | titolo, numero grande, «Aggiorna tutto» in cima |
| 70 attuale → nuova | fatta | con dimensione |
| 71 novità a scomparsa | fatta | prima frase in evidenza, resto sotto «Mostra di più» (dettaglio, versioni, «Novità») |
| 72 Ignorate | già fatta | sezione «Messe da parte» ripristinabile; ora righe attenuate |
| 73 salute | fatta | attiva (<1 anno), rallenta (<2), abbandonata (oltre 2) nell'elenco Installate |
| 74 spazio usato | parziale | barra a parti con la dimensione dei pacchetti del catalogo, non dei dati |
| 75 barre proporzionali | fatta | ordinando per dimensione (Installate › Spazio, ricerca per dimensione) |
| 76 depositi | fatta | quadrato verde/rosso/grigio, stato, «aggiornato …» |
| 77 aggiunta a passaggi | fatta | tre passi con indicatore |
| 78 scansione QR | fatta | `CodeScanDialog` del Portafoglio (mirino a 4 angoli, permesso già nel manifest); legge `https://…/repo?fingerprint=` e `fdroidrepos://`; non provata con una fotocamera vera |
| 79 opzioni a gruppi | fatta | 7 gruppi con titolo grande; sotto ogni interruttore la prima frase dell'«i» |
| 80 tour | fatta | illustrazioni piatte e quadrati di pagina |
| 81 benvenuto | fatta | quattro riquadri che si compongono e «Inizia» |
| 82 guardia | fatta | semaforo + app con profilo D/E (pagina Installate) |
| 83 diagnostica | fatta | barre dei tempi e della rete/spacchettato |
| 84–86 | già fatte da F1 | |
| 87 testo al 200% | fatta | tutte le schermate nuove nel `FdFitTest`; tolta l'esenzione dei trattini |
| 88 `metroPress` ovunque | già fatta | nessun `clickable` in `fdroid/` |
| 89 cascata | fatta | prime 12 righe, 50 ms; ferma con «riduci animazioni» |
| 90 titolo del pivot | già fatta | `HubPager` |
| 91 «torna su» | fatta | quadrato 48 dp dopo 3 schermate, sparisce nel lancio veloce |
| 92 tira per aggiornare | fatta | freccia → puntini in orbita (solo F-Droid, `orbit`) |
| 93 «Nuovo» | fatta | app aggiunte dopo l'ultima visita (data solo sul telefono) |
| 94 riquadro Start | parziale | il numero c'era; ora una faccia con tre quadrati colorati (colore dell'icona, lettera), non le icone vere (servirebbero richieste di rete); spento di base come gli altri |
| 95 scorciatoie | fatta | icone piccole, «Download»; il menu dell'elenco app le disegna per tutte le app |
| 96 schermo largo | già fatta | lista a sinistra, dettaglio a destra |
| 97 orizzontale | parziale | disposizione icona e pulsanti a sinistra, schede a destra sotto i 600 dp; sopra (telefono in orizzontale) vale lo schermo largo |
| 98 una mano | parziale | i pulsanti principali erano già in basso; opzione `one_hand` (spenta): tirare giù apre la ricerca |
| 99 offline | parziale | segno e banner «Offline. Dati di…» nella riga del catalogo, non nel titolo del pivot |
| 100 icona propria | fatta | `Glyph.FDroid` (quadrato con freccia nel vassoio) e `ic_stat_fdroid` monocromatica |

### Scelte
- Un'opzione sola nuova (`one_hand`); il resto non cambia che cosa si può fare.
- `FdSwitch` (etichetta su una riga, comando sotto) sostituisce `MetroToggle` solo dentro F-Droid: le parole lunghe non si spezzano più; il componente comune è com'era.
- Colori dei servizi di donazione dalla palette Metro, nessun logo.

### Test
Verdi `*Fd*`, `*Fdroid*`, `*Settings*`, `*TranslationsTest`, `*MiniInfo*`, `*MiniTile*`, `*Glyph*`, `*Shortcut*`, `*Menu*` (1255 prove prima di due correzioni di adattamento, poi `*FdFit*` 24 classi × 31 prove verdi). Nuovi: `FdG2Test` (10), 14 prove nel `FdFitTest` (6 lingue, testo 1, 1,3, 1,6, 2). Emulatore (release, catalogo vero): dettaglio con anti-feature, versioni, permessi, tecnica, correlate, barra in alto allo scorrimento, Aggiornamenti, Installate (semaforo, barra, salute), Opzioni a gruppi, testo 1,6, orizzontale. Non provati a schermo: installazione (serve il permesso «installa app», impostazione di sistema non toccata), tema chiaro, tour, depositi, scansione QR, notifica, riquadro Start.

### Rischi aperti
- Le Opzioni (finestra) ora sono lunghe: 7 gruppi con descrizione.
- Il QR non è stato letto con una fotocamera vera.
- Nel tema chiaro e nel tour non c'è prova a schermo (c'è il test di adattamento).

## P1 Chiusura dei «parziali» di Mappe

File nuovo: `app/src/test/java/com/metrowin/launcher/MapsP1Test.kt` (30 prove). Cambiati: `MapsData.kt` (`renameList`, `toll`/`setToll`, `currency`, `changeSealing`), `MapsSafe.kt` (`SealedFiles`), `MapsTracks.kt`, `TrackService.kt`, `MapsJourney.kt`, `MapsJourneyUi.kt`, `MapsListsUi.kt`, `MapsPages.kt` (`WayTimes`, `RenameList`), `MapsSheet.kt`, `MapsGuide.kt`, `MapsLayers.kt` (`PressMarker`), `MapsDialogs.kt` (`Panel` con `PanelAction`), `MapsNav.kt`, `MapsSupport.kt` (`ToastQueue`), `MapsScreen.kt`.

| Voce | Stato | Note |
|---|---|---|
| 1 Funzione 5, rinomina lista | fatta | `MapsStore.renameList`: sposta luoghi e segno (il segno nuovo si scrive per primo), rifiuta nome vuoto o già preso (senza badare alle maiuscole; solo cambiare le maiuscole è ammesso). Pulsante «Rinomina» nella lista aperta. Provata a schermo (lista vuota «To try» → «Vacanza») |
| 2 MT42 alleggerisci traccia | fatta | «Semplifica» c'era (copia nuova, originale intatto). Aggiunto «Sostituisci l'originale» con conferma («L'originale va perso: N punti diventano M»): `MapsTracks.replace` scrive il file accanto e lo rinomina; mai sulla registrazione in corso. Forma: ogni punto originale entro la tolleranza dalla nuova linea (test) |
| 3 MT45 tracce e viaggi cifrati | fatta | `EncryptSpecial` ora copre anche tracce e viaggi (`enc1:` + testo, `SealedFiles`). Il cambio controlla ogni file (si fa e si rilegge) prima di scrivere; poi file per file, ciascuno atomico. I lettori prendono le due forme, quindi uno stop a metà non nasconde nulla. Chiave persa o Keystore che fallisce: nulla cambia e l'opzione resta com'era. La registrazione in corso non si tocca: si cifra alla fine. Spenta di base. Testo dell'opzione e «i» aggiornati in 6 lingue |
| 4 MT41 indice a griglia | fatta | `favoritesNear` ora nella scheda del luogo: «Nei dintorni» mostra i tuoi luoghi salvati entro 1 km (max 6, i più vicini prima; tocco = va al luogo). Provata a schermo («Cortile del Palazzo Reale · 208 m») |
| 5 Funzione 13 Park and Ride | fatta | stazioni nel corridoio della retta (entro 3 km dalla linea, fra 20% e 92%, > 1 km dall'arrivo, > 500 m dalla partenza; binari a meno di 400 m = una); si provano le 3 migliori (vicine alla linea e al 60%): percorso in auto + viaggio Transitous per ciascuna, si tiene quella che arriva prima. Tetto: 1 ricerca stazioni + 3 + 3 richieste, una volta per tocco. Il tratto in auto resta disegnato e ha il pulsante «Guida fino alla stazione» (navigazione vera con `NavSession`, destinazione la stazione; il foglio dei viaggi torna a fine guida). **Non provata a schermo**: dalla pagina Vai con un piano, il foglio del percorso nasconde la barra e non ho trovato un modo affidabile con adb di arrivare al pulsante; provate le parti pure (corridoio, scelta) |
| 6 Funzione 18 costo | fatta | biglietto per linea (chiave `azienda|linea`; il prezzo della linea vale al posto di quello dell'azienda, le altre linee dell'azienda dividono il prezzo dell'azienda, una volta); pedaggi ricordati per strada (estremi a 3 decimali, ultime 30); valuta = testo libero di 4 caratteri, mai conversioni. Provata a schermo la parte in auto (pedaggio 5 → «Cost: 5.00 CHF»); la parte mezzi solo nei test |
| 7 Funzione 52 / MG52 | fatta | con `ModeTimes` acceso, aprendo Salvati: un percorso OSRM per Casa e uno per Lavoro, tenuti 10 minuti (`WayTimes`, chiave modo+posizione a ~100 m); senza, resta «≈». Nessun ciclo. Il tocco sul riquadro apre il luogo (nessuna richiesta in più). Provata a schermo (tempo senza «≈») |
| 8 MG55 striscia di lettere | fatta | bersagli da 48 dp (larghezza e altezza), spaziati in modo uniforme lungo la lista (ogni lettera ha intestazione e almeno un luogo, ≈ 100 dp, quindi le lettere entrano sempre) |
| 9 MG72 notte | fatta | con `Dim` e la guida accesa, la finestra di Mappe chiede 0,1 di notte (dal tramonto vero) e 0,2 di giorno (`WindowManager.LayoutParams.screenBrightness`, nessun permesso, nessuna impostazione del sistema); «i» di `Dim` aggiornato |
| 10 MG90 guida | fatta | `HorizontalPager`: si scorre o si preme «Avanti» (senza animazione con «riduci animazioni»). Provata a schermo |
| 11 MG93 pressione | fatta | `PressMarker` (sottoclasse di `Marker`): rientra all'88% verso il suo punto mentre il dito è sopra, come i risultati. Tutti i marker passano da `OverlayEnv.marker`. Non verificata a schermo (effetto di 140 ms) |
| 12 MG44 coda toast | fatta | `ToastQueue` in Mappe: un messaggio per volta (2,5 s), lo stesso due volte di fila è uno, al massimo 4 in attesa. Il toast condiviso non è toccato; restano fuori i toast mostrati direttamente da servizi e altri file |
| 12 MG45 pulsanti affiancati | fatta | `Panel` accetta una `PanelAction`: azione e «Chiudi» affiancati (uno sopra l'altro sopra 1,15 di scala del testo). Usata in: servizi, modifica luogo, salva viaggio, posizione spenta, mezzi (chiedi), extra del percorso. Gli altri dialoghi hanno più di due azioni. Provata a schermo (mezzi) |
| 13 MG11 sfocatura nel pizzico | non fatta | sfocare a ogni fotogramma del pizzico costa a ogni frame e non esiste una strada a costo zero: resta solo ai pulsanti di zoom |
| 14 MT59/MT58 map-matching | non fatta | il servizio `match` dell'OSRM pubblico esiste (risponde), ma servirebbe mandare la traccia GPS a un server di terzi durante la guida (⚠, nuova opzione, tetto, lettore della risposta) e non risolve da solo le strade parallele senza la rete delle strade: `NavMath.match` già usa direzione e avanzamento. Servirebbe la rete delle strade |
| 14 MT72 strada chiusa | non fatta | invariata: l'OSRM non ha `exclude` per punto o area; servirebbe un server proprio |

### Scelte
- Nessuna opzione nuova (valuta e pedaggi sono valori in `MapsStore`, non interruttori); le «i» di `EncryptSpecial`, `ModeTimes` e `Dim` sono più lunghe, in 6 lingue; `docs/impostazioni-mappa.md` e `docs/tecnico-mappe.md` aggiornati (tetti di rete, dati sul telefono).
- La cifratura non dipende dall'opzione in lettura: un file si legge sempre in entrambe le forme.
- Park and Ride: tetto di 7 richieste, scelta per primo arrivo e non per numero di linee (si vede l'effetto vero sul tragitto dell'utente).

### Test
Verdi `*Maps*`, `*Settings*`, `*TranslationsTest` (3694 prove: 26 rosse solo per una mia prova di adattamento che premeva «Applica» senza attendere la comparsa del campo, corretta e rieseguita sulle classi `MapsFitEn1Test`, `MapsFitIt2Test`, `MapsFitDe13Test`). Nuovi: `MapsP1Test` (30), in `MapsFitTest` 10 prove × 25 classi (lingue e grandezze): rinomina (anche nome già preso), dintorni con luoghi salvati, costi per linea con valuta, costo in auto con valuta, Park and Ride con pulsante, posizione spenta, modifica luogo, servizi, tempi veri in Salvati. Provati a schermo sull'emulatore: 1, 4, 6 (auto), 7, 10 e la coppia di pulsanti dei mezzi; 5 non provato (vedi sopra).

### Rischi aperti
- `PressMarker` e la coda dei toast non hanno prova a schermo.
- La cifratura dei file usa la chiave Keystore reale solo sul telefono: nei test c'è un cifrario finto.
- Il foglio di Mappe con un luogo salvato mostra a volte per un istante la mini mappa sotto il titolo durante il trascinamento (già prima di P1, non toccato).
