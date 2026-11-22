# Avanzamento Mappe e F-Droid

Una sezione per sessione, in ordine. Stato: **fatta**, **parziale**, **saltata** (con il motivo).

Punto di partenza (2026-11-19): mini app Mappe e F-Droid di base (ricerca, rotta, preferiti, .mbtiles; catalogo, installa, aggiornamenti manuali), barra di navigazione con colore a scelta. Versione in `app/build.gradle.kts`: 26.11B (codice 66).

## Sessione 1: Mappe M1–M50

File nuovi in `app/src/main/java/com/metrowin/launcher/maps/`: `MapsGeo.kt` (calcoli puri: distanze, coordinate, Plus Code, link, navigazione, raggruppamento), `MapsFiles.kt` (GPX/KML/GeoJSON), `MapsTiles.kt` (stili, provider, cache), `MapsDialogs.kt` (schede), `TrackService.kt` (registrazione tracce). `MapsData.kt` e `MapsScreen.kt` riscritti. Opzioni nel file `metrowin_maps` (`MapsOption`), non in `LauncherSettings`; compaiono in Impostazioni › Mini app (`mini.maps.*`) e in Mappe › Opzioni. Stringhe `mp_*` in 6 lingue, testi «i» `infom_maps_*`, test `MapsGeoTest` (+ `MapsDataTest` aggiornato).

Stato: **fatta** = codice + stringhe + test dove c'è logica + provata (emulatore o test).

| Voce | Stato | Note |
|---|---|---|
| M1 nord/bussola, rotazione | fatta | pulsante «N» ruota con la mappa e la rimette a nord; rotazione a due dita (`RotationGestureOverlay`) non provata con dita vere |
| M2 zoom +/− | fatta | pulsanti Metro a destra; quelli di osmdroid spenti |
| M3 scala | fatta | `ScaleBarOverlay`, in mi con l'opzione |
| M4 tema scuro | fatta | stile «Scuro (CARTO)»; opzione `dark_auto` (spenta) lo usa col tema scuro. Il filtro che inverte i colori era già tolto |
| M5 stili | fatta | standard, ciclabile (CyclOSM: OpenCycleMap vuole una chiave), trasporti (ÖPNVKarte), topografica (OpenTopoMap), scuro; ognuno con il suo credito |
| M6 sentieri | fatta | Waymarked Trails, interruttore a parte |
| M7 ricorda stile e livelli | fatta | |
| M8 doppio tocco / due dita | parziale | doppio tocco = osmdroid; tocco con due dita (zoom −) con una `Overlay` mia, non provato su schermo vero; i pulsanti − coprono |
| M9 attribuzioni toccabili | fatta | apre openstreetmap.org/copyright |
| M10 cerchio precisione | fatta | |
| M11 segui | fatta | «Io»: 1° tocco segue, 2° orienta in direzione di marcia, 3° lascia; trascinare lascia |
| M12 barra dati | fatta | velocità, quota, direzione, coordinate (tocco copia); opzione `databar` |
| M13 indirizzo con tocco lungo | fatta | Nominatim reverse; opzione `reverse` (accesa: l'utente lo chiede, non è ⚠ nell'elenco) |
| M14 copia coordinate | fatta | decimali, DMS, Plus Code; condividi nella scheda |
| M15 cerca coordinate/Plus Code | fatta | senza rete; anche DMS, geo:, link OSM. Plus Code corti (senza città) non letti |
| M16 posizione spenta | fatta | scheda con pulsante verso le impostazioni |
| M17 cronologia | fatta | 10 voci, cancella, opzione `history` |
| M18 viewbox | fatta | sempre inviata con la ricerca (area visibile, non limita) |
| M19 tipo, icona, distanza | fatta | tipo = categoria tradotta (non il tipo grezzo di Nominatim); icona = riquadro con lettera |
| M20 vicino a me | fatta | Overpass, solo toccando una categoria |
| M21 cerca nei preferiti/recenti | fatta | mentre scrivi, senza rete |
| M22 tutti i risultati sulla mappa | fatta | numerini; indietro li toglie |
| M23 geo:, link OSM, Condividi | fatta | filtri nel manifest (`MapsActivity` ora esportata); i link brevi di altre app non si risolvono (testo cercato) |
| M24 preferiti: rinomina, nota, colore, categoria | fatta | |
| M25 ordine | fatta | distanza o nome |
| M26 GPX/KML/GeoJSON | fatta | selettore di file |
| M27 Casa e Lavoro | fatta | «Portami a casa» nei Luoghi |
| M28 auto parcheggiata | fatta | «Parcheggia qui» (scheda o menu), distanza, percorso a piedi |
| M29 condividi luogo e percorso | fatta | testo con link OSM; link del percorso; GPX |
| M30 segnaposto Metro, raggruppamento | fatta | riquadri con lettera; oltre 20 preferiti si raggruppano per zoom |
| M31 più tappe | parziale | aggiungi, togli, riordina con ▲▼ (non trascinando) |
| M32 partenza a scelta | fatta | «Parti da qui» |
| M33 alternative | parziale | chip con il tempo di ogni alternativa; la distanza è nel riepilogo di quella scelta |
| M34 istruzioni | fatta | elenco nelle 6 lingue |
| M35 profilo altimetrico | fatta ⚠ | Open-Meteo, spenta di base (`elevation`) |
| M36 evita autostrade/pedaggi | parziale | il server FOSSGIS risponde «Exclude flag combination is not supported» (verificato con curl): si ricalcola senza e lo dice; funziona con un server OSRM tuo |
| M37 tutto il percorso in un'app | fatta | GPX con il selettore di app (FileProvider) |
| M38 percorsi salvati | fatta | linea, numeri e istruzioni, si riapre senza rete |
| M39 partenza e arrivo | parziale | «Arrivi alle HH:MM» dalla stima; niente orario di partenza a scelta |
| M40 navigazione | fatta | segue, prossima svolta, ricalcola se esci (>60 m per 3 letture); logica con test; il tragitto intero non è stato simulato sull'emulatore |
| M41 voce | fatta | TextToSpeech di Android, lingua dell'app, opzione `voice`; non ascoltata sull'emulatore |
| M42 schermo acceso | fatta | luminosità ridotta con `dim` (spenta) |
| M43 registra traccia | fatta | `TrackService` in primo piano (tipo location, permesso `FOREGROUND_SERVICE_LOCATION`), pausa/ferma, elenco, mostra/condividi/cancella; provata sull'emulatore (193 m) |
| M44 più .mbtiles | fatta | elenco, nome, dimensione, scelta, rinomina, cancella; ripiego online per i tile mancanti (`offline_fallback`, spento) |
| M45 pagina mappe offline | fatta | spiegazioni (servono raster, non vettoriali) e due link che si aprono nel browser |
| M46 spazio cache | fatta | usato/limite (50–500 MB), «togli solo le vecchie» (tile scaduti) |
| M47 server tuoi, solo Wi-Fi | fatta | tile, ricerca, percorsi a indirizzo https tuo; `wifi_only` con controllo di rete proprio (non provato su rete mobile) |
| M48 1 richiesta/s e cache | parziale | un secondo tra le richieste a Nominatim, risposte in memoria per un'ora (non su disco) |
| M49 interruttori e pagina privacy | fatta | 11 interruttori in Mini app, `mini.maps.live_tile`, schermata «Che cosa invia la mappa e a chi» |
| M50 tile live, TalkBack | parziale | tile (spento di base): auto parcheggiata e distanza da Casa (ultima posizione nota, nessun server); manca il tempo per tornare a casa. TalkBack: descrizione della mappa e un pulsante per zoom, nord, segnaposto al centro; non provato con TalkBack |

Documenti: `docs/DOCUMENTAZIONE.md` (righe `INTERNET` Mappe, `ACCESS_FINE_LOCATION` Mappe, `FOREGROUND_SERVICE_LOCATION`), `docs/impostazioni-mappa.md` (riga `mini.maps.<opzione>`), `README.md` e `README.it.md` (riga Mappe nella privacy).

Provato sull'emulatore (debug): mappa e tile, segui, cerchio, barra dati, ricerca (Colosseo: tipo e distanza), scheda luogo, rotta a piedi con 2 alternative, elenco istruzioni, salva percorso, avvio navigazione, link `geo:` da fuori, preferiti, stili topografica + sentieri, registrazione traccia, scheda opzioni, mappa offline in uso (senza rete, come prima).
Non provato: rotazione/tocco a due dita, voce, TalkBack, Solo Wi-Fi su rete mobile, export/import da selettore di file, ricalcolo fuori percorso sul campo.

Risultato: compila; suite completa `:app:testDebugUnitTest --offline` verde (exit 0). Conteggio: 43 fatte, 7 parziali (M8, M31, M33, M36, M39, M48, M50), 0 saltate. Rischi aperti: `MapsActivity` ora esportata (filtri `geo:`, link OSM, testo condiviso: compare nella scelta «Apri con»); nuovo permesso `FOREGROUND_SERVICE_LOCATION`; i tile di CyclOSM, CARTO, OpenTopoMap e Waymarked Trails vengono da server di terzi, solo se scegli quello stile.

## Sessione 2: F-Droid F1–F100

File in `app/src/main/java/com/metrowin/launcher/fdroid/`: `FdModel.kt` (app, versione, repository, filtro), `FdDb.kt` (**unica fonte dei dati**: SQLite `fdroid.db` in `noBackupFilesDir`, tabelle `app`, `ver`, `repo`, `meta` + indice FTS4; le sessioni dopo estendono qui: versioni in `ver`, anti-funzionalità/permessi in `app.anti`/`app.perms`, repository in `repo`), `FdroidIndex.kt` (parser v2 in streaming e v1), `FdSearch.kt` (testo, operatori, sinonimi, punteggio, refusi, evidenziazione), `FdNet.kt` (rete: solo https e host del repository, proxy, ripresa, retry, verifica firma jar), `FdSync.kt` (entry.jar → hash → lettura in transazione), `FdAuto.kt` (job giornaliero), `FdStore.kt` (opzioni `metrowin_fdroid`, preferite, cronologia, filtri salvati, registro download), `FdImages.kt`, `FdTransfers.kt`, schermate `FdroidScreen.kt`, `FdroidLists.kt`, `FdroidDetail.kt`, `FdroidPages.kt`, `FdLabels.kt`. Niente campi in `LauncherSettings`. Opzioni `mini.fdroid.*` (8, in Impostazioni › Mini app): `auto_update`, `more_repos`, `proxy`, `all_langs` e `show_incompat`, `icon_only` spente di base; `deep_search`, `ask_metered` accese. Stringhe `fd_*` in 6 lingue, «i» `infom_fd_*`, docs (permessi, privacy README en/it, `impostazioni-mappa.md`). Test: `FdroidIndexTest`, `FdSearchTest`, `FdDbTest` (FTS vera su Robolectric), `FdNetTest` (entry.jar reale di f-droid.org in `src/test/resources/fdroid`), `FdStoreTest`.

Formato reale verificato (2026-11-19): `entry.jar` firmato con la chiave `43238D51…CCAB` (la stessa di Archive), indice 74 MB, 5002 pacchetti; lettura + inserimento 1,7 s, ricerca 2–30 ms. Nell'indice **non ci sono** `suggestedVersionCode` né metadati di build riproducibile. Le anti-funzionalità sono per versione, non per app.

| Voce | Stato | Note |
|---|---|---|
| F1 diff di entry.json | saltata | i diff sono merge-patch sull'intero JSON (74 MB) che non teniamo: servirebbe riscaricarlo o tenerlo. F4 + ETag/hash evitano già lo scarico quando nulla è cambiato |
| F2 firma e fingerprint ⚠ | fatta | `entry.jar` verificato con `JarFile`, chiave confrontata con quella fissata; hash dell'indice dalla voce firmata. Test sul jar reale. Repository nuovi senza chiave: si fissa la prima mostrata |
| F3 aggiornamento da solo ⚠ | fatta | job una volta al giorno, rete non a consumo + ricarica, spento di base; non provato su telefono (job non fatto scattare) |
| F4 controllo veloce | fatta | solo entry.jar (2 KB); provato |
| F5 avanzamento in MB e % | fatta | provato (8,2 kB di 74 MB · 0%) |
| F6 ripresa con Range | fatta | file parziale per hash dell'indice; ripresa non provata con rete interrotta |
| F7 parsing a bassa priorità | fatta | `THREAD_PRIORITY_BACKGROUND` |
| F8 SQLite + full-text | fatta | FTS4 `unicode61`, un'unica fonte |
| F9 catalogo vecchio visibile | fatta | le liste leggono il DB mentre si scarica |
| F10 data e ora | fatta | riga «Catalogo del …» e pagina stato |
| F11 avviso se vecchio | fatta | soglia = `maxAge` dell'entry (14 giorni) |
| F12 più repository ⚠ | fatta | Archive, IzzyOnDroid, Guardian Project (chiavi lette dai loro entry.jar), spenti; solo con `more_repos`; non provato su telefono |
| F13 repository personali ⚠ | fatta | nome, https, impronta facoltativa (altrimenti fissata alla prima); avviso; non provato su telefono |
| F14 priorità | fatta | su/giù; vince il primo acceso (`resolve`), test |
| F15 acceso/spento | fatta | test |
| F16 repository di ogni app | parziale | nella scheda; non nelle righe |
| F17 indice v1 | fatta | `index-v1.jar` firmato, solo sotto 25 MB (letto intero); testato su JSON d'esempio, non su un repository vero |
| F18 errori chiari | fatta | 11 messaggi |
| F19 nuovi tentativi | fatta | 3 prove, attesa 2 s e 4 s; test |
| F20 mirror | parziale | i mirror https dell'indice firmato sono provati per entry, indice e APK con hash; il passaggio al mirror non è stato provato |
| F21 max-age | parziale | si usa `maxAge` dell'entry (avviso); il `Cache-Control` è letto e salvato (`nextCheck`) ma nessuno lo consulta ancora |
| F22 solo lingue utili | fatta | lingua del telefono + inglese |
| F23 tutte le lingue | fatta | `all_langs`: nomi e riassunti delle altre lingue solo per la ricerca |
| F24 screenshot come indirizzi | fatta | non si salvano né scaricano |
| F25 compatibili per ABI/SDK | fatta | app senza versione compatibile tenute con motivo; `show_incompat` |
| F26 elenco con motivo | fatta | «Richiede Android N» / «processore» in riga e scheda |
| F27 versione suggerita | saltata | l'indice non ha `suggestedVersionCode`; si mostra la più recente stabile che gira |
| F28 canali beta | fatta | interruttore per app nella scheda |
| F29 più versioni | fatta | 8 per app; installa una versione precedente (Android rifiuta il downgrade: avviso) |
| F30 indice corrotto | fatta | hash prima della lettura, transazione tutto-o-niente (test); il buono resta |
| F31 stato del catalogo | fatta | menu … › Stato |
| F32 aggiornamento completo | fatta | menu … |
| F33 dimensione e svuota | fatta | |
| F34 limite cache immagini | fatta | 20–200 MB, le più vecchie escono |
| F35 cambio lingua | parziale | rilevato e segnalato; l'aggiornamento (nuovo download) parte quando premi ↻ |
| F36 rete a consumo | fatta | conferma con il peso; non provata con rete mobile |
| F37 Risparmio dati | fatta | stesso avviso; non provata |
| F38 fuori dal backup | fatta | DB in `noBackupFilesDir`, cache in `cacheDir` |
| F39 proxy ⚠ | fatta | HTTP/SOCKS per tutto; non provato con un proxy vero |
| F40 elenco host | fatta | solo https e host del repository/mirror; test |
| F41 pesi | fatta | nome > pacchetto > riassunto > autore > testo lungo; test |
| F42 refusi | fatta | distanza 1–2 sui nomi (solo da 4 lettere); test |
| F43 accenti e maiuscole | fatta | |
| F44 più parole | fatta | |
| F45 installate + catalogo | parziale | le installate presenti nel catalogo hanno lo stato in riga; le altre non si cercano |
| F46 suggerimenti | fatta | nomi che iniziano con il testo |
| F47 cronologia | fatta | 10, cancellabile |
| F48 più categorie | fatta | basta una delle scelte |
| F49 licenza | fatta | per famiglia (GPL, MIT…) |
| F50 solo libere | fatta | |
| F51 anti-funzionalità | fatta | per versione; nomi tradotti dall'indice |
| F52 permessi | fatta | internet, posizione, contatti |
| F53 dimensione | fatta | |
| F54 ultimo aggiornamento | fatta | mese, anno, ferme da 2 anni |
| F55 SDK | fatta | due scelte (minimo al più / almeno) |
| F56 traduzione | fatta | testi nella lingua del telefono |
| F57 installate/aggiornabili | fatta | |
| F58 build riproducibile | saltata | non c'è nell'indice |
| F59–F60 ordine e inverso | fatta | rilevanza, nome, aggiornate, aggiunte, dimensione |
| F61 filtri salvati | fatta | |
| F62–F63 riassunto e azzera | fatta | |
| F64 sviluppatore | fatta | autore cercato sempre, `by:` |
| F65 voce | parziale | riconoscimento di sistema (come altre mini app), pulsante «Voce»; non provato |
| F66 `pkg:` | fatta | |
| F67 operatori | fatta | `-parola`, `"frase"`; test |
| F68 evidenziazione | parziale | si segna la prima parola trovata |
| F69 contatore e in cima | fatta | |
| F70 ricorda lista e filtri | parziale | filtri, ordine e pagina si ricordano; lo scorrimento solo finché la schermata vive |
| F71 changelog | parziale | si cerca nelle novità della versione più recente, non nelle ultime |
| F72 app simili | saltata | non fatta |
| F73 per te | fatta | solo sul telefono; test |
| F74 novità per giorno | fatta | provata |
| F75 aggiornate di recente | fatta | scheda «aggiornate» |
| F76 ferme da anni | fatta | riga «non aggiornata da N anni» + scheda «ferme» |
| F77 migliori per categoria | parziale | «migliori» = senza anti-funzionalità e aggiornate; F-Droid non ha voti |
| F78 sottocategorie e «tutte» | parziale | «Tutte» + conteggi in ordine; le sottocategorie non esistono nell'indice |
| F79 sorprendimi | fatta | menu …, app non installata e compatibile |
| F80 filtri laterali su tablet | fatta | non provata su tablet |
| F81 sinonimi | fatta | 29 gruppi nelle 6 lingue; test |
| F82 da Start con la parola | parziale | `FdroidActivity` accetta `query` (e `SearchManager.QUERY`) e `package`; il launcher non li passa ancora da nessuna parte |
| F83 solo con icona | fatta | `icon_only` |
| F84 descrizioni lunghe | fatta | `deep_search`; test |
| F85 categoria nella ricerca | fatta | «giochi retro»; test |
| F86 pivot a più pagine | fatta | novità, categorie, aggiornamenti, installate, preferite, download, (repository) |
| F87 preferite | fatta | cuore nella scheda |
| F88 download | fatta | in corso (anche tornando alla lista) e registro |
| F89 repository | fatta | pagina visibile con `more_repos` |
| F90 barra app | fatta | cerca, aggiorna, ordina, filtri + … |
| F91 menu … | fatta | stato, aggiornamento completo, sorprendimi |
| F92 tirare per aggiornare | fatta | novità e aggiornamenti; non provato a mano |
| F93–F94 lettera e intestazioni | fatta | binario di lettere con liste lunghe; non provato a mano |
| F95 segnaposto | fatta | provato |
| F96 entrata righe | fatta | spenta con «riduci animazioni» |
| F97 turnstile | fatta | |
| F98 scheda a tutta pagina | fatta | provata |
| F99 scorrimento laterale | fatta | tra i risultati della lista di partenza; non provato a mano |
| F100 due colonne | parziale | su larghezza ≥ 600 dp lista + scheda; non provato su tablet |

Conteggio: 83 fatte, 13 parziali (F16, F20, F21, F35, F45, F65, F68, F70, F71, F77, F78, F82, F100), 4 saltate (F1, F27, F58, F72). Provato su emulatore: catalogo reale (4980 app compatibili), avanzamento, novità per giorno, icone e segnaposto, ricerca («calendario»: 184), scheda app, opzioni nella ricerca delle impostazioni. Non provato: job in background, ripresa, mirror, repository di terzi, proxy, rete a consumo, tablet, gesti.

Rischi aperti: nuova schermata mai usata a lungo (liste da 5000 app in memoria, ~3 MB); l'APK di prova installa il catalogo da zero (74 MB); `LauncherSettings` non toccata; permessi nuovi: nessuno (servizio `FdSyncJob` con `BIND_JOB_SERVICE`).

## Sessione 3: F-Droid F101–F200

File: `FdDetailLogic.kt` (descrizione a blocchi, permessi per gruppo/rischio, nomi Android, licenze, link f-droid.org, verifica APK), `FdInstall.kt`, `FdTransfers.kt` (coda a 2, pausa/ripresa, attesa Wi-Fi, spazio, hash, firma, cache APK), `FdDownloadService.kt` (servizio dataSync + notifica), `FdroidDetail.kt` (scheda a 5 pagine), `FdroidLists.kt` (righe, griglia, scheletri), `FdroidPages.kt` (Download, tocco lungo, Opzioni, giro iniziale), `FdroidActivity` con `FdStart`. DB `fdroid.db` versione 2: **ALTER TABLE, il catalogo vecchio resta**; `needsReread()` mostra una nota finché non si preme ↻ (rilettura dell'indice, chiede conferma su rete a consumo): fino ad allora screenshot, firma, ABI, target SDK, donazioni, testi anti-funzionalità e permessi per versione sono vuoti e le sezioni si nascondono. 11 opzioni nuove (`grid`, `row_summary`, `row_version`, `row_size`, `pull_refresh`, `swipe_rows` spento, `screenshots` ⚠ spento, `translate` ⚠ spento, `open_after`, `wifi_big` spento, `keep_apk` spento), anche nel menu … › Opzioni dentro l'app (+ densità, soglia MB, giorni APK). Stringhe in 6 lingue, «i», docs (DOCUMENTAZIONE, README en/it, impostazioni-mappa). Nuovo: `FdroidActivity` esportata (link f-droid.org/packages e testo condiviso), servizio dataSync (permesso già presente).

| Voce | Stato | Note |
|---|---|---|
| F101 griglia | fatta | opzione `grid` |
| F102 densità | fatta | in Opzioni |
| F103 riassunto/versione/dimensione | fatta | 3 opzioni |
| F104 etichette | fatta | Aggiornamento, Nuova, Senza internet, Ignorata |
| F105 tocco lungo | fatta | apri, installa, preferita, ignora, condividi, pagina web |
| F106 scorrimento riga | fatta | `swipe_rows`, spento (si confonde con le pagine) |
| F107 colori stato | fatta | accento, ambra, verde, rosso |
| F108 Installa fisso | già fatta | |
| F109 pagina ricordata | già fatta | F70 |
| F110 indietro | già fatta | dialoghi, poi scheda (con pila delle correlate), poi ricerca |
| F111 stati vuoti | già fatta | |
| F112 riprova sul posto | fatta | anche nella scheda e in Download |
| F113 scheletri | fatta | provato |
| F114 avanzamento in riga | fatta | |
| F115 titolo che si rimpicciolisce | fatta | |
| F116 repository accanto al titolo | fatta | |
| F117 opzioni nell'app | fatta | menu … › Opzioni |
| F118 colore proprio | già fatta | Impostazioni › colori per mini app |
| F119 una mano | già fatta | barra e Installa sono in basso |
| F120 stato salvato | parziale | ricerca, scheda, pila e lista di partenza `rememberSaveable`; rotazione non provata |
| F121 link f-droid.org | fatta | non provato da browser |
| F122 Condividi | fatta | testo con link |
| F123 tastiera | parziale | / Ctrl+F, Esc, Alt+frecce, Ctrl+R; non provato con tastiera vera |
| F124 dettagli tecnici | fatta | pagina «tecnici», tocco copia |
| F125 changelog recenti | parziale | solo righe di changelog nella pagina Aggiornamenti |
| F126 giro iniziale | fatta | |
| F127 suggerimento | fatta | una volta |
| F128 scorciatoia icona | saltata | il launcher non ha menu a pressione lunga per le mini app; `EXTRA_SEARCH` è pronto |
| F129 in cima | fatta | |
| F130 pull-to-refresh | fatta | `pull_refresh` |
| F131 screenshot ⚠ | fatta | `screenshots` spento, scarica solo toccando; non provato (serve rilettura catalogo) |
| F132 copertina | fatta | insieme agli screenshot |
| F133 descrizione formattata | fatta | titoli, elenchi, link come righe; niente grassetto in riga |
| F134 mostra di più | fatta | |
| F135 changelog per versione | fatta | prime 3 aperte |
| F136 elenco versioni | fatta | data, dimensione, Android, firma |
| F137 versione a scelta | fatta | |
| F138 permessi spiegati | fatta | testi di Android nella lingua del telefono; provato |
| F139 gruppi con icone | fatta | glifi |
| F140 anti-funzionalità | fatta | frase dell'indice |
| F141 licenza | fatta | nome e link spdx.org |
| F142 altre app dell'autore | fatta | pagina «correlate» |
| F143 link nel browser | fatta | |
| F144 donazioni | fatta | solo browser; Bitcoin = copia indirizzo |
| F145 aggiunta/aggiornata | fatta | provato |
| F146 spazio dopo | parziale | stima 2,5× l'APK |
| F147 SDK in parole | fatta | provato |
| F148 ABI | fatta | dopo rilettura |
| F149–F151 firma e hash | fatta | firma dopo rilettura; hash copiabile |
| F152 build riproducibile | saltata | non è nell'indice |
| F153–F154 confronto e cambi | fatta | |
| F155–F157 Apri, Disinstalla, Info app | fatta | disinstalla con la conferma di Android |
| F158 installata da | fatta | |
| F159 niente Internet | fatta | |
| F160 non mantenuta | fatta | |
| F161–F162 stelle, nota, liste | fatta | ignorate escluse da Novità, Per te, Sorprendimi |
| F163–F164 condividi, copia | fatta | |
| F165–F166 correlate, lingue | fatta | |
| F167 lingua | fatta | etichetta «testi in inglese» |
| F168 Traduci ⚠ | fatta | `translate` spento |
| F169–F170 problemi, segnala a F-Droid | fatta | |
| F171 pagine | parziale | a chip, non scorrevoli (lo scorrimento serve per app precedente/successiva) |
| F172–F173 stato e annulla | fatta | provato |
| F174–F175 installa e apri | fatta | `open_after`; Android può bloccare l'apertura da sfondo |
| F176 spiegazione errori | fatta | per stato; non provato |
| F177 uso e spazio | fatta | solo con accesso all'utilizzo |
| F178 cache e dati | coperta da F157 | |
| F179 app di sistema | fatta | |
| F180 repository non ufficiale | fatta | avviso rosso sempre acceso (è una protezione) |
| F181 colore dominante | parziale | icona grande; accento invariato |
| F182 senza descrizione | fatta | |
| F183 beta | fatta | |
| F184 avvisi del repository | fatta | testo per versione dall'indice |
| F185 F-Droid ufficiale | fatta | |
| F186 coda a 2 | fatta | |
| F187 ripresa | fatta | parte `.part` tenuta; non provata con rete interrotta |
| F188–F189 servizio e notifica | fatta | notifica non guardata |
| F190–F191 Wi-Fi e soglia | fatta | `wifi_big` spento; non provato su rete mobile |
| F192 spazio libero | fatta | |
| F193 velocità e tempo | fatta | provato (2,5 MB/s, 1 s) |
| F194 hash mostrato | fatta | provato |
| F195–F197 controllo del pacchetto | fatta | test; sull'emulatore passa per l'APK vero |
| F198 downgrade esplicito | parziale | avviso; Android rifiuta comunque senza disinstallare |
| F199 pulizia | fatta | |
| F200 cache APK | fatta | `keep_apk` spento |

Conteggio: 84 fatte, 6 già fatte (F108, F109, F110, F111, F118, F119), 7 parziali (F120, F123, F125, F146, F171, F181, F198), 1 coperta (F178 da F157), 2 saltate (F128, F152).

Test: `FdDetailLogicTest` (nuovo), `FdroidIndexTest` (+ fatti della scheda), `FdDbTest` (+ colonne nuove, migrazione dal layout 1). Suite completa `:app:testDebugUnitTest --offline` verde (exit 0).
Provato su emulatore (debug, catalogo vecchio migrato): scheda di F-Droid (fatti, descrizione, permessi con testi di Android e rischio, Installa), scheletri, suggerimento, scarico reale 13 MB con velocità, tempo, hash e controllo, poi la conferma di Android. Non provato: rilettura dell'indice (screenshot, firma, ABI), griglia, tocco lungo, opzioni, giro iniziale, tablet, tastiera, notifica, Wi-Fi/rete mobile, pausa/ripresa, link da browser.
Rischi aperti: `FdroidActivity` esportata (compare in «Apri con» per link f-droid.org); la rilettura dell'indice (74 MB) è necessaria per i dati nuovi; `FdroidDetail` mostra permessi della versione corrente anche per beta vecchie senza dati.

## Sessione 4: F-Droid F201–F300

File nuovi in `fdroid/`: `FdShizuku.kt` (regole e comandi puri `FdShizukuRules`, ponte `FdShizuku`: stato, installa da standard input, rimuovi, log), `FdUpdates.kt` (regole della pagina Aggiornamenti: nascosti/saltati/rimandati, sicurezza, ordine, notifica, finestra notturna, guardie batteria, diagnostica «perché non vedo l'aggiornamento»), `FdBackground.kt` (job `FdUpdateJob`, notifiche, scarico in anticipo, installazione notturna con Shizuku, faccia del riquadro), `FdPrivacy.kt` (`FdLedger`: indirizzi contattati e dati del mese), `FdUpdatesPage.kt` (pagina Aggiornamenti), `FdInstallUi.kt` (guida del permesso, cartella APK, verifica/installa da file, Shizuku, strumenti, rimozione multipla, adotta, chiave, privacy, perché). Cambiati: `FdTransfers` (riscritto: risultato letto da Android, una conferma alla volta, ripresa dopo il riavvio, riprova, limiti, Shizuku con ripiego su Android), `data/AppUpdateInstall.kt` (`installSession`, `EXTRA_PACKAGE`, il ricevitore avvisa `FdTransfers`), `data/ShizukuShell.kt` (`runWithInput`), `data/SafeHttp.kt` (`USER_AGENT`), `FdNet` (limite di velocità, registro dei contatti e dei byte), `FdStore` (14 opzioni nuove + liste), `FdDb` (`blocked`, `byHash`), `data/MiniTiles.kt` (faccia F-Droid), `shizukuterminal/AppsPage.kt` (`rolePackages` interna). Nessun campo in `LauncherSettings`, nessun permesso nuovo (POST_NOTIFICATIONS, VIBRATE, RECEIVE_BOOT_COMPLETED già presenti), nuovo servizio `FdUpdateJob` (BIND_JOB_SERVICE) e percorsi FileProvider `fd_apk`, `fd_export`, `fd_saved`. 14 opzioni nuove in `mini.fdroid.*` (+ `live_tile`): `bg_updates`⚠, `bg_wifi`, `bg_charge`, `battery_guard`, `predownload`⚠, `night`⚠, `travel`, `auto_retry`, `done_feedback`, `shizuku_install`⚠, `shizuku_grant`⚠, `shizuku_tools`⚠, `adopt`⚠, `key_rotation`⚠ (tutte le ⚠ spente di base). Stringhe in 6 lingue (`fd_*`, `infom_fd_*`, `minilive_updates`), docs (DOCUMENTAZIONE, README en/it, impostazioni-mappa).

| Voce | Stato | Note |
|---|---|---|
| F201 cartella APK | fatta | «Cartella APK» nella pagina Download: tenuti + salvati, condividi/installa/elimina (FileProvider) |
| F202 esporta APK installato | fatta | menu … della scheda; base + split |
| F203 più app, una conferma | parziale | Android non permette sessioni multi-pacchetto a un'app (API nascosta): le conferme arrivano una alla volta (coda); silenzioso con Shizuku |
| F204 APK divisi | saltata | nessun repository supportato pubblica APK divisi nell'indice |
| F205 APK giusto per SDK/ABI | già fatta | F25/F136 |
| F206 più APK per versione | già fatta | l'indice ha un APK per versione; ABI mostrata (F148) |
| F207 verifica dopo l'installazione | fatta | il lavoro finisce solo quando Android risponde e il pacchetto c'è; provato |
| F208 motivo di Android | fatta | testo tradotto per stato + messaggio grezzo tra parentesi |
| F209–F210 guida del permesso e ripresa | fatta | dialogo a 3 passi; al ritorno parte da solo (anche un install in attesa) |
| F211 due installazioni insieme | fatta | un solo lavoro per pacchetto + una sola conferma aperta |
| F212 riavvio se l'app è aperta | parziale | solo con l'accesso all'utilizzo (senza, Android non dice cosa è aperto) |
| F213 aggiornare MetroWin da F-Droid | fatta | avviso del conflitto con GitHub; il ricevitore riconosce anche l'install di sé |
| F214 annulla un'installazione | fatta | `abandonSession`; pulsante visibile, non premuto durante la prova |
| F215 disinstalla più app | fatta | selezione nella pagina Installate; Shizuku in blocco o conferme di Android una dopo l'altra |
| F216 disinstalla con Shizuku, -k | fatta | non provata (niente Shizuku sull'emulatore); logica testata |
| F217–F218 installa/aggiorna in silenzio con Shizuku | fatta | `pm install -S` da stdin, con riepilogo; non provata con Shizuku vero |
| F219 Shizuku non attivo | fatta | riga prima dell'install + scheda Shizuku con come attivarlo |
| F220 registro installazioni | fatta | esito, versione prima/dopo; provato |
| F221 riprova | fatta | per ogni errore tranne file sbagliato |
| F222–F223 scarica solo / in una cartella | fatta | menu … della scheda; SAF `CreateDocument` |
| F224 verifica APK col catalogo | fatta | hash → versione del catalogo |
| F225 installa da file | fatta | stessi controlli (pacchetto, versione, firma del catalogo e dell'installato) |
| F226 store di origine e adozione | parziale | elenco con installatore e chiave uguale/diversa; «adotta» = `pm set-installer` con Shizuku (non provato); ⚠ `adopt` spento |
| F227 limite di velocità | fatta | 256 kB/s…4 MB/s, test |
| F228 riprova automatica | fatta | 30 s, 2 min, 10 min, solo errori di rete |
| F229 tocco e suono | fatta | acceso di base; non ascoltato |
| F230 install rimasta a metà dopo il riavvio | parziale | tornano in pausa quando apri l'app (niente avvio automatico al boot) |
| F231 controllo in background | fatta | JobScheduler, ogni 6–48 h, ⚠ spento; non fatto scattare su telefono |
| F232 notifica con elenco e «Aggiorna tutto» | fatta | InboxStyle; l'azione apre l'app che chiede conferma (non parte da sola) |
| F233 notifica per app importanti | fatta | canale a parte, una per versione |
| F234 una al giorno | fatta | test |
| F235–F236 aggiorna tutto / selezionate | fatta | conferma con peso e avvisi; provato un update singolo |
| F237–F239 salta, ignora, rimanda | fatta | menu del tocco lungo; test |
| F240 changelog in un elenco | fatta | |
| F241–F242 sicurezza e ordine | fatta | parole in 6 lingue |
| F243–F244 peso totale, niente incrementali | fatta | |
| F245 solo in carica | fatta | `bg_charge` |
| F246 finestra notturna | fatta | scarica; installa da solo solo con Shizuku; finestre a scelta fissa (0–6, 1–5, 2–6, 3–7, 22–6) |
| F247 conferma al mattino | fatta | notifica «N scaricati, installali» |
| F248 scarico in anticipo | fatta | solo rete che non costa, ⚠ spento |
| F249–F250 riprova e segna falliti | fatta | etichetta con il motivo |
| F251 serve Android più nuovo | fatta | sezione «Non per questo telefono» |
| F252–F254 permessi, anti-funzionalità, firma | fatta | in riga, nella conferma e nella scheda; firma diversa: «Rimuovi e installa di nuovo» |
| F255 altri store | parziale | etichetta «Installata da X» nell'elenco; nessun suggerimento a parte |
| F256 aggiornamenti nel riquadro | fatta | `mini.fdroid.live_tile`, spento di base |
| F257 numero sul riquadro | parziale | il numero è nel titolo della faccia, non un numerino a parte |
| F258 menu rapido del launcher | saltata | il launcher non ha menu per le mini app (come F128) |
| F259 cronologia aggiornamenti | fatta | filtro «Aggiornamenti fatti» con da → a |
| F260 tornare alla versione prima | parziale | «in cache» nelle versioni; Android rifiuta il downgrade senza disinstallare (F198) |
| F261 modalità viaggio | fatta | |
| F262 limite mensile dati | fatta | conta i byte su rete a consumo; oltre: attende Wi-Fi |
| F263 stima dei dati | fatta | riga nella pagina Aggiornamenti e nella privacy |
| F264–F265 batteria e risparmio energetico | fatta | una sola opzione `battery_guard`, test |
| F266 frequenza diversa per app | saltata | l'indice è uno solo e si legge tutto insieme: una frequenza per app non ha senso |
| F267 indice e aggiornamenti in una richiesta | fatta | un solo job; entry.jar poi indice solo se cambiato |
| F268 perché non vedo l'aggiornamento | fatta | scheda e menu del tocco lungo; test |
| F269 versione prima dell'aggiornamento | fatta | nel registro |
| F270 copia dati prima di aggiornare | saltata | `bu`/backup di sistema chiedono conferma sullo schermo o non coprono app moderne: non fattibile in silenzio |
| F271 app in primo piano | parziale | coperta da F212 |
| F272 ordine tra app dipendenti | saltata | l'indice non dice le dipendenze |
| F273 statistiche del mese | fatta | |
| F274 esporta elenco | fatta | |
| F275 da → a con dimensione | fatta | provato |
| F276–F277 congela, permessi | fatta | strumenti Shizuku, ⚠ spenti; non provati con Shizuku |
| F278 set-installer | fatta | strumento + `-i` in ogni install con Shizuku |
| F279 batteria | fatta | `cmd deviceidle whitelist` con Shizuku; senza, apre le impostazioni di Android |
| F280 cache | fatta | `pm clear --cache-only` (non `pm trim-caches`, che pulisce tutte le app) |
| F281–F283 arresto, rimuovi -k, ripristina | fatta | |
| F284 altro utente | fatta | scelta tra gli utenti di `pm list users` |
| F285 permessi concessi (-g) | fatta | `shizuku_grant` spento |
| F286 comandi mostrati prima | fatta | in ogni conferma |
| F287 sola lettura | fatta | stesso interruttore del Terminale |
| F288 registro comandi | fatta | scheda Shizuku |
| F289 elenco protetto | fatta | `protectedPackages` del Terminale; test |
| F290 chiedere il permesso | fatta | pulsante «Consenti in Shizuku» |
| F291 senza Shizuku | fatta | ripiego su Android in ogni punto; provato sull'emulatore |
| F292 installazione silenziosa disponibile | fatta | riga prima di scaricare |
| F293 root non supportato | fatta | testo nella scheda Shizuku |
| F294 Apri Shizuku | fatta | |
| F295 versione minima | fatta | API 11 |
| F296 cosa invia l'app | fatta | menu …; indirizzi, ultima volta, quante; dati del mese |
| F297 niente identificativi | fatta | testo nella pagina e nei documenti |
| F298 User-Agent uguale | fatta | costante unica `SafeHttp.USER_AGENT`, test |
| F299 solo https e host consentiti | fatta | icone e screenshot passano già da `FdNet`; test |
| F300 chiave fissata | fatta | chiavi dei repository integrati fissate; se cambia: confronto e accetta solo con `key_rotation` ⚠ |

Conteggio: 85 fatte, 2 già fatte (F205, F206), 8 parziali (F203, F212, F226, F230, F255, F257, F260, F271), 5 saltate (F204, F258, F266, F270, F272).

## Sessione 5: F-Droid F301–F400

File nuovi in `fdroid/`: `FdGuard.kt` (controlli puri: indice futuro/rollback, tipo MIME, magia di immagini e zip, limiti di pixel, link senza tracciamento, profilo di privacy A–E, app con troppi permessi / altra chiave, permessi gravi, gruppi di uso e spazio), `FdLists.kt` (liste con nome, etichette, file JSON, unione, testo da condividere, pacchetti da testo, preferita della settimana), `FdListsUi.kt` (pagina Preferite, liste e etichette nella scheda, foglio «Liste e file»), `FdGuardUi.kt` (blocco con DeviceAuth, conferma del link, scelta del browser, «Cancella tutti i dati» con `FdData.wipe`, pagina Installate con ordini e controlli), `FdSearchLink.kt` (ricerca globale nel catalogo sul telefono), `FdShortcuts.kt` (scorciatoie dinamiche dell'icona). Fuori da `fdroid/`: `data/AppOrigins.kt` (liste per origine), `MiniLink` (`fdroid`, `fdroidlist`, `fdroidsearch`), `ShortcutKind.FdroidLink` (riquadro Start di un'app o di una lista), `AppShortcuts.of` (per le mini app filtra le scorciatoie per attività), `GlobalResults.fdroid` + operatore `fdroid:`, riga «Cerca su F-Droid», menu «Altre come questa», `BackupPrefs` (tipo testo + opzioni e liste di F-Droid), `NotificationHub.NEWS_CHANNELS`, `StartPin.pinPackage`, passo «fdroid» del tutorial. Nessun campo in `LauncherSettings`; nessuna dipendenza nuova; nessun permesso nuovo. 10 opzioni nuove `mini.fdroid.*`: `ask_first` (acceso), `private_mode`⚠, `lock`⚠, `confirm_links` (acceso), `search_global`⚠, `verify_installed`⚠, `tile_extra` (acceso, ma serve il riquadro vivo che è spento), `recent_shortcuts`, `origin_lists`, `notify_try`⚠ (tutte le altre spente). Stringhe in 6 lingue (`fd_*`, `infom_fd_*`, `tut_fdroid_*`, `origin_*`), documenti aggiornati (impostazioni-mappa, DOCUMENTAZIONE permessi, README en/it).

| Voce | Stato | Note |
|---|---|---|
| F301 | già fatta | hash + firma prima della lettura, transazione (F2, F30) |
| F302–F303 | fatta | `FdError.Rollback` / `Future`, test (anche indice con secondi invece di millisecondi) |
| F304 | già fatta | icone 2 MB, schermate 6 MB (F34, F131) |
| F305 | fatta | risposta `text/html` rifiutata, icone e APK controllati dai primi byte; test |
| F306 | fatta | tetto di 40 Mpixel e 16384 per lato prima di decodificare; test |
| F307 | già fatta | nessuna WebView; test che legge i sorgenti |
| F308–F310 | fatta | indirizzo vero (host in grande) prima di aprire un link di una descrizione (`confirm_links`), parametri di tracciamento tolti (`cleanUrl`), browser a scelta (menu …) |
| F311 | fatta ⚠ | `private_mode`: ricerche, preferite, liste, etichette, note, stelle e viste solo in memoria; test |
| F312 | fatta | menu … › «Cancella tutti i dati» con conferma (`FdData.wipe`); la cancellazione completa non è nei test, solo `FdStore.wipe` |
| F313 | già fatta | `allowBackup=false`, DB in `noBackupFilesDir` |
| F314 | fatta ⚠ | `lock` con `DeviceAuth`/schermata di blocco, si richiude all'uscita; non provato (l'emulatore non ha blocco schermo) |
| F315 | fatta | `FdShizuku.silent` falso mentre `LockAccessibilityService.safe` (banca davanti); la mini app non ha overlay |
| F316 | fatta | avviso prima di una prima installazione con SMS, registro chiamate, tutti i file, installare app, accessibilità, amministratore |
| F317 | parziale | solo per le app già installate (servizi letti da Android) e se il permesso è nell'indice; l'APK prima dell'installazione non è letto |
| F318 | fatta | nota gialla in scheda (`QUERY_ALL_PACKAGES`, `MANAGE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`) |
| F319 | fatta | voto A–E in scheda, test |
| F320 | già fatta | F252/F154 |
| F321–F322 | fatta | schede «Molti permessi» e «Anti-funzionalità» in Installate; test |
| F323 | fatta ⚠ | scheda «Chiave diversa», solo con `verify_installed`; serve la rilettura del catalogo per avere le chiavi |
| F324 | coperta da F323 | e dall'avviso F254 della scheda |
| F325 | già fatta | registro dei download e delle installazioni (F88, F220) |
| F326 | fatta | `ask_first`: il primo catalogo parte dal pulsante «Scarica il catalogo» |
| F327 | già fatta | niente in background di base; ora scritto nella pagina «cosa invia» |
| F328 | fatta | DOCUMENTAZIONE, README en/it, pagina «cosa invia» |
| F329 | fatta | nessuna dipendenza aggiunta da questa sessione (i file gradle non sono stati toccati) |
| F330 | fatta | `FdSecurityListsTest`: indici malformati, hash/dimensione sbagliati, redirect verso host/protocolli non ammessi, tipo MIME, immagini enormi, rollback/futuro |
| F331 | fatta | ▲▼ in Preferite e nelle liste |
| F332–F333 | fatta | liste con nome, la stessa app in più liste (chip nella scheda) |
| F334–F335 | fatta | file JSON `metrowin-fdroid-lists` (selettore di file); la lettura unisce, non sostituisce; solo nomi di pacchetto, limiti |
| F336 | fatta | «Condividi» nella lista: nomi e link |
| F337 | fatta | incolla elenco → cerca nel catalogo → aggiunge a «Da provare» |
| F338–F339 | fatta | file con le app installate da F-Droid; leggendolo, «Installa tutte» con una coda (2 alla volta, una conferma di Android per app); non provata su telefono |
| F340 | fatta | `BackupPrefs`: liste, preferite, etichette, note, filtri e opzioni; non cerche né viste; test |
| F341–F342 | già fatta | nota (300 caratteri) e stelle (F162) |
| F343 | coperta da F332 | «Da provare» o una lista «Leggi dopo» |
| F344–F346 | fatta | etichette libere (8 per app, 20 caratteri), filtro dal chip, 8 colori |
| F347–F348 | già fatta | F162 |
| F349 | fatta | «Provate e tolte», non più proposte in Per te e Sorprendimi |
| F350 | fatta | «Installate da qui: N» |
| F351–F352 | fatta | «Viste» (20, cancellabile), le ultime 5 con la ricerca vuota |
| F353–F356 | fatta | per categoria, ultimo uso, non usate da 3 mesi, spazio; uso e spazio chiedono l'accesso all'utilizzo (pulsante verso Android) |
| F357 | fatta | filtri salvati (F61) come liste + «Senza internet, aggiornate quest'anno» |
| F358 | fatta | «Tieni su Start» → riquadro `FdroidLink` che apre la lista |
| F359 | fatta ⚠ | `notify_try`, dentro il job in background (spento); il primo giro annota soltanto |
| F360 | fatta | 30 liste, 500 app, 300 di nota, 8 etichette; test |
| F361–F362 | fatta | faccia «ultima novità» e «preferita della settimana» (`tile_extra`, il riquadro resta spento di base); test della preferita |
| F363 | saltata | il riquadro apre la mini app, la faccia non ha un tocco suo; i riquadri di F358/F367 aprono direttamente la scheda |
| F364 | fatta ⚠ | `search_global`: 3 app dal catalogo sul telefono, operatore `fdroid:`; provato sull'emulatore (calendar → 3 app, tocco → scheda) |
| F365 | saltata | i comandi vocali hanno una grammatica in 6 lingue: fuori misura; il pulsante «Voce» di F-Droid c'è già (F65) |
| F366 | fatta | `recent_shortcuts`; «Cerca» e «Aggiornamenti» sempre (chiude anche F128 e F258: il menu a pressione lunga dell'elenco app le mostra, provato) |
| F367 | fatta | menu … della scheda › «Aggiungi a Start» |
| F368–F369 | fatta ⚠ | riga «Cerca "…" su F-Droid» quando nessuna app corrisponde (`search_global`) |
| F370 | parziale | «Altre come questa su F-Droid» nel menu dell'app: cerca per nome, non per categoria |
| F371 | già fatta | tutti gli interruttori in Mini app |
| F372 | fatta | i canali delle notifiche F-Droid sono «notizie» per banner e Centro azioni |
| F373 | fatta | banner «installata» (con `done_feedback`) |
| F374 | coperta da F390 | chip «MetroWin»; nessuna etichetta in riga |
| F375 | parziale | lista «Aggiornamenti F-Droid» nell'elenco app (`origin_lists`), non una evidenziazione della riga |
| F376–F377 | fatta | le 10 opzioni sono nell'indice delle impostazioni e hanno la «i» in 6 lingue |
| F378–F379 | fatta | passo «fdroid» del tutorial (6 lingue); pagina «cosa invia» con le note su locale, background e permessi |
| F380–F381 | fatta | backup (F340) e «Ripristina le opzioni» |
| F382–F383 | fatta | menu … della scheda: «Invia a Note o Da fare» (ShareIn) e «Aggiungi ai Da fare» |
| F384–F385 | coperta da F310 | il launcher non ha un browser a scelta suo; F-Droid ha il proprio |
| F386 | già fatta | `LauncherApps.Callback` aggiorna l'elenco |
| F387 | fatta | il banner dopo una nuova installazione offre «Aggiungi a Start» (solo con la mini app aperta: senza, Android mostra un toast senza azione) |
| F388 | saltata | cartelle di Start per categoria: serve una logica di cartelle fuori misura |
| F389–F390 | fatta | chip F-Droid / Play / MetroWin / Altre nelle liste dell'elenco app (`origin_lists`); provato |
| F391 | fatta | notifiche con visibilità segreta; F-Droid non compare nella schermata di blocco del launcher |
| F392 | già fatta | `resizeableActivity` non è limitato; non provato in schermo diviso |
| F393 | coperta da F284 | l'utente del profilo si sceglie solo con Shizuku, esplicitamente |
| F394 | già fatta | accento da Impostazioni (F118) |
| F395 | già fatta | gesto a due dita di `MiniActivity` |
| F396 | fatta | riga letta come «nome, riassunto, stato» |
| F397 | parziale | stelle, ▲▼ e «in cima» hanno la descrizione; il resto aveva già etichette |
| F398 | fatta | azioni di accessibilità: preferita, ignora, installa/aggiorna |
| F399 | coperta | l'ordine di focus segue quello della pagina |
| F400 | parziale | righe e categorie 48 dp, stelle ~48 dp; chip e binario delle lettere no |

Conteggio: 69 fatte (7 con ⚠, spente di base), 16 già fatte, 5 parziali (F317, F370, F375, F397, F400), 3 saltate (F363, F365, F388), 7 coperte da altre voci (F324, F343, F374, F384, F385, F393, F399).

Prova sull'emulatore (debug): scheda con voto di privacy e nota sui permessi ampi, pagina Preferite con la lista creata, ricerca globale (`fdroid:calendar` → 3 app + riga «Cerca…», tocco → scheda), chip di origine nell'elenco app, scorciatoie «Cerca» e «Aggiornamenti» nel menu a pressione lunga di F-Droid. Non provati: blocco biometrico, modalità riservata a schermo, esportazione/importazione da selettore di file, ripristino con coda, riquadro con le facce nuove, notifica «da provare», banner «Aggiungi a Start», TalkBack.
Rischi aperti: `AppShortcuts.of` filtra per attività solo per il pacchetto del launcher; la lista origini chiede a Android l'installatore di ogni app (fuori dal thread principale); `BackupPrefs` ora porta anche le opzioni di F-Droid (un backup può riaccendere `lock`: senza blocco schermo non fa nulla); la pagina Preferite e le altre pagine del pivot sono centrate in verticale (già così prima); la pagina Installate legge uso e spazio solo con l'accesso all'utilizzo.

Test sessione 5: `FdSecurityListsTest` (23 test, nuovo); suite completa `:app:testDebugUnitTest --offline` verde (4135 test, 0 falliti), `tools/check-translations.py` ok. Ultima modifica dopo la suite: solo la riga del voto di privacy in scheda (valore e nota separati), compilata ma non rieseguita.

## Sessione 6: F-Droid F401–F500

**ANR al primo avvio dopo `force-stop` (indagato e corretto).** Il dump di `data_app_anr` mostra il thread principale del launcher dentro `rememberSearch` › `SettingsIndex.searchIndex` › `SearchIndex.<init>` › `Regex(...)`: l'indice delle impostazioni (migliaia di voci) veniva costruito nella composizione, con una `Regex` ricompilata per ogni voce, e con l'APK di debug appena installato il codice è interpretato. Non era né F-Droid, né il catalogo SQLite, né `AppShortcuts` (già fuori dal thread principale) né i chip di origine (già in `Dispatchers.IO`). Correzione: l'indice si costruisce con `produceState` su `Dispatchers.Default` (la ricerca delle impostazioni compare appena è pronto) e la `Regex` è una costante (`SearchText.separators`). Dopo l'installazione di debug: tre avvii a freddo di fila (6,2 s, 6,2 s, 5,2 s `am start -W`, debug non ottimizzato), nessun ANR in logcat.

File nuovi in `fdroid/`: `FdDiagnostics.kt` (`FdDiag`: ultima richiesta per tipo di file, ultimo errore, tempi, testo da copiare, confronto, stato installatore, statistiche; `FdGone`), `FdDiagUi.kt` (pagina «Informazioni e diagnostica», conferma prima di installare, foglio del blog), `FdNames.kt` (categorie e anti-funzionalità nelle 6 lingue), `FdExport.kt` (CSV, blog). Cambiati: `FdNet` (gzip esplicito, byte in rete contati, eventi), `FdSync` (stop, `peek`, tempi), `FdImages` (cache in memoria a byte, pulizia per età), `FdroidScreen` (avvio leggero, attesa nella ricerca, niente doppia lettura, annunci), `FdroidLists` (modalità semplice, accessibilità), `FdGuardUi` (pagina «Non più nel catalogo»), `LauncherStatus` (riga F-Droid nella lista «cosa non va?»). Test nuovi: `FdSession6Test`, `FdPerfTest` (con l'indice reale se `FDROID_INDEX_V2` è impostato). 9 opzioni nuove `mini.fdroid.*`: `notify_updates` (acceso), `show_anti`, `hide_anti`, `confirm_install`, `simple_mode`, `catalog_only`, `pause_screen_off` (spente), `icons` e `search_history` (accese). Nessun campo in `LauncherSettings`, nessuna dipendenza, nessun permesso nuovo. Stringhe in 6 lingue nei file `strings_fdroid_s6.xml` (+ `infom_fd_*`); sette plurali al posto di stringhe con numero; sei messaggi di errore con consiglio.

Misure con l'indice reale (4982 app compatibili, 5002 pacchetti, 74 MB; JVM del portatile, `FdPerfTest`): lettura 0,53 s con memoria piatta (0 MB sopra la partenza dopo un GC, tetto del test 40 MB); inserimento nel DB 1,45 s; elenco intero 44 ms; ricerca 6–20 ms (anche con refuso); filtri 1–21 ms; conteggi per categoria 45 ms; l'elenco in memoria pesa 9 MB (budget 24 MB) senza testi lunghi. Con gzip l'indice pesa 23,5 MB in rete contro 73,9 (−68%): Android lo faceva già in modo trasparente senza `Range`; ora la richiesta è esplicita, così i byte in rete si contano (e il limite mensile di dati ora conta quelli veri, non quelli decompressi) e la pagina diagnostica mostra il risparmio. Apertura a freddo della mini app sull'emulatore (debug): 3,1 s dal tocco alla prima lista (misurato da `FdDiag`, mostrato nella pagina).

| Voce | Stato | Note |
|---|---|---|
| F401 alto contrasto | già fatta | `LocalMetroColors` del launcher (`highContrast()`), vale anche per le mini app; test `AccessibilityPolicyTest` |
| F402 testo grande 1,6 | fatta | tetto del launcher a 1,6; nelle righe il nome e le etichette vanno a capo (2–3 righe) oltre 1,15; nessuna altezza fissa |
| F403 riduci animazioni | già fatta | F96, `LocalReduceMotion` (anche scheletri) |
| F404 non solo il colore | fatta | ogni stato ha un testo; le celle della griglia ora hanno anche un segno (▲ ✓ ★) e la descrizione; le anti-funzionalità in riga si scrivono con le parole (`show_anti`) |
| F405 annunci di stato | fatta | `announceForAccessibility` una volta per cambio di fase (scarico, verifica, installazione, fatto, errore, permesso); la riga include il testo del download; l'esito della diagnostica è una live region. Non provata con TalkBack |
| F406 chiavi nelle 6 lingue | già fatta | `TranslationsTest` + `tools/check-translations.py` |
| F407 date e dimensioni | fatta | dimensioni con `Formatter` di Android (unità e numeri del telefono); date con `DateFormat` del telefono. Il testo copiato dalla diagnostica resta in inglese di proposito |
| F408 plurali | fatta | 7 stringhe diventate plurali (risultati, app nel catalogo, app del repository, permessi, tolte/escluse); test in 6 lingue |
| F409 categorie dall'indice o originale | fatta | l'indice vince, poi la tabella, poi l'originale (`FdNames`) |
| F410 tabella categorie | fatta | 23 categorie in 6 lingue; test che ogni colonna è piena |
| F411 destra-sinistra | già fatta | Compose sceglie la direzione dal contenuto (`TextDirection` non specificata = primo carattere forte); non provata con testo arabo a schermo |
| F412 caratteri non latini | fatta | test: ricerca di nomi cirillici, arabi, giapponesi e con accenti nel DB; il nome si legge com'era |
| F413 permessi nelle 6 lingue | già fatta | i testi sono di Android (lingua del telefono) e i gruppi sono `fd_pg_*` in 6 lingue |
| F414 anti-funzionalità nelle 6 lingue | fatta | 12 nomi e frasi in 6 lingue (`fd_antif_*`) come ripiego dell'indice |
| F415 tutorial in 6 lingue | già fatta | F126, F378 |
| F416 errori con consigli | fatta | 6 messaggi con il consiglio, in 6 lingue; test sulla lunghezza |
| F417 comandi vocali | parziale | come F65: il pulsante «Voce» del riconoscimento di sistema nella ricerca; nessuna grammatica |
| F418 tastiera e Switch Access | già fatta | `metroPress` è un pulsante con tasti (Tab, frecce, Invio) e azioni di accessibilità; F123 |
| F419 modalità semplice | fatta | `simple_mode`: una colonna, righe da 72 dp con solo il nome e lo stato, niente griglia |
| F420 test automatici di accessibilità | fatta | Robolectric + Compose: descrizione della riga, azioni personalizzate, altezza ≥ 48 dp, modalità semplice ≥ 72 dp (3 test) |
| F421 lista con chiavi | già fatta | `LazyColumn` con chiavi `a:<id>`; ora l'elenco senza filtri si legge una volta sola (prima due) |
| F422 icone in cache | fatta | file con limite (F34) e ora anche per età; memoria limitata a 12 MB di bitmap |
| F423 decodifica alla dimensione | già fatta | `inSampleSize` sulla dimensione mostrata |
| F424 precaricamento | coperta da F421 | la lista pigra compone solo le righe vicine, che chiedono l'icona |
| F425 parsing a memoria costante | fatta | misurato: 0 MB dopo il GC (test con tetto 40 MB, con l'indice reale; saltato senza) |
| F426 SQLite + full-text, avvio < 100 ms | parziale | già FTS4; lettura delle liste 44 ms sul portatile; l'apertura a freddo sull'emulatore di debug è 3,1 s (compose e processo a freddo, non il DB): sotto i 100 ms solo l'apertura del DB non è misurata a parte |
| F427 indici sulle colonne dei filtri | saltata | misurato: filtri e conteggi 1–45 ms su 5000 app senza indici; non servono e rallenterebbero l'inserimento |
| F428 ricerca fuori dal thread principale | fatta | già su IO; ora la ricerca e i suggerimenti partono dopo 160 ms e una lettera nuova annulla la precedente |
| F429 attesa breve | fatta | stessa modifica (160 ms) |
| F430 niente lavoro all'apertura | fatta | job, pulizia, ripristino e scorciatoie partono 1 s dopo la prima schermata e fuori dal thread principale |
| F431 aggiornamento interrompibile | fatta | pulsante «Annulla» durante lo scarico dell'indice; la lettura a metà si annulla (transazione) e il file parziale resta per riprendere |
| F432 vincoli di rete e batteria | già fatta | F231, F245, F264 |
| F433 una connessione riusata | già fatta | lo stack HTTP di Android tiene le connessioni; non misurato |
| F434 gzip | fatta | misurato −68% (23,5 contro 73,9 MB); richiesta esplicita, conteggio dei byte in rete, risparmio nella pagina |
| F435 limite screenshot in memoria | fatta | cache a 12 MB in byte, non per numero |
| F436 test con l'indice reale | fatta | `FdPerfTest`, solo con `FDROID_INDEX_V2` |
| F437 memoria dell'indice con budget | fatta | elenco 9 MB, budget 24 MB nel test |
| F438–F439 descrizioni nel DB | già fatta | l'elenco non ha testi lunghi (test), la scheda li legge dal DB |
| F440 pulizia a tempo e a spazio | fatta | immagini: 7 giorni e limite di MB (test); APK tenuti: giorni a scelta (F199) |
| F441 raggruppare le richieste | saltata | le icone si chiedono solo per righe viste e le connessioni sono riusate; non c'è un modo semplice di raggrupparle |
| F442 soglia di risparmio energetico | già fatta | `battery_guard` (F264–F265) |
| F443 pausa a schermo spento | fatta | `pause_screen_off`, spento; il download aspetta e riprende (si ferma comunque con pausa e annulla); non provato a schermo spento vero |
| F444 misure nella diagnostica | fatta | apertura, scarico, lettura dell'indice, ultima ricerca |
| F445 profilo baseline | già fatta | `baseline-prof.txt` copre `com.metrowin.launcher.**` |
| F446 aggiorna l'indice da solo | già fatta | `auto_update` |
| F447 solo Wi-Fi | già fatta | `bg_wifi` e `wifi_big` |
| F448 controllo in background | già fatta | `bg_updates` |
| F449 notifiche degli aggiornamenti | fatta | `notify_updates`, acceso |
| F450 app non compatibili | già fatta | `show_incompat` |
| F451 mostra le anti-funzionalità | fatta | `show_anti`, spento: scritte in riga |
| F452 nascondi le app con anti-funzionalità scelte | fatta | `hide_anti`, spento + chip delle scelte nelle opzioni; vale per ogni elenco e ricerca |
| F453 scarica le icone | fatta | `icons`, acceso; spento: lettere colorate e nessuna richiesta |
| F454 screenshot | già fatta | `screenshots` |
| F455 Shizuku per installare | già fatta | `shizuku_install` |
| F456 apri dopo l'installazione | già fatta | `open_after` |
| F457 tieni gli APK | già fatta | `keep_apk` |
| F458 conferma prima di installare | fatta | `confirm_install`, spento, con il peso |
| F459 riquadro vivo | già fatta | `mini.fdroid.live_tile` |
| F460 cronologia delle ricerche | fatta | `search_history`, acceso; spento non salva e non mostra |
| F461 modalità riservata | già fatta | `private_mode` |
| F462 ordinamento predefinito | già fatta | l'ordine scelto resta (F59, `store.sort`) |
| F463 pagina iniziale | fatta | scelta «Apri su»: l'ultima usata o una pagina |
| F464 densità | già fatta | F102 |
| F465 repository predefinito | coperta da F14 | la priorità dei repository decide quale vince |
| F466 browser per i link | già fatta | F310 |
| F467 soglia per solo Wi-Fi | già fatta | F191, scelta «Dimensione» |
| F468 ripristina le opzioni | già fatta | F381 |
| F469 opzioni nel backup | già fatta | F340 |
| F470 pagina Informazioni | fatta | versione, Android e processore, catalogo, repository, licenze (nella stessa pagina della diagnostica) |
| F471 parser su indici sintetici | fatta | test con campi mancanti, tipi sbagliati, valori enormi; nome e riassunto ora tagliati a 300 caratteri |
| F472 indice reale, saltato se manca | fatta | `FdPerfTest` con `assumeTrue` |
| F473 firma con vettori noti | già fatta | `FdNetTest` (entry.jar reale, jar alterato, file grande) |
| F474 versioni e canali | già fatta | `FdroidIndexTest`, `FdInstallUpdateTest` |
| F475 coda (pausa, ripresa, annulla) | parziale | test di pausa, doppia pausa e annulla; la ripresa avvia la rete e non è nei test unitari |
| F476 hash sbagliato | già fatta | F330 (`FdSecurityListsTest`) |
| F477 redirect non ammessi | già fatta | F330 |
| F478 filtri per permessi e anti-funzionalità | fatta | test con tre filtri di permesso e l'esclusione di anti-funzionalità |
| F479 ordine stabile | fatta | test: stesso ordine qualunque sia l'ordine di lettura (tutti gli ordinamenti) |
| F480 ricerca (accenti, refusi, più parole) | già fatta | `FdSearchTest`, `FdDbTest`; ora anche alfabeti non latini |
| F481 liste e ripristino | già fatta | `FdSecurityListsTest` |
| F482 opzioni nelle 6 lingue | fatta | test su ogni `FdOption` in 6 lingue; il resto è in `SettingsInfoTest`, `TranslationsTest` |
| F483 rotazione e stato | parziale | lo stato di schermata è `rememberSaveable` e le scelte sono in preferenze (test sul negozio); la rotazione non è provata sull'emulatore |
| F484 TalkBack con le etichette | fatta | test sulla descrizione e sulle azioni (non è TalkBack vero) |
| F485 registro delle installazioni | già fatta | `FdInstallUpdateTest`; la diagnostica mostra l'ultimo errore con il codice |
| F486 pagina diagnostica | fatta | ultimo errore, codice HTTP, durata, byte in rete e scompattati; provata |
| F487 copia diagnostica | fatta | senza nomi di app, senza ricerche, host dei repository tuoi nascosti; test |
| F488 errori dell'installatore con il codice | fatta | `STATUS_FAILURE_CONFLICT (5)` ecc. nella pagina e nel testo copiato |
| F489 voce nella lista «cosa non va?» | fatta | riga «F-Droid: l'ultimo scaricamento è riuscito» con consiglio, solo dopo il primo uso e finché l'errore non è risolto |
| F490 confronto con il server | fatta | pulsante che chiede `entry.jar` (stessa verifica di firma) e confronta data e numero; provato sull'emulatore |
| F491 controllo a mano | fatta | pulsante «Controlla le app installate con il catalogo»; provato |
| F492 app sparite dal catalogo | fatta | pagina Installate › «Non più nel catalogo»; non provata con un caso vero (nessuna app sparita) |
| F493 avviso | parziale | un avviso (banner) dopo un aggiornamento del catalogo, una volta per insieme di app; il motivo non c'è nell'indice |
| F494 statistiche locali | fatta | installate, aggiornate, tolte, fallite e tempi; mai inviate |
| F495 README, DOCUMENTAZIONE, CHANGELOG | parziale | DOCUMENTAZIONE (rete: gzip, blog, confronto), README en/it, `impostazioni-mappa.md`; il CHANGELOG non è toccato (lo scrive chi rilascia) |
| F496 schermo diviso | già fatta | F392 |
| F497 CSV del catalogo filtrato | fatta | menu … › «Salva l'elenco come CSV» (selettore di file); celle tra virgolette e senza formule eseguibili; test; non provato a mano il selettore |
| F498 blog di F-Droid | fatta | menu … › «Novità di F-Droid (blog)»: dopo conferma aggiunge `f-droid.org/feed.xml` alle fonti di Notizie e la apre; non scarica nulla finché non apri la fonte; non provata |
| F499 etichetta «nuova» | già fatta | F104 (30 giorni) |
| F500 solo catalogo | fatta | `catalog_only`, spento: spariscono i pulsanti di installazione e aggiornamento e `FdTransfers.start` non fa nulla; test |

Conteggio (100 voci, F401–F500): 50 fatte, 40 già fatte, 6 parziali (F417, F426, F475, F483, F493, F495), 2 coperte da altre voci (F424, F465), 2 saltate (F427, F441). F396–F400 (iniziate dalla sessione 5) restano come lì: righe e categorie a 48 dp, il binario delle lettere e i chip no; l'accessibilità non è stata provata con TalkBack vero.

Test sessione 6: `FdSession6Test` (nuovo), `FdPerfTest` (con l'indice reale; provato una volta con `FDROID_INDEX_V2`, saltato nella suite). Suite completa `:app:testDebugUnitTest --offline` verde: 4160 test, 0 falliti, 2 saltati (i due di `FdPerfTest`); `tools/check-translations.py` ok.

Prova sull'emulatore (debug): avvio a freddo del launcher dopo `force-stop` senza ANR; mini app aperta (3,1 s fino alla prima lista), menu «…» con le voci nuove, pagina «Informazioni e diagnostica» (versione, catalogo, tempi, installatore, statistiche), «Confronta con il server» (rete vera: stesso indice, 5002 app) e «Controlla le app installate» (nessuna sparita); nessun crash in logcat. Non provati: rotazione, TalkBack, esportazione CSV, blog in Notizie, pausa a schermo spento, riquadro, scheda con le anti-funzionalità in riga.

Rischi aperti: la richiesta gzip esplicita funziona con i server di F-Droid (provato sull'indice completo solo come confronto in curl, non scaricando di nuovo il catalogo sull'emulatore); la pagina diagnostica legge i dati una volta all'apertura (dopo «Confronta» si aggiorna alla riapertura); `FdBlog` modifica l'elenco delle fonti di Notizie solo dopo conferma; la riga F-Droid in «cosa non va?» legge le preferenze, non il database; il banner delle app sparite usa le preferenze del catalogo e fa una lettura dell'installatore di ogni app (su un thread di IO).
