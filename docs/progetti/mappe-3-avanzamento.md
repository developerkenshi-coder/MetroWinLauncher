# Avanzamento Mappe 3

Una sezione per sessione. Regole: `mappe-2-brief.md` e `mappe-3-brief.md`.

## S1 Cercare e trovare luoghi (1–10)

File nuovi in `maps/`: `MapsExplore.kt` (logica pura: `QuickChips`, `Viewed`, `AreaSearch`, `Duplicates`, `ListShare`), `MapsExploreUi.kt` (`TapCard`, `AreaButton`, `ChipsDialog`), `MapsListsUi.kt` (intestazione lista con icona, formati di condivisione, «Nuova lista»), `MapsPlaceMedia.kt` (foto e nota vocale). Cambiati: `MapsData.kt` (`Nearby` a 12 categorie, `areaUrl`, `parseTap`, `tapPlace`, `inArea`, `searchUrl(bounded)`, `MapsStore`: chip, icone delle liste, visti; opzione `VoiceNote`), `MapsGeo.kt` (`Geo.parse`), `MapsScreen.kt`, `MapsSheet.kt`, `MapsPages.kt`, `MapsDialogs.kt`, `MapsChrome.kt`, `MapsGlyphs.kt` (8 segni nuovi), `MapsPlaces.kt`. Stringhe `mp9_*` in `strings.xml` (6 lingue, `check-translations.py` verde).

| Voce | Stato | Note |
|---|---|---|
| 1 tocco su un luogo | fatta | zoom ≥ 15, scheda piatta sotto i chip (nome, tipo, aperto/chiuso, orari) senza segnaposto; un tocco sulla scheda apre il luogo. Usa l'opzione `Reverse` che esiste già (nessun interruttore nuovo, come dice il brief); richiesta dopo 350 ms di quiete, 1/s dal cancello di Nominatim. Mostra solo oggetti con nome entro 80 m dal tocco, mai strade. Provata sull'emulatore (Duomo di Milano) |
| 2 «Cerca in quest'area» | fatta | compare dopo uno spostamento (> 1/4 della larghezza) o uno zoom ≥ 1 rispetto alla ricerca; ripete le parole (`bounded=1` nel riquadro visibile) o la categoria nel riquadro. Nessun interruttore: parte solo da un tocco, come la ricerca. Provata |
| 3 chip personalizzabili | fatta | «+» in fondo ai chip e pulsante in Opzioni › Aspetto: su, giù, togli, aggiungi, «torna ai chip iniziali». Casa e Lavoro restano (si possono spostare). Max 14. Provata |
| 4 categorie nuove | fatta | ricarica, parcheggio, supermercato, posta, ospedale, caffè, hotel, WC in `Nearby`, nei chip e nella ricerca; segni disegnati per le categorie senza. Per i tag non `amenity` (supermercato, hotel) Nominatim vuole `q=[shop=supermarket]`, provato con una richiesta vera. Provata (ricarica) |
| 5 liste con nome e icona | parziale | «Nuova lista» (con «Da provare» e «Vacanza» come idee), icona a scelta toccando il quadrato (12 segni), un luogo salvato entra in una lista dalla sua scheda o da «Sposta in lista» (con i nomi esistenti), liste vuote visibili ed eliminabili, condivisione di una lista intera come testo, GPX, KML o GeoJSON (selettore di sistema). Manca: rinominare una lista (si crea la nuova e si spostano i luoghi); una lista è ancora la categoria del luogo (nessun campo dati nuovo) |
| 6 foto e nota vocale | fatta | nella scheda di un luogo salvato. Foto dal selettore del sistema (`PickVisualMedia`), copia ridotta a 1280 px, ruotata e **senza EXIF** (posizione e ora della foto non restano), in `files/maps_media/`. Nota vocale ⚠ (interruttore `voice_note`, spento, gruppo Privacy): 60 s, m4a, permesso del microfono alla prima registrazione, niente rete. I file dei luoghi non più salvati si tolgono all'apertura. Non provate sull'emulatore (selettore e microfono) |
| 7 visti di recente | fatta | fino a 15, riga in Salvati (5 mostrati) con «Svuota»; solo con la cronologia accesa; non i segnaposto del tocco lungo. Provata |
| 8 nei dintorni | fatta | chip «Nei dintorni ▼» nella scheda di un luogo, le 12 categorie intorno al luogo (Nominatim, stessa funzione di «vicino a me»). Non provata a mano (provata la stessa funzione intorno a te) |
| 9 doppioni | fatta | stesso punto o stesso nome entro 60 m; avviso in Salvati con «Unisci» (tiene note, colore, lista, telefono, sito, orari del primo che li ha) e «Annulla». Solo test |
| 10 coordinate e link | fatta | già c'erano decimali, gradi (N S E W dopo il numero), Plus Code lungo, geo:, OSM. Aggiunti: lettera prima (`N45.5 E12.3`), Plus Code corto letto vicino al centro della mappa («9G8F+6X», senza altre parole), link Google (`!3d!4d`, `@`, `q`, `query`, `destination`, `/search/lat,lon`), Apple (`ll`, `sll`, `daddr`, `q`), OSM `?lat=&lon=`, `geo:0,0?q=lat,lon`. Provata con un link Google. I link brevi (`maps.app.goo.gl`, `goo.gl`) non si leggono senza rete: restano testo |

### Scelte
- Un'opzione nuova sola, `VoiceNote` (ascolta). Tocco su un luogo, «Cerca in quest'area» e «Nei dintorni» mandano un punto o un riquadro a Nominatim solo su azione dell'utente; il tocco usa `Reverse` (acceso di base, già «i» e riga nei documenti, aggiornati), gli altri due non hanno interruttore. «i», riga in `docs/impostazioni-mappa.md`, permessi in `docs/DOCUMENTAZIONE.md`, README en/it e testo della privacy (6 lingue) aggiornati.
- `PlaceText.kind`: «cafe» ora è il segno del caffè, non «food» (test cambiato).
- Le categorie in «Vicino a me» diventano 12: la riga è un `FlowRow`.
- `MapsScreen` resta sotto i 16 KB di bytecode nel metodo principale (limite 64 KB).

### Test
`MapsFindTest` (nuovo, 21: tocco, riquadro, chip, categorie e URL, liste, foto, visti, doppioni, link, lettera prima, Plus Code corto). `MapsFit*` (6 lingue × 4 grandezze di testo) con 9 schede nuove: scheda del luogo con liste e media, «dintorni» aperta, scheda del tocco (anche con nome lungo), pulsante area, chip, ricerca con le 12 categorie, nuova lista, Salvati con liste, doppioni e visti. Verdi: `*Maps*`, `*Settings*`, `*TranslationsTest` (1124 prove).
Emulatore (release): provati 1, 2, 3, 4, 7, 10 a schermo; non provati a mano 5 (condivisione), 6, 8, 9.

### Rischi aperti
- Il tocco manda il punto a Nominatim a ogni tocco con zoom ≥ 15 (con `Reverse` acceso, come il tocco lungo); l'utente che non lo vuole spegne `Reverse`, che spegne anche l'indirizzo del tocco lungo.
- Nominatim a volte dà un oggetto vicino ma non quello toccato (filtro 80 m).
- Foto e note di un luogo sono legate alle coordinate: un luogo importato di nuovo con le stesse coordinate le ritrova.
- La nota vocale non parte se il Registratore sta già registrando (microfono occupato): avviso.

## S2 Percorso (11–20) e modo notte (38)

File nuovi in `maps/`: `MapsJourney.kt` (logica pura: `Journey` riordino, auto+piedi, tratti e colori, costi, soste, orari; `SavedTrip`/`Trips` file dei viaggi), `MapsJourneyUi.kt` (`JourneyState`, ricerche, pulsanti nella pagina Vai e nel foglio del percorso, finestre Costo, Soste, Salva viaggio, domanda dell'interruttore, riga «Viaggi» in Salvati), `MapsSun.kt` (`Sun`, formule NOAA). Cambiati: `MapsScreen.kt` (azioni e disegno: pochi punti), `MapsPages.kt` (`GoActions.onBackHome` e `extra`, pulsante «Torna a casa»), `MapsSheet.kt` (`RouteSheetContent(extra)`, passo «park»), `MapsTransitUi.kt` (`TransitSheetContent(lead)`), `MapsData.kt` (`Route.walkFrom`, `MapsOption.RouteExtras`, tariffe in `MapsStore`), `MapsPlan.kt`, `MapsNav.kt`. Nessun campo in `LauncherSettings`. Un solo interruttore nuovo, `route_extras` ⚠ (gruppo Percorso, spento): 12, 13 e 19 mandano a Nominatim l'arrivo o fino a 5 punti del percorso solo al tocco; con l'interruttore spento il pulsante apre la domanda con «Accendi». «i» (`infom_maps_route_extras`, `MiniInfoTable`), riga in `docs/impostazioni-mappa.md`, permessi in `DOCUMENTAZIONE.md`, README en/it, testo della privacy in 6 lingue. Stringhe `mp10_*` in 6 lingue.

| Voce | Stato | Note |
|---|---|---|
| 11 riordino tappe | fatta | Vai › Opzioni, da 3 tappe, max 10: vicino-più-prossimo + 2-opt in linea d'aria; l'ultima tappa resta ultima (la destinazione non cambia); senza posizione la prima tappa è la partenza. Dice quanti km in meno. Solo test |
| 12 auto a un parcheggio, poi a piedi | fatta | parcheggio più vicino all'arrivo (`amenity=parking`, raggio 1,5 km), due percorsi uniti (auto, piedi) con passo «Parcheggia e prosegui a piedi», tratto a piedi tratteggiato, segno P, tempo per tratto al tuo passo. Provata |
| 13 Park and Ride | parziale | stazione (`railway=station`, 5 km) attorno al punto al 60% della retta partenza–arrivo, non a 1 km dall'arrivo né a 500 m dalla partenza; poi mezzi Transitous dalla stazione, con partenza alla fine del tratto in auto. Richiede l'interruttore dei mezzi. Manca: scelta fra più stazioni, la linea dell'auto è solo disegnata (non si naviga), la stazione è la più vicina al punto, non la meglio collegata. Non provata (emulatore senza dati mezzi provati) |
| 14 colore per pendenza | fatta (e T25 resta) | «Per pendenza»: solo oltre +6% (rosso) e sotto −6% (blu), il resto col colore del modo, anche in auto; usa il profilo (si carica con «Mostra il profilo», Open-Meteo). Senza quote lo dice. T25 (verde/giallo/rosso a piedi e in bici) non toccato. Solo test e schede |
| 15 colore per strada | parziale | autostrada, pedaggio, traghetto (tratteggiato) da `classes` e `mode` degli incroci, con legenda. Mancano: sterrato e gallerie, che FOSSGIS non dà (detto nel foglio); in città la riga dice che il server non dà tipi di strada. Provata (messaggio) |
| 16 torna a casa | fatta | pulsante «Torna a casa» in Vai (se Casa c'è) e nel foglio del percorso (se non arriva già a Casa); percorso dalla posizione col modo usato per Casa; con i mezzi cerca i viaggi da ora, il primo è il prossimo mezzo («Prima: linea…»). Non provata a schermo (Casa non impostata) |
| 17 partenze tra | fatta | Vai › Opzioni: Ora / tra 15 / 30 / 60 min; «Arrivi alle» del foglio ne tiene conto, per i mezzi mette `time`; «Confronta gli orari» chiede i tre percorsi (e i mezzi se acceso) una volta e mostra l'arrivo di ognuno, in ordine. Senza traffico finto, detto. Nessun interruttore: sono le stesse richieste del percorso, su tocco. Provata |
| 18 costo del viaggio | parziale | auto: carburante (consumo e prezzo di «Tempi, calorie e carburante») + pedaggi scritti dall'utente (non ricordati: valgono per il percorso); mezzi: un biglietto per azienda (`agencyName`), cifra ricordata in `MapsStore`; totale nel foglio. Manca: cifra per singola linea (solo per azienda); nessuna valuta (solo il numero). Provata (finestra) |
| 19 soste lungo l'auto | fatta | benzina, caffè o WC ogni 50/100/150 km (miglia con «miglia»), al massimo 5 punti, ognuno una ricerca Nominatim in riquadro di 1,5 km, in coda a 1/s dal cancello; riga «km · nome · a X dalla strada», un tocco apre il luogo. Provata la finestra e il «percorso più corto»; non vista una ricerca con risultati |
| 20 salva come viaggio | fatta | file JSON `files/maps_trips/trip_<ora>.json` (nome, note, modo, partenza, tappe, percorso, centro e zoom della mappa); max 50; riga «Viaggi» in Salvati con data e prima riga di nota, tocco = riapre (anche senza rete), ✕ elimina con «Annulla». Non c'è esporta/importa il file. Provata |
| 38 notte al tramonto vero | fatta | `Sun` (NOAA) + `NavMath.night(ora, lat, lon, ora del telefono)`: sole su/giù per posizione e data (giorni UTC attorno, sole di mezzanotte e notte polare); posizione = ultima lettura GPS o ultima vista della mappa; senza nulla, 19–06 come prima. Nessun margine di un'ora. Solo test |

### Scelte
- Un'opzione sola per 12, 13 e 19 (stessa natura: cercano luoghi vicino al percorso su Nominatim). 16, 17, 18, 20 non mandano nulla di nuovo.
- Il brief diceva «Reykjavik d'estate sole sempre su»: non è vero (65°N sotto il circolo polare: tramonto 00:04, alba 02:55). Il test ha Reykjavik con la notte breve e Tromsø per il sole di mezzanotte e la notte polare.
- Pulsanti nuovi: nella pagina Vai dentro Opzioni (chiusa di base), tranne «Torna a casa» sempre visibile; nel foglio del percorso sotto i pulsanti, chip piccoli.
- Il percorso unito auto+piedi è un `Route` solo (`walkFrom` = dove inizia il tratto a piedi, salvato anche nei percorsi salvati); la guida lo tratta come auto e un ricalcolo lo sostituisce con un percorso in auto.
- L'orario «tra N min» non cambia la durata (nessuna previsione del traffico).

### Test
Verdi: `*Maps*`, `*Settings*`, `*TranslationsTest` (include `MapsJourneyTest` nuovo, 24 prove: sole a Milano, Tromsø, Reykjavik, Sydney, Honolulu; riordino con brute force e casi limite; auto+piedi; tratti e colori; costi; soste; viaggi su file, 50 al massimo; interruttore spento). `MapsFit*` con 17 schede nuove (Vai con opzioni aperte e confronto, foglio con extra, per strada, per pendenza con e senza quote, mezzi con costo e Park and Ride, costo auto/mezzi, soste in km e miglia, salva viaggio, domanda, viaggi in Salvati) × 6 lingue × 4 grandezze: ha trovato «nominatim.openstreetmap.org» spezzato nella domanda (ora «Nominatim») e il nome del viaggio tagliato (ora 4 righe). `tools/check-translations.py` ok. Emulatore (release, `adb emu geo fix`, Milano → Villa Reale di Monza): provati 12, 15 (messaggio), 17, 18 (finestra), 19 (domanda, finestra, «più corto»), 20 (salva, riapre), la domanda dell'interruttore; non provati a schermo 11, 13, 14, 16 e una ricerca di soste con risultati.

### Rischi aperti
- Sull'emulatore `route_extras` è rimasto acceso dopo la prova.
- Park and Ride: la stazione scelta può essere poco sensata (distanza dal punto, non collegamenti).
- Il viaggio salvato non tiene gli avvisi di aggancio (`snaps`) né le alternative.
- Tutto non salvato in git, come da regole.

## S3 Mezzi pubblici (21, 22, 23, 25, 26, 27, 28)

File nuovi in `maps/`: `MapsTransitLive.kt` (21: `Live` parser e posizioni, `VehicleLayer` livello della mappa, `LiveState`, ciclo `LiveVehicles`, `LiveBadge`), `MapsTransitMore.kt` (22, 23, 25, 26, 27, 28: `FavStop`, `TransitLogic` logica pura, `TransitMore` stato e richieste, `HereContent`, `BoardTools`, `FavoritesDialog`, `TripExtras`). Cambiati: `MapsTransit.kt` (campi nuovi di corse e tratti: `agencyUrl`, `agencyFareUrl`, `routeUrl`, `wheelchairAccessible`; `TransitFilters.access`; indirizzi `pastUrl`, `lastUrl`, `tripsUrl`; `Transit.trips`, `web`, `access`), `MapsTransitUi.kt` (sessione, filtro carrozzina, tabellone con strumenti), `MapsScreen.kt` (pochi punti: strato, badge, foglio 5, riga Salvati, finestre), `MapsDialogs.kt` (strato nel selettore dei livelli), `MapsData.kt` (opzione `TransitLive`, `transitFavs`, `useLive`). Nessun campo in `LauncherSettings`. Stringhe `mp11_*` e `infom_maps_transit_live` in 6 lingue; `infom_maps_transit`, testo privacy, `DOCUMENTAZIONE.md`, README en/it e `impostazioni-mappa.md` aggiornati.

Campi controllati con richieste vere (UA del brief): `stoptimes` (`agencyUrl`, `routeUrl` quasi sempre vuoto, `wheelchairAccessible` = `NOT_ACCESSIBLE` a Milano, `direction=EARLIER` dà le corse passate, `time`+`arriveBy=true` dà le ultime prima di un'ora), `plan` (`agencyFareUrl` vuoto a Milano, `pedestrianProfile=WHEELCHAIR` accettato), `map/trips` (risposta = lista di tratti di 1-3 minuti, `distance` è del viaggio intero e va ignorata; ATM senza `routeColor`; ~2% con `realTime`).

| Voce | Stato | Note |
|---|---|---|
| 21 mezzi in movimento ⚠ | fatta | interruttore nuovo `transit_live` (gruppo Mezzi pubblici, spento) e voce nel selettore dei livelli (solo con i mezzi accesi). Da zoom 14; posizione stimata ogni 20 s (nessuna richiesta), richiesta `map/trips` ogni 60 s sul riquadro in vista allargato del 25%, e prima (non meno di 20 s) se la mappa esce dal riquadro chiesto; solo con la schermata di Mappe in primo piano (ciclo di vita RESUMED) e la mappa in Esplora (non con Vai o Salvati sopra); riquadro pieno = tempo reale, vuoto = da orario; striscia sopra la mappa con numero, legenda e attribuzione (tocco = transitous.org/sources). Tratti sopra 40 minuti scartati (treni lunghi), al massimo 150 mezzi (i più vicini al centro). Il mezzo ferma alla fermata tra due tratti dello stesso viaggio (fino a 5 min). Provata su emulatore (Milano, di notte: 1 mezzo) |
| 22 preferiti con partenze | fatta | riga «Mezzi» (con numero) in Salvati, solo con i mezzi accesi; si aggiunge dal tabellone di una fermata: «☆ Fermata» (tutte le linee) e «☆ linea» per ogni linea; fino a 8 fermate; la schermata fa una richiesta per fermata all'apertura (4 prossime partenze, filtrate sulle linee scelte), un tocco apre il tabellone. Provata |
| 23 fermata qui | fatta | foglio di Esplora (scheda 5) solo con i mezzi accesi: pulsante «Cerca la fermata qui» (una azione = fino a 3 richieste: stop entro 150 m; se nessuna, entro 700 m; poi il tabellone `stopId`); mostra nome, distanza (se oltre 150 m lo dice), 6 partenze con ritardo, «Foglio orari · azienda» (`agencyUrl`) e «Foglio orari · linea» (`routeUrl`, quando c'è) con `ACTION_VIEW`, «Tutte le partenze». Nessun scaricamento di PDF. Provata |
| 25 ritardi delle ultime corse | fatta | nel tabellone, «Ritardi delle ultime corse»: una richiesta `direction=EARLIER`; per linea le ultime 5 corse con tempo reale, media; dice se il feed non dà ritardi per la linea o non tiene le corse passate. Non provata a schermo (solo test e scheda) |
| 26 ultimo mezzo | fatta | nel tabellone di una fermata (e quindi da quella preferita): «Ultimo mezzo», una richiesta (`time`=prossime 4:00, `arriveBy=true`), l'ultima partenza per linea e «Avviso 30 minuti prima» con `TransitAlarm`; nella scheda del viaggio «Ultimo viaggio del giorno»: una richiesta `plan` a ritroso dalle 4:00, il più tardi che parte, con lo stesso avviso. Fine giornata = 4:00 del telefono. Provata la fermata; il viaggio solo a test e scheda |
| 27 filtro carrozzina | fatta | chip «Carrozzina» nei filtri (salvato con gli altri, 6° numero): manda `pedestrianProfile=WHEELCHAIR`; toglie i viaggi con una linea `NOT_ACCESSIBLE` (se non ne resta nessuno li mostra tutti e lo dice); per tratto «accessibile / non accessibile / il feed non dice»; avviso nell'elenco e nel dettaglio quando il feed tace. Non provata a schermo |
| 28 biglietto | fatta | nel dettaglio del viaggio un chip «Biglietto · azienda» per azienda: `agencyFareUrl`, o il sito (`agencyUrl`) se manca; niente chip se non c'è nulla. Non provata a schermo (a Milano `agencyFareUrl` è vuoto: aprirebbe il sito) |

### Scelte
- Un interruttore solo nuovo (`transit_live`); tutto il resto vive dietro `PublicTransit`. Richieste solo su tocco, tranne la 21 (a tempo).
- Il «foglio Esplora» non esisteva senza luogo scelto: con i mezzi accesi è un foglio basso (scheda 5, senza chiusura) con la fermata qui; chiude la sua altezza con il livello salvato degli altri fogli.
- Un tocco su «Cerca la fermata qui» è la richiesta: non parte da sola all'apertura (la posizione va a Transitous solo se tocchi).
- `FavStop`: `all` (tutte le linee) più elenco di linee; entrambi vuoti = tolta.
- I siti si aprono con `ACTION_VIEW` solo se `http`/`https` (`Transit.web`); gli indirizzi `http` dei feed non sono richieste dell'app.
- Il tetto di `map/trips` è del giorno e salvato (`MapsStore.useLive`, 240 richieste: 4 ore di mappa continua).

### Test
Verdi `*Maps*`, `*Settings*`, `*TranslationsTest` (1814 prove) con `MapsTransitMoreTest` nuovo (15: campi nuovi letti, link, biglietti, indirizzi, fine giornata con fusi, ultimo per linea, ritardi passati, filtro carrozzina e sua codifica, preferiti e limite di 8, tetto giornaliero, parser dei tratti, interpolazione, sosta tra due tratti) e 14 schede nuove in `MapsFit*` × 6 lingue × 4 grandezze (fermata qui in 3 stati, tabellone con strumenti, preferiti, riga Salvati, dettaglio con carrozzina/ultimo viaggio, Vai con carrozzina, striscia dei mezzi in 5 stati, livelli): hanno trovato la striscia con il testo del tetto tagliato (ora 6 righe, spazio a destra per i pulsanti). `tools/check-translations.py` ok. Emulatore (release, Milano `geo fix`): provati 21, 22, 23, 25/26 (tabellone con stelle e «Ultimo mezzo»).

### Richieste nuove a Transitous e tetto
- `stoptimes?center&radius=150&n=40` (+ `radius=700` se vuoto) e `stoptimes?stopId&n=10` per «Fermata qui»: ≤ 3 per tocco.
- `stoptimes?stopId&n=20` per ogni preferito all'apertura della schermata: ≤ 8 per apertura (risposte tenute 5 min).
- `stoptimes?stopId&direction=EARLIER&n=40` (25) e `…&time&arriveBy=true&n=60` (26): 1 per tocco. `plan` all'indietro per l'ultimo viaggio: 1 per tocco (conta nei 720/giorno).
- `map/trips`: 1 al minuto con la mappa in primo piano e lo strato acceso, da zoom 14, max 240 al giorno; non tenuta nella cache (risposte da 100-400 KB, limite 3 MB).

### Rischi aperti
- Le posizioni sono stime: a Milano solo ~2% dei tratti ha tempo reale; la maggior parte è «da orario». Non misurato il costo di disegno e di lettura con molti mezzi (150 al massimo) su un telefono vero.
- Con Vai/Salvati sopra lo strato non chiede nulla, ma la sua ultima risposta resta per il minuto.
- `agencyUrl` dei feed è spesso `http://`: il browser può avvisare.
- Lo stato dell'emulatore: mezzi e mezzi in movimento restano accesi, un preferito salvato.
- Tutto non salvato in git, come da regole.

## S4 Notizie dei mezzi (24) e Cerca da tutto il launcher (50)

File nuovi: `maps/MapsNews.kt` (logica pura: `News` parser, `inForce`, `since`, `build`, `names`, `fresh`; `NewsLoader` richieste; `NewsNotice` notifica), `maps/MapsNewsUi.kt` (`NewsSession`, `NewsPage`, colonne `NewsToday`/`NewsLines`/`NewsCompanies`, `NewsTile`, `NewsGoTile`, `CityDialog`, scheletro), `data/MapsSearch.kt` (50: `MapsSearch.match`, `isPoint`). Cambiati: `MapsData.kt` (opzioni `NewsNotice` ⚠ spenta e `StartSearch` accesa; in `MapsStore`: tetto `useNews`, `newsNoteDay`, `newsCheckedAt`, `newsSeen`; la città è `special("city")`), `MapsTransit.kt` (`cached`, `fetch`), `MapsScreen.kt` (pagina `MapsPage.News`, dialogo `City`, gruppo «Mezzi pubblici» del menu Altro, controllo all'apertura, ingresso `EXTRA_NEWS`), `MapsPages.kt` (riquadro nella pagina Vai), `MapsDialogs.kt` (pulsante «La mia città» nel gruppo Mezzi pubblici), `MapsActivity.kt`, `GlobalSearch.kt`, `SearchState.kt`, `SearchOperators.kt` (operatore `maps:`), `MiniSearch.kt` (`MiniLink.MAPS`), `AppRepository.kt`, `LauncherViewModel.kt` (`mapsSearchOn`), `AppListScreen.kt` (riga). Nessun campo in `LauncherSettings`. Stringhe `mp12_*`, `search_*maps*`, `infom_maps_news_notice`, `infom_maps_start_search` in 6 lingue.

Campi controllati con richieste vere (UA del brief): `stoptimes` v5 ha il parametro `withAlerts` (default vero); gli avvisi stanno in `place.alerts` di ogni partenza (non in `plan`; `legs[].alerts` esiste solo nella spec v6). Milano, Berlino, Vienna, Zurigo: nessun avviso. Parigi (RATP) e Roma (Atac): avvisi veri, con `headerText`, `descriptionText` in HTML, `effect`, `communicationPeriod`, `impactPeriod`; mai `url` né `severityLevel` nei campioni. L'avviso è legato alla fermata, non alla linea: le linee di un avviso sono quelle delle partenze che lo portano, ridotte a quelle nominate nel titolo quando ce ne sono. `cancelled` e ritardi forti: nessun caso nei campioni (testati solo su dati finti). `agencyFareUrl` non c'è nelle partenze. `/api/experimental/map/routes` (linee con colori) pesa 2,8 MB: non usato.

| Voce | Stato | Note |
|---|---|---|
| 24.1 la città | fatta | pulsante «La mia città» (con il nome) nel gruppo Mezzi pubblici di Opzioni; anche dalla pagina Notizie se manca. Ricerca Nominatim (una richiesta al tocco di Cerca), luogo in `MapsStore` |
| 24.2 pagina Notizie | fatta | titolo «NOTIZIE» grande e leggero, città in accento, pivot `PivotHeader` + `HorizontalPager`: Oggi (il primo avviso in riquadro grande col colore della linea, gli altri piatti con barra del colore; tocco = testo intero; link «Maggiori informazioni» e «Sito» dell'azienda), Linee (colore e stato: regolare solo dove il feed dà tempo reale, sennò «da orario, nessun avviso»), Aziende (sito `agencyUrl`). Scheletro mentre carica, ora dell'ultimo aggiornamento, tira per aggiornare e pulsante. Carica solo all'apertura (o tirando), mai prima. Aperta dal menu Altro › Mezzi pubblici (solo con i mezzi accesi) e dal riquadro «Notizie» in Vai con i mezzi (numero di notizie dopo la prima lettura) |
| 24.3 notifica ⚠ | fatta | «Avvisi della mia città», interruttore `news_notice` (gruppo Mezzi pubblici, spento), «i», documenti. Solo all'apertura di Mappe, al massimo ogni 6 ore, una notifica al giorno, solo avvisi o corse cancellate nuovi (chiave già vista), solo con le notifiche già permesse (senza il permesso non chiede nemmeno al servizio); nessun servizio né WorkManager. Il tocco apre la pagina Notizie |
| 24.4 test | fatta | `MapsNewsTest` (17) |
| 50 «Cerca in Mappe» / «Apri in Mappe» | fatta | riga dopo il web (così Invio apre ancora il web). Indirizzo = cifra e parola, parola da strada (via, viale, piazza, street, road, avenue, platz, calle, rue…), o più di due parole senza altri risultati; coordinate (decimali, gradi, lettera prima, Plus Code lungo, geo:, link OSM/Google/Apple) = «Apri». Due numeri nudi non sono un luogo. Tocco = `MapsActivity` con `ACTION_SEND` (stesso ingresso di `placeOf`): punto aperto subito, parole nella ricerca di Mappe che parte da sola. Nessuna rete da Start. Operatore `maps:`. Interruttore `start_search` (Mappe, acceso, «i») perché `LauncherSettings` è piena |

### Parziali
- Avvisi legati alla fermata, non alla linea: i colori e le linee mostrate sono una stima (titolo che nomina la linea, altrimenti le linee delle partenze che lo portano).
- Copertura: una richiesta intorno al centro (raggio 1 km, 100 partenze) e una per ciascuna delle due fermate più importanti (`importance`), cioè solo le partenze dei prossimi minuti: un avviso su una linea che in quel momento non parte da lì non si vede. Niente «capilinea» (il feed non li dice).
- Biglietti: `agencyFareUrl` non è nelle partenze, nella colonna Aziende c'è solo il sito.
- Corse cancellate e ritardi forti non visti su dati veri (nessuno nei campioni).
- Gli avvisi dei feed sono nella lingua del feed (nessuna traduzione).

### Scelte
- Un'opzione ⚠ nuova (`news_notice`): la pagina sta già dietro `PublicTransit`. `start_search` è accesa perché da Start non parte nulla.
- La pagina non è `MapPage` ma ha il suo pivot (`PivotHeader` senza la riga con il nome dell'app); `MapsPage` ha un terzo valore, `News`.
- «Oggi» include un avviso se il periodo di comunicazione lo copre ora e l'impatto non è finito; ordine per `effect` (nessun servizio > ritardi > deviazione…), poi corse cancellate e ritardi forti ≥ 10 min (solo con tempo reale; da 5 min la linea è «in ritardo»).
- Tetto giornaliero 60 richieste in `MapsStore.useNews` (conta solo le richieste non già in cache di 5 minuti). Una visita costa da 1 a 3, quindi circa 20 visite al giorno. Il `plan` non è usato.

### Test
Verdi `*Maps*`, `*Settings*`, `*Search*`, `*TranslationsTest`: `MapsNewsTest` (17: parser con HTML e periodi, avvisi in vigore, raggruppamento per linea e titolo che nomina la linea, cancellate e ritardi, ordine, conteggi, nessun avviso, doppioni, fermate principali, nuovi da dire, tetto e `newsSeen`, città in `MapsStore`), `MapsSearchTest` (10: indirizzi, parole da strada, tre parole, una parola, coordinate e link, due numeri, link non di mappa, `MiniLink.maps`, operatore) e 13 schede nuove in `MapsFit*` × 6 lingue × 4 grandezze (Oggi pieno, aperto, senza avvisi, tetto, senza dati, carica, non letto, errore, Linee, Aziende, pagina senza città, riquadro in Vai, scelta città): ha trovato «nominatim.openstreetmap.org» spezzato nella nota della città (ora «Nominatim»). `tools/check-translations.py` ok. Emulatore (release, Milano `geo fix`): provati menu, scelta città (Roma Capitale), pagina Notizie con avvisi veri di Atac, Linee, Aziende, riquadro in Vai con il numero, riga «Cerca in Mappe» in Start che apre Mappe con la ricerca; non provati a mano la notifica (serve il permesso e 6 ore) e il tira-per-aggiornare.

### Richieste nuove a Transitous e tetto
- `stoptimes?center&radius=1000&n=100&withAlerts=true` e, per le due fermate più importanti, `stoptimes?stopId&n=60&withAlerts=true`: da 1 a 3 per apertura della pagina (o tirata, dopo 5 minuti) o per il controllo all'apertura di Mappe (solo con l'interruttore, max ogni 6 ore). Risposte 100-330 KB (limite 2 MB), tenute 5 minuti. Tetto: 60 al giorno in `MapsStore`.

### Rischi aperti
- Sull'emulatore restano la città (Roma Capitale), i mezzi accesi e `news_notice` spento.
- L'HTML degli avvisi è ridotto a testo con regole semplici (tag, entità, a capo): feed strani possono dare testo sporco.
- Una visita a una città grande manda il suo centro a Transitous ad ogni apertura dopo 5 minuti: il tetto di 60 lo limita.
- Tutto non salvato in git, come da regole.
