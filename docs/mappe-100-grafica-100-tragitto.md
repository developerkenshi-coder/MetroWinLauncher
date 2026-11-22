# Mappe: 100 migliorie grafiche (G1–G100) e 100 per il tragitto (T1–T100)

Proposte, **nulla è applicato**. Rispondi con i numeri che accetti (es. «G1-G15, G41, T1-T7, T46-T50»), oppure «tutte tranne …».

- **⚠** cambia privacy, permessi o rete: spenta di base, con interruttore, informazione «i» e riga nei documenti.
- Le voci M1–M50 già fatte non sono ripetute; dove completano una voce parziale lo dice.
- Escluso apposta: suggerimenti di ricerca mentre scrivi dal server Nominatim (la sua regola vieta l'autocompletamento), download di massa dei tile OSM, servizi Google.

## Perché «poco intuitivo» (dal codice di oggi)

- La ricerca è un'icona `⌕` che apre una finestra: sulla mappa non c'è nessun campo.
- La barra in basso ha 3 icone e un menu `…` con 7 glifi di testo (`↦ ▤ ≋ ⚑ P ⇩ ⚙`) senza etichetta finché non si apre il menu: non si capisce che cosa fanno.
- «Indicazioni» sta nel menu come `↦`; il percorso si imposta in una finestra a parte e il riepilogo si apre toccando un testo.
- Luogo, percorso, luoghi, livelli, offline, opzioni sono tutte finestre separate sopra la mappa: si perde il contesto.

## Grafica (G1–G100)

### Struttura e primo impatto

1. **G1** Campo «Cerca un luogo» sempre in alto sulla mappa; toccarlo apre la ricerca. Sparisce `⌕` dalla barra.
2. **G2** Pulsante tondo «Indicazioni» (freccia) accanto al campo di ricerca, sempre visibile.
3. **G3** Barra in basso con solo 4 voci con testo sotto l'icona: Cerca, Io, Luoghi, Altro.
4. **G4** Menu «Altro» a gruppi con titolo: Percorsi, Mappa, Luoghi, Strumenti, Impostazioni (oggi è un elenco piatto).
5. **G5** Chip rapidi sotto il campo, scorrevoli: Casa, Lavoro, Benzina, Farmacia, Ristoranti, Bancomat.
6. **G6** Pulsanti Io, zoom e nord in basso a destra, sotto il pollice, sopra la barra e i fogli.
7. **G7** Il pulsante nord compare solo quando la mappa è ruotata.
8. **G8** Pulsanti zoom spegnibili (il pizzico basta a molti).
9. **G9** Primo avvio: 3 schede (cerca, tocco lungo, indicazioni), saltabili e riapribili da «Guida».
10. **G10** Suggerimento di una riga, una volta sola, per i gesti nascosti («Tocca a lungo per un segnaposto»).
11. **G11** Fogli dal basso (bottom sheet) trascinabili, a 3 altezze, per luogo e percorso: la mappa resta visibile dietro.
12. **G12** I fogli ricordano l'ultima altezza e si chiudono trascinando verso il basso.
13. **G13** Elenchi (luoghi, percorsi, ricerca) come pagine dello stesso Pivot Metro (Mappa · Luoghi · Percorsi) e non finestre.
14. **G14** Titolo piccolo in maiuscolo «MAPPE» con il nome della sezione, come le altre mini app.
15. **G15** Transizioni Metro (scorrimento, turnstile) all'apertura dei fogli e delle pagine; spente con «riduci animazioni».

### Mappa e segnaposto

16. **G16** Segnaposto con l'icona del tipo di luogo (farmacia, benzina, bar…) e non solo la lettera.
17. **G17** Nome del luogo sotto il segnaposto selezionato e dei risultati della ricerca.
18. **G18** Segnaposto selezionato più grande, con piccolo rimbalzo.
19. **G19** Puntino della posizione stile Windows Phone: cerchio accento con alone che pulsa piano.
20. **G20** Cono di direzione sul puntino quando la bussola è disponibile.
21. **G21** Cerchio di precisione più discreto (bordo sottile, riempimento al 10%).
22. **G22** Linea del percorso per modo: auto piena, piedi tratteggiata, bici in verde.
23. **G23** Contorno chiaro/scuro attorno alla linea: leggibile su ogni stile e tema.
24. **G24** Frecce di direzione lungo la linea.
25. **G25** Alternative in grigio sotto la linea scelta; toccarle sulla mappa le sceglie.
26. **G26** Bolla col tempo («12 min») sulla linea di ogni alternativa.
27. **G27** Partenza (cerchio vuoto) e arrivo (bandiera) con segnaposti diversi.
28. **G28** Tappe numerate sulla mappa.
29. **G29** In navigazione la parte già percorsa è più chiara.
30. **G30** Dopo il calcolo la mappa inquadra tutto il percorso con margine per il foglio e la barra.
31. **G31** Se un foglio copre il segnaposto, la mappa si sposta da sola per lasciarlo visibile.
32. **G32** Spostamenti di camera animati e fluidi fra un luogo e l'altro.
33. **G33** Rotazione a due dita con scatto a nord vicino a 0°.
34. **G34** Il tasto «Io» appare di nuovo dopo aver trascinato la mappa durante il «segui».
35. **G35** Tile mancanti: sfondo in tinta col tema (non bianco) mentre arrivano.
36. **G36** Barra sottile d'accento in alto mentre i tile si caricano.
37. **G37** Banner discreto «Nessuna rete» con pulsante verso le mappe offline.
38. **G38** Legenda: pagina che spiega colori e icone della mappa.
39. **G39** Tinta leggera dell'accento sulla mappa, opzionale, per legarla al tema Metro.

### Stile Metro, testo, contrasto

40. **G40** Icone vettoriali coerenti (set `Glyphs`) al posto dei glifi `⌕ ◎ ★ ↦ ▤ ≋ ⚑ ⇩`.
41. **G41** Barra con icone cerchiate stile Windows Phone, con etichetta sempre visibile sotto le 4 principali.
42. **G42** Testi che seguono la dimensione del carattere di sistema fino a 1,6 senza tagli (test sulle 6 lingue).
43. **G43** Riquadri sulla mappa con sfondo pieno e bordo sottile accento al posto dello sfondo al 85% poco leggibile.
44. **G44** Tema scuro: segnaposto e riquadri con bordo chiaro.
45. **G45** Accento della mini app scelto nelle opzioni (seguire il sistema o un colore).
46. **G46** Righe di lista a due righe (nome, indirizzo o distanza) con icona a sinistra uniforme.
47. **G47** Aree toccabili di almeno 48 dp ovunque, separatori sottili.
48. **G48** Feedback al tocco con l'inclinazione Metro su tutti i pulsanti.
49. **G49** Vibrazione leggera al tocco lungo e alla creazione del segnaposto.
50. **G50** Animazione a scalare delle righe quando una lista si apre (spenta con «riduci animazioni»).
51. **G51** Densità delle liste: comoda o compatta.
52. **G52** Icone di categoria coerenti per Casa, Lavoro, ristorante, farmacia, benzina, parcheggio.
53. **G53** Colore della categoria sul segnaposto dei preferiti e legenda nella lista.
54. **G54** Riquadro di spiegazione vuoto con un'illustrazione semplice e un pulsante («Aggiungi il primo luogo»).
55. **G55** Messaggi d'errore con una frase chiara e un pulsante («Riprova», «Apri impostazioni»).
56. **G56** Scheletro di caricamento (righe grigie) al posto di «attendi…».
57. **G57** Testi brevi e uguali in tutte le 6 lingue per i pulsanti (limite di caratteri controllato da un test).
58. **G58** Contrasto alto opzionale: bordi più spessi, segnaposto più scuri.
59. **G59** Ripulire la barra dati: una riga sola, tocco per espandere.
60. **G60** Coerenza: stesso carattere, stesse dimensioni e margini di tutte le finestre di Mappe (unico componente di foglio).

### Ricerca e liste

61. **G61** Sotto il campo, prima di scrivere: recenti, preferiti, Casa e Lavoro.
62. **G62** Risultati con icona del tipo, nome in grassetto, indirizzo corto in grigio, distanza a destra.
63. **G63** Evidenzia nel risultato le parole cercate.
64. **G64** Interruttore Lista / Mappa in alto ai risultati.
65. **G65** Chip per filtrare i risultati (vicini, aperti ora se noto, per tipo).
66. **G66** Scorri di lato per togliere un recente o un preferito, con «Annulla».
67. **G67** Tasto «Cerca» sulla tastiera; la tastiera si chiude toccando la lista.
68. **G68** Campo con «×» per cancellare e dettatura di Android (⚠ può usare il servizio vocale del telefono).
69. **G69** «Nessun risultato» con consigli (controlla il nome, ingrandisci l'area, prova la città).
70. **G70** «Nessuna rete» nella ricerca con pulsante «Cerca nei miei luoghi».
71. **G71** Ricerca dentro i preferiti con ordine per distanza, nome o più recenti.
72. **G72** Gruppi di preferiti in liste con nome e colore («Viaggio a Roma», «Lavoro»).
73. **G73** Sezioni con intestazione fissa (Casa e Lavoro, Preferiti, Recenti).
74. **G74** Lista dei risultati con indice rapido quando sono molti.
75. **G75** Seleziona più luoghi per esportare, spostare in una lista o cancellare insieme.

### Scheda del luogo

76. **G76** Intestazione con nome grande, tipo e distanza; i pulsanti principali in tondo: Indicazioni, Salva, Condividi, Chiama.
77. **G77** Orari di apertura e «aperto ora» se il dato OSM c'è (`opening_hours`, già nelle risposte di Nominatim con i dettagli).
78. **G78** Telefono, sito web ed e-mail toccabili.
79. **G79** Indirizzo formattato come nel paese (via e civico, CAP, città) e non la stringa grezza del server.
80. **G80** Tempo a piedi stimato subito (linea d'aria, 5 km/h) prima del calcolo vero.
81. **G81** Selettore a 4 icone nella scheda: auto, piedi, bici, trasporto pubblico; l'ultimo usato è già scelto.
82. **G82** Azione principale in colore accento pieno, le altre in contorno.
83. **G83** Trascinare il segnaposto selezionato per spostarlo (tocco lungo, poi trascina).
84. **G84** Etichette «Casa» e «Lavoro» in evidenza sul segnaposto e nella scheda.
85. **G85** Condividi come immagine: istantanea della mappa con segnaposto e nome.
86. **G86** Note e colore del luogo modificabili dal foglio senza aprire un'altra finestra.
87. **G87** Distanza e direzione dal punto in cui sei in una riga piccola, copiabile.
88. **G88** Coordinate nella scheda come riga piccola secondaria (oggi occupano troppo).
89. **G89** Scorri verso l'alto per i dettagli (indirizzo completo, note, coordinate, link).
90. **G90** Pulsante «Altro» nella scheda con: parcheggia qui, parti da qui, tappa, apri in un'altra app.

### Layout, accessibilità, rifiniture

91. **G91** In orizzontale il foglio sta in una colonna a sinistra e non copre la mappa.
92. **G92** Tablet e pieghevoli: due pannelli (elenco e mappa) affiancati.
93. **G93** TalkBack: ordine di lettura barra → mappa → foglio, descrizioni complete per ogni icona.
94. **G94** Dimensione dei pulsanti sulla mappa scelta (44 / 56 dp).
95. **G95** Pulsanti della mappa a sinistra per i mancini.
96. **G96** Modalità una mano: campo di ricerca in basso, vicino al pollice.
97. **G97** Schermo intero senza barra di stato nella mappa, opzionale.
98. **G98** Riquadro Start con anteprima della mappa dell'ultima posizione presa dalla cache dei tile (nessuna nuova richiesta di rete).
99. **G99** Pagina «Guida» nelle opzioni: tutti i gesti e le icone in una schermata.
100. **G100** Test dello schermo (Robolectric) per ogni foglio e schermata a 4 dimensioni di carattere e in 6 lingue, per accorgersi dei tagli.

## Tragitto (T1–T100)

### Pianificazione

1. **T1** Schermata «Indicazioni» a due campi (Da / A) con scambio ⇅, al posto della finestra con le liste.
2. **T2** «La tua posizione» già nel campo Da, toccabile per cambiarla.
3. **T3** Scambia partenza e arrivo con un tocco.
4. **T4** Tappe con maniglia da trascinare (completa M31, oggi con ▲▼).
5. **T5** Aggiungi una tappa dal tocco lungo sulla mappa.
6. **T6** «Scegli sulla mappa» per Da, A e tappe, con mirino al centro.
7. **T7** Selettore del modo in testa: auto, piedi, bici, trasporto pubblico; ricorda l'ultimo.
8. **T8** Tempo stimato accanto a ogni modo, calcolato solo se l'interruttore è acceso (3 richieste invece di 1).
9. **T9** Percorsi recenti (Da → A) in elenco, un tocco per rifarli.
10. **T10** Pulsanti «Casa» e «Lavoro» dentro la schermata Indicazioni.
11. **T11** Ricorda il modo preferito per Casa e per Lavoro.
12. **T12** Giro ad anello di durata o lunghezza scelte da qui (a piedi o in bici); parziale: il servizio pubblico non lo calcola, si costruisce con tappe attorno.
13. **T13** Distanza in linea d'aria mostrata prima del calcolo.
14. **T14** Errore chiaro se un punto non è raggiungibile col modo scelto («Questo punto non è raggiungibile in auto»).
15. **T15** Dice quando un punto è stato agganciato alla strada («Partenza spostata di 40 m»).

### Opzioni di calcolo

16. **T16** Evita traghetti e strade sterrate (con un server tuo; sul pubblico dice che non si può).
17. **T17** Preferenza: più veloce o più corto, usando le alternative del server.
18. **T18** Bici: preferisci le ciclabili (server tuo con profilo adatto).
19. **T19** Piedi senza scale, per sedia a rotelle e passeggino (server tuo con profilo adatto).
20. **T20** Trascina la linea sulla mappa per aggiungere un punto di passaggio e ricalcola.
21. **T21** Fino a 3 alternative con colori distinti.
22. **T22** Confronto delle alternative in tabella: tempo, distanza, svolte, dislivello (completa M33).
23. **T23** Profilo altimetrico toccabile: il dito sul grafico mostra il punto sulla mappa.
24. **T24** Salita e discesa totali, pendenza massima.
25. **T25** Linea colorata per pendenza (verde, giallo, rosso) per bici e piedi.
26. **T26** Calorie stimate a piedi e in bici (formula semplice, peso scelto nelle opzioni).
27. **T27** Costo del carburante stimato dal consumo che inserisci (i pedaggi non sono noti, lo dice).
28. **T28** CO₂ a confronto fra auto, bici, piedi e mezzi.
29. **T29** Velocità personale a piedi (4–6 km/h) e in bici (12–25 km/h) per i tempi.
30. **T30** Margine sul tempo in auto (+10%, +20%): il server non conosce il traffico e lo dice.

### Istruzioni e anteprima

31. **T31** Anteprima: frecce avanti/indietro per le svolte, la mappa va sul punto.
32. **T32** Icone di manovra (sinistra, destra, rotatoria con uscita, arrivo) nelle istruzioni.
33. **T33** Unisce le svolte vicine («tra 50 m, a destra»).
34. **T34** Nomi di strada e riferimenti (SS1, A1) in evidenza; rotatorie con il numero dell'uscita.
35. **T35** Distanza progressiva a lato di ogni istruzione.
36. **T36** Toccare un'istruzione centra la mappa su quel punto.
37. **T37** Riepilogo in testa: «via Aurelia · 14 min · 5,2 km».
38. **T38** Avvisi sul tratto: autostrada, traghetto, pedaggio, dove il server li indica.
39. **T39** Anteprima animata: la camera percorre il tragitto.
40. **T40** Salva un percorso con nome automatico («Casa → Lavoro») in un tocco.
41. **T41** Condividi il percorso come immagine con mappa e riepilogo.
42. **T42** Stampa o PDF dell'itinerario (elenco passi) col sistema di stampa di Android.
43. **T43** Copia le istruzioni come testo.
44. **T44** Esporta anche i punti di passaggio (GPX `rte`) oltre alla traccia.
45. **T45** Importa un GPX di percorso e seguilo come navigazione (oggi lo mostra e basta).

### Navigazione

46. **T46** Schermata di navigazione dedicata: freccia e distanza grandi in alto, barra in basso con arrivo, tempo e distanza residui.
47. **T47** Mostra la svolta dopo la prossima.
48. **T48** Zoom automatico: più vicino vicino alla svolta, più largo sul rettilineo veloce.
49. **T49** Mappa orientata nel senso di marcia con il puntino spostato in basso.
50. **T50** Corsie consigliate dove il server le dà (`lanes`).
51. **T51** Avviso se superi una velocità che scegli tu (nessun dato di limiti esterno).
52. **T52** Voce: frasi complete, preavviso e annuncio vicino alla svolta, distanze arrotondate.
53. **T53** La voce abbassa la musica (audio focus) e usa il volume della navigazione.
54. **T54** Solo vibrazione, voce solo per le svolte importanti o muta: tre livelli.
55. **T55** Vibrazione diversa per sinistra e destra poco prima della svolta.
56. **T56** «Ricalcolo…» mostrato una volta, senza ripetere l'annuncio; riprova se il server è lento.
57. **T57** Tolleranza fuori percorso secondo precisione del GPS e modo (piedi 30 m, auto 60 m).
58. **T58** Puntino agganciato alla linea (snap) mentre sei sul percorso.
59. **T59** Anticipo della svolta in base alla velocità.
60. **T60** Notifica fissa con la prossima svolta quando l'app è in secondo piano (servizio in primo piano già dichiarato per le tracce).
61. **T61** La prossima svolta anche sulla schermata di blocco.
62. **T62** La navigazione riprende dopo la chiusura dell'app (stato salvato).
63. **T63** Pausa, ripresa e «salta questa tappa».
64. **T64** All'arrivo a una tappa avvisa e passa alla successiva.
65. **T65** All'arrivo: «Sei arrivato», con «Salva parcheggio» se in auto e «Ultimo tratto a piedi».
66. **T66** Arrivo previsto corretto con la velocità vera (media degli ultimi minuti).
67. **T67** A piedi e in bici il tempo si adatta al tuo ritmo reale.
68. **T68** GPS adattivo: letture frequenti in svolta, rade sul rettilineo; consumo ridotto.
69. **T69** Stile scuro automatico di sera durante la navigazione.
70. **T70** Simulazione del percorso a velocità regolabile, per provare senza muoversi.
71. **T71** Registra la traccia mentre navighi con un tocco.
72. **T72** Condividi «arrivo alle 18:40» come testo con l'app che scegli (nessun server).
73. **T73** Tasti del volume per ripetere l'ultima istruzione.
74. **T74** Toccare la striscia in alto ripete l'istruzione.
75. **T75** Panoramica del percorso con un tasto; dopo 8 secondi torna a seguire.

### Dopo il viaggio e gestione

76. **T76** Percorsi salvati con miniatura della linea, distanza, data e modo.
77. **T77** Cartelle o etichette per percorsi e tracce.
78. **T78** Statistiche della traccia: tempo in movimento, velocità media e massima, dislivello, grafico di velocità e quota.
79. **T79** Rinomina, unisci e taglia (inizio, fine) le tracce.
80. **T80** Semplifica una traccia (meno punti) prima di esportarla.
81. **T81** «Segui questa traccia»: navigazione su una traccia registrata o importata, con avviso se esci.
82. **T82** Percorsi e tracce dentro il backup di MetroWin.
83. **T83** Importa più GPX insieme da una cartella.
84. **T84** Livello «Le mie tracce» sulla mappa, colori per data.
85. **T85** Cancellazione con «Annulla» e non con conferma.

### Con i mezzi di trasporto pubblici ⚠ (rete: `api.transitous.org`, vedi sotto)

86. **T86** Modo «Mezzi di trasporto pubblici» nel selettore; spento di base con interruttore, info «i» e pagina privacy.
87. **T87** Elenco itinerari: partenza → arrivo, durata, cambi, striscia di tratti colorati con il numero di linea.
88. **T88** Partenza adesso, a un'ora scelta o arrivo entro; «più tardi / prima» per sfogliare altri itinerari.
89. **T89** Dettaglio: tratti a piedi, fermata, linea, direzione, orari, fermate intermedie espandibili.
90. **T90** Sulla mappa i tratti con il colore della linea, i tratti a piedi tratteggiati, i cambi segnati.
91. **T91** Filtri: massimo di cambi, minuti a piedi, velocità a piedi, solo treno / bus / metro / tram.
92. **T92** Ritardi in tempo reale dove il feed li ha, in rosso accanto all'orario.
93. **T93** Toccare una fermata mostra le prossime partenze.
94. **T94** «Fermate vicine» a me, con le linee che passano.
95. **T95** Su un mezzo: avviso (vibrazione) alla fermata prima della tua e sveglia di fermata.
96. **T96** Promemoria «tra 5 minuti parti» per il primo mezzo, con allarme locale.
97. **T97** Dallo stile «Trasporti» (M5) toccare una linea o fermata apre la scheda.
98. **T98** Combinazioni: bici + treno, auto + treno, a piedi + bus (primo e ultimo tratto a scelta).
99. **T99** Avviso «dati non disponibili in questa zona» con link a `transitous.org/sources`; attribuzione sempre visibile.
100. **T100** Server tuo (campo in Server, come M47), cache dei risultati per 5 minuti e una sola richiesta per ricerca, per rispettare l'uso equo.

## Mezzi di trasporto pubblici: si può?

**Sì, con Transitous** (servizio aperto della comunità basato su MOTIS, senza chiave né account). Provato da qui il 2026-11-19:

| Tratta | Risultato |
|---|---|
| Roma Termini → Piazza Venezia | 5 itinerari: bus ATAC 85, 83, 70, metro B |
| Milano Duomo → Centrale | metro M3 (ATM) |
| Pisa stazione → centro | bus urbani 4, 5, 1+ |

Che cosa serve:
- Un modo `Travel.Transit` con chiamata a `https://api.transitous.org/api/v1/plan` (da/a, ora, filtri). Stessa `SafeHttp`, host nuovo da aggiungere all'elenco, nei documenti dei permessi e nelle pagine privacy.
- Una schermata nuova per gli itinerari (T87–T90): la risposta ha tratti, linee, colori, orari. È la voce più grossa delle 200.
- Solo con rete. Offline non esiste (servirebbe scaricare i dati GTFS di ogni zona e un motore nell'app).

Regole del servizio (dalla loro pagina «API»):
- Progetto open source e non commerciale: MetroWin lo è.
- `User-Agent` con nome, versione e un contatto (e-mail o sito) in ogni richiesta.
- Link visibile a `transitous.org/sources` (attribuzione).
- Oltre 720 richieste `/plan` in 24 ore, o molti utenti: vanno concordate con loro (canale Matrix). Con molti utenti di MetroWin è probabile: da fare **prima** di pubblicare.
- Servizio «best effort»: possono fermarlo per un consumatore in qualsiasi momento. Per questo T100 (server tuo, cache, una richiesta per ricerca).

Limiti da sapere: la copertura dipende dai dati dei gestori; nelle prove ho visto ATAC, ATM e i bus urbani di Pisa, **non ho verificato treni regionali, Trenitalia o le piccole città**. Si controlla per zona su `transitous.org/sources`.
