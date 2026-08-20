# TheDrop — esperienza e sistema visuale

## Principio guida: gestuale, fisico, diretto, performativo (18 agosto 2026)

TheDrop passa da un'interfaccia fatta di menu, pulsanti e piccoli controlli a
un'interfaccia dove swipe, drag, pressione prolungata e movimento del dito sono
il modo primario di lavorare. Ogni scelta di UI, da qui in avanti, si misura su
una domanda sola:

> Qual è il modo più naturale e veloce con cui l'utente capisce cosa sta
> modificando e interviene direttamente su quell'elemento?

Due vincoli tengono questo principio in equilibrio, perché "gestuale" non
diventi "nascosto":

- **Meno elementi permanenti, controlli più grandi quando servono.** Lo schermo
  di default mostra il minimo indispensabile; un gesto rivela un controllo, e
  quel controllo — quando appare — è grande e preciso, mai un pannellino
  difficile da toccare con precisione.
- **Le gesture velocizzano, non rendono misterioso.** Ogni interazione gestuale
  deve avere un equivalente scopribile (un'etichetta, un'affordance visiva, uno
  stato che si vede) — mai un segreto che solo chi ha letto un changelog conosce.

L'identità brutalist, urban, hardcore resta forte — ma l'estetica **supporta**
l'interazione, non la ostacola. Il testo è un elemento visivo e comunicativo,
non un riempitivo: se una scritta non fa un lavoro preciso (identità, stato,
azione), non è sullo schermo.

## Architettura dell'esperienza

### 1. Start / Import

La prima schermata non è una selezione tecnica della camera. Mostra una sola azione dominante, **IMPORT MEDIA**. Lo stesso document picker accetta foto e video e il tipo viene rilevato automaticamente. Non mostra pulsanti PHOTO/VIDEO duplicati, icona decorativa, body copy descrittiva o camera live.

La home è un poster mobile: fotografia post-industriale originale in bianco e nero,
griglia esposta, parola `IMPORT` usata come architettura e un solo verde acido come
segnale. Il fondo può avere un drift lento di scala/posizione; deve restare statico
quando le animazioni di sistema sono ridotte e non deve richiedere rete.

**Correzione (18 agosto 2026)**: una prima iterazione aveva accumulato troppo
testo — una seconda tagline esplicativa, un elenco "cosa farai dopo" (02/03/04),
uno stamp "PROTOTYPE". Rimosso tutto: resta una sola tagline, il testo fantasma
di sfondo non ripete una parola già in scena (usa l'indice `00` già presente in
header, non `DROP`). Ogni scritta deve giustificare la propria presenza da sola;
"potrebbe essere utile saperlo" non è una giustificazione sufficiente.

Il media importato deve aprirsi direttamente nell'editor. Informazioni come tipo, durata, dimensioni e audio vengono lette automaticamente e mostrate come micro-dati tecnici, non come dialog preliminari.

### 2. Editor

L'editor ha cinque zone stabili:

1. canvas/preview che rispetta il rapporto dell'input;
2. transport con play, pausa, posizione e durata;
3. stack dei filtri attivi, ordinabile;
4. Drop Curve compatta sempre riconoscibile;
5. azione EXPORT e accesso alla coda.

Il primo livello mostra preset, intensità globale e curva. Toccando un filtro si apre il secondo livello con parametri specifici. Un terzo livello, separato e dichiaratamente avanzato, può esporre seed, target di modulazione, detection threshold o controlli tecnici.

In Play il tempo va sempre in loop: raggiunta la fine riparte da zero senza fermarsi,
finché l'utente non preme esplicitamente Pausa. Bloccarsi da soli a fine contenuto
rompe l'uso performativo dell'editor (vedere l'effetto ripetersi è parte del lavoro
di rifinitura di un loop/drop). Questo loop continuo è la ragione tecnica per cui
`docs/01` può dire che "la performance è il prodotto esperienziale": il tempo passato
a manipolare curve e filtri mentre l'effetto si ripete è già valore, indipendentemente
da quando (o se) l'utente decide di esportare.

Ogni azione che modifica lo stack — parametri, curve, movimento registrato, ordine
dei layer — è non distruttiva: undo/redo sono un requisito MVP (`docs/01`, "Sessione
e attenzione"), non un rifinimento rimandabile. Una performance o una registrazione
di movimento devono poter essere rifatte senza conseguenze.

Il canvas/preview è ridimensionabile: una pressione lunga permette di rimpicciolirlo
per liberare spazio ai controlli sotto, senza perdere il rapporto d'aspetto
dell'input. Sotto carico (troppi filtri/layer attivi insieme) la preview riduce
automaticamente qualità o frequenza, con un avviso visibile che indica che è
temporaneo e serve solo a mantenere fluidità in editing — mai a cambiare
comportamento creativo, e mai a toccare l'export, che resta sempre alla pipeline
completa.

### 3. Drop Curve

La curva è un envelope normalizzato nel tempo:

- asse X: posizione nel contenuto, da 0 a 100%;
- asse Y: moltiplicatore di energia/velocità;
- punti trascinabili con aggiunta, rimozione e reset;
- fascia `FILTERS OFF` sotto soglia, senza modificare lo stack attivo;
- dominio prototipo `0–6×` con maggiore precisione visuale tra `0–1×`;
- playhead sincronizzato alla preview;
- preset Flat, Build, Drop, Pulse e Chaos;
- snapping opzionale, inizialmente sul tempo e in futuro sui beat.

Durante il drag il canvas può aggiornarsi a qualità ridotta. Al rilascio viene calcolato uno stato stabile. Il controllo deve essere comprensibile come “energia nel tempo”, non come un grafico matematico astratto.

La curva compatta resta sempre riconoscibile. `EXPAND` e la pressione lunga aprono
una vista di precisione più alta con `+ POINT`, selezione, `DELETE`, `RESET` e
ritorno esplicito all'editor. Il doppio tap nella vista espansa aggiunge un punto;
gli estremi non sono eliminabili.

### 4. Libreria effetti e target

La libreria effetti non è più una griglia sempre visibile: si richiama da un
**bottone/affordance visibile** — l'ingresso primario, non una gesture nascosta
(corretto il 18 agosto 2026: uno swipe dal bordo sinistro avrebbe conflitto
con lo swipe orizzontale di cambio layer nella stessa zona del canvas, ed è
comunque contro `docs/04`, "gesture mai senza backup visibile"). Non deve
comparire come un menu qualunque — deve sembrare fisicamente collegata
all'editor: all'apertura il pannello può trascinare o comprimere leggermente
il canvas, un'interazione fisica coerente con l'estetica dell'app, non un
overlay che appare e basta. Un gesto di swipe come acceleratore *secondario*,
in aggiunta al bottone, resta possibile in futuro — non è un requisito ora.
Scegliere un filtro da qui lo aggiunge alla composizione come nuovo layer (sotto).

`Glyph Field` trasforma una regione in `01`, HEX, lettere o ASCII e permette di
configurare dimensione, alfabeto, colore, contrasto, opacità, movimento e ROI.
`Signal Target` introduce un anchor tecnico mobile. I target sono memorizzati in
coordinate normalizzate rispetto al media, non al contenitore letterboxed.

La modalità `TARGET` permette il posizionamento statico anche mentre la preview è
in Play.

### 4bis. Layer (11 agosto 2026, navigazione rivista 18 agosto 2026, curva di
layer rimossa 18 agosto 2026 sera)

Lo stack di filtri non è una lista piatta con un solo "vincitore" visivo. Sotto
la Drop Curve compatta, che diventa la curva **master** (energia/velocità
globale), ogni **layer** è un contenitore strutturale: un piccolo stack
ordinato di filtri, un nome/indice — **senza una propria curva o stato
temporale**. L'energia effettiva di un filtro è il prodotto tra curva master e
la curva propria del filtro (4ter), non più mediata da un livello layer: nel
caso più comune, un layer con un solo filtro, una curva di layer avrebbe fatto
lo stesso lavoro della curva del filtro con un'interfaccia diversa — ridondanza,
non potenza. Se in futuro servirà animare un gruppo di filtri come unità, sarà
un concetto nuovo esplicito ("group modulation"), non un ripescaggio di questo.
I layer si compongono in ordine, non si escludono a vicenda: più layer, più
applicazioni simultanee, mai un solo filtro attivo per forza. Ogni layer
mantiene il proprio stack di filtri, ciascuno con i propri parametri, la
propria curva e l'eventuale animazione registrata (4quater) indipendentemente
dagli altri; si torna su qualsiasi layer in qualsiasi momento per modificarlo,
duplicarlo o eliminarlo.

Due modalità di navigazione, non una lista verticale sempre espansa:

- **Editing (default)**: un layer alla volta occupa la scena, a piena
  dimensione. **Swipe orizzontale sinistra/destra cambia il layer attivo** —
  la navigazione primaria, pensata per restare dentro il flusso mentre si
  lavora su un solo layer per volta.
- **Overview**: una vista compatta mostra tutti i layer come card sovrapposte
  (un mazzo), leggibile a colpo d'occhio — quale layer si sta modificando, cosa
  sta sopra e cosa sotto. Da qui: selezionare un layer, spostarlo sopra/sotto
  gli altri, duplicarlo, eliminarlo. Swipe su una card in overview rivela azioni
  contestuali (Duplica, Elimina) invece di aprire un menu.

### 4ter. Controlli per-filtro: espandono come la curva

Ogni filtro è un oggetto indipendente — intensità propria, curva propria,
parametri propri, eventualmente un'animazione propria. Tap su un filtro lo
**seleziona**; pressione prolungata apre i suoi controlli. L'apertura non è un
bottom sheet che scorre dal basso: **l'elemento selezionato si espande
direttamente nell'interfaccia**, quasi a tutto schermo, diventando
temporaneamente protagonista — la stessa logica visiva per la curva (master,
di layer o di filtro), per i parametri del filtro, e per la traccia di
movimento registrato (4quater). **Un solo linguaggio di espansione, sempre
identico**: nessuna delle tre curve (master/layer/filtro) può avere una
variante più povera delle altre — stessa vista a piena precisione con
`+ POINT`/selezione/`DELETE`/`RESET`, mai un semplice accordion che mostra o
nasconde una vista compatta al posto di aprire davvero il controllo.

La card espansa di un filtro mostra, in ordine: una mini-preview grande e
prominente — non un dettaglio in fondo a una lista di parametri — che fa
vedere cosa fa quel filtro con i parametri correnti, aggiornata dal vivo
mentre si trascina uno slider; i parametri modificabili; un ingresso
esplicito, se il filtro lo supporta, alla modalità `TARGET` e alla
registrazione movimento (4quater). Dove possibile la preview usa il media
importato dal progetto reale, non una foto generica scollegata da cosa
l'utente sta effettivamente montando — e per i filtri che dipendono dalla
posa, la posa va calcolata almeno una volta sul frame di preview: una preview
che non cambia mai, indipendentemente dai parametri, comunica "il filtro non
funziona", non "questo filtro ha bisogno di un corpo in scena".

### 4quater. Registrare il movimento di un filtro

Un filtro `PositionableFilter` non deve restare statico. Attivando la modalità
di registrazione su un filtro, compare una barra temporale che rappresenta la
durata del contenuto e avanza durante la registrazione — stessa logica di loop
e sequencer nella produzione musicale. Mentre la barra avanza, l'utente trascina
il filtro sull'immagine con il dito; l'app campiona posizione e timestamp in
continuo, non punti discreti scelti a priori. In playback il movimento si
ripete automaticamente. Il gesto dell'utente **è** la keyframe track — non si
chiede all'utente di costruire keyframe a mano, l'interazione deve sembrare una
performance registrata dal vivo, non un editor di animazione.

Il percorso registrato si modifica senza dover registrare da capo: pressione
prolungata sulla sua traccia la espande (stessa logica di 4ter) e permette di
velocizzare o rallentare la riproduzione, aumentare o ridurre l'ampiezza dello
spostamento, smussare il movimento, farne un loop, invertirlo. Sono
trasformazioni sul percorso già campionato, non una nuova registrazione.

Valutato per timestamp di presentazione, mai su un contatore di frame o un
thread che dorme, per restare identico fra preview ed export — stesso principio
già richiesto per la Drop Curve. Non è un editor video professionale pieno di
timeline e keyframe: l'obiettivo resta immediato, fisico, gestuale — l'utente
muove qualcosa col dito, l'app registra il gesto, il gesto diventa parte del
video.

### 4quinquies. Filtri basati su modelli AI: tutta l'immagine o una zona

Un filtro che si appoggia a un modello (oggi la pose; domani mano/volto/segmentazione,
vedi `docs/03`) si applica di default a tutta l'immagine, ma l'utente può disegnare a
mano una zona (ROI libera, non solo un rettangolo) e restringerlo lì. Come i layer,
più zone con lo stesso filtro o filtri diversi convivono: non serve scegliere tra
applicazione globale e locale, si può avere più di una applicazione locale
contemporaneamente.

### 4sexies. Più istanze dello stesso filtro

Un filtro nella libreria è un *tipo*, non un oggetto singolo: attivarlo crea
sempre una nuova istanza indipendente, con i propri parametri, la propria
curva ed eventualmente la propria animazione — mai un singleton che si
attiva/disattiva. Lo stesso `Kaleidoscope` può comparire due volte nello
stesso progetto (anche nello stesso layer) con centri e velocità diversi,
esattamente come 4quinquies già permette più ROI dello stesso filtro AI. La
libreria non mostra "attivo/non attivo" per un tipo di filtro: tappare
aggiunge sempre una nuova istanza; rimuovere un'istanza si fa dallo stack
(swipe o ×), mai ritoccando la tile di libreria.

Due istanze dello stesso tipo si distinguono nello stack con un numero
progressivo (`KALEIDOSCOPE #1`/`#2`, mai un nome personalizzato — non nel
modello base) **e** uno stato visivo, non solo testo: la stessa mini-preview
dal vivo pensata per il pannello parametri (4ter) vale anche qui, così due
istanze con parametri diversi si riconoscono a colpo d'occhio prima ancora di
leggere il numero.

### 5. Export queue

L'export non blocca l'editor. Una schermata o bottom sheet mostra job in attesa, in elaborazione, completati, falliti e annullati. Ogni job espone progresso, nome, thumbnail, durata stimata e un comando STOP. Un job completato offre **OPEN IN GALLERY**, non apre automaticamente una preview.

Prima di avviare, l'export mostra un riepilogo in linguaggio semplice di cosa sta per
succedere: sorgente, durata, quanti filtri/layer attivi, se l'audio è mantenuto — non
un log tecnico, una frase o poche righe che confermano cosa l'utente sta per ottenere.

Un job completato offre `Save / Export / Close` come esito primario — mai una catena
immediata `Create another → Try this → Discover more`, che riprodurrebbe il
meccanismo di permanenza artificiale che `docs/01` esclude esplicitamente
("Sessione e attenzione"). Terminare una sessione deve essere facile quanto
iniziarla: il "punto di chiusura naturale" è UX, non un reminder paternalistico
che interrompe.

### 6. Configurazione come JSON

L'intero progetto (sorgente, layer, filtri e parametri, curve, durata, audio policy)
si esporta e si importa come JSON. L'import accetta sia un file sia testo incollato.
Il caso d'uso esplicito: un LLM esterno genera o modifica una configurazione in JSON,
l'utente la incolla in TheDrop invece di ricostruirla a mano nell'editor. Un JSON con
un id filtro sconosciuto o un parametro che non esiste più si importa comunque,
ignorando solo le parti che non applica — mai un errore bloccante su un campo
opzionale o rimosso.

## Direzione neo-brutalist

La grammatica è **editorial neo-brutalist con linguaggio tecnico**, adattata al mobile:

- struttura, griglia, bordi e indici rimangono visibili;
- tipografia grande usata come architettura;
- superfici ink/paper con uno o due colori-segnale;
- ombre dure e offset, non glow cosmetici diffusi;
- micro-label mono per tempo, FPS, stato, indice del filtro e coordinate;
- texture, retini ed errori di registro solo quando comunicano materiale o movimento;
- motion usato per esprimere progressione, profondità e aumento di energia.

Il design non deve sembrare una normale app Material con colori neon. I componenti Material possono fornire comportamento e semantica, ma la loro resa visuale deve essere ricomposta nel sistema TheDrop.

## Token iniziali Android

### Colori

- Ink: `#0B0B08`
- Surface: `#12110D`
- Paper: `#F2EFE6`
- Signal Yellow: `#FFE600`
- Drop Orange: `#FF5A2F`
- Electric Blue: `#2415FF`
- Accent Pink: `#F2A8FF`

Per ogni scena usare 70–85% ink/paper, 10–25% segnale principale e massimo 8% secondo accento. Evitare gradienti ornamentali.

### Tipografia

- Display: sans estesa e pesante per parole/azioni dominanti.
- Body: sans neutra e leggibile.
- Data: monospace uppercase per indici e valori.
- Pixel o handwritten: accento raro, mai per azioni essenziali.

Le font definitive devono essere licenziate per il prodotto. Fino a quel momento usare fallback locali e non aggiungere file font senza verificarne la licenza.

### Forma

- bordi netti da 1–2 dp;
- radius assente o molto contenuto;
- touch target funzionali anche quando la forma visiva è più piccola;
- ombra offset senza blur;
- spazi vuoti intenzionali tra zone dense;
- un solo elemento dominante per schermata.

## Motion e feedback

- Il playhead e i punti della curva sono il centro del movimento UI.
- I livelli tipografici possono slittare o ricomporsi durante il drop, senza coprire controlli.
- Nessun loop decorativo continuo che sottragga frame alla preview.
- Lo stato finale deve restare leggibile senza animazioni.
- Il feedback export deve essere numerico e visuale: percentuale, fase e possibilità di annullamento.

## Tutorial

Le manopole e la Drop Curve non sono autoesplicative. Il tutorial sarà progettato separatamente, ma la UI deve già supportare:

- prima apertura con tre coach mark massimo;
- esempi interattivi su una curva già popolata;
- label persistenti per i controlli principali;
- reset sempre disponibile;
- preset che insegnano il modello mentale attraverso l'uso.

## Contratto preview/export

La preview privilegia la fluidità: può usare risoluzione ridotta, inferenza campionata, cache dei landmark e qualità effetti inferiore. Non può però cambiare ordine dei filtri, timing della curva, seed del progetto o semantica dei parametri.

L'export usa lo stesso modello di progetto e lo valuta sui timestamp reali di ogni frame. La differenza ammessa è nella qualità, non nel comportamento creativo.
