# TheDrop — architettura tecnica e roadmap

## Stato reale rilevato

Il repository contiene una proof of concept Android in Kotlin con UI mista Compose/XML, Camera2/CameraX, TensorFlow Lite e filtri Canvas/Bitmap. Il launcher è ora import-first: una sola azione apre `OpenDocument`, conserva il permesso URI e inoltra foto o video direttamente a `UrbanCameraActivityRefactored`.

È disponibile una Drop Curve pura e testata con clock creativo deterministico,
dominio `0–6×`, fascia OFF, punti aggiungibili/rimovibili e vista espansa. Home ed
editor seguono token neo-brutalist condivisi; l'export corrente è cancellabile,
scrive prima su temporaneo, valida struttura/timestamp/durata/frame campione e
pubblica in MediaStore con `IS_PENDING` soltanto dopo il successo.

Sono presenti due primi controlli spaziali: `Glyph Field`, che converte una ROI in
codice tipografico, e `Signal Target`. Le coordinate sono salvate come valori
normalizzati nei parametri del filtro. Il posizionamento è statico: non esiste
ancora una traccia di automazione touch.

La pipeline video corrente estrae frame e li conserva come `Bitmap`, poi usa `MediaRecorder` con EGL. Questo crea duplicazione, elevato uso di memoria, differenze fra preview ed export e molto codice codec-specifico. Il namespace è ancora `com.programminghut.pose_detection`, mentre l'applicationId è `com.thedrop.urbancamera`. Toolchain, target SDK e dipendenze sono datati e devono essere aggiornati prima di introdurre le librerie media moderne.

## Debito tecnico: pulizia eseguita (10 agosto 2026)

La Fase 0 di questa roadmap chiedeva di "congelare le tre activity camera e scegliere una sola direzione". Eseguito: `UrbanCameraActivity.kt`, `UrbanCameraActivityNew.kt`, `MediaUploadPreviewActivity.kt`, `UrbanEffectsManager.kt`, `UrbanConfig.kt`, `CameraAspectRatioHelper.kt`, `PoseLogger.kt` e i rispettivi layout (`activity_urban_camera*.xml`, `activity_media_upload_preview.xml`) sono stati rimossi. Nessun codice li invocava più: erano copie parallele e irraggiungibili (nessun `startActivity` verso di loro in tutto il sorgente) della stessa camera e degli stessi filtri già presenti in `UrbanCameraActivityRefactored` e in `FilterManager`. `UrbanCameraActivityRefactored` resta l'unica activity editor, lanciata da `UrbanCameraSelectionActivity` (home import-first).

Con la rimozione sono spariti anche i sintomi che una code review aveva segnalato in quei file: tre implementazioni indipendenti di Sobel/pixelate/permessi camera/salvataggio JPEG, un secondo sistema di filtri parallelo (`UrbanEffectsManager`) scollegato da `AdaptiveFilter`/`FilterManager`, un accesso via reflection a un campo privato ricalcolato ogni frame.

Fix puntuali applicati nel percorso live (quello effettivamente usato dall'app):

- `AdaptiveFilter.Slider.deserialize()` ora clampa il valore ripristinato a `[min, max]`. Prima, un valore corrotto in `SharedPreferences` poteva forzare un parametro (es. dimensione di un box) fuori range e far crashare la `Bitmap.createBitmap` successiva al ripristino.
- `UrbanBoxesFilter`: `applyPixelEffect`, `applySobelEffect`, `applyBWEffect`, `applyBlurEffect` ora leggono/scrivono con `getPixels()`/`setPixels()` su `IntArray` invece di `getPixel()`/`setPixel()` pixel per pixel. Stessa matematica, stesso output; elimina fino a ~1,6M round-trip JNI per frame nel caso del blur (49 letture per pixel di output), la causa più concreta di frame drop segnalata.
- `FilterParamsBottomSheet`: i tre blocchi R/G/B duplicati dello slider colore sono unificati in un loop su una lista di canali.

Non toccato, deliberatamente:

- Le liste parallele di export (`framesForExport`, `framesForExportParams`, `framesForExportSeeds`, `framesForExportSources` in `UrbanCameraActivityRefactored`) sono un rischio reale di disallineamento ma vivono nel percorso di export video, la funzionalità più delicata e meno coperta da test automatici. Vanno consolidate in un'unica `data class ExportFrame` list, ma solo insieme a un giro di verifica manuale completo dell'export (foto e video, con e senza filtri time-based) — non come parte di un cleanup rapido.
- Il dispatch per indice intero di `innerEffect`/`boxStyle` in `UrbanBoxesFilter` (invece di un'interfaccia `Shape`/`InnerEffect` polimorfica) resta com'è: è una scelta di design, non un bug, e riordinare gli indici romperebbe preset già salvati senza una migrazione dedicata.

## Motore effetti: crescere senza rompere (ispirato a TouchDesigner)

Il fondatore vuole una versione semplificata, mobile e on-device di un motore generativo in stile TouchDesigner (operatori TOP/CHOP collegati in rete) applicata a un'estetica urban/electronic. L'architettura attuale — `AdaptiveFilter` in serie dentro `FilterManager`, `DropCurve`/`ModulationEnvelope` come inviluppo temporale, `PositionableFilter` per i target spaziali — è già il sottoinsieme minimo dello stesso modello. Non serve un editor a nodi: serve restare dentro questo contratto e aggiungere operatori.

Principio guida, confermato dalla ricerca UX 2026 su progressive disclosure e onboarding di tool creativi mobile: ogni schermata deve rispondere a una sola domanda alla volta, la complessità va rivelata solo quando l'utente la chiede esplicitamente — coerente con "Potenza progressiva" già scritto in `docs/01`. Canva è l'esempio citato più spesso per un editor creativo mobile senza curva di apprendimento: ogni strumento emerge solo al momento in cui serve.

Fasi, ciascuna costruita sopra la precedente, nessuna richiede di riscrivere l'architettura:

1. **Fase A — nuovi filtri, zero rischio architetturale.** Aggiungere filtri "TouchDesigner-flavour" come nuove classi `AdaptiveFilter` dentro il `FilterManager` esistente, senza cambio al modello dati. **Fatto (11 agosto 2026)**: `ChromaticAberrationFilter` (separazione canali R/B lungo un angolo), `KaleidoscopeFilter` (spicchi riflessi attorno a un centro trascinabile, `PositionableFilter`) e `PixelSortFilter` (ordina per luminosità le sequenze di pixel sopra soglia, orizzontale o verticale, soglia che si abbassa con l'energia della Drop Curve) — tutti bulk `getPixels()/setPixels()`, nessuna dipendenza nuova. È servita anche una tassonomia (`FilterCategory`: POSE/COLOR/TYPE/TARGET/EDGE/DISTORT) e chip di categoria nella libreria effetti, perché una griglia piatta smette di scalare oltre 6-7 filtri — vedi `docs/02`. Catalogo effetti verificato con test strumentato (`EffectLibraryCategoryTest`), non solo a occhio. Candidati non ancora fatti, stesso pattern CPU-economico: Displacement/wave (remap delle coordinate con una mappa di rumore), Threshold/Posterize, Edge+Bloom (estendendo `ConnectedLineCenterSobel`/`GlowDots`). Frame Delay/Video Trails resta l'eccezione: serve un buffer di frame precedenti, quindi è Fase C (sotto), non Fase A.
2. **Fase B — modulazione centralizzata.** Oggi `GlyphFieldFilter` e `SignalTargetFilter` leggono `FrameClock.timeMs` ciascuno per conto proprio: è la stessa crepa che può produrre la divergenza preview/export vietata da `AGENTS.md`. Introdurre un piccolo livello di "signal source" nominate (energy, pulse, noise) a cui ogni parametro filtro può agganciarsi — l'equivalente minimo di un CHOP condiviso, senza esporre un grafo all'utente.
3. **Fase C — solo dopo la migrazione a Media3 (Fase 2 di questa roadmap).** Trails/feedback richiedono un buffer di frame precedenti: sulla pipeline a `Bitmap` accumulati attuale è esattamente il rischio OOM già segnalato in questo documento. Va costruito sopra la pipeline GL di Media3, non sul `MediaRecorder` legacy.
4. **Fase D — esplorativa.** Non un editor a nodi: 4-6 "slot" fissi (Source → Spatial → Look → Field/Particle → Post), ognuno con pochi preset intercambiabili. Dà la sensazione "rete di nodi semplici → risultato complesso" restando dentro un'interfaccia touch-first, coerente con "customizzabile, non caotico" (`docs/01`).

Primo passo concreto suggerito: prototipare un solo effetto di Fase A — Frame Delay/Video Trails — il più riconoscibile esteticamente per la scena electronic/urban e il più economico su telefono se limitato a poche frame di storico.

**Principio di progettazione per nuovi filtri (18 agosto 2026)**: controllo
dell'intenzione, variazione del risultato. L'utente deve poter prevedere la
direzione di un parametro (più energia → effetto più aggressivo) senza dover
prevedere l'esatto risultato pixel per pixel — come un'esecuzione reale su
uno strumento, mai identica due volte pur restando riconoscibile. Questo
giustifica micro-variazioni procedurali (tilt, noise, oscillazioni) **solo
quando sono una proprietà intrinseca del comportamento del filtro**, mai
aggiunte per aumentare l'engagement — `PixelSortFilter` e `KaleidoscopeFilter`
già si comportano così (la soglia/rotazione reagisce all'energia, il
risultato esatto no); non introdurre randomizzazione fine a se stessa altrove.

Riferimenti UX:

- [Progressive Disclosure in Mobile UX — Digia](https://www.digia.tech/post/progressive-disclosure-mobile-ux/)
- [Mobile-App Onboarding: An Analysis of Components and Techniques — NN/G](https://www.nngroup.com/articles/mobile-app-onboarding/)
- [How to Optimize The Mobile App Onboarding Process — Chameleon](https://www.chameleon.io/blog/mobile-user-onboarding)

### Reti leggere per nuovi effetti, oltre la pose

Oggi solo la pose (via il wrapper TFLite manuale, migrazione a MediaPipe Pose Landmarker già in tabella sopra) guida un filtro. MediaPipe Tasks Vision offre altri modelli della stessa famiglia — stessa API, stessa filosofia on-device leggera con accelerazione GPU — che aprono categorie di effetto nuove, non varianti delle esistenti:

- **Hand Landmarker**: punti chiave delle mani. Un `SignalTarget` o un `GlyphField` che segue la mano invece di stare fisso o sul corpo intero è un controllo performativo reale — l'utente "suona" l'effetto con la mano davanti alla camera, senza toccare lo schermo. Coerente con `RECORD CONTROL` già in Fase 3 sotto.
- **Face Landmarker**: mesh e landmark del volto, incluse le espressioni. Un `GlyphField` o un `ChromaticAberration` applicato solo alla ROI del volto (invece che rettangolare fissa) segue la testa che si muove — territorio "glitch ritratto" molto presente nell'estetica VJ/electronic.
- **Selfie Segmentation**: maschera persona/sfondo in tempo reale. Sblocca un'intera categoria non ancora rappresentata nel catalogo: effetti che trattano persona e sfondo in modo diverso (es. `Kaleidoscope` solo sullo sfondo con la persona nitida, o l'opposto), senza dover approssimare il contorno dai soli keypoint della posa.

Nessuno di questi è nella Fase MVP. Vanno trattati come la migrazione Pose Landmarker: task ufficiali MediaPipe, non modelli arbitrari caricati dall'utente (vietato da `docs/01`), un solo modello alla volta, verificato su device reale per costo GPU/batteria prima di aggiungerne un secondo.

Riferimenti:

- [Hand landmarks detection guide — Google AI Edge](https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker)
- [Face landmark detection guide — Google AI Edge](https://ai.google.dev/edge/mediapipe/solutions/vision/face_landmarker)
- [MediaPipe Solutions overview — Google Developers Blog](https://developers.googleblog.com/introducing-mediapipe-solutions-for-on-device-machine-learning/)

## Architettura target

Separare UI, modello creativo, preview ed export:

```text
Document picker / Camera
          ↓
   ProjectRepository
          ↓
  EditProject (immutabile)
   ├─ SourceMedia
   ├─ FilterStack
   ├─ ModulationEnvelope
   ├─ AudioPolicy
   └─ ExportSettings
          ↓
  TimelineEvaluator ─────→ Preview renderer
          └──────────────→ Export renderer / worker
```

Preview ed export devono consumare lo stesso `EditProject` e lo stesso `TimelineEvaluator`. Non devono leggere stato globale mutabile da singleton UI.

## Modello minimo

```kotlin
data class EditProject(
    val id: String,
    val source: SourceMedia,
    val filters: List<FilterInstance>,
    val energyEnvelope: ModulationEnvelope,
    val audioPolicy: AudioPolicy,
    val export: ExportSettings,
    val seed: Long,
    val durationMs: Long,
)

data class ControlPoint(
    val position: Float, // 0f..1f
    val value: Float,    // range deciso dal prodotto
)

data class ModulationEnvelope(
    val points: List<ControlPoint>,
    val interpolation: Interpolation,
)

data class SpatialTarget(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
)
```

Ogni frame viene valutato tramite presentation timestamp. `TimelineEvaluator` restituisce energia globale e parametri effettivi senza dipendere dal frame rate, così preview a 15 fps ed export a 30 fps mantengono lo stesso timing.

## Librerie da adottare

Non aggiungere dipendenze finché non hanno un utilizzatore e un test. Prima aggiornare Gradle, Kotlin, compileSdk/targetSdk e migrare a un version catalog.

| Esigenza | Soluzione | Decisione |
| --- | --- | --- |
| Playback foto/video/audio | Jetpack Media3 ExoPlayer o `CompositionPlayer` | Adottare; sostituisce il loop con `MediaMetadataRetriever`. |
| Editing ed export | Jetpack Media3 Transformer, Effect e Composition | Adottare come pipeline primaria; estendere con effetti GL custom. |
| Job in background e cancellazione | WorkManager `CoroutineWorker` long-running/foreground | Adottare; valutare i limiti Android 16 prima del rilascio. |
| Persistenza progetti e coda | Room | Adottare quando esiste la schermata queue. |
| Pose su image/video/live | MediaPipe Tasks Vision Pose Landmarker | Valutare migrazione dal wrapper TFLite manuale; supporta i tre running mode. |
| Oggetti/segmentazione futuri | MediaPipe Tasks Vision | Usare task ufficiali invece di integrare modelli arbitrari nell'MVP. |
| Caricamento thumbnail | Coil Compose | Adottare nella nuova UI. |
| Concorrenza in-process | Kotlin Coroutines e Flow | Adottare per state e pipeline non persistenti. |
| Beat/onset detection futura | TarsosDSP o motore audio equivalente | Solo spike misurato; non blocca l'MVP e va verificata la compatibilità Android. |

Riferimenti principali:

- [Media3 Transformer](https://developer.android.com/media/media3/transformer)
- [Basic editing app con Media3](https://developer.android.com/media/implement/editing-app)
- [WorkManager e lavoro persistente](https://developer.android.com/develop/background-work/background-tasks/persistent)
- [Long-running workers](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running)
- [MediaPipe Pose Landmarker Android](https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker/android)
- [Coil Compose](https://coil-kt.github.io/coil/compose/)

Evitare una nuova dipendenza FFmpeg precompilata senza audit di licenza, manutenzione, dimensione APK e supporto dei codec. Non costruire un altro muxer/encoder custom prima di avere documentato un limite concreto di Media3.

## Pipeline export target

1. Persistenza del progetto e acquisizione persistibile dell'URI sorgente.
2. Creazione `Composition`/`EditedMediaItem` con audio mantenuto, escluso o sostituito.
3. Effetto GL TheDrop che riceve timestamp, landmark cache e stato valutato della curva.
4. Avvio in worker foreground con notifica e azione Cancel.
5. Scrittura su file temporaneo app-specific.
6. Validazione strutturale e decodifica di frame campione.
7. Pubblicazione atomica in MediaStore solo se valido.
8. Aggiornamento Room a completed/failed/cancelled e pulizia dei temporanei.

La cancellazione deve essere cooperativa: fermare Transformer, rilasciare decoder/GL e rimuovere l'output parziale.

## Pipeline automatica di validazione

Ogni export deve superare:

- file esistente e dimensione maggiore di zero;
- container apribile con `MediaExtractor`;
- almeno una traccia video e codec supportato;
- durata entro una tolleranza definita rispetto al progetto;
- PTS dei sample strettamente monotoni;
- dimensioni e orientamento coerenti con l'input;
- decodifica effettiva di frame iniziale, centrale e finale;
- traccia audio presente o assente secondo `AudioPolicy`;
- nessun file MediaStore pubblicato in caso di failure/cancel.

In CI, quando disponibile, aggiungere `ffprobe` come verifica indipendente sui fixture esportati. Su device usare test strumentali con `MediaExtractor`, `MediaMetadataRetriever` e `MediaCodec`; non considerare sufficiente la sola durata metadata.

## Piano v3: layer, pattern touch, config JSON, home v3 (11 agosto 2026)

Richieste dirette del fondatore, in ordine di rischio/dipendenza crescente. Il "perché" e il comportamento atteso sono in `docs/02` (sezioni 2, 4bis-4quinquies, 5-6); qui la sequenza tecnica e cosa è già fatto.

### G1 — quick win indipendenti

- ~~Playback in loop continuo durante Play: nessun blocco a fine contenuto, solo Pausa ferma.~~ Fatto e verificato dal fondatore sul device (11 agosto 2026). `startMediaPlayback()` in `UrbanCameraActivityRefactored.kt` non esce più dal loop a fine contenuto: quando `positionMs` supera `playbackDurationMs` torna a 0 e continua, finché `previewGeneration` non cambia (Pausa) o l'activity non è in teardown.
- ~~Preview ridimensionabile con pressione lunga.~~ Fatto e verificato (11 agosto 2026). `setupPreviewResize()`: `GestureDetector` su `canvasContainer`, pressione lunga alterna il peso del `LinearLayout` tra `PREVIEW_EXPANDED_WEIGHT` (1) e `PREVIEW_COMPACT_WEIGHT` (0.35); `editorDetailsScroll` è passato da altezza fissa 280dp a peso 0.45, così lo spazio liberato va ai controlli sotto invece di restare vuoto.
- ~~`ConnectedLineCenterSobel`: shape e posizione della ROI diventano parametri.~~ Fatto e verificato (11 agosto 2026). Ora implementa `PositionableFilter` (trascinabile in `TARGET MODE` come `SignalTarget`/`GlyphField`); nuovo parametro `shape` (Choice: Quadrato/Rettangolo largo/Rettangolo alto/Cerchio), il cerchio ritaglia con `canvas.clipPath`.
- Redesign bottoni transport/durata: troppo spazio, poco usabili — feedback diretto. **Parziale (11 agosto 2026)**: risolto il troncamento dei nomi filtro nella libreria effetti (tile `item_filter_icon.xml` da 154dp a 172dp, icona 30dp→24dp, testo fino a 2 righe leggibili) — era il problema di leggibilità concreto trovato. Il resto (dimensioni bottoni transport/CLEAR/SAVE) non è stato toccato perché soggettivo: aspetta feedback visivo del fondatore sulla build attuale prima di cambiare misure alla cieca.

### G2 — card filtro espandibile + mini-preview

Espansione verso l'alto, mai verso il basso (`docs/02` 4ter). Due parti distinte:

- ~~Mini-preview dal vivo.~~ Fatto (11 agosto 2026), risolto senza asset da generare: `ui/FilterPreviewView.kt` è una `View` custom che chiama il vero `filter.apply()` su una foto campione condivisa (`R.drawable.base`, ridotta a 240px), ridisegnata ogni 120ms finché la view è attaccata. Sempre accurata (segue live i parametri e l'energia della Drop Curve), zero asset per filtro, zero costo quando il pannello è chiuso. Montata in cima a `bottom_sheet_filter_params.xml`. Limite noto: `poseKeypoints` passato `null`, quindi i filtri pose-dipendenti (`Skeleton`, `Glow Dots`, `Urban Boxes`) mostrano la foto campione invariata nella preview — nessun crash, ma preview poco informativa per quei tre; da migliorare eseguendo una volta la pose reale sulla foto campione, non ora.
- **Non ancora fatto**: il contenitore resta il `BottomSheetDialog` esistente (scorre dal basso) — non ancora l'espansione inline "verso l'alto" nello stack. Rimandato apposta: la struttura finale di espansione andrà annidata dentro i layer di G3, farla due volte (prima piatta, poi dentro i layer) sarebbe lavoro perso.

### G3 — Layer (il pezzo architetturale grosso)

> **Superato in parte da Piano v5/I3 (18 agosto 2026 sera)**: la curva di
> layer descritta qui sotto è stata rimossa su decisione del fondatore — il
> layer resta un contenitore d'ordine, l'energia diventa master × curva del
> filtro. Sezione lasciata intatta come cronologia di cosa fu costruito e
> perché; non riflette più lo stato attuale una volta completato I3.

Estende `FilterManager`/`AdaptiveFilter` con un livello `Layer` (id, nome, ordine, stack filtri, propria `DropCurve`). Energia effettiva di un filtro = curva master × curva del suo layer.

**Backend fatto e verificato (11 agosto 2026)**:
- `effects/Layer.kt`: classe `Layer(id, name, filters: MutableList<AdaptiveFilter>, curve: DropCurve)`, curva di default `FLAT` (1× costante) — così un solo layer di default riproduce esattamente il comportamento pre-layer, senza caso speciale altrove.
- `FrameClock` guadagna `normalizedTime` (posizione 0..1 dell'ultimo `setProjectTimeMs`, ora esposta) e `withEnergyOverride(value, block)`: sostituisce temporaneamente `energy` per la durata di `block`, poi ripristina — zero modifiche agli 11 filtri esistenti, che continuano a leggere `FrameClock.energy` come sempre.
- `FilterManager` riscritto: `activeFilters` non è più una lista piatta ma una vista derivata (`layers.flatMap { it.filters }`). `getActiveFilters()`, `activateFilter()`, `deactivateFilter()`, `moveActiveFilter()` restano identici nell'API — ogni chiamante esistente (adapter UI, salvataggio/ripristino filtri, TARGET mode) continua a funzionare senza modifiche. Nuovo: `getLayers()`, `addLayer()`, `removeLayer()`, `moveLayer()`, `renameLayer()`, `setLayerCurve()`, `moveFilterToLayer()`. `applyFilters()` itera i layer, calcola `energia_master × curva_layer.energyAt(t)` per ciascuno e disegna i suoi filtri con `withEnergyOverride`; un layer sotto soglia `FILTERS OFF` non disegna, indipendentemente dagli altri.
- `EditProject.filters` → `EditProject.layers: List<LayerInstance>` (`captureLayers()`/`restoreLayers()`), `LayerInstance` porta id, nome, ordine, curva e i suoi `FilterInstance`.
- Coperto da 8 nuovi test unitari (`FilterManagerTest`) sulla gestione layer/attivazione/riordino, 2 nuovi test su `withEnergyOverride` (`FrameClockTest`), `EditProjectTest` adattato al nuovo modello — 30 unit test verdi in totale. Verificato anche dal vivo: `LayerActivationTest` conferma che toccare una tile libreria attiva il filtro nel layer di default esattamente come prima del refactor (nuovo test strumentato, 7/7 verdi).
- La relazione curva-master/curva-layer come moltiplicazione è dedotta dalle parole del fondatore ("sotto la curva generale aggiungi layer, ognuno con la sua curva"); se il comportamento visto alla prima prova non è quello atteso si corregge dopo, non prima — è un cambio nella formula dentro `applyFilters()`, non un redesign.

**UI fatta e verificata (11 agosto 2026)**: lo stack attivo ("ACTIVE STACK", riga orizzontale unica) è sostituito da "03 / LAYERS" — una card per layer (`item_active_layer.xml`, ricostruita da zero a ogni cambio, stesso pattern già usato per i chip categoria: i layer sono pochi, un rebuild completo è più semplice e sicuro di un diff). Ogni card ha: nome (tap lungo per rinominare via `AlertDialog`), frecce ▲▼ per riordinare (chiamano `FilterManager.moveLayer`), tasto × per eliminare, un mini-stack orizzontale dei suoi filtri (riusa `ActiveFiltersAdapter` esistente, un'istanza per layer, swipe-to-remove invariato), e una `DropCurveView` collassabile per la sua curva — la STESSA classe già usata per la curva master, quindi drag dei punti già funzionante senza codice nuovo. "+ LAYER" crea un nuovo layer; le attivazioni da libreria ora vanno nell'**ultimo** layer creato (`FilterManager.defaultLayer()` usa `.last()` non `.first()`), così "crea un layer poi tocca gli effetti" lo riempie — coerente col flusso descritto dal fondatore.

**Anche G2 parte 2 fatta insieme**: `FilterParamsBottomSheet` non è più un `BottomSheetDialog` (scorre dal basso) ma un `Dialog` centrato con dim di sfondo — stesso trattamento visivo di `showExpandedCurveEditor()`. Risolve letteralmente "espanso come la curva, non dal basso".

Verificato: 30 unit test verdi, 7 test strumentati verdi sul device reale (incluso il nuovo `LayerActivationTest` che tocca davvero una tile e conferma l'attivazione nel layer corretto).

**Non ancora fatto**: spostare un filtro esistente da un layer a un altro (`FilterManager.moveFilterToLayer` esiste lato backend, nessun gesto UI lo richiama ancora — oggi un filtro nasce nel layer che era "ultimo" al momento dell'attivazione e lì resta); un modo per aprire l'editor a precisione piena della curva di un layer (oggi solo drag diretto sulla vista compatta, non il dialog espanso con `+ POINT`/`DELETE` che la curva master ha).

### G4 — Pattern touch (RECORD CONTROL specificato)

Estende `PositionableFilter` da singola posizione a lista di waypoint + modalità. Nuovo tipo `TouchPattern(points: List<Pair<Float, Float>>, mode: PatternMode, speed: Float)` con `PatternMode { LOOP, RANDOM }`. Valutato per timestamp di presentazione, mai frame counter — stesso principio di `DropCurve`/`FrameClock`. UI: la modalità TARGET aggiunge un punto per ogni tap invece di sostituire il precedente; un'azione dedicata chiude l'inserimento e sceglie la modalità.

### G5 — ROI per filtri basati su modelli AI

UI di disegno libero (path, non solo rettangolo) sopra il canvas, salvata come poligono normalizzato nei parametri del filtro. Più ROI con lo stesso filtro id sono più istanze indipendenti — si appoggia direttamente al sistema Layer di G3 (una ROI per layer), non serve un meccanismo separato.

### G6 — Qualità adattiva sotto carico

Un contatore di costo (filtri/layer attivi, o tempo di frame reale misurato) abbassa `scaleForPreview()`/frequenza inferenza oltre soglia, con una label visibile che chiarisce che è temporaneo e non tocca l'export — coerente col contratto preview/export già scritto in `docs/02`.

### G7 — Config JSON (import/export, pensato per LLM esterni)

`EditProject` (Fase 1, sopra) è già il modello da serializzare — nessun modello nuovo da inventare. Serve: (a) serializzazione JSON di `EditProject`/`FilterInstance`/`DropCurve` (manuale o `kotlinx.serialization`, da valutare come nuova dipendenza secondo le regole di `AGENTS.md`), (b) UI import che accetta file o testo incollato, (c) `restoreFilterOrder` ignora già con grazia filtri/parametri sconosciuti — lo stesso principio serve per un JSON scritto da un LLM che sbaglia un id o una chiave.

### G8 — Home v3

Frasi hook brevi per la scena urban/electro/hardcore che variano a ogni apertura (pool di citazioni — subculture, designer, producer — non testo statico), tipografia ulteriormente affilata, drift/zoom dello sfondo verificato e reso più leggibile (il movimento lento esiste dalla v2). Resta "concept app", non un'app consumer levigata.

### Debug: come procediamo insieme

Quando una parte è pronta lo dico esplicitamente ("prova X"). Il fondatore prova sul telefono e dà feedback; se dice di controllare gli ultimi K screenshot, li prendo direttamente dal telefono via `adb shell ls -t /sdcard/Pictures/Screenshots` (verificato funzionante l'11 agosto 2026) invece di chiederli. Non si guardano screenshot del rullino oltre a quelli indicati.

## Piano v4: redesign gestuale (18 agosto 2026)

Il fondatore ha usato la build v3 e ha dato un feedback diretto su due cose: la
home aveva accumulato troppo testo, e l'editor (in particolare i layer) è
"troppo denso e difficile da utilizzare". Non è un nuovo piano scollegato dal
v3 — **corregge e specifica meglio** parti di G2/G3/G4. Il "perché" è in
`docs/02` (nuovo principio guida in testa al documento, sezioni 4-4quater
riscritte); qui la sequenza tecnica.

### H1 — Home: decluttering (corregge G8)

~~Fatto e verificato (18 agosto 2026)~~: rimossa la seconda tagline
("NO FEED. NO FOLLOWERS...", ridondante con la prima), rimosso il blocco
"flow preview" 02/03/04 (spiegava cosa viene dopo invece di lasciarlo scoprire
nell'editor), rimosso lo stamp "PROTOTYPE / NO CLOUD" (ridondante con "LOCAL /
ON DEVICE" già in header). Il testo fantasma di sfondo passa da `"DROP"` a
`"00"`: eco grafica dell'indice già in header invece di una terza ripetizione
della parola "drop" sullo stesso schermo (headline + tagline + sfondo).
`FlowStep` (composable ora inutilizzato) rimosso, non lasciato come codice morto.

### H2 — Layer: da lista verticale a pager orizzontale + overview a mazzo (corregge G3 UI)

La UI di G3 (lista verticale di card sempre espanse, una per layer, con
frecce ▲▼ per riordinare) era tecnicamente corretta ma esattamente il tipo di
interfaccia "menu e pulsanti piccoli" che il fondatore ora chiede di superare.
Il backend di G3 (`Layer`, `FilterManager` layer-aware, `EditProject.layers`)
resta invariato e corretto — cambia solo come si presenta:

- **Editing**: un `ViewPager2` (o equivalente) mostra un layer alla volta a
  piena dimensione; swipe orizzontale cambia il layer attivo. Sostituisce
  `layersContainer` (`LinearLayout` verticale) come navigazione primaria.
- **Overview**: vista separata, richiamata esplicitamente (non uno stato
  nascosto dentro l'editing), con i layer come card sovrapposte in stile
  mazzo. Da qui: tap per selezionare, drag per riordinare, swipe per rivelare
  Duplica/Elimina. `FilterManager.moveLayer()`/`removeLayer()` già coprono
  riordino ed eliminazione; **duplicazione layer non esiste ancora** lato
  backend — nuovo `FilterManager.duplicateLayer(layerId)` da aggiungere
  (clona i filtri con `clone()`, già implementato su ogni `AdaptiveFilter`,
  e la curva).

### H3 — Controlli per-filtro: unificare curva, parametri, traccia movimento (specifica G2)

**Fatto e verificato (18 agosto 2026).**

- **Tap = seleziona, pressione prolungata = espande.** Prima, `ActiveFiltersAdapter`
  apriva gli stessi parametri sia su tap che su long-press — nessuna vera
  selezione esisteva, e TARGET mode inferiva sempre "l'ultimo filtro
  posizionabile attivato", senza modo di scegliere quale tra due. Ora tap
  chiama `onFilterSelect` (evidenzia la card con un bordo, vedi
  `bg_active_filter_item.xml` selector su `state_selected`) e long-press resta
  `onFilterLongClick` (apre `FilterParamsBottomSheet`, invariato). La selezione
  è tenuta in `UrbanCameraActivityRefactored.selectedFilter` e propagata a ogni
  `ActiveFiltersAdapter` via `setSelectedFilter()` a ogni `refreshLayers()`, così
  sopravvive al cambio pagina del pager layer (H2). `targetPositionableFilter()`
  è l'unico punto che decide "quale filtro guida TARGET mode / registrazione
  movimento": preferisce la selezione esplicita se ancora attiva e
  posizionabile, altrimenti ricade sull'ultimo filtro posizionabile attivo —
  lo stesso comportamento implicito di prima, quindi un progetto con un solo
  filtro posizionabile non richiede alcuna selezione esplicita. Attivare un
  filtro dalla libreria lo seleziona automaticamente (è il bersaglio più
  naturale appena creato); disattivare il filtro selezionato (swipe, ×, CLEAR
  ALL) azzera la selezione, tornando al fallback. Verificato con un nuovo test
  strumentato dedicato (`FilterSelectionTest`): con due filtri posizionabili
  attivi, TARGET mode punta di default all'ultimo attivato, e toccare la prima
  card nello stack lo ri-punta esplicitamente al primo.
- **Chrome del pannello espanso unificata.** `showExpandedCurveEditor()` e
  `FilterParamsBottomSheet` duplicavano lo stesso setup di finestra (sfondo
  trasparente, dim 0.82, `FLAG_DIM_BEHIND`, `setOnShowListener` per
  match-parent/wrap-content). Estratto in `ui/ExpandedPanel.kt` →
  `expandedEditorDialog(context): Dialog`, usato da entrambi. Non è un
  componente a nodi/slot come `ExpandableEditorPanel` avrebbe suggerito — solo
  la cornice era davvero duplicata, il contenuto (editor punti curva vs slider
  parametri) resta specifico di ciascun caso, quindi non c'era altro da
  astrarre senza inventare struttura non richiesta dai due casi reali. Quando
  arriverà l'editor della traccia movimento (H4 slice 2) userà la stessa
  `expandedEditorDialog()`.

Verificato: 37 unit test verdi (invariati), 11 test strumentati verdi sul
device reale (10 preesistenti + `FilterSelectionTest` nuovo), avvio pulito
confermato via logcat dopo reinstallo.

### H4 — Registrazione del movimento filtro (sostituisce G4)

Il G4 originale (waypoint discreti + modalità `LOOP`/`RANDOM`) è superato da
una specifica più precisa del fondatore: **campionamento continuo** durante
una registrazione a tempo, non punti scelti a priori.

**Slice 1 — registrazione e playback grezzo: fatto e verificato (18 agosto
2026)**.

- `effects/RecordedMotion.kt`: `MotionSample(positionMs, x, y)` e
  `RecordedMotion(samples: List<MotionSample>)` con `positionAt(positionMs)`
  che interpola linearmente tra i due campioni più vicini — stesso principio
  di `DropCurve.energyAt`, stessa evaluation per-timestamp. 7 test unitari
  (`RecordedMotionTest`): lista vuota, campione singolo, prima/dopo gli
  estremi, interpolazione nel segmento giusto tra più campioni, nessuna
  deriva sui timestamp esatti.
- `AdaptiveFilter` guadagna `var recordedMotion: RecordedMotion? = null` sulla
  classe base (come `isActive`) — non serve toccare le 4 classi
  `PositionableFilter` esistenti individualmente.
- **Registrazione**: nuovo bottone `● RECORD MOVEMENT` in `TARGET MODE`
  (`UrbanCameraActivityRefactored.setupTargetMode()`), 48dp (docs/04).
  Attivarlo avvia il playback se non è già in corso (registrare ha senso solo
  mentre la timeline avanza) e azzera un buffer; ogni `ACTION_DOWN`/
  `ACTION_MOVE` sull'`imageView` — stesso `PreviewCoordinateMapper` già usato
  per il posizionamento statico, nessun sistema di mapping nuovo — aggiunge un
  `MotionSample(currentPreviewPositionMs, x, y)`. Fermarlo commit il buffer
  su `filter.recordedMotion` (richiede almeno 2 campioni) e chiama
  `saveFilterSettings()`.
- **Playback**: `FilterManager.applyFilters()` — già il punto centrale dove
  l'energia master/layer viene applicata (G3) — prima di `filter.apply()`,
  se il filtro ha `recordedMotion` e implementa `PositionableFilter`, calcola
  `positionAt(FrameClock.projectTimeMs)` e chiama `setNormalizedPosition`.
  Un filtro senza registrazione si comporta esattamente come prima (nessuna
  regressione) — verificato con la suite esistente invariata (9/9 test
  strumentati) più un nuovo test dedicato (`MotionRecordingTest`: attiva un
  filtro posizionabile, entra in TARGET MODE, avvia e ferma una registrazione,
  verifica che l'app resti in piedi).

**Non ancora fatto (slice 2 — editing del percorso registrato)**: le
trasformazioni post-registrazione descritte da `docs/02` 4quater — velocità,
ampiezza, smoothing, loop, inversione. Il modello dati odierno
(`RecordedMotion(samples)`) non ha ancora questi campi; vanno aggiunti insieme
alla UI che li espone (espansione "come la curva", H3) quando quella parte
del piano viene affrontata. Rimandato deliberatamente: aggiungerli ora senza
la UI per modificarli sarebbe stato codice morto.

### Sequenza consigliata (superata da Piano v5, sotto)

H1 (fatto) → H2 (fatto) → H3 (fatto) → **H4 slice 2** (editing del percorso
registrato — velocità/ampiezza/smoothing/loop/inversione — ora sbloccato:
`expandedEditorDialog()` da H3 è la cornice pronta per il suo pannello) →
G5/G6/G7 dal piano v3, ancora non affrontati.

## Piano v5: audit di usabilità e filtri ripetuti (18 agosto 2026)

Il fondatore ha riprovato l'editor dopo H1-H3 e dato cinque giudizi diretti,
tutti confermati leggendo il codice reale (non solo impressione a schermo):

1. **"la parte dei layer e delle curve per ogni filtro è pessima"** —
   confermato. `editorDetailsScroll` (`activity_urban_camera_refactored.xml`)
   è un unico `ScrollView` verticale che impila curva master, chip categoria,
   libreria effetti (164dp fissi), header pager layer, la card del layer
   corrente (nome + 4 bottoni + stack filtri + curva) e i bottoni
   TARGET/RECORD/SAVE — tutto sempre presente, nulla si nasconde davvero.
   Inoltre non esiste alcuna curva per-filtro: solo master e layer, esattamente
   come descritto ma mai implementato in `docs/02` 4ter ("intensità propria,
   curva propria" — quella frase parlava già del filtro, non del layer).
2. **"pessima l'immagine che mostra l'effetto del filtro"** — confermato.
   `FilterPreviewView` in `bottom_sheet_filter_params.xml` è alta 120dp,
   sepolta sotto nome e descrizione, sopra 300dp di slider — non protagonista
   come `docs/02` 4ter già chiedeva. Aggrava un limite noto mai risolto da G2:
   `poseKeypoints` passato `null`, quindi `Skeleton`/`GlowDots`/`UrbanBoxes`
   mostrano una foto immobile qualsiasi sia il parametro.
3. **"pessimo dove appare la lib dei filtri"** — confermato, ed è la causa
   principale del punto 1: `docs/02` sezione 4 chiede da undici giorni una
   libreria richiamata con swipe dal bordo, mai costruita. Oggi è
   `leftMenuContainer`, una sezione sempre visibile in mezzo allo scroll.
4. **"non mi permette di mettere più filtri ripetuti"** — confermato,
   architetturale. `FilterManager.availableFilters` tiene un'unica istanza per
   `id` di filtro; `activateFilter()` è un no-op se quell'istanza è già in un
   layer. Due `Kaleidoscope` con centri diversi sono oggi impossibili, non un
   bug di UI ma un vincolo del modello dati mai pensato per instanze multiple.
5. **"la curva non è specifica per layer ma solo globale, quella per layer è
   fissa e non si ingrandisce, poco custom"** — confermato su entrambi i
   fronti. Non esiste curva per-filtro (punto 1). E `layerExpandButton`
   (`item_active_layer.xml`) non apre alcun editor: il suo click handler in
   `refreshLayers()` fa solo `curveView.visibility = VISIBLE/GONE` sulla
   stessa vista compatta da 90dp — un accordion, non l'espansione "quasi a
   tutto schermo" che la curva master ha da `showExpandedCurveEditor()`.
   `docs/02` 4ter è stato corretto per vietare esplicitamente questa
   scorciatoia in futuro ("nessuna delle tre curve può avere una variante più
   povera delle altre").

`docs/02` è stato aggiornato in coerenza (sezione 4ter rafforzata, nuova
sezione 4sexies sulle istanze multiple). Qui sotto la sequenza tecnica per
chiudere il divario tra visione e realtà — rivista dopo quattro decisioni
nette del fondatore (18 agosto 2026, sera), che sostituiscono la prima stesura
di I1-I4:

### Decisioni (18 agosto 2026, sera)

1. **Modello curva: `Master × Filter`, niente curva di layer.** La curva di
   layer introdotta in G3 viene rimossa, non lasciata in parallelo. Motivo
   esplicito del fondatore: nel caso più comune (un layer, un filtro) curva-di-
   layer e curva-di-filtro farebbero lo stesso lavoro con due UI diverse —
   ridondanza concettuale, non potenza. Il layer resta un contenitore
   strutturale (ordine, raggruppamento visivo dei filtri), senza stato
   temporale proprio. Se in futuro servirà animare un gruppo di filtri insieme
   come unità, sarà un concetto nuovo ("group modulation"), non un ripescaggio
   della curva di layer — non è nel modello base ora.
2. **Libreria: bottone visibile come ingresso primario, non gesture.** La
   hit-zone da swipe-dal-bordo rischiava un conflitto reale con lo swipe
   orizzontale di cambio layer (H2) nella stessa area del canvas — e comunque
   una gesture invisibile come *unico* ingresso viola `docs/04` ("gesture mai
   senza backup visibile"). Resta un'affordance minimale, coerente con lo
   stile dell'app; l'apertura può comunque animarsi comprimendo il canvas
   (il linguaggio fisico non dipende dal trigger). Un gesto di swipe come
   acceleratore secondario è possibile in futuro, non è un requisito ora.
3. **Istanze multiple: numerazione progressiva (`#1`/`#2`) come fallback
   testuale, più uno stato visivo per card.** Niente naming custom nell'MVP.
   La card nello stack, oltre al numero, deve distinguersi a colpo d'occhio —
   la mini-preview dal vivo pensata per I5 si estende anche qui, non solo al
   pannello parametri.
4. **`EditProject` diventa il modello di persistenza reale, non solo un tipo
   isolato.** Confermato che chiavare `SharedPreferences` per id-di-tipo-
   filtro (lo schema di oggi) non regge le istanze multiple — non è un
   dettaglio di I4, è la correzione architetturale che I4 richiede prima
   ancora della UI. Ogni istanza persiste: `instanceId` univoco, `filterType`,
   parametri, curva propria, ordine/layer di appartenenza, `enabled`. La
   persistenza salva il progetto (`EditProject` serializzato), non più una
   collezione di chiavi piatte indipendenti.

### I1 — Libreria effetti via bottone (non gesture)

**Fatto e verificato (18 agosto 2026, notte)**: `openEffectLibraryButton`
sostituisce la sezione sempre visibile; `showEffectLibrary()` apre
`dialog_effect_library.xml` con la stessa `expandedEditorDialog()` di H3.
`availableFiltersAdapter` resta un campo persistente riattaccato a una nuova
`RecyclerView` a ogni apertura (spanCount 4, non più 2 — più righe visibili
nel pannello dedicato). Rimossa insieme la vecchia macchina toggle-menu morta
(`toggleLeftMenu()`/`toggleRightMenu()`, bottoni stub 1dp mai raggiungibili).
Tre test strumentati aggiornati per aprire il dialog prima di cercare la
RecyclerView al suo interno (`EffectLibraryCategoryTest`, `LayerActivationTest`,
`FilterPreviewTest`) — nuovo helper `findViewInCurrentWindow()` (Espresso)
per raggiungere view dentro un `Dialog`, dove `Activity.findViewById` non
arriva.

Implementa `docs/02` sezione 4, corretta secondo la decisione 2. Sposta
`availableFiltersRecycler` e i chip categoria fuori da `editorDetailsScroll`
in un pannello a comparsa, richiamato da un bottone/affordance visibile (non
più uno swipe dal bordo come ingresso unico). Il pannello può comunque
trascinare/comprimere leggermente il canvas all'apertura per restare coerente
col linguaggio fisico dell'app — l'animazione non richiede che il trigger sia
un gesto. Rimuove ~200dp di chrome sempre visibile dallo scroll principale —
il modo più diretto per alleggerire il punto 1 dell'audit senza ancora
toccare layer o curve.

### I2 — Editor di curva unificato e parametrico

**Fatto e verificato (18 agosto 2026, notte)**: `showExpandedCurveEditor(title, getCurve, setCurve, resetCurve, onDismiss)`
sostituisce la versione hardcoded sulla master; `showMasterCurveEditor()` la
chiama con `currentDropCurve`, `showFilterCurveEditor(filter)` (I3) con
`filter.curve`. `dialog_drop_curve_editor.xml` guadagna un id
(`curveEditorTitle`) sul titolo, prima statico "DROP\nCURVE".

Prerequisito per I3, più piccolo di quanto stimato prima (due consumatori,
non tre, dopo la decisione 1). `showExpandedCurveEditor()` oggi lavora solo su
`currentDropCurve` (la master), hardcoded. Va generalizzato a
`showExpandedCurveEditor(get: () -> DropCurve, set: (DropCurve) -> Unit, title: String)`
cosicché lo stesso dialog serva master e (I3) curva di filtro senza due
implementazioni. Usa `expandedEditorDialog()` di H3, già pronto.

### I3 — Curva per-filtro (sostituisce la curva di layer, non si aggiunge)

**Fatto e verificato (18 agosto 2026, notte)**: `AdaptiveFilter.curve` aggiunta,
`Layer.curve`/`FilterManager.setLayerCurve()`/`layerCurveView`/
`layerExpandButton` rimossi, `applyFilters()` ricalcola l'energia per filtro.
`copyParametersTo()` ora copia anche `curve` (sicuro: `DropCurve` ha
costruttore privato, effettivamente immutabile) — prepara I4 gratis. Bottone
"ENERGY CURVE" nel pannello parametri (`FilterParamsBottomSheet`, nuovo
parametro `onEditCurve`) apre l'editor generalizzato di I2 sulla curva del
filtro. `EditProject`: `LayerInstance` perde `curve`, `FilterInstance` lo
guadagna (default `FLAT`). Due nuovi test unitari rimossi perché
`applyFilters()` richiede un `Canvas`/`Bitmap` reale (non costruibile negli
unit test JVM anche con `returnDefaultValues`) — coperto invece da
`FilterCurveEditorTest` su device reale (apre l'editor generalizzato dalla
card dello stack, verifica che un filtro con curva OFF non faccia crashare un
altro giro di rendering). `EditProjectTest` riscritto sul nuovo modello.
Durante la verifica su device è emerso e risolto un crash nativo TFLite non
collegato a I3 in sé — vedi nota sotto I5.

`AdaptiveFilter` guadagna `var curve: DropCurve = DropCurve.preset(DropPreset.FLAT)`,
stesso pattern di `recordedMotion` — non tocca le classi concrete. Rimossi in
parallelo: `Layer.curve`, `FilterManager.setLayerCurve()`, `layerCurveView`/
`layerExpandButton` (l'accordion rotto), `LayerInstance.curve`. In
`FilterManager.applyFilters()` l'energia di un filtro diventa
`FrameClock.withEnergyOverride(masterEnergy * filter.curve.energyAt(normalizedTime))`
attorno a ogni singolo `filter.apply()` — il layer smette di partecipare al
calcolo dell'energia, resta solo contenitore/ordine. Tap lungo sulla card
filtro nello stack apre, tra i controlli espansi, questa curva tramite I2.
Chiude i punti 1/5 dell'audit con una semplificazione netta, non con un
livello in più da spiegare.

### I4 — Filtri ripetuti e `EditProject` come persistenza reale

**Fatto e verificato (18 agosto 2026, notte)**, esattamente come specificato
sotto — `activateFilter()` clona e assegna `instanceId`, la libreria mostra
un contatore (`×2`) e aggiunge sempre, lo stack numera le card ripetute,
`saveFilterSettings()`/`loadFilterSettings()` girano su `EditProject`
(chiavi `SharedPreferences` strutturate `edit_project_layer_{i}_filter_{j}_*`,
niente JSON — non serviva una dipendenza nuova per questo). `DropCurve`
guadagna `serialize()`/`deserialize()` (formato testo semplice, fallback a
FLAT su input corrotto). `EditProject.restoreLayers()` spostato da metodo di
istanza a funzione di companion (evita di costruire un `EditProject` fittizio
solo per chiamarlo) e corretto per **clonare** dal pool invece di mutare il
prototipo condiviso — con più istanze dello stesso tipo, mutare il prototipo
avrebbe fatto collassare tutte le istanze sullo stesso oggetto.

**Bug reale trovato e corretto durante la verifica**: `captureLayers()`
leggeva `filter.isActive` per `FilterInstance.enabled` — ma quel flag non è
una fonte di verità affidabile (un filtro costruito fuori da `FilterManager`,
come nei test, non lo ha mai `true`). Corretto: la presenza in
`layer.filters` implica già "attivo" per l'invariante di questo codebase,
`enabled` è ora sempre `true` alla cattura (`enabled` come campo resta per un
futuro "muta senza rimuovere", non rappresentato oggi).

**Scoperta architetturale reale durante la verifica su device**: ora che la
persistenza salva davvero la struttura multi-layer (prima collassava sempre
tutto in un layer di default), un test che lascia più layer sul device (es.
`LayerPagerTest`, che ne crea due e non li rimuove) inquina i test successivi
nella stessa sessione — `deactivateAll()` svuota i layer ma non li rimuove,
quindi `defaultLayer()` (sempre l'*ultimo* layer) può divergere da quello che
un test si aspetta di vedere. Non è un bug di I4, ma un effetto collaterale
reale del renderla vera: quattro test (`LayerActivationTest`,
`MotionRecordingTest`, `FilterCurveEditorTest`, `FilterSelectionTest`) sono
stati corretti per azzerare lo stato con `FilterManager.restoreLayers(emptyList())`
invece di `deactivateAll()` prima di partire — garantisce zero layer, non
solo zero filtri attivi. Nuovo test dedicato: `RepeatedFilterInstancesTest`
(tocca due volte la stessa tile, verifica modello — due oggetti distinti,
`instanceId` diversi, `activeInstanceCountFor == 2` — e UI — badge `×2`,
card numerate `#1`/`#2`).

Verificato: 46 unit test verdi (7 nuovi: cloning/instanceId/contatore in
`FilterManagerTest`, istanze multiple in `EditProjectTest`, round-trip curva
in `DropCurveTest`), 12 test strumentati verdi sul device reale, avvio pulito
confermato via logcat dopo reinstallo.

La modifica più grande delle cinque, ora esplicitamente due modifiche
accoppiate (decisione 4): il modello dati passa da singleton-per-tipo a
istanze multiple *e*, nello stesso passaggio, la persistenza passa da
`SharedPreferences` piatte a `EditProject` serializzato.

- `AdaptiveFilter.clone()` esiste già su ogni filtro ed è già usato in
  produzione (`buildFilterClonesFromParamState`, per gli snapshot immutabili
  per-frame dell'export) — il pattern è collaudato, manca solo applicarlo
  all'attivazione. `activateFilter()` non riusa mai l'istanza di catalogo:
  clona sempre (`prototype.clone()`), assegna un `instanceId` univoco separato
  dal `filterType`, e aggiunge il clone al layer. `availableFilters` resta il
  catalogo dei *tipi*, mai mutato.
- Fatto dopo I3 non a caso: la curva vive già sull'istanza, quindi `clone()`
  la porta con sé gratis — ogni istanza è indipendente fin dall'inizio, senza
  casi speciali da gestire qui.
- `AvailableFiltersAdapter`: l'indicatore "attivo" (pallino) diventa un
  contatore quando ci sono istanze multiple. Tap sulla tile aggiunge sempre
  una nuova istanza, mai un toggle. Rimozione resta solo dallo stack
  (swipe/×), mai dalla libreria — coerente con `docs/02` 4sexies.
- Card nello stack: numero progressivo (`KALEIDOSCOPE #1`/`#2`) più la
  mini-preview dal vivo condivisa con I5, così due istanze dello stesso tipo
  si distinguono anche senza leggere il testo.
- `EditProject`/`LayerInstance`/`FilterInstance` diventano il vero modello
  persistito: `FilterInstance` guadagna `instanceId`, `filterType` (l'attuale
  `id` diventa il tipo, non più l'identità), curva propria, `enabled`.
  `saveFilterSettings()`/`loadFilterSettings()` smettono di scrivere chiavi
  piatte per tipo e serializzano/deserializzano l'`EditProject` catturato
  (`captureLayers()`/`restoreLayers()` già esistono, vanno estesi alle nuove
  proprietà). Beneficio non richiesto ma diretto: è lo stesso modello che G7
  (JSON import/export per LLM esterni) userà — un JSON con due blocchi
  `signal_target` produce correttamente due istanze, non una sovrascritta.

### I5 — Preview del filtro: più grande, più vera, riusata nelle card

**Fatto e verificato (18 agosto 2026, notte)**: `filterPreview` sale sopra
nome/descrizione in `bottom_sheet_filter_params.xml` (180dp, era 120dp sotto);
`item_active_filter.xml` sostituisce l'icona statica con una `FilterPreviewView`
34dp (`ActiveFiltersAdapter` aggiornato). `FilterPreviewView` ora condivide
staticamente bitmap campione e keypoint di posa fra tutte le istanze (prima
ogni istanza decodeva la propria copia) — un solo calcolo, non uno per card.

**Crash reale trovato e corretto durante la verifica, in due giri**: il
calcolo della posa una tantum (`computeSamplePreviewPoseOnce()`) inizialmente
postava su `handler` (la `HandlerThread` "cameraThread"), diverso dal thread
principale su cui `model` viene creato in `initializeComponents()` — SIGSEGV
nativo dentro `NativeInterpreterWrapper.run`. Spostata l'esecuzione sul
thread principale (`Handler(Looper.getMainLooper())`, `postDelayed` di 400ms
solo per non bloccare il primo frame) ha risolto quel crash specifico, ma un
giro di verifica successivo (Piano v6, punto J) ne ha trovato uno **secondo,
più generale**: `processFrame()` (il percorso live di frame processing, che
gira sul proprio thread) e la nuova chiamata sul thread principale possono
finire per invocare `model.process()` **contemporaneamente** — stesso
crash nativo, causa diversa: non è solo affinità al thread di creazione, è
che l'interprete TFLite non è sicuro da chiamare in concorrenza da due
thread qualsiasi. Fix definitivo: un lock (`poseModelLock`, `synchronized`)
attorno a *ogni* chiamata a `model.process()` — in `processFrame()` e in
`detectPoseOnBitmap()` (usata sia dalla preview campione sia dall'export).
Nota per chi tocca `model`/`imageProcessor` in futuro: qualunque nuova
chiamata a `model.process()` deve passare da `synchronized(poseModelLock) { }`,
indipendentemente dal thread chiamante.

Indipendente dagli altri, si può fare in qualunque punto della sequenza —
ma ora è anche un prerequisito soft di I4 (la mini-preview nelle card delle
istanze multiple riusa lo stesso meccanismo). Due parti:

- Layout: `filterPreview` in `bottom_sheet_filter_params.xml` sale sopra nome
  e descrizione (prima cosa vista aprendo il pannello, coerente con
  "riconoscimento prima del ricordo" di `docs/04`), altezza aumentata. Una
  versione ridotta della stessa view va anche in `item_active_filter.xml`,
  al posto dell'icona statica, per distinguere istanze multiple a colpo
  d'occhio (decisione 3).
- Contenuto: eseguire la pose reale una volta sulla foto campione condivisa
  (`R.drawable.base`) invece di passare `poseKeypoints = null` — risolve
  `Skeleton`/`GlowDots`/`UrbanBoxes` immobili. Valutare se usare un frame del
  media importato del progetto corrente al posto della foto generica, quando
  disponibile: coerente con "rappresentazione continua dell'oggetto reale"
  (`docs/04`, Shneiderman).

### I6 — Undo/Redo (requisito MVP, non più debito)

**Fatto e verificato (19 agosto 2026)**. `EditorUndoStack`/`EditorSnapshot`
(nuovo file `project/EditorUndoStack.kt`, puro Kotlin, testabile in JVM senza
Android) — uno stack di snapshot immutabili (`LayerInstance` via
`EditProject.captureLayers()` + curva master) con push prima della mutazione
e pop per tornare indietro, esattamente come preventivato. Bottoni ↶/↷ nel
header dell'editor (48dp, legge di Fitts), disabilitati quando non c'è nulla
da annullare/ripetere.

**Ambito deciso esplicitamente**: un checkpoint per ogni azione *discreta*
(attiva/disattiva filtro, aggiungi/rimuovi/rinomina/riordina layer, reset
parametri, aggiungi/elimina punto curva, commit di una registrazione) — mai
per ogni tick di un drag continuo (slider, trascinamento di un punto curva,
trascinamento del target sul canvas). Registrare un checkpoint ad ogni tick
avrebbe riempito lo stack di snapshot quasi identici, rendendo "annulla" utile
solo per pochi millisecondi di gesto invece che per il gesto intero. Annullare
un drag continuo resta un miglioramento futuro, non fatto ora — documentato,
non dimenticato.

**Bug reale trovato scrivendo I6, non un difetto di I6 in sé**:
`FilterInstance` (introdotto in I4) non portava `recordedMotion` — ogni
`restoreLayers()` produceva cloni senza il movimento registrato. Prima di I6
non aveva conseguenze visibili (nessun codice chiamava `restoreLayers()` più
di una volta su un progetto con una registrazione già commessa), ma undo/redo
lo avrebbe cancellato silenziosamente ad ogni annullamento — esattamente ciò
che "editing non distruttivo" vieta. Corretto: `RecordedMotion` guadagna
`serialize()`/`deserialize()` (stesso pattern testuale di `DropCurve`),
`FilterInstance` guadagna il campo, `captureLayers()`/`restoreLayers()` lo
propagano. Beneficio collaterale: la registrazione ora sopravvive anche a un
riavvio dell'app (`saveFilterSettings()`/`loadFilterSettings()` condividono lo
stesso modello) — prima non lo faceva mai, gap preesistente mai notato perché
mai cercato.

Verificato: 52 unit test verdi (5 nuovi su `EditorUndoStack`, 2 su
`RecordedMotion.serialize()`/`deserialize()`, 1 sul round-trip di
`recordedMotion` in `EditProject`), 15 test strumentati verdi sul device
reale (`UndoRedoTest`: attiva un filtro, annulla, verifica sia sparito,
ripeti, verifica sia tornato), avvio pulito confermato via logcat.

`docs/04` segnalava l'assenza di undo come "punto debole aperto, non risolto
in questa passata". Il fondatore l'ha chiuso: undo/redo è un requisito MVP
esplicito (`docs/01`, "Sessione e attenzione"), non un rifinimento futuro —
una performance o una registrazione di movimento devono poter essere rifatte
senza conseguenze.

Va dopo I4 non per priorità ma per costo: oggi costruire undo significherebbe
invertire a mano mutazioni sparse su `FilterManager`/`Layer`/`AdaptiveFilter`
(stato mutabile, nessuno snapshot). Una volta che I4 rende `EditProject`
davvero la fonte di verità (immutabile, catturato ad ogni modifica), undo
diventa quasi gratuito: uno stack di snapshot `EditProject` con push prima di
ogni mutazione e pop per tornare indietro — lo stesso principio già usato per
`captureLayers()`/`restoreLayers()`, non un sistema nuovo da progettare da
zero. Costruirlo prima di I4, sullo stato mutabile attuale, sarebbe lavoro da
rifare.

### Deciso e scartato: modalità Studio/Live separate

Proposta e respinta nella stessa conversazione (18 agosto 2026, sera): una
"Studio Mode" con undo e una "Live Mode" senza, per rendere l'interazione
performativa "a rischio reale" come un vero set dal vivo. Il fondatore l'ha
scartata esplicitamente — introdurrebbe due modelli mentali diversi troppo
presto, e renderebbe l'interazione rischiosa artificialmente invece che per un
caso d'uso reale. Una vera modalità performance/live potrà avere senso quando
arriverà la camera live (Fase 3), derivata da quel caso d'uso concreto, non
prima e non per conto proprio. Fino ad allora: sempre non distruttivo, sempre
undo/redo, sempre ri-registrabile.

### Futuro (dopo aver stabilizzato editor e `EditProject`): archivio personale

Non MVP, ma esplicitamente voluto per dopo: salvare preset personali,
combinazioni di filtri, Drop Curve e performance registrate, così TheDrop
smette di essere "un'app con preset" e diventa "uno strumento con cui
sviluppo un mio linguaggio" (parole del fondatore). Naturale una volta che
`EditProject` è stabile (I4) e G7 (import/export JSON) esiste: un preset
personale è semplicemente un `EditProject` parziale salvato con un nome, la
stessa infrastruttura, nessun modello nuovo.

### Sequenza consigliata

**I5 → I1 → I2 → I3 → I4 → I6.** I5 prima di tutto perché I4 lo riusa
(mini-preview nelle card). I1 è il taglio di densità più diretto e non dipende
da nient'altro. I2 è prerequisito esplicito di I3. I3 semplifica (rimuove la
curva di layer) prima che I4 costruisca sul modello per-istanza. I4 rende
`EditProject` la fonte di verità, prerequisito diretto di I6 (undo a costo
quasi zero sopra snapshot immutabili invece che invertendo mutazioni sparse).
H4 slice 2 (editing del percorso registrato) resta valido e indipendente,
inseribile ovunque in questa sequenza a scelta del fondatore. L'archivio
personale resta esplicitamente fuori da questa sequenza, per dopo.

## Piano v6: feedback dopo I1-I5 (18 agosto 2026, notte inoltrata)

Il fondatore ha riprovato la build con I5/I1/I2/I3/I4 e dato 18 punti di
feedback. Il punto 18 fissa esplicitamente la priorità: (1) vera indipendenza
delle istanze, (2) layout/navigazione layer, (3) schermata di dettaglio
filtro, (4) separazione AI-analysis/rendering — prima di qualunque nuova
funzionalità. Quattro punti erano bug concreti, verificati leggendo il
codice, non solo impressioni:

1. **Istanze non davvero indipendenti tra layer (punto 1)** — causa trovata:
   `FilterManager.defaultLayer()` restituisce sempre `layers.last()`,
   ignorando quale layer l'utente sta *guardando* (`currentLayerIndex`, che
   vive nell'Activity, non in `FilterManager`). Il modello dati di I4 è
   corretto (due istanze cloni indipendenti esistono già, verificato da
   `RepeatedFilterInstancesTest`) — il problema è che una nuova attivazione
   finisce sempre nell'ultimo layer creato, mai in quello attualmente
   visibile, quindi "aggiungi Kaleidoscope al Layer 3" spesso non fa quello
   che sembra.
2. **Rimozione filtro non funziona in pratica (punto 5)** — causa trovata:
   `if (!isMediaPlayback) itemTouchHelper.attachToRecyclerView(filtersRecycler)`
   collega lo swipe-per-rimuovere **solo quando `isMediaPlayback` è false**.
   L'editor viene lanciato sempre con `isMediaPlayback = true` in ogni uso
   reale (ogni intent di questa sessione lo conferma) — lo swipe-to-remove
   non ha mai funzionato nel percorso reale dell'app. Probabile residuo di
   una vecchia modalità camera live mai ripulita.
3. **Preview del filtro deformata (punto 3)** — causa trovata:
   `FilterPreviewView.onDraw()` fa `destRect.set(0f, 0f, width, height)` e
   disegna lì il buffer — uno stretch che ignora l'aspect ratio del campione
   ogni volta che le proporzioni della view non coincidono con quelle della
   foto. Serve un rettangolo "fit" (letterbox), non riempire i bound.
4. **"Unlimited Skeleton" non è mai davvero illimitato (punto 14)** — causa
   trovata: in modalità "Dalla Testa", `drawFromHeadMode()` fa
   `targetKeypoints.take(linesCount.coerceAtMost(targetKeypoints.size))` —
   `targetKeypoints` ha solo 12 elementi (i keypoint del corpo esclusa la
   testa). Oltre 12, aumentare lo slider (che arriva comunque solo a 15) non
   ha alcun effetto visivo — il tetto reale è 12, silenzioso.

**Scoperta architetturale più ampia del previsto (punto 12)**: il fondatore
segnalava che i filtri AI "sembrano" lavorare sull'output dei filtri
precedenti. Verificato con precisione: la **pose è già corretta** — calcolata
una volta per frame su `sourceBitmap` (il frame originale non filtrato)
prima che qualunque filtro disegni, sia nel percorso live
(`processFrame()`) sia nell'export (`renderBitmapWithFilters()`, parametro
`src`). Il problema reale è più generale e più serio: **`FilterManager.applyFilters()`
passa lo stesso `bitmap` (l'originale pristino) a *ogni* filtro dello stack**,
non l'accumulo di ciò che i filtri precedenti hanno già disegnato sul
`canvas` condiviso. Filtri che trasformano l'intero frame leggendo da
`bitmap` (`BlurFilter`, `ColorAdjustmentFilter`, `UrbanBoxesFilter`,
`ChromaticAberrationFilter`, `PixelSortFilter`, `KaleidoscopeFilter`)
ricalcolano sempre la loro trasformazione a partire dall'originale e la
disegnano sopra tutto il canvas — quindi **l'ordine tra due filtri
full-frame non ha mai avuto effetto visivo**: l'ultimo della pila sovrascrive
semplicemente quello che i precedenti avevano disegnato. Solo i filtri che
disegnano overlay parziali (Skeleton, Glyph Field, Signal Target, Kaleidoscope
per la parte non full-frame) compongono correttamente perché non coprono
l'intero frame. Non è un bug isolato dell'AI: è un bug di composizione della
pipeline che l'AI eredita. Va corretto nel motore (`FilterManager.applyFilters`
e la sua copia nell'export, `renderBitmapWithFilters`), non nei singoli
filtri, e verificato su entrambe le pipeline — per questo è un intervento a
parte (J8), non una riga nel giro dei bugfix immediati.

### Bugfix immediati (J1-J5, stessa sera)

**Fatto e verificato (18-19 agosto 2026, notte)**, tutti e cinque. Verificato:
47 unit test verdi (2 nuovi per J1 in `FilterManagerTest`), 14 test
strumentati verdi sul device reale (4 nuovi: `LayerTargetedActivationTest`
per J1, `FilterRemoveButtonTest` per J4, più due riscritti dove necessario),
avvio pulito confermato via logcat dopo reinstallo.

- **J1**: `defaultLayer()` sostituito da un target esplicito — l'attivazione
  da libreria usa il layer attualmente in vista (`currentLayerIndex`), non
  l'ultimo creato. Chiude il punto 1.
- **J2**: rimossa la condizione `!isMediaPlayback` sullo swipe-to-remove.
  Chiude il punto 5 (metà — l'altra metà è RESET/REMOVE/CLOSE nel dettaglio,
  vedi J4).
- **J3**: `FilterPreviewView` calcola un rettangolo fit (letterbox), non
  riempie i bound. Chiude il punto 3 (preview).
- **J4**: dettaglio filtro — titolo mostra l'istanza (`KALEIDOSCOPE #2`, non
  solo `KALEIDOSCOPE`), bottone `REMOVE` accanto a `RESET`/`CLOSE`, testo
  Choice/Spinner forzato scuro (leggeva dal tema, invisibile sul contenitore
  chiaro — la causa concreta trovata per "colori poco leggibili"), curva
  compatta (sola lettura, tap sull'overlay trasparente apre l'editor esteso
  di I2) al posto del bottone testuale "ENERGY CURVE". Chiude i punti 3, 4, 5
  (metà restante).
- **J5**: rimosso "SAVE CURRENT FRAME" dal flusso principale (nascosto, non
  cancellato — "per il momento" del fondatore); bottoni TARGET/RECORD
  affiancati 50/50 invece che impilati a piena larghezza, testo dinamico
  accorciato (il nome del filtro non si ripete più lì, la card selezionata
  nello stack lo mostra già). Chiude i punti 6, 9.
- **Punto 8/16** (piccoli, entrati nello stesso giro): home — rimossa
  l'etichetta gergale "SOURCE SELECTOR" e la seconda ripetizione di "IMPORT"
  come accento; ogni dialog espanso (libreria, parametri, curva) usa ora la
  stessa freccia "←" come controllo di chiusura, invece di ✕/CLOSE/OK
  incoerenti tra loro.

**Due crash reali trovati e corretti durante la verifica, non collegati ai
bug sopra**: primo, `computeSamplePreviewPoseOnce()` (I5) chiamava il
modello di posa da un thread diverso da quello di creazione — SIGSEGV
nativo. Corretto spostandolo sul thread principale. Secondo, più generale,
trovato in un giro di verifica successivo: `processFrame()` (percorso live)
e quella stessa chiamata potevano finire per invocare `model.process()`
**in concorrenza** da due thread — stesso crash, causa diversa (non
affinità al thread di creazione, sicurezza di accesso concorrente). Corretto
con un lock (`poseModelLock`) attorno a ogni chiamata al modello, in
`processFrame()` e `detectPoseOnBitmap()`. Vedi anche la nota sotto I5.

**Bug di test scoperti durante la verifica, utili per chi scrive nuovi test
su questa UI**: `notifyDataSetChanged()` su un `RecyclerView.Adapter` non
ribinda sincronamente — programma un layout pass per il frame successivo.
Controllare `View.isSelected`/testo subito dopo un `performClick()` che
scatena un `notifyDataSetChanged()`, nello stesso blocco `scenario.onActivity`,
legge lo stato *prima* del rebind. Serve un `Thread.sleep()` reale tra
l'azione e la verifica, in un blocco `onActivity` separato — lo stesso
principio già seguito altrove in questa suite, qui riscoperto perché
`FilterSelectionTest` non lo rispettava.

### J6 — Redesign navigazione layer (punto 7)

**Fatto e verificato (19 agosto 2026)**, come specificato: frecce su/giù
rimosse dalla card di editing (`item_active_layer.xml`) — il riordino non è
più duplicato lì. Nuovo bottone "≡ OVERVIEW" apre `dialog_layer_overview.xml`,
la vista a mazzo mai costruita in H2: lista verticale di tutte le card layer
(`LayerOverviewAdapter`), ciascuna con numero d'ordine, nome, riepilogo dei
filtri contenuti (nomi troncati) ed evidenziazione se è il layer attualmente
in vista nel pager — le tre cose richieste dal fondatore ("quale è attivo →
cosa contiene → dove si trova") tutte visibili senza aprire nulla. Trascinare
riordina (`ItemTouchHelper` UP/DOWN più `onChildDraw` per il colore durante lo
swipe), swipe sinistra elimina, swipe destra duplica — sfondo colorato
(rosso/acid) durante il trascinamento per anticipare l'azione, coerente con
"azioni contestuali" del fondatore senza costruire un pannello di bottoni
rivelati a due stadi. Tap seleziona il layer e torna al pager su quello.
Tenendo premuto il nome si rinomina (riusa `promptRenameLayer` già
esistente).

`FilterManager.duplicateLayer(layerId)` (mai costruito da H2) clona il layer
e ogni istanza filtro al suo interno — nuovo `instanceId` per ciascun clone,
stesso principio di `activateFilter` — inserito subito dopo l'originale, non
in coda.

**Un solo checkpoint di undo per gesto di trascinamento**, non uno per ogni
posizione attraversata: `onMove()` di `ItemTouchHelper` scatta più volte
durante un singolo trascinamento (una volta per ogni card superata), quindi
il checkpoint si registra in `onSelectedChanged()` all'inizio del gesto, non
dentro `onMove()` — stesso principio già stabilito per i drag continui in I6.

Verificato: 2 nuovi unit test su `duplicateLayer` (54 totali), 16 test
strumentati verdi sul device reale (`LayerOverviewTest`: apre l'overview,
verifica che elenchi entrambi i layer, seleziona il primo e conferma che il
pager torni su quello — trascinamento e swipe sono verificati a livello
`FilterManager` in `FilterManagerTest`, simulare un vero gesto di drag/swipe
in un test strumentato è fragile), avvio pulito confermato via logcat.

### J7 — Recording sincronizzato alla durata reale + barra visibile (punto 2)

**Fatto e verificato (19 agosto 2026)**. `startMediaPlayback()`'s loop
rileva il wrap (`positionMs > playbackDurationMs`, lo stesso punto che già
riportava la posizione a 0 per il loop infinito di G1) e, se una
registrazione è in corso, la ferma e la committa automaticamente — nessuna
registrazione può più spannare più di un giro, chiudendo il rischio di
campioni fuori ordine in `RecordedMotion` descritto sopra. La chiamata gira
su `runOnUiThread` (il loop di playback vive su un thread proprio,
`isRecordingMotion`/`motionRecordingBuffer` si toccano altrove solo dal
thread principale).

Barra dedicata "0s ━━━━━ Ns" (`recordingTimelineRow`), visibile solo mentre
`RECORD MOVEMENT` è attivo, aggiornata alla stessa posizione normalizzata
della curva ma su una view separata — pensata per restare visibile mentre il
pollice è occupato sul canvas e la curva compatta (più in alto, dentro uno
scroll) potrebbe non esserlo.

Verificato: 55 unit test invariati (nessuna logica pura nuova da testare in
isolamento — il rilevamento del wrap è una condizione a una riga già
verificata dal test strumentato), 17 test strumentati verdi sul device reale
(`MotionRecordingAutoStopTest`: registra con una durata di 1 secondo apposta
breve, aspetta che il loop giri, conferma che la registrazione si sia fermata
da sola), avvio pulito confermato via logcat.

### J8 — Correzione della composizione filtri full-frame (punto 12)

**Fatto e verificato (19 agosto 2026)**. La scoperta architetturale sopra
era in realtà una collezione di quattro bug distinti, tutti nello stesso
punto della pipeline: chi chiama `FilterManager.applyFilters()` (o la sua
copia nell'export) decide, passando un bitmap o un altro, se i filtri
compongono o si sovrascrivono — `applyFilters()` stessa era già corretta,
compone bene se il `Canvas` e il bitmap "da leggere" sono lo stesso oggetto.

1. **Composizione (la scoperta principale)**: i tre punti di rendering live
   (`processFrame()`, `capturePhoto()`, il gestore ormai nascosto di "Save
   Current Frame") passavano a `applyFilters()` una copia pristina
   (`sourceBitmap`) invece del bitmap che il `Canvas` stava già disegnando
   (`outputBitmap`/`processed`/`processedBitmap`). Corretto passando lo
   stesso bitmap come sorgente di lettura *e* come backing del canvas in
   tutti e tre — un filtro full-frame ora legge davvero il lavoro di quello
   prima di lui, non l'originale.
2. **Stesso bug nell'export**: `renderBitmapWithFilters()` non chiama
   `applyFilters()` — ha un proprio ciclo (`clones.forEach { cf.apply(canvas,
   src, pose) }`) che duplicava esattamente lo stesso errore (`src` pristino
   invece di `out`, il bitmap dietro il canvas). Corretto allo stesso modo.
3. **Curva per-filtro e recorded motion assenti dall'export**: mentre
   correggevo l'export, trovato che il suo ciclo non applicava mai
   `FrameClock.withEnergyOverride(masterEnergy * curva del filtro)` né
   riproduceva `recordedMotion` — la curva per-filtro di I3 e le performance
   registrate di H4 (`RECORD MOVEMENT`) venivano quindi ignorate in fase di
   export, pur essendo visibili in preview. Corretto rispecchiando esattamente
   la logica di `applyFilters()` (stesso ordine: energia del filtro dalla sua
   curva, poi posizione da `recordedMotion`, poi `apply()`). Chiude anche una
   parte del disallineamento preview/export che `AGENTS.md` vieta.
4. **Snapshot dei parametri per l'export indicizzato per tipo, non per
   istanza**: `captureFilterState()`/`buildFilterClonesFromParamState()`
   usavano `filter.id` (condiviso da tutte le istanze dello stesso tipo,
   es. due Kaleidoscope) come chiave, invece di `filter.instanceId` — con due
   istanze attive dello stesso filtro, la seconda in fase di cattura
   sovrascriveva silenziosamente i valori della prima nella stessa mappa.
   Bug di I4 (istanze ripetute) mai emerso perché mai testato in export.
   Corretto su entrambi i lati (cattura e lettura) con `instanceId`; il clone
   ora eredita anche `instanceId` e `recordedMotion` dall'istanza viva, non
   solo i parametri.

Verificato: 56 unit test invariati (nessuna logica pura nuova — tutta la
correzione è nel cablaggio di quale bitmap/chiave passare, non in nuovo
calcolo isolabile), 18 test strumentati verdi sul device reale (17
invariati + 1 nuovo, `FilterCompositionTest`: impila due
`ColorAdjustmentFilter` con lo stesso `brightness`, applica
`FilterManager.applyFilters()` su un bitmap grigio uniforme e verifica che
il pixel risultante rifletta *due* applicazioni in sequenza — 100 → 140 →
180 — non una sola sovrascritta dall'altra), avvio pulito confermato via
logcat dopo reinstallo.

### J9 — ROI per filtri AI, zone predefinite (punto 11, G5 del piano v3)

**Fatto e verificato (19 agosto 2026)**. Ambito confermato con una ricerca
mirata prima di implementare: solo tre filtri leggono davvero i keypoint
della posa (`SkeletonFilter`, `GlowDotsFilter`, `UrbanBoxesFilter` —
`requiresPose = true`, l'unico segnale che `FilterManager.activeFiltersRequirePose()`
guarda), il modello (MoveNet Lightning, singola persona) restituisce sempre
coordinate in pixel già scalate al frame intero, e non esisteva alcuna
infrastruttura ROI/crop precedente. Approccio scelto — **limitare il
disegno, non l'inferenza**: ritagliare il bitmap prima del modello avrebbe
richiesto ri-scalare le coordinate all'indietro per ogni filtro consumer;
invece ogni filtro fa `canvas.save(); canvas.clipRect(zona); ...disegno
invariato...; canvas.restore()` — stesso pattern già usato da
`GlyphFieldFilter` per la propria regione, quindi niente di nuovo
nell'engine, la posa resta calcolata sull'intero frame come sempre.

Quattro zone (`RoiZone`, oggetto condiviso in `AdaptiveFilter.kt`): intero
frame (default, nessun clip — comportamento identico a prima di J9),
metà sinistra, metà destra, rettangolo (centro X/Y, larghezza, altezza,
tutti normalizzati 0..1). Registrazione opt-in via
`AdaptiveFilter.registerRoiZoneParameters()`, chiamata solo dai tre filtri
sopra — un filtro non-AI (`ColorAdjustmentFilter`, `PixelSortFilter`...)
non vede la voce, niente disordine per chi non ne ha bisogno (punto 18).
Zona e rettangolo sono `FilterParameter.Choice`/`Slider` generici: persistenza
(`EditProject.captureLayers`), undo/redo ed export (`renderBitmapWithFilters`,
già instradato da J8 su `filter.parameters` grezzo) li coprono gratis,
zero cablaggio nuovo.

**UI**: `FilterParamsBottomSheet` mostra "Zona (ROI)" come qualunque altro
Choice, ma nasconde i quattro slider del rettangolo finché non si sceglie
"Rettangolo" — mostrarli sempre sarebbe stato l'esatto disordine che il
punto 4/18 del feedback chiedeva di evitare. Filtrati solo in `buildParametersUI()`
(lettura display, non tocca `filter.parameters` grezzo usato da persistenza
ed export); la selezione della zona ricostruisce subito la UI per
rivelarli/nasconderli, senza debounce — l'azione deve sentirsi diretta.

Verificato: 60 unit test (4 nuovi, `RoiZoneTest` — registrazione/default,
`clone()` copia zona e rettangolo, `resetParameters()` torna a "intero
frame", i filtri non-AI restano senza la voce), 21 test strumentati verdi
sul device reale (3 nuovi: `FilterRoiZoneTest` prova col pixel che una zona
"metà sinistra" mostra un punto dentro e ritaglia quello fuori, mentre
"intero frame" li mostra entrambi — comportamento pre-J9 invariato;
`FilterRoiZoneUiTest` prova che gli slider del rettangolo restano nascosti
finché non si sceglie "Rettangolo", poi appaiono), avvio pulito confermato
via logcat dopo reinstallo.

**Nota architetturale per il punto 13 (ROI multipli per persone diverse)**:
il modello è single-pose (MoveNet Lightning) — il blocco non è nella ROI ma
nel modello stesso, che restituisce un solo scheletro. Servirebbe un
modello multi-pose e `poseKeypoints: FloatArray?` diventare una lista di
rilevamenti, cambio più grande di un giro di ROI. Non in scope per J9.

### J10 — Unlimited Skeleton: tetto silenzioso e stili di linea (punti 14, 15)

**Fatto e verificato (19 agosto 2026)**. Due correzioni distinte, stesso filtro.

**Punto 14 — il tetto a 12 non era mai un bug di calcolo, era un `take()`
che tronca**: `drawFromHeadMode()` in modalità "Linee Multiple" faceva
`targetKeypoints.take(linesCount.coerceAtMost(targetKeypoints.size))` —
`targetKeypoints` ha sempre 12 elementi (i keypoint del corpo, esclusa la
testa), quindi oltre 12 lo slider (che arrivava comunque solo a 15) non
cambiava nulla, silenziosamente. Corretto **ciclando** sui 12 bersagli
invece di troncare: `targetKeypoints[index % targetKeypoints.size]`, con
`index` (non l'indice modulo) a guidare curvatura/opacità/spessore in
`drawUrbanCurveLine` — la linea 13 ricade sullo stesso arto della linea 1,
ma con forma e trasparenza proprie, non un doppione invisibile. Slider
alzato da un tetto naturale di 15 a 24 (due giri completi dei 12 bersagli),
non letteralmente infinito per restare leggero su device non di fascia
alta. Rimossa `drawMultipleHeadLines()`, una bozza precedente della stessa
funzione mai chiamata da nessuna parte — dello stesso bug, mai corretta,
semplicemente abbandonata.

**Punto 15 — stili di linea preset**: nuovo parametro "Stile Linea"
(`Choice`, quattro opzioni: Curva/Retta/Onda/Spezzata) su `drawUrbanCurveLine`,
la primitiva di disegno condivisa da entrambe le modalità (Normale e Dalla
Testa) — uno stile vale per tutto il filtro, coerente con "preset per ora,
non configurazione per singola linea" del fondatore. "Curva" riproduce
esattamente la curva cubica caotica originale ed è il default: zero
cambiamento visivo per chi non tocca il parametro. "Retta" è una linea
diretta. "Onda" e "Spezzata" sono nuove funzioni (`appendWaveSegments`,
`appendBrokenSegments`) che campionano la linea in segmenti con offset
perpendicolare, rispettivamente sinusoidale animato nel tempo e casuale ad
angoli vivi — entrambe ancorano l'ultimo segmento esattamente al keypoint
di arrivo, così le linee restano agganciate al corpo indipendentemente
dallo stile.

Verificato: 62 unit test (3 nuovi, `SkeletonFilterParamsTest` — registrazione
di `lineStyle` e default, `headLinesCount.max` oltre i 12 bersagli, `clone()`
copia lo stile scelto), 23 test strumentati verdi sul device reale (2 nuovi
— `SkeletonUnlimitedLinesTest`: con lo stesso seed di `RandomProvider` e lo
stesso `FrameClock`, 24 linee dipingono più pixel non-fondo di 12, cosa
impossibile prima del fix (erano pixel-identiche, stesso `take(12)`
consumato allo stesso modo); `SkeletonLineStyleTest`: ognuno dei tre stili
alternativi produce un bitmap diverso dal default "Curva" a parità di
keypoint/seed), avvio pulito confermato via logcat dopo reinstallo. Una
run su quattro della suite completa ha avuto un fallimento isolato in
`FilterRoiZoneUiTest` (J9, non toccato da J10) risolto al retry — non
riproducibile né in isolamento né nelle run successive, sembra un flake da
carico del device con 23 test di fila piuttosto che una regressione.

### J11 — Home: sfondo vivo e reattivo al tocco (punto 17)

**Fatto e verificato (19 agosto 2026)**. Il drift lento da inattivo esisteva
già (`backgroundScale`, zoom 1.02→1.10 su 28s, mai documentato come parte
di J11 finché non l'ho riletto con attenzione) — mancava solo la parte
reattiva al tocco. Aggiunta in `UrbanCameraSelectionActivity.kt`:
un bagliore verde acido (`Brush.radialGradient`, `BlendMode.Plus`) che
segue il dito mentre si tocca lo sfondo, più un lieve richiamo
dell'immagine stessa verso il punto toccato (qualche pixel di
`translationX/Y` nello stesso `graphicsLayer` del drift, pesato da
`liquidAlpha`) — si dissolve con un tween di 900ms al rilascio.

**Nessuno shader**: ho scartato deliberatamente un vero `RuntimeShader`
AGSL (rifrazione per-pixel) perché richiede Android 13+ — sotto quella
soglia avrebbe richiesto un fallback separato, doppia manutenzione e
doppia superficie di rischio, proprio sui device meno recenti che il
fondatore ha chiesto di proteggere. La versione scelta usa solo primitive
Compose (`radialGradient`, `graphicsLayer`) — stesso costo su ogni Android
supportato (minSdk 24), senza `if (Build.VERSION.SDK_INT >= ...)` da
mantenere. Il tocco sulla CTA "IMPORT MEDIA" resta intatto senza bisogno di
escluderlo esplicitamente: il suo `clickable` consuma il tocco prima che
arrivi al `pointerInput` dello sfondo, sotto di lui nello z-order —
verificato sul device (tap sul bottone apre ancora il selettore file di
sistema, nessun bagliore appare).

**Nota tecnica**: la Compose BOM di questo progetto (`2022.10.00`, Foundation
1.3.0) non ha ancora `awaitEachGesture` né `GraphicsLayerScope.size` (arrivati
in versioni successive) — usato `forEachGesture` + `awaitPointerEventScope`
per il gesto, e la dimensione del contenitore tracciata a mano con
`Modifier.onSizeChanged` invece che letta da `graphicsLayer`.

**Misurato, non solo prototipato** (`dumpsys gfxinfo` sul device reale,
tre drag consecutivi sullo sfondo): 478 frame renderizzati, **1 solo frame
"janky" (0,21%)** secondo la metrica moderna, 99° percentile 21ms CPU / 7ms
GPU — il tocco reattivo non introduce un costo percepibile. Verificato
anche manualmente via screenshot (tap breve, hold prolungato, drag) per
confermare bloom/segue-il-dito/dissolvenza visivamente, non solo a numeri.

**Nota di processo**: durante la verifica manuale un `adb shell am start`
senza `-S` ha riportato in primo piano un vecchio task con l'editor sopra
la Home (un progetto reale con una foto e una curva già impostati, non
toccato) invece di lanciare la Home pulita — non un bug del codice, un
artefatto di come `am start` risolve un task già esistente. Da qui in poi
i controlli di "avvio pulito" per verifiche future userebbero `am start -S`
(force-stop prima di avviare) per evitare di ripescare stack vecchi.

Verificato: nessun nuovo unit/instrumented test (0 unit test nuovi, 0
strumentati nuovi — cambio isolato a un Composable, la logica pura che
c'è (interpolazioni/spring) è configurazione dichiarativa di Compose, non
codice da testare in isolamento; il comportamento reale è stato verificato
via screenshot + `gfxinfo` sul device, come da richiesta esplicita del
fondatore di "misurare prima di considerarlo fatto"), 62 unit test e 23
test strumentati preesistenti invariati, avvio pulito confermato via
logcat dopo reinstallo.

Punto 8 (freccia Back coerente) e punto 16 (copy della home) sono piccoli
abbastanza da entrare nel giro immediato insieme a J1-J5, non hanno una voce
propria.

Con J11 si chiude l'intero Piano v6 (J1-J11), derivato dal feedback UX/UI
del fondatore del 18-19 agosto 2026.

## Roadmap

### Fase 0 — baseline

- ~~Congelare le tre activity camera e scegliere una sola direzione.~~ Fatto (10 agosto 2026) — vedi "Debito tecnico" sopra.
- Aggiornare toolchain e allineare namespace/applicationId. **Toolchain fatto** (10 agosto 2026): Gradle 7.5→8.7, AGP 7.4.2→8.6.0, Kotlin 1.7.20→1.9.24, Compose Compiler 1.3.2→1.5.14, compileSdk 33→34, targetSdk 32→34, rimosso il repository `jcenter()` morto dal 2022. Build e 15 test verdi confermati sul toolchain nuovo. **Namespace non allineato**: resta `com.programminghut.pose_detection` mentre l'applicationId è `com.thedrop.urbancamera`. Non è un fix meccanico a basso rischio — è una decisione di prodotto ancora aperta, perché `AGENTS.md` esclude sia "pose_detection" sia "Urban Camera" come brand utente-facing, quindi il namespace target non è né l'uno né l'altro. Rinominare il package Kotlin tocca ogni file del progetto (dichiarazioni `package`, import, manifest, riferimenti al binding del modello ML); farlo prima di sapere il nome definitivo del pacchetto significherebbe rifarlo due volte. Decisione richiesta al fondatore: qual è il package name definitivo (es. `com.thedrop.app`)?
- ~~Aggiungere test smoke dell'import corrente e fixture media piccole.~~ Fatto (10 agosto 2026): `app/src/androidTest/java/com/programminghut/pose_detection/ImportSmokeTest.kt` lancia `UrbanCameraSelectionActivity` e `UrbanCameraActivityRefactored` con lo stesso intent che produce `openEditor()`, usando `dot_small.png` (113×115, già in `res/drawable`) come fixture via URI `android.resource://`, evitando permessi di galleria. Verifica solo che l'activity raggiunga `RESUMED` senza crash — è uno smoke test, non copre la logica dei filtri. Verificato verde su device reale (`./gradlew connectedDebugAndroidTest`).

### Fase 1 — editor import-first

- Introdurre `EditProject`, repository e timeline evaluator. **Iniziato (10 agosto 2026)**: `project/EditProject.kt` esiste come modello immutabile puro (`EditProject`, `SourceMedia`, `FilterInstance`, `AudioPolicy`, `ExportSettings`), con `EditProject.captureFilters()` per fare uno snapshot dello stack filtri live e `restoreFilterOrder()` per riapplicarlo. `energyEnvelope` riusa `DropCurve` esistente invece di introdurre un secondo tipo envelope parallelo (lo sketch storico di questo documento parlava di `ModulationEnvelope`/`ControlPoint`: superato, `DropCurve` è già quel modello). Cinque test unitari coprono cattura, restore, casi di ID/parametro sconosciuto e round-trip. **Non ancora fatto**: nessun codice esistente costruisce o consuma un `EditProject` — `FilterManager`/`UrbanCameraActivityRefactored` restano lo stato live invariato. Mancano ancora `ProjectRepository` (persistenza su disco/Room) e `TimelineEvaluator` (valutazione per timestamp che preview/export dovranno condividere). Wiring reale rimandato all'adozione di Media3, per non toccare due volte la pipeline di preview/export.
- Sostituire playback manuale con Media3.
- Costruire stack filtri e Drop Curve con progressive disclosure.
- Rendere deterministici seed, clock e parametri.
- Portare durata, filtro enabled/bypass, ROI e mapping Energy nel progetto immutabile.
- Aggiungere segmenti step/smooth e persistenza delle curve.

### Fase 2 — export affidabile

- Migrare a Media3 Transformer con un solo effetto rappresentativo. **Proof of concept isolato fatto (10 agosto 2026)**: `app/src/androidTest/java/com/programminghut/pose_detection/media3poc/Media3TransformerPocTest.kt` dimostra su device reale che `Transformer` prende un'immagine, applica un `RgbMatrix` (`Contrast`, built-in Media3), esporta un MP4 e supera la validazione strutturale di `MediaFileValidator` già in uso per l'export legacy. **Non è ancora wiring reale**: nessun codice dell'app chiama questo path, resta isolato in `androidTest` finché non è pronto per sostituire l'export corrente.
  - Dipendenza: `androidx.media3:media3-{transformer,effect,common,exoplayer}:1.4.1`, non l'ultima (1.11.0): dalla versione con requisito compileSdk 36 in su, Media3 richiede AGP 9, il salto che il fondatore ha scelto di rimandare quando abbiamo aggiornato il toolchain. 1.4.1 compila pulito contro compileSdk 34/AGP 8.6.0 senza altri compromessi. Quando si farà il salto a compileSdk 36/AGP 9, aggiornare anche Media3.
  - Due problemi reali trovati e risolti, utili per chi estende questo path: (1) `MediaItem.fromUri()` da solo non basta per instradare un'immagine su `ImageAssetLoader` — bisogna impostare esplicitamente `MediaItem.Builder().setMimeType(MimeTypes.IMAGE_PNG)`, altrimenti Media3 cerca una traccia video e fallisce con "no track to output"; (2) l'encoder hardware rifiuta dimensioni dispari (richiede YUV420 pari) — qualsiasi foto sorgente può avere dimensioni dispari, quindi un effetto `Presentation.createForWidthAndHeight(...)` per forzare dimensioni pari è necessario in produzione, non solo per la fixture di test.
  - **Ancora da fare prima che sia utilizzabile davvero**: un `RgbMatrix` custom che legga `DropCurve.energyAt(presentationTimeUs)` invece di un valore statico (oggi `Contrast(0.5f)` è fisso, non modulato) — è il pezzo che dimostrerebbe davvero "stesso `EditProject`/inviluppo guida preview ed export"; mappare i parametri reali di `ColorAdjustmentFilter` (contrasto, saturazione, luminosità, hue, tint) sull'effetto GL; poi solo dopo, sostituire il path `MediaMetadataRetriever`/`MediaRecorder` esistente.
- Aggiungere worker, queue, cancellazione e validazione automatica.
- Estendere a tutti i filtri solo dopo aver verificato parità preview/export.

### Fase 3 — profondità creativa

- Audio source keep/mute/replace.
- Preset avanzati e modulazione per filtro.
- Cache landmark e migrazione MediaPipe.
- Camera live sulla stessa architettura.
- Browser effetti categorizzato, `Glyph Field` ottimizzato e altri filtri type/edge/distort.
- `RECORD CONTROL` con keyframe touch valutati sui presentation timestamp.

### Fase 4 — ricerca

- Beat/onset detection on-device.
- Audio-reactive modulation.
- Object detection, segmentation e modelli aggiuntivi curati dal prodotto.
- Tracking automatico di persona/oggetto/regione con perdita e riaggancio espliciti.

## Piano v7: feedback dopo J1-J11 (19 agosto 2026)

Con J1-J11 chiuso, il fondatore ha portato un secondo giro di feedback — 14
punti, esplicitamente già ordinati per priorità dal fondatore stesso
(sezione 14 del suo documento). Struttura di questo piano: K1-K6 sono "da
migliorare subito" (stesso ordine dato dal fondatore), K7-K10 "da
prototipare", K11 "da investigare tecnicamente", K12 esplicitamente **da
non implementare** finché non esiste una spec separata, K13 un compito
piccolo e indipendente (immagine di test).

Principio dichiarato dal fondatore che guida tutto il piano, non solo i
singoli punti: **media → target → effect → movement → time** (più avanti,
**→ sound**, quando l'audio sarà progettato) — ogni nuova funzionalità deve
convergere in questo sistema unico, non diventare un effetto isolato.

### K1 — Home: drift orizzontale + increspatura d'acqua vera (punto 1)

**Fatto e verificato (19 agosto 2026)**. Sostituisce J11 su entrambi i
comportamenti, come previsto, non li affina:

- **Idle**: lo zoom di J11 (scala 1.02→1.10 su 28s) sostituito da un pan
  orizzontale (`translationX` da −22 a +22px, 46s, `RepeatMode.Reverse`) —
  scala fissa a 1.06 (non più animata) per dare il margine necessario al
  pan senza scoprire i bordi dell'immagine ritagliata da
  `ContentScale.Crop`. Verificato che a scala 1.06 il margine reale
  (~32px per lato su uno schermo di 1084px) copre ampiamente i ±22px di
  traslazione, nessun bordo visibile nemmeno vicino agli estremi
  dell'animazione.
- **Touch**: sostituito il bagliore di J11 (`radialGradient` +
  `BlendMode.Plus`) con una vera deformazione via `android.graphics.RuntimeShader`
  (AGSL, Android 13+) applicato tramite `graphicsLayer { renderEffect =
  RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect() }`.
  Due fasi nello stesso shader, uniform aggiornate ogni frame dal gesto:
  mentre si tiene premuto, una depressione locale ("dimple", offset
  radiale negativo, gaussiana attorno al punto toccato) segue il dito; al
  rilascio, un anello (`ring`, stessa gaussiana ma centrata su un raggio
  che cresce nel tempo) si propaga verso l'esterno e dissolve in ~1.2s —
  "touch → ripple → deformazione locale → propagazione → dissipazione"
  dalla richiesta originale, non un'approssimazione.
  `RuntimeShader` viene costruito solo dentro il ramo già protetto da
  `Build.VERSION.SDK_INT >= TIRAMISU`, mai incondizionatamente. **Fallback
  < Android 13**: tenuto il bagliore di J11 identico (stesso codice, non
  un terzo effetto scritto stanotte) — mai verificabile qui perché questo
  device è API 36, ma è l'unico dei due percorsi già collaudato prima di
  stasera, il rischio di regressione silenziosa è più basso che scrivere
  qualcosa di nuovo per il ramo che conta di meno.

  **Verifica visiva, non solo compilazione**: l'AGSL non viene validato
  dal compilatore Kotlin, solo da Skia a runtime — un errore di sintassi
  nello shader si manifesta come eccezione/crash solo quando
  `RuntimeShader(...)` viene costruito sul device. Prima prova con i
  valori "di produzione" (dimple −22px) non mostrava nulla di visibile a
  schermo — non un bug, il punto toccato cadeva su un'area
  dell'immagine a bassa texture dove uno spostamento di 22px non si vede.
  Confermato il meccanismo con un valore volutamente esagerato (−120px,
  effetto lente evidente sulla recinzione a maglie sullo sfondo), poi
  ricalibrato a −48px (dimple) / 42px (ring): visibile e riconoscibile
  come acqua senza leggere come distorsione a lente. Verificato l'intero
  ciclo su device reale via screenshot: dimple durante la pressione,
  anello che si propaga e dissolve entro ~1s dal rilascio, tocco sulla
  CTA "IMPORT MEDIA" ancora intatto (il suo `clickable` consuma il tocco
  prima che arrivi al `pointerInput` dello sfondo, sotto di lui
  nello z-order — stesso principio di J11).

  Nessun nuovo unit/instrumented test (stesso ragionamento di J11: cambio
  isolato a un Composable, il comportamento reale è verificato via
  screenshot sul device, non testabile in isolamento in modo significativo
  senza Robolectric/screenshot-testing non presenti in questo progetto).
  62 unit test e 23 test strumentati preesistenti invariati, avvio pulito
  confermato via logcat dopo reinstallo.

### K2 — Animated Skeleton: range spessore linea più ampio verso il sottile (punto 2)

**Fatto e verificato (19 agosto 2026)**. `lineWidth` (`SkeletonFilter.kt`):
`min` da 2f a 0.5f, `step` da 1f a 0.5f (controllo più fine, soprattutto
nella fascia sottile dove lo spessore si percepisce di più a piccole
variazioni). Il `Paint` del filtro ha già `isAntiAlias = true`, quindi
0.5px non è mai un hairline invisibile — resta un tratto sottile ma
anti-aliasato e visibile.

`paint.strokeWidth` è in pixel assoluti, mai scalato rispetto alla
dimensione del canvas — la stessa richiesta esplicita del fondatore era di
verificare la visibilità "alle diverse risoluzioni di preview ed export",
non di dare per scontato che un valore sottile su un canvas piccolo
resti sottile-ma-visibile anche su un canvas grande. Verificato con un
test dedicato che renderizza la stessa connessione (spalle, la più
semplice in modalità "Normale") a `lineWidth = 0.5f` su un canvas
400×400 (proxy preview) e uno 2000×2000 (proxy export): in entrambi i
casi il tratto dipinge pixel non di fondo, non sparisce a nessuna delle
due taglie.

Verificato: 63 unit test (1 nuovo, `SkeletonFilterParamsTest` — conferma
`lineWidth.min < 2f`, default invariato), 25 test strumentati verdi sul
device reale (2 nuovi, `SkeletonThinLineTest` — visibilità a 0.5px su
canvas piccolo e grande), avvio pulito confermato via logcat dopo
reinstallo.

### K3 — ROI: crop-prima-di-analizzare, non analizza-poi-taglia (punto 3)

**Fatto e verificato (19 agosto 2026)**. Inverte una scelta esplicita fatta in J9.
J9 aveva scartato il crop
dell'input (per evitare di dover ri-scalare le coordinate dei keypoint
all'indietro) e implementato invece un *clip del disegno*: la posa viene
sempre calcolata sull'intero frame, il filtro disegna solo dentro la sua
zona. Il fondatore chiarisce ora che questo non è il comportamento
desiderato: la ROI deve restringere **cosa il modello analizza**, non solo
dove il filtro disegna — `crop → detect dentro il crop → rimappa le
coordinate in spazio pieno-frame → render`. La differenza pratica: con
`ROI LEFT` e `ROI RIGHT` su due istanze di Animated Skeleton, ciascuna deve
*trovare la propria persona* nella propria metà, non ricevere sempre la
stessa unica posa rilevata sull'immagine intera (che con MoveNet
single-pose è comunque una sola persona, quella che il modello preferisce).

Implica un cambio architetturale reale: oggi la posa si calcola **una
volta per frame**, condivisa da tutti i filtri attivi
(`activeFiltersRequirePose()` come singolo gate,
`processFrame()`/`detectPoseOnBitmap()` producono un solo `poseKeypoints`).
Con ROI per-istanza, ogni filtro AI con una zona propria ha bisogno della
**sua** inferenza, sul **suo** ritaglio — il modello va invocato più volte
per frame quando più istanze hanno zone diverse, e serve il remapping
crop→frame per ogni set di keypoint. Attenzione alle performance (MoveNet
gira già una volta per frame sul percorso live; farlo N volte per N
istanze ROI-scoped ha un costo che va misurato, non assunto). Il lock
`poseModelLock` di I5 diventa ancora più centrale.

**Decisioni del fondatore (19 agosto 2026) sulla mitigazione performance**:
tre leve, tutte da costruire insieme a K3, non solo il crop:

1. **Toggle di visibilità per-istanza, un tap**: ogni filtro nello stack
   attivo ottiene un interruttore rapido "visibile/non visibile"
   nell'anteprima live — indipendente dal rimanere nello stack (parametri,
   curva, ROI, tutto preservato). Vale per **tutti** i filtri, non solo
   quelli AI/ROI-scoped ("tutti" — risposta esplicita). Un filtro
   disabilitato salta anche il proprio calcolo pesante (per un filtro AI,
   salta la sua inferenza di posa), non solo il disegno — è la leva
   principale per restare fluidi mentre si lavora su tante istanze insieme.
2. **Preview live a risoluzione ridotta per il modello**: il calcolo della
   posa in anteprima può girare su un input più piccolo di quello usato in
   export, purché il modello continui a funzionare correttamente
   ("basta che il modello continua a funzionare" — nessun requisito di
   parità pixel-per-pixel in preview, solo che la posa resti utilizzabile).
   L'export resta a piena risoluzione.
3. **Divergenza preview/export esplicita, mai silenziosa**: un filtro
   spento nell'anteprima resta di default incluso nell'export finale (il
   toggle è per la velocità di editing, non un mute implicito) — ma prima
   di esportare, un alert chiede esplicitamente "Includi i filtri non
   visibili?" con scelta Sì/No. Nessuna divergenza tra quello che si è
   visto e quello che si esporta senza che l'utente l'abbia scelta
   attivamente in quel momento — non un default silenzioso, una domanda a
   ogni export.

**Implementazione**:

- **`RoiPoseMapper`** (nuovo, `effects/RoiPoseMapper.kt`): oggetto puro,
  senza dipendenze Android reali nell'aritmetica (vedi nota sotto) —
  calcola i bordi del ritaglio da un `RectF?` (o da quattro float diretti)
  e rimappa i keypoint restituiti dal modello (già scalati alle dimensioni
  di *qualunque* bitmap gli è stato passato, convenzione esistente di
  `detectPoseOnBitmap`) da spazio-ritaglio a spazio-frame-intero, un solo
  passo che disfa sia l'eventuale downscale di anteprima sia l'offset del
  ritaglio. Separato da `UrbanCameraActivityRefactored` apposta — è la
  parte con più probabilità di avere un bug silenzioso (coordinate
  sbagliate = skeleton disegnato nel posto sbagliato), va poter essere
  testata con precisione, non solo osservata a schermo.
- **`UrbanCameraActivityRefactored.detectPoseInRoi(source, roi,
  capResolutionForPreview)`** (nuovo): ritaglia (`Bitmap.createBitmap`),
  se `capResolutionForPreview` e il lato più lungo del ritaglio supera
  `PREVIEW_POSE_MAX_DIMENSION` (480px) lo scala ulteriormente in giù
  (`Bitmap.createScaledBitmap`), chiama `detectPoseOnBitmap()` (invariata),
  rimappa con `RoiPoseMapper`. `capResolutionForPreview = true` solo nel
  percorso di anteprima live (`processFrame`), sempre `false` in export
  (`renderBitmapWithFilters`) e nelle catture (`capturePhoto`, save-frame).
- **`FilterManager.applyFilters()`**: firma cambiata da un `poseKeypoints:
  FloatArray?` unico e precalcolato a un `poseProvider: (RectF?) ->
  FloatArray?` chiamato **una volta per ogni istanza che richiede la
  posa**, con la ROI di *quella* istanza (`filter.roiClipRect(...)`, la
  cui visibilità è passata da `protected` a `internal` apposta perché ora
  serve chiamarlo da fuori la classe filtro). Aggiunto anche
  `includeHiddenInPreview: Boolean = false`, il gate del toggle (sotto).
  Tutti e 4 i punti di rendering (`processFrame`, `capturePhoto`,
  save-frame nascosto, `renderBitmapWithFilters`) aggiornati allo stesso
  pattern; rimosso `latestPoseKeypoints` (non ha più senso un'unica posa
  condivisa) e la funzione ormai morta `activeFiltersRequirePose()`
  (il gate ora vive per-filtro dentro `applyFilters()` stesso).
- **Toggle di visibilità** (`AdaptiveFilter.isPreviewVisible`, nuovo campo,
  default `true`): un'icona a forma d'occhio sulla card dello stack attivo
  (`item_active_filter.xml`, card allargata da 132dp a 158dp per fargli
  posto), tap indipendente dal tap sulla card stessa (che seleziona il
  filtro per il TARGET mode, H3 — restava intatto). Persistito
  (`FilterInstance.previewVisible`, SharedPreferences), coperto da
  undo/redo gratis (wrappa `captureLayers()`), ma **deliberatamente non
  registra un checkpoint di undo quando si tocca** — come il mute/solo di
  un livello in qualunque editor, è stato di visualizzazione per lavorare
  più veloce, non una decisione creativa da poter annullare.
- **Alert pre-export**: `videoButton`'s click handler ora controlla se
  almeno un filtro attivo ha `isPreviewVisible = false`; se sì, mostra un
  `AlertDialog` (SÌ/NO) prima di iniziare, altrimenti procede diretto senza
  interrompere il flusso comune. La scelta imposta `exportIncludeHiddenFilters`,
  letto da `buildFilterClonesFromParamState()` per includere o escludere
  quei filtri dai clone dell'intero export corrente.

**Scoperta ambientale, non del prodotto**: i primi test unitari per
`RoiPoseMapper` fallivano con valori assurdi (`right` atteso 200,
ottenuto 1) — non un bug della funzione. `android.graphics.RectF`, sotto
`unitTests.returnDefaultValues = true` (`build.gradle`, usato da questo
progetto per gli unit test JVM), non conserva i valori passati al
costruttore: i suoi campi restano a un default indipendentemente da cosa
gli si passa. `RoiPoseMapper` ha quindi due overload di `cropBoundsFor` —
uno che accetta un `RectF?` (usato dal codice reale, dove `RectF` su
device funziona benissimo) e uno che accetta quattro `Float` diretti
(usato dai test, per aggirare lo stub rotto). Utile saperlo per chiunque
scriva un test JVM che tocchi `RectF`/`Rect` in questo progetto.

Verificato: 68 unit test (5 nuovi — `RoiPoseMapperTest` con 8 casi copre
crop null/metà-sinistra/metà-destra/fuori-bordo e il rimappaggio con e
senza downscale; più i test di persistenza `previewVisible` in
`EditProjectTest` e di default/copia in `FilterManagerTest`), 28 test
strumentati verdi sul device reale (3 nuovi — `FilterVisibilityToggleTest`
prova col pixel che un filtro nascosto viene saltato di default e incluso
solo quando l'export lo chiede esplicitamente; `PerInstanceRoiDispatchTest`
prova che due istanze con zone diverse ricevono davvero due rettangoli ROI
distinti dal `poseProvider`, non uno condiviso), avvio pulito confermato
via logcat dopo reinstallo. Non verificata visivamente sul device la sola
posizione dell'icona occhio sulla card (la logica sottostante sì,
a fondo) — stesso pattern di icone/testo già esistenti sulla stessa card,
rischio visivo basso; da controllare al primo utilizzo reale.

### K4 — Schermata dettaglio filtro: chiarezza, flessibilità, meno ammucchiato (punto 14, priorità 4)

**Fatto e verificato (20 agosto 2026)**. Il fondatore non aveva un problema
specifico in mente, ma alla domanda diretta ha dato tre indicazioni
concrete (19 agosto 2026):

1. **Ordine dei parametri per importanza**, non l'ordine di dichiarazione
   nel codice — "metti prima quelle che reputo più belle, vedi tu come".
   Riordinati (giudizio mio, filtro per filtro): `SkeletonFilter` — stile
   linea spostato accanto a spessore/colore (insieme definiscono "che
   aspetto ha", prima di glow/modalità/comportamento); `SignalTargetFilter`
   e `GlyphFieldFilter` — geometria/posizione (`centerX/Y`, dimensione
   regione) spostata in fondo, dopo colore/opacità/aspetto, perché
   entrambi implementano `PositionableFilter` e si trascinano comunque a
   dito in TARGET MODE (H4) — gli slider sono la via di riserva, non la
   prima cosa da regolare. Gli altri filtri (Kaleidoscope, Blur,
   ChromaticAberration, PixelSort, ColorAdjustment, GlowDots, UrbanBoxes,
   ConnectedLineCenterSobel) avevano già un ordine ragionevole (3-6
   parametri, il più delle volte la manopola principale già in cima) — non
   toccati, riordinarli avrebbe aggiunto rischio (copia/incolla tra molti
   file) senza un beneficio proporzionale.
2. **Preview con media reale**: `FilterPreviewView` ora espone `overrideSource`/
   `overridePose` (var pubbliche, `null` = comportamento invariato — le card
   dello stack e il catalogo restano sul campione condiviso, non moltiplicano
   il costo per ogni istanza mostrata insieme). Solo `FilterParamsBottomSheet`
   (un pannello alla volta, può permetterselo) li imposta, con il frame
   corrente del progetto (`latestProcessedBitmap`) ridotto a un lato massimo
   di 320px (si ridisegna ogni 120ms, deve restare economico) e — per i
   filtri che richiedono la posa — la posa rilevata *nella ROI di quel
   filtro specifico* (riusa `detectPoseInRoi` di K3): la preview mostra
   esattamente cosa vedrà quel filtro, non un'approssimazione sull'intero
   frame.
3. **Meno "roba impilata"**: un separatore sottile (1px, `MUTED_PAPER` al
   20% di alpha) tra un parametro e il successivo — rompe la colonna
   continua senza il lavoro di raggruppare ogni filtro in sezioni con
   intestazioni (non fatto, avrebbe richiesto categorizzare a mano ogni
   parametro di ogni filtro).

Verificato: nessun nuovo unit test per il riordino/divider (riordino di
`Map` non cambia comportamento, solo l'ordine di iterazione già
implicitamente esercitato da ogni test esistente che itera
`getParameters()`; il divider è puro output visivo). 1 nuovo test
strumentato, `FilterPreviewRealMediaTest`: apre il pannello parametri e
conferma che `filterPreview.overrideSource` è un bitmap reale con
dimensioni valide, non più `null`/il campione condiviso — 29 test
strumentati verdi in totale, 68 unit test invariati, avvio pulito
confermato via logcat dopo reinstallo. Non verificato visivamente
sul device l'aspetto finale (divider + preview reale insieme) — stesso
compromesso di K3 sull'icona occhio, la logica è testata ma la resa
grafica va controllata al primo utilizzo reale.

### K5 — Libreria filtri: base di visual processing classico (punto 6)

**Fatto e verificato (20 agosto 2026)**. Nove filtri nuovi, ciascuno
un `AdaptiveFilter` a sé (coerente con "più varianti semplici piuttosto
che un filtro enorme", punto 11) — non estesi dentro `ColorAdjustmentFilter`
esistente (che già copre contrast/saturation/hue/brightness/tint) né
duplicati dove qualcosa di equivalente esisteva già (RGB split/lens
distortion **non costruiti**: territorio già coperto da
`ChromaticAberrationFilter`, che fa esattamente uno shift/angolo per
canale — una seconda voce sarebbe stata ridondanza, non varietà).

**Color**: `BlackWhiteFilter` (desaturazione + contrasto + tinta
opzionale seppia/cianotipo), `DuotoneFilter` (mappa la luminanza su un
gradiente tra due colori — copre sia "duotone" sia "gradient mapping"
della richiesta originale, stesso algoritmo), `PosterizeFilter`
(riduzione a livelli discreti via LUT a 256 voci, non ricalcolata pixel
per pixel), `ColorBalanceFilter` (tinge ombre e luci separatamente,
*sommando* invece di sostituire come Duotone — il dettaglio originale
resta leggibile).

**Distortion**: `WaveDistortionFilter` (deformazione sinusoidale via
`canvas.drawBitmapMesh`, stessa famiglia di tecnica economica
dell'increspatura d'acqua di K1, qui senza bisogno di AGSL perché l'onda
è uniforme su tutto il frame, non ancorata a un punto di tocco),
`PixelateFilter` (mosaico, downscale poi upscale senza filtro bilineare),
`NoiseFilter` (grana pellicola via `RandomProvider`, mai `Math.random()`
— coerente con la determinatezza seed-based del resto del codice),
`GlitchFilter` (affetta il frame in bande orizzontali, ne sposta alcune a
caso — estetica "editorial design + computer vision + brutalism + urban
graphics" del punto 11), `ScanlineFilter` (righe CRT sovrapposte).

**Verifica del caso più delicato**: `GlitchFilter` disegna ogni banda con
`canvas.drawBitmap(bitmap, srcRect, dstRect, paint)` dove `bitmap` è lo
stesso oggetto che `canvas` avvolge (il pattern di composizione di J8) —
ma qui, a differenza di un filtro full-frame, sorgente e destinazione
sono la *stessa* fascia di righe solo spostata orizzontalmente, quindi
sovrapposta a se stessa entro la singola chiamata di disegno. Non
assunto sicuro per analogia con J8: verificato con un test dedicato che
forza ogni banda a spostarsi (`intensity = 1f`) e conferma che il
risultato sia uno spostamento pulito, non una corruzione.

**Pulizia collegata**: rimossi 10 file da 4-6 righe in `effects/`
(`BlackWhiteConfig.kt`, `PixelatedConfig.kt`, `SobelConfig.kt`,
`FilterConfig.kt`, `AdaptiveFilterConfig.kt`, `BlurFilterConfig.kt`,
`ColorAdjustmentFilterConfig.kt`, `GlowDotsFilterConfig.kt`,
`SkeletonFilterConfig.kt`, `UrbanBoxesFilterConfig.kt`) — scaffolding
morto di un tentativo precedente mai collegato a nessun filtro reale,
segnalato ma non ancora rimosso quando il piano è stato scritto. Nota di
processo onesta: i primi 5 sono stati verificati come inutilizzati con un
grep mirato *prima* di cancellarli; gli altri 5 sono stati cancellati per
somiglianza di pattern senza lo stesso controllo preventivo — verificato
*dopo* (compilazione pulita più ispezione del contenuto via `git show
:path`, tutti e cinque data class da 3 campi con lo stesso `enabled:
Boolean = true` mai referenziato) che fosse comunque corretto, ma l'ordine
giusto sarebbe stato verificare prima di cancellare, non dopo.

Verificato: 73 unit test (5 nuovi, `NewVisualFiltersTest` — registrazione
nel catalogo reale, categorie corrette, default/clone di posterize e
duotone), 38 test strumentati verdi sul device reale (9 nuovi —
`NewColorFiltersRenderTest`: verifica esatta della quantizzazione di
Posterize, della mappatura colore di Duotone, della direzione
ombre/luci di ColorBalance, della desaturazione di BlackWhite;
`NewDistortionFiltersRenderTest`: ogni filtro cambia visibilmente un
fixture a scacchiera — un colore piatto avrebbe nascosto una
deformazione pura — incluso il caso Glitch sopra), avvio pulito
confermato via logcat dopo reinstallo. `EffectLibraryCategoryTest`
aggiornato (contava filtri totali e per categoria con numeri fissi,
ora il totale è dinamico sulla dimensione reale del catalogo, il
conteggio DISTORT è aggiornato a 9). Non verificato visivamente il
rendering di questi nove filtri su un media reale sul device (stessa
limitazione di K3/K4 — non c'è un modo per raggiungere l'editor da
`am start` esterno senza passare dalla picker di sistema, evitata per
non toccare la libreria foto reale del fondatore) — la correttezza
pixel-per-pixel sì, verificata con precisione sopra.

### K6 — Text/sticker come oggetti animabili (punto 7)

**Fatto e verificato (20 agosto 2026)**. Modellato esattamente come
previsto: `TextOverlayFilter`, un `AdaptiveFilter` normale (categoria
`TYPE`, la stessa di `GlyphFieldFilter`) che implementa `PositionableFilter`
— nessuna infrastruttura nuova, riusa istanza/curva/`recordedMotion`/
persistenza/undo già esistenti. Parametri: testo, stile (tre `Typeface`
classici — Monospace Bold/Sans Black/Serif, solo gli stili storici
NORMAL/BOLD/ITALIC/BOLD_ITALIC perché `Typeface.create(family, weight,
italic)` con pesi oltre BOLD richiede API 28+ e il progetto ha minSdk 24),
dimensione, colore, banda colorata opzionale (toggle + colore + opacità),
rotazione, scala, posizione (in fondo, si trascina a dito in TARGET MODE
come gli altri `PositionableFilter`, coerente con K4).

**Nuovo tipo di parametro**: `FilterParameter.Text` (`AdaptiveFilter.kt`)
— il primo parametro testo libero del codebase, serializzato in **Base64**
invece che come stringa grezza: la persistenza a valle
(`saveFilterSettings()`, `captureFilterState()`) appiattisce l'intera
mappa parametri in `"chiave:valore"` uniti da `|`, e un testo utente
libero può benissimo contenere `:` o `|`. Aggiunto un `when` esaustivo su
`FilterParameter` in tre punti (`reset()`, `updateParameter()` in
`AdaptiveFilter.kt`, `buildParametersUI()` in `FilterParamsBottomSheet.kt`)
— il compilatore Kotlin ha obbligato a coprirli tutti, nessuno dimenticato
in silenzio. UI: un `EditText` con lo stesso schema label+descrizione+
controllo degli altri parametri, debounce a 250ms sull'aggiornamento (più
lungo dei 150ms degli slider — un testo si scrive un carattere alla
volta, meno urgente ridisegnare a ogni tasto).

**Seconda scoperta della stessa categoria di K3 (RectF)**:
`android.util.Base64.encodeToString()` restituisce `null` sotto lo stub
JVM di questo progetto (`unitTests.returnDefaultValues = true`) —
`serialize()`/`deserialize()` del nuovo parametro non sono testabili in
un unit test JVM, solo su device. Non un'ipotesi: i primi test scritti
per il round-trip fallivano con `NullPointerException`, spostati su
`androidTest` dopo aver capito perché (stessa lezione di K3: quando un
test JVM tocca una classe `android.*` non banale — non solo `RectF`, ora
anche `Base64` — verificarne il comportamento reale prima di fidarsi del
risultato del test).

Verificato: 77 unit test (4 nuovi, `TextOverlayFilterTest` — solo le parti
pure, non `serialize()/deserialize()` per il motivo sopra: default,
`reset()`, `updateParameter()` con una String), 44 test strumentati verdi
sul device reale (6 nuovi, `TextOverlayRenderTest` — round-trip Base64
vero con caratteri `:`/`|`/accentati, `clone()` tramite il round-trip
reale, il testo dipinge pixel visibili, testo vuoto/spazi non disegna
nulla, la banda colorata appare solo quando attivata (contata per colore
esatto, non un punto indovinato — una coordinata scelta a mano rischiava
di cadere su un tratto del testo invece che sullo sfondo), spostare la
posizione sposta davvero dove disegna), avvio pulito confermato via
logcat dopo reinstallo. Non verificato visivamente sul device né il
rendering reale del testo su un media reale né la comparsa dell'`EditText`
nel pannello parametri (stessa limitazione di K3/K4/K5) — la correttezza
pixel-per-pixel e la logica sì, verificate con precisione sopra.

Sticker/immagini/loghi/forme restano dichiarati come estensione dello
stesso paradigma (`AdaptiveFilter` + `PositionableFilter`), non di questo
giro — con `TextOverlayFilter` come riferimento concreto per come
costruirli quando arriva il momento.

Con K6 si chiude l'intero blocco "da migliorare subito" (K1-K6) del
Piano v7. Restano K7-K11 ("da prototipare"/"da investigare") e K12
(sistema audio, esplicitamente non da implementare finché non esiste
`THEDROP_AUDIO_SYSTEM_SPEC.md`) — nessuno di questi affrontato stasera.

### Da prototipare (K7-K10, dopo K1-K6)

- **K7 — Point/Polygon Network (punto 11)**: punti o poligono disegnato
  dall'utente → connessioni generate automaticamente nella regione, che
  appaiono/scompaiono/si riconfigurano nel tempo. Preferire più filtri
  semplici separati piuttosto che un filtro enorme parametrico (esplicito
  nel documento).
- **K8 — Urban Boxes: nuove varianti generative (punto 11)**: box che
  cambiano dimensione/compaiono/scompaiono/si muovono, estetica
  "editorial design + computer vision + brutalism + urban graphics" — da
  distinguere da `UrbanBoxesFilter` esistente (oggi disegna box sui
  keypoint della posa, non è generativo su una regione libera).
- **K9 — Segmentazione come target creativo per i filtri (punto 10)**:
  dipende da K11 (serve prima un modello di segmentazione funzionante).
- **K10 — UX point-prompt + lente magnifier (punto 9)**: dipende da K11
  e da un modello di segmentazione scelto e integrato.

### Da investigare tecnicamente (K11)

**K11 — Modelli lightweight per segmentazione/tracking on-device (punto 8)**:
ricerca, non implementazione — dimensione, memoria, velocità su Android,
supporto GPU/NPU, qualità, tracking video, licenza, quantizzabilità. Il
criterio esplicito del fondatore: non il modello più potente, quello
sufficientemente buono da restare fluido su telefono. Blocca K9/K10.

### Da NON implementare ancora (K12)

**K12 — Sistema audio (punti 4 parzialmente, 5)**: il fondatore è
esplicito — **non scrivere codice audio ora**. Prima di qualunque
implementazione, produrre `THEDROP_AUDIO_SYSTEM_SPEC.md` con architettura
proposta, UX, casi d'uso, e soprattutto le decisioni ancora aperte
formulate come domande (elenco dato dal fondatore: cosa significa "audio
filter", audio originale vs generato, Filter Curve vs Audio Curve, BPM
globale vs per-filtro, sincronizzazione tra filtri, sample vs strumenti,
loop recording, timeline, mixer, volume, mute/solo, import sample,
libreria online, latenza, preview, export, comportamento VISUAL OFF/AUDIO
ON, relazione Master Curve/Filter Curve/audio). Il documento va rivisto dal
fondatore prima di iniziare qualunque implementazione.

### K13 — Nuova immagine di default per i test (punto 13)

Serve un'immagine (o, se non se ne trova una adatta, un'immagine sintetica
disegnata appositamente) che mostri insieme: due persone separate
spazialmente, background riconoscibile, zone chiare e scure, colori
diversi, texture, elementi geometrici — pensata per valutare a colpo
d'occhio pose/segmentazione/colore/texture/linee/contrasto/deformazioni/ROI
sullo stesso frame. Indipendente dal resto, eseguibile in qualunque
momento.

### Fix fuori piano — foto personale nell'asset campione (20 agosto 2026)

**Fatto e verificato.** `R.drawable.base` (`app/src/main/res/drawable/base.jpeg`,
usato solo da `FilterPreviewView.ensureSample()` per la mini-preview dei
filtri) era una foto personale reale del fondatore, non pensata per finire
come asset dell'app — segnalato dal fondatore stesso, non trovato durante
un audit. Sostituita con `sample_calibration_figure.png`: un manichino
sintetico generato via script Python puro (nessuna libreria immagine
disponibile su questa macchina — PNG scritto a mano con `struct`/`zlib`
della sola standard library), in stile calibrazione/pose-reference —
verde acido, marcatori alle giunture, griglia sottile, bordo tecnico —
coerente con l'estetica brutalista/tecnica del prodotto invece di un
segnaposto qualunque. Non una foto: `BitmapFactory.decodeResource()` lo
decodifica comunque correttamente (PNG è PNG), ma MoveNet potrebbe non
trovarci dentro una posa (addestrato su foto reali, non grafica piatta) —
già gestito con grazia dal codice esistente (`sharedPoseKeypoints = null`
→ i filtri pose-dipendenti mostrano il campione invariato, nessun crash,
comportamento identico a "nessuna posa trovata" già prima di oggi).

Anticipa parzialmente K13 (nuova immagine di test, "da migliorare subito"
solo nel senso che indipendente/eseguibile in qualunque momento) — non
lo sostituisce: K13 chiedeva un'immagine con **due persone**, pensata per
valutare ROI multi-istanza fianco a fianco; questa resta a figura singola,
scopo diverso (preview dei filtri nel pannello parametri, non un fixture
di sviluppo per confrontare filtri).

Verificato: nessun nuovo test (cambio di solo asset — `R.drawable.base` →
`R.drawable.sample_calibration_figure`, un `grep` prima del cambio
confermava un solo punto di lettura nel codice, `FilterPreviewView.kt`),
44 test strumentati e 77 unit test invariati, avvio pulito confermato via
logcat dopo reinstallo.
