# TheDrop — visione canonica del prodotto

## Definizione

TheDrop è una concept app Android di creazione audiovisiva che unisce cultura urban, musica e visual design. Non vuole diventare un social network generalista e non cerca la massa: offre a una comunità culturale uno strumento con un'identità forte per produrre contenuti che la rappresentino.

La forma del prodotto è una **camera + editor + strumento per performance**. Il contenuto finale appartiene all'utente: può essere pubblicato come story, reel o post, usato in un video più ampio oppure conservato senza condividerlo.

## La promessa

> Trasformare una foto o un video nel momento di massima energia di un brano: il drop.

Il drop è il rilascio, il cambio di beat o la scarica che modifica l'energia musicale. TheDrop traduce quel passaggio in movimento visuale: frequenza, velocità, intensità e comportamento dei filtri cambiano lungo il tempo e danno a un contenuto statico o già registrato la forza di una performance.

Il risultato deve sembrare più vicino a un piccolo sistema generativo in stile TouchDesigner che a un filtro social preconfezionato, ma deve restare utilizzabile da telefono senza conoscere nodi, shader o programmazione.

## A chi parla

TheDrop nasce per persone legate a culture musicali e visive: techno, hardcore, gabber, hip-hop, reggae, R&B, pop, classica e altre scene in cui immagine e suono costruiscono identità. Il primo territorio estetico è underground, urban, experimental, editorial e brutalist; il motore, però, non deve essere vincolato a un solo genere.

La comunità è culturale, non una funzione social interna. TheDrop deve diventare uno strumento riconoscibile usato da persone che condividono sensibilità, linguaggi e riferimenti, senza follower, feed, like o pubblicazione obbligatoria.

## Momento wow

Entro 30 secondi l'utente deve poter:

1. caricare una foto o un video;
2. applicare un preset forte;
3. vedere l'effetto accelerare o esplodere in un punto della timeline;
4. percepire chiaramente un prima, un drop e un rilascio.

Il contenuto può essere molto breve. Conta la densità del momento, non la durata.

La home porta a questo momento con una sola azione, **IMPORT MEDIA**. Foto e video
non sono due modalità da scegliere prima: il dispositivo riconosce il tipo dopo
la selezione. La camera live non è esposta nella home finché non condivide la
stessa qualità dell'editor.

## Flusso prioritario

Il media importato viene prima della camera live:

1. importare una foto o un video già esistente;
2. scegliere formato e durata solo quando necessario;
3. creare uno stack di filtri adattivi;
4. modellare su una timeline la velocità o l'intensità dei filtri;
5. ascoltare o escludere l'audio sorgente;
6. vedere un'anteprima fluida e approssimata;
7. esportare in background un risultato fedele;
8. controllare o annullare il job nella coda export;
9. trovare il file nella galleria del dispositivo.

La camera live resta una funzione importante, ma successiva alla solidità del flusso import → edit → export.

## Il controllo distintivo: Drop Curve

TheDrop deve offrire una curva temporale modificabile. L'utente sposta punti su un grafico per stabilire quando i filtri sono lenti, quando accelerano e quando raggiungono il picco.

- Una linea piatta produce un comportamento costante.
- Una salita costruisce tensione.
- Un picco produce il drop.
- Più punti creano variazioni complesse.
- La zona più bassa spegne temporaneamente tutti i filtri senza cancellare lo stack.
- Tornando sopra soglia, lo stack riprende immediatamente.
- Il prototipo usa un dominio `0–6×`, con soglia OFF a `0,15×` e mapping visuale non lineare.
- I punti possono essere aggiunti, spostati e rimossi in una vista di precisione espansa.
- I preset offrono curve già pronte; il controllo manuale rimane disponibile sotto un livello avanzato.

La curva non deve necessariamente controllare un solo parametro. L'MVP parte da velocità/intensità globale; in seguito ogni filtro potrà scegliere i target modulati.

## Principi di prodotto

- **Espressione, non distribuzione:** creare bene viene prima di pubblicare.
- **Potenza progressiva:** il primo risultato è immediato; la profondità emerge aprendo sottofunzioni.
- **Customizzabile, non caotico:** preset e valori iniziali danno una base, i controlli avanzati non invadono la schermata.
- **On-device:** elaborazione visuale, inferenza e audio analysis restano sul telefono.
- **Anteprima fluida, export fedele:** in editing si può ridurre qualità o frequenza di inferenza; l'output usa la pipeline deterministica completa.
- **Input-respecting:** proporzioni e orientamento dell'output seguono il media sorgente salvo scelta esplicita.
- **Nessun lock-in sociale:** il file salvato è il prodotto finale.
- **Watermark opzionale:** mai imposto.

## Sessione e attenzione (18 agosto 2026)

TheDrop non prescrive una durata ideale della sessione. È progettata per
consentire uno sketch significativo in pochi minuti, ma deve poter sostenere
naturalmente sessioni creative molto più lunghe senza cambiare paradigma di
interazione.

Il percorso principale deve quindi essere estremamente rapido: import →
preset → performance → export. La profondità emerge progressivamente quando
l'utente decide di continuare a lavorare, tramite la stessa interfaccia e la
stessa potenza progressiva già descritta sopra — non una "Quick Mode" e una
"Studio Mode" separate, con due modelli mentali da imparare.

TheDrop non utilizza meccanismi progettati per prolungare artificialmente la
permanenza nell'app: niente feed infinito, streak, raccomandazioni continue o
loop di consumo. È una differenza strutturale, non estetica: Instagram/TikTok
decidono continuamente cosa mostrare per impedire che la sessione finisca;
TheDrop lascia che l'utente decida continuamente cosa fare con un oggetto
creativo finito. Proprio perché manca il meccanismo di consumo infinito, non
serve "proteggere" l'utente dall'app con reminder di pausa — interrompere un
momento di concentrazione creativa può fare più danno che lasciarlo proseguire.

La responsabilità della UX è invece offrire punti naturali di entrata e di
uscita: entrare deve essere immediato, continuare deve essere possibile,
**terminare deve essere facile**. Quando una performance è finita o un export
è pronto, l'interfaccia rende semplice `Save / Export / Close` — mai
un'immediata catena `Create another → Try this → Discover more`, che
riprodurrebbe esattamente il meccanismo di permanenza artificiale appena
escluso.

> **Principio: Quick by default, deep by choice, easy to leave.**

La performance costituisce il valore esperienziale di TheDrop; l'export ne
costituisce il risultato tangibile. Nessuno dei due subordina l'altro: uno
strumento senza risultato conservabile è una demo interattiva, non un
prodotto; un editor senza il piacere della manipolazione dal vivo è solo un
altro video editor.

## Confini dell'MVP

L'MVP richiede:

- import di immagini e video;
- creazione di un video ed export valido;
- stack ordinabile di filtri adattivi;
- editing non distruttivo con undo/redo — non è debito rimandabile: una
  performance o una registrazione di movimento devono poter essere rifatte
  senza conseguenze, coerente con "Sessione e attenzione" sopra;
- Drop Curve globale con preset e modifica dei punti;
- durata configurabile per i video generati da una foto;
- almeno un filtro tipografico/code e target spaziali normalizzati sul media;
- preview fluida;
- export fedele, cancellabile e in background;
- mantenimento o esclusione dell'audio del video;
- salvataggio in galleria mantenendo l'aspect ratio sorgente;
- interfaccia neo-brutalist utilizzabile con progressive disclosure.

Non sono MVP:

- feed, profili, follower o pubblicazione interna;
- marketplace o monetizzazione;
- audio-reactivity automatica e beat detection;
- modelli ML caricabili dall'utente;
- object detection generalizzata;
- editor a nodi completo;
- revisione completa dell'accessibilità, esplicitamente posticipata senza impedirne le basi tecniche.

## Riferimenti

- [TouchDesigner / Derivative](https://derivative.ca/) — potenziale generativo, sistemi visuali e audio-visuali ad alte prestazioni.
- [Rendah Mag](https://rendahmag.com/) — cultura underground/experimental trattata con identità editoriale, ricerca e contesto.
- [Rendah Mag su Instagram](https://www.instagram.com/rendahmag/) — riferimento visuale fornito dal founder.
- Guida locale: `/Users/mirco/plana93.github.io/BRUTALIST_STYLE_GUIDE.md`.
