package com.programminghut.pose_detection

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.camera2.*
import android.media.ImageReader
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.programminghut.pose_detection.adapters.ActiveFiltersAdapter
import com.programminghut.pose_detection.adapters.AvailableFiltersAdapter
// import com.programminghut.pose_detection.effects.FilterManager (already imported above)
import com.programminghut.pose_detection.ml.LiteModelMovenetSingleposeLightningTfliteFloat164
import com.programminghut.pose_detection.ui.FilterParamsBottomSheet
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.image.ops.ResizeOp
import java.io.File
import java.io.FileInputStream
import android.opengl.GLES20
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLUtils
import com.programminghut.pose_detection.effects.FrameClock
import com.programminghut.pose_detection.timeline.DropCurve
import com.programminghut.pose_detection.timeline.DropPreset
import com.programminghut.pose_detection.ui.DropCurveView
import com.programminghut.pose_detection.ui.PreviewCoordinateMapper
import android.opengl.EGLDisplay
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLSurface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.programminghut.pose_detection.effects.FilterManager

// Main activity for camera / media playback with filters. Implements FilterManager.FilterChangeListener
class UrbanCameraActivityRefactored : AppCompatActivity(), FilterManager.FilterChangeListener {
    companion object {
        private const val PREFS_NAME = "UrbanCameraPrefs"
        private const val KEY_FILTER_PARAMS_PREFIX = "filter_params_"
        // Stack live persistito come EditProject (docs/03 Piano v5 I4) — sostituisce
        // KEY_ACTIVE_FILTERS (lista piatta di id di tipo, non regge istanze multiple).
        private const val KEY_PROJECT_LAYER_COUNT = "edit_project_layer_count"
        private const val KEY_PROJECT_PREFIX = "edit_project_"
        // Version this migration key whenever the curated starter stack changes.
        // v2 replaces legacy pose-heavy presets that made the first editor/export slow.
        private const val KEY_EDITOR_PRESET_MIGRATED = "editor_preset_v2"
        private const val CAMERA_PERMISSION_CODE = 100
        private const val ENABLE_EXPORT_DEBUG_DUMPS = false
        private const val PREVIEW_FPS = 15
        private const val MAX_EXPORT_DIMENSION = 720
        private const val PREVIEW_EXPANDED_WEIGHT = 1f
        private const val PREVIEW_COMPACT_WEIGHT = 0.35f
    }
    private lateinit var recordingStatus: TextView
    private lateinit var clearAllFiltersButton: com.google.android.material.button.MaterialButton
    
    // RecyclerViews for filters
    private lateinit var availableFiltersAdapter: AvailableFiltersAdapter

    // Layer list (docs/03 G3): one card per FilterManager.Layer, rebuilt on any change.
    private lateinit var layersContainer: LinearLayout
    private val layerFilterAdapters = mutableMapOf<String, ActiveFiltersAdapter>()
    
    // Video recording
    private var mediaRecorder: MediaRecorder? = null
    private var isRecording = false
    private var videoFilePath: String? = null
    
    private lateinit var captureButton: View
    private lateinit var videoButton: View
    
    // Latest frame data
    private var latestProcessedBitmap: Bitmap? = null
    // Media playback mode
    private var isMediaPlayback: Boolean = false
    private var mediaPlaybackUri: String? = null
    private var playbackFromImage: Boolean = false
    private var playbackDurationSeconds: Int = 5
    private var playbackDurationMs: Long = 5_000L
    private var sourceName: String = "PROJECT 001"
    private var currentDropCurve: DropCurve = DropCurve.preset(DropPreset.DROP_01)
    private var currentDropPreset: DropPreset = DropPreset.DROP_01
    private var isTargetMode: Boolean = false
    private var isRecordingMotion: Boolean = false
    private var motionRecordingBuffer: MutableList<com.programminghut.pose_detection.effects.MotionSample>? = null
    // docs/03 H3: tap on the stack selects a filter, becoming the explicit TARGET-mode
    // filter. Null falls back to the last active positionable filter (pre-H3 behavior),
    // so a single-positionable-filter project needs no selection at all.
    private var selectedFilter: com.programminghut.pose_detection.effects.AdaptiveFilter? = null
    // docs/01 "Sessione e attenzione": undo/redo è un requisito MVP esplicito
    // (docs/03 Piano v5 I6), non debito rimandabile.
    private val undoStack = com.programminghut.pose_detection.project.EditorUndoStack()
    @Volatile private var previewGeneration: Int = 0
    @Volatile private var isPreviewPlaying: Boolean = false
    @Volatile private var currentPreviewPositionMs: Long = 0L
    @Volatile private var exportCancelled: Boolean = false
    private lateinit var dropCurveView: DropCurveView
    private lateinit var transportButton: com.google.android.material.button.MaterialButton
    private lateinit var timecodeText: TextView
    private lateinit var energyText: TextView
    private var framesForExport: MutableList<Bitmap> = mutableListOf()
    // Parallel list storing serialized filter parameter snapshots for each captured frame
    private var framesForExportParams: MutableList<Map<String, String>> = mutableListOf()
    // Parallel list storing RNG seed used for each captured frame (if seeded)
    private var framesForExportSeeds: MutableList<Long> = mutableListOf()
    // Parallel list storing raw source frames (for video replay/ deterministic re-render)
    private var framesForExportSources: MutableList<Bitmap> = mutableListOf()
    // Last debug dump directory written by debugDumpFrames (so export can update summary if it generates seeds later)
    private var lastDebugDumpDir: File? = null
    // Target FPS for exported MP4
    private val TARGET_EXPORT_FPS = 30
    // docs/03 Piano v7 K3: tetto alla dimensione del ritaglio dato in pasto al modello
    // di posa durante l'anteprima live (mai in export) — il modello ridimensiona
    // comunque a 192x192, questo limita solo il costo di ritaglio/copia del bitmap.
    private val PREVIEW_POSE_MAX_DIMENSION = 480
    // docs/03 Piano v7 K3: scelta dell'utente dall'alert pre-export ("Includi i
    // filtri non visibili?") — letta da buildFilterClonesFromParamState() per ogni
    // frame dell'intero export corrente, mai chiesta di nuovo durante lo stesso export.
    private var exportIncludeHiddenFilters = false
    // docs/03 Piano v7 K4: taglia del frame reale mostrato nel pannello parametri.
    private val FILTER_PREVIEW_DIALOG_MAX_DIMENSION = 320
    
    // Processing state
    private var isProcessingFrame = false
    private var shouldContinueProcessing = true
    private var parametersUpdatePending = false
    private val parameterUpdateRunnable = Runnable {
        parametersUpdatePending = false
    }

    // Camera / model helpers (declared here to match other activities)
    private lateinit var imageProcessor: ImageProcessor
    private lateinit var model: LiteModelMovenetSingleposeLightningTfliteFloat164
    // TFLite's Interpreter (wrapped by `model`) is not safe to call concurrently from
    // two threads — confirmed on-device (native SIGSEGV) when the media-playback frame
    // loop and the one-time sample-preview pose computation (docs/03 I5) both called
    // model.process() around the same time from different threads. Every call site
    // must go through this lock, regardless of which thread it runs on.
    private val poseModelLock = Any()
    private lateinit var textureView: TextureView
    private lateinit var imageView: ImageView
    private lateinit var cameraManager: CameraManager
    private var cameraDevice: CameraDevice? = null
    private var cameraCaptureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private lateinit var handlerThread: HandlerThread
    private lateinit var handler: Handler
    private var selectedCameraIndex = -1
    private var isFrontCamera = false
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_urban_camera_refactored)
        
        selectedCameraIndex = intent.getIntExtra("cameraIndex", -1)
        isFrontCamera = intent.getBooleanExtra("isFrontCamera", false)
        
        // check if launched in media playback mode (read extras early so UI can adapt)
        isMediaPlayback = intent.getBooleanExtra("isMediaPlayback", false)
        mediaPlaybackUri = intent.getStringExtra("mediaPlaybackUri")
        playbackFromImage = intent.getBooleanExtra("playbackFromImage", false)
        playbackDurationSeconds = intent.getIntExtra("playbackDurationSeconds", 5)
        playbackDurationMs = playbackDurationSeconds.coerceAtLeast(1) * 1_000L
        sourceName = intent.getStringExtra("sourceName") ?: "PROJECT 001"

        initializeComponents()
        initializeFilterSystem()
        initializeUI()
        computeSamplePreviewPoseOnce()

        // Load filter settings in both modes
        loadFilterSettings()

        if (isMediaPlayback) {
            ensureEditorDefaultStack()
            prepareMediaPreview()
        } else {
            getPermissions()
            setupTextureListener()
        }
    }

    private fun ensureEditorDefaultStack() {
        val preferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val needsMigration = !preferences.getBoolean(KEY_EDITOR_PRESET_MIGRATED, false)
        if (needsMigration || FilterManager.getActiveFilters().isEmpty()) {
            FilterManager.deactivateAll()
            FilterManager.findFilterById("color_adjust")?.let(FilterManager::activateFilter)
            FilterManager.findFilterById("connected_center_sobel")?.let(FilterManager::activateFilter)
            preferences.edit().putBoolean(KEY_EDITOR_PRESET_MIGRATED, true).apply()
            saveFilterSettings()
        }
    }
    
    private fun initializeComponents() {
        imageProcessor = ImageProcessor.Builder()
            .add(ResizeOp(192, 192, ResizeOp.ResizeMethod.BILINEAR))
            .build()
        
        model = LiteModelMovenetSingleposeLightningTfliteFloat164.newInstance(this)
        
        imageView = findViewById(R.id.imageView)
        textureView = findViewById(R.id.textureView)
        recordingStatus = findViewById(R.id.recordingStatus)
        
        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        
        handlerThread = HandlerThread("cameraThread")
        handlerThread.start()
        handler = Handler(handlerThread.looper)
    }
    
    private fun initializeFilterSystem() {
        // Inizializza FilterManager con tutti i filtri disponibili
        FilterManager.registerDefaultFilters()
        FilterManager.addListener(this)
    }
    
    private fun initializeUI() {
        // Trova views
        captureButton = findViewById(R.id.captureButton)
        videoButton = findViewById(R.id.videoButton)
        layersContainer = findViewById(R.id.layersContainer)
        clearAllFiltersButton = findViewById(R.id.clearAllFiltersButton)

        // Setup RecyclerViews
        setupAvailableFiltersAdapter()
        setupLayersUi()

        findViewById<View>(R.id.openEffectLibraryButton).setOnClickListener { showEffectLibrary() }
        findViewById<View>(R.id.backButton).setOnClickListener { finish() }
        findViewById<View>(R.id.undoButton).setOnClickListener { performUndo() }
        findViewById<View>(R.id.redoButton).setOnClickListener { performRedo() }
        updateUndoRedoButtons()
        findViewById<View>(R.id.cancelExportButton).setOnClickListener {
            exportCancelled = true
            updateExportProgress(
                findViewById<ProgressBar>(R.id.exportProgressBar).progress,
                "CANCELLING SAFELY"
            )
        }
        findViewById<TextView>(R.id.projectTitle).text = "THEDROP / ${sourceName.uppercase(Locale.getDefault())}"
        findViewById<TextView>(R.id.sourceMetadata).text = if (isMediaPlayback) {
            if (playbackFromImage) "SOURCE / IMAGE / ${playbackDurationSeconds}S" else "SOURCE / VIDEO / LOCAL"
        } else {
            "CAMERA // BETA / ON DEVICE"
        }
        setupDropCurveControls()
        setupTargetMode()
        setupPreviewResize()

        // Exporter selection removed: only MediaRecorder exporter is supported now.
        val exporterSpinner = findViewById<Spinner>(R.id.exporterSpinner)
        exporterSpinner?.visibility = View.GONE

        // If launched in media playback mode, keep left capture as Save Frame and right button as Save Video
        if (isMediaPlayback) {
            // "SAVE CURRENT FRAME" hidden from the main flow — not central enough to
            // earn permanent screen space (docs/03 Piano v5 J5, point 6). Logic below
            // stays wired, not deleted: "per il momento" from the founder, reversible.
            captureButton.visibility = View.GONE
            videoButton.visibility = View.VISIBLE
            captureButton.setOnClickListener {
                captureButton.isEnabled = false
                Thread {
                    try {
                        val src = synchronized(this) { latestProcessedBitmap }
                        if (src == null) {
                            runOnUiThread {
                                Toast.makeText(this@UrbanCameraActivityRefactored, "No frame available to save", Toast.LENGTH_LONG).show()
                                captureButton.isEnabled = true
                            }
                        } else {
                            // Apply active filters on a copy before saving so saved frame always has filters applied
                            val processed = src.copy(Bitmap.Config.ARGB_8888, true)
                            try {
                                val canvas = Canvas(processed)
                                // processed, not src (docs/03 Piano v5 J8) — see processFrame().
                                FilterManager.applyFilters(canvas, processed) { roi ->
                                    detectPoseInRoi(src, roi, capResolutionForPreview = false)
                                }
                            } catch (e: Exception) {
                                android.util.Log.w("UrbanCamera", "Error applying filters while saving frame: ${e.message}")
                            }
                            val saved = saveBitmapToPublicPictures(processed, "frame_${System.currentTimeMillis()}.jpg")
                            runOnUiThread {
                                if (saved != null) {
                                    Toast.makeText(this@UrbanCameraActivityRefactored, "Frame saved: ${saved.absolutePath}", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(this@UrbanCameraActivityRefactored, "Failed to save frame", Toast.LENGTH_LONG).show()
                                }
                                captureButton.isEnabled = true
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("UrbanCamera", "Error saving frame: ${e.message}", e)
                        runOnUiThread {
                            Toast.makeText(this@UrbanCameraActivityRefactored, "Error saving frame: ${e.message}", Toast.LENGTH_LONG).show()
                            captureButton.isEnabled = true
                        }
                    }
                }.start()
            }

            videoButton.setOnClickListener {
                // docs/03 Piano v7 K3: un filtro spento in anteprima (l'occhio sullo
                // stack) resta fuori dall'export di default — chiedi esplicitamente
                // solo se ce n'è almeno uno, mai una divergenza preview/export silenziosa.
                fun beginExport() {
                    videoButton.isEnabled = false
                    pauseMediaPlayback()
                    exportCancelled = false
                    showExportProgress()

                    Thread {
                    var successMessage = ""
                    try {
                        android.util.Log.i("UrbanCamera", "=== STARTING VIDEO EXPORT ===")
                        clearExportFrames()

                        val uriStr = mediaPlaybackUri
                        if (uriStr.isNullOrEmpty()) {
                            throw IllegalStateException("No media URI")
                        }
                        val uri = android.net.Uri.parse(uriStr)

                        if (playbackFromImage) {
                            exportFramesFromImage(uri)
                        } else {
                            exportFramesFromVideo(uri)
                        }
                        if (exportCancelled) throw InterruptedException("Export cancelled")

                        val framesToExport = synchronized(framesForExport) { framesForExport.toList() }
                        if (framesToExport.isEmpty()) {
                            throw IllegalStateException("No frames generated")
                        }

                        if (ENABLE_EXPORT_DEBUG_DUMPS) try {
                            val paramsForDump = synchronized(framesForExportParams) {
                                framesForExportParams.take(framesToExport.size).toList()
                            }
                            val seedsForDump = synchronized(framesForExportSeeds) {
                                framesForExportSeeds.take(framesToExport.size).toList()
                            }
                            val sourcesForDump = synchronized(framesForExportSources) {
                                framesForExportSources.take(framesToExport.size).toList()
                            }
                            debugDumpFrames(framesToExport, paramsForDump, seedsForDump, sourcesForDump)
                        } catch (e: Exception) {
                            android.util.Log.w("UrbanCamera", "Could not write debug frames: ${e.message}")
                        }

                        updateExportProgress(48, "ENCODING MP4")
                        val tempFile = exportFramesWithMediaRecorder(framesToExport, TARGET_EXPORT_FPS)
                            ?: throw IllegalStateException("Encoder did not produce a file")
                        if (exportCancelled) {
                            tempFile.delete()
                            throw InterruptedException("Export cancelled")
                        }

                        updateExportProgress(92, "VALIDATING OUTPUT")
                        val validation = com.programminghut.pose_detection.media.MediaFileValidator.validate(
                            tempFile,
                            playbackDurationMs
                        )
                        if (!validation.isValid) {
                            tempFile.delete()
                            throw IllegalStateException("Invalid export: ${validation.reason}")
                        }

                        updateExportProgress(97, "PUBLISHING TO GALLERY")
                        if (publishValidatedVideo(tempFile) == null) {
                            throw IllegalStateException("Could not publish export")
                        }
                        tempFile.delete()
                        successMessage = "Video salvato in galleria · ${validation.width}×${validation.height}"
                        updateExportProgress(100, "EXPORT COMPLETE")
                    } catch (e: Exception) {
                        if (exportCancelled || e is InterruptedException) {
                            successMessage = "Export annullato"
                            android.util.Log.i("UrbanCamera", successMessage)
                        } else {
                            successMessage = "Export non riuscito: ${e.message ?: "errore sconosciuto"}"
                            android.util.Log.e("UrbanCamera", successMessage, e)
                        }
                    } finally {
                        clearExportFrames()
                        runOnUiThread {
                            hideExportProgress()
                            Toast.makeText(this@UrbanCameraActivityRefactored, successMessage, Toast.LENGTH_LONG).show()
                            videoButton.isEnabled = true
                        }
                    }
                }.start()
                }

                val hiddenFilters = com.programminghut.pose_detection.effects.FilterManager.getActiveFilters()
                    .any { !it.isPreviewVisible }
                if (!hiddenFilters) {
                    exportIncludeHiddenFilters = false
                    beginExport()
                } else {
                    androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("Filtri non visibili nell'anteprima")
                        .setMessage("Alcuni filtri sono spenti solo nell'anteprima live. Includerli nell'export?")
                        .setPositiveButton("SÌ, INCLUDI") { _, _ ->
                            exportIncludeHiddenFilters = true
                            beginExport()
                        }
                        .setNegativeButton("NO, ESCLUDI") { _, _ ->
                            exportIncludeHiddenFilters = false
                            beginExport()
                        }
                        .show()
                }
            }
        } else {
            // Normal camera behavior
            findViewById<View>(R.id.transportPanel).visibility = View.GONE
            (captureButton as? com.google.android.material.button.MaterialButton)?.text = "CAPTURE PHOTO"
            (videoButton as? com.google.android.material.button.MaterialButton)?.text = "RECORD"
            captureButton.setOnClickListener { capturePhoto() }
            videoButton.setOnClickListener { toggleVideoRecording() }
        }

        clearAllFiltersButton.setOnClickListener {
            recordUndoCheckpoint()
            FilterManager.deactivateAll()
            selectedFilter = null
            refreshLayers()
            availableFiltersAdapter.notifyDataSetChanged()
            updateTargetModeAvailability()
        }
    }

    /**
     * The filter tapped in the stack (docs/03 H3), or — if nothing was tapped yet,
     * or the tapped one got deactivated — the last active positionable filter, matching
     * the pre-H3 implicit behavior. Single source of truth for "which filter does
     * TARGET mode / recording move". Returned as `AdaptiveFilter` (not the narrower
     * `PositionableFilter`) so callers can also reach `.recordedMotion`/`.name`;
     * it is always additionally a `PositionableFilter`, cast at the call site when needed.
     */
    private fun targetPositionableFilter(): com.programminghut.pose_detection.effects.AdaptiveFilter? {
        val active = FilterManager.getActiveFilters()
        val selected = selectedFilter
        if (selected != null && selected in active && selected is com.programminghut.pose_detection.effects.PositionableFilter) {
            return selected
        }
        return active.lastOrNull { it is com.programminghut.pose_detection.effects.PositionableFilter }
    }

    /** Tap-to-select on the filter stack (docs/03 H3): highlights the card and re-targets TARGET mode. */
    private fun selectFilter(filter: com.programminghut.pose_detection.effects.AdaptiveFilter?) {
        selectedFilter = filter
        layerFilterAdapters.values.forEach { it.setSelectedFilter(filter) }
        updateTargetModeAvailability()
    }

    // ===== Undo/Redo (docs/03 Piano v5 I6) =====

    private fun currentEditorSnapshot(): com.programminghut.pose_detection.project.EditorSnapshot =
        com.programminghut.pose_detection.project.EditorSnapshot(
            layers = com.programminghut.pose_detection.project.EditProject.captureLayers(FilterManager.getLayers()),
            masterCurve = currentDropCurve
        )

    /**
     * Call BEFORE applying a *discrete* mutation (activate/deactivate a filter, add/
     * remove/rename/reorder a layer, reset parameters, add/delete a curve point, commit
     * a recording...). Deliberately not called on every tick of a continuous drag
     * (slider, curve point drag, canvas target drag) — see `EditorUndoStack` for why.
     */
    private fun recordUndoCheckpoint() {
        undoStack.recordBeforeChange(currentEditorSnapshot())
        updateUndoRedoButtons()
    }

    private fun restoreEditorSnapshot(snapshot: com.programminghut.pose_detection.project.EditorSnapshot) {
        currentDropCurve = snapshot.masterCurve
        dropCurveView.setCurve(snapshot.masterCurve)
        val restoredLayers = com.programminghut.pose_detection.project.EditProject.restoreLayers(
            snapshot.layers, FilterManager.getAvailableFilters()
        )
        FilterManager.restoreLayers(restoredLayers)
        // The restored objects are new clones — whatever selectedFilter pointed at no
        // longer exists as a live instance, keeping it would target nothing real.
        selectFilter(null)
        updateTimelineUi(currentPreviewPositionMs)
        refreshLayers()
        availableFiltersAdapter.notifyDataSetChanged()
        saveFilterSettings()
        updateUndoRedoButtons()
    }

    private fun performUndo() {
        val restored = undoStack.undo(currentEditorSnapshot()) ?: return
        restoreEditorSnapshot(restored)
    }

    private fun performRedo() {
        val restored = undoStack.redo(currentEditorSnapshot()) ?: return
        restoreEditorSnapshot(restored)
    }

    private fun updateUndoRedoButtons() {
        val undoButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.undoButton)
        val redoButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.redoButton)
        undoButton.isEnabled = undoStack.canUndo
        undoButton.alpha = if (undoStack.canUndo) 1f else 0.3f
        redoButton.isEnabled = undoStack.canRedo
        redoButton.alpha = if (undoStack.canRedo) 1f else 0.3f
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTargetMode() {
        val targetButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.targetModeButton)
        targetButton.setOnClickListener {
            isTargetMode = !isTargetMode
            if (!isTargetMode) stopRecordingMotion(commit = false)
            updateTargetModeAvailability()
        }
        findViewById<com.google.android.material.button.MaterialButton>(R.id.recordMotionButton).setOnClickListener {
            if (isRecordingMotion) {
                stopRecordingMotion(commit = true)
            } else {
                startRecordingMotion()
            }
            updateTargetModeAvailability()
        }
        imageView.setOnTouchListener { view, event ->
            if (!isTargetMode) return@setOnTouchListener false
            val filter = targetPositionableFilter() as? com.programminghut.pose_detection.effects.PositionableFilter
                ?: return@setOnTouchListener false
            val bitmap = latestProcessedBitmap ?: return@setOnTouchListener false
            val normalized = PreviewCoordinateMapper.mapFitCenter(
                touchX = event.x,
                touchY = event.y,
                viewWidth = view.width,
                viewHeight = view.height,
                sourceWidth = bitmap.width,
                sourceHeight = bitmap.height
            ) ?: return@setOnTouchListener false
            val normalizedX = normalized.first
            val normalizedY = normalized.second

            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN,
                android.view.MotionEvent.ACTION_MOVE -> {
                    filter.setNormalizedPosition(normalizedX, normalizedY)
                    if (isRecordingMotion) sampleMotion(normalizedX, normalizedY)
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    filter.setNormalizedPosition(normalizedX, normalizedY)
                    if (isRecordingMotion) sampleMotion(normalizedX, normalizedY)
                    saveFilterSettings()
                    view.performClick()
                    if (!isPreviewPlaying) prepareMediaPreview()
                    true
                }
                else -> true
            }
        }
        updateTargetModeAvailability()
    }

    /**
     * Starts a continuous motion recording (docs/03 H4): the timeline must be
     * advancing — recording is the performance, not a still pose — so playback
     * starts automatically if it wasn't already running.
     */
    private fun startRecordingMotion() {
        if (targetPositionableFilter() == null) return
        isRecordingMotion = true
        motionRecordingBuffer = mutableListOf()
        if (!isPreviewPlaying) startMediaPlayback()
    }

    private fun stopRecordingMotion(commit: Boolean) {
        if (!isRecordingMotion) return
        isRecordingMotion = false
        val buffer = motionRecordingBuffer
        motionRecordingBuffer = null
        if (commit && buffer != null && buffer.size >= 2) {
            recordUndoCheckpoint()
            targetPositionableFilter()?.recordedMotion =
                com.programminghut.pose_detection.effects.RecordedMotion(buffer.toList())
            saveFilterSettings()
        }
    }

    private fun sampleMotion(normalizedX: Float, normalizedY: Float) {
        motionRecordingBuffer?.add(
            com.programminghut.pose_detection.effects.MotionSample(
                positionMs = currentPreviewPositionMs,
                x = normalizedX,
                y = normalizedY
            )
        )
    }

    /** Long-press on the preview shrinks it, giving the controls below more room; long-press again restores it. */
    @SuppressLint("ClickableViewAccessibility")
    private fun setupPreviewResize() {
        val canvasContainer = findViewById<View>(R.id.canvasContainer)
        var isCompact = false
        val gestureDetector = android.view.GestureDetector(
            this,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(event: android.view.MotionEvent): Boolean = true
                override fun onLongPress(event: android.view.MotionEvent) {
                    isCompact = !isCompact
                    val params = canvasContainer.layoutParams as LinearLayout.LayoutParams
                    params.weight = if (isCompact) PREVIEW_COMPACT_WEIGHT else PREVIEW_EXPANDED_WEIGHT
                    canvasContainer.layoutParams = params
                }
            }
        )
        canvasContainer.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            false // Never consume: taps/drags inside (e.g. TARGET mode) must still reach imageView.
        }
    }

    private fun updateTargetModeAvailability() {
        val targetButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.targetModeButton)
        val recordButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.recordMotionButton)
        val timelineRow = findViewById<View>(R.id.recordingTimelineRow)
        val targetFilter = targetPositionableFilter()
        if (targetFilter == null || !isMediaPlayback) {
            isTargetMode = false
            stopRecordingMotion(commit = false)
            targetButton.visibility = View.GONE
            recordButton.visibility = View.GONE
            timelineRow.visibility = View.GONE
            return
        }
        // Compattati (docs/03 Piano v5 J5, punto 9): il nome del filtro non si ripete
        // qui — la card selezionata nello stack lo mostra già (docs/03 H3).
        targetButton.visibility = View.VISIBLE
        targetButton.text = if (isTargetMode) "● TARGETING" else "TARGET"
        val activeColor = if (isTargetMode) R.color.td_acid else R.color.td_surface
        val textColor = if (isTargetMode) R.color.td_ink else R.color.td_acid
        targetButton.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(this, activeColor)
        )
        targetButton.setTextColor(ContextCompat.getColor(this, textColor))

        // Recording only makes sense once TARGET mode is on — same drag, plus a timeline sampling it.
        recordButton.visibility = if (isTargetMode) View.VISIBLE else View.GONE
        recordButton.text = if (isRecordingMotion) {
            "■ STOP"
        } else if (targetFilter.recordedMotion != null) {
            "↻ RE-REC"
        } else {
            "● RECORD"
        }
        val recordActiveColor = if (isRecordingMotion) R.color.td_signal_red else R.color.td_surface
        val recordTextColor = if (isRecordingMotion) R.color.td_paper else R.color.td_signal_red
        recordButton.backgroundTintList = android.content.res.ColorStateList.valueOf(
            ContextCompat.getColor(this, recordActiveColor)
        )
        recordButton.setTextColor(ContextCompat.getColor(this, recordTextColor))

        // "0s ━━━━━ 8s" (docs/03 Piano v5 J7): a dedicated reference, visible only while
        // actually recording — the compact curve's playhead can be scrolled out of view
        // while a thumb is busy dragging on the canvas.
        timelineRow.visibility = if (isRecordingMotion) View.VISIBLE else View.GONE
        if (isRecordingMotion) {
            findViewById<TextView>(R.id.recordingTimelineEnd).text =
                "${(playbackDurationMs / 1000L)}s"
        }
    }

    private fun showExportProgress() {
        findViewById<View>(R.id.exportProgressOverlay).visibility = View.VISIBLE
        updateExportProgress(0, "PREPARING PROJECT")
    }

    private fun hideExportProgress() {
        findViewById<View>(R.id.exportProgressOverlay).visibility = View.GONE
    }

    private fun updateExportProgress(progress: Int, message: String) {
        runOnUiThread {
            findViewById<ProgressBar>(R.id.exportProgressBar).progress = progress.coerceIn(0, 100)
            findViewById<TextView>(R.id.exportProgressText).text = "$message / ${progress.coerceIn(0, 100)}%"
        }
    }

    private fun clearExportFrames() {
        val unique = java.util.Collections.newSetFromMap(
            java.util.IdentityHashMap<Bitmap, Boolean>()
        )
        synchronized(framesForExport) {
            unique.addAll(framesForExport)
            unique.addAll(framesForExportSources)
            framesForExport.clear()
            framesForExportParams.clear()
            framesForExportSeeds.clear()
            framesForExportSources.clear()
        }
        unique.forEach { bitmap ->
            try { if (!bitmap.isRecycled) bitmap.recycle() } catch (_: Exception) {}
        }
    }

    private fun publishValidatedVideo(file: File): String? {
        val displayName = "TheDrop_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var outputUri: android.net.Uri? = null
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_MOVIES + "/TheDrop")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                outputUri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                contentResolver.openOutputStream(outputUri, "w")?.use { output ->
                    FileInputStream(file).use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Could not open MediaStore output")
                contentResolver.update(outputUri, ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }, null, null)
                outputUri.toString()
            } catch (error: Exception) {
                outputUri?.let { contentResolver.delete(it, null, null) }
                android.util.Log.e("UrbanCamera", "Publishing failed: ${error.message}", error)
                null
            }
        } else {
            try {
                val folder = File(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES),
                    "TheDrop"
                ).apply { mkdirs() }
                val destination = File(folder, displayName)
                file.copyTo(destination, overwrite = true)
                android.media.MediaScannerConnection.scanFile(
                    this,
                    arrayOf(destination.absolutePath),
                    arrayOf("video/mp4"),
                    null
                )
                destination.absolutePath
            } catch (error: Exception) {
                android.util.Log.e("UrbanCamera", "Legacy publishing failed: ${error.message}", error)
                null
            }
        }
    }

    private fun setupDropCurveControls() {
        dropCurveView = findViewById(R.id.dropCurveView)
        transportButton = findViewById(R.id.transportButton)
        timecodeText = findViewById(R.id.timecodeText)
        energyText = findViewById(R.id.energyText)

        dropCurveView.setCurve(currentDropCurve)
        dropCurveView.onCurveChanged = { updated ->
            currentDropCurve = updated
            updateTimelineUi(currentPreviewPositionMs)
        }
        dropCurveView.onRequestExpand = { showMasterCurveEditor() }
        findViewById<View>(R.id.expandCurveButton).setOnClickListener {
            showMasterCurveEditor()
        }

        val presetButtons = mapOf(
            DropPreset.DROP_01 to findViewById<com.google.android.material.button.MaterialButton>(R.id.presetDropButton),
            DropPreset.BUILD to findViewById(R.id.presetBuildButton),
            DropPreset.PULSE to findViewById(R.id.presetPulseButton),
            DropPreset.FLAT to findViewById(R.id.presetFlatButton)
        )
        presetButtons.forEach { (preset, button) ->
            button.setOnClickListener {
                recordUndoCheckpoint()
                pauseMediaPlayback()
                currentDropPreset = preset
                currentDropCurve = DropCurve.preset(preset)
                dropCurveView.setCurve(currentDropCurve)
                presetButtons.forEach { (candidate, candidateButton) ->
                    val selected = candidate == preset
                    candidateButton.setTextColor(
                        ContextCompat.getColor(this, if (selected) R.color.td_ink else R.color.td_paper)
                    )
                    candidateButton.backgroundTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(this, if (selected) R.color.td_acid else R.color.td_surface)
                    )
                }
                currentPreviewPositionMs = 0L
                updateTimelineUi(0L)
                if (isMediaPlayback) prepareMediaPreview()
            }
        }
        findViewById<View>(R.id.resetCurveButton).setOnClickListener {
            recordUndoCheckpoint()
            currentDropCurve = DropCurve.preset(currentDropPreset)
            dropCurveView.setCurve(currentDropCurve)
            updateTimelineUi(currentPreviewPositionMs)
        }
        transportButton.setOnClickListener {
            if (isPreviewPlaying) pauseMediaPlayback() else startMediaPlayback()
        }
        setupDurationControl()
        updateTimelineUi(0L)
    }

    private fun showMasterCurveEditor() {
        showExpandedCurveEditor(
            title = "MASTER\nCURVE",
            getCurve = { currentDropCurve },
            setCurve = { updated ->
                currentDropCurve = updated
                dropCurveView.setCurve(updated)
                updateTimelineUi(currentPreviewPositionMs)
            },
            resetCurve = { DropCurve.preset(currentDropPreset) },
            onDismiss = { prepareMediaPreview() }
        )
    }

    /**
     * Curva a piena precisione (docs/03 I2): un solo dialog parametrico per master
     * e curva-di-filtro (I3) — nessuna variante "più povera" per l'uno o l'altro
     * caso (docs/02 4ter). `getCurve`/`setCurve` astraggono da dove la curva vive.
     */
    private fun showExpandedCurveEditor(
        title: String,
        getCurve: () -> DropCurve,
        setCurve: (DropCurve) -> Unit,
        resetCurve: () -> DropCurve,
        onDismiss: () -> Unit = {}
    ) {
        pauseMediaPlayback()
        val dialog = com.programminghut.pose_detection.ui.expandedEditorDialog(this)
        dialog.setContentView(R.layout.dialog_drop_curve_editor)

        dialog.findViewById<TextView>(R.id.curveEditorTitle).text = title
        val expandedCurve = dialog.findViewById<DropCurveView>(R.id.expandedDropCurveView)
        val status = dialog.findViewById<TextView>(R.id.curveEditorStatus)
        val deleteButton = dialog.findViewById<com.google.android.material.button.MaterialButton>(R.id.deleteCurvePointButton)
        expandedCurve.allowPointCreation = true
        expandedCurve.setCurve(getCurve())
        expandedCurve.setPlayhead(
            currentPreviewPositionMs.toFloat() / playbackDurationMs.coerceAtLeast(1L).toFloat()
        )
        expandedCurve.onPointSelected = { selected ->
            deleteButton.isEnabled = selected > 0 && selected < expandedCurve.getCurve().points.lastIndex
            status.text = if (selected >= 0) {
                "POINT ${selected + 1}/${expandedCurve.getCurve().points.size} / DRAG TO SHAPE"
            } else {
                "DRAG POINTS / DOUBLE TAP TO ADD / 0–6×"
            }
        }
        expandedCurve.onCurveChanged = { updated -> setCurve(updated) }

        // Checkpoint only on success, not inside onCurveChanged above: that callback also
        // fires on every tick of a continuous point drag, which undo deliberately excludes
        // (docs/03 I6) — only these discrete button actions get one, and only if something
        // actually changed (addPointAtPlayhead()/removeSelectedPoint() can no-op).
        dialog.findViewById<View>(R.id.addCurvePointButton).setOnClickListener {
            val before = currentEditorSnapshot()
            if (expandedCurve.addPointAtPlayhead()) {
                undoStack.recordBeforeChange(before)
                updateUndoRedoButtons()
            } else {
                Toast.makeText(this, "Sposta il playhead per aggiungere un punto", Toast.LENGTH_SHORT).show()
            }
        }
        deleteButton.setOnClickListener {
            val before = currentEditorSnapshot()
            if (expandedCurve.removeSelectedPoint()) {
                undoStack.recordBeforeChange(before)
                updateUndoRedoButtons()
            }
        }
        dialog.findViewById<View>(R.id.resetExpandedCurveButton).setOnClickListener {
            recordUndoCheckpoint()
            val reset = resetCurve()
            setCurve(reset)
            expandedCurve.setCurve(reset)
        }
        dialog.findViewById<View>(R.id.closeCurveEditorButton).setOnClickListener {
            dialog.dismiss()
            onDismiss()
        }

        dialog.show()
    }

    private fun setupDurationControl() {
        val durationButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.durationButton)
        if (!playbackFromImage) {
            durationButton.text = "SOURCE"
            durationButton.isEnabled = false
            return
        }
        durationButton.text = String.format(Locale.US, "%02dS", playbackDurationSeconds)
        durationButton.setOnClickListener {
            val durations = intArrayOf(5, 10, 15, 30)
            val labels = durations.map { "$it SECONDS" }.toTypedArray()
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("DURATION / PHOTO")
                .setItems(labels) { _, selected ->
                    pauseMediaPlayback()
                    playbackDurationSeconds = durations[selected]
                    playbackDurationMs = playbackDurationSeconds * 1_000L
                    currentPreviewPositionMs = 0L
                    durationButton.text = String.format(Locale.US, "%02dS", playbackDurationSeconds)
                    findViewById<TextView>(R.id.sourceMetadata).text =
                        "SOURCE / IMAGE / ${playbackDurationSeconds}S"
                    updateTimelineUi(0L)
                    prepareMediaPreview()
                }
                .setNegativeButton("CANCEL", null)
                .show()
        }
    }

    private fun updateTimelineUi(positionMs: Long) {
        if (!::timecodeText.isInitialized) return
        val safePosition = positionMs.coerceIn(0L, playbackDurationMs.coerceAtLeast(1L))
        val normalized = safePosition.toFloat() / playbackDurationMs.coerceAtLeast(1L).toFloat()
        dropCurveView.setPlayhead(normalized)
        timecodeText.text = "${formatTimecode(safePosition)} / ${formatTimecode(playbackDurationMs)}"
        val energy = currentDropCurve.energyAt(normalized)
        energyText.text = if (energy <= DropCurve.FILTERS_OFF_THRESHOLD) {
            "ENERGY OFF"
        } else {
            String.format(Locale.US, "ENERGY %.2f×", energy)
        }
        // Barra dedicata di registrazione (docs/03 Piano v5 J7) — stessa posizione
        // normalizzata della curva, vista separata pensata per restare visibile mentre
        // si registra un movimento.
        if (isRecordingMotion) {
            findViewById<ProgressBar>(R.id.recordingTimelineBar).progress = (normalized * 1000).toInt()
        }
    }

    private fun formatTimecode(valueMs: Long): String {
        val minutes = valueMs / 60_000L
        val seconds = (valueMs % 60_000L) / 1_000L
        val centiseconds = (valueMs % 1_000L) / 10L
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centiseconds)
    }
    
    private fun exportFramesFromImage(uri: android.net.Uri) {
        android.util.Log.i("UrbanCamera", "=== exportFramesFromImage START ===")
        try {
            val loadedBitmap = android.provider.MediaStore.Images.Media.getBitmap(contentResolver, uri)
            val sourceBitmap = scaleForExport(loadedBitmap)
            if (sourceBitmap !== loadedBitmap) loadedBitmap.recycle()
            android.util.Log.i("UrbanCamera", "Loaded image: ${sourceBitmap.width}x${sourceBitmap.height}")

            val fps = TARGET_EXPORT_FPS.coerceAtLeast(1)
            val totalFrames = (playbackDurationSeconds * fps).coerceAtLeast(1)
            android.util.Log.i("UrbanCamera", "Will generate $totalFrames frames at ${fps}fps for ${playbackDurationSeconds}s")

            val collectedStates = mutableListOf<Map<String, String>>()
            val collectedSeeds = mutableListOf<Long>()

            var firstFrame: Bitmap? = null
            for (i in 0 until totalFrames) {
                if (!shouldContinueProcessing || exportCancelled) {
                    android.util.Log.w("UrbanCamera", "Export cancelled by user")
                    break
                }

                val positionMs = i * 1_000L / fps
                FrameClock.setProjectTimeMs(positionMs, playbackDurationMs, currentDropCurve)
                val seed = projectSeedFor(positionMs)
                collectedSeeds.add(seed)
                collectedStates.add(captureFilterState())
                if (i == 0) firstFrame = renderBitmapWithFilters(sourceBitmap, collectedStates[0], seed)
                updateExportProgress((i * 45 / totalFrames), "PREPARING ${i + 1}/$totalFrames")
            }

            if (!exportCancelled && collectedSeeds.isNotEmpty()) {
                synchronized(framesForExport) {
                    framesForExport.add(firstFrame ?: sourceBitmap.copy(Bitmap.Config.ARGB_8888, false))
                    framesForExportParams.addAll(collectedStates)
                    framesForExportSeeds.addAll(collectedSeeds)
                    framesForExportSources.add(sourceBitmap)
                }
            } else {
                firstFrame?.recycle()
                sourceBitmap.recycle()
            }
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "exportFramesFromImage FAILED: ${e.message}", e)
            throw e
        }
        android.util.Log.i("UrbanCamera", "=== exportFramesFromImage END ===")
    }
    
    private fun exportFramesFromVideo(uri: android.net.Uri) {
        android.util.Log.i("UrbanCamera", "=== exportFramesFromVideo START ===")
        val retriever = android.media.MediaMetadataRetriever()
        var tempCopiedFile: File? = null
        
        try {
            // Try to get persistable URI permission
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                val takeFlags = intent.flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (uri.scheme == "content" && takeFlags != 0) {
                    try {
                        contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        android.util.Log.i("UrbanCamera", "Persistable URI permission granted")
                    } catch (e: SecurityException) {
                        android.util.Log.w("UrbanCamera", "Could not get persistable URI permission: ${e.message}")
                    }
                }
            }
            
            // Try to set data source with multiple fallback strategies
            var dataSourceSet = false
            
            // Strategy 1: Direct context + URI
            try {
                retriever.setDataSource(this@UrbanCameraActivityRefactored, uri)
                dataSourceSet = true
                android.util.Log.i("UrbanCamera", "Data source set via context+URI")
            } catch (e: Exception) {
                android.util.Log.w("UrbanCamera", "Failed to set data source via context+URI: ${e.message}")
            }
            
            // Strategy 2: File descriptor (for content:// URIs)
            if (!dataSourceSet && (uri.scheme == "content" || uri.scheme == "file")) {
                try {
                    contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        retriever.setDataSource(pfd.fileDescriptor)
                        dataSourceSet = true
                        android.util.Log.i("UrbanCamera", "Data source set via file descriptor")
                    }
                } catch (e: Exception) {
                    android.util.Log.w("UrbanCamera", "Failed to set data source via file descriptor: ${e.message}")
                }
            }
            
            // Strategy 3: Copy to temp file and open by path
            if (!dataSourceSet) {
                tempCopiedFile = copyUriToTempFile(this@UrbanCameraActivityRefactored, uri)
                if (tempCopiedFile != null) {
                    android.util.Log.i("UrbanCamera", "Copied to temp file: ${tempCopiedFile.absolutePath}")
                    
                    // Try multiple ways to open the temp file
                    try {
                        FileInputStream(tempCopiedFile).use { fis ->
                            retriever.setDataSource(fis.fd)
                            dataSourceSet = true
                            android.util.Log.i("UrbanCamera", "Data source set via temp file descriptor")
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("UrbanCamera", "Failed via temp file descriptor: ${e.message}")
                        
                        try {
                            retriever.setDataSource(tempCopiedFile.absolutePath)
                            dataSourceSet = true
                            android.util.Log.i("UrbanCamera", "Data source set via temp file path")
                        } catch (e2: Exception) {
                            android.util.Log.w("UrbanCamera", "Failed via temp file path: ${e2.message}")
                            
                            try {
                                retriever.setDataSource("file://${tempCopiedFile.absolutePath}")
                                dataSourceSet = true
                                android.util.Log.i("UrbanCamera", "Data source set via file:// URL")
                            } catch (e3: Exception) {
                                android.util.Log.e("UrbanCamera", "All temp file strategies failed: ${e3.message}")
                            }
                        }
                    }
                }
            }
            
            if (!dataSourceSet) {
                throw RuntimeException("Could not set data source for video URI")
            }
            
            // Extract frames at target FPS
            val fps = TARGET_EXPORT_FPS.coerceAtLeast(1)
            val frameIntervalUs = 1_000_000L / fps
            val maxDurationUs = playbackDurationMs * 1_000L
            val estimatedFrames = ((maxDurationUs / frameIntervalUs).toInt())
            android.util.Log.i("UrbanCamera", "Will extract ~$estimatedFrames frames at ${fps}fps for ${playbackDurationSeconds}s")

            val collected = mutableListOf<Bitmap>()
            val collectedStates = mutableListOf<Map<String, String>>()
            val collectedSeeds = mutableListOf<Long>()
            var frameIndex = 0
            var timeUs = 0L

            while (timeUs <= maxDurationUs && shouldContinueProcessing && !exportCancelled) {
                // Update progress
                val progress = ((timeUs.toFloat() / maxDurationUs) * 100).toInt().coerceIn(0, 100)
                updateExportProgress(progress * 45 / 100, "EXTRACTING ${frameIndex + 1}/$estimatedFrames")
                
                val frame = retriever.getFrameAtTime(timeUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST)
                
                if (frame != null) {
                    try {
                        val sourceFrame = scaleForExport(frame)
                        if (sourceFrame !== frame) frame.recycle()
                        val positionMs = timeUs / 1_000L
                        FrameClock.setProjectTimeMs(positionMs, playbackDurationMs, currentDropCurve)
                        val seed = projectSeedFor(positionMs)
                        collected.add(sourceFrame)
                        collectedStates.add(captureFilterState())
                        collectedSeeds.add(seed)
                        
                        if ((frameIndex + 1) % 30 == 0) {
                            android.util.Log.i("UrbanCamera", "Extracted ${frameIndex+1} frames")
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("UrbanCamera", "Error processing frame $frameIndex: ${e.message}")
                    }
                }
                
                timeUs += frameIntervalUs
                frameIndex++
            }
            
            android.util.Log.i("UrbanCamera", "Frame extraction complete: ${collected.size} frames")
            
            if (collected.isNotEmpty()) {
                synchronized(framesForExport) {
                    framesForExport.addAll(collected)
                    framesForExportParams.addAll(collectedStates)
                    framesForExportSeeds.addAll(collectedSeeds)
                }
                android.util.Log.i("UrbanCamera", "✓ Frames stored in export list")
            } else {
                android.util.Log.e("UrbanCamera", "✗ No frames extracted!")
            }
            
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "exportFramesFromVideo FAILED: ${e.message}", e)
            e.printStackTrace()
            throw e
        } finally {
            try {
                retriever.release()
            } catch (e: Exception) {
                android.util.Log.w("UrbanCamera", "Error releasing retriever: ${e.message}")
            }
            
            tempCopiedFile?.let {
                try {
                    it.delete()
                } catch (e: Exception) {
                    android.util.Log.w("UrbanCamera", "Error deleting temp file: ${e.message}")
                }
            }
        }
        android.util.Log.i("UrbanCamera", "=== exportFramesFromVideo END ===")
    }
    
    private fun setupAvailableFiltersAdapter() {
        availableFiltersAdapter = AvailableFiltersAdapter(
            filters = FilterManager.getAvailableFilters(),
            onFilterClick = { prototype ->
                // Tap always adds a new instance (docs/03 Piano v5 I4, docs/02 4sexies) —
                // removal only happens from the stack, never by re-tapping the library tile.
                // onFilterActivated() (FilterChangeListener) already refreshes this adapter's
                // active-instance counters, no need to do it again here.
                recordUndoCheckpoint()
                // Lands in the layer currently on screen (docs/03 Piano v5 J1) — before this
                // fix it always landed in the *last* layer regardless of what was in view.
                val targetLayerId = FilterManager.getLayers().getOrNull(currentLayerIndex)?.id
                val instance = FilterManager.activateFilter(prototype, targetLayerId)
                selectFilter(instance) // the newly activated instance is the natural TARGET, docs/03 H3
            },
            onFilterLongClick = { filter ->
                showFilterParamsDialog(filter)
            }
        )
    }

    /**
     * Effect library as a dedicated panel (docs/03 I1), opened from a visible button
     * — not a permanently-visible section of the editor scroll, and not a gesture as
     * the sole entry point (docs/04, "gesture mai senza backup visibile"). Same
     * expanded-panel chrome as the curve editor and filter parameters (H3).
     * `availableFiltersAdapter` is a persistent field reused across opens; only the
     * RecyclerView/chips it's attached to are recreated each time.
     */
    private fun showEffectLibrary() {
        val dialog = com.programminghut.pose_detection.ui.expandedEditorDialog(this)
        dialog.setContentView(R.layout.dialog_effect_library)

        val recycler = dialog.findViewById<RecyclerView>(R.id.libraryAvailableFiltersRecycler)
        recycler.layoutManager = GridLayoutManager(this, 4, GridLayoutManager.HORIZONTAL, false)
        recycler.adapter = availableFiltersAdapter
        availableFiltersAdapter.setFilters(FilterManager.getAvailableFilters())

        setupFilterCategoryChips(dialog.findViewById(R.id.libraryFilterCategoryChips))

        dialog.findViewById<View>(R.id.closeEffectLibraryButton).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    /**
     * Category chips above the effect library grid. Without this the catalog is a
     * single undifferentiated horizontal-scroll grid that gets worse to browse with
     * every filter added — the exact problem docs/02 flags ("il catalogo può usare
     * più righe e categorie quando cresce").
     */
    private fun setupFilterCategoryChips(chipContainer: LinearLayout) {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        chipContainer.removeAllViews()
        val entries: List<Pair<String, com.programminghut.pose_detection.effects.FilterCategory?>> =
            listOf("ALL" to null) +
                com.programminghut.pose_detection.effects.FilterCategory.entries.map { it.label to it }

        val chips = mutableListOf<com.google.android.material.button.MaterialButton>()

        fun applySelection(selectedIndex: Int) {
            chips.forEachIndexed { index, chip ->
                val selected = index == selectedIndex
                chip.backgroundTintList = android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(this, if (selected) R.color.td_acid else R.color.td_surface)
                )
                chip.setTextColor(ContextCompat.getColor(this, if (selected) R.color.td_ink else R.color.td_paper))
            }
        }

        entries.forEachIndexed { index, (label, category) ->
            val chip = com.google.android.material.button.MaterialButton(
                this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = label
                textSize = 9f
                typeface = android.graphics.Typeface.MONOSPACE
                minWidth = 0
                minimumWidth = 0
                minHeight = dp(48) // legge di Fitts, docs/04: 48dp minimo anche per chip di solo testo
                minimumHeight = dp(48)
                insetTop = 0
                insetBottom = 0
                cornerRadius = 0
                strokeColor = android.content.res.ColorStateList.valueOf(
                    ContextCompat.getColor(this@UrbanCameraActivityRefactored, R.color.td_paper)
                )
                setPadding(dp(14), dp(4), dp(14), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
            }
            chip.setOnClickListener {
                val filtered = if (category == null) {
                    FilterManager.getAvailableFilters()
                } else {
                    FilterManager.getAvailableFilters().filter { it.category == category }
                }
                availableFiltersAdapter.setFilters(filtered)
                applySelection(index)
            }
            chips.add(chip)
            chipContainer.addView(chip)
        }
        applySelection(0)
    }

    /** Which layer is on screen. Editing shows one layer at a time (docs/02 4bis); an overview/deck mode for reordering many at once is not built yet (docs/03 H2). */
    private var currentLayerIndex = 0

    private fun setupLayersUi() {
        findViewById<com.google.android.material.button.MaterialButton>(R.id.addLayerButton).setOnClickListener {
            recordUndoCheckpoint()
            FilterManager.addLayer()
            currentLayerIndex = FilterManager.getLayers().lastIndex.coerceAtLeast(0)
            refreshLayers()
        }
        findViewById<ImageView>(R.id.layerPrevButton).setOnClickListener { changeLayerPage(-1) }
        findViewById<ImageView>(R.id.layerNextButton).setOnClickListener { changeLayerPage(1) }
        findViewById<View>(R.id.layerOverviewButton).setOnClickListener { showLayerOverview() }
        refreshLayers()
    }

    /**
     * Overview deck (docs/03 Piano v5 J6, docs/02 4bis): all layers as a mazzo, reachable
     * by an explicit button — not a state hidden inside editing. Reordering (drag) and
     * delete/duplicate (swipe) live only here, never duplicated as extra arrows on the
     * single-layer editing card (the founder's point 7).
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun showLayerOverview() {
        val dialog = com.programminghut.pose_detection.ui.expandedEditorDialog(this)
        dialog.setContentView(R.layout.dialog_layer_overview)

        val recycler = dialog.findViewById<RecyclerView>(R.id.layerOverviewRecycler)
        val adapter = com.programminghut.pose_detection.adapters.LayerOverviewAdapter(
            onSelect = { layer ->
                val index = FilterManager.getLayers().indexOfFirst { it.id == layer.id }
                if (index >= 0) currentLayerIndex = index
                refreshLayers()
                dialog.dismiss()
            },
            onRename = { layer -> promptRenameLayer(layer) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        fun refreshOverview() {
            val currentLayerId = FilterManager.getLayers().getOrNull(currentLayerIndex)?.id
            adapter.submitLayers(FilterManager.getLayers(), currentLayerId)
        }
        refreshOverview()

        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            // One checkpoint per drag *gesture*, not per position swap — onMove() can
            // fire many times while a finger drags across several cards (docs/03 I6:
            // continuous gestures get one checkpoint at the start, not one per tick).
            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    recordUndoCheckpoint()
                }
            }

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = vh.adapterPosition
                val to = target.adapterPosition
                if (from < 0 || to < 0) return false
                FilterManager.moveLayer(from, to)
                if (currentLayerIndex == from) {
                    currentLayerIndex = to
                } else if (from < currentLayerIndex && to >= currentLayerIndex) {
                    currentLayerIndex--
                } else if (from > currentLayerIndex && to <= currentLayerIndex) {
                    currentLayerIndex++
                }
                refreshOverview()
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.adapterPosition
                val layer = adapter.layerAt(position) ?: return
                recordUndoCheckpoint()
                if (direction == ItemTouchHelper.LEFT) {
                    FilterManager.removeLayer(layer.id)
                    if (currentLayerIndex >= FilterManager.getLayers().size) {
                        currentLayerIndex = (FilterManager.getLayers().size - 1).coerceAtLeast(0)
                    }
                } else {
                    FilterManager.duplicateLayer(layer.id)
                }
                refreshOverview()
                refreshLayers()
            }

            override fun onChildDraw(
                c: android.graphics.Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE) {
                    val itemView = viewHolder.itemView
                    val paint = android.graphics.Paint().apply {
                        color = ContextCompat.getColor(
                            this@UrbanCameraActivityRefactored,
                            if (dX < 0) R.color.td_signal_red else R.color.td_acid
                        )
                    }
                    c.drawRect(
                        itemView.left.toFloat(), itemView.top.toFloat(),
                        itemView.right.toFloat(), itemView.bottom.toFloat(), paint
                    )
                }
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        })
        itemTouchHelper.attachToRecyclerView(recycler)

        dialog.findViewById<View>(R.id.closeLayerOverviewButton).setOnClickListener {
            dialog.dismiss()
            refreshLayers()
        }
        dialog.show()
    }

    private fun changeLayerPage(direction: Int) {
        val count = FilterManager.getLayers().size
        if (count == 0) return
        val next = (currentLayerIndex + direction).coerceIn(0, count - 1)
        if (next == currentLayerIndex) return
        currentLayerIndex = next
        refreshLayers()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun refreshLayers() {
        if (!::layersContainer.isInitialized) return
        layersContainer.removeAllViews()
        layerFilterAdapters.clear()
        val layers = FilterManager.getLayers()

        val indexLabel = findViewById<TextView>(R.id.layerPagerIndex)
        val prevButton = findViewById<ImageView>(R.id.layerPrevButton)
        val nextButton = findViewById<ImageView>(R.id.layerNextButton)

        if (layers.isEmpty()) {
            indexLabel.text = "NO LAYERS YET"
            prevButton.alpha = 0.3f
            nextButton.alpha = 0.3f
            updateTargetModeAvailability()
            return
        }
        currentLayerIndex = currentLayerIndex.coerceIn(0, layers.lastIndex)
        val index = currentLayerIndex
        val layer = layers[index]
        indexLabel.text = "LAYER ${index + 1} / ${layers.size}"
        prevButton.alpha = if (index > 0) 1f else 0.3f
        nextButton.alpha = if (index < layers.lastIndex) 1f else 0.3f

        val card = layoutInflater.inflate(R.layout.item_active_layer, layersContainer, false)
        val nameView = card.findViewById<TextView>(R.id.layerName)
        val filtersRecycler = card.findViewById<RecyclerView>(R.id.layerFiltersRecycler)
        val deleteButton = card.findViewById<com.google.android.material.button.MaterialButton>(R.id.layerDeleteButton)

        nameView.text = layer.name
        nameView.setOnLongClickListener { promptRenameLayer(layer); true }

        val adapter = ActiveFiltersAdapter(
            onFilterRemove = { filter ->
                recordUndoCheckpoint()
                FilterManager.deactivateFilter(filter)
                if (filter === selectedFilter) selectFilter(null)
                availableFiltersAdapter.notifyDataSetChanged()
                refreshLayers()
            },
            onFilterLongClick = { filter -> showFilterParamsDialog(filter) },
            onFilterSelect = { filter -> selectFilter(filter) },
            onPreviewVisibilityToggle = {
                // Nessun recordUndoCheckpoint() qui, deliberatamente (docs/03 Piano v7
                // K3) — stato di visualizzazione per lavorare più veloce, non una
                // decisione creativa da poter annullare. Stesso pattern di
                // onParametersChanged: re-render debounced + salvataggio immediato.
                handler.removeCallbacks(parameterUpdateRunnable)
                parametersUpdatePending = true
                handler.postDelayed(parameterUpdateRunnable, 100)
                saveFilterSettings()
            }
        )
        adapter.updateFilters(layer.filters)
        adapter.setSelectedFilter(selectedFilter)
        layerFilterAdapters[layer.id] = adapter
        filtersRecycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        filtersRecycler.adapter = adapter

        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.adapterPosition
                if (position >= 0 && position < layer.filters.size) {
                    val filter = layer.filters[position]
                    recordUndoCheckpoint()
                    FilterManager.deactivateFilter(filter)
                    if (filter === selectedFilter) selectFilter(null)
                    availableFiltersAdapter.notifyDataSetChanged()
                    refreshLayers()
                }
            }
        })
        // Was gated behind `!isMediaPlayback` — since the editor is always launched
        // with isMediaPlayback = true in every real flow, swipe-to-remove never
        // actually attached (docs/03 Piano v5 J2, confirmed real bug).
        itemTouchHelper.attachToRecyclerView(filtersRecycler)

        // Reordering moved entirely to the overview deck (docs/03 Piano v5 J6) — no
        // longer duplicated here as up/down arrows alongside the pager's left/right.

        deleteButton.setOnClickListener {
            recordUndoCheckpoint()
            FilterManager.removeLayer(layer.id)
            availableFiltersAdapter.notifyDataSetChanged()
            refreshLayers()
        }

        // Horizontal swipe changes the active layer (docs/02 4bis, the founder's stated
        // primary navigation). Does not consume the touch: the nested filter recycler and
        // curve view still need their own drags for their own gestures to keep working.
        val swipeDetector = android.view.GestureDetector(
            this,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(event: android.view.MotionEvent): Boolean = true
                override fun onFling(
                    downEvent: android.view.MotionEvent?,
                    moveEvent: android.view.MotionEvent,
                    velocityX: Float,
                    velocityY: Float
                ): Boolean {
                    val start = downEvent ?: return false
                    val dx = moveEvent.x - start.x
                    val dy = moveEvent.y - start.y
                    if (kotlin.math.abs(dx) <= kotlin.math.abs(dy) || kotlin.math.abs(dx) < 80f) return false
                    changeLayerPage(if (dx < 0) 1 else -1)
                    return true
                }
            }
        )
        card.setOnTouchListener { _, event ->
            swipeDetector.onTouchEvent(event)
            false
        }

        layersContainer.addView(card)
        updateTargetModeAvailability()
    }

    private fun promptRenameLayer(layer: com.programminghut.pose_detection.effects.Layer) {
        val input = android.widget.EditText(this).apply {
            setText(layer.name)
            setTextColor(ContextCompat.getColor(this@UrbanCameraActivityRefactored, R.color.td_paper))
            setSelection(text.length)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("RENAME LAYER")
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                val newName = input.text.toString().trim()
                if (newName.isNotEmpty()) {
                    recordUndoCheckpoint()
                    FilterManager.renameLayer(layer.id, newName)
                    refreshLayers()
                }
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun showFilterParamsDialog(filter: com.programminghut.pose_detection.effects.AdaptiveFilter) {
        // docs/03 Piano v7 K4 (punto 4): il pannello mostra il frame reale del
        // progetto, non più il campione condiviso — ridotto a una taglia piccola
        // apposta, il buffer si ridisegna ogni 120ms (FilterPreviewView) e non deve
        // farlo su un bitmap a piena risoluzione. Posa rilevata sulla ROI di *questo*
        // filtro (docs/03 Piano v7 K3), non sull'intero frame: la preview deve
        // mostrare esattamente cosa vedrà quel filtro, non un'approssimazione.
        val previewSource = latestProcessedBitmap?.let { scaleForFilterPreviewDialog(it) }
        val previewPose = if (previewSource != null && filter.requiresPose) {
            detectPoseInRoi(previewSource, filter.roiClipRect(previewSource.width, previewSource.height), capResolutionForPreview = true)
        } else null

        val bottomSheet = FilterParamsBottomSheet(
            context = this,
            filter = filter,
            realMediaSource = previewSource,
            realMediaPose = previewPose,
            onParametersChanged = {
                // Debouncing: segnala che c'è un update pendente invece di chiamare direttamente processFrame()
                // Il loop di processing principale lo gestirà
                handler.removeCallbacks(parameterUpdateRunnable)
                parametersUpdatePending = true
                handler.postDelayed(parameterUpdateRunnable, 100)
                // Salva subito i parametri modificati
                saveFilterSettings()
            },
            onEditCurve = { target -> showFilterCurveEditor(target) },
            onRemove = { target ->
                recordUndoCheckpoint()
                FilterManager.deactivateFilter(target)
                if (target === selectedFilter) selectFilter(null)
                availableFiltersAdapter.notifyDataSetChanged()
                refreshLayers()
            },
            onReset = { recordUndoCheckpoint() }
        )
        bottomSheet.show()
    }

    /** Curva propria del filtro (docs/03 Piano v5 I3), stesso editor generalizzato di I2. */
    private fun showFilterCurveEditor(filter: com.programminghut.pose_detection.effects.AdaptiveFilter) {
        showExpandedCurveEditor(
            title = "${filter.name.uppercase(Locale.US)}\nCURVE",
            getCurve = { filter.curve },
            setCurve = { updated ->
                filter.curve = updated
                saveFilterSettings()
            },
            resetCurve = { DropCurve.preset(DropPreset.FLAT) },
            onDismiss = { prepareMediaPreview() }
        )
    }
    
    // ===== FilterChangeListener Implementation =====
    
    override fun onFilterActivated(filter: com.programminghut.pose_detection.effects.AdaptiveFilter) {
        runOnUiThread {
            refreshLayers()
            availableFiltersAdapter.notifyDataSetChanged()
        }
    }

    override fun onFilterDeactivated(filter: com.programminghut.pose_detection.effects.AdaptiveFilter) {
        runOnUiThread {
            refreshLayers()
            availableFiltersAdapter.notifyDataSetChanged()
        }
    }

    override fun onFiltersReordered(filters: List<com.programminghut.pose_detection.effects.AdaptiveFilter>) {
        runOnUiThread {
            refreshLayers()
        }
    }

    override fun onAllFiltersDeactivated() {
        runOnUiThread {
            refreshLayers()
            availableFiltersAdapter.notifyDataSetChanged()
        }
    }

    override fun onLayersChanged(layers: List<com.programminghut.pose_detection.effects.Layer>) {
        runOnUiThread { refreshLayers() }
    }
    
    // ===== Camera Setup =====
    
    private fun setupTextureListener() {
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                openCamera()
                configureTransform(width, height)
            }
            
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                configureTransform(width, height)
            }
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }
    }
    
    private fun configureTransform(viewWidth: Int, viewHeight: Int) {
        if (viewWidth == 0 || viewHeight == 0) return
        
        val rotation = windowManager.defaultDisplay.rotation
        val matrix = android.graphics.Matrix()
        val viewRect = android.graphics.RectF(0f, 0f, viewWidth.toFloat(), viewHeight.toFloat())
        val bufferRect = android.graphics.RectF(0f, 0f, 1080f, 1920f)
        val centerX = viewRect.centerX()
        val centerY = viewRect.centerY()
        
        when (rotation) {
            Surface.ROTATION_0 -> {
                // Portrait normale - nessuna trasformazione necessaria
            }
            Surface.ROTATION_90 -> {
                // Ruota 90 gradi
                bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
                matrix.setRectToRect(viewRect, bufferRect, android.graphics.Matrix.ScaleToFit.FILL)
                matrix.postRotate(90f, centerX, centerY)
            }
            Surface.ROTATION_180 -> {
                // Ruota 180 gradi
                matrix.postRotate(180f, centerX, centerY)
            }
            Surface.ROTATION_270 -> {
                // Ruota 270 gradi
                bufferRect.offset(centerX - bufferRect.centerX(), centerY - bufferRect.centerY())
                matrix.setRectToRect(viewRect, bufferRect, android.graphics.Matrix.ScaleToFit.FILL)
                matrix.postRotate(270f, centerX, centerY)
            }
        }
        
        textureView.setTransform(matrix)
    }
    
    @SuppressLint("MissingPermission")
    private fun openCamera() {
        val cameraId = if (selectedCameraIndex >= 0) {
            cameraManager.cameraIdList[selectedCameraIndex]
        } else {
            cameraManager.cameraIdList.find { id ->
                val characteristics = cameraManager.getCameraCharacteristics(id)
                characteristics.get(CameraCharacteristics.LENS_FACING) == 
                    if (isFrontCamera) CameraCharacteristics.LENS_FACING_FRONT 
                    else CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList[0]
        }
        
        cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                cameraDevice = camera
                startCameraPreview()
            }
            
            override fun onDisconnected(camera: CameraDevice) {
                camera.close()
                cameraDevice = null
            }
            
            override fun onError(camera: CameraDevice, error: Int) {
                camera.close()
                cameraDevice = null
            }
        }, handler)
    }
    
    private fun startCameraPreview() {
        val surfaceTexture = textureView.surfaceTexture
        if (surfaceTexture == null) {
            android.util.Log.e("UrbanCamera", "SurfaceTexture nullo in startCameraPreview")
            return
        }
        surfaceTexture.setDefaultBufferSize(1920, 1080)
        val surface = Surface(surfaceTexture)
        val camera = cameraDevice
        if (camera == null) {
            android.util.Log.e("UrbanCamera", "cameraDevice nullo in startCameraPreview")
            return
        }
        val captureRequestBuilder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
        captureRequestBuilder.addTarget(surface)
        camera.createCaptureSession(
            listOf(surface),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    cameraCaptureSession = session
                    captureRequestBuilder.set(
                        CaptureRequest.CONTROL_MODE,
                        CameraMetadata.CONTROL_MODE_AUTO
                    )
                    val captureRequest = captureRequestBuilder.build()
                    try {
                        session.setRepeatingRequest(captureRequest, null, handler)
                        startFrameProcessing()
                    } catch (e: Exception) {
                        android.util.Log.e("UrbanCamera", "Error starting preview: ${e.message}", e)
                    }
                }
                override fun onConfigureFailed(session: CameraCaptureSession) {
                    runOnUiThread {
                        Toast.makeText(
                            this@UrbanCameraActivityRefactored,
                            "Camera configuration failed",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            handler
        )
    }
    
    private fun startFrameProcessing() {
        shouldContinueProcessing = true
        handler.post(object : Runnable {
            override fun run() {
                if (shouldContinueProcessing && !isProcessingFrame && textureView.isAvailable) {
                    isProcessingFrame = true
                    try {
                        val bitmap = textureView.bitmap
                        if (bitmap == null) {
                            android.util.Log.w("UrbanCamera", "Bitmap null in startFrameProcessing")
                        } else {
                            latestProcessedBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                            processFrame()
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("UrbanCamera", "Error capturing frame: ${e.message}", e)
                    } finally {
                        isProcessingFrame = false
                    }
                }
                if (shouldContinueProcessing) {
                    handler.postDelayed(this, 33)
                }
            }
        })
    }
    
    private fun processFrame() {
        try {
            val sourceBitmap = latestProcessedBitmap
            if (sourceBitmap == null) {
                android.util.Log.w("UrbanCamera", "latestProcessedBitmap nullo in processFrame")
                return
            }
            val outputBitmap = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(outputBitmap)
            // outputBitmap, not sourceBitmap (docs/03 Piano v5 J8): canvas draws mutate
            // outputBitmap in place, so passing it as the "bitmap to read from" too means
            // each filter sees whatever previous filters in the stack already drew —
            // before this fix, every full-frame filter (Blur, ColorAdjustment,
            // UrbanBoxes, Kaleidoscope, ChromaticAberration, PixelSort — anything that
            // reads pixels, not just draws geometry) always read the pristine original,
            // so stack order never had a visible effect between two of them. Pose
            // detection deliberately still reads sourceBitmap below, unaffected —
            // analysis and rendering are different concerns (docs/02).
            //
            // Posa richiesta per-istanza, dentro la ROI di quella istanza (docs/03
            // Piano v7 K3) — sostituisce il vecchio calcolo unico condiviso da tutti i
            // filtri. `FrameClock.filtersEnabled` resta il gate più esterno: a energia
            // sotto soglia nessun filtro disegna comunque, non ha senso rilevare la posa.
            FilterManager.applyFilters(canvas, outputBitmap) { roi ->
                if (!FrameClock.filtersEnabled) null
                else detectPoseInRoi(sourceBitmap, roi, capResolutionForPreview = true)
            }
            runOnUiThread {
                imageView.setImageBitmap(outputBitmap)
            }
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "Error in processFrame: ${e.message}", e)
        }
    }

    // Process a single bitmap (used for media playback). Runs the same detection + filters pipeline synchronously on handler thread.
    private fun processBitmapForMedia(bitmap: Bitmap) {
        try {
            val previous = latestProcessedBitmap
            latestProcessedBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)
            if (previous != null && previous !== bitmap && !previous.isRecycled) previous.recycle()
            // Reuse same processing logic as processFrame by setting latestProcessedBitmap and calling processFrame
            processFrame()
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "Error processBitmapForMedia: ${e.message}", e)
        }
    }

    /**
     * Runs pose detection once, on the exact sample bitmap [FilterPreviewView] renders
     * — otherwise pose-dependent filters (Skeleton, GlowDots, UrbanBoxes) show an
     * untouched photo in every preview regardless of parameters (docs/03 I5). One
     * inference for the whole app process, not per dialog open or per card.
     *
     * Runs on the main thread, not `handler` (the "cameraThread" `HandlerThread`):
     * `model` (the TFLite interpreter) is created on the main thread in
     * `initializeComponents()`, and calling `.process()` on it from a different
     * thread crashed natively (SIGSEGV inside `NativeInterpreterWrapper.run`,
     * confirmed on-device) — this codebase's TFLite wrapper is not safe to call
     * off its creation thread. `postDelayed` just keeps this one-time cost off the
     * very first frame, not to change which thread it runs on.
     */
    private fun computeSamplePreviewPoseOnce() {
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            val sample = com.programminghut.pose_detection.ui.FilterPreviewView.sampleBitmapFor(resources)
            val keypoints = detectPoseOnBitmap(sample)
            com.programminghut.pose_detection.ui.FilterPreviewView.providePoseKeypoints(keypoints)
        }, 400L)
    }

    // Detect pose keypoints for a bitmap without modifying shared state. Returns scaled keypoints or null.
    // synchronized(poseModelLock): model.process() is not safe to call concurrently
    // with processFrame()'s own call, which can run on a different thread at the same time.
    private fun detectPoseOnBitmap(bitmap: Bitmap): FloatArray? {
        try {
            val normalizedKeypoints = synchronized(poseModelLock) {
                val tensorImage = TensorImage.fromBitmap(bitmap)
                val processedImage = imageProcessor.process(tensorImage)
                val outputs = model.process(processedImage.tensorBuffer)
                outputs.outputFeature0AsTensorBuffer.floatArray
            }
            if (normalizedKeypoints.isEmpty()) return null
            val scaledKeypoints = FloatArray(normalizedKeypoints.size)
            for (i in normalizedKeypoints.indices step 3) {
                scaledKeypoints[i] = normalizedKeypoints[i + 1] * bitmap.width
                scaledKeypoints[i + 1] = normalizedKeypoints[i] * bitmap.height
                scaledKeypoints[i + 2] = normalizedKeypoints[i + 2]
            }
            return scaledKeypoints
        } catch (e: Exception) {
            android.util.Log.w("UrbanCamera", "detectPoseOnBitmap failed: ${e.message}")
            return null
        }
    }

    /**
     * Posa rilevata *dentro* [roi] (coordinate pixel di [source], `null` = intero
     * frame), poi rimappata in coordinate dell'intero frame prima di restituirla
     * (docs/03 Piano v7 K3, punto 3): la ROI restringe cosa il modello analizza, non
     * solo dove il filtro disegna — due istanze con zone LEFT/RIGHT trovano ciascuna
     * la propria persona, invece di ricevere sempre la stessa unica posa rilevata
     * sull'immagine intera. Il modello ridimensiona comunque il suo input a 192×192
     * (vedi `imageProcessor`), quindi ritagliare non cambia il costo del modello —
     * solo il costo di `Bitmap.createBitmap`/copia, che [capResolutionForPreview]
     * limita ulteriormente per l'anteprima live (mai per l'export, sempre a piena
     * risoluzione).
     */
    private fun detectPoseInRoi(source: Bitmap, roi: android.graphics.RectF?, capResolutionForPreview: Boolean): FloatArray? {
        val crop = com.programminghut.pose_detection.effects.RoiPoseMapper.cropBoundsFor(roi, source.width, source.height)
        val croppedBitmap = if (roi == null) {
            source
        } else {
            Bitmap.createBitmap(source, crop.left, crop.top, crop.width, crop.height)
        }

        val longestSide = maxOf(croppedBitmap.width, croppedBitmap.height)
        val modelInput = if (capResolutionForPreview && longestSide > PREVIEW_POSE_MAX_DIMENSION) {
            val scale = PREVIEW_POSE_MAX_DIMENSION.toFloat() / longestSide
            val scaledWidth = (croppedBitmap.width * scale).toInt().coerceAtLeast(1)
            val scaledHeight = (croppedBitmap.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(croppedBitmap, scaledWidth, scaledHeight, true)
        } else {
            croppedBitmap
        }

        val keypoints = detectPoseOnBitmap(modelInput) ?: return null
        return com.programminghut.pose_detection.effects.RoiPoseMapper.remapToFullFrame(
            keypoints, crop, modelInput.width, modelInput.height
        )
    }

    // Build clones of active filters and apply a param snapshot (map of "instanceId:paramKey" -> serializedValue)
    private fun buildFilterClonesFromParamState(paramState: Map<String, String>?): List<com.programminghut.pose_detection.effects.AdaptiveFilter> {
        val clones = mutableListOf<com.programminghut.pose_detection.effects.AdaptiveFilter>()
        try {
            val active = com.programminghut.pose_detection.effects.FilterManager.getActiveFilters()
            active.forEach { f ->
                // docs/03 Piano v7 K3: un filtro spento in anteprima resta fuori
                // dall'export di default — l'alert pre-export lo forza dentro solo se
                // l'utente ha scelto esplicitamente "Sì, includi".
                if (!f.isPreviewVisible && !exportIncludeHiddenFilters) return@forEach
                val c = f.clone()
                // clone() intentionally never copies instanceId (a fresh activation gets
                // its own) or recordedMotion (a fresh activation shouldn't inherit a
                // prototype's recording) — but an export clone of an already-recorded live
                // instance should keep both, so it stays identifiable and replays motion
                // (docs/03 Piano v5 J8).
                c.instanceId = f.instanceId
                c.recordedMotion = f.recordedMotion
                // Apply paramState entries for this filter, keyed by instanceId (not the
                // shared type id — see captureFilterState()) so repeated instances of the
                // same filter type each get their own values back during export.
                paramState?.forEach { (k, v) ->
                    if (k.startsWith(f.instanceId + ":")) {
                        val paramKey = k.substringAfter(":")
                        try {
                            c.parameters[paramKey]?.deserialize(v)
                        } catch (_: Exception) {}
                    }
                }
                clones.add(c)
            }
        } catch (e: Exception) {
            android.util.Log.w("UrbanCamera", "buildFilterClonesFromParamState failed: ${e.message}")
        }
        return clones
    }

    // Render a bitmap with the cloned filters and a seed. Returns a processed Bitmap or null on failure.
    private fun renderBitmapWithFilters(src: Bitmap, paramState: Map<String, String>?, seed: Long): Bitmap? {
        try {
            // Seed RNG
            com.programminghut.pose_detection.effects.RandomProvider.setSeed(seed)

            // The OFF band bypasses rendering without mutating the user's stack.
            if (!FrameClock.filtersEnabled) {
                return src.copy(Bitmap.Config.ARGB_8888, true)
            }

            // Clone filters and apply param snapshot
            val clones = buildFilterClonesFromParamState(paramState)

            // Create output bitmap and canvas
            val out = src.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(out)

            // Apply each cloned filter onto `out`, reading from `out` too (not the
            // pristine `src`): Canvas(out) already mutates `out`'s pixels as each filter
            // draws, so passing `out` as the read source is what makes a second full-frame
            // filter compose on top of the first instead of overwriting it back to the
            // original (docs/03 Piano v5 J8 — same fix as FilterManager.applyFilters).
            val masterEnergy = FrameClock.energy
            val normalizedTime = FrameClock.normalizedTime
            clones.forEach { cf ->
                try {
                    val filterEnergy = masterEnergy * cf.curve.energyAt(normalizedTime)
                    if (filterEnergy <= com.programminghut.pose_detection.timeline.DropCurve.FILTERS_OFF_THRESHOLD) return@forEach
                    FrameClock.withEnergyOverride(filterEnergy) {
                        val motion = cf.recordedMotion
                        if (motion != null && cf is com.programminghut.pose_detection.effects.PositionableFilter) {
                            motion.positionAt(FrameClock.projectTimeMs)?.let { (x, y) ->
                                cf.setNormalizedPosition(x, y)
                            }
                        }
                        // Posa per-istanza, dentro la ROI di *questo* clone (docs/03 Piano
                        // v7 K3) — mai un'unica posa condivisa da tutti come prima.
                        // capResolutionForPreview = false: l'export resta a piena precisione.
                        val keypoints = if (cf.requiresPose) {
                            detectPoseInRoi(src, cf.roiClipRect(src.width, src.height), capResolutionForPreview = false)
                        } else null
                        cf.apply(canvas, out, keypoints)
                    }
                } catch (e: Exception) {
                    android.util.Log.w("UrbanCamera", "Filter apply failed in renderBitmapWithFilters: ${e.message}")
                }
            }

            return out
        } catch (e: Exception) {
            android.util.Log.w("UrbanCamera", "renderBitmapWithFilters failed: ${e.message}")
            return null
        }
    }

    private fun prepareMediaPreview() {
        if (!isMediaPlayback) return
        pauseMediaPlayback()
        val uri = mediaPlaybackUri?.let(android.net.Uri::parse) ?: return
        val generation = ++previewGeneration
        Thread {
            var bitmap: Bitmap? = null
            val retriever = if (playbackFromImage) null else android.media.MediaMetadataRetriever()
            try {
                if (playbackFromImage) {
                    bitmap = android.provider.MediaStore.Images.Media.getBitmap(contentResolver, uri)
                } else {
                    retriever?.setDataSource(this, uri)
                    val sourceDuration = retriever
                        ?.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                    if (sourceDuration != null && sourceDuration > 0L) {
                        playbackDurationMs = minOf(sourceDuration, playbackDurationMs)
                        playbackDurationSeconds = kotlin.math.ceil(playbackDurationMs / 1_000.0).toInt().coerceAtLeast(1)
                    }
                    bitmap = retriever?.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST)
                }
                if (generation != previewGeneration || bitmap == null) return@Thread

                val previewBitmap = scaleForPreview(bitmap!!)
                FrameClock.setProjectTimeMs(0L, playbackDurationMs, currentDropCurve)
                com.programminghut.pose_detection.effects.RandomProvider.setSeed(projectSeedFor(0L))
                processBitmapForMedia(previewBitmap)
                runOnUiThread { updateTimelineUi(0L) }
                if (previewBitmap !== bitmap) previewBitmap.recycle()
            } catch (e: Exception) {
                android.util.Log.e("UrbanCamera", "Could not prepare imported media: ${e.message}", e)
                runOnUiThread {
                    Toast.makeText(this, "Impossibile leggere il media selezionato", Toast.LENGTH_LONG).show()
                }
            } finally {
                try { bitmap?.recycle() } catch (_: Exception) {}
                try { retriever?.release() } catch (_: Exception) {}
            }
        }.start()
    }

    private fun startMediaPlayback() {
        if (!isMediaPlayback || isPreviewPlaying) return
        val uri = mediaPlaybackUri?.let(android.net.Uri::parse) ?: return
        if (currentPreviewPositionMs >= playbackDurationMs) currentPreviewPositionMs = 0L
        isPreviewPlaying = true
        val generation = ++previewGeneration
        transportButton.text = "PAUSE"

        Thread {
            val frameIntervalMs = 1_000L / PREVIEW_FPS
            var imageBitmap: Bitmap? = null
            val retriever = if (playbackFromImage) null else android.media.MediaMetadataRetriever()
            try {
                if (playbackFromImage) {
                    val loaded = android.provider.MediaStore.Images.Media.getBitmap(contentResolver, uri)
                    imageBitmap = scaleForPreview(loaded)
                    if (imageBitmap !== loaded) loaded.recycle()
                } else {
                    retriever?.setDataSource(this, uri)
                }

                var positionMs = currentPreviewPositionMs
                // Play always loops: reaching the end wraps back to zero instead of
                // stopping. Only an explicit Pause (which bumps previewGeneration) or
                // teardown breaks this loop.
                while (generation == previewGeneration && shouldContinueProcessing) {
                    val wrapped = positionMs > playbackDurationMs
                    if (wrapped) {
                        positionMs = 0L
                        // A recording must never span more than one lap (docs/03 Piano v5
                        // J7, point 2): without this, samples from the next lap would be
                        // appended after the first lap's, breaking RecordedMotion's
                        // assumption that samples are sorted by position. Auto-stop and
                        // commit whatever was captured, on the main thread since
                        // isRecordingMotion/motionRecordingBuffer are touched from there.
                        runOnUiThread {
                            if (isRecordingMotion) {
                                stopRecordingMotion(commit = true)
                                updateTargetModeAvailability()
                            }
                        }
                    }
                    val startedAt = android.os.SystemClock.elapsedRealtime()
                    val rawFrame = if (playbackFromImage) {
                        imageBitmap
                    } else {
                        retriever?.getFrameAtTime(
                            positionMs * 1_000L,
                            android.media.MediaMetadataRetriever.OPTION_CLOSEST
                        )
                    }
                    if (rawFrame != null) {
                        val previewFrame = if (playbackFromImage) rawFrame else scaleForPreview(rawFrame)
                        FrameClock.setProjectTimeMs(positionMs, playbackDurationMs, currentDropCurve)
                        com.programminghut.pose_detection.effects.RandomProvider.setSeed(projectSeedFor(positionMs))
                        processBitmapForMedia(previewFrame)
                        if (!playbackFromImage) {
                            if (previewFrame !== rawFrame) previewFrame.recycle()
                            rawFrame.recycle()
                        }
                    }

                    currentPreviewPositionMs = positionMs
                    runOnUiThread { updateTimelineUi(positionMs) }
                    val processingMs = android.os.SystemClock.elapsedRealtime() - startedAt
                    val remainingMs = frameIntervalMs - processingMs
                    if (remainingMs > 0L) Thread.sleep(remainingMs)
                    positionMs += frameIntervalMs
                }
            } catch (e: Exception) {
                android.util.Log.e("UrbanCamera", "Preview playback failed: ${e.message}", e)
            } finally {
                try { imageBitmap?.recycle() } catch (_: Exception) {}
                try { retriever?.release() } catch (_: Exception) {}
                if (generation == previewGeneration) {
                    isPreviewPlaying = false
                    runOnUiThread {
                        transportButton.text = "PLAY"
                        if (currentPreviewPositionMs >= playbackDurationMs) {
                            currentPreviewPositionMs = 0L
                            updateTimelineUi(0L)
                        }
                    }
                }
            }
        }.start()
    }

    private fun pauseMediaPlayback() {
        previewGeneration++
        isPreviewPlaying = false
        if (::transportButton.isInitialized) transportButton.text = "PLAY"
    }

    private fun projectSeedFor(positionMs: Long): Long {
        val sourceSeed = mediaPlaybackUri?.hashCode()?.toLong() ?: 0L
        val creativeFrame = FrameClock.timeMs / (1_000L / TARGET_EXPORT_FPS)
        return 0x544844524F50L xor sourceSeed xor creativeFrame xor positionMs / 1_000L
    }

    private fun scaleForPreview(source: Bitmap, maxDimension: Int = 1280): Bitmap {
        val largest = maxOf(source.width, source.height)
        if (largest <= maxDimension) return source
        val scale = maxDimension.toFloat() / largest.toFloat()
        return Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(2),
            (source.height * scale).toInt().coerceAtLeast(2),
            true
        )
    }

    // docs/03 Piano v7 K4: taglia piccola apposta — a differenza dello scale-back di
    // scaleForExport() (pari, per l'encoder video), questa non ha bisogno di
    // dimensioni pari, solo di restare economica per un buffer che si ridisegna ogni
    // 120ms (FilterPreviewView.REFRESH_INTERVAL_MS).
    private fun scaleForFilterPreviewDialog(source: Bitmap): Bitmap {
        val largest = maxOf(source.width, source.height)
        if (largest <= FILTER_PREVIEW_DIALOG_MAX_DIMENSION) return source
        val scale = FILTER_PREVIEW_DIALOG_MAX_DIMENSION.toFloat() / largest.toFloat()
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }

    private fun scaleForExport(source: Bitmap): Bitmap {
        val largest = maxOf(source.width, source.height)
        val scale = if (largest > MAX_EXPORT_DIMENSION) {
            MAX_EXPORT_DIMENSION.toFloat() / largest.toFloat()
        } else {
            1f
        }
        val width = ((source.width * scale).toInt().coerceAtLeast(2) / 2) * 2
        val height = ((source.height * scale).toInt().coerceAtLeast(2) / 2) * 2
        if (width == source.width && height == source.height) return source
        return Bitmap.createScaledBitmap(source, width, height, true)
    }
    
    // ===== Photo Capture =====
    
    private fun capturePhoto() {
        val sourceBitmap = latestProcessedBitmap ?: textureView.bitmap
        if (sourceBitmap == null) {
            android.util.Log.e("UrbanCamera", "Bitmap nulla in capturePhoto, impossibile salvare")
            runOnUiThread {
                Toast.makeText(this, "Errore: nessuna immagine da salvare", Toast.LENGTH_SHORT).show()
            }
            return
        }
        // Applica i filtri attivi al bitmap per la preview e il salvataggio
        val processedBitmap = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(processedBitmap)
        // processedBitmap, not sourceBitmap (docs/03 Piano v5 J8) — see processFrame().
        // Posa fresca per-istanza/per-ROI (docs/03 Piano v7 K3), non più il vecchio
        // `latestPoseKeypoints` condiviso e potenzialmente stantio.
        FilterManager.applyFilters(canvas, processedBitmap) { roi ->
            detectPoseInRoi(sourceBitmap, roi, capResolutionForPreview = false)
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val filename = "URBAN_POSE_${timestamp}.jpg"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/UrbanPose")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                if (uri == null) {
                    android.util.Log.e("UrbanCamera", "URI nullo in capturePhoto")
                } else {
                    contentResolver.openOutputStream(uri)?.use { outputStream ->
                        processedBitmap.compress(Bitmap.CompressFormat.JPEG, 100, outputStream)
                    }
                    contentValues.clear()
                    contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(uri, contentValues, null, null)
                    runOnUiThread {
                        Toast.makeText(this, "Photo saved!", Toast.LENGTH_SHORT).show()
                        showPhotoPreviewDialog(processedBitmap)
                    }
                }
            } else {
                val file = File(
                    android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_PICTURES
                    ),
                    "UrbanPose/$filename"
                )
                file.parentFile?.mkdirs()
                file.outputStream().use { outputStream ->
                    processedBitmap.compress(Bitmap.CompressFormat.JPEG, 100, outputStream)
                }
                runOnUiThread {
                    Toast.makeText(this, "Photo saved: ${file.absolutePath}", Toast.LENGTH_SHORT).show()
                    showPhotoPreviewDialog(processedBitmap)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "Errore salvataggio foto: ${e.message}", e)
            runOnUiThread {
                Toast.makeText(this, "Error saving photo: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Save a bitmap into public Pictures/UrbanCamera and return the File or null
    private fun saveBitmapToPublicPictures(bitmap: Bitmap, filename: String): File? {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/UrbanCamera")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                uri?.let {
                    contentResolver.openOutputStream(it)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    }
                    contentValues.clear()
                    contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(uri, contentValues, null, null)
                    return File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "UrbanCamera/$filename")
                }
                return null
            } else {
                val publicFolderFile = File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), "UrbanCamera")
                if (!publicFolderFile.exists()) publicFolderFile.mkdirs()
                val file = File(publicFolderFile, filename)
                file.outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }
                return file
            }
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "Error saving bitmap to public pictures: ${e.message}", e)
            return null
        }
    }

    // Write a small diagnostic dump: frame count, sizes, and save first frame into app external files to inspect
    // Capture current active filters' parameter values as a flat map (instanceId:paramKey -> serializedValue).
    // Keyed by instanceId, not the shared type id (docs/03 Piano v5 J8/I4): two active
    // instances of the same filter type must not collide on the same snapshot keys.
    private fun captureFilterState(): Map<String, String> {
        val snapshot = mutableMapOf<String, String>()
        try {
            val active = FilterManager.getActiveFilters()
            active.forEach { filter ->
                try {
                    filter.getParameters().forEach { p ->
                        try {
                            snapshot["${filter.instanceId}:${p.key}"] = p.serialize()
                        } catch (_: Exception) {}
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        return snapshot
    }

    private fun debugDumpFrames(frames: List<Bitmap>, paramStates: List<Map<String,String>>? = null, seeds: List<Long>? = null, sources: List<Bitmap>? = null): File? {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val debugDir = File(getExternalFilesDir(null), "debug_frames_$timestamp")
            if (!debugDir.exists()) debugDir.mkdirs()
            val infoFile = File(debugDir, "info.txt")
            infoFile.printWriter().use { pw ->
                pw.println("frames_count=${frames.size}")
                frames.forEachIndexed { idx, bmp ->
                    pw.println("frame_$idx: ${bmp.width}x${bmp.height}")
                }
            }
            // Save all processed frames (beware of disk usage)
            frames.forEachIndexed { idx, bmp ->
                try {
                    val f = File(debugDir, "frame_${idx}.jpg")
                    f.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 90, out) }
                } catch (e: Exception) {
                    android.util.Log.w("UrbanCamera", "Could not write frame_${idx}.jpg: ${e.message}")
                }
            }

            // If raw source frames are provided (video extraction), save them too
            sources?.let { srcs ->
                srcs.forEachIndexed { idx, sBmp ->
                    try {
                        val sf = File(debugDir, "source_${idx}.jpg")
                        sf.outputStream().use { out -> sBmp.compress(Bitmap.CompressFormat.JPEG, 90, out) }
                    } catch (e: Exception) {
                        android.util.Log.w("UrbanCamera", "Could not write source_${idx}.jpg: ${e.message}")
                    }
                }
            }
            // If parameter snapshots are available, write them alongside frames for diagnosis/replay
            paramStates?.let { states ->
                try {
                    states.forEachIndexed { idx, map ->
                        val f = File(debugDir, "frame_${idx}_params.txt")
                        f.printWriter().use { pw ->
                            map.forEach { (k, v) -> pw.println("${k}=${v}") }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.w("UrbanCamera", "Could not write frame param snapshots: ${e.message}")
                }
            }
            // If seeds are available, write them too for reproducible replay
            seeds?.let { sList ->
                try {
                    sList.forEachIndexed { idx, seed ->
                        val f = File(debugDir, "frame_${idx}_seed.txt")
                        f.printWriter().use { pw -> pw.println(seed.toString()) }
                    }
                } catch (e: Exception) {
                    android.util.Log.w("UrbanCamera", "Could not write frame seed snapshots: ${e.message}")
                }
            }
            // Also write a combined JSON summary for convenience (use helper)
            try {
                writeSummaryJson(debugDir, frames, paramStates, seeds)
            } catch (e: Exception) {
                android.util.Log.w("UrbanCamera", "Could not write summary.json: ${e.message}")
            }
            // remember last debug dir so export can update summary.json if it generates seeds later
            lastDebugDumpDir = debugDir
            return debugDir
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "Error writing debug dump: ${e.message}", e)
            return null
        }
    }

    // Helper to write a structured summary.json into a debug directory
    private fun writeSummaryJson(debugDir: File, frames: List<Bitmap>, paramStates: List<Map<String,String>>?, seeds: List<Long>?) {
        try {
            val sb = StringBuilder()
            sb.append("{")
            sb.append("\"frames\": ${frames.size}")
            seeds?.let { sList ->
                sb.append(", \"seeds\": [")
                sList.forEachIndexed { idx, seed ->
                    sb.append(seed)
                    if (idx < sList.size - 1) sb.append(",")
                }
                sb.append("]")
            }
            paramStates?.let { pStates ->
                sb.append(", \"params\": [")
                pStates.forEachIndexed { idx, map ->
                    sb.append("{")
                    val entries = map.entries.toList()
                    entries.forEachIndexed { j, e ->
                        val k = e.key.replace("\"", "\\\"")
                        val v = e.value.replace("\"", "\\\"")
                        sb.append("\"").append(k).append("\": \"").append(v).append("\"")
                        if (j < entries.size - 1) sb.append(",")
                    }
                    sb.append("}")
                    if (idx < pStates.size - 1) sb.append(",")
                }
                sb.append("]")
            }
            sb.append("}")
            val summaryFile = File(debugDir, "summary.json")
            summaryFile.writeText(sb.toString())
        } catch (e: Exception) {
            android.util.Log.w("UrbanCamera", "writeSummaryJson failed: ${e.message}")
        }
    }

    // Copy the contents of a Uri into a temporary file and return it (or null on failure).
    private fun copyUriToTempFile(context: Context, uri: android.net.Uri): File? {
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val outDir = File(context.cacheDir, "uri_copy")
            if (!outDir.exists()) outDir.mkdirs()
            val outFile = File(outDir, "copied_$ts")
            input.use { ins ->
                outFile.outputStream().use { outs ->
                    ins.copyTo(outs)
                }
            }
            outFile
        } catch (e: Exception) {
            android.util.Log.w("UrbanCamera", "copyUriToTempFile failed: ${e.message}")
            null
        }
    }

    private fun showPhotoPreviewDialog(bitmap: Bitmap) {
        val dialog = android.app.Dialog(this)
        dialog.setContentView(R.layout.dialog_photo_preview)
        val imageView = dialog.findViewById<ImageView>(R.id.photoPreviewImageView)
        val closeButton = dialog.findViewById<Button>(R.id.closePreviewButton)
        imageView?.setImageBitmap(bitmap)
        closeButton?.setOnClickListener { dialog.dismiss() }
        dialog.setTitle("Foto scattata")
        dialog.setCancelable(true)
        dialog.show()
    }
    
    // ===== Video Recording =====
    
    private fun toggleVideoRecording() {
        if (isRecording) {
            stopVideoRecording()
        } else {
            startVideoRecording()
        }
    }
    
    private fun startVideoRecording() {
        // TODO: Implement video recording with MediaRecorder
        Toast.makeText(this, "Video recording will be implemented", Toast.LENGTH_SHORT).show()
    }
    
    private fun stopVideoRecording() {
        // TODO: Stop video recording
        Toast.makeText(this, "Stop recording", Toast.LENGTH_SHORT).show()
    }
    
    // ===== Permissions =====
    
    private fun getPermissions() {
        val permissionsNeeded = mutableListOf<String>()
        
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) 
            != PackageManager.PERMISSION_GRANTED) {
            permissionsNeeded.add(Manifest.permission.CAMERA)
        }
        
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED) {
            permissionsNeeded.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        
        if (permissionsNeeded.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                this,
                permissionsNeeded.toTypedArray(),
                CAMERA_PERMISSION_CODE
            )
        }
    }
    
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        
        if (requestCode == CAMERA_PERMISSION_CODE) {
            if (grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                if (textureView.isAvailable) {
                    openCamera()
                }
            } else {
                Toast.makeText(this, "Camera permission required", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
    
    // ===== Lifecycle =====
    
    override fun onDestroy() {
        super.onDestroy()
        shouldContinueProcessing = false
        model.close()
        cameraDevice?.close()
        imageReader?.close()
        handlerThread.quitSafely()
        FilterManager.removeListener(this)
        saveFilterSettings()
    }



    
    override fun onPause() {
        super.onPause()
        saveFilterSettings()
    }
    
    private fun projectKey(suffix: String) = KEY_PROJECT_PREFIX + suffix

    /**
     * `EditProject` è la fonte di verità per il salvataggio (docs/03 Piano v5 I4):
     * le `SharedPreferences` restano il meccanismo di storage, ma la struttura
     * scritta è quella di `EditProject.captureLayers()` — layer, istanze (non più
     * id di tipo soli, un id di tipo non basta più con istanze multiple), curva e
     * parametri per istanza — non più una lista piatta di id attivi.
     */
    private fun saveFilterSettings() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()

        // Per-tipo: ultimi parametri usati, indipendentemente dall'attivazione —
        // è ciò che una nuova istanza clonata eredita di default (invariato da I4).
        FilterManager.getAvailableFilters().forEach { filter ->
            val params = filter.parameters.map { (k, v) ->
                "${k}:${v.serialize()}"
            }.joinToString("|")
            editor.putString(KEY_FILTER_PARAMS_PREFIX + filter.id, params)
        }

        // Stack live come EditProject.
        val layerInstances = com.programminghut.pose_detection.project.EditProject.captureLayers(FilterManager.getLayers())
        editor.putInt(KEY_PROJECT_LAYER_COUNT, layerInstances.size)
        layerInstances.forEachIndexed { i, layer ->
            editor.putString(projectKey("layer_${i}_id"), layer.layerId)
            editor.putString(projectKey("layer_${i}_name"), layer.name)
            editor.putInt(projectKey("layer_${i}_filter_count"), layer.filters.size)
            layer.filters.forEachIndexed { j, instance ->
                val prefix = "layer_${i}_filter_${j}_"
                editor.putString(projectKey(prefix + "instanceId"), instance.instanceId)
                editor.putString(projectKey(prefix + "type"), instance.filterType)
                editor.putBoolean(projectKey(prefix + "enabled"), instance.enabled)
                editor.putBoolean(projectKey(prefix + "previewVisible"), instance.previewVisible)
                editor.putString(projectKey(prefix + "curve"), instance.curve.serialize())
                val paramsString = instance.parameters.map { (k, v) -> "$k:$v" }.joinToString("|")
                editor.putString(projectKey(prefix + "params"), paramsString)
                instance.recordedMotion?.let { editor.putString(projectKey(prefix + "motion"), it.serialize()) }
            }
        }
        editor.apply()
    }

    private fun loadFilterSettings() {
        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        // Ripristina i parametri "ricordati" per ogni tipo di catalogo.
        FilterManager.getAvailableFilters().forEach { filter ->
            val paramsString = prefs.getString(KEY_FILTER_PARAMS_PREFIX + filter.id, null)
            if (!paramsString.isNullOrEmpty()) {
                paramsString.split("|").forEach { entry ->
                    val parts = entry.split(":", limit = 2)
                    if (parts.size == 2 && filter.parameters.containsKey(parts[0])) {
                        filter.parameters[parts[0]]?.deserialize(parts[1])
                    }
                }
            }
        }

        // Ripristina lo stack live da EditProject.
        val layerCount = prefs.getInt(KEY_PROJECT_LAYER_COUNT, 0)
        val layerInstances = (0 until layerCount).map { i ->
            val filterCount = prefs.getInt(projectKey("layer_${i}_filter_count"), 0)
            val filters = (0 until filterCount).map { j ->
                val prefix = "layer_${i}_filter_${j}_"
                val paramsString = prefs.getString(projectKey(prefix + "params"), "") ?: ""
                com.programminghut.pose_detection.project.FilterInstance(
                    instanceId = prefs.getString(projectKey(prefix + "instanceId"), "") ?: "",
                    filterType = prefs.getString(projectKey(prefix + "type"), "") ?: "",
                    order = j,
                    parameters = paramsString.split("|").mapNotNull { entry ->
                        val parts = entry.split(":", limit = 2)
                        if (parts.size == 2) parts[0] to parts[1] else null
                    }.toMap(),
                    curve = DropCurve.deserialize(prefs.getString(projectKey(prefix + "curve"), "") ?: ""),
                    enabled = prefs.getBoolean(projectKey(prefix + "enabled"), true),
                    previewVisible = prefs.getBoolean(projectKey(prefix + "previewVisible"), true),
                    recordedMotion = prefs.getString(projectKey(prefix + "motion"), null)
                        ?.let { com.programminghut.pose_detection.effects.RecordedMotion.deserialize(it) }
                )
            }
            com.programminghut.pose_detection.project.LayerInstance(
                layerId = prefs.getString(projectKey("layer_${i}_id"), "layer_$i") ?: "layer_$i",
                name = prefs.getString(projectKey("layer_${i}_name"), "LAYER ${(i + 1).toString().padStart(2, '0')}")
                    ?: "LAYER ${(i + 1).toString().padStart(2, '0')}",
                order = i,
                filters = filters
            )
        }

        val restoredLayers = com.programminghut.pose_detection.project.EditProject.restoreLayers(
            layerInstances, FilterManager.getAvailableFilters()
        )
        FilterManager.restoreLayers(restoredLayers)

        refreshLayers()
        availableFiltersAdapter?.notifyDataSetChanged()
    }

    // The CPU YUV encoder path, EGL input-surface encoder, and sequence-stitcher
    // implementations were intentionally removed to simplify the codebase and
    // keep only the working MediaRecorder-based exporter. If you need to
    // reintroduce these paths later, they can be restored from version control.

    // Compute presentation time in nanoseconds for frame index (monotonic helper)
    private fun computePtsNsForFrame(index: Int, fps: Int, startNs: Long = 0L): Long {
        val frameNs = 1_000_000_000L / fps
        return startNs + index * frameNs
    }

    // Validate a produced video file and return duration in ms (or null on error)
    private fun validateVideoFile(file: File?): Long? {
        if (file == null || !file.exists()) return null
        return try {
            val mmr = android.media.MediaMetadataRetriever()
            mmr.setDataSource(file.absolutePath)
            val dur = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            mmr.release()
            dur?.toLongOrNull()
        } catch (e: Exception) {
            android.util.Log.w("UrbanCamera", "validateVideoFile failed: ${e.message}")
            null
        }
    }

    // The EGL/MediaCodec input-surface encoder implementation was removed to
    // keep only the MediaRecorder-based exporter. Restore from version control
    // if needed in the future.

    private fun createSimpleTextureProgram(): Int {
        val vertexShader = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = aTexCoord;
            }
        """.trimIndent()

        val fragmentShader = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D uTexture;
            void main() {
                gl_FragColor = texture2D(uTexture, vTexCoord);
            }
        """.trimIndent()

        val vs = loadShader(GLES20.GL_VERTEX_SHADER, vertexShader)
        val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentShader)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val msg = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            throw RuntimeException("Could not link program: $msg")
        }
        return program
    }

    /**
     * Export MP4 using MediaRecorder with an input Surface.
     * This is a robust fallback: configure MediaRecorder, get its input Surface, create an EGL context
     * and render Bitmaps into that Surface at the requested fps. Then stop MediaRecorder and copy file to MediaStore.
     */
    private fun exportFramesWithMediaRecorder(frames: List<Bitmap>, fps: Int): File? {
        if (frames.isEmpty()) return null

        val width = frames[0].width
        val height = frames[0].height
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val outDir = File(getExternalFilesDir(null), "UrbanCamera")
        if (!outDir.exists()) outDir.mkdirs()
        val tempFile = File(outDir, "export_rec_$timestamp.mp4")

        var mediaRecorder: MediaRecorder? = null
        var eglDisplay: EGLDisplay? = null
        var eglContext: EGLContext? = null
        var eglSurface: EGLSurface? = null

        try {
            mediaRecorder = MediaRecorder()
            mediaRecorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            val effectiveFps = fps.coerceIn(1, 60)
            mediaRecorder.setVideoEncodingBitRate((width * height * effectiveFps * 0.10).toInt().coerceAtLeast(1_000_000))
            mediaRecorder.setVideoFrameRate(effectiveFps)
            mediaRecorder.setVideoSize(width, height)
            mediaRecorder.setOutputFile(tempFile.absolutePath)
            mediaRecorder.prepare()
            val recorderSurface = mediaRecorder.surface
            mediaRecorder.start()

            // Setup EGL to render into recorderSurface
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) throw RuntimeException("Unable to get EGL14 display")
            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) throw RuntimeException("Unable to initialize EGL14")

            val attribList = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                0x3142, 1, // EGL_RECORDABLE_ANDROID
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            EGL14.eglChooseConfig(eglDisplay, attribList, 0, configs, 0, configs.size, numConfigs, 0)
            val eglConfig = configs[0] ?: throw RuntimeException("Unable to find EGL config")

            val attrib_list = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, attrib_list, 0)
            if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) throw RuntimeException("Failed to create EGL context")

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, recorderSurface, surfaceAttribs, 0)
            if (eglSurface == null || eglSurface == EGL14.EGL_NO_SURFACE) throw RuntimeException("Failed to create EGL surface for MediaRecorder")

            if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) throw RuntimeException("eglMakeCurrent failed")

            val program = createSimpleTextureProgram()
            GLES20.glUseProgram(program)
            val aPosition = GLES20.glGetAttribLocation(program, "aPosition")
            val aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
            val uTexture = GLES20.glGetUniformLocation(program, "uTexture")

            val vertexData = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
            val texData = floatArrayOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f)
            val vb: FloatBuffer = ByteBuffer.allocateDirect(vertexData.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(vertexData).apply { position(0) }
            val tb: FloatBuffer = ByteBuffer.allocateDirect(texData.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(texData).apply { position(0) }

            val texIds = IntArray(1)
            GLES20.glGenTextures(1, texIds, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

            val frameIntervalNs = 1_000_000_000L / effectiveFps
            // MediaRecorder implementations expect the surface timestamps in the
            // current monotonic clock domain. Creative evaluation remains project-
            // relative above; the MP4 muxer normalizes this origin in the output.
            val startTimeNs = System.nanoTime()
            // Pace frames to the selected fps to give the encoder time to process. This matches real-time
            // spacing and prevents too-fast feeding that some MediaRecorder implementations reject.
            val interFrameSleepMs = (1000L / effectiveFps).coerceAtLeast(5L)
            val desiredFrameCount = (effectiveFps * playbackDurationSeconds).coerceAtLeast(1)
            val totalFramesToRender = if (playbackFromImage) desiredFrameCount else frames.size
            // If we have per-frame seeds and params saved, and the source was an image, we'll
            // re-process the original source image per-seed to produce deterministic frames
            var originalSrcForReplay: Bitmap? = null
            if (playbackFromImage) {
                originalSrcForReplay = synchronized(framesForExportSources) {
                    framesForExportSources.firstOrNull()
                }
            }
            if (playbackFromImage && originalSrcForReplay == null && !mediaPlaybackUri.isNullOrEmpty()) {
                val uri = try { android.net.Uri.parse(mediaPlaybackUri) } catch (_: Exception) { null }
                if (uri != null) {
                    // Try multiple ways to load the original image: MediaStore.getBitmap (older),
                    // then contentResolver.openInputStream + BitmapFactory.decodeStream as a fallback
                    try {
                        originalSrcForReplay = try {
                            android.provider.MediaStore.Images.Media.getBitmap(contentResolver, uri)
                        } catch (_: Exception) {
                            null
                        }
                        if (originalSrcForReplay == null) {
                            try {
                                contentResolver.openInputStream(uri)?.use { ins ->
                                    originalSrcForReplay = android.graphics.BitmapFactory.decodeStream(ins)
                                }
                            } catch (e: Exception) {
                                android.util.Log.w("UrbanCamera", "decodeStream fallback failed: ${e.message}")
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("UrbanCamera", "Could not load original image for replay: ${e.message}")
                        originalSrcForReplay = null
                    }
                }
            }
            // Ensure every timestamp has a deterministic seed.
            synchronized(framesForExportSeeds) {
                if (framesForExportSeeds.size < totalFramesToRender) {
                    val missing = totalFramesToRender - framesForExportSeeds.size
                    for (j in 0 until missing) {
                        val index = framesForExportSeeds.size
                        val positionMs = index * 1_000L / effectiveFps
                        FrameClock.setProjectTimeMs(positionMs, playbackDurationMs, currentDropCurve)
                        framesForExportSeeds.add(projectSeedFor(positionMs))
                    }
                }
            }
            // If a debug dump was previously written, update its summary.json with the (possibly) newly generated seeds.
            if (ENABLE_EXPORT_DEBUG_DUMPS) try {
                val debugDir = synchronized(this) { lastDebugDumpDir }
                if (debugDir != null) {
                    val snapshotFrames = synchronized(framesForExport) { framesForExport.toList() }
                    val snapshotParams = synchronized(framesForExportParams) { if (framesForExportParams.size >= snapshotFrames.size) framesForExportParams.take(snapshotFrames.size).toList() else framesForExportParams.toList() }
                    val snapshotSeeds = synchronized(framesForExportSeeds) { if (framesForExportSeeds.size >= snapshotFrames.size) framesForExportSeeds.take(snapshotFrames.size).toList() else framesForExportSeeds.toList() }
                    writeSummaryJson(debugDir, snapshotFrames, snapshotParams, snapshotSeeds)
                    android.util.Log.i("UrbanCamera", "Updated debug summary.json with generated seeds at: ${debugDir.absolutePath}")
                }
            } catch (e: Exception) {
                android.util.Log.w("UrbanCamera", "Could not update debug summary with generated seeds: ${e.message}")
            }

            for (i in 0 until totalFramesToRender) {
                if (exportCancelled || !shouldContinueProcessing) break
                var bmp: Bitmap = frames[i % frames.size]
                var renderedForFrame: Bitmap? = null
                val positionMs = i * 1_000L / effectiveFps
                FrameClock.setProjectTimeMs(positionMs, playbackDurationMs, currentDropCurve)
                // If playback came from a single image, prefer to re-render each output frame
                // deterministically using the stored per-frame seed and parameter snapshot so
                // the exported video shows the same frame-by-frame randomness/time animation
                // that the preview displayed.
                if (playbackFromImage && (originalSrcForReplay != null || frames.isNotEmpty())) {
                    val seedForFrame = synchronized(framesForExportSeeds) { if (i < framesForExportSeeds.size) framesForExportSeeds[i] else Long.MIN_VALUE }
                    val paramsForFrame = synchronized(framesForExportParams) { if (i < framesForExportParams.size) framesForExportParams[i] else null }
                    // copy reference to local val to avoid smart-cast issues across threads
                    val origForThisLoop = originalSrcForReplay
                    try {
                        val seedToUse = if (seedForFrame != Long.MIN_VALUE) seedForFrame else projectSeedFor(positionMs)
                        // Choose a source for re-rendering: prefer original image copy; otherwise use the first collected source/frame
                        val srcForRender = origForThisLoop ?: synchronized(framesForExportSources) { if (framesForExportSources.isNotEmpty()) framesForExportSources[0] else frames[0] }
                        val rendered = try { renderBitmapWithFilters(srcForRender, paramsForFrame, seedToUse) } catch (e: Exception) { android.util.Log.w("UrbanCamera","renderBitmapWithFilters threw: ${e.message}"); null }
                        if (rendered != null) {
                            bmp = rendered
                            renderedForFrame = rendered
                        } else {
                            // fallback: if rendering failed, ensure we at least use the collected frame
                            bmp = frames[i % frames.size]
                        }
                        android.util.Log.d("UrbanCamera", "Export frame $i seed=$seedToUse positionMs=$positionMs rendered=${rendered != null}")
                    } catch (e: Exception) {
                        android.util.Log.w("UrbanCamera", "Re-render frame $i failed: ${e.message}")
                    }
                } else {
                    // Non-image playback (video source) or missing original: fall back to existing logic
                    val seedForFrame = synchronized(framesForExportSeeds) { if (i < framesForExportSeeds.size) framesForExportSeeds[i] else -1L }
                    val paramsForFrame = synchronized(framesForExportParams) { if (i < framesForExportParams.size) framesForExportParams[i] else null }
                    val sourceForFrame = frames[i % frames.size]
                    if (seedForFrame >= 0) {
                        try {
                            val rendered = renderBitmapWithFilters(sourceForFrame, paramsForFrame, seedForFrame)
                            if (rendered != null) {
                                bmp = rendered
                                renderedForFrame = rendered
                            }
                            android.util.Log.d("UrbanCamera", "Export frame $i seed=$seedForFrame positionMs=$positionMs rendered=${rendered != null}")
                        } catch (e: Exception) {
                            android.util.Log.w("UrbanCamera", "Re-render frame $i failed: ${e.message}")
                        }
                    }
                }
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texIds[0])
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)

                vb.position(0)
                tb.position(0)
                GLES20.glViewport(0, 0, width, height)
                GLES20.glEnableVertexAttribArray(aPosition)
                GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, vb)
                GLES20.glEnableVertexAttribArray(aTexCoord)
                GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, tb)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glUniform1i(uTexture, 0)
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GLES20.glFinish()

                // Compute presentation timestamp using the effective fps used to pace frames.
                val pts = startTimeNs + i * frameIntervalNs
                EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, pts)
                val swapOk = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                if (!swapOk) android.util.Log.w("UrbanCamera", "eglSwapBuffers returned false at frame $i")
                val glErr = GLES20.glGetError()
                if (glErr != GLES20.GL_NO_ERROR) android.util.Log.w("UrbanCamera", "GL error after draw: 0x${Integer.toHexString(glErr)} at frame $i")
                if (i == 0 || i == totalFramesToRender - 1) android.util.Log.i("UrbanCamera", "Rendered frame ${i+1}/${totalFramesToRender}, swapOk=${swapOk}")
                renderedForFrame?.let { if (!it.isRecycled) it.recycle() }
                updateExportProgress(48 + ((i + 1) * 43 / totalFramesToRender), "ENCODING ${i + 1}/$totalFramesToRender")
                try {
                    Thread.sleep(interFrameSleepMs)
                } catch (_: InterruptedException) {}
            }

            // Give the encoder a small moment to finish processing the last frame, then stop.
            try {
                // ensure GL commands are flushed
                try { GLES20.glFinish() } catch (_: Exception) {}
                try { Thread.sleep(200) } catch (_: Exception) {}
                mediaRecorder.stop()
            } catch (e: Exception) {
                android.util.Log.e("UrbanCamera", "MediaRecorder stop error: ${e.message}", e)
                tempFile.delete()
                throw e
            }
            try { mediaRecorder.release() } catch (_: Exception) {}

            // Log file size and try to read duration for diagnostics
            try {
                val fileLen = tempFile.length()
                var durationMs: Long? = null
                try {
                    val mmr = android.media.MediaMetadataRetriever()
                    mmr.setDataSource(tempFile.absolutePath)
                    val dur = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                    durationMs = dur?.toLongOrNull()
                    mmr.release()
                } catch (e: Exception) {
                    android.util.Log.w("UrbanCamera", "Could not read duration from temp file: ${e.message}")
                }
                android.util.Log.i("UrbanCamera", "MediaRecorder output temp file size=${fileLen} bytes durationMs=${durationMs}")
            } catch (e: Exception) {
                android.util.Log.w("UrbanCamera", "Error logging temp file info: ${e.message}")
            }

            return tempFile
        } catch (e: Exception) {
            android.util.Log.e("UrbanCamera", "MediaRecorder MP4 export failed: ${e.message}", e)
            try { mediaRecorder?.release() } catch (_: Exception) {}
            return null
        } finally {
            try { EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) } catch (_: Exception) {}
            try { if (eglSurface != null && eglDisplay != null) EGL14.eglDestroySurface(eglDisplay, eglSurface) } catch (_: Exception) {}
            try { if (eglContext != null && eglDisplay != null) EGL14.eglDestroyContext(eglDisplay, eglContext) } catch (_: Exception) {}
            try { if (eglDisplay != null) EGL14.eglTerminate(eglDisplay) } catch (_: Exception) {}
        }
    }

    // Sequence + stitch helper removed. Use the MediaRecorder exporter directly.

    private fun loadShader(type: Int, shaderCode: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, shaderCode)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val msg = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            throw RuntimeException("Could not compile shader $type: $msg")
        }
        return shader
    }
}
