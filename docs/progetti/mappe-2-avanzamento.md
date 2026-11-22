# Avanzamento Mappe 2

Una sezione per sessione. Stato: **fatta**, **parziale**, **saltata** (motivo). Regole: `mappe-2-brief.md`.

## S1 Struttura (G1–G39, G60)

File in `app/src/main/java/com/metrowin/launcher/maps/`: `MapsScreen.kt` (stato e logica, 900 → ~560 righe), **nuovi** `MapsSheet.kt` (foglio a 3 altezze, contenuto di luogo, risultati, percorso, `stepText`), `MapsPages.kt` (pagine Vai e Salvati, `Plan`, elenchi percorsi/tracce/luoghi), `MapsChrome.kt` (ricerca in alto, chip, pulsanti, menu Altro a gruppi, guida, legenda, banner senza rete), `MapsSupport.kt` (segnaposto, punto posizione, frecce, file; prima in `MapsScreen.kt`). `MapsDialogs.kt` tiene ricerca, modifica, offline, livelli, opzioni, server, privacy. Tolti `PlaceDialog`, `PlanDialog`, `RouteDialog`, `RoutesDialog`, `PlacesDialog` (diventati foglio e pagine, stesse funzioni M1–M50, stessi tag di test). `MapsTiles.kt`: `loading()`. Nessun campo in `LauncherSettings`.

Disegno: Esplora = mappa a tutto schermo con riquadro di ricerca piatto + quadrato d'accento «Indicazioni», chip (Casa, Lavoro, Benzina, Farmacia, Cibo, Bancomat), pulsante livelli, a destra in basso Io / nord (solo se ruotata) / zoom (opzione) sopra il foglio. Foglio unico per luogo, risultati, percorso (3 altezze, ricorda l'ultima, si chiude trascinando giù; il percorso ha la sua X). Barra `AppBar` a 4 voci Esplora · Vai · Salvati · Altro. Vai e Salvati: pagine con `PageSwitch` (turnstile Metro, Indietro/gesto). Altro: menu a gruppi (Percorsi, Mappa, Luoghi, Strumenti, Impostazioni).

### Scelte sul disegno (dove G e disegno divergevano, vale il disegno)
- G3: barra «Esplora · Vai · Salvati · Altro», non «Cerca, Io, Luoghi, Altro». Cerca = riquadro in alto; Io = pulsante sulla mappa.
- G13: niente Pivot Mappa·Luoghi·Percorsi: pagine Vai (stop, modo, recenti, percorsi salvati e tracce) e Salvati (Casa, Lavoro, preferiti, import/export).
- G14: titolo grande «MAPPE» (nome dell'app) e sotto, in accento, il nome della pagina (Vai, Salvati).
- «Vai» ha Auto/Bici/Piedi: il trasporto pubblico arriva in S5. «Chiama» nel foglio del luogo manca: non c'è il telefono nei dati (G77/G78, S2).
- I campi Da/A di T1 sono solo il minimo per rendere Vai usabile: «Da» (tocca per scegliere, ✕ torna alla posizione) e «Tappa/A: scegli un luogo» (apre la ricerca in modalità scelta). Il resto di T1 resta a S3.
- Voci che servono dati di S2/S3 non sono state anticipate.

### Voci
| Voce | Stato | Note |
|---|---|---|
| G1 campo in alto | fatta | apre la ricerca; × cancella luogo/risultati/percorso |
| G2 Indicazioni | fatta | quadrato d'accento; col luogo aperto lo mette come destinazione |
| G3 barra a 4 voci | fatta | vedi scelte |
| G4 menu Altro a gruppi | fatta | 5 gruppi con titolo, scorre |
| G5 chip | fatta | Casa/Lavoro (se vuoti apre Salvati); gli altri 4 chiamano Overpass solo al tocco |
| G6 pulsanti sotto il pollice | fatta | salgono con il foglio, nascosti col foglio quasi pieno |
| G7 nord solo se ruotata | fatta | |
| G8 zoom spegnibile | fatta | opzione `zoom_buttons` (accesa), 6 lingue, «i», docs |
| G9 primo avvio | fatta | 3 schede (Avanti/Salta) al primo avvio; riapribile da Altro › Guida |
| G10 suggerimento una volta | fatta | «Tocca a lungo…», 7 s, dopo la guida; una volta sola |
| G11 foglio a 3 altezze | fatta | provato (trascinando) |
| G12 ricorda altezza, chiude in giù | fatta | `MapsStore.sheetLevel`; test sulle soglie |
| G13 elenchi come pagine | fatta | per disegno: pagine Vai e Salvati |
| G14 titolo MAPPE | fatta | vedi scelte |
| G15 transizioni Metro | fatta | pagine con turnstile, foglio che sale; spenti con «riduci animazioni» |
| G16 icona del tipo | parziale | segno di testo (+, F, R, ATM) per i risultati di «Vicino a me»; niente per i preferiti. Icone vettoriali = G40 (S2) |
| G17 nome sotto il segnaposto | fatta | selezionato e risultati; provato sul selezionato |
| G18 selezionato più grande, rimbalzo | parziale | più grande (30 dp); manca il rimbalzo |
| G19 punto WP con alone | fatta | disco d'accento, anello che pulsa (ridisegno ~12/s solo se c'è una posizione) |
| G20 cono di direzione | parziale | cono con la bussola del telefono (nord magnetico, senza declinazione); visto sull'emulatore |
| G21 cerchio di precisione discreto | fatta | bordo 2 px, riempimento 10% |
| G22 linea per modo | fatta | auto piena, piedi tratteggiata, bici verde (piedi/bici non provate dal vero) |
| G23 contorno chiaro/scuro | fatta | |
| G24 frecce di direzione | fatta | |
| G25 alternative in grigio, tocco sceglie | fatta | tocco sulla linea o sul tempo; il tocco sulla linea non provato con il dito |
| G26 bolla del tempo | fatta | |
| G27 partenza/arrivo | fatta | cerchio vuoto, bandiera |
| G28 tappe numerate | fatta | |
| G29 percorso già fatto più chiaro | fatta | codice; non provata in navigazione vera |
| G30 inquadra con margini | fatta | margine per ricerca in alto e foglio; funzione `padded` con test |
| G31 foglio non copre il segnaposto | fatta | camera spostata di metà foglio |
| G32 camera animata | fatta | |
| G33 scatto a nord | fatta | entro 6°, non mentre la mappa segue la guida (`snapNorth`, test); non provata con due dita |
| G34 Io riappare dopo il trascinamento | fatta | coperta: «Io» è sempre visibile e si spegne al trascinamento |
| G35 sfondo tile in tinta col tema | fatta | |
| G36 barra mentre i tile arrivano | fatta | `MetroProgressBar` in alto con `MapsTiles.loading()`; non vista sullo schermo (tile subito in cache) |
| G37 banner senza rete | fatta | con pulsante verso le mappe offline; non provato (emulatore in rete) |
| G38 legenda | fatta | Altro › Legenda |
| G39 tinta d'accento | fatta | opzione `accent_tint` (spenta), 6 lingue, «i», docs; non guardata a schermo |
| G60 un solo componente di foglio | fatta | `Panel` per le finestre, `MapSheet` per i fogli; stesso carattere e margini |

Conteggio: 37 fatte, 3 parziali (G16, G18, G20), 0 saltate.

### Test
Eseguiti: `SettingsCoverageTest`, `SettingsInfoTest`, `SettingsMapTest`, `TranslationsTest`, `MapsSheetTest` (nuovo: altezze del foglio, scatto a nord, `padded`, store), `MapsGeoTest`, `MapsDataTest`: tutti verdi (55 test). `tools/check-translations.py` ok. Suite completa non lanciata (spetta a S5).

Emulatore: compilato con `-PidSuffix=.test` (l'app dell'emulatore è firmata con la chiave ufficiale: `adb install -r` del debug dà `INSTALL_FAILED_UPDATE_INCOMPATIBLE`); MapsActivity avviata con `am start -n com.metrowin.launcher.test/com.metrowin.launcher.maps.MapsActivity`. Provati: guida, riquadro di ricerca e chip, tocco lungo e foglio (picco), Indicazioni con 2 percorsi (linea, bordo, frecce, bolle, bandiera, alternativa in grigio), foglio a metà trascinando, pagina Vai, menu Altro, pagina Salvati. Non provati: chip Carburante (nessun risultato visto, Overpass lento o vuoto), ricerca dal riquadro, navigazione, tocco sulla linea grigia, piedi/bici, TalkBack, rotazione con dita.

### Rischi aperti
- `LocationDot` ridisegna la mappa ~12 volte al secondo mentre c'è una posizione: da guardare sulla batteria.
- Il foglio è nel composable di `PageSwitch`: la mappa ruota con la pagina durante il turnstile (provato solo Vai/Salvati con la mappa ferma).
- Dopo l'aggiornamento chi ha già usato Mappe vede la guida una volta.
- Il cono usa il nord magnetico.
- Tutto non salvato in git (come da regole); `app/src/main/java/.../maps/` è ancora non tracciata.

## S2 Aspetto e luoghi (G40–G59, G61–G100 + parziali di S1)

File nuovi in `maps/`: `MapsGlyphs.kt` (segni disegnati a linea: farmacia, benzina, cibo, bancomat, parcheggio, casa, lavoro, auto, bici, piedi, più, meno, posizione, microfono; un solo disegno per marcatori e liste), `MapsPlaces.kt` (`PlaceText`: tipo, indirizzo alla maniera del paese, contatti, vento; `OpeningHours`: orari OSM). Modificati `MapsData.kt` (`Place` con telefono, sito, e-mail, orari, tipo salvato nei preferiti; URL con `extratags=1&addressdetails=1`, stessa richiesta, stesso host, cache e 1 richiesta/s invariati), `MapsSheet.kt`, `MapsPages.kt`, `MapsDialogs.kt`, `MapsChrome.kt`, `MapsSupport.kt`, `MapsScreen.kt`. Nessun campo in `LauncherSettings`. Sette interruttori nuovi in `MapsOption` (tutti spenti): `dictation` ⚠, `compact`, `contrast`, `big_buttons`, `left_hand`, `one_hand`, `fullscreen` (6 lingue, «i», `MiniInfoTable`, `docs/impostazioni-mappa.md`).

### Parziali di S1 chiusi
- G16: icone vettoriali di tipo su risultati, preferiti (il tipo ora si salva), Casa, Lavoro, parcheggio.
- G18: rimbalzo del segnaposto scelto (`BounceDrawable`, non si ripete con lo zoom).
- G20: cono con la declinazione magnetica (`GeomagneticField`), nord vero.
- Rischio «ridisegno 12/s»: `LocationDot` non ridisegna più in continuo. Ridisegno solo se il punto si sposta di più di 3 m o la bussola gira di più di 5°; l'anello pulsa 2,4 s dopo uno spostamento e poi riposa 6 s (fermo = 0 ridisegni; spento con «riduci animazioni»). `LaunchedEffect(fix)` invalida solo se serve.

### Voci
| Voce | Stato | Note |
|---|---|---|
| G40 icone vettoriali | fatta | barra (Pin, Arrow, Star, Menu), pulsanti mappa (più, meno, posizione), righe, legenda, orologio nei recenti. Restano testo ▲▼✕ nella pagina Vai (di S3, T4) |
| G41 etichette barra | già fatta (S1) | |
| G42 testi fino a 1,6 | fatta | provata da G100: ha trovato parole spezzate nei 4 pulsanti della scheda, ora vanno a capo (FlowRow) |
| G43 riquadri pieni con bordo | già fatta (S1) | `onMap()` |
| G44 tema scuro | già fatta | bordo accento visibile, segnaposto con bordo bianco |
| G45 accento della mini app | già fatta | lo dà il launcher (Impostazioni > Tema, accento per mini app, `miniAccents`): nessun duplicato in Mappe |
| G46 righe a due righe | fatta | `PlaceRow`: segno a sinistra, nome, tipo · indirizzo, distanza a destra |
| G47 aree ≥ 48 dp | fatta | pulsanti mappa 48 (prima 44), chip 48, livelli 48 |
| G48 inclinazione | già fatta | `metroPress` |
| G49 vibrazione | già fatta (S1) | tocco lungo |
| G50 righe che entrano a scala | fatta | `appear()`, spenta con «riduci animazioni» |
| G51 densità | fatta | `compact` |
| G52 icone di categoria | fatta | 7 segni; altri tipi OSM restano con la lettera |
| G53 colore della categoria | fatta | colore del preferito sul segnaposto; titoli delle liste con il colore |
| G54 vuoto con illustrazione | fatta | Salvati vuoto: stella grande, frase, «Aggiungi il primo luogo» (apre la ricerca) |
| G55 errori con pulsante | parziale | ricerca: «Riprova» e «Cerca nei miei luoghi»; gli errori di percorso restano toast (S3) |
| G56 scheletro di caricamento | fatta | nella ricerca; la barra sottile in alto resta per i tile |
| G57 testi brevi | fatta | test: 16 etichette di pulsanti ≤ 14 caratteri in 6 lingue |
| G58 contrasto alto | fatta | `contrast`: bordi 3 dp del colore del testo, segnaposto con bordo nero e fondo più scuro, contorno del percorso più largo |
| G59 barra dati | fatta | una riga con velocità e direzione; un tocco apre quota e coordinate (tocco = copia) |
| G61 prima di scrivere | fatta | Casa, Lavoro, 4 preferiti, recenti, vicino a me |
| G62 risultati | fatta | icona, nome in grassetto, indirizzo corto, distanza |
| G63 parole evidenziate | fatta | `MetroText(highlight)` |
| G64 Elenco / Mappa | fatta | sul foglio dei risultati: «Mappa» = foglio basso |
| G65 filtri | fatta | Vicini (< 3 km), Aperti ora (se c'è un orario), per tipo |
| G66 scorri per togliere + Annulla | fatta | recenti nella ricerca e preferiti in Salvati (`SwipeRow`, azioni anche per TalkBack) |
| G67 tasto Cerca, tastiera | fatta | la tastiera si chiude scorrendo la lista |
| G68 × e dettatura ⚠ | fatta | × del campo; microfono solo con `dictation` (spenta): `RecognizerIntent`, nessun permesso nostro; riga nei documenti dei permessi, README en/it, testo della privacy in 6 lingue. Non provata (l'emulatore non ha servizio vocale) |
| G69 nessun risultato | fatta | con consigli |
| G70 nessuna rete nella ricerca | fatta | via G55 |
| G71 ricerca nei preferiti e ordine | fatta | campo (da 4 luoghi), distanza / nome / recenti |
| G72 liste con nome e colore | fatta | la «lista» è la categoria del luogo; «Sposta in lista» in selezione; titolo con il colore |
| G73 intestazioni | parziale | intestazioni a sezione, non fisse (la pagina è una colonna che scorre) |
| G74 indice rapido | saltata | i risultati sono al massimo 8; per i preferiti c'è il campo di ricerca |
| G75 selezione multipla | fatta | Seleziona: elimina, sposta in lista, esporta |
| G76 scheda | fatta | nome grande, tipo · distanza, Indicazioni pieno, Salva, Condividi, Chiama (se c'è il telefono) |
| G77 orari e «aperto ora» | fatta | `extratags`, lettore degli orari comuni (24/7, giorni, più fasce, off, oltre mezzanotte); ciò che non capisce non lo indovina |
| G78 telefono, sito, e-mail | fatta | righe toccabili (`ACTION_DIAL`, `ACTION_VIEW` solo http/https, `ACTION_SENDTO`); nessun permesso |
| G79 indirizzo del paese | fatta | via e civico, CAP, città (civico prima in US/GB/FR...); anche per il tocco lungo |
| G80 tempo a piedi subito | fatta | linea d'aria a 5 km/h |
| G81 selettore a icone | parziale | auto, bici, piedi; il trasporto pubblico arriva con S5 |
| G82 azione principale piena | fatta | |
| G83 trascinare il segnaposto | fatta | solo per il pin del tocco lungo: tocco lungo sul pin e trascina; l'indirizzo si richiede di nuovo. Non provata con il dito |
| G84 Casa / Lavoro in evidenza | fatta | nella scheda e sul segnaposto (casa e valigetta) |
| G85 condividi come immagine | fatta | istantanea della mappa con banda col nome e «© OpenStreetMap»; non provata fino alla condivisione |
| G86 note e colore dal foglio | fatta | per i luoghi salvati |
| G87 distanza e direzione | fatta | «410 m verso S», un tocco copia |
| G88 coordinate piccole | fatta | |
| G89 dettagli scorrendo | fatta | l'altezza bassa mostra solo nome e pulsanti |
| G90 «Altro» nella scheda | fatta | tappa, parti da qui, modifica, Casa, Lavoro, parcheggio, condividi come immagine, apri in un'altra app |
| G91 orizzontale a colonna | fatta | colonna da 360 dp; i pulsanti non salgono |
| G92 tablet e pieghevoli | parziale | stessa colonna da 600 dp di larghezza; non ci sono due pannelli elenco + mappa |
| G93 ordine TalkBack | parziale | barra, comandi, mappa, foglio (`traversalIndex`); descrizioni dei nuovi pulsanti; non provato con TalkBack |
| G94 dimensione pulsanti | fatta | `big_buttons` 48 / 56 dp (il 44 era sotto il minimo di G47) |
| G95 mancini | fatta | `left_hand`; il foglio laterale passa a destra |
| G96 una mano | fatta | `one_hand`: ricerca in basso (nascosta con un foglio aperto), pulsanti sopra |
| G97 schermo intero | parziale | nasconde la barra di Android; non quella di Windows Phone che il launcher disegna nelle mini app, dove è accesa |
| G98 riquadro Start con anteprima | saltata | i riquadri vivi sono solo testo (`MiniTiles`); servirebbe disegnare un'immagine nel tile e rileggere i tile dalla cache di osmdroid: fuori da `maps/` e non piccolo |
| G99 guida nelle opzioni | fatta | Opzioni › Guida: gesti e legenda in una schermata |
| G100 test dello schermo | fatta | `MapsFitTest`: 7 schermate × 4 dimensioni (1, 1,3, 1,6, 2) × 6 lingue = 168 prove, nessun testo tagliato, spezzato o fuori schermo |

Conteggio S2 (G40–G59 e G61–G100 = 60 voci): 52 fatte o già fatte, 6 parziali (G55, G73, G81, G92, G93, G97), 2 saltate (G74, G98). I tre parziali di S1 (G16, G18, G20) sono chiusi.

### Scelte
- G45: già del launcher, niente selettore doppio.
- «Lista» dei preferiti = categoria già presente (nessun nuovo campo dati).
- Il pin spostato perde indirizzo e dettagli (`Place.moved`).
- Le opzioni non-interruttore non ci sono: tutto è un interruttore in `MapsOption` (anche per l'indice delle impostazioni).

### Test
Verdi: `MapsPlacesTest` (nuovo: dettagli, indirizzi, orari, filtri, ordine e gruppi, punto e rimbalzo, lunghezza dei pulsanti), `MapsFitTest` (24 classi), `MapsDataTest`, `MapsGeoTest`, `MapsSheetTest`, `SettingsCoverageTest`, `SettingsInfoTest`, `SettingsMapTest`, `TranslationsTest`; `tools/check-translations.py` ok. Suite completa non lanciata (S5).
Emulatore (debug `.test`): provati scheda con telefono, Chiama, indirizzo, tempo a piedi, selettore a icone, Salvati con riga e inline colore/nota, ricerca (risultato con segno farmacia, indirizzo, distanza), opzioni (tutte e 7 accese: pulsanti a sinistra, grandi, contrasto, ricerca in basso), orizzontale con colonna. Non provati: dettatura, condivisione immagine, trascinamento del pin, TalkBack, orari (la farmacia provata non li aveva), pulsazione dell'anello a dito.

### Rischi aperti
- Il telefono mostra l'icona «chiamata in arrivo» (`Mark.CallIn`): è la più vicina nel set, non un telefono.
- Gli orari OSM non letti (festivi, mesi, alba) non danno «aperto/chiuso».
- Le opzioni nuove vengono lette ad ogni ridisegno del composable (come le vecchie).
- Tutto non salvato in git, come da regole.

## S3 Percorso: pianificazione, opzioni, istruzioni (T1–T45)

File in `maps/`: **nuovi** `MapsPlan.kt` (logica pura: `RouteOptions`, `RouteTuning`, `RecentRoute`, `Trip`: tempi, calorie, carburante, CO₂, pendenza, giro ad anello, svolte unite, istruzioni da una linea, nomi, testo e HTML dell'itinerario) e `MapsRoute.kt` (scheda del percorso: riga alternativa, anteprima passi, icone di manovra, profilo toccabile, maniglia, mirino «scegli sulla mappa», finestra dei numeri, `ViaDrag`, stampa). Modificati `MapsData.kt` (`Route.snaps`, `Step.ref/flags` in `MapsGeo.kt`, `MapsNet.answer`/`unreachable`, profilo nell'URL, `MapsOption.ModeTimes`, `MapsStore`: opzioni di percorso, numeri, modo per Casa/Lavoro, percorsi recenti), `MapsFiles.kt` (`routeGpx`, `linePoints` legge anche `rte`), `MapsPages.kt` (pagina Vai nuova), `MapsSheet.kt` (selettore con posto per il trasporto pubblico, scheda del percorso), `MapsScreen.kt`. Nessun campo in `LauncherSettings`. Un solo interruttore nuovo in `MapsOption`: `mode_times` ⚠ (spento; 6 lingue, «i», `MiniInfoTable`, `docs/impostazioni-mappa.md`, permessi in `DOCUMENTAZIONE.md`, README en/it, testo privacy in 6 lingue). Gli altri numeri (peso, passo, velocità in bici, tempo in più in auto, consumo, prezzo) sono in `MapsStore.tuning`, con la finestra «Tempi, calorie e carburante» (pagina Vai e Altro › Impostazioni): non sono interruttori, non vanno in Impostazioni.

### Scelte sul disegno
- Pagina Vai come Google: modo in testa, Da / A / Tappa con ⇅ (scambio), pin «scegli sulla mappa» e ✕ disegnati (non più ▲▼✕ di testo), Casa·Lavoro, opzioni, «Percorso» pieno, poi giro ad anello, percorsi recenti, ricerche recenti, percorsi salvati e tracce.
- Selettore del modo: `ModeSelector(..., transit: TransitSlot? = null)`. Con `null` il quarto posto non si vede; S5 passa `TransitSlot(selected, onClick)` e disegna il glifo `"transit"` in `MapsGlyphs.kt` (oggi non disegna nulla).
- T21: le alternative sulla mappa hanno colori distinti (blu, arancio, viola di Metro; la scelta resta accento) invece del grigio di G25: T21 è una voce esplicita.
- Tempi e opzioni persistono (`routeFlags`, `tuning`); il toast «serve un server tuo» è corto perché il toast di Metro taglia a due righe.

### Voci
| Voce | Stato | Note |
|---|---|---|
| T1 Da / A con scambio | fatta | pagina Vai; provata |
| T2 «La tua posizione» in Da | già fatta (S1) | |
| T3 scambio | fatta | `Plan.swapped`; con Da = posizione la posizione diventa l'arrivo; provato |
| T4 tappe trascinabili | fatta | maniglia a tre barre, la riga segue il dito (`dragTarget`); per TalkBack «Sposta su/giù». Trascinamento col dito non provato |
| T5 tappa dal tocco lungo | coperta da M31 | tocco lungo → scheda del pin → Altro › Aggiungi come tappa; col percorso già fatto il tocco lungo sulla linea aggiunge un punto (T20) |
| T6 scegli sulla mappa | fatta | pin in Da e A/Tappa; croce al centro, «Imposta qui» / «Annulla»; il nome è l'indirizzo se «indirizzo con il tocco lungo» è acceso, sennò le coordinate; provato |
| T7 selettore del modo | fatta | auto/bici/piedi in testa a Vai, ricorda l'ultimo; posto per i mezzi vedi scelte |
| T8 tempo per modo ⚠ | fatta, non provata | `mode_times`, spento: tre richieste (auto, bici, piedi) 0,7 s dopo l'ultima modifica del piano; non provata perché spenta |
| T9 percorsi recenti | fatta | otto, solo con la cronologia accesa, «Cancella»; provati |
| T10 Casa / Lavoro | fatta | chip in Vai, fissano l'arrivo; senza luogo aprono Salvati |
| T11 modo per Casa / Lavoro | fatta | si ricorda a ogni percorso che finisce lì; lo usano i chip e «Vai a casa» |
| T12 giro ad anello | parziale | 30/60/90 min (al tuo passo) o 3/5/10 km (a piedi), 10/20/40 km (bici): triangolo di tappe attorno alla partenza e ritorno; non è un vero giro del server (OSRM non lo calcola), la lunghezza è approssimata (strade ×1,3); ogni tocco ruota la direzione |
| T13 distanza in linea d'aria | fatta | |
| T14 punto non raggiungibile | parziale | «Questo punto non è raggiungibile in auto / bici / a piedi» quando il server risponde NoRoute/NoSegment con 200; un NoSegment con HTTP 400 non si distingue da «manca la rete» (`SafeHttp` dà null) |
| T15 punto agganciato | fatta | da `waypoints[].distance`, dice da 25 m: «La partenza è stata spostata di 55 m…»; provato |
| T16 evita traghetti e sterrate | parziale | `exclude=ferry,unpaved` solo con un server tuo; sul pubblico il chip dice che non si può. Non provata con un server vero |
| T17 più veloce / più corto | fatta | sceglie fra le alternative del server (fino a 3) |
| T18 bici: ciclabili | parziale | profilo `cycling-paths` sul server tuo (nome da avere sul server); sul pubblico non si può |
| T19 piedi senza scale | parziale | profilo `walking-stepfree`, come sopra |
| T20 trascinare la linea | fatta | tocco lungo sulla linea (entro 28 dp), anello sotto il dito, al rilascio il punto è una tappa nella tratta giusta (`legOf`) e si ricalcola; provato con `input motionevent` |
| T21 fino a 3 alternative, colori | fatta | vedi scelte; provata |
| T22 confronto alternative | parziale | righe con barra colorata: tempo grande, distanza, svolte, salita; non una griglia (non entrerebbe a 1,6 e in 6 lingue). La salita c'è solo per le alternative di cui si è caricato il profilo |
| T23 profilo toccabile | fatta, non provata col dito | il dito mostra quota e distanza e un punto sulla mappa (`Trip.pointAt`); serve l'altimetria (spenta) |
| T24 salita, discesa, pendenza massima | fatta | pendenza stimata da 60 punti: una salita breve ripida si perde |
| T25 linea per pendenza | fatta, non vista | verde/giallo/rosso (<3 %, <7 %, oltre) sulla mappa e sul profilo, a piedi e in bici, quando l'altimetria è caricata |
| T26 calorie | fatta | MET 0,7×km/h a piedi, 0,45×km/h in bici, per peso e tempo |
| T27 carburante | fatta | litri e costo dal consumo e dal prezzo inseriti (0 = spento); «I pedaggi non sono noti» |
| T28 CO₂ | fatta | auto (dal consumo o 120 g/km), mezzi 60 g/km, bici e piedi 0: valori indicativi, detto |
| T29 passo personale | fatta | 4–6 km/h a piedi, 12–25 in bici; il server pensa a 5 e 15 |
| T30 margine auto | fatta | 0/+10/+20 %; la scheda dice che il server non conosce il traffico |
| T31 anteprima con frecce | fatta | frecce ← → tra le svolte, la mappa va sul punto, segnato con un cerchio; provata |
| T32 icone di manovra | fatta | freccia ruotata, anello con il numero dell'uscita, punto, bandiera |
| T33 svolte vicine unite | fatta | sotto 60 m: «poi tra 5 m: …»; provata |
| T34 nomi e numeri di strada | fatta | nome in accento (`highlight`), numero (SS1) dopo il nome, uscita della rotatoria |
| T35 distanza progressiva | fatta | a destra di ogni istruzione |
| T36 tocco su un'istruzione | fatta | centra la mappa |
| T37 riepilogo | fatta | «via Via Nazionale · 2,1 km · Arrivi alle 14:17»; il tempo è il titolo grande |
| T38 avvisi sul tratto | fatta, non verificata sul server vero | autostrada, pedaggio, traghetto da `mode` e `classes` degli incroci; se FOSSGIS non le dà, la riga non compare |
| T39 anteprima animata | fatta, non vista in corsa | «Anteprima» fa correre la camera sulla linea (200 punti, 70 ms); si ferma da sola o con il pulsante |
| T40 salva con nome automatico | fatta | «Casa → Lavoro», «La mia posizione → …» |
| T41 condividi come immagine | fatta, non provata fino alla condivisione | la mappa come la vedi, banda con nome, tempo e distanza |
| T42 stampa / PDF | fatta | `PrintManager` con una pagina di testo (WebView senza script e senza rete); la finestra di stampa si apre (provata, l'emulatore non ha stampanti) |
| T43 copia le istruzioni | fatta, non provata a mano | testo numerato negli appunti |
| T44 GPX con `rte` | fatta | `<rte>` con le tappe nominate e `<trk>` con la linea; `linePoints` preferisce la traccia, così le tappe non contano due volte |
| T45 importa GPX e seguilo | parziale | «Importa un percorso (GPX)» in Vai; senza parole nel file le istruzioni si ricavano dalla forma (curva ≥ 30°, punti a 25 m) e «Avvia» funziona; niente nomi di strada. Durante la guida, uscendo dal percorso, S4 ricalcola col server (sostituisce quello importato). Anche le tracce registrate ora hanno tempo e istruzioni |

Conteggio: 38 fatte o già fatte o coperte, 7 parziali (T12, T14, T16, T18, T19, T22, T45), 0 saltate. T16, T18, T19 sono «solo server tuo», come chiesto.

### Test
Verdi (387 prove): `MapsTripTest` (nuovo, 33: piano, scambio, riordino, tratta del punto, giro, URL con profilo, opzioni sul server pubblico, tempi, calorie, CO₂, pendenza, `pointAt`, svolte unite, angoli, istruzioni da una linea, nomi, HTML sicuro, GPX, store: recenti, numeri, percorso vecchio a 7 numeri), `MapsFitTest` (24 classi × 12 schede, ora anche Vai, Vai vuota, finestra dei numeri e scheda del percorso completa: ha trovato «Pré-visualização» spezzata e la riga della tappa tagliata, corretti), `MapsDataTest`, `MapsGeoTest`, `MapsSheetTest`, `MapsPlacesTest`, `SettingsCoverageTest`, `SettingsInfoTest`, `SettingsMapTest`, `TranslationsTest`; `tools/check-translations.py` ok. Suite completa non lanciata (S5).
Emulatore (debug `.test`, posizione impostata con `adb emu geo fix`): provati pagina Vai, ricerca e scelta, chip «No traghetti» (toast), percorso reale con 2 alternative colori distinti, snap, scheda a tutta altezza, frecce, icone, svolte unite, CO₂, scambio, recenti, scegli sulla mappa (croce, Imposta qui), trascinare la linea (tappa «1», ricalcolo), stampa (finestra di sistema). Non provati: trascinamento delle tappe col dito, tempo per modo (spento), profilo, calorie/carburante a schermo, condivisione, copia, anteprima animata, importazione GPX, server tuo.

### Rischi aperti
- Il tocco lungo entro 28 dp dalla linea (con un piano attivo) ora aggiunge un punto di passaggio invece del pin: per un pin vicino alla linea si tocca un po' più lontano.
- `Trip.timed` con i passi dei default (5 e 15 km/h) lascia i tempi del server; cambiando il passo cambiano anche il «Arrivi alle».
- Il ricalcolo in navigazione (S4) non applica `timed` né le opzioni di percorso.
- Il quarto posto del selettore mostra un glifo vuoto finché S5 non disegna `"transit"`.
- Tutto non salvato in git, come da regole.

## S4 Navigazione e gestione (T46–T85)

File in `maps/`: **nuovi** `MapsNav.kt` (logica pura `NavMath`: zoom, tolleranza, anticipo, snap, tempo residuo con velocità vera, GPS adattivo, corsie, vibrazione, salvataggio, simulazione; classe `Nav`), `MapsNavSession.kt` (`NavSession`: la guida vive fuori dalla schermata, con GPS proprio, voce con audio focus `NavVoice`, ricalcolo, tappe, arrivo, file `maps/nav.json`), `MapsNavUi.kt` (striscia in alto, barra in basso, corsie, arrivo, finestra «Navigazione»), `MapsTracks.kt` (logica pura delle tracce: lettura con tempi e quote, statistiche, semplifica, taglia, unisci, miniatura, colori per età), `MapsTrackUi.kt` (pagina percorsi e tracce, miniature, finestre di statistiche, nome, etichetta, unisci, taglia, semplifica). Modificati `MapsScreen.kt` (la guida non ha più stato locale), `TrackService.kt` (azione `NAV`: notifica della guida con lo stesso servizio in primo piano delle tracce, già dichiarato), `MapsGeo.kt` (`Step.lanes`), `MapsData.kt` (`Route.fromFile`, corsie, 5 opzioni, `MapsStore`: voce, limite, etichette, nomi, livello tracce), `MapsFiles.kt` (`<ele>`), `MapsDialogs.kt` (livello «Le mie tracce»), `MapsSheet.kt` («Simula»), `data/BackupPrefs.kt`. Nessun campo in `LauncherSettings`. Cinque interruttori nuovi in `MapsOption` (6 lingue, «i», `MiniInfoTable`, `docs/impostazioni-mappa.md`): `nav_notification` ⚠, `nav_lock` ⚠, `backup_maps` ⚠ (tutti spenti), `nav_night` (acceso), `nav_keys` (spento). Permessi e privacy: riga in `DOCUMENTAZIONE.md`, frase in `README.md` e `README.it.md`. Nessuna rete in più.

### Rischi di S3 chiusi
- Il ricalcolo in guida ora applica le opzioni di calcolo (`RouteOptions.usable`, esclusioni, profilo), i tempi personali (`Trip.timed`) e le tappe che restano (non solo la fine); riprova 3 volte se il server non risponde.
- Una linea da GPX o da traccia (`Route.fromFile`) non viene mai sostituita da un percorso del server: se esci dice «Sei fuori dalla traccia» e «Di nuovo sulla traccia» (T45 e T81).

### Scelte
- La guida è un oggetto a parte (`NavSession`) e non dello schermo: continua con l'app in secondo piano, con l'attività ricreata, e riparte dopo la chiusura.
- Voce a 4 livelli (tutta, svolte importanti, solo vibrazione, muta) invece di 3: copre tutte le voci di T54. Il vecchio interruttore «Voce» resta e, spento, vale «solo vibrazione».
- Il limite di velocità e il livello della voce non sono interruttori: stanno in `MapsStore` e nella finestra «Navigazione» (nella barra di guida e in Altro › Impostazioni), come i numeri di S3.
- «Taglia» e «Semplifica» salvano una **copia** (la traccia originale non si tocca); «Unisci» fa una traccia nuova.
- Nome di una traccia = campo a parte in `MapsStore` (il nome del file è l'orologio e decide l'ordine).
- GPS: in guida il puntino di osmdroid si ferma e la guida chiede la posizione da sola (1 s vicino a una svolta, 2 s, 4 s sul rettilineo veloce oltre 1,5 km).
- Il puntino sta nel quinto più basso dello spazio libero fra striscia e barra (`setMapCenterOffset`).

### Voci
| Voce | Stato | Note |
|---|---|---|
| T46 schermata di guida | fatta | striscia d'accento (freccia e distanza grandi, strada), barra con arrivo, tempo, distanza e i pulsanti; provata |
| T47 svolta dopo la prossima | fatta | riga «Poi …» |
| T48 zoom automatico | fatta | `zoomFor`: 18,5–14,5; non cambia più di una volta ogni 3 s; un pizzico a mano lo lascia in pace 20 s; provato in simulazione |
| T49 mappa orientata, puntino in basso | fatta | provata |
| T50 corsie | fatta, non vista | dai `lanes` della prima intersezione di ogni passo; il server FOSSGIS può non darle; disegnate nel test di misura, non in strada |
| T51 avviso velocità | fatta | limite scelto (30–130, km/h o mph), avviso scritto, a voce una volta e vibrazione; nessun dato di limiti. Non provato con una velocità vera |
| T52 voce | fatta | chiamata lontana («tra 500 m, …») e vicina, distanze arrotondate (10/50/100 m); la voce di Android sull'emulatore non è stata ascoltata |
| T53 audio focus | fatta, non ascoltata | `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE`, focus `MAY_DUCK`, lasciato a fine frase |
| T54 livelli | fatta | 4 livelli (vedi scelte) |
| T55 vibrazione | fatta, non sentita | sinistra due brevi, destra una lunga, inversione due lunghe |
| T56 «Ricalcolo…» | fatta | una volta sola per uscita di strada; provata: posizione spostata con `adb emu geo fix`, nuovo percorso preso |
| T57 tolleranza | fatta | 30/40/60 m per modo, più larga con GPS incerto (precisione × 1,5, al massimo 150 m) |
| T58 puntino agganciato | fatta | snap alla linea e distanza residua sulla linea |
| T59 anticipo con la velocità | fatta | chiamata vicina ≈ 6 s, lontana ≈ 25 s; le svolte si passano anche per metri percorsi, così un GPS rado non le salta |
| T60 notifica ⚠ | fatta | `nav_notification` spento; stesso servizio in primo piano delle tracce; testo ogni 3 s; provata con `dumpsys notification` (la notifica c'è, canale «Navigazione», pubblica con la schermata di blocco accesa) |
| T61 schermata di blocco ⚠ | fatta, non provata a schermo bloccato | `nav_lock` spento: notifica pubblica e `setShowWhenLocked`; senza interruttore la versione pubblica è vuota |
| T62 ripresa dopo la chiusura | fatta | `maps/nav.json` ogni 15 s e a ogni tappa o ricalcolo; entro 3 ore; provata con `force-stop` |
| T63 pausa, ripresa, salta tappa | fatta | pulsanti nella barra; «Salta» rifà il percorso senza la tappa |
| T64 arrivo a una tappa | fatta | voce, vibrazione, avviso; il percorso continua |
| T65 arrivo | fatta | finestra «Sei arrivato»: «Salva parcheggio» e «Ultimo tratto a piedi» in auto (il secondo solo se mancano più di 25 m); provata |
| T66 arrivo con velocità vera | fatta | media delle ultime 5 minuti in movimento, fino al 70 % in auto, 90 % a piedi e in bici |
| T67 tempo al ritmo reale | fatta | stessa funzione (`eta`) |
| T68 GPS adattivo | fatta, non misurata | vedi scelte; consumo non misurato |
| T69 scuro di sera | fatta | 19:00–06:00 con `nav_night` (acceso); stile scuro dei tile; non visto di sera |
| T70 simulazione | fatta | «Simula» nella scheda del percorso, velocità 30/60/120/250 nella barra; provata |
| T71 registra navigando | fatta | «Registra» nella barra (stesso servizio delle tracce, ora con la quota) |
| T72 condividi l'arrivo | fatta | testo «Arrivo alle 18:40 (destinazione)» con l'app scelta |
| T73 tasti del volume | fatta, non provata | `nav_keys` spento: ripetono l'istruzione (`dispatchKeyEvent`) |
| T74 tocco sulla striscia | fatta | ripete l'istruzione |
| T75 panoramica | fatta | provata; dopo 8 s torna a seguire |
| T76 miniature | fatta | percorsi salvati e tracce con la linea, distanza, durata, data, modo |
| T77 etichette | fatta | una parola per percorso o traccia, filtro in cima. «Cartelle» = etichette |
| T78 statistiche | fatta | tempo in movimento, media e massima (su 3 letture), salita e discesa (soglia 2 m), due grafici; le tracce vecchie senza quota o senza orari lo dicono. Non vista a schermo |
| T79 rinomina, unisci, taglia | fatta, non vista | vedi scelte |
| T80 semplifica | fatta, non vista | Douglas-Peucker 2–50 m con il numero di punti prima e dopo |
| T81 segui questa traccia | fatta | «Segui» su una traccia o un percorso; avviso se esci |
| T82 backup ⚠ | parziale | `backup_maps` spento: percorsi salvati, etichette e nomi delle tracce nel backup (`BackupPrefs`; un testo troppo lungo resta fuori intero). **I file GPX delle tracce non ci sono** (pesano): si condividono dalla pagina Vai |
| T83 importa più GPX | parziale | scelta multipla di file (anche tutta una cartella nel selettore); non si legge una cartella da sola (nessun permesso di albero) |
| T84 «Le mie tracce» | fatta, non vista | livello in Livelli: le 30 più recenti, semplificate a 8 m, rosso questa settimana, arancio questo mese, blu quest'anno, grigio oltre |
| T85 annulla invece di conferma | fatta | percorsi e tracce: sparisce, «Annulla» per 7 s, poi si cancella davvero (i preferiti l'avevano già) |

Conteggio: 38 fatte, 2 parziali (T82, T83), 0 saltate. Le voci «non provata» hanno il codice e i test sulla logica, non la prova sul telefono.

### Test
Verdi: `MapsDriveTest` (nuovo, 25: zoom, tolleranza, chiamate, distanze dette, snap, passi per metri, tappe, svolte dopo la prossima, livelli e vibrazione, velocità, tempo residuo, GPS, sera, corsie lette dal JSON e nel percorso salvato, guida salvata e ripresa, simulazione, opzioni spente, etichette, GPX con tempi e quote, statistiche, semplifica, taglia, unisci, miniatura, colori, import con nome per data), `MapsFitTest` (24 classi × 17 schede: ora anche striscia, barra, finestra «Navigazione», arrivo, pagina percorsi e tracce; ha trovato la striscia con l'istruzione tagliata a 2 righe, ora 4), `MapsTripTest`, `MapsDataTest`, `MapsGeoTest`, `MapsSheetTest`, `MapsPlacesTest`, `BackupPrefsTest`, `SettingsCoverageTest`, `SettingsInfoTest`, `SettingsMapTest`, `TranslationsTest`; `tools/check-translations.py` ok. Suite completa non lanciata (S5).
Emulatore (debug `.test`, `adb emu geo fix`): percorso con Simula e con «Avvia» vero, striscia, barra, zoom, rotazione, puntino sul percorso, parte già fatta più chiara, panoramica, registrazione, notifica, ricalcolo dopo l'uscita di strada, ripresa dopo `force-stop`, arrivo con finestra, pagina Vai con le tracce.

### Rischi aperti
- La voce e la vibrazione non sono state sentite (emulatore); l'audio focus è codice, non provato.
- `NavSession.fix` fa ridisegnare tutta la schermata a ogni lettura (1 s vicino alle svolte): da guardare su un telefono vero.
- Senza permesso delle notifiche (Android 13+) la notifica non compare ma il servizio gira; il permesso si chiede alla partenza solo con l'opzione accesa.
- Se l'app viene chiusa mentre una traccia è in «Annulla», il file resta (e riappare), mai il contrario.
- Il sistema può fermare la guida in secondo piano se l'opzione notifica è spenta (nessun servizio in primo piano).
- Tutto non salvato in git, come da regole.

## S5 Trasporto pubblico con Transitous (T86–T100) e ridisegno della guida

File in `maps/`: **nuovi** `MapsTransit.kt` (logica pura `Transit`: indirizzi, lettura delle risposte MOTIS 2, polilinea a 7 cifre, colori, `TransitFilters`; costante `Transit.CONTACT` e `userAgent(...)` = `MetroWinLauncher/<versionName> (+https://github.com/developerkenshi-coder/MetroWinLauncher)`, un solo punto da cambiare), `MapsTransitUi.kt` (`TransitSession`, pagina Vai con i filtri, foglio con elenco e dettaglio, finestre partenze / fermate vicine / «accendi»), `MapsTransitAlarm.kt` (sveglie locali + ricevitore, dichiarato in `AndroidManifest.xml`). Modificati: `SafeHttp.get(..., userAgent)` (parametro nuovo, il valore di base resta quello di tutti), `MapsData.kt` (`MapsServers.transit`, `MapsOption.PublicTransit` spento, `MapsStore`: modo, filtri, server), `MapsPages.kt`, `MapsSheet.kt`, `MapsDialogs.kt` (campo «Mezzi pubblici» nei Server), `MapsGlyphs.kt` (glifo `transit`), `MapsScreen.kt`. Nessun campo in `LauncherSettings`. Interruttore `transit` ⚠ (6 lingue, «i» in `MiniInfoTable`, `docs/impostazioni-mappa.md`, permessi in `DOCUMENTAZIONE.md`, README en/it, testo privacy in 6 lingue). Rete: solo https, host `api.transitous.org` (o il server MOTIS scritto), una richiesta per ricerca, risultati 5 minuti (`AnswerCache`), nessuna richiesta in secondo piano.

Risposta verificata con curl (User-Agent «curl-check»): `GET /api/v1/plan` (fromPlace, toPlace, time, arriveBy, numItineraries, pedestrianSpeed, maxTransfers, transitModes, pre/postTransitModes, maxPre/PostTransitTime, pageCursor «LATER|…»/«EARLIER|…»); `itineraries[].legs[]` con `mode`, `routeShortName`, `routeColor`, `headsign`, `agencyName`, `startTime/endTime` (UTC, `Z`), `scheduledStartTime`, `realTime`, `intermediateStops`, `legGeometry{points,precision:7}`. Partenze: `/api/v5/stoptimes?stopId=…&n=`; fermate vicine: `/api/v5/stoptimes?center=lat,lon&radius=&n=` (le fermate si raggruppano per `stopId`). Parametri sconosciuti: ignorati (200). Zona senza dati: 200 con `itineraries` vuoto. Provati: Roma (metro A/B, bus ATAC, anche in tempo reale), Roma → Pisa con treni Trenitalia (FR, RV, REG). Milano e Pisa urbano: provati all'inizio dal brief, non rifatti da qui.

### Voci
| Voce | Stato | Note |
|---|---|---|
| T86 modo nel selettore ⚠ | fatta | quarto posto con il glifo; spento di base: se lo tocchi con l'interruttore spento si apre la finestra con il testo, il link e «Accendi»; interruttore in Opzioni / Impostazioni › Mini app, «i», privacy |
| T87 elenco itinerari | fatta | durata grande, partenza → arrivo, cambi, striscia di tratti larghi quanto il tempo con la linea nel suo colore; provata |
| T88 adesso / partenza / arrivo, più tardi / prima | fatta | chip «Adesso», «Parti alle…», «Arriva entro…» (orologio di sistema, se già passata vale domani); «Prima» e «Più tardi» usano i cursori del server (una richiesta ciascuno) |
| T89 dettaglio | fatta | tratti a piedi, linea, direzione, azienda, orari, fermate intermedie che si aprono; provata |
| T90 mappa | fatta | tratti in linea col colore della linea e bordo, a piedi tratteggiati, fumetto con la linea dove si sale, bandiera all'arrivo; provata |
| T91 filtri | fatta | cambi (qualsiasi/0/1/2), minuti a piedi (qualsiasi/5/10/15/30), treno / bus / metro / tram; velocità a piedi = passo già in «Tempi, calorie e carburante» (5 km/h di base), mandata come `pedestrianSpeed` |
| T92 ritardi | fatta | in rosso («+3») accanto all'orario dove il feed li dà (`realTime`); nelle prove di Roma c'erano dati in tempo reale |
| T93 partenze di una fermata | fatta | si tocca il nome di una fermata: prossime 12 partenze con linea, direzione, ritardo, soppressa; provata |
| T94 fermate vicine | fatta | «Fermate vicine a me»: fino a 12 fermate entro 400 m con le linee (una richiesta, nessuna lista di linee per fermata dal server: sono quelle che partono nelle prossime partenze, quindi a volte ne manca una) |
| T95 avviso alla fermata prima | parziale | sveglia del telefono con vibrazione e notifica all'ora in cui il mezzo è alla fermata prima della tua, e un'altra all'arrivo; usa gli orari del momento della ricerca (non si aggiornano con i ritardi che arrivano dopo); non è un avviso a posizione GPS. Non provata fino allo scatto |
| T96 promemoria «parti tra 5 minuti» | fatta, non provata fino allo scatto | sveglia locale 5 minuti prima dell'inizio del viaggio |
| T97 da stile «Trasporti» | parziale | con lo stile Trasporti e l'interruttore acceso, un tocco sulla mappa chiede le fermate entro 150 m e apre la scheda con le partenze; le tessere sono immagini, la linea sotto il dito non si riconosce |
| T98 combinazioni | fatta | «Primo tratto» a piedi / bici / auto e «Ultimo tratto» a piedi / bici (`preTransitModes`, `postTransitModes`) |
| T99 zona senza dati, attribuzione | fatta | «Dati non disponibili in questa zona. Vedi transitous.org/sources» e riga di attribuzione con link in Vai, elenco, dettaglio e finestre |
| T100 server tuo, cache, una richiesta | fatta | campo nei Server (https, stessa regola degli altri), cache 5 minuti, nessun polling |

Conteggio: 13 fatte, 2 parziali (T95, T97), 0 saltate. Le tappe intermedie del piano non contano per il trasporto pubblico (si usano partenza e arrivo).

### Scelte
- Il tocco sullo spazio del selettore con l'interruttore spento spiega e offre «Accendi» invece di sparire: il modo resta trovabile.
- Fermate vicine e partenze via `/api/v5/stoptimes` (un solo endpoint): non c'è un elenco di fermate con le linee.
- Le sveglie usano `SCHEDULE_EXACT_ALARM` già dichiarato se Android lo concede, sennò un allarme approssimato; la notifica chiede il permesso (Android 13+) alla prima sveglia.

### Guida: ridisegno (rischio di S4)
`NavSession.fix` veniva letto nel corpo della schermata: ogni lettura GPS la ridisegnava. Ora: la lettura passa per `snapshotFlow` in un effetto; la posizione che usano elenchi e fogli è arrotondata (~55 m, `derivedStateOf`); barra dati, arrivo / tempo / distanza residui sono testo derivato (ridisegno solo se il testo cambia); la distanza alla svolta sulla striscia cambia a passi di 10 m (50 m oltre 200 m). Non misurato su un telefono vero.

### Test
Suite completa `:app:testDebugUnitTest --offline`: **4801 prove, 0 fallite, 2 saltate** (388 classi). Nuove: `MapsTransitTest` (8: polilinea a 7 cifre, nomi dei campi letti da una risposta vera, ritardi, nessun dato, indirizzo e filtri, filtri nel negozio, User-Agent, partenze e fermate vicine, interruttore spento e server proprio), `MapsFitTest` (6 schede nuove: Vai con trasporto, elenco, dettaglio, partenze, fermate vicine, finestra «accendi»; hanno trovato «+2» e «Cambi: 1» tagliati a 1,6, corretti). `tools/check-translations.py` ok. Emulatore (debug `.test`): selettore con glifo, finestra «Accendi», Vai con filtri e attribuzione, Roma da «la mia posizione» al Colosseo (5 itinerari, striscia, linea blu MEB sulla mappa, dettaglio con fermate, partenze di Termini). Non provati: sveglie e avvisi, «Prima / Più tardi», filtri a schermo, tocco sullo stile Trasporti, server proprio, zona senza dati.

### Rischi aperti
- Oltre 720 richieste `/plan` al giorno, o molti utenti: vanno concordate con Transitous prima di pubblicare (vedi la sezione «Mezzi di trasporto pubblici»).
- Servizio «best effort»: può fermarsi; l'errore è chiaro («Impossibile raggiungere i mezzi pubblici»).
- Le sveglie non seguono i ritardi sopraggiunti dopo la ricerca.
- Tutto non salvato in git, come da regole.
