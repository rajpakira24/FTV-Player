package `in`.webstudio.ftvPlayer

import android.R.attr.duration
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.SpannableStringBuilder
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Rational
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GestureDetectorCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.text.bold
import androidx.core.view.ViewCompat
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.R.drawable.*
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory
import com.google.android.exoplayer2.source.TrackGroupArray
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout
import com.google.android.exoplayer2.ui.DefaultTimeBar
import com.google.android.exoplayer2.ui.R.*
import com.google.android.exoplayer2.ui.TimeBar
import com.google.android.exoplayer2.util.MimeTypes
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.webstudio.ftvPlayer.databinding.BoosterBinding
import `in`.webstudio.ftvPlayer.databinding.DetailsViewBinding
import `in`.webstudio.ftvPlayer.databinding.SpeedDialogBinding
import `in`.webstudio.ftvPlayer.databinding.ActivityPlayerBinding
import `in`.webstudio.ftvPlayer.utils.CodecUtils
import `in`.webstudio.ftvPlayer.utils.FirebaseReviewManager
import `in`.webstudio.ftvPlayer.utils.ReviewManager
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Timer
import java.util.TimerTask
import kotlin.math.abs

private const val ACTION_PIP_PLAY_PAUSE = "in.webstudio.ftvPlayer.PIP_PLAY_PAUSE"

class PlayerActivity : AppCompatActivity(), AudioManager.OnAudioFocusChangeListener,
    GestureDetector.OnGestureListener {

    lateinit var binding: ActivityPlayerBinding

    // Add ReviewManager
    private lateinit var reviewManager: ReviewManager
    // Add Firebase manager
    private lateinit var firebaseReviewManager: FirebaseReviewManager

    // Control references
    private lateinit var playPauseBtn: ImageButton
    private lateinit var fullScreenBtn: ImageButton
    private lateinit var videoTitle: TextView
    private lateinit var speedBtn: TextView
    private lateinit var gestureDetectorCompat: GestureDetectorCompat
    private var minSwipeY: Float = 0f

    // Modern UI controls
    private lateinit var expandBtn: ImageButton
    private lateinit var defaultControls: LinearLayout
    private lateinit var expandedControls: LinearLayout
    private lateinit var moreFeaturesDialog: LinearLayout
    private var isControlsExpanded = false
    private var isMoreFeaturesVisible = false

    // NEW: Enhanced Touch Controls
    private var controlsHandler = Handler(Looper.getMainLooper())
    private var hideControlsRunnable: Runnable? = null
    private var abRepeatRunnable: Runnable? = null
    private val CONTROLS_TIMEOUT = 4000L // 4 seconds
    private var isControlsVisible = false

    // Double tap to seek
    private var lastTapTime: Long = 0
    private var tapCount = 0
    private val doubleTapTimeout = 300L
    private val skipDuration = 10000L // 10 seconds

    private lateinit var codecUtils: CodecUtils
    private lateinit var scaleGestureDetector: ScaleGestureDetector
    private var isZooming = false
    private var scaleFactor = 1.0f

    private val REQ_PICK_SUBTITLE = 9201
    private val REQ_PIP_PLAY_PAUSE = 9202

    companion object {
        var audioManager: AudioManager? = null
        private var timer: Timer? = null
        var player: ExoPlayer? = null
        var playerList: ArrayList<Video> = ArrayList()
        var position: Int = -1
        private var repeat: Boolean = false
        private var shuffle: Boolean = false
        private var isMuted: Boolean = false
        private var backgroundAudioMode: Boolean = false
        private var abStartPosition: Long? = null
        private var abEndPosition: Long? = null
        private var isFullscreen: Boolean = false
        private var isLocked: Boolean = false
        private var trackSelector: DefaultTrackSelector? = null
        private var loudnessEnhancer: LoudnessEnhancer? = null
        private var equalizer: Equalizer? = null
        private var bassBoost: BassBoost? = null
        private var virtualizer: Virtualizer? = null
        private var speed: Float = 1.0f
        var pipStatus: Int = 0
        var nowPlayingId: String = ""
        private var brightness: Int = 0
        var volume: Int = 0
        private var isSpeedChecked: Boolean = false
        private var decoderMode: Int = 1

        // NEW: Last played video state management
        var lastPlayedPosition: Long = 0L
        var lastPlayedVideoId: String = ""
        var lastPlayedVideoPath: String = ""
        var lastPlayedVideoTitle: String = ""
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize ReviewManager
        reviewManager = ReviewManager.getInstance(this)
        firebaseReviewManager = FirebaseReviewManager.getInstance(this)
        decoderMode = getSharedPreferences("Player", MODE_PRIVATE).getInt("decoderMode", 1)

        requestWindowFeature(Window.FEATURE_NO_TITLE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setTheme(R.style.playerActivityTheme)
        setContentView(binding.root)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        hideStatusBarCompletely()

        gestureDetectorCompat = GestureDetectorCompat(this, this)
        setupAdvancedGestures()

        //for immersive mode
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        codecUtils = CodecUtils(this)

        try {
            //for handling video file intent (Improved Version)
            if (intent.data?.scheme.contentEquals("content")) {
                playerList = ArrayList()
                position = 0
                val cursor = contentResolver.query(
                    intent.data!!, arrayOf(MediaStore.Video.Media.DATA), null, null,
                    null
                )
                cursor?.let {
                    it.moveToFirst()
                    try {
                        val path =
                            it.getString(it.getColumnIndexOrThrow(MediaStore.Video.Media.DATA))
                        val file = File(path)
                        val video = Video(
                            id = "",
                            title = file.name,
                            duration = 0L,
                            artUri = Uri.fromFile(file),
                            path = path,
                            size = "",
                            folderName = ""
                        )
                        playerList.add(video)
                        cursor.close()
                    } catch (e: Exception) {
                        val tempPath = getPathFromURI(context = this, uri = intent.data!!)
                        val tempFile = File(tempPath)
                        val video = Video(
                            id = "",
                            title = tempFile.name,
                            duration = 0L,
                            artUri = Uri.fromFile(tempFile),
                            path = tempPath,
                            size = "",
                            folderName = ""
                        )
                        playerList.add(video)
                        cursor.close()
                    }
                }
                setupAspectRatio()
                createPlayer()
                initializeBinding()
            } else {
                initializeLayout()
                setupAspectRatio()
                initializeBinding()
            }

            // Register PIP receiver
            registerPipReceiver()

        } catch (e: Exception) {
            Toast.makeText(this, e.toString(), Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("PrivateResource")
    private fun initializeLayout() {
        when (intent.getStringExtra("class")) {
            "AllVideos" -> {
                playerList = ArrayList()
                playerList.addAll(MainActivity.videoList)
                createPlayer()
            }
            "FolderActivity" -> {
                playerList = ArrayList()
                playerList.addAll(FoldersActivity.currentFolderVideos)
                createPlayer()
            }
            "SearchedVideos" -> {
                playerList = ArrayList()
                playerList.addAll(MainActivity.searchList)
                createPlayer()
            }
            "NowPlaying" -> {
                // FIXED: Proper now playing restoration
                restoreNowPlayingVideo()
            }
        }
    }

    // NEW: Restore now playing video with proper state
    private fun restoreNowPlayingVideo() {
        try {
            // Find the video by ID or path
            val videoToRestore = when {
                lastPlayedVideoId.isNotEmpty() -> {
                    MainActivity.videoList.find { it.id == lastPlayedVideoId }
                }
                lastPlayedVideoPath.isNotEmpty() -> {
                    MainActivity.videoList.find { it.path == lastPlayedVideoPath }
                }
                else -> null
            }

            if (videoToRestore != null) {
                // Set up player list with the restored video
                playerList = ArrayList()
                playerList.addAll(MainActivity.videoList)
                position = MainActivity.videoList.indexOf(videoToRestore)

                if (position != -1) {
                    speed = 1.0f
                    createPlayer()

                    // Restore playback position
                    Handler(Looper.getMainLooper()).postDelayed({
                        player?.seekTo(lastPlayedPosition)
                        playVideo()
                    }, 500)

                } else {
                    // If video not found, play first video
                    position = 0
                    createPlayer()
                }
            } else {
                // No valid video found, show error and finish
                Toast.makeText(this, "No video currently playing", Toast.LENGTH_SHORT).show()
                finish()
                return
            }

            playInFullscreen(enable = isFullscreen)
            seekBarFeature()

        } catch (e: Exception) {
            Toast.makeText(this, "Error restoring video: ${e.message}", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    @SuppressLint("SetTextI18n", "SourceLockedOrientationActivity", "PrivateResource")
    private fun initializeBinding() {
        // Initialize control views first
        initializeControlViews()

        // Initialize modern UI elements
        initializeModernControls()

//        // NEW: Initialize enhanced touch controls
//        initializeEnhancedTouchControls()

        // NEW: Initialize enhanced touch controls with status bar fix
        initializeEnhancedTouchControlsWithStatusBarFix()

        // Delay button setup to ensure views are ready
        Handler(Looper.getMainLooper()).postDelayed({
            // Set up all button listeners
            setupButtonListeners()

            // Lock button functionality
            setupLockButton()
        }, 500) // 500ms delay

        // Enhanced controller visibility listener
        binding.playerView.setControllerVisibilityListener { visibility ->
            isControlsVisible = visibility == View.VISIBLE

            when {
                isLocked -> {
                    binding.lockButton.visibility = View.VISIBLE
                    hideStatusBar()
                }
                visibility == View.VISIBLE -> {
                    binding.lockButton.visibility = View.VISIBLE
                    showStatusBar()
                    scheduleControlsHide()
                }
                else -> {
                    binding.lockButton.visibility = View.INVISIBLE
                    hideStatusBar()
                    cancelControlsHide()
                }
            }
        }
    }

//    // NEW: Enhanced Touch Controls Implementation
//    private fun initializeEnhancedTouchControls() {
//        // Initially show controls for 5 seconds
//        showControlsWithTimeout()
//    }

//    private fun showControlsWithTimeout() {
//        binding.playerView.showController()
//        showStatusBar()
//        scheduleControlsHide()
//    }

    private fun scheduleControlsHide() {
        cancelControlsHide()
        hideControlsRunnable = Runnable {
            if (!isLocked && isControlsVisible) {
                binding.playerView.hideController()
                hideStatusBar()
            }
        }
        controlsHandler.postDelayed(hideControlsRunnable!!, CONTROLS_TIMEOUT)
    }

    private fun cancelControlsHide() {
        hideControlsRunnable?.let {
            controlsHandler.removeCallbacks(it)
            hideControlsRunnable = null
        }
    }

    // NEW: Enhanced touch controls with proper status bar handling
    private fun initializeEnhancedTouchControlsWithStatusBarFix() {
        // Setup window insets listener for automatic padding adjustment
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, windowInsets ->
            val statusBarInsets = windowInsets.getInsets(WindowInsetsCompat.Type.statusBars())

            // Apply insets to top controller
            val topController = binding.playerView.findViewById<LinearLayout>(R.id.topController)
            topController?.let {
                val layoutParams = it.layoutParams as ViewGroup.MarginLayoutParams
                layoutParams.topMargin = statusBarInsets.top
                it.layoutParams = layoutParams
            }

            // Apply insets to lock button
            val lockLayoutParams = binding.lockButton.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            lockLayoutParams.topMargin = statusBarInsets.top + 16
            binding.lockButton.layoutParams = lockLayoutParams

            windowInsets
        }

        // Enhanced controller visibility listener
        binding.playerView.setControllerVisibilityListener { visibility ->
            isControlsVisible = visibility == View.VISIBLE

            when {
                isLocked -> {
                    binding.lockButton.visibility = View.VISIBLE
                    hideStatusBarCompletely()
                }
                visibility == View.VISIBLE -> {
                    binding.lockButton.visibility = View.VISIBLE
                    showStatusBarTranslucent()
                    scheduleControlsHide()
                }
                else -> {
                    binding.lockButton.visibility = View.INVISIBLE
                    hideStatusBarCompletely()
                    cancelControlsHide()
                }
            }
        }

        // Initially show controls for 5 seconds
        showControlsWithTimeout()
    }

    // IMPROVED: Translucent status bar that doesn't push content
    private fun showStatusBarTranslucent() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.isAppearanceLightStatusBars = false
        }
    }

    // IMPROVED: Completely hide status bar for fullscreen experience
    private fun hideStatusBarCompletely() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun getStatusBarHeight(): Int {
        var result = 0
        val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resourceId > 0) {
            result = resources.getDimensionPixelSize(resourceId)
        }
        return result
    }

    // UPDATED: Show controls with proper status bar handling
    private fun showControlsWithTimeout() {
        binding.playerView.showController()
        showStatusBarTranslucent() // Use translucent instead of solid
        scheduleControlsHide()
    }

    // UPDATED: Single tap handling with better status bar management
    private fun handleSingleTap() {
        if (isControlsVisible) {
            // Controls are visible - hide them
            binding.playerView.hideController()
            hideStatusBarCompletely()
            cancelControlsHide()
        } else {
            // Controls are hidden - show them with timeout
            showControlsWithTimeout()
        }
    }

    private fun showStatusBar() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        adjustTopControlsPadding(false)
    }

    private fun hideStatusBar() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, binding.root).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // IMPORTANT: Reset top controls padding when status bar is hidden
        adjustTopControlsPadding(false)
    }

    // NEW: Dynamically adjust top controls padding based on status bar visibility
    private fun adjustTopControlsPadding(statusBarVisible: Boolean) {
        try {
            val topController = binding.playerView.findViewById<LinearLayout>(R.id.topController)
            val lockButton = binding.lockButton

            if (statusBarVisible) {
                // Get status bar height
                val statusBarHeight = getStatusBarHeight()

                // Add padding to top controller to avoid overlap
                topController?.setPadding(
                    topController.paddingLeft,
                    statusBarHeight + 16, // 16dp extra padding
                    topController.paddingRight,
                    topController.paddingBottom
                )

                // Adjust lock button position
                val lockLayoutParams = lockButton.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
                lockLayoutParams.topMargin = statusBarHeight + 16
                lockButton.layoutParams = lockLayoutParams

            } else {
                // Reset to original padding
                topController?.setPadding(
                    topController.paddingLeft,
                    16, // Original padding
                    topController.paddingRight,
                    topController.paddingBottom
                )

                // Reset lock button position
                val lockLayoutParams = lockButton.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
                lockLayoutParams.topMargin = 16
                lockButton.layoutParams = lockLayoutParams
            }
        } catch (e: Exception) {
            // Handle gracefully if views not found
        }
    }

    private fun initializeControlViews() {
        try {
            // Wait for the player view to be fully inflated
            Handler(Looper.getMainLooper()).post {
                try {
                    playPauseBtn = binding.playerView.findViewById(R.id.playPauseBtn)
                        ?: throw Exception("playPauseBtn not found")
                    fullScreenBtn = binding.playerView.findViewById(R.id.fullScreenBtn)
                        ?: throw Exception("fullScreenBtn not found")
                    videoTitle = binding.playerView.findViewById(R.id.videoTitle)
                        ?: throw Exception("videoTitle not found")
                    speedBtn = binding.playerView.findViewById(R.id.speedBtn)
                        ?: throw Exception("speedBtn not found")
                    updateVideoTitle()
                    updateDecoderLabel()
                } catch (e: Exception) {
                    // If custom controls not found, create basic functionality
                    setupFallbackControls()
                }
            }
        } catch (e: Exception) {
            setupFallbackControls()
        }
    }

    private fun setupFallbackControls() {
        // Create temporary views as fallback
        playPauseBtn = ImageButton(this)
        fullScreenBtn = ImageButton(this)
        videoTitle = TextView(this)
        speedBtn = TextView(this)

        Toast.makeText(this, "Using fallback controls", Toast.LENGTH_SHORT).show()
    }

    private fun updateVideoTitle() {
        try {
            val title = playerList.getOrNull(position)?.title
                ?: lastPlayedVideoTitle.ifEmpty { getString(R.string.video_name) }
            if (::videoTitle.isInitialized) {
                videoTitle.text = title
                videoTitle.isSelected = true
            } else {
                binding.playerView.findViewById<TextView>(R.id.videoTitle)?.let {
                    videoTitle = it
                    it.text = title
                    it.isSelected = true
                }
            }
        } catch (_: Exception) {}
    }

    private fun updateDecoderLabel() {
        val label = when (decoderMode) {
            0 -> "HW"
            1 -> "HW+"
            else -> "SW"
        }
        safefindViewById<TextView>(R.id.hwPlusLabel)?.text = label
    }

    private fun showDecoderDialog() {
        val options = arrayOf("HW decoder", "HW+ decoder", "SW decoder")
        MaterialAlertDialogBuilder(this)
            .setTitle("Select decoder")
            .setSingleChoiceItems(options, decoderMode) { dialog, which ->
                decoderMode = which
                getSharedPreferences("Player", MODE_PRIVATE).edit()
                    .putInt("decoderMode", decoderMode)
                    .apply()
                updateDecoderLabel()
                Toast.makeText(this, "${options[which]} selected", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .show()
    }

    private fun initializeModernControls() {
        try {
            // Wait for the player view to be fully inflated
            Handler(Looper.getMainLooper()).post {
                try {
                    expandBtn = binding.playerView.findViewById(R.id.expandBtn)
                        ?: throw Exception("expandBtn not found")
                    defaultControls = binding.playerView.findViewById(R.id.defaultControls)
                        ?: throw Exception("defaultControls not found")
                    expandedControls = binding.playerView.findViewById(R.id.expandedControls)
                        ?: throw Exception("expandedControls not found")
                    moreFeaturesDialog = binding.playerView.findViewById(R.id.moreFeaturesDialog)
                        ?: throw Exception("moreFeaturesDialog not found")
                } catch (e: Exception) {
                    setupFallbackModernControls()
                }
            }
        } catch (e: Exception) {
            setupFallbackModernControls()
        }
    }

    private fun setupFallbackModernControls() {
        // Create temporary views as fallback
        expandBtn = ImageButton(this)
        defaultControls = LinearLayout(this)
        expandedControls = LinearLayout(this)
        moreFeaturesDialog = LinearLayout(this)

        // Set default states
        isControlsExpanded = false
        isMoreFeaturesVisible = false
    }

    private fun setupButtonListeners() {
        try {
            // Basic controls
            safefindViewById<ImageButton>(R.id.backBtn)?.setOnClickListener { finish() }
            safefindViewById<TextView>(R.id.hwPlusLabel)?.setOnClickListener { showDecoderDialog() }
            updateDecoderLabel()

            // Check if playPauseBtn is initialized before using it
            if (::playPauseBtn.isInitialized) {
                playPauseBtn.setOnClickListener {
                    player?.let {
                        if (it.isPlaying) pauseVideo() else playVideo()
                    } ?: playVideo()
                }
            }

            // Navigation
            safefindViewById<ImageButton>(R.id.nextBtn)?.setOnClickListener { nextPrevVideo() }
            safefindViewById<ImageButton>(R.id.prevBtn)?.setOnClickListener { nextPrevVideo(isNext = false) }

            // Expand/Collapse functionality
            if (::expandBtn.isInitialized) {
                expandBtn.setOnClickListener { toggleControlsExpansion() }
            }

            // Top row controls
            safefindViewById<ImageButton>(R.id.subtitlesBtn)?.setOnClickListener { showSubtitlesDialog() }
            safefindViewById<ImageButton>(R.id.audioTrackBtn)?.setOnClickListener { showAudioTrackDialog() }
            safefindViewById<ImageButton>(R.id.moreFeaturesBtn)?.setOnClickListener { toggleMoreFeatures() }

            // Secondary controls (default)
            safefindViewById<ImageButton>(R.id.audioBoosterBtn)?.setOnClickListener {
                pulseQuickAction(it as View)
                showAudioBoosterDialog()
            }
            safefindViewById<ImageButton>(R.id.sleepTimerBtn)?.setOnClickListener { showSleepTimerDialog() }

            if (::speedBtn.isInitialized) {
                speedBtn.setOnClickListener {
                    pulseQuickAction(speedBtn)
                    showSpeedDialog()
                }
            }

            val repeatBtn = safefindViewById<ImageButton>(R.id.repeatBtn)
            repeatBtn?.setOnClickListener { toggleRepeat(repeatBtn) }

            // Secondary controls (expandable)
            safefindViewById<ImageButton>(R.id.equalizerBtn)?.setOnClickListener {
                pulseQuickAction(it as View)
                showEqualizerDialog()
            }
            safefindViewById<ImageButton>(R.id.orientationBtn)?.setOnClickListener {
                pulseQuickAction(it as View)
                toggleOrientation()
            }

            // FIXED: Enhanced Screenshot Function
            safefindViewById<ImageButton>(R.id.screenshotBtn)?.setOnClickListener {
                pulseQuickAction(it as View)
                takeEnhancedScreenshot()
            }

            // Bottom controls
            if (::fullScreenBtn.isInitialized) {
                fullScreenBtn.setOnClickListener { toggleFullscreen() }
            }
            safefindViewById<ImageButton>(R.id.pipModeBtn)?.setOnClickListener { enterPictureInPictureMode() }

            // More features dialog buttons
            safefindViewById<ImageButton>(R.id.favouriteBtn)?.setOnClickListener { addToFavourites() }
            safefindViewById<ImageButton>(R.id.infoBtn)?.setOnClickListener { showVideoInfo() }
            safefindViewById<ImageButton>(R.id.shareBtn)?.setOnClickListener { shareVideo() }
            safefindViewById<ImageButton>(R.id.smartEnhanceBtn)?.setOnClickListener { applySmartEnhance() }
            safefindViewById<ImageButton>(R.id.shuffleBtn)?.setOnClickListener { toggleShuffle() }
            safefindViewById<ImageButton>(R.id.muteBtn)?.setOnClickListener { toggleMute() }
            safefindViewById<ImageButton>(R.id.backgroundPlayBtn)?.setOnClickListener { startBackgroundAudioPlayback() }
            safefindViewById<ImageButton>(R.id.abRepeatBtn)?.setOnClickListener { toggleAbRepeatPoint() }
        } catch (e: Exception) {
            Toast.makeText(this, "Some controls may not be available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupLockButton() {
        binding.lockButton.setOnClickListener {
            if (!isLocked) {
                isLocked = true
                binding.playerView.hideController()
                binding.playerView.useController = false
                binding.lockButton.setImageResource(R.drawable.close_lock_icon)
                hideStatusBar()
                cancelControlsHide()
            } else {
                isLocked = false
                binding.playerView.useController = true
                binding.playerView.showController()
                binding.lockButton.setImageResource(R.drawable.lock_open_icon)
                showControlsWithTimeout()
            }
        }
    }

    private fun <T : View?> safefindViewById(id: Int): T? {
        return try {
            binding.playerView.findViewById<T>(id)
        } catch (e: Exception) {
            null
        }
    }

    // Double Tap to Seek Feature
    private fun handleDoubleTap(x: Float) {
        player?.let { player ->
            val screenWidth = binding.playerView.width
            val isLeftSide = x < screenWidth / 2

            if (isLeftSide) {
                // Seek backward 10 seconds
                val currentPosition = player.currentPosition
                val newPosition = (currentPosition - skipDuration).coerceAtLeast(0)
                player.seekTo(newPosition)
                showSeekFeedback(false)
            } else {
                // Seek forward 10 seconds
                val currentPosition = player.currentPosition
                val duration = player.duration
                val newPosition = (currentPosition + skipDuration).coerceAtMost(duration)
                player.seekTo(newPosition)
                showSeekFeedback(true)
            }
        }
    }

    private fun showSeekFeedback(isForward: Boolean) {
        val gestureHint = binding.playerView.findViewById<TextView>(R.id.gestureHint)
        gestureHint?.let {
            it.text = if (isForward) "⏭ +10s" else "⏮ -10s"
            it.visibility = View.VISIBLE
            it.alpha = 0f
            it.animate()
                .alpha(1f)
                .setDuration(200)
                .withEndAction {
                    Handler(Looper.getMainLooper()).postDelayed({
                        it.animate()
                            .alpha(0f)
                            .setDuration(300)
                            .withEndAction { it.visibility = View.GONE }
                            .start()
                    }, 800)
                }
                .start()
        }
    }

    // Modern UI Controls Functions
    private fun toggleControlsExpansion() {
        isControlsExpanded = !isControlsExpanded

        if (isControlsExpanded) {
            expandedControls.visibility = View.VISIBLE
            expandBtn.rotation = 0f // Arrow pointing left

            // Animate in expanded controls
            expandedControls.alpha = 0f
            expandedControls.animate()
                .alpha(1f)
                .setDuration(300)
                .start()
        } else {
            expandBtn.rotation = 180f // Arrow pointing right

            // Animate out expanded controls
            expandedControls.animate()
                .alpha(0f)
                .setDuration(300)
                .withEndAction {
                    expandedControls.visibility = View.GONE
                }
                .start()
        }
    }

    private fun toggleMoreFeatures() {
        isMoreFeaturesVisible = !isMoreFeaturesVisible

        if (isMoreFeaturesVisible) {
            moreFeaturesDialog.visibility = View.VISIBLE
            moreFeaturesDialog.alpha = 0f
            moreFeaturesDialog.animate()
                .alpha(1f)
                .setDuration(300)
                .start()
        } else {
            moreFeaturesDialog.animate()
                .alpha(0f)
                .setDuration(300)
                .withEndAction {
                    moreFeaturesDialog.visibility = View.GONE
                }
                .start()
        }
    }

    private fun toggleRepeat(repeatBtn: ImageButton) {
        repeat = !repeat
        player?.let {
            if (repeat) {
                it.repeatMode = Player.REPEAT_MODE_ONE
                repeatBtn.setImageResource(exo_controls_repeat_all)
            } else {
                it.repeatMode = Player.REPEAT_MODE_OFF
                repeatBtn.setImageResource(exo_controls_repeat_off)
            }
        }
        setQuickActionActive(repeatBtn, repeat)
    }

    private fun toggleShuffle() {
        shuffle = !shuffle
        safefindViewById<ImageButton>(R.id.shuffleBtn)?.let { setQuickActionActive(it, shuffle) }
        Toast.makeText(this, if (shuffle) "Shuffle on" else "Shuffle off", Toast.LENGTH_SHORT).show()
    }

    private fun toggleMute() {
        isMuted = !isMuted
        player?.volume = if (isMuted) 0f else 1f
        safefindViewById<ImageButton>(R.id.muteBtn)?.let { setQuickActionActive(it, isMuted) }
        Toast.makeText(this, if (isMuted) "Muted" else "Sound on", Toast.LENGTH_SHORT).show()
    }

    private fun startBackgroundAudioPlayback() {
        backgroundAudioMode = true
        player?.let {
            if (!it.isPlaying) playVideo()
        }
        val serviceIntent = Intent(this, PlaybackService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            startService(serviceIntent)
        }
        safefindViewById<ImageButton>(R.id.backgroundPlayBtn)?.let { setQuickActionActive(it, true) }
        Toast.makeText(this, "Background play enabled", Toast.LENGTH_SHORT).show()
        moveTaskToBack(true)
    }

    private fun toggleAbRepeatPoint() {
        val current = player?.currentPosition ?: return
        when {
            abStartPosition == null -> {
                abStartPosition = current
                abEndPosition = null
                safefindViewById<ImageButton>(R.id.abRepeatBtn)?.let { setQuickActionActive(it, true) }
                Toast.makeText(this, "A point set", Toast.LENGTH_SHORT).show()
            }
            abEndPosition == null && current > (abStartPosition ?: 0L) + 1000L -> {
                abEndPosition = current
                safefindViewById<ImageButton>(R.id.abRepeatBtn)?.let { setQuickActionActive(it, true) }
                Toast.makeText(this, "B point set", Toast.LENGTH_SHORT).show()
            }
            else -> {
                abStartPosition = null
                abEndPosition = null
                safefindViewById<ImageButton>(R.id.abRepeatBtn)?.let { setQuickActionActive(it, false) }
                Toast.makeText(this, "A-B repeat off", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setQuickActionActive(view: View, active: Boolean) {
        view.setBackgroundResource(
            if (active) R.drawable.player_active_button_bg else R.drawable.player_flat_button_bg
        )
        view.alpha = 1f
    }

    private fun pulseQuickAction(view: View?) {
        view ?: return
        setQuickActionActive(view, true)
        view.postDelayed({ setQuickActionActive(view, false) }, 900)
    }

    private fun startAbRepeatMonitor() {
        if (abRepeatRunnable != null) return
        abRepeatRunnable = object : Runnable {
            override fun run() {
                val start = abStartPosition
                val end = abEndPosition
                val exo = player
                if (start != null && end != null && exo != null && exo.currentPosition >= end) {
                    exo.seekTo(start)
                }
                controlsHandler.postDelayed(this, 250)
            }
        }
        controlsHandler.post(abRepeatRunnable!!)
    }

    private fun stopAbRepeatMonitor() {
        abRepeatRunnable?.let { controlsHandler.removeCallbacks(it) }
        abRepeatRunnable = null
    }

    private fun toggleOrientation() {
        requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT)
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT

        // Record feature usage
        reviewManager.recordPositiveInteraction("orientation_change")
    }

    private fun toggleFullscreen() {
        if (isFullscreen) {
            isFullscreen = false
            playInFullscreen(enable = false)
        } else {
            isFullscreen = true
            playInFullscreen(enable = true)
        }

        // Record feature usage
        reviewManager.recordPositiveInteraction("fullscreen_toggle")
        firebaseReviewManager.logCustomEvent("advanced_feature_used", mapOf(
            "feature_name" to "fullscreen_toggle",
            "video_duration" to (player?.duration ?: 0L),
            "current_position" to (player?.currentPosition ?: 0L)
        ))
    }

    // FIXED: Enhanced Screenshot Implementation
    private fun takeEnhancedScreenshot() {
        try {
            // Method 1: Using MediaMetadataRetriever for current frame
            takeScreenshotUsingRetriever()
        } catch (e: Exception) {
            // Fallback method
            Toast.makeText(this, "Screenshot failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }

        // Record feature usage
        reviewManager.recordPositiveInteraction("screenshot")
    }

    private fun takeScreenshotUsingRetriever() {
        try {
            val retriever = MediaMetadataRetriever()
            val currentPosition = player?.currentPosition ?: 0L

            // Set data source
            if (playerList.isNotEmpty() && position >= 0) {
                val videoPath = playerList[position].path
                retriever.setDataSource(videoPath)

                // Get frame at current position (microseconds)
                val frameAtTime = retriever.getFrameAtTime(
                    currentPosition * 1000, // Convert to microseconds
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )

                frameAtTime?.let { bitmap ->
                    saveScreenshotToGallery(bitmap)
                } ?: run {
                    Toast.makeText(this, "Could not capture frame", Toast.LENGTH_SHORT).show()
                }

                retriever.release()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Screenshot error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveScreenshotToGallery(bitmap: Bitmap) {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "Screenshot_$timestamp.jpg"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                // Use MediaStore API for Android 10+
                val contentValues = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/FTV Player")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }

                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                uri?.let { imageUri ->
                    contentResolver.openOutputStream(imageUri)?.use { outputStream ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
                    }

                    // Clear pending flag
                    contentValues.clear()
                    contentValues.put(MediaStore.Images.Media.IS_PENDING, 0)
                    contentResolver.update(imageUri, contentValues, null, null)

                    Toast.makeText(this, "Screenshot saved to Pictures/FTV Player", Toast.LENGTH_LONG).show()
                }
            } else {
                // Legacy method for older Android versions
                val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val ftvDir = File(picturesDir, "FTV Player")
                if (!ftvDir.exists()) {
                    ftvDir.mkdirs()
                }

                val file = File(ftvDir, fileName)
                val outputStream = FileOutputStream(file)
                bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
                outputStream.close()

                // Notify gallery
                val mediaScanIntent = Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE)
                mediaScanIntent.data = Uri.fromFile(file)
                sendBroadcast(mediaScanIntent)

                Toast.makeText(this, "Screenshot saved to Pictures/FTV Player", Toast.LENGTH_LONG).show()
            }

        } catch (e: Exception) {
            Toast.makeText(this, "Failed to save screenshot: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // Dialog Functions
    private fun showSpeedDialog() {
        pauseVideo()
        val customDialog = LayoutInflater.from(this).inflate(R.layout.speed_dialog, binding.root, false)
        val bindingSD = SpeedDialogBinding.bind(customDialog)
        val dialog = MaterialAlertDialogBuilder(this).setView(customDialog)
            .setOnCancelListener { playVideo() }
            .setBackground(ColorDrawable(0x803700B3.toInt()))
            .create()
        dialog.show()

        bindingSD.speedText.text = "${DecimalFormat("#.##").format(speed)}X"

        bindingSD.minusBtn.setOnClickListener {
            changeSpeed(isIncrement = false)
            bindingSD.speedText.text = "${DecimalFormat("#.##").format(speed)}X"
        }

        bindingSD.plusBtn.setOnClickListener {
            changeSpeed(isIncrement = true)
            bindingSD.speedText.text = "${DecimalFormat("#.##").format(speed)}X"
        }

        bindingSD.speedCheckBox.isChecked = isSpeedChecked
        bindingSD.speedCheckBox.setOnCheckedChangeListener { _, isChecked ->
            isSpeedChecked = isChecked
        }

        dialog.setOnDismissListener {
            speedBtn.text = "${DecimalFormat("#.#").format(speed)}X"
            playVideo()
        }

        // Record feature usage with additional context
        reviewManager.recordPositiveInteraction("speed_control")
        firebaseReviewManager.logCustomEvent("advanced_feature_used", mapOf(
            "feature_name" to "speed_control",
            "video_duration" to (player?.duration ?: 0L),
            "current_position" to (player?.currentPosition ?: 0L)
        ))
    }

    private data class TrackEntry(
        val rendererIndex: Int,
        val groupIndex: Int,
        val trackIndex: Int,
        val label: String
    )

    private fun enumerateTracks(trackType: Int): List<TrackEntry> {
        val info = trackSelector?.currentMappedTrackInfo ?: return emptyList()
        val out = mutableListOf<TrackEntry>()
        for (renderer in 0 until info.rendererCount) {
            if (info.getRendererType(renderer) != trackType) continue
            val groups = info.getTrackGroups(renderer)
            for (g in 0 until groups.length) {
                val group = groups[g]
                for (t in 0 until group.length) {
                    val fmt = group.getFormat(t)
                    val lang = fmt.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
                        ?.let { java.util.Locale(it).displayLanguage } ?: "Unknown"
                    val extra = when (trackType) {
                        C.TRACK_TYPE_AUDIO -> {
                            val br = if (fmt.bitrate > 0) "${fmt.bitrate / 1000}kbps" else ""
                            val ch = if (fmt.channelCount > 0) "${fmt.channelCount}ch" else ""
                            listOf(br, ch).filter { it.isNotEmpty() }.joinToString(" • ")
                        }
                        C.TRACK_TYPE_TEXT -> fmt.label ?: ""
                        else -> ""
                    }
                    val label = if (extra.isNotEmpty()) "$lang • $extra" else lang
                    out.add(TrackEntry(renderer, g, t, label))
                }
            }
        }
        return out
    }

    private fun selectTrack(entry: TrackEntry, trackType: Int) {
        val ts = trackSelector ?: return
        val info = ts.currentMappedTrackInfo ?: return
        val groups = info.getTrackGroups(entry.rendererIndex)
        val override = DefaultTrackSelector.SelectionOverride(entry.groupIndex, entry.trackIndex)
        ts.setParameters(
            ts.buildUponParameters()
                .setRendererDisabled(entry.rendererIndex, false)
                .setSelectionOverride(entry.rendererIndex, groups, override)
        )
    }

    private fun disableTrackType(trackType: Int) {
        val ts = trackSelector ?: return
        val info = ts.currentMappedTrackInfo ?: return
        for (renderer in 0 until info.rendererCount) {
            if (info.getRendererType(renderer) == trackType) {
                ts.setParameters(
                    ts.buildUponParameters()
                        .clearSelectionOverrides(renderer)
                        .setRendererDisabled(renderer, true)
                )
            }
        }
    }

    private fun showAudioTrackDialog() {
        val entries = enumerateTracks(C.TRACK_TYPE_AUDIO)
        if (entries.isEmpty()) {
            Toast.makeText(this, "No audio tracks available", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = entries.map { it.label }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Select Audio Track")
            .setItems(labels) { dialog, which ->
                selectTrack(entries[which], C.TRACK_TYPE_AUDIO)
                Toast.makeText(this, "Audio: ${entries[which].label}", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            .show()

        reviewManager.recordPositiveInteraction("audio_track_switch")
        firebaseReviewManager.logCustomEvent("advanced_feature_used", mapOf(
            "feature_name" to "audio_track_switch",
            "video_duration" to (player?.duration ?: 0L),
            "current_position" to (player?.currentPosition ?: 0L)
        ))
    }

    private fun showSubtitlesDialog() {
        val entries = enumerateTracks(C.TRACK_TYPE_TEXT)
        val labels = mutableListOf("Off")
        labels.addAll(entries.map { it.label })
        labels.add("Load external subtitle…")

        MaterialAlertDialogBuilder(this)
            .setTitle("Select Subtitles")
            .setItems(labels.toTypedArray()) { dialog, which ->
                when {
                    which == 0 -> disableTrackType(C.TRACK_TYPE_TEXT)
                    which == labels.lastIndex -> pickExternalSubtitle()
                    else -> selectTrack(entries[which - 1], C.TRACK_TYPE_TEXT)
                }
                dialog.dismiss()
            }
            .show()

        reviewManager.recordPositiveInteraction("subtitle_dialog")
    }

    private fun pickExternalSubtitle() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(intent, REQ_PICK_SUBTITLE)
        } catch (e: Exception) {
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyExternalSubtitle(uri: Uri) {
        val pos = position
        if (pos < 0 || pos >= playerList.size) return
        val mimeType = when {
            uri.toString().endsWith(".vtt", true) -> MimeTypes.TEXT_VTT
            uri.toString().endsWith(".ssa", true) || uri.toString().endsWith(".ass", true) -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        val subtitle = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mimeType)
            .setLanguage("en")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(playerList[pos].artUri)
            .setSubtitleConfigurations(listOf(subtitle))
            .build()
        val resumeAt = player?.currentPosition ?: 0L
        player?.setMediaItem(mediaItem)
        player?.prepare()
        player?.seekTo(resumeAt)
        playVideo()
        Toast.makeText(this, "External subtitle loaded", Toast.LENGTH_SHORT).show()
    }

    private fun showAudioBoosterDialog() {
        pauseVideo()
        val customDialog = LayoutInflater.from(this).inflate(R.layout.booster, binding.root, false)
        val bindingB = BoosterBinding.bind(customDialog)
        val dialog = MaterialAlertDialogBuilder(this).setView(customDialog)
            .setOnCancelListener { playVideo() }
            .setBackground(ColorDrawable(0x803700B3.toInt()))
            .create()
        dialog.show()

        bindingB.verticalBar.progress = ((loudnessEnhancer!!.targetGain / 100).toInt())
        bindingB.progressText.text = "Audio Boost\n${(loudnessEnhancer!!.targetGain / 100).toInt()}"

        bindingB.verticalBar.setOnProgressChangeListener { progress ->
            loudnessEnhancer?.setTargetGain(progress * 100)
            bindingB.progressText.text = "Audio Boost\n$progress"
        }

        dialog.setOnDismissListener { playVideo() }

        // Record feature usage with additional context
        reviewManager.recordPositiveInteraction("audio_boost")
        firebaseReviewManager.logCustomEvent("advanced_feature_used", mapOf(
            "feature_name" to "audio_boost",
            "video_duration" to (player?.duration ?: 0L),
            "current_position" to (player?.currentPosition ?: 0L)
        ))
    }

    private fun showSleepTimerDialog() {
        val timerOptions = arrayOf("Off", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "1 hour")

        MaterialAlertDialogBuilder(this)
            .setTitle("Sleep Timer")
            .setItems(timerOptions) { dialog, which ->
                when (which) {
                    0 -> {
                        timer?.cancel()
                        timer = null
                        Toast.makeText(this, "Sleep timer disabled", Toast.LENGTH_SHORT).show()
                    }
                    1 -> setSleepTimer(5 * 60 * 1000L)
                    2 -> setSleepTimer(10 * 60 * 1000L)
                    3 -> setSleepTimer(15 * 60 * 1000L)
                    4 -> setSleepTimer(30 * 60 * 1000L)
                    5 -> setSleepTimer(60 * 60 * 1000L)
                }
                dialog.dismiss()
            }
            .show()

        // Record feature usage
        reviewManager.recordPositiveInteraction("sleep_timer")
        firebaseReviewManager.logCustomEvent("advanced_feature_used", mapOf(
            "feature_name" to "sleep_timer",
            "video_duration" to (player?.duration ?: 0L),
            "current_position" to (player?.currentPosition ?: 0L)
        ))
    }

    private fun showEqualizerDialog() {
        val eq = equalizer
        if (eq == null) {
            Toast.makeText(this, "Equalizer unavailable on this device", Toast.LENGTH_SHORT).show()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.equalizer_dialog, binding.root, false)
        val enableSwitch = view.findViewById<com.google.android.material.switchmaterial.SwitchMaterial>(R.id.eqEnableSwitch)
        val presetSpinner = view.findViewById<android.widget.Spinner>(R.id.eqPresetSpinner)
        val bandsContainer = view.findViewById<LinearLayout>(R.id.eqBandsContainer)

        enableSwitch.isChecked = eq.enabled
        enableSwitch.setOnCheckedChangeListener { _, checked -> eq.enabled = checked }

        val presets = (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }.toMutableList()
        presets.add(0, "Custom")
        presetSpinner.adapter = android.widget.ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, presets
        )

        val minLevel = eq.bandLevelRange[0].toInt()
        val maxLevel = eq.bandLevelRange[1].toInt()
        val bandSeekBars = mutableListOf<SeekBar>()

        for (band in 0 until eq.numberOfBands.toInt()) {
            val bandShort = band.toShort()
            val centerHz = eq.getCenterFreq(bandShort) / 1000
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                setPadding(0, 6, 0, 6)
            }
            val label = TextView(this).apply {
                text = "${centerHz}Hz"
                setTextColor(Color.rgb(32, 33, 36))
                layoutParams = LinearLayout.LayoutParams(180, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            val seek = SeekBar(this).apply {
                max = maxLevel - minLevel
                progress = eq.getBandLevel(bandShort).toInt() - minLevel
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (fromUser) {
                            eq.setBandLevel(bandShort, (progress + minLevel).toShort())
                            // Snap preset to "Custom"
                            if (presetSpinner.selectedItemPosition != 0) presetSpinner.setSelection(0)
                        }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                    override fun onStopTrackingTouch(sb: SeekBar?) = Unit
                })
            }
            row.addView(label)
            row.addView(seek)
            bandsContainer.addView(row)
            bandSeekBars.add(seek)
        }

        presetSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (pos == 0) return // Custom
                try {
                    eq.usePreset((pos - 1).toShort())
                    bandSeekBars.forEachIndexed { idx, sb ->
                        sb.progress = eq.getBandLevel(idx.toShort()).toInt() - minLevel
                    }
                } catch (_: Exception) {}
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Equalizer")
            .setView(view)
            .setPositiveButton("Done", null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.rgb(32, 33, 36))

        reviewManager.recordPositiveInteraction("equalizer")
        firebaseReviewManager.logCustomEvent("advanced_feature_used", mapOf(
            "feature_name" to "equalizer",
            "video_duration" to (player?.duration ?: 0L),
            "current_position" to (player?.currentPosition ?: 0L)
        ))
    }

    // More Features Functions
    private fun addToFavourites() {
        Toast.makeText(this, "Added to favourites!", Toast.LENGTH_SHORT).show()
        toggleMoreFeatures()
    }

    private fun showVideoInfo() {
        val customDialogIF = LayoutInflater.from(this).inflate(R.layout.details_view, binding.root, false)
        val bindingIF = DetailsViewBinding.bind(customDialogIF)
        val dialogIF = MaterialAlertDialogBuilder(this).setView(customDialogIF)
            .setCancelable(false)
            .setPositiveButton("Ok") { self, _ -> self.dismiss() }
            .create()
        dialogIF.show()

        val infoText = SpannableStringBuilder().bold { append("VIDEO DETAILS\n\nName: ") }
            .append(playerList[position].title)
            .bold { append("\n\nDuration: ") }
            .append(DateUtils.formatElapsedTime(playerList[position].duration / 1000))
            .bold { append("\n\nFile Size: ") }.append(
                Formatter.formatShortFileSize(this, playerList[position].size.toLong())
            )
            .bold { append("\n\nLocation: ") }.append(playerList[position].path)

        bindingIF.detailTV.text = infoText
        dialogIF.getButton(AlertDialog.BUTTON_POSITIVE).setBackgroundColor(
            MaterialColors.getColor(this, R.attr.themeColor, Color.RED)
        )

        toggleMoreFeatures()
    }

    private fun shareVideo() {
        try {
            val path = playerList[position].path
            if (path.isNullOrEmpty()) {
                Toast.makeText(this, "No file to share", Toast.LENGTH_SHORT).show()
                return
            }
            val file = File(path)
            val shareUri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "video/*"
                putExtra(Intent.EXTRA_STREAM, shareUri)
                flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                clipData = android.content.ClipData.newRawUri("video", shareUri)
            }
            ContextCompat.startActivity(
                this,
                Intent.createChooser(shareIntent, "Share Video"),
                null
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to share: ${e.message}", Toast.LENGTH_SHORT).show()
        }
        toggleMoreFeatures()
    }

    // Add these methods to your PlayerActivity.kt

    // UPDATED: Smart Enhance button click handler
    private fun applySmartEnhance() {
        try {
            if (playerList.isNotEmpty() && position >= 0) {
                val currentVideo = playerList[position]
                showSmartEnhanceDialog(currentVideo)
            } else {
                Toast.makeText(this, "No video loaded", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Smart Enhancement error: ${e.message}", Toast.LENGTH_SHORT).show()
        }

        toggleMoreFeatures()
    }

    // NEW: Show Smart Enhance Dialog using the custom layout
    private fun showSmartEnhanceDialog(video: Video) {
        pauseVideo() // Pause during enhancement setup

        // Inflate the custom layout
        val customDialog = LayoutInflater.from(this).inflate(R.layout.smart_enhance_dialog, binding.root, false)

        // Create dialog
        val dialog = MaterialAlertDialogBuilder(this)
            .setView(customDialog)
            .setTitle("🌟 Smart Enhancement")
            .setPositiveButton("Apply") { _, _ ->
                applyCustomEnhancement(customDialog, video)
                playVideo()
            }
            .setNegativeButton("Cancel") { _, _ ->
                playVideo()
            }
            .setNeutralButton("Quick Modes") { _, _ ->
                showQuickEnhanceModes(video)
            }
            .setOnCancelListener { playVideo() }
            .setBackground(ColorDrawable(0x803700B3.toInt()))
            .create()

        // Setup the dialog controls
        setupEnhanceDialogControls(customDialog)

        dialog.show()

        // Style dialog buttons
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setBackgroundColor(
            MaterialColors.getColor(this, R.attr.themeColor, Color.RED)
        )
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setBackgroundColor(
            MaterialColors.getColor(this, R.attr.themeColor, Color.RED)
        )
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setBackgroundColor(
            MaterialColors.getColor(this, R.attr.themeColor, Color.RED)
        )
    }

    // NEW: Setup dialog controls and listeners
    private data class EnhancementSettings(
        val contrast: Int = 0,
        val brightness: Int = 0,
        val saturation: Int = 0,
        val audioBoost: Int = 0,
        val bassBoost: Int = 0,
        val surroundSound: Boolean = false
    )

    private fun setupEnhanceDialogControls(dialogView: View) {
        val contrastSeekBar = dialogView.findViewById<SeekBar>(R.id.contrastSeekBar)
        val brightnessSeekBar = dialogView.findViewById<SeekBar>(R.id.brightnessSeekBar)
        val saturationSeekBar = dialogView.findViewById<SeekBar>(R.id.saturationSeekBar)
        val audioBoostSeekBar = dialogView.findViewById<SeekBar>(R.id.audioBoostSeekBar)
        val bassBoostSeekBar = dialogView.findViewById<SeekBar>(R.id.bassBoostSeekBar)

        val contrastValue = dialogView.findViewById<TextView>(R.id.contrastValue)
        val brightnessValue = dialogView.findViewById<TextView>(R.id.brightnessValue)
        val saturationValue = dialogView.findViewById<TextView>(R.id.saturationValue)
        val audioBoostValue = dialogView.findViewById<TextView>(R.id.audioBoostValue)
        val bassBoostValue = dialogView.findViewById<TextView>(R.id.bassBoostValue)

        val surroundSoundCheckBox = dialogView.findViewById<CheckBox>(R.id.surroundSoundCheckBox)

        val resetBtn = dialogView.findViewById<Button>(R.id.resetBtn)
        val cinemaBtn = dialogView.findViewById<Button>(R.id.cinemaBtn)
        val vividBtn = dialogView.findViewById<Button>(R.id.vivid)

        // Pre-populate from saved settings for the current video
        val saved = loadEnhancementSettings(playerList.getOrNull(position)?.id ?: "")
        contrastSeekBar.progress = saved.contrast + 10
        brightnessSeekBar.progress = saved.brightness + 10
        saturationSeekBar.progress = saved.saturation + 10
        audioBoostSeekBar.progress = saved.audioBoost
        bassBoostSeekBar.progress = saved.bassBoost
        surroundSoundCheckBox.isChecked = saved.surroundSound
        contrastValue.text = saved.contrast.toString()
        brightnessValue.text = saved.brightness.toString()
        saturationValue.text = saved.saturation.toString()
        audioBoostValue.text = saved.audioBoost.toString()
        bassBoostValue.text = saved.bassBoost.toString()

        fun signedListener(label: TextView): SeekBar.OnSeekBarChangeListener =
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    label.text = (progress - 10).toString()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            }

        contrastSeekBar.setOnSeekBarChangeListener(signedListener(contrastValue))
        brightnessSeekBar.setOnSeekBarChangeListener(signedListener(brightnessValue))
        saturationSeekBar.setOnSeekBarChangeListener(signedListener(saturationValue))

        audioBoostSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                audioBoostValue.text = progress.toString()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        bassBoostSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                bassBoostValue.text = progress.toString()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        resetBtn.setOnClickListener {
            contrastSeekBar.progress = 10
            brightnessSeekBar.progress = 10
            saturationSeekBar.progress = 10
            audioBoostSeekBar.progress = 0
            bassBoostSeekBar.progress = 0
            surroundSoundCheckBox.isChecked = false
        }
        cinemaBtn.setOnClickListener {
            contrastSeekBar.progress = 13
            brightnessSeekBar.progress = 11
            saturationSeekBar.progress = 12
            audioBoostSeekBar.progress = 5
            bassBoostSeekBar.progress = 3
            surroundSoundCheckBox.isChecked = true
        }
        vividBtn.setOnClickListener {
            contrastSeekBar.progress = 15
            brightnessSeekBar.progress = 12
            saturationSeekBar.progress = 17
            audioBoostSeekBar.progress = 8
            bassBoostSeekBar.progress = 6
            surroundSoundCheckBox.isChecked = true
        }
    }

    private fun applyCustomEnhancement(dialogView: View, video: Video) {
        try {
            val settings = EnhancementSettings(
                contrast = dialogView.findViewById<SeekBar>(R.id.contrastSeekBar).progress - 10,
                brightness = dialogView.findViewById<SeekBar>(R.id.brightnessSeekBar).progress - 10,
                saturation = dialogView.findViewById<SeekBar>(R.id.saturationSeekBar).progress - 10,
                audioBoost = dialogView.findViewById<SeekBar>(R.id.audioBoostSeekBar).progress,
                bassBoost = dialogView.findViewById<SeekBar>(R.id.bassBoostSeekBar).progress,
                surroundSound = dialogView.findViewById<CheckBox>(R.id.surroundSoundCheckBox).isChecked
            )
            applyEnhancementSettings(settings)
            saveEnhancementSettings(video.id, settings)
        } catch (e: Exception) {
            Toast.makeText(this, "Enhancement error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyEnhancementSettings(settings: EnhancementSettings) {
        // Audio
        try {
            loudnessEnhancer?.setTargetGain(settings.audioBoost * 100)
        } catch (_: Exception) {}
        try {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) bb.setStrength((settings.bassBoost * 100).toShort())
            }
        } catch (_: Exception) {}
        try {
            virtualizer?.let { v ->
                if (v.strengthSupported) {
                    v.enabled = settings.surroundSound
                    if (settings.surroundSound) v.setStrength(1000)
                }
            }
        } catch (_: Exception) {}

        // Video color (API 31+)
        applyColorMatrixToPlayer(settings)
    }

    @Suppress("DEPRECATION")
    private fun applyColorMatrixToPlayer(settings: EnhancementSettings) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            if (settings.contrast != 0 || settings.brightness != 0 || settings.saturation != 0) {
                Toast.makeText(
                    this,
                    "Video color enhancement requires Android 12+",
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }
        try {
            val contrast = 1f + settings.contrast / 20f
            val brightness = settings.brightness * 12.75f // -10..+10 → -127.5..+127.5
            val saturation = 1f + settings.saturation / 10f

            val cm = android.graphics.ColorMatrix().apply {
                setSaturation(saturation)
                postConcat(
                    android.graphics.ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, brightness,
                            0f, contrast, 0f, 0f, brightness,
                            0f, 0f, contrast, 0f, brightness,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            val filter = android.graphics.ColorMatrixColorFilter(cm)
            binding.playerView.setRenderEffect(
                android.graphics.RenderEffect.createColorFilterEffect(filter)
            )
        } catch (e: Exception) {
            Toast.makeText(this, "Color filter unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showQuickEnhanceModes(video: Video) {
        val options = arrayOf(
            "🎬 Movie Mode",
            "⚽ Sports Mode",
            "🎵 Music Video Mode",
            "🎨 Animation Mode",
            "🤖 Auto Enhance"
        )

        MaterialAlertDialogBuilder(this)
            .setTitle("🚀 Quick Enhancement")
            .setItems(options) { dialog, which ->
                val preset = when (which) {
                    0 -> EnhancementSettings(contrast = 3, brightness = 1, saturation = 2, audioBoost = 5, bassBoost = 3, surroundSound = true)
                    1 -> EnhancementSettings(contrast = 5, brightness = 2, saturation = 1, audioBoost = 3, bassBoost = 1, surroundSound = false)
                    2 -> EnhancementSettings(contrast = 2, brightness = 0, saturation = 5, audioBoost = 8, bassBoost = 6, surroundSound = true)
                    3 -> EnhancementSettings(contrast = 4, brightness = 1, saturation = 7, audioBoost = 4, bassBoost = 2, surroundSound = false)
                    else -> {
                        val fileSize = video.size.toLongOrNull() ?: 0L
                        val auto = when {
                            fileSize < 50 * 1024 * 1024 -> 6
                            fileSize > 500 * 1024 * 1024 -> 2
                            else -> 4
                        }
                        EnhancementSettings(audioBoost = auto)
                    }
                }
                applyEnhancementSettings(preset)
                saveEnhancementSettings(video.id, preset)
                dialog.dismiss()
                playVideo()
            }
            .setNegativeButton("Cancel") { _, _ -> playVideo() }
            .show()
    }

    private fun saveEnhancementSettings(videoId: String, s: EnhancementSettings) {
        try {
            val prefs = getSharedPreferences("enhancement_settings", MODE_PRIVATE)
            with(prefs.edit()) {
                putInt("${videoId}_contrast", s.contrast)
                putInt("${videoId}_brightness", s.brightness)
                putInt("${videoId}_saturation", s.saturation)
                putInt("${videoId}_audioBoost", s.audioBoost)
                putInt("${videoId}_bassBoost", s.bassBoost)
                putBoolean("${videoId}_surroundSound", s.surroundSound)
                apply()
            }
        } catch (_: Exception) {}
    }

    private fun loadEnhancementSettings(videoId: String): EnhancementSettings {
        if (videoId.isEmpty()) return EnhancementSettings()
        return try {
            val p = getSharedPreferences("enhancement_settings", MODE_PRIVATE)
            EnhancementSettings(
                contrast = p.getInt("${videoId}_contrast", 0),
                brightness = p.getInt("${videoId}_brightness", 0),
                saturation = p.getInt("${videoId}_saturation", 0),
                audioBoost = p.getInt("${videoId}_audioBoost", 0),
                bassBoost = p.getInt("${videoId}_bassBoost", 0),
                surroundSound = p.getBoolean("${videoId}_surroundSound", false)
            )
        } catch (_: Exception) { EnhancementSettings() }
    }

    private fun setSleepTimer(milliseconds: Long) {
        timer?.cancel()
        timer = Timer()
        timer?.schedule(object : TimerTask() {
            override fun run() {
                runOnUiThread {
                    pauseVideo()
                    finish()
                }
            }
        }, milliseconds)

        val minutes = milliseconds / (60 * 1000)
        Toast.makeText(this, "Sleep timer set for $minutes minutes", Toast.LENGTH_SHORT).show()
    }

    @Deprecated("Deprecated in Java")
    override fun enterPictureInPictureMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (checkSystemPermissionPip(context = this, 3739)) {
                enterPictureInPictureMode(buildPipParams())
                reviewManager.recordPositiveInteraction("pip_mode")
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        try {
            builder.setActions(listOf(buildPipPlayPauseAction()))
        } catch (_: Exception) {}
        return builder.build()
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipPlayPauseAction(): android.app.RemoteAction {
        val isPlaying = player?.isPlaying == true
        val icon = android.graphics.drawable.Icon.createWithResource(
            this,
            if (isPlaying) R.drawable.pause_icon else R.drawable.play_icon
        )
        val title = if (isPlaying) "Pause" else "Play"
        val intent = Intent(ACTION_PIP_PLAY_PAUSE).setPackage(packageName)
        val pendingIntent = android.app.PendingIntent.getBroadcast(
            this,
            REQ_PIP_PLAY_PAUSE,
            intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        return android.app.RemoteAction(icon, title, title, pendingIntent)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun refreshPipActions() {
        try {
            setPictureInPictureParams(buildPipParams())
        } catch (_: Exception) {}
    }

    private fun createPlayer() {
        try {
            player?.release()
        } catch (e: Exception) {}

        if (!isSpeedChecked) speed = 1.0f

        trackSelector = DefaultTrackSelector(this).apply {
            setParameters(
                buildUponParameters()
                    .setPreferredAudioLanguage("en")
                    .setPreferredTextLanguage("en")
                    .setSelectUndeterminedTextLanguage(true)
                    .setRendererDisabled(C.TRACK_TYPE_VIDEO, false)
                    .setRendererDisabled(C.TRACK_TYPE_AUDIO, false)
            )
        }

        player = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector!!)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this)
                    .setLiveTargetOffsetMs(5000)
            )
            .build()
        player?.volume = if (isMuted) 0f else 1f

        updateVideoTitle()

        // Safely set speed text
        try {
            if (::speedBtn.isInitialized) {
                speedBtn.text = "${DecimalFormat("#.#").format(speed)}X"
            }
        } catch (e: Exception) {
            // Handle gracefully
        }

        doubleTapEnable()

        // Set up media source with codec support
        val mediaSource = codecUtils.buildMediaSource(playerList[position].artUri)
        player?.let {
            it.setMediaSource(mediaSource)
            it.setPlaybackSpeed(speed)
            it.prepare()
        }
        playVideo()

        player?.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                super.onPlaybackStateChanged(playbackState)
                if (playbackState == Player.STATE_ENDED) {

                    // Record successful video completion
                    reviewManager.recordSuccessfulVideoPlayback()

                    // Log custom Firebase event for video completion
                    firebaseReviewManager.logCustomEvent("video_completed_with_details", mapOf(
                        "video_duration_ms" to duration,
                        "video_title" to (playerList.getOrNull(position)?.title ?: "unknown"),
                        "playback_quality" to "hd", // You can track this if available
                        "completion_rate" to 100 // Since it completed
                    ))

                    nextPrevVideo()
                }
            }

            override fun onPositionDiscontinuity(reason: Int) {
                super.onPositionDiscontinuity(reason)
                val start = abStartPosition
                val end = abEndPosition
                val current = player?.currentPosition ?: return
                if (start != null && end != null && current >= end) {
                    player?.seekTo(start)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                super.onIsPlayingChanged(isPlaying)
                updatePlayPauseButton(isPlaying)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode) {
                    refreshPipActions()
                }

                // Record positive interaction when video starts playing successfully
                if (isPlaying) {
                    reviewManager.recordPositiveInteraction("video_play")
                }
            }
        })

        playInFullscreen(enable = isFullscreen)

        try {
            player?.audioSessionId?.let { sessionId ->
                loudnessEnhancer?.release()
                loudnessEnhancer = LoudnessEnhancer(sessionId).apply { enabled = true }

                equalizer?.release()
                equalizer = Equalizer(0, sessionId).apply { enabled = true }

                bassBoost?.release()
                bassBoost = try {
                    BassBoost(0, sessionId).apply { enabled = true }
                } catch (_: Exception) { null }

                virtualizer?.release()
                virtualizer = try {
                    Virtualizer(0, sessionId).apply { enabled = true }
                } catch (_: Exception) { null }
            }
        } catch (e: Exception) {
            // Handle gracefully if audio enhancement not available
        }

        // NEW: Save current playing video state
        nowPlayingId = playerList[position].id
        lastPlayedVideoId = playerList[position].id
        lastPlayedVideoPath = playerList[position].path
        lastPlayedVideoTitle = playerList[position].title

        // Re-apply any saved per-video enhancement settings
        applyEnhancementSettings(loadEnhancementSettings(playerList[position].id))

        seekBarFeature()

        // Set repeat button state
        val repeatBtn = safefindViewById<ImageButton>(R.id.repeatBtn)
        player?.let {
            if (repeat) {
                it.repeatMode = Player.REPEAT_MODE_ONE
                repeatBtn?.setImageResource(exo_controls_repeat_all)
            } else {
                it.repeatMode = Player.REPEAT_MODE_OFF
                repeatBtn?.setImageResource(exo_controls_repeat_off)
            }
        }
    }

    private fun playVideo() {
        try {
            if (::playPauseBtn.isInitialized) {
                playPauseBtn.setImageResource(R.drawable.pause_icon)
            }
            player?.play()
            startAbRepeatMonitor()
        } catch (e: Exception) {
            Toast.makeText(this, "Error playing video", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pauseVideo() {
        try {
            if (::playPauseBtn.isInitialized) {
                playPauseBtn.setImageResource(R.drawable.play_icon)
            }
            player?.pause()
            // Save current position when pausing
            lastPlayedPosition = player?.currentPosition ?: 0L
            stopAbRepeatMonitor()
        } catch (e: Exception) {
            Toast.makeText(this, "Error pausing video", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updatePlayPauseButton(isPlaying: Boolean) {
        try {
            if (::playPauseBtn.isInitialized) {
                if (isPlaying) {
                    playPauseBtn.setImageResource(R.drawable.pause_icon)
                } else {
                    playPauseBtn.setImageResource(R.drawable.play_icon)
                }

                // Simple scale animation
                playPauseBtn.animate()
                    .scaleX(0.9f)
                    .scaleY(0.9f)
                    .setDuration(100)
                    .withEndAction {
                        playPauseBtn.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .setDuration(200)
                            .start()
                    }
                    .start()
            }
        } catch (e: Exception) {
            // Handle gracefully
        }
    }

    private fun nextPrevVideo(isNext: Boolean = true) {
        if (isNext) setPosition()
        else setPosition(isIncrement = false)
        createPlayer()
    }

    private fun setPosition(isIncrement: Boolean = true) {
        if (!repeat) {
            if (shuffle && playerList.size > 1) {
                var next = position
                while (next == position) next = (0 until playerList.size).random()
                position = next
            } else if (isIncrement) {
                if (playerList.size - 1 == position)
                    position = 0
                else ++position
            } else {
                if (position == 0)
                    position = playerList.size - 1
                else --position
            }
        }
    }

    private fun playInFullscreen(enable: Boolean) {
        try {
            if (enable) {
                binding.playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FILL
                player?.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                if (::fullScreenBtn.isInitialized) {
                    fullScreenBtn.setImageResource(R.drawable.fullscreen_exit_icon)
                }
            } else {
                binding.playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                player?.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                if (::fullScreenBtn.isInitialized) {
                    fullScreenBtn.setImageResource(R.drawable.fullscreen_icon)
                }
            }
        } catch (e: Exception) {
            // Handle gracefully
        }
    }

    private fun changeSpeed(isIncrement: Boolean) {
        if (isIncrement) {
            if (speed <= 2.9f) {
                speed += 0.10f
            }
        } else {
            if (speed > 0.20f) {
                speed -= 0.10f
            }
        }
        player?.setPlaybackSpeed(speed)
    }

    // Unified touch handler: double-tap seek + single-tap controls toggle +
    // pinch-zoom + vertical swipe (brightness/volume via gestureDetectorCompat.onScroll).
    @SuppressLint("ClickableViewAccessibility")
    private fun doubleTapEnable() {
        binding.playerView.player = player
        binding.playerView.setOnTouchListener { _, motionEvent ->
            if (!isLocked) {
                // Pinch-zoom always gets a chance to consume the event.
                if (::scaleGestureDetector.isInitialized) {
                    scaleGestureDetector.onTouchEvent(motionEvent)
                }

                if (!isZooming) {
                    val currentTime = System.currentTimeMillis()

                    when (motionEvent.action) {
                        MotionEvent.ACTION_DOWN -> {
                            if (currentTime - lastTapTime < doubleTapTimeout) {
                                tapCount++
                                if (tapCount == 2) {
                                    handleDoubleTap(motionEvent.x)
                                    tapCount = 0
                                    return@setOnTouchListener true
                                }
                            } else {
                                tapCount = 1
                            }
                            lastTapTime = currentTime

                            Handler(Looper.getMainLooper()).postDelayed({
                                if (tapCount == 1) {
                                    handleSingleTap()
                                    tapCount = 0
                                }
                            }, doubleTapTimeout)
                        }

                        MotionEvent.ACTION_UP -> {
                            binding.brightnessIcon.visibility = View.GONE
                            binding.volumeIcon.visibility = View.GONE
                        }
                    }

                    // Vertical swipes → brightness/volume via onScroll
                    gestureDetectorCompat.onTouchEvent(motionEvent)
                }
            }
            return@setOnTouchListener true
        }
    }

//    // NEW: Improved single tap handling
//    private fun handleSingleTap() {
//        if (isControlsVisible) {
//            // Controls are visible - hide them
//            binding.playerView.hideController()
//            hideStatusBar()
//            cancelControlsHide()
//        } else {
//            // Controls are hidden - show them with timeout
//            showControlsWithTimeout()
//        }
//    }

    private fun seekBarFeature() {
        try {
            val timeBar = binding.playerView.findViewById<DefaultTimeBar>(id.exo_progress)
            timeBar?.addListener(object : TimeBar.OnScrubListener {
                override fun onScrubStart(timeBar: TimeBar, position: Long) {
                    pauseVideo()
                    cancelControlsHide() // Don't hide controls while scrubbing
                }

                override fun onScrubMove(timeBar: TimeBar, position: Long) {
                    player!!.seekTo(position)
                    lastPlayedPosition = position // Update last position
                }

                override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
                    playVideo()
                    scheduleControlsHide() // Resume auto-hide after scrubbing
                }
            })
        } catch (e: Exception) {
            // Handle gracefully if timeBar not found
        }
    }

    // Permission check for PiP mode
    private fun checkSystemPermissionPip(context: Context, op: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            appOpsManager.checkOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, android.os.Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        } else false
    }

    // Gesture override methods
    override fun onDown(p0: MotionEvent): Boolean {
        minSwipeY = 0f
        return false
    }

    override fun onShowPress(p0: MotionEvent) = Unit
    override fun onSingleTapUp(p0: MotionEvent): Boolean = false
    override fun onLongPress(p0: MotionEvent) = Unit
    override fun onFling(e1: MotionEvent?, p0: MotionEvent, p2: Float, p3: Float): Boolean = false

    override fun onScroll(
        e1: MotionEvent?,
        event: MotionEvent,
        distanceX: Float,
        distanceY: Float
    ): Boolean {
        minSwipeY += distanceY

        val sWidth = Resources.getSystem().displayMetrics.widthPixels
        val sHeight = Resources.getSystem().displayMetrics.heightPixels

        val border = 100 * Resources.getSystem().displayMetrics.density.toInt()
        if (event.x < border || event.y < border || event.x > sWidth - border || event.y > sHeight - border)
            return false

        if (abs(distanceX) < abs(distanceY) && abs(minSwipeY) > 50) {
            // Show controls while adjusting
            if (!isControlsVisible) {
                binding.playerView.showController()
                showStatusBar()
            }
            cancelControlsHide() // Don't auto-hide while gesturing

            if (event.x < sWidth / 2) {
                //brightness
                binding.brightnessIcon.visibility = View.VISIBLE
                binding.volumeIcon.visibility = View.GONE
                val increase = distanceY > 0
                val newValue = if (increase) brightness + 1 else brightness - 1
                if (newValue in 0..30) brightness = newValue
                binding.brightnessIcon.text = brightness.toString()
                setScreenBrightness(brightness)
            } else {
                //volume
                binding.brightnessIcon.visibility = View.GONE
                binding.volumeIcon.visibility = View.VISIBLE
                val maxVolume = audioManager!!.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val increase = distanceY > 0
                val newValue = if (increase) volume + 1 else volume - 1
                if (newValue in 0..maxVolume) volume = newValue
                binding.volumeIcon.text = volume.toString()
                audioManager!!.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0)
            }
            minSwipeY = 0f

            // Schedule hide after gesture
            Handler(Looper.getMainLooper()).postDelayed({
                scheduleControlsHide()
            }, 1000)
        }

        return true
    }

    fun setScreenBrightness(value: Int) {
        val d = 1.0f / 30
        val lp = this.window.attributes
        lp.screenBrightness = d * value
        this.window.attributes = lp
    }

    private fun getPathFromURI(context: Context, uri: Uri): String {
        var filePath = ""
        val docId = DocumentsContract.getDocumentId(uri)
        val split = docId.split(':')
        val type = split[0]

        return if ("primary".equals(type, ignoreCase = true)) {
            "${Environment.getExternalStorageDirectory()}/${split[1]}"
        } else {
            val external = context.externalMediaDirs
            if (external.size > 1) {
                filePath = external[1].absolutePath
                filePath = filePath.substring(0, filePath.indexOf("Android")) + split[1]
            }
            filePath
        }
    }

    private fun setupAspectRatio() {
        if (playerList.isEmpty() || position < 0 || position >= playerList.size) return

        val videoUri = if (playerList[position].artUri != null) {
            playerList[position].artUri
        } else {
            Uri.parse(playerList[position].path)
        }

        val (width, height) = codecUtils.getVideoAspectRatio(videoUri)
        val ratio = width.toFloat() / height.toFloat()

        when {
            ratio <= CodecUtils.PORTRAIT_RATIO -> {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                binding.playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            ratio >= CodecUtils.LANDSCAPE_RATIO -> {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                binding.playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
            else -> {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
                binding.playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        }
    }

    private fun setupAdvancedGestures() {
        scaleGestureDetector = ScaleGestureDetector(this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    if (!isLocked) {
                        scaleFactor *= detector.scaleFactor
                        scaleFactor = scaleFactor.coerceIn(0.5f, 3.0f)
                        binding.playerView.scaleX = scaleFactor
                        binding.playerView.scaleY = scaleFactor
                        isZooming = true
                    }
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    isZooming = false
                }
            })
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)

        if (isInPictureInPictureMode) {
            // Entering PIP mode
            binding.playerView.hideController()
            binding.lockButton.visibility = View.GONE
            cancelControlsHide()

            // Hide system UI completely
            hideStatusBar()

        } else {
            // Exiting PIP mode
            binding.lockButton.visibility = View.VISIBLE
            showControlsWithTimeout()

            // Handle pip status for restart if needed
            if (pipStatus != 0) {
                finish()
                val intent = Intent(this, PlayerActivity::class.java)
                when (pipStatus) {
                    1 -> intent.putExtra("class", "FolderActivity")
                    2 -> intent.putExtra("class", "SearchedVideos")
                    3 -> intent.putExtra("class", "AllVideos")
                }
                startActivity(intent)
            }
        }
    }

    // Add broadcast receiver for PIP actions
    private val pipActionsReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_PLAY_PAUSE -> {
                    player?.let {
                        if (it.isPlaying) pauseVideo() else playVideo()
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        refreshPipActions()
                    }
                }
            }
        }
    }

    // Register broadcast receiver in onCreate
    private fun registerPipReceiver() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val filter = android.content.IntentFilter()
            filter.addAction(ACTION_PIP_PLAY_PAUSE)
            registerReceiver(pipActionsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }
    }

    // Unregister in onDestroy
    private fun unregisterPipReceiver() {
        try {
            unregisterReceiver(pipActionsReceiver)
        } catch (e: Exception) {
            // Handle gracefully
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        // Check for review opportunity when user finishes watching
        // Only if they watched for a reasonable duration (30+ seconds)
        if (player != null && player!!.currentPosition > 30000) {
            reviewManager.checkAndShowReviewIfAppropriate(this)
        }

        // Save current state before destroying
        player?.let {
            lastPlayedPosition = it.currentPosition
        }

        if (backgroundAudioMode && player?.isPlaying == true) {
            cancelControlsHide()
            stopAbRepeatMonitor()
            unregisterPipReceiver()
            return
        }

        try {
            player?.release()
            loudnessEnhancer?.release()
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            loudnessEnhancer = null
            equalizer = null
            bassBoost = null
            virtualizer = null
        } catch (e: Exception) {
            // Handle gracefully
        }

        audioManager?.abandonAudioFocus(this)
        timer?.cancel()
        cancelControlsHide()
        stopAbRepeatMonitor()

        // Unregister PIP receiver
        unregisterPipReceiver()
    }

    override fun onPause() {
        super.onPause()
        // Save position when app goes to background
        player?.let {
            lastPlayedPosition = it.currentPosition
        }
    }

    override fun onAudioFocusChange(focusChange: Int) {
        if (focusChange <= 0) pauseVideo()
    }

    override fun onResume() {
        super.onResume()
        if (audioManager == null) audioManager =
            getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager!!.requestAudioFocus(
            this,
            AudioManager.STREAM_MUSIC,
            AudioManager.AUDIOFOCUS_GAIN
        )
        if (brightness != 0) setScreenBrightness(brightness)

        // Show controls for 5 seconds when resuming
        if (!isLocked) {
            showControlsWithTimeout()
        }
    }

    // Hide more features dialog when touching outside
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (isMoreFeaturesVisible && event?.action == MotionEvent.ACTION_DOWN) {
            toggleMoreFeatures()
        }
        return super.onTouchEvent(event)
    }

    // Handle back button press
    @Deprecated("This method has been deprecated in favor of using the\n      {@link OnBackPressedDispatcher} via {@link #getOnBackPressedDispatcher()}.\n      The OnBackPressedDispatcher controls how back button events are dispatched\n      to one or more {@link OnBackPressedCallback} objects.")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        when {
            isMoreFeaturesVisible -> toggleMoreFeatures()
            isControlsExpanded -> toggleControlsExpansion()
            else -> super.onBackPressed()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_SUBTITLE && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                try {
                    contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}
                applyExternalSubtitle(uri)
            }
        }
    }
}
