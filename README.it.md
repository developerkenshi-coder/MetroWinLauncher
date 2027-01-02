<p align="center">
  <img src="docs/readme/it/hero.svg" width="900" alt="MetroWin Launcher: la schermata Start di Windows Phone, su Android">
</p>

<p align="center">
  <b>La schermata Start di Windows Phone, su Android.</b><br>
  Riquadri piatti che girano mostrando contenuti dal vivo, lista app alfabetica, Action Center e blocco schermo Metro.<br>
  Software libero. Niente pubblicità, niente statistiche, nessun servizio di Google obbligatorio.
</p>

<p align="center">
  <a href="https://github.com/developerkenshi-coder/MetroWinLauncher/releases/latest"><img alt="Ultima versione" src="https://img.shields.io/github/v/release/developerkenshi-coder/MetroWinLauncher?label=versione&style=flat-square&labelColor=1f1f1f&color=1ba1e2"></a>
  <a href="LICENSE"><img alt="Licenza: GPL-3.0-or-later" src="https://img.shields.io/badge/licenza-GPL--3.0--or--later-d80073?style=flat-square&labelColor=1f1f1f"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-a4c400?style=flat-square&labelColor=1f1f1f">
  <a href="https://github.com/developerkenshi-coder/MetroWinLauncher/releases"><img alt="Download" src="https://img.shields.io/github/downloads/developerkenshi-coder/MetroWinLauncher/total?label=download&style=flat-square&labelColor=1f1f1f&color=fa6800"></a>
</p>

<p align="center"><a href="README.md">English</a> · <b>Italiano</b></p>

<p align="center">
<a href="#schermata-start"><img src="docs/readme/it/tile-start.svg" width="312" height="156" alt="schermata start"></a><a href="#live-tile"><img src="docs/readme/it/tile-live.svg" width="156" height="156" alt="live tile"></a><a href="#lista-app-e-ricerca"><img src="docs/readme/it/tile-apps.svg" width="156" height="156" alt="app e ricerca"></a><br>
<a href="#action-center-e-notifiche"><img src="docs/readme/it/tile-action.svg" width="156" height="156" alt="action center"></a><a href="#blocco-schermo-voce-e-gesti"><img src="docs/readme/it/tile-lock.svg" width="156" height="156" alt="blocco schermo"></a><a href="#aspetto-e-colori"><img src="docs/readme/it/tile-looks.svg" width="312" height="156" alt="aspetto e colori"></a><br>
<a href="#app-integrate"><img src="docs/readme/it/tile-builtin.svg" width="312" height="156" alt="app integrate"></a><a href="#blocco-schermo-voce-e-gesti"><img src="docs/readme/it/tile-gestures.svg" width="156" height="156" alt="voce e gesti"></a><a href="#backup-profili-e-accessibilità"><img src="docs/readme/it/tile-backup.svg" width="156" height="156" alt="backup"></a><br>
<a href="docs/DOCUMENTAZIONE.md#le-impostazioni-categoria-per-categoria"><img src="docs/readme/it/tile-settings.svg" width="156" height="156" alt="impostazioni"></a><a href="#per-chi-sviluppa-unapp-un-riquadro-tuo-su-start"><img src="docs/readme/it/tile-developers.svg" width="156" height="156" alt="per sviluppatori"></a><a href="#compilare-dal-sorgente"><img src="docs/readme/it/tile-build.svg" width="312" height="156" alt="compila dal sorgente"></a><br>
<a href="#privacy-e-permessi"><img src="docs/readme/it/tile-privacy.svg" width="312" height="156" alt="privacy"></a><a href="CHANGELOG.md"><img src="docs/readme/it/tile-changelog.svg" width="156" height="156" alt="novità"></a><a href="#documentazione"><img src="docs/readme/it/tile-docs.svg" width="156" height="156" alt="documentazione"></a>
</p>

<p align="center"><a href="https://ko-fi.com/kenshi1299"><img src="docs/readme/it/kofi.svg" width="480" alt="un croccantino per Maty su ko-fi"></a></p>

<p align="center">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/1.png" width="24%" alt="Schermata Start con riquadri animati">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/2.png" width="24%" alt="Schermata Start, tema Modern Glass">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/4.png" width="24%" alt="Action Center con notifiche">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/7.png" width="24%" alt="Blocco schermo Metro">
</p>

<img src="docs/readme/it/h-important.svg" alt="importante">

> [!CAUTION]
> **Avviso importante sull'installazione:**
> 
> Nelle ultime versioni di Google Play Services/Google Play Store, Google sta limitando l'installazione in sideload delle applicazioni che non provengono dallo store proprietario, segnalando l'app come potenzialmente pericolosa. Sono già al lavoro per risolvere questo problema, seguiranno aggiornamenti. Se volete installare l'app ma non vi viene permesso, disattivate momentaneamente il Google Play Protect dalle impostazioni del Google Play Store.

<h2 id="download"><img src="docs/readme/it/h-download.svg" alt="download"></h2>

<p align="center"><a href="https://github.com/developerkenshi-coder/MetroWinLauncher/releases/latest"><img src="docs/readme/it/download.svg" width="480" alt="scarica l’ultima versione"></a></p>

`MetroWinLauncher-27.1S.apk`, per Android 8.0 (API 26) o successivo.

1. Scarica l'APK sul telefono.
2. Aprilo. Quando Android lo chiede, consenti al browser o al gestore di file di installare app sconosciute.
3. Premi Home e scegli **MetroWin Launcher** come app Home. Alla prima apertura parte un breve giro, e ogni permesso è facoltativo.

<details>
<summary>Controlla il download</summary>

L'APK è firmato con questo certificato (SHA-256):

```
B5:E0:52:EB:C5:48:EF:A1:C5:71:6B:85:E0:D2:0F:FC:BC:D3:0E:31:C6:76:1E:BC:C2:34:A9:DD:E7:DF:0C:61
```

Ogni versione ha anche un file `SHA256SUMS`. Per controllare tutti e due:

```sh
shasum -a 256 -c SHA256SUMS
apksigner verify --print-certs MetroWinLauncher-27.1S.apk
```

Android permette di aggiornare l'app solo con la stessa chiave di firma, quindi installa gli aggiornamenti da questa pagina. Una versione
su F-Droid è prevista più avanti; i suoi APK saranno firmati da F-Droid, quindi per passare dall'una all'altra servirà disinstallare
(prima fai un backup dalle impostazioni del launcher).
</details>

<h2 id="che-cosè"><img src="docs/readme/it/h-che-cos-e.svg" alt="che cos'è"></h2>

MetroWin Launcher porta su Android la schermata Start di Windows Phone (Metro, 8 e 8.1): riquadri piatti che girano mostrando contenuti dal vivo,
lista app alfabetica, animazioni a tornello e inclinazione, e le funzioni di sistema che un launcher può davvero offrire. Ha tre aspetti
(*Classic*, *Modern Glass*, *Modern Droid*) con colori personalizzabili, e quando non è sullo schermo fa solo ciò che hai avviato o acceso tu (musica, sveglie, download). Porta con sé anche le sue app (telefono, persone, messaggi, posta, calendario, foto, musica, sveglie, note e altre) con lo stesso aspetto, e un'interfaccia apposta per i tablet.

<details>
<summary>Altri screenshot</summary>
<br>
<p align="center">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/3.png" width="24%" alt="Hub foto, un album">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/5.png" width="24%" alt="Lista app alfabetica con la scheda Oggi e la ricerca">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/6.png" width="24%" alt="Pagina delle previsioni">
  <img src="fastlane/metadata/android/it-IT/images/phoneScreenshots/8.png" width="24%" alt="In riproduzione">
</p>
</details>

<h2 id="funzionalità"><img src="docs/readme/it/h-funzionalita.svg" alt="funzionalità"></h2>

<h3 id="schermata-start"><img src="docs/readme/it/h-schermata-start.svg" alt="schermata start"></h3>

- **Riquadri** piccoli, medi, larghi e grandi su una griglia a blocchi, o della misura che vuoi trascinando la freccia; il numero di colonne segue la larghezza dello schermo, così i riquadri restano della stessa dimensione in orizzontale e su tablet.
- **Fino a tre schermate Start**, **cartelle** (un riquadro sull'altro, selezione multipla, o «aggiungi a cartella» dalla lista app), trascinamento per riordinare, **annulla**, e **layout con nome** (Casa, Lavoro, Viaggio) da rimettere con un tocco.
- **Stili dei riquadri**: standard con giro, *Iconic* (grande numero e icona), *Cycle* e *collage* per le foto; transizioni a giro o a scorrimento.
- **Aggiungi a Start**: contatti (con la foto), siti web, widget di Android, impostazioni di Android, scorciatoie delle app, numeri di chiamata rapida, note, liste, contatori, conti alla rovescia, timer, un cronometro, un portafoglio per le carte fedeltà, una lista di cose da fare, un account di posta.
- **La tua foto dietro Start** con parallasse, zoom e inquadratura, e **colore d'accento preso dalla foto**; orologio e data, un secondo fuso orario, titoli per i gruppi di riquadri.
- **Dopo l'ultimo riquadro** scegli la freccia tonda, tre puntini o niente; la **modalità libera** aggancia i riquadri grandi ai blocchi e fa scorrere gli altri attorno a quello che lasci; la foto di Start resta ferma tra due Start; in **orizzontale** ci sono sei colonne su un telefono di lato. In modalità libera un pulsante chiude i buchi.
- **Start precedenti**: le ultime cinque copie di Start si tengono da sole (al massimo una ogni mezz'ora), e un gesto può scorrere uno a uno i layout salvati.

<h3 id="live-tile"><img src="docs/readme/it/h-live-tile.svg" alt="live tile"></h3>

Ognuno è facoltativo e legge i dati solo finché è fissato su Start.
- **Calendario**, **Foto** (e singoli album), **Persone** (visi, compleanni, gruppi), **Telefono** (chiamate perse).
- **Meteo** con pioggia in arrivo, ora per ora, grafico della temperatura, qualità dell'aria e pollini (Open-Meteo), più **Batteria**, **Torcia**, **Passi**, **Fase della luna**, **Ora nel mondo**, **Spazio** e **Sveglie**.
- **Notizie e Finanza** (spenti finché non li aggiungi): notizie da Google News o da un feed RSS a scelta, cambi e alcune criptovalute.
- **Cronologia chiamate**: chiamate perse, le ultime chiamate con la foto del contatto, i minuti di oggi e chi chiami di più.
- **Musica** con copertina e tasti, e i **live tile delle altre app** (WhatsApp, Telegram, Instagram, Reddit, qualsiasi app): il riquadro gira per mostrare la conversazione, l'immagine, l'avanzamento di un download o il brano, leggendo le notifiche di quell'app. Spento finché non lo accendi, con un interruttore per ogni app.

<h3 id="lista-app-e-ricerca"><img src="docs/readme/it/h-lista-app-e-ricerca.svg" alt="lista app e ricerca"></h3>

- Tutte le app di tutti i profili in ordine alfabetico, con jump list, app recenti (★), più usate, app nuove, **categorie**, scorciatoie delle app, rinomina, nascondi e **blocco di un'app** dietro il blocco schermo.
- **Ricerca indicizzata** che trova le app per nome, iniziali (`gm` per Google Maps), più parole in qualunque ordine, a cosa servono, e perdona gli errori di battitura; cerca anche nelle impostazioni del launcher, in ciò che c'è su Start, nei contatti, nelle impostazioni di Android, negli eventi del calendario e sul web (DuckDuckGo, Google, Bing, Brave, Startpage, Ecosia o Qwant).
- **Risposte rapide** mentre scrivi: calcolatrice, conversioni, valute, date, ora in altre città, timer e sveglie, promemoria, dadi. La chiamata T9 trova i contatti dalle cifre.
- Una scheda **Oggi** con la data, il meteo, il prossimo evento e i promemoria.

<h3 id="action-center-e-notifiche"><img src="docs/readme/it/h-action-center-e-notifiche.svg" alt="action center e notifiche"></h3>

- Quattro pulsanti rapidi a scelta (altri otto dietro): **Wi-Fi** e **Bluetooth** scrivono la rete e il dispositivo a cui sei collegato, e con un tocco lungo si apre la lista delle reti intorno a te o dei dispositivi abbinati. Con Shizuku l'hotspot si accende sul posto.
- **Volume, suoneria, luminosità**, intensità della torcia, silenzioso a tempo e ore silenziose.
- **Notifiche** che si scartano, a cui **si risponde** dal pannello, **raggruppate per app**, da posticipare, da silenziare per app o per parola chiave, con una breve cronologia. Aprendo un'app le sue notifiche e il numero sul riquadro spariscono. Dei pulsanti copiano un codice, aprono un link o chiamano un numero trovato nel testo, e scegli tu se le notifiche arrivano a uno **smartwatch**.
- Un **banner Metro** e un **Action Center sopra le altre app**, facoltativi (usano un servizio di accessibilità che non legge nulla dallo schermo). La barra di navigazione può avere un pulsante **Action Center** (o il triplo tocco sul suo logo) e, sui telefoni il cui sensore d'impronta legge gli scorrimenti, uno scorrimento in giù sul sensore lo apre (il servizio chiede ad Android gli scorrimenti del sensore, mai un'impronta). Con Shizuku, uno scorrimento in giù sulla barra può nasconderla insieme a quella di Android (il telefono passa ai gesti finché non la riporti; un'app non può farlo da sola, è un'impostazione di sistema). La barra può anche essere scura dal tramonto all'alba: chiede una volta la posizione approssimata (spenta di base); il luogo, arrotondato a una decina di chilometri, resta nell'app sul telefono, non viene inviato da nessuna parte e non entra nel backup.
- **App recenti** come carte del launcher: le mini app aperte (Note, Mappe, File e le altre) sono carte come le altre app, da riaprire o da chiudere con la croce; le altre app vengono dall'accesso all'uso, e Shizuku (facoltativo) aggiunge anteprime vere e un arresto vero. Un interruttore facoltativo le apre al posto di quelle di Android (servizio di accessibilità, spento di default).

<h3 id="blocco-schermo-voce-e-gesti"><img src="docs/readme/it/h-blocco-schermo-voce-e-gesti.svg" alt="blocco schermo, voce e gesti"></h3>

- Un **blocco schermo Metro** con foto, ora grande, prossima sveglia, notifiche per app, meteo e musica. Android non lascia a un launcher sostituire la sua schermata di blocco: funziona come salvaschermo e ha un'anteprima nel launcher.
- **Comandi vocali** in italiano e inglese, riconosciuti sul telefono se la lingua c'è: apri un'app, chiama qualcuno, imposta un timer o una sveglia, torcia, cerca, meteo e altro.
- **Gesti** a scelta: doppio tocco, swipe a due dita, Home premuto due volte; Indietro predittivo; animazioni di apertura (tornello o espansione).
- Una schermata **Glance** come salvaschermo (l'ora e le icone su nero, che si spostano ogni minuto) e le **animazioni di ricarica**: un banner quando colleghi il cavo, nel launcher e sopra le altre app, e una batteria che si riempie nella barra di stato e nel blocco schermo (un interruttore le spegne).

<h3 id="aspetto-e-colori"><img src="docs/readme/it/h-aspetto-e-colori.svg" alt="aspetto e colori"></h3>

- **Classic** (Windows Phone piatto), **Modern Glass** (vetro smerigliato e arrotondato su uno sfondo che brilla) e **Modern Droid** (Material You), ognuno scuro, chiaro, a orario o dal tramonto all'alba.
- I **20 colori di Windows Phone** o un colore tuo, un altro accento di notte, **nero OLED**, dimensione e peso del testo, forma delle icone, **icon pack** del Play Store (ADW, Nova, Apex, Smart, Go) e **file tema** da condividere.

<h3 id="backup-profili-e-accessibilità"><img src="docs/readme/it/h-backup-profili-e-accessibilita.svg" alt="backup, profili e accessibilità"></h3>

- **Backup** del layout in un file o in una cartella (qualsiasi cartella che Android sa aprire), a mano o ogni 1, 7 o 30 giorni, e **sincronizzazione cifrata tra telefoni** attraverso quella cartella (AES-256-GCM, chiave dalla tua passphrase con PBKDF2-SHA256).
- **Profilo di lavoro** e **spazio privato** (Android 15), **Angolo bambini**, e accessibilità: TalkBack su ogni riquadro e riga, dimensione del testo, meno movimento, contrasto più forte.

<h3 id="app-integrate"><img src="docs/readme/it/h-app-integrate.svg" alt="app integrate"></h3>

Il launcher porta con sé le sue app, con lo stesso aspetto e lo stesso tema, che si aprono con il turnstile. Non servono account propri.
- **Telefono** (tastierino, chiamate recenti, preferiti, filtri, la foto del contatto a tutto schermo durante una chiamata), un **hub Persone** (recenti, tutti, novità, preferiti, una lista a lettere e una scheda con la cronologia di chiamate e messaggi), **Messaggi** (ricerca, in evidenza, archivio, messaggi programmati, una pagina per i codici, copia su file) e **Posta** (regole, invio più tardi, annulla invio, annulla iscrizione, lettura offline, più messaggi alla volta).
- **Hub foto**: album tuoi e album intelligenti, una cassaforte privata, un cestino che tiene tutto 30 giorni, scansione in PDF, collage, GIF, pulizia e foto simili. Lo **studio foto** modifica a passi che puoi cambiare dopo e non tocca mai l'originale, e l'**editor video** taglia, aggiunge testi e suoni e separa la voce dal rumore di fondo. Tutto è calcolato sul telefono.
- **Player** per video e musica (sottotitoli, capitoli, segnalibri, velocità, finestra piccola), un **hub Musica** (cronologia, raccolta, playlist, audiolibri) e **In riproduzione** (coda, testo, cronologia, modalità auto). Se preferisci resta la tua app musicale.
- **Sveglie** (sveglie, più timer, cronometro, orologio mondiale) e **Cronologia chiamate** (recenti e perse come riquadri raggruppati per giorno, con ricerca e statistiche).
- **Mappe** (OpenStreetMap: ricerca, percorsi con guida passo passo, luoghi salvati, mezzi pubblici) e **F-Droid** (cerca, installa e aggiorna app). Cosa invia ciascuna è in [privacy e permessi](#privacy-e-permessi).
- **File** (due pannelli, archivi, ricerche da salvare, editor di testo, una cartella protetta, unità e schede) e **Storage Sense** (cosa riempie la memoria, e una pulizia passo per passo che usa il cestino), **Data Sense** (dati per giorno, ora e app con un limite mensile), **Batteria** e, con Shizuku, una pagina di **spegnimento** che spegne il telefono con uno scorrimento.
- **Calendario** (mesi come pagine da scorrere, una vista del giorno con le ore e la linea di "adesso", festività, calendari da un indirizzo web) e **Meteo** con allerte locali e radar della pioggia.
- **Note** (come riquadri con colore e data, promemoria, dettatura, e schizzi con penna, evidenziatore e gomma), **Da fare** (trascina per riordinare, file e foto su un'attività), il **Registratore** (l'onda dal vivo mentre registra), la **Calcolatrice**, il **Wallet** (carte impilate e scansione di un codice con la fotocamera: un permesso della fotocamera, usato solo lì) e **Notizie** (lettura offline, parole nascoste, lettura ad alta voce).
- **Shizuku Terminal**, per chi usa Shizuku: pulsanti diretti scelti uno per uno, un medico della batteria, sensori e monitor, maggiori informazioni sul telefono, un terminale, pagine delle app e del sistema, e **impostazioni Metro** per Wi-Fi, rete cellulare, Bluetooth, data e ora e suoni.
- **[MetroGram](https://github.com/developerkenshi-coder/MetroGram-Project/releases/latest)** è un client Telegram nello stesso stile ed è un'app a sé: il suo riquadro lo scarica da GitHub quando lo chiedi, poi mostra le chat non lette.

<h3 id="tablet"><img src="docs/readme/it/h-tablet.svg" alt="tablet"></h3>

<p align="center"><img src="fastlane/metadata/android/it-IT/images/tenInchScreenshots/1.png" width="80%" alt="Start su un tablet, con il pannello laterale"></p>

Su uno schermo largo il launcher cambia da solo (Impostazioni, schermo, modalità tablet); i telefoni tengono il loro layout.
- **Start** con gruppi di riquadri affiancati, riquadri molto grandi, cartelle che si aprono in un pannello e un layout proprio in orizzontale; app, oggi o notifiche in un **pannello laterale**, e un **dock** con app, coppie e cartelle.
- **Finestre**: due app affiancate, finestre libere (Shizuku o modalità desktop), una piccola calcolatrice e una nota rapida sopra le altre app.
- **Tastiera, mouse e penna**: scorciatoie, scrivi per cercare, clic destro, selezione con Ctrl e Maiusc, pressione, lazo, rifiuto del palmo, trascinamento tra app.
- **Standby**: pannello a muro, orologio notturno e cornice foto.

<h3 id="per-chi-sviluppa-unapp-un-riquadro-tuo-su-start"><img src="docs/readme/it/h-per-chi-sviluppa-un-app-un-riquadro-tuo-su-start.svg" alt="per chi sviluppa un'app: un riquadro tuo su start"></h3>

Se sviluppi un'app, puoi mostrare sul suo riquadro di Start un titolo, un breve testo e un contatore, come i live tile di
Windows Phone. Il riquadro gira per mostrare il testo, e il contatore compare come numero. Un'app può scrivere solo sul
**proprio** riquadro, mai su quello di un'altra: il launcher controlla quale app sta chiamando, qualunque cosa la chiamata
dichiari.

<h2 id="privacy-e-permessi"><img src="docs/readme/it/h-privacy-e-permessi.svg" alt="privacy e permessi"></h2>

- **Ogni permesso è facoltativo** e serve a un solo riquadro o a una sola funzione; il giro iniziale chiede ciascuno solo quando arrivi a quella funzione.
- La **rete** serve per il meteo (Open-Meteo; si invia solo la città, in https) e, per il resto, solo alle funzioni che usi: notizie e finanza, posta, mappe, F-Droid, calendari sottoscritti e quelle qui sotto. Nessuna statistica, nessuna pubblicità, nessun tracciamento.
- **Radar della pioggia** (pagina del meteo): non si carica nulla finché non tocchi «mostra il radar». Allora la mappa intorno alla tua città arriva da OpenStreetMap e la pioggia da RainViewer, che vedono solo la zona larga (un quadrato di centinaia di chilometri) e il tuo indirizzo di rete.
- **Testi dei brani**: vengono dal file del brano o da un file `.lrc` sul telefono. La ricerca su LRCLIB è spenta di base; se l'accendi, invia titolo e artista del brano.
- **ListenBrainz** (i brani che ascolti, sul tuo account) è spento di base e vuole il tuo token, tenuto cifrato sul telefono; se l'accendi, invia artista, titolo, album e ora.
- **MetroGram**: la sua pagina chiede a GitHub l'ultima versione quando la apri, e scarica il file solo quando premi Scarica. Si controllano checksum, pacchetto, chiave di firma e versione, poi Android chiede conferma. Nomi e anteprime delle chat sul riquadro si accettano solo dal vero MetroGram, e restano in memoria.
- **Foto, video e voce** li lavora il telefono: studio foto, editor video, ricerca per colore e foto simili non inviano nulla.
- **Mappe** (la mini app) parla con i server di OpenStreetMap solo mentre la usi: tessere, ricerca (al massimo una al secondo), percorsi (una richiesta per percorso; il tempo accanto a ogni modo di viaggio, spento di base, ne chiede tre) e, solo quando li tocchi, nome e orari di un luogo toccato (con lo zoom avanti), i luoghi vicini o intorno a un luogo e «Cerca in quest'area» (la parte di mappa in vista); parcheggi, stazioni e soste vicino al percorso sono spenti di base (l'arrivo o fino a cinque punti del percorso vanno a Nominatim solo quando tocchi il pulsante); il profilo altimetrico (Open-Meteo) è spento di base. I mezzi pubblici (bus, treni, metro, tram) sono spenti di base: quando li accendi e cerchi, partenza e arrivo del viaggio, l'ora e i filtri vanno a api.transitous.org (un servizio pubblico della comunità, con nome e versione del launcher; i risultati restano cinque minuti, in secondo piano non si chiede nulla, tranne la pagina seguente dei viaggi, chiesta una volta in anticipo quando guardi l'ultimo viaggio dell'elenco; si può scrivere un server tuo) e i dati vengono dalle aziende elencate su transitous.org/sources. Dietro lo stesso interruttore, la fermata vicina, le fermate preferite, le corse passate e l'ultimo mezzo chiedono allo stesso servizio solo quando tocchi il loro pulsante, e lo strato dei mezzi in movimento (interruttore suo, spento di base) manda la zona in vista una volta al minuto da zoom 14, con lo strato acceso e la mappa in primo piano, al massimo 240 volte al giorno. Le notizie della tua città (pagina Notizie, nel menu Altro; la città si cerca su Nominatim quando tocchi Cerca e resta sul telefono) mandano il centro della città allo stesso servizio quando apri la pagina o la tiri giù, da una a tre richieste, al massimo 60 al giorno; il loro interruttore, Avvisi della mia città (spento di base), chiede anche una volta all'apertura della mappa, al massimo ogni sei ore, con una notifica al giorno e solo se le notifiche sono già permesse. La ricerca di Start può offrire una riga che apre Mappe per un indirizzo, coordinate o un link di una mappa (un interruttore nelle opzioni di Mappe, acceso): da Start non parte nulla. La dettatura nella ricerca è spenta di base e usa il servizio vocale del telefono, che può inviare l'audio al suo produttore; la nota vocale su un luogo salvato (spenta di base) registra con il microfono del telefono solo mentre registri e resta sul telefono, come la foto che puoi aggiungere. Tutta la rete di Mappe passa da un punto solo: una richiesta fallita si ritenta al massimo tre volte con un'attesa crescente che rispetta Retry-After, richieste identiche sono una sola, una ricerca nuova annulla quella in corso, un contatore sul telefono conta le richieste per servizio (solo numeri, nessuna coordinata) e un interruttore (spento di base) ferma ogni richiesta su una rete a consumo. Le risposte di ricerca, percorsi e luoghi vicini si tengono su disco nella cartella cache (al massimo 6 MB, solo con la cronologia accesa) e i luoghi salvati, gli elenchi e le ricerche stanno in un file SQLite dell'app, escluso da ogni backup di sistema; Casa e Lavoro si possono cifrare con una chiave del Keystore (spento di base). Un server tuo è https, o http semplice solo su localhost (un server sul telefono stesso). La tua posizione non viene mai inviata da sola e una traccia si registra solo quando la avvii. Una navigazione vera tiene un servizio in primo piano con una notifica di una riga («Guida attiva») e un pulsante per finire, così posizione e voce continuano con lo schermo spento; la posizione si chiede solo mentre usi l'app (nessun permesso per lo sfondo) e lo stato dei satelliti si legge solo per dire «segnale GPS debole». Un nuovo percorso dopo aver lasciato la strada manda al server anche la direzione in cui vai; una strada segnata chiusa resta sul telefono per 12 ore. Prossima svolta in una notifica, navigazione sulla schermata di blocco e percorsi salvati nel backup sono spenti di base: mostrano o salvano dove vai e non inviano nulla in rete. Altri tre interruttori nelle opzioni di Mappe, tutti spenti di base: il registro delle richieste sul telefono (servizio, pagina senza il suo indirizzo, codice e tempo, mai un luogo; senza, il registro dura fino alla chiusura della mappa; lo vedi e lo svuoti in Salute di Mappe, e il rapporto che puoi condividere da lì non ha nessun luogo), la posizione arrotondata a 3 decimali (circa 100 m) nei link condivisi e nella ricerca dei luoghi vicini, e la finestra nascosta da schermate e panoramica app in guida e su Salvati, Casa e Lavoro. I promemoria di un viaggio sono scritti in un file dell'app e rimessi dopo un riavvio; i link in ingresso si leggono solo se sono geo: o di un sito di mappe, e i nomi che arrivano da un file sono ripuliti. L'elenco di che cosa si invia e a chi è dentro l'app.
- **F-Droid** (la mini app) parla con `f-droid.org` solo mentre la usi (o una volta al giorno in Wi-Fi e in ricarica, se lo accendi): prima un piccolo file firmato, il catalogo (circa 74 MB) solo se è cambiato, le icone e le app che installi, di cui si controllano hash, nome del pacchetto, versione e firma prima di installare. Screenshot e copertina si scaricano solo se lo accendi e tocchi «Mostra screenshot»; un pulsante che passa la descrizione a un'app di traduzione (spento di base) invia il testo solo quando lo tocchi. Si controllano la firma e la chiave di ogni catalogo. Altri repository (IzzyOnDroid, F-Droid Archive, i tuoi) e un proxy sono spenti finché non li accendi; il catalogo resta sul telefono, fuori da ogni backup, e ciò che cerchi non ne esce. Il controllo degli aggiornamenti in background (spento di base, una notifica al giorno, niente installato da solo salvo che accenda anche Shizuku e la fascia notturna) usa lo stesso piccolo file firmato; installare senza la domanda di Android richiede Shizuku, che avvii tu, e funziona solo se lo accendi. La pagina «Cosa invia questa app» elenca ogni indirizzo contattato e quando; «Informazioni e diagnostica» tiene, solo sul telefono, l'ultima richiesta (host, codice HTTP, tempo, dimensione) e un pulsante che copia un rapporto senza nomi di app né ricerche; l'indice arriva compresso con gzip (circa un terzo dei byte); il blog di F-Droid si aggiunge a Notizie solo se lo chiedi; non c'è nessun identificativo, nessuna analisi, nessun cookie, e ogni richiesta porta lo stesso nome semplice. Non si scarica nulla finché non chiedi il primo catalogo; la modalità riservata tiene ricerche, preferite e liste solo in memoria, e un pulsante cancella tutto ciò che l'app tiene. Le liste che fai (e le tue note) non lasciano mai il telefono se non in un file che salvi tu; la ricerca del launcher guarda nel catalogo sul telefono solo se lo accendi, e non chiede nulla alla rete. L'app usa `REQUEST_INSTALL_PACKAGES` (per consegnare un file controllato ad Android) e `QUERY_ALL_PACKAGES` (per sapere quali app sono installate e quali hanno un aggiornamento); nessuno dei due viene inviato altrove.
- Le **app delle banche** sono protette di base: con una in primo piano il launcher non ci disegna sopra nulla (né banner né barre). L'interruttore è in *Privacy e sicurezza*.
- **Nessun servizio di Google è obbligatorio**: il riquadro Notizie legge Google News di base o un feed RSS a tua scelta, la ricerca web usa il motore che scegli, e i collegamenti a mappe, note o calendario aprono l'app che hai per quello.
- Calendario, contatti, foto e registro chiamate si leggono **solo per i riquadri che fissi**; contatori, ricerche e cronologia restano sul telefono e non entrano nei backup.

La tabella completa dei permessi, con a cosa serve ciascuno, è nella [documentazione](docs/DOCUMENTAZIONE.md#permessi).

<h2 id="compilare-dal-sorgente"><img src="docs/readme/it/h-compilare-dal-sorgente.svg" alt="compilare dal sorgente"></h2>

Servono JDK 17 o successivo e l'Android SDK (piattaforma 36).

```sh
git clone https://github.com/developerkenshi-coder/MetroWinLauncher.git
cd MetroWinLauncher
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleOptimized      # la release firmata con la chiave di debug: più leggera per la batteria, si installa sopra la debug
./gradlew testDebugUnitTest      # test di logica e di interfaccia su JVM
```

`assembleRelease` firma con la chiave descritta in `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), che non si
mette mai nel repository; senza quel file l'APK release resta non firmato, come serve a F-Droid.

<h2 id="documentazione"><img src="docs/readme/it/h-documentazione.svg" alt="documentazione"></h2>

La documentazione completa, in italiano, descrive ogni funzione, ogni impostazione, i permessi, la struttura del codice e i limiti di ciò che un launcher può fare su Android:
**[docs/DOCUMENTAZIONE.md](docs/DOCUMENTAZIONE.md)**. La storia delle versioni è in [CHANGELOG.md](CHANGELOG.md).

<h2 id="contribuire"><img src="docs/readme/it/h-contribuire.svg" alt="contribuire"></h2>

Segnalazioni e idee sono benvenute nel [tracker delle segnalazioni](https://github.com/developerkenshi-coder/MetroWinLauncher/issues), in italiano o in inglese.
Per un errore, indica il telefono, la versione di Android e la versione del launcher (*impostazioni → strumenti → informazioni*). Le pull request sono benvenute; per le cose grandi apri prima una segnalazione.

<h2 id="licenza-e-crediti"><img src="docs/readme/it/h-licenza-e-crediti.svg" alt="licenza e crediti"></h2>

Rilasciato con licenza **GNU General Public License v3.0 o successiva** ([LICENSE](LICENSE)).
Dati meteo di [Open-Meteo.com](https://open-meteo.com/), licenza CC BY 4.0. Il carattere è Selawik (Microsoft, SIL Open Font License 1.1). Vedi [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

MetroWin Launcher è un progetto indipendente, non affiliato né approvato da Microsoft; Windows Phone è un marchio di Microsoft Corporation.
