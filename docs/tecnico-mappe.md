# Mappe: documento tecnico di `maps/`

Per chi deve toccare il codice di `app/src/main/java/com/metrowin/launcher/maps/`. Le regole di lavoro stanno in `docs/progetti/mappe-2-brief.md`, `mappe-3-brief.md` e `mappe-4-brief.md`; che cosa ha cambiato ogni sessione sta nei file `mappe-*-avanzamento.md`. Qui: com'è fatta, come passano i dati, quanta rete usa e dove stanno i tetti.

## Idee di base

- Mappe è una mini app (`MapsActivity`, sottoclasse di `MiniActivity`) con osmdroid 6.1.20 per le tessere. Nessun servizio Google, nessuna libreria in più: SQLite con `SQLiteOpenHelper`, JSON con `org.json`, XML con `XmlPullParser`.
- Parla con la rete **solo** mentre la apri e la usi, e solo per un'azione dell'utente (una ricerca, un percorso, un tocco). Nessun lavoro in secondo piano, salvo il servizio in primo piano della guida e quello della registrazione di una traccia.
- Ogni richiesta passa da `NetCore` (`MapsNetCore.kt`) e da `SafeHttp` (`data/SafeHttp.kt`): `https` con host fissi (`http` solo `localhost`), tetto sui byte, redirect solo verso lo stesso host, niente `HttpURLConnection` fuori da lì (lo controlla `MapsLintTest`).
- Le opzioni stanno in `MapsStore`/`MapsOption` (`MapsData.kt`), mai in `LauncherSettings` (è piena: un campo in più dà `VerifyError`). Ogni opzione ha un gruppo (`MapsGroup`), un testo «i» in 6 lingue e una riga in `docs/impostazioni-mappa.md`.

## Struttura dei file

| Area | File | Che cosa tiene |
|---|---|---|
| Entrata | `MapsActivity.kt` | schermata, StrictMode in debug, `NetCore.setup`, `NavCrash.install`, pulizia dei file a metà |
| Schermata | `MapsScreen.kt`, `MapsViewModel.kt` | lo stato di Esplora (luogo scelto, piano, pagina nel `ViewModel` con `SavedStateHandle`), la composizione degli overlay, i cicli (stato 250 ms, pallino 50 ms) dentro `runWhileActive` |
| Overlay | `MapsLayers.kt` | `LayerCache`, `LayerGroups` (13 gruppi con le loro chiavi), `OverlayState`/`OverlayInputs`, `PinsLayer`, `CulledLines` |
| Pagine e fogli | `MapsChrome.kt`, `MapsSheet.kt`, `MapsPages.kt` (Vai, Salvati), `MapsExplore*.kt`, `MapsListsUi.kt`, `MapsDialogs.kt` | solo disegno e azioni; la logica sta in oggetti senza Compose |
| Dati | `MapsData.kt` (`MapsNet`, `MapsStore`, `Place`, `Route`, `SafeClock`), `MapsDb.kt` (SQLite, `MapsMigrations`), `MapsSafe.kt` (cifratura, copia, spazio, pulizia), `MapsAtomic.kt` | luoghi, elenchi, ricerche, percorsi salvati |
| File | `MapsFiles.kt` (GPX/KML/GeoJSON, `SafeXml`, `Names`), `MapsTracks.kt`, `MapsPlaceMedia.kt`, `MapsShare.kt` | importazione con tetti, XML senza DTD, nomi puliti |
| Rete | `MapsNetCore.kt` (`NetCore`, `Backoff`, `Pauses`, `SingleFlight`, `DiskCache`), `MapsHealth.kt` | l'unico punto per cui passa ogni richiesta; il registro delle richieste |
| Percorso | `MapsRoute.kt`, `MapsPlan.kt`, `MapsJourney*.kt` | richiesta OSRM, alternative, tappe, viaggi, costi |
| Guida | `MapsNav.kt` (`NavMath`, `Follower`), `MapsNavSession.kt` (`NavSession`), `MapsNavUi.kt`, `MapsGps.kt` (`FixFilter`, `GpsHealth`), `MapsSpeech.kt`, `TrackService.kt` | map-matching, annunci, ricalcolo, servizio in primo piano |
| Mezzi pubblici | `MapsTransit*.kt`, `MapsTransitLive.kt`, `MapsTransitAlarm.kt`, `MapsNews*.kt` | Transitous (MOTIS): viaggi, tabelloni, sveglie, mezzi in movimento, notizie |
| Salute | `MapsHealth.kt`, `MapsHealthUi.kt` | richieste, errori, tempi, memoria, segnalazione; `NavCrash` |

## Flusso di una richiesta

```
azione dell'utente
   |
   v
MapsNet.* / Transit.*          (blocking: si chiamano solo dentro netIo o Dispatchers.IO)
   |   costruisce l'indirizzo, guarda le cache in memoria (AnswerCache: 5 min mezzi, 1 h ricerca)
   v
NetCore.call(servizio, url, host, tetto byte, ttl disco)
   |-- DiskCache (solo con «cronologia» accesa): risposta tenuta? -> fine
   |-- SingleFlight: stessa richiesta in volo? -> aspetta quella
   v
NetCore.ask
   |-- pausa del servizio (429/503)? -> toast «pausa», nessuna richiesta
   |-- rete assente? rete a consumo con MeteredStop? -> nessuna richiesta
   |-- NetRunner: fino a 3 tentativi, attesa 0,3-9 s con jitter, Retry-After, tetto 15 s
   |       RateGate (Nominatim: 1 al secondo) -> SafeHttp.fetch (gzip, redirect, tetto)
   |       conta la richiesta (MapsStore.countRequest) e la scrive nel registro (MapsHealth.record)
   |-- HTML o redirect a un altro host? -> «la rete chiede un accesso»
   v
risposta -> parser (campi che mancano: il pezzo guasto salta, il resto resta)
   |        forma sconosciuta -> toast «formato che la mappa non conosce»
   v
schermata (stato Compose)
```

`netIo` lega la richiesta alla coroutine: se l'utente chiede altro, la connessione si chiude e l'attesa finisce.

## Flusso di una guida

```
Indicazioni (MapsRoute) -> percorso scelto -> «Avvia»
   |
   v
NavSession.start  --> TrackService (primo piano, tipo location, notifica «Guida attiva» + «Termina»)
   |
   |  ogni fix: Gps.FixFilter (scarta salti e accuratezze, Kalman a bassa velocità)
   |            NavMath.match (distanza + direzione + tetto di avanzamento) -> passo, resto, arrivo
   |            countOff: 3 fix fuori strada di fila -> ricalcolo (un percorso nuovo, con bearings)
   |            Follower.blind: senza fix > 3 s sopra 3 m/s la posizione avanza sulla linea (max 2 min)
   |            annunci (Speech, ICU) -> NavVoice (focus audio, controllo del motore TTS)
   |
   |  ogni passo: AtomicText.write(nav.json)           <- si riprende dopo la chiusura
   v
arrivo / «Termina» -> nav.json cancellato

Eccezione non gestita in guida: NavCrash salva subito nav.json, lascia il segno nav_crash e passa il crash
al gestore di prima (CrashLog del launcher, poi Android: nulla è nascosto). Al riavvio la mappa riprende la guida
e dice «Mappe si è chiusa durante la guida».
```

## Tetti di rete (richieste, byte, tempo)

| Che cosa | Tetto |
|---|---|
| Nominatim (ricerca, indirizzo, vicino a me, nei dintorni, in quest'area, tocco) | 1 richiesta al secondo (`RateGate`), nessun completamento mentre si scrive; risposta max 512 KB; tenuta 24 h su disco (con la cronologia) |
| OSRM (percorsi) | una richiesta per percorso (tre con «tempo accanto a ogni modo», spento); risposta max 4 MB; tenuta 6 h su disco; secondo server solo se il primo non risponde |
| Park and Ride | una ricerca di stazioni (Nominatim) e fino a 3 stazioni nel corridoio del percorso, ciascuna con un percorso in auto (OSRM) e un viaggio (Transitous): al massimo 7 richieste, una volta per tocco; si tiene la stazione da cui si arriva prima |
| Tempo vero di Casa e Lavoro (solo con `ModeTimes`) | un percorso OSRM per ciascuno all'apertura di Salvati, tenuto 10 minuti (`WayTimes`); nessun ciclo |
| Open-Meteo (quote) | max 100 punti per richiesta, solo se acceso (spento di base); tenuta 7 giorni |
| Transitous: viaggi, tabelloni, fermate vicine | una richiesta per azione; risposta max 2 MB; tenuta 5 minuti in memoria; la pagina «più tardi» si chiede una volta in anticipo guardando l'ultimo viaggio |
| Transitous: mezzi in movimento | 1 richiesta al minuto da zoom 14, solo con lo strato acceso e la mappa in primo piano, max 240 al giorno (`LIVE_DAY`); risposta max 3 MB |
| Transitous: notizie | da 1 a 3 richieste per apertura della pagina, max 60 al giorno (`News.DAY`); l'avviso in notifica: al massimo ogni 6 ore, una notifica al giorno |
| Tentativi | 3 per richiesta (solo 429/502/503/504 o nessuna connessione), attesa 0,3-9 s, tetto 15 s in tutto; 429 senza attesa = pausa di 60 s del servizio; attesa del server oltre 10 s = pausa per quel tempo; 503 dopo i tentativi = pausa di 20 s |
| Timeout | Wi-Fi 8 s, dati mobili 12 s, link lento (< 2 Mbit/s) 20 s |
| Rete a consumo | con `MeteredStop` nessuna richiesta (anche le tessere) |
| Tessere | solo `tile.openstreetmap.org` o il server dello stile scelto (o tuo); niente scaricamento di massa; cache su disco con tetto (`cacheMb`, 50-500 MB) |

I tetti giornalieri (`LIVE_DAY`, `News.DAY`, i contatori per servizio) contano il giorno con `SafeClock`: dentro un avvio del telefono il tempo che il telefono stesso conta dice quanto è passato, quindi cambiare la data a mano (oltre un'ora) non azzera i tetti; dopo un riavvio la data si crede ma non torna indietro di più di due giorni. Non protegge da chi cambia la data mentre il telefono è spento.

Il registro delle richieste (`MapsHealth`) tiene le ultime 200: ora, servizio, endpoint (il percorso senza query e con ogni parte che ha una cifra sostituita da «…»), codice, millisecondi, byte. Mai un indirizzo, una ricerca o una coordinata. Sta in memoria; con l'opzione `RequestLog` anche in `maps/requests.log`.

## Dati sul telefono

| Dato | Dove | Note |
|---|---|---|
| Preferiti, segni degli elenchi, ricerche recenti, luoghi visti | `maps.db` (SQLite) | migrazione 0→1→2 in `MapsMigrations` (`schema_version`); se il file non si apre restano in uso le preferenze |
| Opzioni, Casa e Lavoro (anche cifrati con `EncryptSpecial`), percorsi salvati, etichette, contatori, prezzi dei biglietti (per azienda e per linea `azienda|linea`), pedaggi dichiarati (ultime 30 strade), valuta | preferenze `metrowin_maps` | |
| Viaggi (max 50, un JSON ciascuno) | `files/maps_trips/` | scritti con `AtomicText` (file accanto, `fsync`, rename atomico); con `EncryptSpecial` il testo è `enc1:` + testo cifrato (`SealedFiles`) |
| Tracce registrate | cartella delle tracce (`Tracks.dir`), un GPX ciascuna | la registrazione in corso è un file in coda, sempre in chiaro; con `EncryptSpecial` si cifra alla fine (`SealedFiles`: i lettori prendono le due forme, quindi un cambio a metà non nasconde nulla; il cambio controlla ogni file prima di scrivere) |
| `nav.json`, `closed.json`, `alarms.json`, `requests.log`, `nav_crash` | `files/maps/` | `AtomicText` per i primi tre |
| Foto e note vocali | `files/maps_media/<hash>/` | cartella = SHA-256(segreto del telefono + punto); tetto 200 MB insieme |
| Risposte di rete | `cache/maps_net/` | 6 MB, solo con la cronologia accesa |
| Tessere | cache di osmdroid | tetto `cacheMb` |

Niente di tutto questo va nel backup del sistema (`dataExtractionRules`, `allowBackup=false`) né nel backup del launcher, salvo i percorsi salvati con l'opzione `BackupMaps` (spenta).

## Mezzi pubblici: tempo e sveglie

- Gli istanti di Transitous sono assoluti (`Instant.parse`): il fuso di una fermata (`tz`, `TStop.tz`) serve solo per mostrarli. `TransitLogic.mark` dà i giorni dopo oggi (`+1` dopo mezzanotte) e il nome del fuso quando l'orologio della fermata non è quello del telefono; `clock(context, ms, tz)` li mette nel testo.
- `TransitLogic.pickTime` e `serviceEnd` lavorano con `ZonedDateTime` nel fuso giusto: nelle notti del cambio dell'ora un'ora che non esiste scivola in avanti, una doppia prende la prima.
- Le sveglie (`TransitAlarm`) sono sveglie di Android (`setExactAndAllowWhileIdle` se `canScheduleExactAlarms()`, sennò `setAndAllowWhileIdle` e la mappa lo dice), scritte in `alarms.json` (`AlarmBook`) e rimesse da `TransitAlarmReceiver` dopo `BOOT_COMPLETED` e `MY_PACKAGE_REPLACED` (solo quelle ancora da suonare).
- Due linee con lo stesso nome di aziende diverse sono due linee (chiave = nome + azienda); dove si mostrano insieme prendono il nome dell'azienda dopo il nome.

## Test

`./gradlew :app:testDebugUnitTest --tests '*Maps*' --tests '*Settings*' --tests '*TranslationsTest'` (JDK 21 di Homebrew). Quelli che toccano la struttura: `MapsLintTest` (niente `Thread.sleep`, rete solo da `NetCore`, niente `Log` in `maps/`), `MapsLayersTest` (ogni gruppo di overlay legge solo stati che stanno nelle sue chiavi), `MapsFit*` (nessun taglio nei testi con 6 lingue e 4 grandezze), `MapsScreens*` (Esplora, Vai, Salvati in 3 temi: parti, tagli, bersagli ≥ 48 dp, ordine del focus), `MapsSafetyTest` (fusi, ora legale, sveglie, tetti, registro, link, nomi, XML, file rotti), `MapsLoadTest` (5000 preferiti, 200 tracce, 50 viaggi con i tempi).

Sull'emulatore: `tools/maps-e2e.sh` (cerca, indicazioni, avvia), `tools/maps-gpx-replay.sh` (guida simulata con un GPX), `tools/maps-bench.sh` (avvio e fotogrammi), `tools/maps-energy.sh` (energia di una guida), `tools/maps-check-servers.sh` (i campi dei server sono ancora quelli che i parser leggono).

## Per aggiungere una cosa

1. Un'opzione: `MapsOption` con il suo `MapsGroup`, stringa e «i» in 6 lingue, riga in `ui/settings/MiniInfoTable.kt`, `docs/impostazioni-mappa.md`, e se manda dati la riga nei permessi di `docs/DOCUMENTAZIONE.md` e nei README.
2. Una richiesta di rete nuova: una funzione `blocking` in `MapsNet` o `Transit` che passa da `NetCore.call`, un tetto qui sopra, un servizio in `NetService` se serve un contatore.
3. Un gruppo di overlay: una riga in `LayerGroups.all` con le sue chiavi; `MapsLayersTest` dice se ne manca una. Uno stato nuovo che i gruppi leggono va in `OverlayState` e nel test.
4. Una schermata nuova: un test in `MapsFit` (nessun taglio) e, se è una pagina, in `MapsScreens`.
