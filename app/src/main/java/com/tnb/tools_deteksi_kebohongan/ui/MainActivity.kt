package com.tnb.tools_deteksi_kebohongan.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatImageButton
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textview.MaterialTextView
import com.tnb.tools_deteksi_kebohongan.logic.capture.CameraState
import com.tnb.tools_deteksi_kebohongan.logic.capture.CaptureController
import com.tnb.tools_deteksi_kebohongan.logic.model.GazeDirection
import com.tnb.tools_deteksi_kebohongan.logic.model.SignalSnapshot
import com.tnb.tools_deteksi_kebohongan.logic.analysis.DeceptionThresholdAnalyzer
import com.tnb.tools_deteksi_kebohongan.logic.analysis.PersonalBaseline
import com.tnb.tools_deteksi_kebohongan.logic.analysis.PersonalBaselineCollector
import com.tnb.tools_deteksi_kebohongan.logic.analysis.PersonalBaselineStore
import com.tnb.tools_deteksi_kebohongan.logic.analysis.SignalRiskLevel
import com.tnb.tools_deteksi_kebohongan.logic.audio.MicrophoneSource
import com.tnb.tools_deteksi_kebohongan.logic.audio.MicrophoneSourceManager
import com.tnb.tools_deteksi_kebohongan.logic.storage.SignalExport
import java.io.IOException
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var labels: LanguageAssets
    private lateinit var previewView: PreviewView
    private lateinit var recBadge: TextView
    private lateinit var cameraLabel: TextView
    private lateinit var statusLabel: TextView
    private lateinit var audioLevelBar: ProgressBar
    private lateinit var blinkValue: TextView
    private lateinit var gazeValue: TextView
    private lateinit var blendshapeValue: TextView
    private lateinit var audioValue: TextView
    private lateinit var responseLatencyValue: TextView
    private lateinit var recordDurationValue: TextView
    private lateinit var transcriptView: TextView
    private lateinit var thresholdBadge: TextView
    private lateinit var thresholdScoreView: TextView
    private lateinit var thresholdBreakdownView: TextView
    private lateinit var baselineHintView: TextView
    private lateinit var baselineStatusView: TextView
    private lateinit var baselineButton: MaterialButton
    private lateinit var modeHintView: TextView
    private lateinit var segmentLabel: TextView
    private lateinit var saveButton: MaterialButton
    private lateinit var recordButton: TextView
    private lateinit var clearButton: TextView
    private lateinit var cameraSwitchButton: AppCompatImageButton
    private lateinit var microphoneButton: AppCompatImageButton
    private lateinit var recordDescription: String
    private lateinit var stopDescription: String
    private lateinit var modeAutomatic: MaterialButton
    private lateinit var modeManual: MaterialButton
    private var captureController: CaptureController? = null
    private var currentSnapshot = SignalSnapshot()
    private var manualMode = false
    private var recording = false
    private var automaticListening = false
    private var pendingAutomaticStart = false
    private var pendingManualStart = false
    private var resumeAutomaticListening = false
    private var cameraBound = false
    private var cameraFront = false
    private var microphoneFallbackActive = false
    private var pendingBluetoothSource: MicrophoneSource? = null
    private var recordingSeconds = 0
    private var compactLayout = false
    private var tinyLayout = false
    private var wideLayout = false
    private var calibrating = false
    private var calibrationReturnToAuto = false
    private var personalBaseline: PersonalBaseline? = null
    private lateinit var baselineStore: PersonalBaselineStore
    private lateinit var microphoneSourceManager: MicrophoneSourceManager
    private val baselineCollector = PersonalBaselineCollector()

    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerTick = object : Runnable {
        override fun run() {
            if (!recording) return
            recordingSeconds += 1
            updateRecordBadge()
            if (calibrating && recordingSeconds >= BASELINE_CALIBRATION_SECONDS) {
                finishBaselineCalibration()
            } else {
                if (calibrating) {
                    val remaining = BASELINE_CALIBRATION_SECONDS - recordingSeconds
                    baselineButton.text = labels.formatted("baseline_countdown", remaining)
                }
                timerHandler.postDelayed(this, 1_000L)
            }
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val cameraAllowed = results[Manifest.permission.CAMERA] == true ||
                hasPermission(Manifest.permission.CAMERA)
            val audioAllowed = results[Manifest.permission.RECORD_AUDIO] == true ||
                hasPermission(Manifest.permission.RECORD_AUDIO)
            if (cameraAllowed) bindCamera()
            if (pendingAutomaticStart) {
                pendingAutomaticStart = false
                when {
                    !cameraAllowed -> setStatus(labels.text("status_camera_denied"))
                    !audioAllowed -> setStatus(labels.text("status_audio_denied"))
                    else -> beginAutomaticListening()
                }
            } else if (pendingManualStart) {
                pendingManualStart = false
                if (calibrating) {
                    if (cameraAllowed && audioAllowed) {
                        bindCamera()
                        beginManualRecording(audioAllowed = true)
                    } else {
                        cancelBaselineCalibration()
                        setStatus(labels.text(if (!cameraAllowed) "status_camera_denied" else "status_audio_denied"))
                    }
                } else if (cameraAllowed) {
                    beginManualRecording(audioAllowed)
                } else {
                    setStatus(labels.text("status_camera_denied"))
                }
            }
        }

    private val bluetoothPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val source = pendingBluetoothSource
            pendingBluetoothSource = null
            if (source != null && granted) {
                applyMicrophoneSource(source)
            } else if (source != null) {
                setStatus(labels.text("microphone_bluetooth_permission_denied"))
            }
        }

    private val saveDocument =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) saveSnapshot(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        labels = LanguageAssets.load(this)
        baselineStore = PersonalBaselineStore(this)
        microphoneSourceManager = MicrophoneSourceManager(this)
        personalBaseline = baselineStore.load()
        title = labels.text("app_title")
        compactLayout = resources.configuration.screenHeightDp < 900
        tinyLayout = resources.configuration.screenHeightDp < 650
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(buildScreen())
        if (hasPermission(Manifest.permission.CAMERA)) bindCamera()
        if (hasPermission(Manifest.permission.CAMERA) &&
            hasPermission(Manifest.permission.RECORD_AUDIO)
        ) {
            ensureAutomaticListening()
        } else {
            setStatus(labels.text("status_ready"))
        }
    }

    override fun onStart() {
        super.onStart()
        if (resumeAutomaticListening && !manualMode) {
            resumeAutomaticListening = false
            ensureAutomaticListening()
        }
    }

    override fun onStop() {
        if (calibrating) {
            calibrating = false
            timerHandler.removeCallbacks(timerTick)
            baselineCollector.reset()
            resumeAutomaticListening = calibrationReturnToAuto
            calibrationReturnToAuto = false
            if (recording) captureController?.stopManualRecording()
            manualMode = false
            baselineStatusView.text = labels.text(
                if (personalBaseline == null) "baseline_missing" else "baseline_ready"
            )
            baselineHintView.text = labels.text("baseline_hint")
            baselineButton.text = labels.text(
                if (personalBaseline == null) "baseline_calibrate" else "baseline_recalibrate"
            )
        } else if (automaticListening) {
            automaticListening = false
            resumeAutomaticListening = true
            captureController?.stopAutomaticListening()
        } else if (manualMode && recording) {
            captureController?.stopManualRecording()
        }
        super.onStop()
    }

    override fun onDestroy() {
        timerHandler.removeCallbacks(timerTick)
        captureController?.close()
        captureController = null
        super.onDestroy()
    }

    private fun buildScreen(): View {
        wideLayout = resources.configuration.screenWidthDp > resources.configuration.screenHeightDp
        val root = LinearLayout(this).apply {
            orientation = if (wideLayout) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(23, 24, 23))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safeInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                dp(8) + safeInsets.left,
                dp(6) + safeInsets.top,
                dp(8) + safeInsets.right,
                dp(6) + safeInsets.bottom
            )
            insets
        }
        if (wideLayout) {
            val leftColumn = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }
            addHeader(leftColumn)
            addModePicker(leftColumn)
            addCameraCard(leftColumn, 1f)
            addStatus(leftColumn)
            root.addView(leftColumn, LinearLayout.LayoutParams(0, -1, 1f).apply {
                marginEnd = dp(6)
            })
            addResultsCard(root, LinearLayout.LayoutParams(0, -1, 1f).apply {
                marginStart = dp(6)
            })
        } else {
            addHeader(root)
            addModePicker(root)
            addCameraCard(root, if (tinyLayout) 0.72f else if (compactLayout) 0.82f else 0.95f)
            addStatus(root)
            addResultsCard(
                root,
                LinearLayout.LayoutParams(
                    -1,
                    0,
                    when {
                        tinyLayout -> 1.65f
                        compactLayout -> 1.25f
                        else -> 1.4f
                    }
                )
            )
        }
        return root
    }

    private fun addHeader(parent: LinearLayout) {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(5))
        }
        header.addView(textView(if (tinyLayout) 16f else 18f, Color.WHITE).apply {
            text = labels.text("app_title")
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        header.addView(textView(10f, Color.rgb(174, 177, 170)).apply {
            text = labels.text("app_subtitle")
            maxLines = 1
        })
        parent.addView(header, LinearLayout.LayoutParams(-1, dp(if (tinyLayout) 38 else 46)))
    }

    private fun addCameraCard(parent: LinearLayout, weight: Float) {
        val card = MaterialCardView(this).apply {
            radius = dp(14).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            strokeColor = Color.rgb(73, 74, 71)
            setCardBackgroundColor(Color.rgb(35, 36, 34))
        }
        val frame = FrameLayout(this)
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            setBackgroundColor(Color.rgb(35, 36, 34))
        }
        frame.addView(previewView, FrameLayout.LayoutParams(-1, -1))
        frame.addView(FaceGuideView(this), FrameLayout.LayoutParams(-1, -1))
        recBadge = textView(10f, Color.rgb(24, 24, 24)).apply {
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = roundedBackground(Color.rgb(255, 223, 225), dp(6))
            text = labels.formatted("record_timer", formatDuration(0))
            visibility = View.GONE
        }
        frame.addView(recBadge, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            setMargins(dp(10), dp(10), 0, 0)
        })
        microphoneButton = AppCompatImageButton(this).apply {
            contentDescription = labels.text("microphone_picker_title")
            setImageResource(com.tnb.tools_deteksi_kebohongan.R.drawable.ic_microphone)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(9), dp(9), dp(9), dp(9))
            background = roundedBackground(Color.rgb(40, 41, 39), dp(22), Color.rgb(83, 84, 81))
            setOnClickListener { showMicrophonePicker() }
        }
        frame.addView(microphoneButton, FrameLayout.LayoutParams(dp(42), dp(42), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(8), dp(8), 0)
        })
        updateMicrophoneButton(microphoneSourceManager.selectedSource())
        val guideLabel = textView(11f, Color.rgb(229, 229, 224)).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(10), dp(4))
            text = labels.text("camera_back")
            background = roundedBackground(Color.argb(150, 25, 26, 25), dp(12))
        }
        cameraLabel = guideLabel
        frame.addView(guideLabel, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(10)
        })

        val controlSize = if (tinyLayout) 34 else 40
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        clearButton = circleControl("×", labels.text("clear"), controlSize, Color.rgb(29, 30, 29)).apply {
            setOnClickListener {
                captureController?.resetSignals()
                currentSnapshot = SignalSnapshot()
                segmentLabel.text = labels.text("no_segments")
                updateSnapshot(currentSnapshot)
            }
        }
        controls.addView(clearButton, LinearLayout.LayoutParams(dp(controlSize), dp(controlSize)).apply {
            marginEnd = dp(12)
        })

        recordDescription = labels.text("record_start")
        stopDescription = labels.text("record_stop")
        recordButton = TextView(this).apply {
            gravity = Gravity.CENTER
            text = "●"
            textSize = 24f
            setTextColor(Color.WHITE)
            contentDescription = labels.text("record_auto_hint")
            background = roundedBackground(Color.rgb(231, 70, 76), dp(40))
            isClickable = false
            isFocusable = true
            setOnClickListener { onRecordClick() }
        }
        val recordSize = if (tinyLayout) 48 else 58
        controls.addView(recordButton, LinearLayout.LayoutParams(dp(recordSize), dp(recordSize)).apply {
            marginEnd = dp(12)
        })

        cameraSwitchButton = AppCompatImageButton(this).apply {
            contentDescription = labels.text("camera_switch")
            setImageResource(com.tnb.tools_deteksi_kebohongan.R.drawable.ic_cameraswitch)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(9), dp(9), dp(9), dp(9))
            background = roundedBackground(Color.rgb(29, 30, 29), dp(controlSize / 2), Color.rgb(73, 74, 71))
            setOnClickListener { onSwitchCamera() }
        }
        controls.addView(cameraSwitchButton, LinearLayout.LayoutParams(dp(controlSize), dp(controlSize)))
        frame.addView(controls, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(if (tinyLayout) 8 else 12)
        })
        updateRecordControl()

        card.addView(frame)
        parent.addView(card, LinearLayout.LayoutParams(-1, 0, weight).apply {
            bottomMargin = dp(8)
        })
    }

    private fun addModePicker(parent: LinearLayout) {
        val group = com.google.android.material.button.MaterialButtonToggleGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            setBackgroundColor(Color.rgb(35, 36, 34))
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        modeAutomatic = modeButton(labels.text("mode_auto"))
        modeManual = modeButton(labels.text("mode_manual"))
        group.addView(modeAutomatic, LinearLayout.LayoutParams(0, -1, 1f))
        group.addView(modeManual, LinearLayout.LayoutParams(0, -1, 1f))
        group.check(modeAutomatic.id)
        updateModeTabs(false)
        modeAutomatic.setOnClickListener { selectMode(false) }
        modeManual.setOnClickListener { selectMode(true) }
        parent.addView(group, LinearLayout.LayoutParams(-1, dp(if (tinyLayout) 34 else if (compactLayout) 42 else 46)).apply {
            bottomMargin = dp(if (tinyLayout) 3 else 6)
        })
        modeHintView = textView(10f, Color.rgb(174, 177, 170)).apply {
            text = labels.text("mode_auto_hint")
            maxLines = 1
            setPadding(dp(4), 0, dp(4), 0)
        }
        parent.addView(modeHintView, LinearLayout.LayoutParams(-1, dp(20)).apply {
            bottomMargin = dp(3)
        })
    }

    private fun addStatus(parent: LinearLayout) {
        val statusContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        statusLabel = textView(if (compactLayout) 10f else 11f, Color.rgb(210, 211, 206)).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            text = labels.text("status_ready")
            setPadding(dp(8), 0, dp(8), 0)
        }
        statusContainer.addView(statusLabel, LinearLayout.LayoutParams(-1, 0, 1f))
        audioLevelBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(126, 198, 149))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(54, 55, 52))
        }
        statusContainer.addView(audioLevelBar, LinearLayout.LayoutParams(-1, dp(4)).apply {
            marginStart = dp(8)
            marginEnd = dp(8)
        })
        parent.addView(statusContainer, LinearLayout.LayoutParams(-1, dp(if (tinyLayout) 30 else if (compactLayout) 36 else 40)).apply {
            bottomMargin = dp(if (tinyLayout) 2 else 4)
        })
    }

    private fun addResultsCard(parent: LinearLayout, layoutParams: LinearLayout.LayoutParams) {
        val card = MaterialCardView(this).apply {
            radius = dp(14).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            strokeColor = Color.rgb(73, 74, 71)
            setCardBackgroundColor(Color.rgb(35, 36, 34))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val inset = when {
                tinyLayout -> 6
                compactLayout -> 8
                else -> 12
            }
            setPadding(dp(inset), dp(inset), dp(inset), dp(inset))
        }
        val title = textView(if (tinyLayout) 12f else 14f, Color.WHITE).apply {
            text = labels.text("result_title")
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        content.addView(title, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(if (tinyLayout) 2 else 4)
        })
        val description = textView(10f, Color.rgb(215, 216, 211)).apply {
            text = labels.text("result_description")
            maxLines = 2
        }
        content.addView(description, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(6)
        })

        val baselineCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(9))
            background = roundedBackground(Color.rgb(27, 28, 27), dp(10))
        }
        baselineCard.addView(textView(11f, Color.WHITE).apply {
            text = labels.text("baseline_section")
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        baselineStatusView = textView(10f, Color.rgb(210, 211, 206)).apply {
            text = labels.text(if (personalBaseline == null) "baseline_missing" else "baseline_ready")
        }
        baselineCard.addView(baselineStatusView, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(3)
        })
        baselineHintView = textView(10f, Color.rgb(175, 177, 172)).apply {
            text = labels.text("baseline_hint")
            maxLines = 2
        }
        baselineCard.addView(baselineHintView, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(3)
            bottomMargin = dp(5)
        })
        baselineButton = MaterialButton(this).apply {
            text = labels.text(if (personalBaseline == null) "baseline_calibrate" else "baseline_recalibrate")
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.WHITE)
            cornerRadius = dp(8)
            insetTop = 0
            insetBottom = 0
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(68, 105, 83))
            setOnClickListener {
                if (calibrating) cancelBaselineCalibration() else startBaselineCalibration()
            }
        }
        baselineCard.addView(baselineButton, LinearLayout.LayoutParams(-1, dp(42)))
        content.addView(baselineCard, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })

        val summaryTitle = textView(11f, Color.rgb(180, 181, 176)).apply {
            text = labels.text("record_summary_title")
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        content.addView(summaryTitle)

        val summaryRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val durationCard = metricCard(labels.text("record_duration"), "00:00", 16f).also {
            recordDurationValue = it.second
        }
        val blinkCard = metricCard(labels.text("blink_rate"), "0", 16f).also { blinkValue = it.second }
        val gazeCard = metricCard(labels.text("gaze_label"), labels.text("gaze_center"), 14f).also {
            gazeValue = it.second
        }
        summaryRow.addView(durationCard.first, LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginEnd = dp(4) })
        summaryRow.addView(blinkCard.first, LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginEnd = dp(4); marginStart = dp(4) })
        summaryRow.addView(gazeCard.first, LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginStart = dp(4) })
        content.addView(summaryRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        val latencyCard = metricCard(labels.text("response_latency_label"), labels.text("latency_unknown"), 15f).also {
            responseLatencyValue = it.second
        }
        val audioCard = metricCard(
            labels.text("voice_metrics_label"),
            labels.formatted("voice_metrics_value", "-", "-", "-"),
            10f
        ).also {
            audioValue = it.second
            audioValue.maxLines = 2
        }
        val detailRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        detailRow.addView(latencyCard.first, LinearLayout.LayoutParams(0, dp(58), 1f).apply { marginEnd = dp(4) })
        detailRow.addView(audioCard.first, LinearLayout.LayoutParams(0, dp(58), 1f).apply { marginStart = dp(4) })
        content.addView(detailRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        val transcriptTitle = textView(11f, Color.rgb(180, 181, 176)).apply {
            text = labels.text("speech_transcript")
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        content.addView(transcriptTitle)
        transcriptView = textView(11f, Color.WHITE).apply {
            text = labels.text("speech_transcript_empty")
            setLineSpacing(dp(2).toFloat(), 1f)
            minHeight = dp(54)
            setPadding(dp(9), dp(8), dp(9), dp(8))
            background = roundedBackground(Color.rgb(27, 28, 27), dp(8))
        }
        content.addView(transcriptView, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        val thresholdCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(8))
            background = roundedBackground(Color.rgb(27, 28, 27), dp(9))
        }
        val thresholdHeader = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val thresholdTitleView = textView(11f, Color.rgb(215, 216, 211)).apply {
            text = labels.text("threshold_title")
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        thresholdHeader.addView(thresholdTitleView, LinearLayout.LayoutParams(0, -2, 1f))
        thresholdBadge = textView(11f, Color.rgb(24, 24, 24)).apply {
            text = labels.text("threshold_low")
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = roundedBackground(Color.rgb(126, 198, 149), dp(10))
        }
        thresholdHeader.addView(thresholdBadge)
        thresholdCard.addView(thresholdHeader)
        thresholdScoreView = textView(20f, Color.WHITE).apply {
            text = labels.formatted("threshold_score", 0)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        thresholdCard.addView(thresholdScoreView)
        thresholdBreakdownView = textView(9f, Color.rgb(185, 186, 181)).apply {
            text = labels.text("threshold_description")
            maxLines = 3
            setLineSpacing(dp(1).toFloat(), 1f)
        }
        thresholdCard.addView(thresholdBreakdownView)
        content.addView(thresholdCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })

        segmentLabel = textView(10f, Color.WHITE).apply {
            text = labels.text("no_segments")
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), 0, dp(9), 0)
            background = roundedBackground(Color.rgb(26, 27, 26), dp(8))
        }
        content.addView(segmentLabel, LinearLayout.LayoutParams(-1, dp(31)).apply { bottomMargin = dp(6) })

        val warning = textView(10f, Color.rgb(255, 190, 86)).apply {
            text = labels.text("signal_caveat")
            maxLines = 2
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = roundedBackground(Color.rgb(67, 43, 7), dp(8))
        }
        content.addView(warning, LinearLayout.LayoutParams(-1, dp(34)).apply { bottomMargin = dp(6) })

        saveButton = MaterialButton(this).apply {
            text = labels.text("save_recording")
            isAllCaps = false
            textSize = 13f
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(39, 40, 38))
            strokeWidth = dp(1)
            strokeColor = android.content.res.ColorStateList.valueOf(Color.rgb(83, 84, 81))
            cornerRadius = dp(9)
            setOnClickListener { saveDocument.launch(labels.text("save_filename")) }
        }
        content.addView(saveButton, LinearLayout.LayoutParams(-1, dp(if (tinyLayout) 32 else if (compactLayout) 38 else 42)))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(content, FrameLayout.LayoutParams(-1, -2))
        }
        card.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        parent.addView(card, layoutParams)
    }

    private fun metricCard(
        label: String,
        value: String,
        valueSizeSp: Float = if (compactLayout) 18f else 20f
    ): Pair<MaterialCardView, TextView> {
        val card = MaterialCardView(this).apply {
            radius = dp(9).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(Color.rgb(27, 28, 27))
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(4), dp(6), dp(4))
        }
        column.addView(textView(10f, Color.rgb(215, 216, 211)).apply {
            text = label
            maxLines = 1
        })
        val valueView = textView(valueSizeSp, Color.WHITE).apply {
            text = value
            maxLines = 1
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        column.addView(valueView)
        card.addView(column)
        return card to valueView
    }

    private fun startBaselineCalibration() {
        if (calibrating) return
        AlertDialog.Builder(this)
            .setTitle(labels.text("baseline_guide_title"))
            .setMessage(labels.text("baseline_guide_instructions"))
            .setNegativeButton(labels.text("microphone_cancel"), null)
            .setPositiveButton(labels.text("baseline_start")) { _, _ ->
                beginBaselineCalibration()
            }
            .show()
    }

    private fun beginBaselineCalibration() {
        calibrationReturnToAuto = !manualMode
        if (automaticListening) {
            automaticListening = false
            captureController?.stopAutomaticListening()
        }
        manualMode = true
        calibrating = true
        baselineCollector.reset()
        recordingSeconds = 0
        updateModeTabs(true)
        updateRecordControl()
        baselineStatusView.text = labels.text("baseline_speak_now")
        baselineHintView.text = labels.text("baseline_keep_speaking")
        baselineButton.text = labels.formatted(
            "baseline_countdown",
            BASELINE_CALIBRATION_SECONDS
        )
        setStatus(labels.text("baseline_speak_now"))
        if (!hasPermission(Manifest.permission.CAMERA) ||
            !hasPermission(Manifest.permission.RECORD_AUDIO)
        ) {
            pendingManualStart = true
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            return
        }
        bindCamera()
        beginManualRecording(audioAllowed = true)
    }

    private fun finishBaselineCalibration() {
        if (!calibrating) return
        calibrating = false
        captureController?.stopManualRecording()
        val baseline = baselineCollector.build()
        if (baseline == null) {
            setStatus(labels.text("baseline_failed"))
        } else {
            personalBaseline = baseline
            baselineStore.save(baseline)
            if (::baselineStatusView.isInitialized) {
                baselineStatusView.text = labels.text("baseline_ready")
            }
            setStatus(labels.text("baseline_complete"))
        }
        if (::baselineButton.isInitialized) {
            baselineButton.text = labels.text("baseline_recalibrate")
        }
        if (::baselineHintView.isInitialized) {
            baselineHintView.text = labels.text(
                if (baseline == null) "baseline_hint" else "baseline_success_hint"
            )
        }
        if (calibrationReturnToAuto && baseline != null) {
            calibrationReturnToAuto = false
            manualMode = false
            updateModeTabs(false)
            updateRecordControl()
            ensureAutomaticListening()
        } else {
            calibrationReturnToAuto = false
            manualMode = true
            updateModeTabs(true)
            updateRecordControl()
        }
    }

    private fun cancelBaselineCalibration() {
        if (!calibrating) return
        calibrating = false
        pendingManualStart = false
        timerHandler.removeCallbacks(timerTick)
        if (recording) captureController?.stopManualRecording()
        baselineCollector.reset()
        baselineStatusView.text = labels.text(
            if (personalBaseline == null) "baseline_missing" else "baseline_ready"
        )
        baselineHintView.text = labels.text("baseline_hint")
        baselineButton.text = labels.text(
            if (personalBaseline == null) "baseline_calibrate" else "baseline_recalibrate"
        )
        setStatus(labels.text("baseline_cancelled"))
        val returnToAuto = calibrationReturnToAuto
        val resumeAuto = returnToAuto &&
            hasPermission(Manifest.permission.CAMERA) &&
            hasPermission(Manifest.permission.RECORD_AUDIO)
        calibrationReturnToAuto = false
        manualMode = !returnToAuto
        updateModeTabs(manualMode)
        updateRecordControl()
        if (resumeAuto) ensureAutomaticListening()
    }

    private fun onRecordClick() {
        if (!manualMode) return
        if (recording) {
            captureController?.stopManualRecording()
        } else if (hasPermission(Manifest.permission.CAMERA)) {
            beginManualRecording(hasPermission(Manifest.permission.RECORD_AUDIO))
        } else if (!pendingManualStart) {
            pendingManualStart = true
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
    }

    private fun beginManualRecording(audioAllowed: Boolean) {
        currentSnapshot = SignalSnapshot()
        segmentLabel.text = labels.text("no_segments")
        updateSnapshot(currentSnapshot)
        val audioStarted = captureController?.startManualRecording(audioAllowed) == true
        if (!audioStarted) {
            setStatus(labels.text("status_audio_denied"))
            if (calibrating) cancelBaselineCalibration()
        }
    }

    private fun ensureAutomaticListening() {
        if (manualMode || automaticListening) return
        if (!hasPermission(Manifest.permission.CAMERA) ||
            !hasPermission(Manifest.permission.RECORD_AUDIO)
        ) {
            if (!pendingAutomaticStart) {
                pendingAutomaticStart = true
                permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            }
            return
        }
        beginAutomaticListening()
    }

    private fun beginAutomaticListening() {
        if (manualMode) return
        bindCamera()
        automaticListening = captureController?.startAutomaticListening() == true
        updateRecordControl()
        setStatus(
            labels.text(
                when {
                    !automaticListening -> "status_audio_denied"
                    microphoneFallbackActive -> "microphone_source_unavailable"
                    else -> "status_auto_listening"
                }
            )
        )
    }

    private fun selectMode(manual: Boolean) {
        if (manualMode == manual) {
            if (!manual) ensureAutomaticListening()
            return
        }
        if (manualMode && recording) captureController?.stopManualRecording()
        if (automaticListening) {
            automaticListening = false
            captureController?.stopAutomaticListening()
        }
        manualMode = manual
        updateModeTabs(manual)
        updateRecordControl()
        if (manual) {
            currentSnapshot = SignalSnapshot()
            segmentLabel.text = labels.text("no_segments")
            updateSnapshot(currentSnapshot)
            setStatus(labels.text("status_manual"))
        } else {
            currentSnapshot = SignalSnapshot()
            segmentLabel.text = labels.text("no_segments")
            updateSnapshot(currentSnapshot)
            ensureAutomaticListening()
        }
    }

    private fun onSwitchCamera() {
        if (!hasPermission(Manifest.permission.CAMERA)) {
            setStatus(labels.text("status_camera_denied"))
            return
        }
        cameraFront = !cameraFront
        captureController?.switchCamera()
        cameraLabel.text = labels.text(if (cameraFront) "camera_front" else "camera_back")
    }

    private fun showMicrophonePicker() {
        if (recording) {
            setStatus(labels.text("microphone_stop_first"))
            return
        }
        val sources = microphoneSourceManager.availableSources()
        val selected = microphoneSourceManager.selectedSource()
        var selectedIndex = sources.indexOfFirst { it.key == selected.key }.coerceAtLeast(0)
        val options = sources.map { source ->
            val typeName = labels.text(source.labelKey)
            if (source.deviceName.isBlank()) typeName
            else labels.formatted("microphone_named", typeName, source.deviceName)
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle(labels.text("microphone_picker_title"))
            .setSingleChoiceItems(options, selectedIndex) { _, index ->
                selectedIndex = index
            }
            .setNegativeButton(labels.text("microphone_cancel"), null)
            .setPositiveButton(labels.text("microphone_use")) { _, _ ->
                val source = sources[selectedIndex]
                if (source.isBluetooth &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    !hasPermission(Manifest.permission.BLUETOOTH_CONNECT)
                ) {
                    pendingBluetoothSource = source
                    bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    applyMicrophoneSource(source)
                }
            }
            .show()
    }

    private fun applyMicrophoneSource(source: MicrophoneSource) {
        microphoneSourceManager.select(source)
        updateMicrophoneButton(source)
        val restartAutomatic = automaticListening
        if (restartAutomatic) {
            automaticListening = false
            captureController?.stopAutomaticListening()
        }
        if (restartAutomatic) beginAutomaticListening()
        else setStatus(labels.formatted("microphone_selected", microphoneSourceName(source)))
    }

    private fun microphoneSourceName(source: MicrophoneSource): String {
        val kindName = labels.text(source.labelKey)
        return if (source.deviceName.isBlank()) kindName
        else labels.formatted("microphone_named", kindName, source.deviceName)
    }

    private fun updateMicrophoneButton(source: MicrophoneSource) {
        if (!::microphoneButton.isInitialized) return
        microphoneFallbackActive = source.fallback
        microphoneButton.contentDescription = labels.formatted(
            "microphone_selected",
            microphoneSourceName(source)
        )
        if (source.fallback) setStatus(labels.text("microphone_source_unavailable"))
    }

    private fun bindCamera() {
        val controller = captureController ?: CaptureController(
            applicationContext,
            this,
            onSignal = { snapshot ->
                runOnUiThread {
                    if (calibrating && recording) baselineCollector.add(snapshot)
                    val liveSnapshot = snapshot.copy(
                        speechText = currentSnapshot.speechText,
                        recordingDurationMillis = currentSnapshot.recordingDurationMillis
                    )
                    currentSnapshot = liveSnapshot
                    updateSnapshot(liveSnapshot)
                    updateSegmentLabel(liveSnapshot)
                }
            },
            onCameraState = { state ->
                runOnUiThread {
                    when (state) {
                        CameraState.READY -> if (!recording && !manualMode) {
                            setStatus(labels.text(if (automaticListening) "status_auto_listening" else "status_camera_ready"))
                        }
                        CameraState.ERROR -> {
                            cameraBound = false
                            setStatus(labels.text("status_camera_error"))
                        }
                        CameraState.MODEL_ERROR -> setStatus(labels.text("status_model_error"))
                        CameraState.FRAME_ERROR -> setStatus(labels.text("status_frame_error"))
                    }
                }
            },
            onAudioUnavailable = {
                runOnUiThread { setStatus(labels.text("status_audio_denied")) }
            },
            onMicrophoneSource = { source ->
                runOnUiThread {
                    updateMicrophoneButton(source)
                    if (source.fallback) {
                        setStatus(labels.text("microphone_source_unavailable"))
                    }
                }
            },
            onFrameError = { detail ->
                runOnUiThread {
                    setStatus(labels.formatted("status_frame_error_detail", detail))
                }
            },
            onRecordingState = { active ->
                runOnUiThread { updateRecordingState(active) }
            },
            onTranscriptStatus = { status ->
                runOnUiThread {
                    transcriptView.text = when (status) {
                        "processing" -> labels.text("speech_processing")
                        "empty" -> labels.text("speech_not_detected")
                        "unavailable" -> labels.text("speech_model_unavailable")
                        else -> transcriptView.text
                    }
                }
            },
            onTranscript = { text ->
                runOnUiThread {
                    if (text.isBlank()) return@runOnUiThread
                    val combinedText = if (currentSnapshot.speechText.isBlank()) {
                        text
                    } else {
                        "${currentSnapshot.speechText} $text"
                    }
                    currentSnapshot = currentSnapshot.copy(speechText = combinedText)
                    transcriptView.text = combinedText
                    updateSnapshot(currentSnapshot)
                    if (text.isNotBlank()) segmentLabel.text = text
                }
            }
        ).also { captureController = it }
        if (!cameraBound) {
            controller.bind(previewView, cameraFront)
            cameraBound = true
        }
    }

    private fun updateRecordingState(active: Boolean) {
        recording = active
        if (active) {
            recordingSeconds = 0
            currentSnapshot = SignalSnapshot()
            transcriptView.text = labels.text("speech_transcript_empty")
            updateSnapshot(currentSnapshot)
            recBadge.visibility = View.VISIBLE
            updateRecordBadge()
            timerHandler.removeCallbacks(timerTick)
            timerHandler.postDelayed(timerTick, 1_000L)
            segmentLabel.text = labels.text(
                if (manualMode) "segment_manual_recording" else "segment_auto_recording"
            )
            setStatus(
                labels.text(if (manualMode) "status_manual_recording" else "status_auto_recording")
            )
        } else {
            timerHandler.removeCallbacks(timerTick)
            recBadge.visibility = View.GONE
            if (manualMode) {
                segmentLabel.text = labels.text("segment_manual_complete")
                setStatus(labels.text("status_manual"))
            } else if (automaticListening) {
                segmentLabel.text = labels.text("segment_auto_complete")
                setStatus(labels.text("status_auto_listening"))
            }
        }
        updateRecordControl()
    }

    private fun updateModeTabs(manual: Boolean) {
        if (!::modeAutomatic.isInitialized || !::modeManual.isInitialized) return
        modeAutomatic.isChecked = !manual
        modeManual.isChecked = manual
        modeAutomatic.backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (!manual) Color.WHITE else Color.rgb(28, 29, 28)
        )
        modeManual.backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (manual) Color.WHITE else Color.rgb(28, 29, 28)
        )
        modeAutomatic.setTextColor(if (!manual) Color.rgb(24, 24, 24) else Color.WHITE)
        modeManual.setTextColor(if (manual) Color.rgb(24, 24, 24) else Color.WHITE)
        if (::modeHintView.isInitialized) {
            modeHintView.text = labels.text(if (manual) "mode_manual_hint" else "mode_auto_hint")
        }
    }

    private fun updateRecordControl() {
        if (!::recordButton.isInitialized) return
        recordButton.visibility = if (manualMode) View.VISIBLE else View.GONE
        if (::cameraSwitchButton.isInitialized) {
            cameraSwitchButton.visibility = View.VISIBLE
        }
        recordButton.text = if (recording) "■" else "●"
        recordButton.isClickable = manualMode
        recordButton.contentDescription = when {
            !manualMode -> labels.text("record_auto_hint")
            recording -> stopDescription
            else -> recordDescription
        }
        if (::microphoneButton.isInitialized) {
            microphoneButton.imageTintList = android.content.res.ColorStateList.valueOf(
                if (automaticListening || recording) Color.rgb(126, 198, 149) else Color.WHITE
            )
        }
    }

    private fun updateSnapshot(snapshot: SignalSnapshot) {
        if (::audioLevelBar.isInitialized) {
            audioLevelBar.progress = (snapshot.audioRms * 500f).toInt().coerceIn(0, 100)
        }
        blinkValue.text = String.format(Locale.getDefault(), "%d", snapshot.blinkRatePerMinute)
        val latency = snapshot.responseLatencyMillis?.let { formatDecimal(it / 1_000.0) }
        responseLatencyValue.text = latency?.let { labels.formatted("response_latency_value", it) }
            ?: labels.text("latency_unknown")
        audioValue.text = labels.formatted(
            "voice_metrics_value",
            snapshot.pitchHz?.let { formatDecimal(it.toDouble(), 0) } ?: labels.text("latency_unknown"),
            formatDecimal(snapshot.zeroCrossingRate.toDouble(), 2),
            formatDecimal(snapshot.audioRms.toDouble(), 2)
        )
        gazeValue.text = labels.text(
            when (snapshot.gazeDirection) {
                GazeDirection.CENTER -> "gaze_center"
                GazeDirection.LEFT -> "gaze_left"
                GazeDirection.RIGHT -> "gaze_right"
                GazeDirection.UP -> "gaze_up"
                GazeDirection.DOWN -> "gaze_down"
            }
        )
        if (::recordDurationValue.isInitialized) {
            recordDurationValue.text = formatDuration((snapshot.recordingDurationMillis / 1_000L).toInt())
        }
        if (::transcriptView.isInitialized) {
            transcriptView.text = if (snapshot.speechText.isBlank()) {
                labels.text("speech_transcript_empty")
            } else {
                snapshot.speechText
            }
        }
        val assessment = DeceptionThresholdAnalyzer.assess(snapshot, personalBaseline)
        if (::thresholdBadge.isInitialized) {
            thresholdBadge.text = labels.text(when (assessment.level) {
                SignalRiskLevel.LOW -> "threshold_low"
                SignalRiskLevel.MEDIUM -> "threshold_medium"
                SignalRiskLevel.ELEVATED -> "threshold_elevated"
            })
            thresholdBadge.background = roundedBackground(when (assessment.level) {
                SignalRiskLevel.LOW -> Color.rgb(126, 198, 149)
                SignalRiskLevel.MEDIUM -> Color.rgb(236, 190, 92)
                SignalRiskLevel.ELEVATED -> Color.rgb(220, 100, 100)
            }, dp(10))
        }
        if (::thresholdScoreView.isInitialized) {
            thresholdScoreView.text = labels.formatted("threshold_score", assessment.score)
        }
        if (::thresholdBreakdownView.isInitialized) {
            thresholdBreakdownView.text = buildString {
                append(labels.text("threshold_description"))
                append("\n")
                append(labels.text("threshold_latency"))
                append(" ")
                append(assessment.latencyScore)
                append(" · ")
                append(labels.text("threshold_blink"))
                append(" ")
                append(assessment.blinkScore)
                append(" · ")
                append(labels.text("threshold_gaze"))
                append(" ")
                append(assessment.gazeScore)
                append(" · ")
                append(labels.text("threshold_audio"))
                append(" ")
                append(assessment.audioScore)
            }
        }
        updateSegmentLabel(snapshot)
    }

    private fun updateSegmentLabel(snapshot: SignalSnapshot) {
        if (!::segmentLabel.isInitialized || !recording) return
        val latency = snapshot.responseLatencyMillis?.let { formatDecimal(it / 1_000.0) }
        segmentLabel.text = when {
            snapshot.speakingByLip -> labels.text("lip_moving")
            snapshot.faceDetected -> labels.formatted(
                "landmark_count",
                snapshot.blendshapeCount,
                latency ?: labels.text("latency_unknown")
            )
            latency != null -> labels.formatted("latency_segment", latency)
            else -> labels.text("face_missing")
        }
    }

    private fun formatDecimal(value: Double, digits: Int = 1): String =
        String.format(Locale.getDefault(), "%.$digits" + "f", value)

    private fun saveSnapshot(uri: Uri) {
        try {
            val output = contentResolver.openOutputStream(uri)
                ?: throw IOException("The selected document could not be opened.")
            output.use { it.write(SignalExport.toJson(currentSnapshot, personalBaseline).toByteArray(Charsets.UTF_8)) }
            setStatus(labels.text("status_record_saved"))
        } catch (error: IOException) {
            setStatus(labels.formatted("status_save_error", error.localizedMessage ?: error.javaClass.simpleName))
        } catch (error: SecurityException) {
            setStatus(labels.formatted("status_save_error", error.localizedMessage ?: error.javaClass.simpleName))
        }
    }

    private fun updateRecordBadge() {
        val duration = formatDuration(recordingSeconds)
        recBadge.text = labels.formatted("record_timer", duration)
        if (::recordDurationValue.isInitialized) recordDurationValue.text = duration
        currentSnapshot = currentSnapshot.copy(recordingDurationMillis = recordingSeconds * 1_000L)
        updateSnapshot(currentSnapshot)
    }

    private fun formatDuration(seconds: Int): String =
        String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)

    private fun setStatus(message: String) {
        if (::statusLabel.isInitialized) statusLabel.text = message
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun modeButton(label: String) = MaterialButton(this).apply {
        id = View.generateViewId()
        text = label
        isAllCaps = false
        isCheckable = true
        textSize = 12f
        cornerRadius = dp(8)
        setTextColor(Color.WHITE)
        backgroundTintList = android.content.res.ColorStateList.valueOf(Color.rgb(28, 29, 28))
        strokeWidth = dp(1)
        strokeColor = android.content.res.ColorStateList.valueOf(Color.rgb(74, 75, 72))
        insetTop = 0
        insetBottom = 0
    }

    private fun circleControl(symbol: String, description: String, size: Int, color: Int) =
        TextView(this).apply {
            text = symbol
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = description
            background = roundedBackground(color, dp(size / 2), Color.rgb(73, 74, 71))
            isClickable = true
            isFocusable = true
        }

    private fun textView(sizeSp: Float, color: Int) = MaterialTextView(this).apply {
        textSize = sizeSp
        setTextColor(color)
        includeFontPadding = true
    }

    private fun roundedBackground(
        color: Int,
        radius: Int,
        strokeColor: Int? = null
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val BASELINE_CALIBRATION_SECONDS = 20
    }

    private class FaceGuideView(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 171, 173, 168)
            style = Paint.Style.STROKE
            strokeWidth = resources.displayMetrics.density
            pathEffect = DashPathEffect(floatArrayOf(5f * resources.displayMetrics.density, 4f * resources.displayMetrics.density), 0f)
        }
        private val bounds = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val ovalWidth = width * 0.34f
            val ovalHeight = height * 0.52f
            bounds.set(
                (width - ovalWidth) / 2f,
                (height - ovalHeight) / 2f,
                (width + ovalWidth) / 2f,
                (height + ovalHeight) / 2f
            )
            canvas.drawOval(bounds, paint)
        }
    }
}
