# 300 migliorie: Mappe tecniche (MT), Mappe grafiche (MG), F-Droid grafiche (FG)

Scelte dall'utente: «Tutte le 300». Numeri fissi: MT1–MT100, MG1–MG100, FG1–FG100.

## MT: 100 migliorie tecniche per Mappe

**Prestazioni e disegno**
1. Cache delle bitmap dei segnaposto per tipo e colore, invece di ridisegnarle a ogni invalidazione.
2. Raggruppa i segnaposto vicini a zoom bassi, per non creare centinaia di overlay.
3. Un solo overlay per tutti i risultati, invece di un Marker ciascuno.
4. Semplifica le polilinee dei percorsi lunghi (Douglas-Peucker) in base allo zoom.
5. Ricostruisci solo gli overlay cambiati: oggi `map.overlays.clear()` parte a ogni cambio di stato.
6. Calcola in anticipo il riquadro di ogni percorso salvato e scarta quelli fuori schermo.
7. Ferma il ciclo di scorrimento del pallino con lo schermo spento o l'app in secondo piano, e verificalo con un test.
8. Misura con Macrobenchmark l'avvio di Mappe e il tempo dei fotogrammi in navigazione.
9. Baseline profile e regole R8 per osmdroid.
10. Leggi i GPX grandi a flusso, senza tenerli tutti in memoria.
11. Tetto a dimensione e punti nei parser GPX, KML e GeoJSON, con errore chiaro.
12. Decodifica le polilinee di Transitous in un thread di fondo, con cache per tratto.
13. Indicizza per tempo l'interpolazione dei mezzi in movimento, senza scansioni lineari.
14. Evita di ricomporre tutta la schermata: stato in contenitori `@Stable` e `derivedStateOf`.
15. Spezza `MapsScreen.kt` (oltre 1400 righe) in controller per area: ricerca, percorso, navigazione.
16. Porta lo stato in un ViewModel che sopravvive alla rotazione.
17. Ripristina luogo, piano e pagina con `SavedStateHandle` quando il sistema uccide il processo.
18. Rotazione senza ricreare la MapView.
19. Rilascia MapView e tessere in `onTrimMemory`.
20. Tetto alla cache delle tessere in RAM in base alla memoria del telefono.

**Rete**
21. Ritenta con backoff esponenziale e jitter per Nominatim, OSRM e Transitous, rispettando `Retry-After`.
22. Gestisci 429 e 503 con messaggio chiaro e pausa temporanea delle richieste.
23. Annulla le richieste in volo quando parte un'altra ricerca.
24. Unisci le richieste identiche in volo (single-flight).
25. Cache su disco, con scadenza, per ricerche e percorsi.
26. Verifica `Accept-Encoding` e la compressione su tutte le richieste.
27. Valuta il riuso delle connessioni con un client condiviso.
28. Timeout adattivi in base al tipo di rete.
29. Estendi lo «stop su rete a consumo» a tutte le funzioni di rete, non solo alle tessere.
30. Contatore locale delle richieste per servizio, visibile nelle Opzioni, per rispettare i tetti.
31. Riconosci captive portal o HTML al posto del JSON, con messaggio dedicato.
32. Valida le risposte di OSRM e MOTIS con campi opzionali e versioni.
33. Fixture registrate da risposte reali nei test, al posto di stringhe scritte a mano.
34. Script di controllo settimanale dei server pubblici che segnala cambi di formato.
35. Secondo server OSRM di riserva se l'utente ne imposta due.
36. Solo https per il server personale, `http` solo su localhost.

**Dati e archiviazione**
37. Migrazioni versionate di `MapsStore` (`schema_version`), con test.
38. Salvataggio atomico (file temporaneo e rename) di preferiti, tracce e viaggi.
39. Backup e ripristino con checksum e anteprima prima di applicare.
40. SQLite al posto del JSON in SharedPreferences per preferiti, liste e recenti.
41. Indice a griglia per le ricerche «vicino a».
42. Compattazione periodica delle tracce e pulizia dei file temporanei orfani.
43. Quota di spazio per tessere offline, foto e note vocali, con pulizia guidata.
44. Pulizia LRU delle tessere scadute con tetto configurabile.
45. Cifratura facoltativa (Keystore) di Casa, Lavoro e tracce.
46. `dataExtractionRules` per escludere i dati sensibili dal backup di sistema.
47. Nomi non indovinabili per foto e note vocali, e cancellazione quando il luogo sparisce.
48. Pulizia dei file rimasti dopo un'importazione fallita.

**GPS e posizione**
49. Filtro di Kalman semplice contro il rumore a bassa velocità.
50. Scarta le posizioni con accuratezza troppo scarsa per la velocità e quelle con salti impossibili.
51. Usa `GnssStatus` per segnalare «segnale debole».
52. Rileva la sosta (sotto 0,5 m/s per 20 s) e ferma lo scorrimento per risparmiare batteria.
53. Frequenza GPS adattiva anche fuori dalla navigazione.
54. Gestisci `onProviderDisabled` e i cambi di fornitore durante l'uso.
55. Usa `bearingAccuracy` e `speedAccuracy` per decidere se ruotare la mappa.
56. Quota sul livello del mare con l'API del geoide (Android 14 in su).
57. GPS simulato nei test e nell'emulatore con un GPX riprodotto.
58. Regressione del map-matching con tracce reali: tunnel, svincoli, rotonde.
59. Map-matching a probabilità con strade parallele.
60. Ricalcolo con isteresi: tre fix di fila fuori strada.
61. Rileva i tunnel e avanza sulla linea alla velocità precedente.
62. Servizio in primo piano di tipo `location` per la navigazione con notifica chiara, compatibile con il Doze.
63. Posizione precisa o approssimata gestita con degradazione elegante.
64. Permesso «solo durante l'uso» gestito per le tracce.

**Motore di navigazione**
65. Testi vocali per lingua con plurali ICU, senza concatenazioni.
66. Controllo di voce e lingua TTS disponibili, con messaggio.
67. Focus audio: abbassa la musica durante gli annunci.
68. Test a tabella sul momento degli annunci (distanza e velocità).
69. Test di ripristino da `nav.json` corrotto.
70. Nei ricalcoli escludi il tratto appena percorso, per evitare inversioni.
71. Penalizza le inversioni a U.
72. Strade chiuse segnalate dall'utente escluse dalle richieste (con server personale).

**Mezzi pubblici**
73. Ora locale della fermata quando il fuso è diverso.
74. Sveglie corrette al cambio dell'ora legale.
75. Deduplica le linee con lo stesso nome ma azienda diversa.
76. Corse oltre mezzanotte nei tabelloni e nelle sveglie.
77. Pre-carica «più tardi» in fondo alla lista.
78. Ripristina le sveglie dopo il riavvio e controlla `canScheduleExactAlarms`.
79. Tetti giornalieri con orologio sicuro, non influenzati dal cambio data.
80. Registro locale delle richieste a Transitous, visibile e svuotabile.

**Privacy e sicurezza**
81. Nessuna coordinata nei log delle build release.
82. `FLAG_SECURE` facoltativo su navigazione, Casa e Lavoro.
83. Opzione «arrotonda la posizione» nei link `geo:` condivisi.
84. Arrotondamento (3 decimali) della posizione inviata ai server nelle ricerche vicine.
85. Controllo di schema, host e lunghezza dei link in ingresso.
86. Limite di lunghezza e caratteri nei nomi dei luoghi importati.
87. XML sicuro nei GPX: DTD disabilitato (XXE).
88. Test con file malformati su GPX, KML, GeoJSON, Plus Code e link.

**Qualità e test**
89. Test Compose con immagini di riferimento per Esplora, Vai e Salvati in 3 temi.
90. Test sull'emulatore del percorso base: cerca, indicazioni, avvia.
91. I controlli sui tagli del testo (MapsFit) estesi a tutti i dialoghi nuovi.
92. Prova di carico: 5000 preferiti, 200 tracce, 50 viaggi.
93. Test di accessibilità automatici: ordine del focus, etichette, bersagli da almeno 48 dp.
94. Lint personalizzato contro `Thread.sleep` e rete nel thread principale in `maps/`.
95. StrictMode nelle build di debug (il bug di prima: la rete sul thread principale).
96. Script per misurare l'energia di 30 minuti di navigazione.
97. Pagina «Salute di Mappe»: richieste, errori, tempi, memoria.
98. Segnalazione errore con un tocco: log senza coordinate e versione.
99. Eccezioni non gestite in navigazione: salva lo stato e dillo al riavvio.
100. Documento tecnico di `maps/` con architettura, flussi e tetti di rete.

## MG: 100 migliorie grafiche per Mappe

**Mappa e segnaposto**
1. Segnaposto Metro: quadrato con numero e punta triangolare, colore per categoria.
2. Pittogrammi bianchi su quadrato colorato per ogni categoria, in 3 dimensioni.
3. Alone sottile sulle etichette per leggerle su ogni stile.
4. Segnaposto selezionato con pulsazione quadrata, non rotonda.
5. Pallino con anello; freccia a punta in movimento, cono da fermo.
6. Cerchio di accuratezza con bordo tratteggiato.
7. Scala con barra spessa e testo grande; un tocco cambia l'unità.
8. Zoom con contorno di 2 px e suggerimento a pressione lunga.
9. Bussola quadrata con la N; un tocco riporta a nord.
10. Numero di zoom temporaneo durante il pizzico.
11. Cambio zoom con sfocatura leggera, come la transizione «continuum» di Windows Phone.
12. Tessere mancanti a quadretti neutri, non grigio vuoto.
13. Dissolvenza di 150 ms per le tessere nuove.
14. Stile «Metro» dedicato: strade piatte, colori a blocchi, accent sulle strade principali.
15. Filtro colore sulle tessere per tema chiaro, scuro e accent.
16. Alto contrasto con strade più spesse e testo bianco bordato.
17. Rilievo ombreggiato come strato facoltativo.

**Ricerca e controlli**
18. Casella di ricerca alta 56 dp con lente, microfono e bordo accent in focus.
19. Chip con icona quadrata e conteggio dei risultati.
20. Chip attivo pieno accent con spunta, gli altri a contorno.
21. Ricerca che si riduce a icona scorrendo la mappa.
22. Pulsante livelli con miniatura dello stile in uso.
23. Pulsante «Io» con tre stati chiari: grigio, accent, pieno con freccia.
24. «Indicazioni» con freccia che scorre alla pressione.
25. Barra in basso con icone a linea di 2 px e barra accent sotto la voce attiva.
26. Barra in basso che si nasconde in navigazione e a foglio aperto.

**Foglio e scheda luogo**
27. Foglio con maniglia piatta e bordo superiore accent.
28. Foglio con rimbalzo leggero e scatto tattile alle 3 altezze.
29. Intestazione del foglio che resta in alto con il nome piccolo.
30. Titolo grande leggero (32 sp) e sottotitolo grigio con tipo e distanza.
31. Fascia foto con gradiente, o riquadro colore categoria con pittogramma grande.
32. Quattro quadrati grandi: Indicazioni, Salva, Condividi, Chiama.
33. Orari con barre dei giorni e oggi in accent.
34. «Aperto · chiude alle 22:00» colorato, non solo testo.
35. Righe informazioni con icona quadrata e tocco inclinato.
36. Mini mappa statica con il luogo, ingrandibile.
37. Credito «da OpenStreetMap» discreto, con icona e link.
38. Riquadro numerato con lo stesso colore del segnaposto sulla mappa.
39. Intestazioni di sezione «Vicino» e «Più lontano».
40. Entrata a cascata delle righe, disattivabile.
41. Stato vuoto con pittogramma grande e frase leggera, più l'azione.
42. Scheletri di caricamento a riquadri pulsanti, non cerchio che gira.
43. Barra di progresso sottile accent per le richieste di rete.
44. Toast Metro con icona e coda ordinata.
45. Dialoghi a tutta larghezza con titolo grande e pulsanti affiancati.

**Vai e Salvati**
46. Vai e Salvati affiancati come pivot, con titoli grandi.
47. Da/A con linea verticale tratteggiata e terminali quadrati.
48. Tappe trascinabili con maniglia a 6 punti e numero.
49. Quattro riquadri per i modi, con il tempo stimato sotto l'icona.
50. «Percorso» a tutta larghezza (56 dp), fisso in basso quando «A» è pieno.
51. Opzioni a scomparsa con animazione di altezza.
52. Casa e Lavoro come piastrelle grandi con il tempo di viaggio.
53. Liste come riquadri colorati con icona e conteggio, apertura «turnstile».
54. Preferiti con stella pieno/vuoto e colori Metro nello swipe.
55. Intestazioni a lettera con salto sulla destra.

**Percorso**
56. Linea di 6 dp accent con bordo bianco; alternative grigie tratteggiate.
57. Frecce di direzione ogni N metri lungo la linea.
58. Partenza a quadrato pieno, arrivo a quadrato con bandiera a scacchi.
59. Tappe numerate con tratteggio verso la successiva.
60. A piedi puntinato, auto continuo, mezzi del colore della linea.
61. Etichetta col tempo su ogni alternativa, toccabile.
62. Tempo enorme e «arrivo 12:45» leggero accanto.
63. Profilo altimetrico piatto accent con cursore che segue il dito.
64. Istruzioni con icone di manovra grandi in riquadro accent.
65. Istruzione corrente evidenziata, le passate in grigio.

**Navigazione**
66. Striscia accent con freccia da 64 dp, distanza da 40 sp e strada da 20 sp.
67. Corsie con frecce vere e quelle valide evidenziate.
68. Cartello rotondo del limite accanto alla velocità.
69. Velocità in riquadro grande, rosso sopra il limite.
70. Tre riquadri in basso: arrivo, durata, distanza.
71. Arrivo con grande spunta animata.
72. Palette notturna dedicata, coordinata con la luminosità.
73. Inclinazione leggera della mappa nel senso di marcia.
74. «Ricalcolo…» come banda che scorre, poi lampo sul nuovo percorso.

**Mezzi pubblici**
75. Selettore a ruota per ore e minuti, al posto del dialogo di sistema.
76. Riga viaggio con grande orario di partenza, durata a destra, linee in pillole.
77. Dettaglio con linea verticale di fermate e orari a sinistra.
78. «Tempo reale» con segno che pulsa, «da orario» in grigio.
79. Ritardo in rosso con orologio, anticipo in verde.
80. Tabellone di fermata in stile stazione, ore in colonna a larghezza fissa.
81. Mezzi in movimento come quadrati col numero e freccia ruotata.
82. Scia dei minuti precedenti dietro il mezzo.
83. Notizie: riquadro grande per la principale e griglia a 2 colonne.
84. Icone per tipo di avviso (guasto, sciopero, lavori, cancellazione).
85. Stato linee con riquadri a semaforo.

**Impostazioni, guida, tema**
86. Titoli di gruppo grandi in accent, interruttori allineati in colonna.
87. Icona di gruppo e valore corrente sotto il titolo.
88. «⚠ invia dati» con pittogramma e arancio coerente.
89. Ricerca nelle impostazioni con evidenziazione.
90. Guida a schede con illustrazioni piatte.
91. Legenda con i simboli veri, disegnati dallo stesso codice dei segnaposto.
92. Curva di animazione Windows Phone, 200–350 ms, rispettando «riduci animazioni».
93. Inclinazione di pressione anche su segnaposto e chip.
94. Scala tipografica unica: 12, 14, 16, 20, 24, 32, 42, con titoli Light.
95. Colori di sistema Metro per categorie e linee, in un solo file.
96. Contrasto 4,5:1 per il testo su accent (nero su accent chiari).
97. Schermi grandi: foglio a sinistra di 400 dp con bordo, mappa a destra.
98. Orizzontale: barra di navigazione compatta e campi su una riga.
99. Riquadro Start con ritaglio di mappa che ruota (flip).
100. Primo avvio con logo e riquadri che si compongono, una volta sola.

## FG: 100 migliorie grafiche per F-Droid

**Icone e righe della lista**
1. Fondo dell'icona nel colore dominante, con bordo netto e ombra interna sottile.
2. Segnaposto con lettera iniziale grande e pittogramma per categoria.
3. Icone con dissolvenza e piccolo rimbalzo (scala 0,9→1).
4. Maschera a quadrato Metro per tutte le icone, senza cerchio.
5. Icona da 96 dp nel dettaglio, con bordo di 1 px.
6. Riga: icona 56 dp, nome 20 sp Light, riassunto a 2 righe, versione e dimensione a destra.
7. Pillole piatte per Installata, Aggiornamento, Nuova, coerenti con `stateColor`.
8. Barra accent a sinistra per le app con aggiornamento.
9. Scudo verde o triangolo arancio per tracker e anti-feature.
10. Ultimo aggiornamento relativo con orologio («2 giorni fa»).
11. Riquadro A–E di sicurezza, calcolato in locale da permessi e anti-feature.
12. Swipe destro per installare, sinistro per preferita o ignora, con icone che crescono.
13. Pressione lunga: anteprima rapida con zoom dell'icona.
14. Sfondo appena alternato tra le righe.
15. Densità a scelta: 72, 64 o 52 dp.
16. Griglia a riquadri quadrati con icona grande e stato nell'angolo.
17. Griglia a 2, 3 o 4 colonne con interruttore elenco/griglia.
18. Riquadri «vivi» con screenshot che scorrono (facoltativo).
19. Intestazioni a lettera grande in accent e rail con evidenziazione del dito.
20. Bolla grande con la lettera mentre trascini il rail.
21. Scheletri con scorrimento orizzontale lento.
22. Stati vuoti con pittogramma grande per Installate, Aggiornamenti, Preferiti, Ricerca.
23. Banda accent sottile con percentuale e velocità durante l'aggiornamento dell'indice.

**Pivot, barra, ricerca, filtri**
24. Titoli del pivot grandi e leggeri, con la pagina vicina visibile a destra.
25. Contatori a pillola su «Aggiornamenti» e «Download».
26. Barra in basso con Cerca, Filtro, Ordina, Altro e voce attiva marcata.
27. «F-DROID» grande con sottotitolo accent e conteggio delle app indicizzate.
28. Ricerca con lente e ×, suggerimenti come chip con icona.
29. Testo trovato evidenziato in accent nel nome e nel riassunto.
30. Risultati raggruppati: App, Categorie, Sviluppatori.
31. Microfono con onda animata.
32. Filtri a tutta pagina; il pulsante dice «Mostra 124» e si aggiorna.
33. Filtri attivi come chip rimovibili con «Azzera».
34. Ordina con lista a scelta piatta e freccia dell'ordine che ruota.

**Categorie e novità**
35. Categorie come riquadri colorati grandi con pittogramma, nome e numero.
36. Colore stabile per categoria dalla palette Metro, icona a linea bianca.
37. Riquadro «Tutte» su due colonne.
38. Sottotitolo con le icone minuscole delle 3 app più recenti.
39. Novità con l'app del giorno in grande e screenshot sfocato dietro.
40. «Aggiunte» e «Aggiornate di recente» come caroselli orizzontali di icone grandi.
41. Intestazioni «Oggi», «Ieri», «Questa settimana» grandi e leggere.
42. «Per te» con la motivazione in piccolo («come X che usi»).

**Dettaglio app**
43. Intestazione con icona grande, nome 32 sp Light, sviluppatore in accent, versione.
44. Pulsante principale a tutta larghezza (Installa, Apri, Aggiorna) che cambia con scorrimento.
45. Installa diventa barra di progresso con percentuale e velocità, poi «Apri».
46. Quattro riquadri di fatti: dimensione, versione, aggiornamento, licenza.
47. Schede come pivot con barra accent sotto quella attiva.
48. Screenshot in carosello con bordo netto e indicatori a quadratini.
49. Screenshot a schermo intero con pizzico, swipe e chiusura trascinando in basso.
50. «Leggi tutto» con altezza animata e link accent senza sottolineature invadenti.
51. Anti-feature in riquadri arancio con spiegazione al tocco.
52. Rischio dei permessi come barra a 3 segmenti.
53. Permessi raggruppati con icone grandi e conteggio.
54. Versioni su linea del tempo verticale con punti quadrati e note a scomparsa.
55. Versione installata e consigliata con etichette accent diverse.
56. Firma e hash in riquadro monospazio con «Copiato».
57. App correlate in riquadri a 2 colonne.
58. Link (sito, codice, segnala) come riquadri con la destinazione in piccolo.
59. Donazioni con icona e colore del servizio.
60. Transizione dalla lista: l'icona vola nella posizione grande, oppure «turnstile».
61. Barra superiore che compare scorrendo, con icona piccola e Installa compatto.
62. Sfondo con sfumatura leggerissima del colore dominante dell'icona.

**Installazione e aggiornamenti**
63. Fasi (Scarico, Verifico, Installo) come tre quadrati che si riempiono.
64. Progresso a segmenti con «12 MB di 48 MB · 2,1 MB/s».
65. Errore con icona grande, causa in parole semplici, «Riprova» e «Dettagli».
66. «Installata» con spunta che si disegna e vibrazione breve.
67. Coda download riordinabile con pausa e ripresa.
68. Notifica coerente: accent, icona monocromatica, Annulla e Pausa.
69. Aggiornamenti con «Aggiornamenti disponibili 7» e «Aggiorna tutto» in cima.
70. «Versione attuale → nuova» con dimensione del download.
71. Novità di versione a scomparsa con la frase principale in evidenza.
72. Sezione «Ignorate» in grigio, ripristinabile.
73. Installate con etichetta di salute («abbandonata» oltre 2 anni).
74. Barra orizzontale piatta dello spazio usato dalle app libere.
75. Righe con barra proporzionale di fondo quando ordini per dimensione.

**Depositi, opzioni, guardia, diagnostica**
76. Depositi con interruttore, icona, ultimo aggiornamento e stato verde/rosso.
77. Aggiunta a passaggi (indirizzo, impronta, conferma) con indicatore di passo.
78. Scansione QR con mirino a quattro angoli.
79. Opzioni a gruppi con titolo grande e descrizioni brevi.
80. Tour con illustrazioni piatte e puntini di pagina quadrati.
81. Benvenuto con riquadri che si compongono e un solo pulsante «Inizia».
82. Guardia con semaforo grande e elenco delle app a rischio.
83. Diagnostica con barre piatte di tempi e dimensioni.

**Tema, testo, animazioni**
84. Palette dedicata agli stati nei temi chiaro e scuro, con contrasto verificato.
85. Varianti più scure o chiare dell'accent per il testo piccolo (4,5:1).
86. Scala tipografica unica e interlinea 1,4 per le descrizioni lunghe.
87. Testo di sistema al 200% senza tagli, con righe su due livelli.
88. `metroPress` su ogni riquadro, nessun effetto a onda.
89. Entrata a cascata alla prima apertura (50 ms di scarto), spenta con «riduci animazioni».
90. Titolo del pivot che scorre più lento della pagina (parallasse).
91. «Torna su» quadrato dopo 3 schermate, che sparisce se scorri veloce.
92. Tira-per-aggiornare con freccia che diventa puntini in orbita.
93. Etichetta «Nuovo» sulle app aggiunte dopo l'ultima visita.

**Launcher, schermi, rete**
94. Riquadro Start con il numero di aggiornamenti e icone che ruotano.
95. Scorciatoie a pressione lunga con icone per Aggiornamenti, Cerca, Download.
96. Schermo largo: lista a sinistra, dettaglio a destra.
97. Orizzontale: icona e pulsanti a sinistra, schede a destra.
98. Una mano: pulsanti principali in basso e ricerca raggiungibile scorrendo verso il basso.
99. Icona «offline» nell'intestazione e banner «Dati di ieri» quando l'indice non si aggiorna.
100. Icona propria dell'app, in linea semplice, con variante monocromatica per le notifiche (non copio il logo originale).
