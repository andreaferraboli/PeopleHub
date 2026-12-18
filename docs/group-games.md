# Giochi di gruppo · contratto v2

Android e web usano Firestore `(default)` di `peoplehub-af26`. Android è l'**owner** (account
Google di Andrea). La WebView è il **controller** (Firebase Auth anonima distinta), regista e
giocatore `host`. Ogni ospite ha la propria sessione Firebase anonima. Occorre abilitare l'accesso
anonimo nel progetto prima dell'uso reale. Non si trasferiscono credenziali tra app e pagina.

Questo documento specifica il formato sul filo. Nomi e codici sono case-sensitive. Tutti i campi
sono obbligatori, anche quelli con valore iniziale `null`. `T` è un Timestamp Firestore UTC,
`SERVER` il transform `serverTimestamp()`, `int` un intero, `?` ammette null, `[X]` una lista
ordinata, `map<K,V>` una mappa con chiavi stringa. Fanno eccezione i campi marcati
**opzionale**: la vecchia app crea G senza di essi, e un campo assente vale il default indicato. Nessun campo di sync, tombstone o documento
implicito nei percorsi temporanei qui sotto. Per le risposte permanenti vale anche
[lo schema personale](firestore-schema.md#gameanswersid).

## Identificatori e accesso

- Android genera `gameId` come UUID v4 minuscolo nuovo per partita. È anche il `sessionId`.
  Genera `code` con sei estrazioni uniformi e indipendenti via `SecureRandom` da
  `ABCDEFGHJKLMNPQRSTUVWXYZ23456789`. QR, condivisione e WebView aprono esattamente
  `https://peoplehub-af26.web.app/g/<codice>`, per esempio `https://peoplehub-af26.web.app/g/AB23XY`.
  Il web applica trim e maiuscole ASCII e accetta solo `^[A-HJ-NP-Z2-9]{6}$`.
- Dopo Auth, `get groupCodes/{code}` → `gameId`, poi listener sul documento `groupGames/{gameId}`.
  Verificare che il codice corrisponda. Nessun list delle due collezioni. Lookup negato o assente
  significa codice inesistente, scaduto o ritirato. Tenere distinto l'errore di rete. Una volta
  entrati restare sullo stesso `gameId`, anche se il codice verrà riutilizzato.
- `pid` è un ID di posto, stabile in tutta la partita. Il posto virtuale `host` si chiama
  `Andrea` e corrisponde a `controllerUid`. Per gli ospiti sono disponibili `p01`…`p19` in
  ordine numerico, assegnati in ordine di setup. Minimo 2, massimo 20 partecipanti incluso host.
  Il posto identifica anche due omonimi. Mostrare il numero in caso di omonimia.
- Sono pubblici solo alias di gioco scelti per la lobby, UID tecnici, configurazione e dati di
  gioco. Mai ID persona, profili, contatti, foto, genere della rubrica o collegamenti nei dati
  pubblici, nel QR o nel bridge. Il codice dà accesso alla lobby. La scelta del nome è fiduciaria.
  Informare che al reveal i partecipanti potranno vedere le risposte e che Andrea potrà salvarle.

## Creazione e documenti

### `users/{uid}/groupGameLinks/{gameId}` · solo app, uid Google dell'owner

Documento privato per ripresa, import e pulizia. Usare l'accesso diretto da `:core:data` dietro
interfaccia di dominio. Non passa dai listener di raccolte con filtro `deleted == false`.

| Campo | Tipo | Scrittura Android |
|---|---|---|
| `anchorAt` | T | SERVER alla preparazione, riferimento orario per le 24 ore |
| `code` | string | codice candidato, definitivo con la creazione pubblica |
| `expireAt` | T? | null in preparazione, poi copia della scadenza pubblica |
| `roundCount` | int | numero scelto, serve anche per cancellare senza letture |
| `stage` | string | `preparing` → `setup` → `active` → `importing` → `cleanup` |
| `personIds` | map<pid,string> | UUID delle sole persone collegate, aggiornato a ogni collegamento/import |
| `genders` | map<pid,string> | solo generi noti delle persone collegate, `male` o `female`, da setup o collegamento |
| `skipped` | [pid] | inizialmente vuoto, decisioni Salta all'import |
| `saved` | [pid] | inizialmente vuoto, aggiungere dopo conferma di salvataggio e proiezione |
| `holdUntil` | T? | opzionale, solo sulla partita da cui parte una rivincita: pulizia sospesa fino a questo istante (al massimo 15 min), tolto da `linkNext` o dal rilascio |
| `nextWrittenAt` | T? | opzionale, SERVER nella stessa transazione di `next`: la pulizia parte almeno 3 min dopo |
| `test` | bool | **opzionale**, true per una partita di prova (Android lo scrive alla preparazione) |
| `testBots` | int | **opzionale**, accanto a `test: true`, uguale a G.`testBots` (1…8); il recupero fallisce se i due non coincidono |

Mai `host` nelle mappe o nelle liste private. Associare ogni persona a un solo posto. Un posto
senza collegamento non ha chiave in `personIds`. Mappe e liste senza valori sono `{}` e `[]`.

### `groupCodes/{code}` e `groupGames/{gameId}`

Il codice contiene esattamente `{gameId: string, expireAt: T}`. Creato e rimosso insieme alla
radice dall'owner, immutabile. La radice, abbreviata **G**, ha i campi seguenti.

| Campo | Tipo | Valore iniziale e scrittore successivo |
|---|---|---|
| `ownerUid` | string | UID Google, fisso |
| `controllerUid` | string? | null, poi solo l'owner lo fissa all'UID anonimo del bridge |
| `code` | string | codice del link, fisso |
| `game` | string | una delle cinque chiavi della tabella mazzi, fissa |
| `roundCount` | int | 1…30, fisso, al massimo la quantità di carte ammesse |
| `spicy` | bool | default false, fisso |
| `spicyOnly` | bool | **opzionale**, assente = false, fisso; Android lo scrive solo se true. true implica `spicy` true: si pescano solo carte `spicy == true` |
| `openJoin` | bool | default true, fisso |
| `createdAt` | T | SERVER alla creazione, fisso |
| `expireAt` | T | `anchorAt + 24 h`, identico al codice, fisso |
| `phase` | string | `lobby`, poi il controller scrive la fase corrente |
| `phaseStartedAt` | T | SERVER alla creazione e a ogni transizione, invariato al bind |
| `round` | int | 0 in lobby, poi 1…roundCount, controller |
| `itemIds` | [string] | [] in lobby, il controller fissa la sequenza completa allo start |
| `optionCount` | int | 0 in lobby, il controller imposta il numero di opzioni a ogni nuova carta |
| `protagonistId` | pid? | null, il controller imposta il destinatario in guess |
| `guessStartedAt` | T? | null, il controller copia l'inizio di guess quando passa a reveal |
| `endRequested` | bool | false, diventa true se il controller termina manualmente |
| `voted` | [pid] | **opzionale**, assente = []. Solo il controller: in answer/guess i pid con un input confermato nella fase corrente, ordinati ASCII, al massimo 20. Ogni transizione lo rimette a []. Alla creazione assente o [] |
| `next` | map? | **opzionale**, assente = null. Rivincita: `{gameId: string, code: string}` della nuova partita, scritto una sola volta dall'owner in ended. Alla creazione assente o null |
| `testBots` | int | **opzionale**, assente = 0, 0…8, fisso, solo owner alla creazione; >0 = partita di prova |

Android attende la conferma server di ogni passo prima di passare al successivo.

1. Salvare il link privato in `preparing` e rileggere `anchorAt` risolto dal server.
2. In **un batch** creare G e codice con `set` e aggiornare il privato a `setup` con codice
   e scadenza. Le regole ammettono da 23 h 58 min a 24 h residue al commit. Se servono più di
   due minuti ripetere l'ancoraggio. Il codice è create-only, quindi una collisione respinge
   l'intero batch. Non serve leggere preventivamente un codice mancante. Su rifiuto, controllare
   lo stage dal server e riprovare con un nuovo codice, massimo cinque tentativi. Su esito
   incerto riconciliare prima il privato, senza duplicare la partita.
3. In **un secondo batch** creare `lobby/claims`, i posti predisposti e marcare `active`.
   Solo adesso mostrare QR e codice. I figli richiedono G già esistente. Se interrotti in
   `setup`, annullare la lobby incompleta e ripartire. In `preparing` non esiste ancora alcun
   dato pubblico confermato. Da `active` riprendere da G.

### `G/players/{pid}` e `G/lobby/claims`

- Un documento per ospite `{name: string, uid: string?}`. Alias di una riga, trim, 1…32
  caratteri, visualizzato sempre come testo. Owner crea i posti preparati sempre con
  `uid: null`, anche per una rivincita. Nessun documento per `host`. Ascoltare la collezione `players` sotto G per aggiornare la lobby.
- Singleton `lobby/claims` con il solo campo `byUid: map<uid,pid>`, creato dall'owner sempre come
  `{}`. È l'indice
  inverso degli ospiti entrati. In lobby un ospite anonimo legge G, claims e il posto in una
  transazione. Se già presente riprende il suo posto. Altrimenti aggiorna **solo** `uid` del posto
  libero col proprio UID e aggiunge **solo** `byUid[uid] = pid` nello stesso commit (FieldPath
  segmentato o mappa ricostruita in transazione). In caso di conflitto rileggere e riproporre i
  liberi. Un UID non può cambiare posto o occuparne due.
- Con `openJoin` anche “Non sono in lista” crea il primo documento **assente** fra p01 e p19
  con nome e UID già valorizzati, più la stessa modifica a claims. Mai sovrascrivere una
  prenotazione. Nascondere l'opzione a esaurimento. Con ingresso libero spento resta il reclamo
  dei nomi predisposti. Nessun ingresso, rilascio o cambio dopo la lobby.
- Partecipanti congelati alla partenza = `host` e valori di `byUid` ordinati per pid.
  Posti vuoti esclusi. Riconnettersi con la stessa sessione anonima persistente. Chi perde
  l'UID non può riprendersi un posto occupato. Un ritardatario senza posto vede partita avviata.

## Bridge WebView → Android

Android installa prima del caricamento una sola interfaccia `window.PeopleHubGroup` con questi
metodi `@JavascriptInterface` (parametri stringa in quest'ordine, ritorno `void`). Limitare
navigazione, frame e contenuti attivi all'origine HTTPS di Hosting, solo route attesa in primo
piano, niente contenuto misto o file locali. Togliere l'interfaccia alla distruzione. Verificare
sempre origine, partita attesa e sessione owner nell'app, inoltrare i callback al thread UI.

| Chiamata JS | Quando | Risposta Android |
|---|---|---|
| `onReady(gameId, uid)` | web ha risolto codice e Auth anonima, anche a ogni reload | controlla G e owner, aggiorna solo `controllerUid` se null, stesso UID è idempotente, UID diverso è errore |
| `onEnded(gameId)` | primo snapshot server confermato di ended, anche alla ripresa | verifica G, legge `results/final` dal server e prepara import, lascia finire il Wrapped |
| `close(gameId)` | tap Chiudi dopo le storie o uscita esplicita | chiude WebView e apre import se ended, altrimenti conserva la partita da riprendere |
| `rematch(gameId)` | tap “Gioca ancora con questo gruppo” in ended, solo regia | chiude la WebView, fa l'import se non già fatto (stesso flusso di close), poi apre il setup di gruppo precompilato con la stessa rosa e i personIds (vedi Rivincita) |

`rematch` è nuovo: il web mostra il bottone solo se `window.PeopleHubGroup.rematch` esiste, così
una vecchia app senza il metodo non lo vede.
Il browser normale non invoca il bridge. L'app apre la WebView con **Avvia** quando c'è almeno
un ospite (in una partita di prova anche con zero umani). Il web con bridge non reclama mai posti. Attende la conferma Firestore
`controllerUid === auth.currentUser.uid` prima di abilitare i comandi e avvia automaticamente se
ancora in lobby, con Avvia manuale per il retry. Niente query parameter per i privilegi. Il bind
è unico. Conservare Auth anche fra riaperture della WebView. A sessione host persa non trasferire
il controllo. I callback possono ripetersi e non sono una fonte di risultati. Il listener nativo
di G permette il recupero anche se si perde il callback finale.

## Mazzi e codici dei valori

Vite importa al build da `../feature/games/src/main/assets/games/` rispetto a `web/`, mediante
import espliciti o glob statico limitato alle cinque chiavi, `<game>.json` e `en/<game>.json`.
Nessuna copia mantenuta a mano. Replicare `DeckParser` e `DeckLocalization`. Primo ID valido
unico, ordine opzioni canonico, categoria, emoji e flag dall'italiano. Browser con lingua primaria
`it` usa IT, gli altri EN. Sovrapporre solo testi per ID, fallback IT per carta mancante, illeggibile
o con diverso numero di opzioni. Escludere `spicy == true` salvo consenso dell'host, campo assente
equivale a false. Con `G.spicyOnly` true tenere solo le carte `spicy == true`. Il numero di carte
piccanti per mazzo può essere qualsiasi, anche zero. All'avvio il web mescola senza reinserimento (Fisher–Yates), prende
`roundCount` ID distinti e salva `itemIds`. Bloccare l'avvio se le carte ammesse sono meno di
`roundCount`, anche con `spicyOnly`. Se un client non
conosce una carta chiedere di aggiornare, mai sostituirla con un'altra.

Risposta su di sé e previsione sul protagonista usano la **stessa stringa**. La previsione
ripropone le stesse scelte con il titolo “Cosa ha risposto {nome}?” nella lingua locale.
L'uguaglianza esatta è `match`, i casi indicati sono `close`, ogni altro tentativo è `miss`.

| game · lista | Materiale mostrato | Codici e optionCount | close |
|---|---|---|---|
| `questo_quello` · pairs | a.label e b.label con emoji | `a`, `b` · 2 | mai |
| `indizi` · cards | prompt e options | indice decimale zero-based `"0"`…`"4"` entro options.length · 3…5 | mai |
| `regali` · gifts | title, emoji, swipe destra/sinistra/su o pulsanti | `yes`, `no`, `maybe` rispettivamente · 3 | solo uno dei due è maybe |
| `priorita` · cards | prompt e options, due tap ordinati distinti | due indici validi come Indizi separati da virgola senza spazi, es. `2,0` · 3…5 | prima uguale, seconda diversa |
| `piu_meno` · cards | testo neutro della carta (`forMale` / `forFemale`, identici), emoji | scala `meno`, `indiff`, `piu` · 3 | distanza 1 sulla scala |

Più/Meno mostra il testo della carta così com'è (le carte del mazzo sono già frasi neutre con
`forMale == forFemale`), senza wrapper su `trait` (che serve solo per i fatti salvati). La UI
affianca la domanda “Ne vorresti di più o di meno?” / “Would you like more or less?” (e in
previsione “Cosa ha risposto {nome}?” / “What did {nome} answer?”) e la scala Meno / Indifferente
/ Più (Less / Indifferent / More), come nel gioco su un telefono. Tutti e cinque i mazzi così
presentati sono neutri. L'app mantiene il genere noto nei link privati. Il web chiederà una
preferenza di formulazione solo davanti a una variante che realmente la richieda, localmente
senza trasmetterla. Album e 36 domande sono esclusi.

## Macchina a stati e sincronizzazione

`phase` è l'unico stato, senza un secondo campo status. Ogni mutazione della regia è una
transazione del controller che rilegge G, confronta `(round, phase, phaseStartedAt)` con il
passo atteso e scrive i soli cambi indicati più `phaseStartedAt = SERVER` e `voted = []`.
Ignorare doppi tap, comandi obsoleti e snapshot locali in attesa di commit. Mantenere i Timestamp originali
quando si copiano, senza arrotondarli. La carta corrente è `itemIds[round - 1]`. Nei percorsi
`n` è la rappresentazione decimale di round senza zeri iniziali, da `1` a `30`.

Nessuna fase ha una durata e non c'è countdown a schermo. Si avanza da soli solo quando tutti
hanno votato, altrimenti con Avanti della regia.

| Da | Evento e transizione |
|---|---|
| lobby | Avvia rilegge anche claims in transazione, richiede almeno un ospite, fissa itemIds, apre answer 1 |
| answer | automatico quando tutti i partecipanti hanno risposto, oppure Avanti forzato → guess con protagonista scelto tra i rispondenti. Se nessuno ha risposto → reveal senza protagonista |
| guess | automatico quando tutti tranne il protagonista hanno inviato, oppure Avanti forzato → reveal. Copiare il precedente phaseStartedAt in guessStartedAt |
| reveal | pubblicare prima il riepilogo. **Solo Avanti** della regia: se ultimo round → ended, altrimenti se round multiplo di 3 → leaderboard, altrimenti → answer successivo |
| leaderboard | **solo Avanti** della regia → answer successivo |
| ended | terminale. Podio dal terzo al primo disponibile, poi storie Wrapped locali a tap. Unica scrittura ammessa: `next` dall'owner |

- Avanti forzato in answer o guess serve per chi si è disconnesso. La UI della regia chiede
  conferma elencando chi manca (“Mancano: X, Y. Vai avanti lo stesso?”). Gli ospiti vedono solo
  chi ha votato e chi manca, mai i valori, tramite `G.voted`. In reveal e leaderboard la regia ha
  un Avanti grande, gli ospiti leggono “Aspetta che Andrea vada avanti”.
- Entrare in answer incrementa `round` di uno, imposta `optionCount` dalla carta e azzera a
  null entrambi `protagonistId` e `guessStartedAt`. Solo l'ingresso in guess assegna
  `protagonistId`. Conservare i valori attraverso reveal, leaderboard ed ended.
- **Salta** chiude subito la carta. In answer andare direttamente a reveal con entrambi i campi
  null, in guess anticipare reveal conservando i tentativi ricevuti. In reveal e leaderboard
  equivale ad Avanti. **Termina** in answer o guess fa come Salta e imposta `endRequested = true`
  nello stesso commit. In reveal pubblicare il riepilogo e, se richiesto, passare subito a ended.
  Termina in reveal o leaderboard conclude con `endRequested = true`. In lobby l'annullamento
  spetta all'owner con cancellazione diretta. Chiudi da solo non termina la partita.
- Nessuna deadline di fase. Le regole limitano gli invii solo con `expireAt` (24 h), oltre
  a fase e round correnti. Il riferimento orario resta `request.time`.
- Solo il controller ascolta gli input dell'intera fase e pubblica in `G.voted` chi ha inviato,
  con una transazione che verifica la fase corrente e cambia solo `voted`. Al completamento
  anticipa subito la transizione. Chiudendo answer o guess, automaticamente o con Avanti,
  leggere in transazione i singoli documenti input di tutti i partecipanti, anche i mancanti,
  prima di aggiornare G. Così un arrivo concorrente causa un retry e il reveal non parte mai
  prima che i voti confermati siano registrati. In reveal gli input sono congelati. Rileggere dal server
  entrambe le collezioni del round prima di calcolare il riepilogo. Una rete lenta non deve
  perdere l'ultimo voto confermato.
- Se il controller si sospende la fase non cambia da sola e i voti restano ammessi fino a
  `expireAt`. Alla ripresa rileggere G, claims, giocatori e riepiloghi già pubblicati con get
  puntuali, completare un eventuale reveal interrotto e, se in answer o guess tutti hanno già
  votato, avanzare una sola volta. Allo scadere di G interrompere tutto.

### Input privati fino al reveal

| Percorso | Documento esatto | Chi crea e quando |
|---|---|---|
| `G/rounds/{n}/answers/{pid}` | `{value: string, at: T}` | ogni partecipante per sé in answer, at = SERVER |
| `G/rounds/{n}/guesses/{pid}` | `{value: string, at: T}` | ogni partecipante tranne il protagonista per sé in guess, at = SERVER |

Un solo create per percorso, nessuna modifica. Un voto mancante è l'assenza del documento. Si può
indovinare anche senza risposta personale. Il destinatario è implicito nel round. Ogni client
può rileggere il proprio invio per recuperare lo stato dopo un errore di rete. Il controller
può leggere tutti gli input grezzi per gestire conteggi e punteggio. È un client fidato, quindi
la regia tecnicamente vede le risposte prima del reveal. La UI host le nasconde fino al reveal.
Gli altri ospiti vedono i valori altrui solo via riepilogo pubblicato. L'owner può elencare
gli input grezzi solo in ended per la pulizia.

### Rotazione, punteggi e riepilogo `G/rounds/{n}`

Scegliere fra quanti hanno risposto, incluso host, chi è stato protagonista meno volte nei
riepiloghi precedenti. A parità preferire chi lo è stato meno di recente (mai = round 0), poi
il primo nell'ordine circolare della rosa `[host, p01, …]` a partire dall'indice
`(n - 1) % N`, saltando i posti vuoti. N è il numero di partecipanti. Con tutti presenti la
differenza fra i conteggi resta al massimo uno. Una carta senza protagonista non conta come turno.

Il controller crea **una volta in reveal**, con scrittura separata prima di lasciare la fase,
il documento seguente. I documenti di input possono esistere prima del documento padre.

| Campo | Tipo e contenuto |
|---|---|
| `itemId` | string, ID canonico della carta |
| `protagonistId` | pid? copiato da G |
| `answers` | map<pid,{value: string, at: T}> degli input ricevuti |
| `guesses` | map<pid,{value: string, at: T, elapsedMs: int, outcome: string}> per indovino che ha inviato |
| `scores` | map<pid,{delta: int, total: int, streak: int}> per tutta la rosa, anche chi ha zero |

- Iniziare da total e streak zero. `elapsedMs = max(0, floor((at - guessStartedAt) in ms))`,
  senza tetto: serve solo al premio fastest. Calcolare l'esito contro
  `answers[protagonistId].value`. Definire peso w = 1 per match, 0,5 per close e 0 per miss o
  mancato invio. Per chi indovina, nuovo streak = precedente + 1 su match, altrimenti 0.
  Nessun bonus velocità. Delta = `floor(w * 1000) + 100 * min(5, max(0, streak - 1))`.
  Un mancato invio dà zero. Un match dopo un altro match vale 1100, un close vale 500.
- Il protagonista conserva la streak e riceve `floor(1000 * somma(w) / (N - 1))`.
  Senza protagonista tutti conservano la streak e ricevono zero. Per tutti
  `total = totalPrecedente + delta`. Ordinare per total decrescente, poi per pid ASCII crescente.
  Rango univoco da 1. Confrontare con l'ultimo turno per animare gli spostamenti.
- I partecipanti ascoltano il documento del round solo dall'ingresso in reveal. Se manca ancora,
  attendere. Mostrare risposta del protagonista se disponibile, esiti e distribuzione dei
  `value` su tutte le risposte ricevute, escludendo gli assenti. Il reveal mostra in alto la
  risposta vera del protagonista (nome, testo ed emoji della scelta), poi una riga per ogni altro
  giocatore con nome, scelta votata in testo, esito (giusto ✓ verde, quasi ≈ ambra, sbagliato ✗
  rosso, non ha votato grigio) e punti presi, poi la distribuzione con i nomi di chi ha scelto
  cosa. Priorità si legge “1° X, 2° Y”. Per Priorità contare la coppia
  ordinata intera. Percentuali arrotondate all'intero più vicino, metà verso l'alto. Con zero
  risposte mostrare stato vuoto.

## Chiusura e documento finale `G/results/final`

Il controller ricostruisce dai riepiloghi 1…round e dai nomi la seguente istantanea completa.
**Una sola transazione** crea `results/final` e aggiorna G a `ended` con
`phaseStartedAt = SERVER`. Non anticipare l'evento bridge. Solo owner e partecipanti leggono
il finale, con get dopo ended. Tutti caricano subito il finale in memoria, così possono
completare le storie anche dopo la pulizia. Un reload dopo la cancellazione non può recuperarle.

| Campo | Tipo | Contenuto |
|---|---|---|
| `game` | string | copia di G.game |
| `endedAt` | T | SERVER nello stesso commit di ended |
| `players` | map<pid,Player> | tutta la rosa, compreso host, esclusi i posti vuoti |
| `awards` | map | esattamente `{contrarian: pid?, predictable: pid?, mysterious: pid?, fastest: pid?}` |
| `categories` | [Category] | una per categoria incontrata, in ordine di prima comparsa |

Ogni **Player** ha esattamente i campi seguenti.

| Campo | Tipo | Significato |
|---|---|---|
| `name` | string | alias, Andrea per host |
| `points`, `rank` | int ciascuno | total finale e posizione |
| `knownBy`, `knows`, `twin` | pid? ciascuno | chi mi conosce meglio, chi conosco meglio, anima gemella |
| `answers` | [Answer] | tutte e sole le risposte su di sé, in ordine di round, anche senza indovinello. Lista vuota ammessa |

Ogni **Answer** ha esattamente `{round: int, itemId: string, real: string, at: T, guess: string?, outcome: string?}`.
`real` e `at` sono value e timestamp della propria risposta. Solo se questo giocatore era
protagonista e `guesses.host` esiste, copiare il suo value in `guess` e il suo outcome in
`outcome`, inclusi `close` e `miss`. Altrimenti entrambi null. Mai imputare un timeout come
tentativo di Andrea. Per host sono sempre null. Esempio per p02, con T indicativo in formato ISO
solo in questa illustrazione.

```json
{
  "name": "Lollo", "points": 1000, "rank": 2,
  "knownBy": "host", "knows": null, "twin": "host",
  "answers": [
    {"round": 1, "itemId": "qq-001", "real": "a", "at": "2026-12-12T20:01:05Z", "guess": "a", "outcome": "match"},
    {"round": 2, "itemId": "qq-003", "real": "b", "at": "2026-12-12T20:01:40Z", "guess": null, "outcome": null}
  ]
}
```

Ogni **Category** è `{category: string, answers: int, guesses: int, matches: int, close: int, misses: int}`.
Usare la categoria italiana del mazzo per le statistiche, anche per Regali. Contare risposte,
tentativi effettivi e relativi esiti, senza timeout. Tradurre le etichette solo nella UI.

### Wrapped

Calcolo del controller, stessi dati per tutte le lingue. Nei confronti fra persone escludere
sé stessi. A parità di metrica vince il pid ASCII minore. Se mancano dati idonei il premio
è null e la pagina può essere omessa.

- `knownBy` massimizza la somma dei pesi dei tentativi ricevuti da un altro, `knows` quella
  dei tentativi fatti verso un altro. Richiedere somma positiva. `twin` massimizza il numero
  positivo di risposte identiche nelle carte risposte da entrambi.
- `contrarian` massimizza il numero positivo di volte in cui la frequenza della propria scelta
  è strettamente inferiore alla frequenza della moda del round.
- `predictable` e `mysterious` massimizzano e minimizzano rispettivamente il peso medio dei
  tentativi realmente ricevuti come protagonista, almeno uno. Se tutti hanno la stessa media
  mostrare solo predictable e mettere mysterious a null.
- `fastest` minimizza la media degli elapsedMs dei propri tentativi match, almeno uno.
  I quattro premi sono visibili a tutti insieme alle statistiche di categoria.

## Import in Android

Solo l'owner salva. In `ended` leggere G, link privato e **solo** `G/results/final` come fonte
dei risultati. Il controller è responsabile di composizione, punteggi e premi. Le regole
controllano autore, fase, rosa e struttura esterna di riepilogo e finale. I client devono
validare anche i valori interni. Controllare gioco, posti, ID di carta contro
`G.itemIds[round-1]`, unicità dei round per persona, codici ammessi e coerenza di guess ed
esito. Con carta sconosciuta o dati incoerenti mostrare l'errore e consentire la ripresa prima
della scadenza. Nessun testo libero del web entra direttamente in interessi o note.

Passare a `importing`, ignorare sempre host, processare i pid non ancora salvati o saltati.
Per un collegamento assente o una persona eliminata proporre **Importa come nuova persona**,
**Collega a una persona esistente** o **Salta**. Confermare la decisione nel link prima delle
risposte. Per l'import creare la persona con nuovo UUID e salvare il collegamento nello stesso
batch per evitarne la duplicazione. Lo skip è per giocatore. Per un posto collegato senza
risposte basta marcarlo salvato.

Per ogni Answer creare un `users/{uid}/gameAnswers/{id}` con i campi di sync consueti e
`mode = "group"`, `personId = personIds[pid]`, `sessionId = gameId`, `game = G.game`.
Copiare `itemId`, `real`, `guess`, `outcome`, convertire `at` in epoch millis troncati.
L'ID è il risultato in minuscolo di
`UUID.nameUUIDFromBytes("$gameId/$personId/$itemId".toByteArray(UTF_8)).toString()`.
Il terzo componente distingue le carte e il secondo evita collisioni fra persone nella
stessa sessione. Gli ID delle partite su un solo telefono restano invariati.

Ricostruire `category`, `prompt` e `fact` dalla **carta italiana canonica**. I segnaposto
nella tabella indicano i testi del mazzo. Riprodurre `GameRules`, `PortraitRules` e
`GameFact.saved`.

| Gioco | category | prompt | fact |
|---|---|---|---|
| questo_quello | category | `{a.label} o {b.label}?` | `{scelta} più di {altra}` |
| indizi | category | prompt | `{subject}: {opzione}` |
| priorita | category | prompt | `{subject}: {prima} → {seconda}` |
| regali | `Regali` | title | `Sì: {title}` o `No: {title}`, null per maybe |
| piu_meno | `Partner · {category}` se `spicy` o `Romanticismo`, altrimenti `Più o meno · {category}` | testo neutro della carta (`forMale`) | `Più: {trait}` o `Meno: {trait}`, null per indiff |

Una risposta di gruppo con real non null **registra** la carta in GameHistory anche senza
guess o outcome. Aggiornare `interests` tramite GameProjection sulla storia completa, includendo
le nuove risposte. Marcare `saved` solo dopo conferma. Un retry usa gli stessi ID. Mai scrivere
una riga per risposta mancante, per uno slot non entrato o per Andrea.

## Rivincita

1. In ended la regia mostra “Gioca ancora con questo gruppo” e chiama `rematch(gameId)`. Lo
   stesso bottone c'è nel riepilogo/import Android dopo una partita.
2. Android chiude la WebView, completa l'import se non già fatto, poi apre il setup di gruppo
   precompilato con la stessa rosa finale e i `personIds`. Andrea sceglie gioco, round e piccanti
   (Off / Incluse / Solo piccanti, cioè `spicy` e `spicyOnly`).
3. Android crea la nuova G col flusso normale (codice nuovo, passi 1 e 2): `players/{pid} =
   {name, uid: null}` con **gli stessi pid e nomi** degli ospiti della rosa finale, `lobby/claims =
   {byUid: {}}`. Nessun posto pre-reclamato: le regole ammettono dall'owner solo posti liberi e
   claims vuoto. `spicyOnly` si scrive solo se true. Poi la solita lobby nativa con QR e “Avvia”
   manuale di Andrea.
4. Poi Android aggiorna la vecchia G con `linkNext`, cioè `next = {gameId, code}`: solo owner,
   solo in ended, una volta, nessun altro campo nello stesso update. Se la scrittura fallisce
   Android la ritenta; se resta impossibile mostra il codice nuovo da dettare agli ospiti, che
   lo inseriscono a mano (in quel caso niente ripresa automatica del posto). La WebView regia
   della nuova partita la apre Android (stesso UID anonimo del controller, bind come sempre).
5. Gli ospiti restano in ascolto della vecchia G anche in ended, solo per `next`, e ignorano in
   silenzio errori e cancellazione successivi. In ended leggono “Se Andrea avvia un'altra partita
   entri in automatico”. Quando arriva `next`: sul podio passano subito a `/g/<code>`, durante le
   storie Wrapped vedono un banner fisso “Nuova partita pronta · Entra” che non le interrompe.
6. Ripresa del posto lato web: quando vede `next`, il client dell'ospite salva in `localStorage`
   (chiave `peoplehub.rematchSeat.<code nuovo>`, valore `{seat, at}`) il pid che aveva nella
   vecchia G, solo se è uno fra `p01`…`p19`. Aprendo la nuova lobby, alla prima lettura confermata
   dei posti legge e cancella la voce (ignorata se più vecchia di 24 h o non valida): se quel pid
   esiste ed è libero (`uid == null`) lo reclama in automatico con la normale transazione di
   claim; se è occupato, assente o il claim fallisce mostra la scelta normale dei nomi, senza
   avvisi. La stessa Auth anonima non è richiesta: il posto si riprende per pid, non per UID.

## Pulizia, scadenza e ripresa

La cancellazione è fisica. A import completato, dopo l'uscita dell'host dal Wrapped, passare
a `cleanup`. Per permettere agli ospiti di caricare il finale attendere almeno 60 s da
`endedAt` prima di cancellarlo, senza bloccare la UI. Solo per la partita sorgente di una
rivincita (quella su cui è stato scritto `next`) la pulizia resta in pausa fino a 15 minuti dalla
scrittura di `next`, così gli ospiti ancora nelle storie lo vedono; al riavvio si riprende come
le altre. Le partite senza rivincita non hanno questa pausa. Al riavvio controllare i link privati
rimasti e riprendere operazioni interrotte. Per una lobby annullata passare direttamente al
passo 2, senza finale.

1. Con G ancora presente, per ogni round da 1 a G.round elencare sotto quel round `answers` e
   `guesses` come owner in ended, poi eliminare i documenti trovati e il riepilogo in un batch
   per round. Eliminare un padre da solo lascia le sottocollezioni.
2. In un ultimo batch eliminare i 19 possibili `players`, `lobby/claims`, `results/final` se
   applicabile, codice, G e link privato. Codice e G devono sparire insieme. In caso di errore
   ritentare dal link, senza rieseguire import già confermati.
3. Da `request.time >= expireAt` le regole vietano qualsiasi lettura pubblica, anche all'owner.
   Niente nuove risposte o avanzamenti. La scadenza non cancella fisicamente i dati. Se
   l'app torna dopo la scadenza, avvisare per eventuali risultati non importati e usare
   il link privato per cancellare **senza leggere**. Per n da 1 a roundCount eliminare un batch
   per round con entrambi i percorsi input per ciascuno dei 20 pid possibili e il riepilogo,
   anche se assenti. Poi eseguire il passo 2 includendo il finale. Nessuna dipendenza da TTL
   o funzioni server. Se l'owner non riapre l'app, i dati scaduti restano inaccessibili ai client
   e il codice resta occupato fino alla pulizia.

## Partita di prova

Andrea dalla regia Android avvia una partita di prova scegliendo il gioco. L'owner crea posti bot
`p01..p{testBots}` con `uid: null`, nomi "Bot Ada", "Bot Bruno", "Bot Carla", "Bot Dario",
"Bot Elena", "Bot Fabio", "Bot Gaia", "Bot Ugo" in quest'ordine, `openJoin: true`, nessun
`personIds`. Il tester vero entra da un altro dispositivo come ospite web con "Non sono in lista"
e prende il primo posto libero.

I bot girano nel controller web (WebView regia, solo con bridge). Ogni bot è una app Firebase
separata con Auth anonima propria (persistita in IndexedDB), reclama il posto con la normale
transazione di claim e risponde o indovina con la normale creazione dei documenti input, dopo un
ritardo casuale (`web/src/live/bots.ts`): risposta 1,5-6 s, previsione 2-8 s, circa 1 su 8 lento 10-15 s. Un solo input per
fase. Nella previsione metà delle volte copia la risposta vera del protagonista, letta dal controller. Il bot protagonista non indovina.
I bot non premono mai Avanti né rivelano.

- Il controller in modalità test avvia da solo la lobby solo quando ogni posto bot `p01..pN` ha un
  `uid` **e** almeno un posto non bot ha un `uid` (il tester umano è entrato). Con i soli bot resta in
  lobby, così un tester che scansiona il QR in ritardo può ancora reclamare un posto (il claim è
  ammesso solo in lobby). Per giocare con 0 umani si preme Avvia: Android lo lascia premere per aprire
  la regia e l'Avvia della WebView è attivo appena un bot è seduto.
- Un bot che non riesce a sedersi in lobby (rete, posto preso da un altro uid: `claim` diverso dal
  suo posto conta come errore) riprova con attese 1, 2, 4, 8 s e poi ogni 15 s, senza limite finché
  la regia è aperta. Un voto riprova 3 volte; se fallisce ancora, il prossimo aggiornamento di G
  nella stessa fase lo rimette in coda (resta un solo input per fase). Ogni errore va in
  `console.warn('[bot]', pid, error)`.
- Gli ospiti senza bridge in una lobby di prova non vedono i posti bot ancora liberi nell'elenco nomi.
- UI: pillola TEST piccola in cima alla pagina, nel flusso e sotto il safe area, e tag "bot" accanto ai
  nomi dei bot.
- Nessuna modifica alle regole di gioco: i bot sono normali ospiti anonimi.
- Nessun import: Android lo salta con `test: true`, niente in `gameAnswers` né `people`.
- Pulizia come le sessioni normali.
- Rivincita: l'owner porta `testBots` nella nuova G e i bot reclamano di nuovo i loro posti.

## Verifica locale

Dalla radice con Node 22, Java 25 (firebase-tools recente rifiuta le versioni precedenti; la CI usa temurin 25) e Firebase CLI. L'emulatore usa la porta 8188 e un progetto demo.

```sh
npm ci --prefix web
npm ci --prefix firestore-tests
npm --prefix web run typecheck
npm --prefix web run lint
npm --prefix web run test
npm --prefix web run build
firebase emulators:exec --only firestore --project demo-peoplehub 'npm --prefix firestore-tests test && npm --prefix web run test:emulator'
```

## Deploy manuale

Non c'è deploy automatico da CI (servirebbero segreti Firebase nel repository). Dopo il build
della webapp, pubblicare Hosting e regole Firestore manualmente dalla radice con:

```sh
npm --prefix web run build
firebase deploy --only hosting,firestore:rules
```

Ripetere build e deploy manuale anche ogni volta che cambiano i mazzi in
`feature/games/src/main/assets/games/`, perché Vite li incorpora al momento del build web.
