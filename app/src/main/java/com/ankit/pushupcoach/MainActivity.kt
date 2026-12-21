package com.ankit.pushupcoach

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    // ---------- theme helpers ----------
    private val bg = Color.parseColor("#0B0F14")
    private val cardBg = Color.parseColor("#151D27")
    private val accent = Color.parseColor("#00E676")
    private val accent2 = Color.parseColor("#40C4FF")
    private val warn = Color.parseColor("#FFD740")
    private val textMain = Color.WHITE
    private val textDim = Color.parseColor("#9FB3C8")

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
        }

    private fun label(
        text: String, size: Float = 15f, color: Int = textMain,
        bold: Boolean = false, gravity: Int = Gravity.START
    ): TextView = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        this.gravity = gravity
    }

    private fun bigButton(text: String, color: Int, textColor: Int = Color.BLACK): Button =
        Button(this).apply {
            this.text = text; textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(textColor)
            background = rounded(color, 28)
            isAllCaps = false
            minHeight = dp(56)
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardBg)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    // ---------- state ----------
    private lateinit var store: Store
    private lateinit var headerPerson: TextView
    private lateinit var voiceToggle: Button
    private lateinit var content: FrameLayout
    private lateinit var bottomNav: BottomNavigationView

    private lateinit var trainScreen: FrameLayout
    private lateinit var reportScreen: ScrollView
    private lateinit var historyScreen: ScrollView
    private lateinit var peopleScreen: ScrollView

    private lateinit var previewView: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var hudPerson: TextView
    private lateinit var hudState: TextView
    private lateinit var repCountText: TextView
    private lateinit var repSubText: TextView
    private lateinit var cueText: TextView
    private lateinit var setupText: TextView
    private lateinit var timerText: TextView
    private lateinit var recText: TextView
    private lateinit var startBtn: Button
    private lateinit var pauseBtn: Button
    private lateinit var finishBtn: Button

    private enum class Phase { IDLE, SETUP, COUNTDOWN, RUNNING, PAUSED, REVIEW }
    private var phase = Phase.IDLE

    private val counter = RepCounter()
    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var recordingFile: File? = null
    private var recordingFinalized: ((File?) -> Unit)? = null
    private var cameraBound = false
    private var recordingSupported = false

    private var poseLandmarker: PoseLandmarker? = null
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var lastLandmarks: List<Pt> = emptyList()
    @Volatile private var lastBrightness: Double = 0.5
    @Volatile private var lastPoseAtMs: Long = 0

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var setStartedAtMs = 0L
    private var accumulatedMs = 0L
    private var runningSinceMs = 0L
    private var setupDeadlineMs = 0L
    private var lastSetupCueMs = 0L
    private var pendingSession: Session? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) bindCamera()
            else {
                cueText.text = phrase("camera_denied")
                Toast.makeText(this, phrase("camera_denied"), Toast.LENGTH_LONG).show()
            }
        }

    // ---------- voice phrases ----------
    private fun phrase(key: String, arg: String = ""): String {
        val hi = store.hinglishVoice
        return when (key) {
            "setup" -> if (hi) "Phone side me rakho. Poori body frame me dikhni chahiye. Push-up position lo."
            else "Place the phone to your side. Your full body should be visible. Get into push-up position."
            "full_body" -> if (hi) "Poori body frame me lao, sir se pair tak."
            else "Bring your full body into the frame, head to feet."
            "distance" -> if (hi) "Thoda peeche jao, camera se door raho."
            else "Move a little further from the camera."
            "light" -> if (hi) "Light kam hai, roshni wali jagah par jao."
            else "Light is low, move to a brighter place."
            "ready" -> if (hi) "Perfect position. Taiyaar ho jao." else "Perfect position. Get ready."
            "go" -> if (hi) "Shuru karo!" else "Go!"
            "hips_sag" -> if (hi) "Hips upar rakho, kamar seedhi karo."
            else "Lift your hips, keep your body straight."
            "hips_pike" -> if (hi) "Hips neeche lao, body ek line me rakho."
            else "Lower your hips, keep your body in one line."
            "elbows" -> if (hi) "Elbows body ke paas rakho."
            else "Keep your elbows close to your body."
            "shallow" -> if (hi) "Aur neeche jao, chest floor ke paas lao."
            else "Go lower, bring your chest near the floor."
            "fast" -> if (hi) "Dheere karo, control me rakho." else "Slow down, stay in control."
            "slow" -> if (hi) "Tempo badhao, rukna mat." else "Pick up the tempo, do not stop."
            "half" -> if (hi) "Half rep. Poora neeche jao." else "Half rep. Go all the way down."
            "paused" -> if (hi) "Pause. Saans lo." else "Paused. Breathe."
            "resumed" -> if (hi) "Chalo, phir se shuru." else "Resume. Keep going."
            "finished" -> if (hi) "Set khatam. Bahut badhiya! Total $arg push-ups."
            else "Set finished. Great work! Total $arg push-ups."
            "camera_denied" -> if (hi) "Camera permission chahiye, bina camera tracking nahi hogi."
            else "Camera permission is needed for tracking."
            else -> key
        }
    }

    private fun speak(text: String, flush: Boolean = false) {
        if (!ttsReady) return
        tts?.speak(
            text,
            if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
            null, "coach-${SystemClock.uptimeMillis()}"
        )
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val r = tts?.setLanguage(Locale("en", "IN"))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.language = Locale.US
            }
            tts?.setSpeechRate(1.05f)
            ttsReady = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        tts = TextToSpeech(this, this)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.parseColor("#0E151E"))
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBox.addView(label("💪 Push-Up Coach", 20f, textMain, bold = true))
        headerPerson = label("", 13f, textDim)
        titleBox.addView(headerPerson)
        header.addView(titleBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        voiceToggle = Button(this).apply {
            textSize = 13f; isAllCaps = false
            setTextColor(accent); background = rounded(cardBg, 20)
            setOnClickListener {
                store.hinglishVoice = !store.hinglishVoice
                store.save(); refreshHeader()
                speak(if (store.hinglishVoice) "Voice Hinglish me hogi." else "Voice will be in English.", flush = true)
            }
        }
        header.addView(voiceToggle)
        root.addView(header)

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        trainScreen = buildTrainScreen()
        reportScreen = ScrollView(this).apply { setBackgroundColor(bg) }
        historyScreen = ScrollView(this).apply { setBackgroundColor(bg) }
        peopleScreen = ScrollView(this).apply { setBackgroundColor(bg) }
        content.addView(trainScreen)
        content.addView(reportScreen)
        content.addView(historyScreen)
        content.addView(peopleScreen)

        bottomNav = BottomNavigationView(this).apply {
            inflateMenu(R.menu.bottom_nav)
            setBackgroundColor(Color.parseColor("#0E151E"))
            itemIconTintList = android.content.res.ColorStateList.valueOf(accent)
            itemTextColor = android.content.res.ColorStateList.valueOf(textMain)
            setOnItemSelectedListener { item ->
                if (phase == Phase.RUNNING || phase == Phase.COUNTDOWN || phase == Phase.SETUP) {
                    Toast.makeText(this@MainActivity,
                        "Set chal raha hai — pehle Finish karo.", Toast.LENGTH_SHORT).show()
                    false
                } else {
                    showScreen(item.itemId); true
                }
            }
        }
        root.addView(bottomNav)
        setContentView(root)

        refreshHeader()
        showScreen(R.id.nav_train)
        initPoseLandmarker()
        ensureCameraPermission()
    }

    private fun refreshHeader() {
        val p = store.activePerson
        headerPerson.text = if (p == null) "" else
            "${p.name} (${p.gender}) • Daily target ${p.dailyTarget}"
        voiceToggle.text = if (store.hinglishVoice) "🗣 Hinglish" else "🗣 English"
        if (::hudPerson.isInitialized && p != null) {
            hudPerson.text = "${p.name} • Target ${p.dailyTarget}"
        }
    }

    private fun showScreen(id: Int) {
        trainScreen.visibility = if (id == R.id.nav_train) View.VISIBLE else View.GONE
        reportScreen.visibility = if (id == R.id.nav_report) View.VISIBLE else View.GONE
        historyScreen.visibility = if (id == R.id.nav_history) View.VISIBLE else View.GONE
        peopleScreen.visibility = if (id == R.id.nav_people) View.VISIBLE else View.GONE
        when (id) {
            R.id.nav_train -> { refreshHeader(); if (!cameraBound) ensureCameraPermission() }
            R.id.nav_report -> buildReport()
            R.id.nav_history -> buildHistory()
            R.id.nav_people -> buildPeople()
        }
    }

    // ---------- Train screen ----------
    private fun buildTrainScreen(): FrameLayout {
        val frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        frame.addView(previewView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        overlay = OverlayView(this)
        frame.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Top HUD
        val hud = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(Color.argb(150, 5, 10, 16), 0)
        }
        hudPerson = label("", 15f, textMain, bold = true)
        hud.addView(hudPerson, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        recText = label("● REC", 14f, Color.parseColor("#FF5252"), bold = true)
        recText.visibility = View.INVISIBLE
        hud.addView(recText)
        timerText = label("00:00", 16f, textMain, bold = true)
        timerText.setPadding(dp(12), 0, 0, 0)
        hud.addView(timerText)
        frame.addView(hud, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP))

        // Big counter
        val counterBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        hudState = label("READY", 14f, accent2, bold = true, gravity = Gravity.CENTER)
        repCountText = label("0", 92f, textMain, bold = true, gravity = Gravity.CENTER)
        repSubText = label("Clean 0 • Half 0 • Form —", 15f, warn, bold = true, gravity = Gravity.CENTER)
        counterBox.addView(hudState)
        counterBox.addView(repCountText)
        counterBox.addView(repSubText)
        frame.addView(counterBox, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP).apply { topMargin = dp(58) })

        // Bottom controls
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(16))
            background = rounded(Color.argb(165, 5, 10, 16), 0)
        }
        setupText = label("📷 Phone side me rakho, poori body frame me lao.",
            14f, textDim, gravity = Gravity.CENTER)
        cueText = label("", 17f, warn, bold = true, gravity = Gravity.CENTER)
        cueText.setPadding(0, dp(4), 0, dp(8))
        bottom.addView(setupText)
        bottom.addView(cueText)

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        startBtn = bigButton("▶ START", accent)
        pauseBtn = bigButton("⏸ Pause", warn)
        finishBtn = bigButton("⏹ Finish", Color.parseColor("#FF5252"), Color.WHITE)
        pauseBtn.visibility = View.GONE
        finishBtn.visibility = View.GONE
        btnRow.addView(startBtn, LinearLayout.LayoutParams(0, dp(60), 1f)
            .apply { marginEnd = dp(8) })
        btnRow.addView(pauseBtn, LinearLayout.LayoutParams(0, dp(60), 1f)
            .apply { marginEnd = dp(8) })
        btnRow.addView(finishBtn, LinearLayout.LayoutParams(0, dp(60), 1f))
        bottom.addView(btnRow)
        frame.addView(bottom, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM))

        startBtn.setOnClickListener { startSet() }
        pauseBtn.setOnClickListener { togglePause() }
        finishBtn.setOnClickListener { finishSet() }
        return frame
    }

    private fun updateCounterUi() {
        repCountText.text = counter.totalReps.toString()
        val form = if (counter.formScores.isEmpty()) "—" else counter.averageFormScore.toString()
        repSubText.text =
            "Clean ${counter.cleanReps} • Half ${counter.halfReps} • Form $form"
    }

    private fun setPhaseUi() {
        when (phase) {
            Phase.IDLE -> {
                hudState.text = "READY"; startBtn.visibility = View.VISIBLE
                pauseBtn.visibility = View.GONE; finishBtn.visibility = View.GONE
                recText.visibility = View.INVISIBLE
            }
            Phase.SETUP -> { hudState.text = "SETUP CHECK"; startBtn.visibility = View.GONE }
            Phase.COUNTDOWN -> { hudState.text = "GET READY" }
            Phase.RUNNING -> {
                hudState.text = "● TRACKING LIVE"
                startBtn.visibility = View.GONE
                pauseBtn.visibility = View.VISIBLE; finishBtn.visibility = View.VISIBLE
                pauseBtn.text = "⏸ Pause"
                recText.visibility = if (recordingSupported) View.VISIBLE else View.INVISIBLE
            }
            Phase.PAUSED -> {
                hudState.text = "⏸ PAUSED"; pauseBtn.text = "▶ Resume"
            }
            Phase.REVIEW -> { hudState.text = "SET COMPLETE" }
        }
    }

    // ---------- Camera + on-device pose tracking ----------
    private fun ensureCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) bindCamera()
        else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun bindCamera() {
        if (cameraBound) return
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy -> analyzeFrame(proxy) }

                val recorder = Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(
                            Quality.HD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                        )
                    ).build()
                videoCapture = VideoCapture.withOutput(recorder)

                provider.unbindAll()
                try {
                    provider.bindToLifecycle(
                        this, CameraSelector.DEFAULT_FRONT_CAMERA,
                        preview, analysis, videoCapture
                    )
                    recordingSupported = true
                } catch (e: Exception) {
                    // Some phones cannot run preview+analysis+video together
                    // on the front camera: tracking wins, recording off.
                    Log.w("PushUpCoach", "Video bind failed, tracking only", e)
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis
                    )
                    recordingSupported = false
                    cueText.text = "Is phone par front camera recording support nahi hai — tracking chalegi."
                }
                cameraBound = true
            } catch (e: Exception) {
                Log.e("PushUpCoach", "Camera bind failed", e)
                cueText.text = "Camera start nahi hua: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun initPoseLandmarker() {
        analysisExecutor.execute {
            // GPU delegate first (fastest per-frame), CPU fallback.
            for (delegate in listOf(Delegate.GPU, Delegate.CPU)) {
                try {
                    val base = BaseOptions.builder()
                        .setModelAssetPath("pose_landmarker_full.task")
                        .setDelegate(delegate)
                        .build()
                    val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                        .setBaseOptions(base)
                        .setRunningMode(RunningMode.LIVE_STREAM)
                        .setNumPoses(1)
                        .setMinPoseDetectionConfidence(0.5f)
                        .setMinPosePresenceConfidence(0.5f)
                        .setMinTrackingConfidence(0.5f)
                        .setResultListener { result, _ -> onPoseResult(result) }
                        .setErrorListener { e ->
                            Log.e("PushUpCoach", "Pose error", e)
                        }
                        .build()
                    poseLandmarker = PoseLandmarker.createFromOptions(this, options)
                    Log.i("PushUpCoach", "PoseLandmarker ready, delegate=$delegate")
                    return@execute
                } catch (e: Exception) {
                    Log.w("PushUpCoach", "Pose delegate $delegate failed", e)
                }
            }
            mainHandler.post {
                cueText.text = "Pose model load nahi hua — app restart karo."
            }
        }
    }

    private fun analyzeFrame(proxy: ImageProxy) {
        try {
            val landmarker = poseLandmarker ?: return
            var bitmap = proxy.toBitmap()
            val rotation = proxy.imageInfo.rotationDegrees
            // Rotate upright, then mirror horizontally: the front-camera
            // preview is mirrored, so landmarks must live in mirrored space
            // to align with what the user sees.
            val matrix = Matrix()
            if (rotation != 0) matrix.postRotate(rotation.toFloat())
            matrix.postScale(-1f, 1f)
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)

            lastBrightness = sampleBrightness(bitmap)
            val mpImage = BitmapImageBuilder(bitmap).build()
            landmarker.detectAsync(mpImage, SystemClock.uptimeMillis())
            // Remember the upright image size for overlay mapping.
            overlay.imageWidth = bitmap.width
            overlay.imageHeight = bitmap.height
        } catch (e: Exception) {
            Log.w("PushUpCoach", "Frame analysis failed", e)
        } finally {
            proxy.close()
        }
    }

    private fun sampleBrightness(bitmap: Bitmap): Double {
        val stepX = max(1, bitmap.width / 24)
        val stepY = max(1, bitmap.height / 24)
        var sum = 0.0; var n = 0
        var y = stepY / 2
        while (y < bitmap.height) {
            var x = stepX / 2
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                sum += (0.299 * Color.red(p) + 0.587 * Color.green(p) +
                        0.114 * Color.blue(p)) / 255.0
                n++; x += stepX
            }
            y += stepY
        }
        return if (n == 0) 0.5 else sum / n
    }

    private fun onPoseResult(result: PoseLandmarkerResult) {
        val poses = result.landmarks()
        if (poses.isEmpty()) {
            lastLandmarks = emptyList()
            mainHandler.post { overlay.clearPose(); updateSetupUi() }
            return
        }
        val pts = poses[0].map {
            Pt(it.x(), it.y(), it.visibility().orElse(1f))
        }
        lastLandmarks = pts
        lastPoseAtMs = SystemClock.uptimeMillis()
        mainHandler.post {
            overlay.setPose(pts, overlay.imageWidth, overlay.imageHeight, counter.isDown)
            updateSetupUi()
            if (phase == Phase.RUNNING) processRunningFrame(pts)
        }
    }

    /** Setup quality: full body visible, distance, light. */
    private data class SetupStatus(
        val bodyVisible: Boolean, val tooClose: Boolean, val dark: Boolean
    ) {
        val ok get() = bodyVisible && !tooClose && !dark
    }

    private fun setupStatus(): SetupStatus {
        val pts = lastLandmarks
        if (pts.size < 33) return SetupStatus(false, false, lastBrightness < 0.16)
        fun vis(i: Int) = pts[i].visibility
        val bodyVisible =
            vis(PoseIdx.LEFT_SHOULDER) > 0.5f && vis(PoseIdx.RIGHT_SHOULDER) > 0.5f &&
            (vis(PoseIdx.LEFT_HIP) > 0.4f || vis(PoseIdx.RIGHT_HIP) > 0.4f) &&
            (vis(PoseIdx.LEFT_ANKLE) > 0.35f || vis(PoseIdx.RIGHT_ANKLE) > 0.35f ||
             vis(PoseIdx.LEFT_KNEE) > 0.4f || vis(PoseIdx.RIGHT_KNEE) > 0.4f)
        val shoulderWidth = abs(pts[PoseIdx.LEFT_SHOULDER].x - pts[PoseIdx.RIGHT_SHOULDER].x)
        return SetupStatus(bodyVisible, shoulderWidth > 0.62f, lastBrightness < 0.16)
    }

    private fun updateSetupUi() {
        if (phase != Phase.IDLE && phase != Phase.SETUP) return
        val s = setupStatus()
        setupText.text = when {
            lastLandmarks.isEmpty() ->
                "📷 Camera ke saamne aao — body points dikhne chahiye."
            !s.bodyVisible -> "⚠ Poori body frame me lao (sir se pair tak)."
            s.tooClose -> "⚠ Thoda peeche jao, camera se door."
            s.dark -> "⚠ Light kam hai, roshni badhao."
            else -> "✅ Perfect position — START dabao."
        }
        setupText.setTextColor(if (s.ok) accent else warn)
    }

    private fun processRunningFrame(pts: List<Pt>) {
        if (pts.size < 33) return
        fun side(shoulder: Int, elbow: Int, wrist: Int, hip: Int, ankle: Int):
                Triple<Double, Double, Float> {
            val angle = angleDeg(pts[shoulder], pts[elbow], pts[wrist])
            val dev = hipDeviationDeg(pts[shoulder], pts[hip], pts[ankle])
            val vis = (pts[shoulder].visibility + pts[elbow].visibility +
                    pts[wrist].visibility) / 3f
            return Triple(angle, dev, vis)
        }
        val left = side(PoseIdx.LEFT_SHOULDER, PoseIdx.LEFT_ELBOW, PoseIdx.LEFT_WRIST,
            PoseIdx.LEFT_HIP, PoseIdx.LEFT_ANKLE)
        val right = side(PoseIdx.RIGHT_SHOULDER, PoseIdx.RIGHT_ELBOW, PoseIdx.RIGHT_WRIST,
            PoseIdx.RIGHT_HIP, PoseIdx.RIGHT_ANKLE)
        val wL = left.third; val wR = right.third
        val wSum = max(0.001f, wL + wR)
        val elbowAngle = (left.first * wL + right.first * wR) / wSum
        val hipDev = (left.second * wL + right.second * wR) / wSum

        // Elbow flare: angle between upper arm and torso, normalised.
        fun flare(shoulder: Int, elbow: Int, hip: Int): Double {
            val a = angleDeg(pts[elbow], pts[shoulder], pts[hip])
            return (a / 90.0).coerceIn(0.0, 1.0)
        }
        val flareVal = max(
            flare(PoseIdx.LEFT_SHOULDER, PoseIdx.LEFT_ELBOW, PoseIdx.LEFT_HIP),
            flare(PoseIdx.RIGHT_SHOULDER, PoseIdx.RIGHT_ELBOW, PoseIdx.RIGHT_HIP)
        )

        val frame = PoseFrame(
            timestampMs = SystemClock.uptimeMillis(),
            elbowAngle = elbowAngle,
            shoulderY = (pts[PoseIdx.LEFT_SHOULDER].y + pts[PoseIdx.RIGHT_SHOULDER].y) / 2f,
            hipY = (pts[PoseIdx.LEFT_HIP].y + pts[PoseIdx.RIGHT_HIP].y) / 2f,
            hipDeviation = hipDev,
            elbowFlare = flareVal,
            visibility = max(wL, wR)
        )
        for (event in counter.onFrame(frame)) {
            when (event) {
                is RepEvent.RepCompleted -> {
                    updateCounterUi()
                    if (event.clean) {
                        cueText.text = "✅ Rep ${counter.totalReps} — Clean! Form ${event.formScore}"
                        speak(counter.totalReps.toString())
                    } else {
                        cueText.text = "⚠ Rep ${counter.totalReps} — Half rep"
                        speak("${counter.totalReps}. " + phrase("half"))
                    }
                    val issue = event.issues.firstOrNull { it != FormIssue.TOO_SHALLOW }
                    if (issue != null) speak(phraseFor(issue))
                }
                is RepEvent.Cue -> {
                    cueText.text = "🎯 " + phraseFor(event.issue)
                    speak(phraseFor(event.issue))
                }
                is RepEvent.PhaseChanged -> { /* overlay colour handles this */ }
            }
        }
    }

    private fun phraseFor(issue: FormIssue): String = when (issue) {
        FormIssue.HIPS_SAG -> phrase("hips_sag")
        FormIssue.HIPS_PIKE -> phrase("hips_pike")
        FormIssue.ELBOWS_FLARE -> phrase("elbows")
        FormIssue.TOO_SHALLOW -> phrase("shallow")
        FormIssue.TOO_FAST -> phrase("fast")
        FormIssue.TOO_SLOW -> phrase("slow")
        FormIssue.HEAD_DROP -> phrase("hips_sag")
    }

    // ---------- Set flow ----------
    private fun startSet() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ensureCameraPermission(); return
        }
        if (poseLandmarker == null) {
            Toast.makeText(this, "Pose model load ho raha hai, 2 second ruko.",
                Toast.LENGTH_SHORT).show()
            return
        }
        counter.reset()
        updateCounterUi()
        timerText.text = "00:00"
        accumulatedMs = 0
        phase = Phase.SETUP
        setPhaseUi()
        cueText.text = phrase("setup")
        speak(phrase("setup"), flush = true)
        setupDeadlineMs = SystemClock.uptimeMillis() + 9000
        lastSetupCueMs = SystemClock.uptimeMillis()
        mainHandler.postDelayed({ setupTick() }, 700)
    }

    private fun setupTick() {
        if (phase != Phase.SETUP) return
        val s = setupStatus()
        val now = SystemClock.uptimeMillis()
        if (s.ok) {
            cueText.text = phrase("ready")
            speak(phrase("ready"))
            mainHandler.postDelayed({ countdown(3) }, 900)
            return
        }
        if (now > setupDeadlineMs) {
            // Do not block forever: warn once and start anyway.
            cueText.text = "⚠ Position perfect nahi hai, phir bhi shuru kar rahe hain."
            speak(cueText.text.toString())
            mainHandler.postDelayed({ countdown(3) }, 900)
            return
        }
        if (now - lastSetupCueMs > 3500) {
            lastSetupCueMs = now
            val msg = when {
                !s.bodyVisible -> phrase("full_body")
                s.tooClose -> phrase("distance")
                else -> phrase("light")
            }
            cueText.text = msg
            speak(msg)
        }
        mainHandler.postDelayed({ setupTick() }, 600)
    }

    private fun countdown(n: Int) {
        if (phase != Phase.SETUP && phase != Phase.COUNTDOWN) return
        phase = Phase.COUNTDOWN
        setPhaseUi()
        if (n > 0) {
            repCountText.text = n.toString()
            speak(n.toString(), flush = true)
            mainHandler.postDelayed({ countdown(n - 1) }, 900)
        } else {
            repCountText.text = "0"
            cueText.text = phrase("go")
            speak(phrase("go"), flush = true)
            beginRunning()
        }
    }

    private fun beginRunning() {
        phase = Phase.RUNNING
        setStartedAtMs = System.currentTimeMillis()
        runningSinceMs = SystemClock.uptimeMillis()
        setPhaseUi()
        startRecording()
        mainHandler.post(timerTick)
    }

    private val timerTick = object : Runnable {
        override fun run() {
            if (phase == Phase.RUNNING) {
                val elapsed = accumulatedMs + (SystemClock.uptimeMillis() - runningSinceMs)
                val sec = (elapsed / 1000).toInt()
                timerText.text = String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
                mainHandler.postDelayed(this, 500)
            }
        }
    }

    private fun togglePause() {
        when (phase) {
            Phase.RUNNING -> {
                accumulatedMs += SystemClock.uptimeMillis() - runningSinceMs
                phase = Phase.PAUSED
                try { recording?.pause() } catch (e: Exception) { Log.w("PushUpCoach", "pause", e) }
                cueText.text = phrase("paused")
                speak(phrase("paused"), flush = true)
                setPhaseUi()
            }
            Phase.PAUSED -> {
                runningSinceMs = SystemClock.uptimeMillis()
                phase = Phase.RUNNING
                try { recording?.resume() } catch (e: Exception) { Log.w("PushUpCoach", "resume", e) }
                cueText.text = phrase("resumed")
                speak(phrase("resumed"), flush = true)
                setPhaseUi()
                mainHandler.post(timerTick)
            }
            else -> {}
        }
    }

    private fun startRecording() {
        recordingFile = null
        if (!recordingSupported || videoCapture == null) return
        val dir = File(filesDir, "recordings").apply { mkdirs() }
        val file = File(dir, "pushups_${System.currentTimeMillis()}.mp4")
        recordingFile = file
        val options = FileOutputOptions.Builder(file).build()
        try {
            recording = videoCapture!!.output
                .prepareRecording(this, options)
                .start(ContextCompat.getMainExecutor(this)) { event ->
                    if (event is VideoRecordEvent.Finalize) {
                        val ok = !event.hasError() && file.exists() && file.length() > 0
                        Log.i("PushUpCoach", "Recording finalize ok=$ok err=${event.error}")
                        val cb = recordingFinalized
                        recordingFinalized = null
                        cb?.invoke(if (ok) file else null)
                    }
                }
        } catch (e: Exception) {
            Log.e("PushUpCoach", "Recording start failed", e)
            recordingFile = null
            recordingSupported = false
        }
    }

    private fun finishSet() {
        if (phase != Phase.RUNNING && phase != Phase.PAUSED) return
        if (phase == Phase.RUNNING) {
            accumulatedMs += SystemClock.uptimeMillis() - runningSinceMs
        }
        phase = Phase.REVIEW
        setPhaseUi()
        val durationSec = max(1, (accumulatedMs / 1000).toInt())
        val person = store.activePerson
        val session = Session(
            personId = person?.id ?: "",
            personName = person?.name ?: "",
            startedAtMs = setStartedAtMs,
            totalReps = counter.totalReps,
            cleanReps = counter.cleanReps,
            halfReps = counter.halfReps,
            durationSec = durationSec,
            formScore = counter.averageFormScore
        )
        pendingSession = session
        speak(phrase("finished", counter.totalReps.toString()), flush = true)

        val rec = recording
        recording = null
        if (rec != null && recordingSupported) {
            cueText.text = "Recording save ho rahi hai…"
            var delivered = false
            recordingFinalized = { file ->
                if (!delivered) {
                    delivered = true
                    session.recordingPath = file?.absolutePath
                    showReview(session)
                }
            }
            try { rec.stop() } catch (e: Exception) {
                session.recordingPath = recordingFile?.takeIf { it.exists() }?.absolutePath
                showReview(session)
            }
            // Safety net if finalize never arrives.
            mainHandler.postDelayed({
                if (!delivered) {
                    delivered = true
                    session.recordingPath =
                        recordingFile?.takeIf { it.exists() && it.length() > 0 }?.absolutePath
                    showReview(session)
                }
            }, 4000)
        } else {
            showReview(session)
        }
    }

    private fun showReview(session: Session) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        box.addView(label(
            "${session.personName} • ${session.totalReps} push-ups " +
                    "(Clean ${session.cleanReps}, Half ${session.halfReps})",
            18f, textMain, bold = true))
        box.addView(label(
            "Form score ${session.formScore}/100 • ${session.durationSec}s • " +
                    "${String.format(Locale.US, "%.1f", session.repsPerMin)} reps/min • " +
                    "Clean ${session.cleanPct}%",
            14f, textDim))

        val recPath = session.recordingPath
        if (recPath != null && File(recPath).exists()) {
            val video = VideoView(this)
            video.setVideoPath(recPath)
            val controller = MediaController(this)
            controller.setAnchorView(video)
            video.setMediaController(controller)
            box.addView(video, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(300))
                .apply { topMargin = dp(10) })
            video.setOnPreparedListener { it.isLooping = true; video.start() }
        } else {
            box.addView(label("📹 Is set ki recording available nahi hai.",
                14f, warn).apply { setPadding(0, dp(10), 0, 0) })
        }

        // Correct the count before saving if the coach miscounted.
        val correctRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        val countLabel = label("Count sahi karo: ${session.totalReps}",
            15f, textMain, bold = true)
        correctRow.addView(countLabel,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val minus = bigButton("−1", cardBg, textMain)
        val plus = bigButton("+1", cardBg, textMain)
        fun adjust(delta: Int) {
            if (delta > 0) {
                session.totalReps++; session.cleanReps++
            } else if (session.totalReps > 0) {
                session.totalReps--
                if (session.cleanReps > 0) session.cleanReps--
                else if (session.halfReps > 0) session.halfReps--
            }
            countLabel.text = "Count sahi karo: ${session.totalReps}"
        }
        minus.setOnClickListener { adjust(-1) }
        plus.setOnClickListener { adjust(1) }
        correctRow.addView(minus, LinearLayout.LayoutParams(dp(72), dp(48))
            .apply { marginEnd = dp(8) })
        correctRow.addView(plus, LinearLayout.LayoutParams(dp(72), dp(48)))
        box.addView(correctRow)

        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this)
            .setTitle("🏁 Set Report")
            .setView(scroll)
            .setCancelable(false)
            .setPositiveButton("💾 Save Record") { _, _ ->
                store.sessions.add(0, session)
                store.save()
                pendingSession = null
                phase = Phase.IDLE
                setPhaseUi(); updateCounterUi(); refreshHeader()
                cueText.text = "✅ Record save ho gaya."
                bottomNav.selectedItemId = R.id.nav_report
            }
            .setNeutralButton("📤 Share Video") { _, _ ->
                if (recPath != null) shareFile(File(recPath), "video/mp4")
                else Toast.makeText(this, "Recording nahi hai.", Toast.LENGTH_SHORT).show()
                // Re-open review so the set is not lost by sharing.
                mainHandler.postDelayed({ showReview(session) }, 600)
            }
            .setNegativeButton("🗑 Discard") { _, _ ->
                recPath?.let { File(it).delete() }
                pendingSession = null
                phase = Phase.IDLE
                setPhaseUi(); updateCounterUi()
                cueText.text = "Set discard kar diya."
            }
            .show()
    }

    private fun shareFile(file: File, mime: String) {
        try {
            val uri: Uri = FileProvider.getUriForFile(
                this, "com.ankit.pushupcoach.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share"))
        } catch (e: Exception) {
            Toast.makeText(this, "Share nahi hua: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Report ----------
    private fun dayStartMs(offsetDays: Int): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, offsetDays)
        return cal.timeInMillis
    }

    private fun buildReport() {
        val person = store.activePerson
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        reportScreen.removeAllViews()
        reportScreen.addView(box)
        if (person == null) {
            box.addView(label("Pehle People tab me person add karo.", 16f, warn))
            return
        }
        val mine = store.sessions.filter { it.personId == person.id }
        val todayStart = dayStartMs(0)
        val weekStart = dayStartMs(-6)
        fun repsSince(from: Long) = mine.filter { it.startedAtMs >= from }.sumOf { it.totalReps }
        val today = repsSince(todayStart)
        val week = repsSince(weekStart)
        val allTime = mine.sumOf { it.totalReps }
        val best = mine.maxOfOrNull { it.totalReps } ?: 0
        val cleanTotal = mine.sumOf { it.cleanReps }
        val halfTotal = mine.sumOf { it.halfReps }
        val cleanPct = if (allTime == 0) 0 else cleanTotal * 100 / allTime
        val avgForm = if (mine.isEmpty()) 0 else mine.map { it.formScore }.average().toInt()
        val avgRpm = if (mine.isEmpty()) 0.0 else mine.map { it.repsPerMin }.average()

        // Streak: consecutive days (ending today or yesterday) with a set.
        val daysWithSets = mine.map {
            val c = Calendar.getInstance().apply { timeInMillis = it.startedAtMs }
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            c.timeInMillis
        }.toSet()
        var streak = 0
        var cursor = if (daysWithSets.contains(todayStart)) todayStart else dayStartMs(-1)
        while (daysWithSets.contains(cursor)) {
            streak++
            val c = Calendar.getInstance().apply { timeInMillis = cursor }
            c.add(Calendar.DAY_OF_YEAR, -1)
            cursor = c.timeInMillis
        }

        box.addView(label("📊 Report — ${person.name}", 22f, textMain, bold = true))
        val targetCard = card()
        val pct = if (person.dailyTarget == 0) 0
        else min(100, today * 100 / person.dailyTarget)
        targetCard.addView(label(
            "Aaj ka target: $today / ${person.dailyTarget}  ($pct%)",
            17f, if (pct >= 100) accent else textMain, bold = true))
        targetCard.addView(label(
            if (pct >= 100) "🎉 Target complete! Champion wali baat hai."
            else "Bas ${person.dailyTarget - today} aur — ek set aur kar lo.",
            14f, textDim))
        box.addView(targetCard)

        val stats = card()
        fun statRow(name: String, value: String) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(label(name, 15f, textDim),
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(label(value, 15f, textMain, bold = true))
            row.setPadding(0, dp(4), 0, dp(4))
            stats.addView(row)
        }
        statRow("Today", today.toString())
        statRow("Last 7 days", week.toString())
        statRow("All time", allTime.toString())
        statRow("Best set", best.toString())
        statRow("Streak", "$streak din 🔥")
        statRow("Clean reps", "$cleanTotal ($cleanPct%)")
        statRow("Half reps", halfTotal.toString())
        statRow("Avg form score", "$avgForm/100")
        statRow("Avg tempo", "${String.format(Locale.US, "%.1f", avgRpm)} reps/min")
        statRow("Total sets", mine.size.toString())
        box.addView(stats)

        // Leaderboard (all people)
        if (store.people.size > 1) {
            val board = card()
            board.addView(label("🏆 Leaderboard (all time)", 17f, textMain, bold = true))
            val ranked = store.people.map { p ->
                p to store.sessions.filter { it.personId == p.id }.sumOf { it.totalReps }
            }.sortedByDescending { it.second }
            ranked.forEachIndexed { i, (p, total) ->
                val medal = when (i) { 0 -> "🥇"; 1 -> "🥈"; 2 -> "🥉"; else -> "${i + 1}." }
                board.addView(label("$medal ${p.name} (${p.gender}) — $total push-ups",
                    15f, if (p.id == person.id) accent else textMain))
            }
            box.addView(board)
        }

        // 14-day chart
        val chartCard = card()
        chartCard.addView(label("📈 Last 14 days", 17f, textMain, bold = true))
        val dayFmt = SimpleDateFormat("EEE", Locale.US)
        val values14 = (13 downTo 0).map { back ->
            val from = dayStartMs(-back); val to = dayStartMs(-back + 1)
            mine.filter { it.startedAtMs in from until to }.sumOf { it.totalReps }
        }
        val labels14 = (13 downTo 0).map { back ->
            if (back % 2 == 0) dayFmt.format(Date(dayStartMs(-back))).take(2) else ""
        }
        chartCard.addView(ChartView(this).apply {
            values = values14; labels = labels14; target = person.dailyTarget
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190)))
        chartCard.addView(label("Peeli line = daily target", 12f, textDim))
        box.addView(chartCard)

        // 8-week trend
        val weekCard = card()
        weekCard.addView(label("📅 Weekly trend (8 weeks)", 17f, textMain, bold = true))
        val values8 = (7 downTo 0).map { back ->
            val from = dayStartMs(-back * 7 - 6); val to = dayStartMs(-back * 7 + 1)
            mine.filter { it.startedAtMs in from until to }.sumOf { it.totalReps }
        }
        weekCard.addView(ChartView(this).apply {
            values = values8
            labels = (7 downTo 0).map { if (it == 0) "Now" else "-${it}w" }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)))
        box.addView(weekCard)

        // Insights
        val insights = card()
        insights.addView(label("🧠 Coach insights", 17f, textMain, bold = true))
        val insightText = when {
            mine.isEmpty() ->
                "Pehla set karo, phir main tumhara pattern samjhaunga — depth, tempo, consistency sab."
            cleanPct < 60 ->
                "Clean reps sirf $cleanPct% hain. Count se zyada depth par dhyaan do — chest floor ke paas, elbows body ke paas."
            avgForm >= 85 ->
                "Form solid hai ($avgForm/100). Ab target badhane ka time hai — People tab me daily target +10 karo."
            streak >= 3 ->
                "$streak din ki streak chal rahi hai. Consistency hi asli progress hai, ek din bhi mat todo."
            halfTotal > cleanTotal / 3 ->
                "Half reps zyada ho rahe hain ($halfTotal). Thak jao to set rok do, aadhe reps aadat bigaadte hain."
            else ->
                "Progress steady hai. Har set me last 2 reps sabse important hote hain — wahi strength banate hain."
        }
        insights.addView(label(insightText, 15f, textMain))
        box.addView(insights)

        val exportBtn = bigButton("📤 Export CSV Report", accent2)
        exportBtn.setOnClickListener { exportCsv(person) }
        box.addView(exportBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
    }

    private fun exportCsv(person: Person) {
        val dir = File(cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "pushup_report_${person.name}.csv")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val sb = StringBuilder()
        sb.append("date,person,total_reps,clean_reps,half_reps,duration_sec,form_score,reps_per_min\n")
        store.sessions.filter { it.personId == person.id }
            .sortedBy { it.startedAtMs }
            .forEach { s ->
                sb.append("${fmt.format(Date(s.startedAtMs))},${s.personName},")
                sb.append("${s.totalReps},${s.cleanReps},${s.halfReps},")
                sb.append("${s.durationSec},${s.formScore},")
                sb.append("${String.format(Locale.US, "%.2f", s.repsPerMin)}\n")
            }
        file.writeText(sb.toString())
        shareFile(file, "text/csv")
    }

    // ---------- History ----------
    private fun buildHistory() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        historyScreen.removeAllViews()
        historyScreen.addView(box)
        box.addView(label("🗂 History", 22f, textMain, bold = true))
        if (store.sessions.isEmpty()) {
            box.addView(label("Abhi koi set save nahi hai. Train tab se pehla set karo!",
                15f, textDim))
            return
        }
        val fmt = SimpleDateFormat("EEE d MMM, h:mm a", Locale.US)
        for (s in store.sessions) {
            val c = card()
            c.addView(label("${s.personName} — ${s.totalReps} push-ups",
                17f, textMain, bold = true))
            c.addView(label(
                "${fmt.format(Date(s.startedAtMs))} • Clean ${s.cleanReps} • " +
                        "Half ${s.halfReps} • Form ${s.formScore}/100 • ${s.durationSec}s" +
                        if (s.recordingPath != null) " • 📹" else "",
                13f, textDim))
            c.setOnClickListener { showSessionDetail(s) }
            box.addView(c)
        }
    }

    private fun showSessionDetail(s: Session) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val fmt = SimpleDateFormat("EEE d MMM yyyy, h:mm a", Locale.US)
        box.addView(label(fmt.format(Date(s.startedAtMs)), 14f, textDim))
        box.addView(label(
            "${s.totalReps} reps • Clean ${s.cleanReps} (${s.cleanPct}%) • " +
                    "Half ${s.halfReps}\nForm ${s.formScore}/100 • ${s.durationSec}s • " +
                    "${String.format(Locale.US, "%.1f", s.repsPerMin)} reps/min",
            15f, textMain))
        val recPath = s.recordingPath
        if (recPath != null && File(recPath).exists()) {
            val video = VideoView(this)
            video.setVideoPath(recPath)
            val controller = MediaController(this)
            controller.setAnchorView(video)
            video.setMediaController(controller)
            box.addView(video, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(300))
                .apply { topMargin = dp(10) })
            video.setOnPreparedListener { it.isLooping = true; video.start() }
        } else {
            box.addView(label("📹 Recording available nahi hai.", 14f, warn)
                .apply { setPadding(0, dp(10), 0, 0) })
        }
        val scroll = ScrollView(this).apply { addView(box) }
        AlertDialog.Builder(this)
            .setTitle("${s.personName} — Set Detail")
            .setView(scroll)
            .setPositiveButton("Band karo", null)
            .setNeutralButton("📤 Share Video") { _, _ ->
                if (recPath != null && File(recPath).exists()) {
                    shareFile(File(recPath), "video/mp4")
                } else Toast.makeText(this, "Recording nahi hai.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("🗑 Delete") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Set delete karein?")
                    .setMessage("Record aur recording dono delete ho jayenge.")
                    .setPositiveButton("Delete") { _, _ ->
                        recPath?.let { File(it).delete() }
                        store.sessions.remove(s)
                        store.save()
                        buildHistory()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            .show()
    }

    // ---------- People ----------
    private fun buildPeople() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        peopleScreen.removeAllViews()
        peopleScreen.addView(box)
        box.addView(label("👥 People", 22f, textMain, bold = true))
        box.addView(label("He / She — jiska set karna hai use select karo.",
            14f, textDim).apply { setPadding(0, 0, 0, dp(12)) })

        for (p in store.people) {
            val isActive = p.id == store.activePerson?.id
            val c = card()
            if (isActive) c.background = rounded(Color.parseColor("#123324"))
            val total = store.sessions.filter { it.personId == p.id }.sumOf { it.totalReps }
            c.addView(label(
                "${if (isActive) "✅ " else ""}${p.name} (${p.gender})",
                18f, textMain, bold = true))
            c.addView(label("Daily target ${p.dailyTarget} • All time $total push-ups",
                14f, textDim))
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(10), 0, 0)
            }
            val selectBtn = bigButton(if (isActive) "Selected" else "Select",
                if (isActive) cardBg else accent,
                if (isActive) textDim else Color.BLACK)
            selectBtn.setOnClickListener {
                store.activePersonId = p.id; store.save()
                refreshHeader(); buildPeople()
            }
            val editBtn = bigButton("✏ Edit", cardBg, textMain)
            editBtn.setOnClickListener { personDialog(p) }
            row.addView(selectBtn, LinearLayout.LayoutParams(0, dp(50), 1f)
                .apply { marginEnd = dp(8) })
            row.addView(editBtn, LinearLayout.LayoutParams(0, dp(50), 1f))
            c.addView(row)
            box.addView(c)
        }

        val addBtn = bigButton("➕ Add Person", accent)
        addBtn.setOnClickListener { personDialog(null) }
        box.addView(addBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
    }

    private fun personDialog(existing: Person?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val nameInput = EditText(this).apply {
            hint = "Name (e.g. Ankit / Priya)"
            setText(existing?.name ?: "")
        }
        val genderSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item, listOf("He", "She"))
            setSelection(if (existing?.gender == "She") 1 else 0)
        }
        val targetInput = EditText(this).apply {
            hint = "Daily target (e.g. 50)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText((existing?.dailyTarget ?: 50).toString())
        }
        box.addView(label("Name", 13f, textDim)); box.addView(nameInput)
        box.addView(label("He / She", 13f, textDim)); box.addView(genderSpinner)
        box.addView(label("Daily target", 13f, textDim)); box.addView(targetInput)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Add Person" else "Edit Person")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val name = nameInput.text.toString().trim()
                val target = targetInput.text.toString().toIntOrNull() ?: 50
                if (name.isEmpty()) {
                    Toast.makeText(this, "Name likho.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (existing == null) {
                    val p = Person(name = name,
                        gender = genderSpinner.selectedItem.toString(),
                        dailyTarget = max(1, target))
                    store.people += p
                    store.activePersonId = p.id
                } else {
                    existing.name = name
                    existing.gender = genderSpinner.selectedItem.toString()
                    existing.dailyTarget = max(1, target)
                }
                store.save(); refreshHeader(); buildPeople()
            }
            .setNegativeButton("Cancel", null)
        if (existing != null && store.people.size > 1) {
            builder.setNeutralButton("🗑 Delete") { _, _ ->
                store.people.remove(existing)
                if (store.activePersonId == existing.id) {
                    store.activePersonId = store.people.firstOrNull()?.id
                }
                store.save(); refreshHeader(); buildPeople()
            }
        }
        builder.show()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { recording?.stop() } catch (e: Exception) { }
        try { poseLandmarker?.close() } catch (e: Exception) { }
        tts?.stop(); tts?.shutdown()
        analysisExecutor.shutdown()
    }
}
