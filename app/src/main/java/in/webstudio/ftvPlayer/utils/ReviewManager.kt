// File: app/src/main/java/in/webstudio/ftvPlayer/utils/ReviewManager.kt
// Update your existing ReviewManager.kt with Firebase integration

package `in`.webstudio.ftvPlayer.utils

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import `in`.webstudio.ftvPlayer.R
import java.text.SimpleDateFormat
import java.util.*

class ReviewManager private constructor(private val context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
    private val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    private val currentVersionName = packageInfo.versionName ?: "1.0.0"
    private val currentVersionCode = packageInfo.versionCode

    // Add Firebase integration
    private val firebaseReviewManager = FirebaseReviewManager.getInstance(context)

    companion object {
        @Volatile
        private var INSTANCE: ReviewManager? = null

        fun getInstance(context: Context): ReviewManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ReviewManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        // Tracking constants (now using Remote Config values as backup)
        private const val KEY_STAR_RATING_GIVEN = "review_star_given"
        private const val KEY_LAST_PROMPTED = "review_last_prompted"
        private const val KEY_DONT_ASK_AGAIN = "review_dont_ask_again"
        private const val KEY_VIDEOS_WATCHED = "videos_watched_successfully"
        private const val KEY_APP_USAGE_DAYS = "app_usage_days"
        private const val KEY_FEATURES_USED = "features_used"
        private const val KEY_LAST_POSITIVE_INTERACTION = "last_positive_interaction"
        private const val KEY_NEGATIVE_FEEDBACK_COUNT = "negative_feedback_count"
        private const val KEY_INSTALL_DATE = "app_install_date"

        // Default values (overridden by Remote Config)
        private const val DEFAULT_MIN_VIDEOS_WATCHED = 3
        private const val DEFAULT_MIN_USAGE_DAYS = 2
        private const val DEFAULT_MIN_FEATURES_USED = 2
        private const val DEFAULT_COOLDOWN_PERIOD_DAYS = 30
        private const val DEFAULT_MIN_HOURS_SINCE_INSTALL = 24
    }

    init {
        // Set install date if not already set
        if (prefs.getLong(KEY_INSTALL_DATE, 0) == 0L) {
            prefs.edit().putLong(KEY_INSTALL_DATE, System.currentTimeMillis()).apply()
        }

        // Sync any pending offline data
        firebaseReviewManager.syncPendingData()
    }

    // ==================== PUBLIC TRACKING METHODS ====================

    fun recordSuccessfulVideoPlayback() {
        val currentCount = prefs.getInt(KEY_VIDEOS_WATCHED, 0)
        prefs.edit().putInt(KEY_VIDEOS_WATCHED, currentCount + 1).apply()
        recordPositiveInteraction("video_playback")

        // Track in Firebase
        firebaseReviewManager.trackVideoCompleted(0) // Duration can be passed if available

        // Update analytics every 5 videos
        if (currentCount % 5 == 0) {
            updateFirebaseAnalytics()
        }
    }

    fun recordPositiveInteraction(featureType: String) {
        // Update last positive interaction time
        prefs.edit().putLong(KEY_LAST_POSITIVE_INTERACTION, System.currentTimeMillis()).apply()

        // Track feature usage
        val featuresUsed = prefs.getStringSet(KEY_FEATURES_USED, mutableSetOf()) ?: mutableSetOf()
        featuresUsed.add(featureType)
        prefs.edit().putStringSet(KEY_FEATURES_USED, featuresUsed).apply()

        // Update usage days
        updateUsageDays()

        // Track in Firebase
        firebaseReviewManager.trackFeatureUsed(featureType)
    }

    private fun updateUsageDays() {
        val installDate = prefs.getLong(KEY_INSTALL_DATE, System.currentTimeMillis())
        val daysSinceInstall = ((System.currentTimeMillis() - installDate) / (24 * 60 * 60 * 1000)).toInt()
        prefs.edit().putInt(KEY_APP_USAGE_DAYS, daysSinceInstall).apply()
    }

    // ==================== REVIEW LOGIC WITH FIREBASE ====================

    fun checkAndShowReviewIfAppropriate(activity: Activity) {
        // Check if review system is enabled via Remote Config
        if (!firebaseReviewManager.isReviewSystemEnabled()) {
            return
        }

        if (!shouldShowReview()) return

        // Determine which type of review to show
        when {
            !hasGivenStarRating() -> showStarRatingDialog(activity)
            !hasGivenVersionFeedback() -> showVersionFeedbackDialog(activity)
        }
    }

    private fun shouldShowReview(): Boolean {
        // Check if user opted out
        if (prefs.getBoolean(KEY_DONT_ASK_AGAIN, false)) return false

        // Check cooldown period (use Remote Config value)
        val lastPrompted = prefs.getLong(KEY_LAST_PROMPTED, 0)
        val cooldownDays = firebaseReviewManager.getCooldownDays()
        val daysSinceLastPrompt = (System.currentTimeMillis() - lastPrompted) / (24 * 60 * 60 * 1000)
        if (daysSinceLastPrompt < cooldownDays) return false

        // Check minimum time since install
        val installDate = prefs.getLong(KEY_INSTALL_DATE, System.currentTimeMillis())
        val hoursSinceInstall = (System.currentTimeMillis() - installDate) / (60 * 60 * 1000)
        if (hoursSinceInstall < DEFAULT_MIN_HOURS_SINCE_INSTALL) return false

        // Check engagement thresholds (use Remote Config values)
        val videosWatched = prefs.getInt(KEY_VIDEOS_WATCHED, 0)
        val usageDays = prefs.getInt(KEY_APP_USAGE_DAYS, 0)
        val featuresUsed = prefs.getStringSet(KEY_FEATURES_USED, emptySet())?.size ?: 0

        val minVideos = firebaseReviewManager.getMinVideosWatched()
        val minDays = firebaseReviewManager.getMinUsageDays()

        return videosWatched >= minVideos &&
                usageDays >= minDays &&
                featuresUsed >= DEFAULT_MIN_FEATURES_USED
    }

    private fun hasGivenStarRating(): Boolean {
        return prefs.getBoolean(KEY_STAR_RATING_GIVEN, false)
    }

    private fun hasGivenVersionFeedback(): Boolean {
        return prefs.getBoolean(getVersionFeedbackKey(currentVersionName), false)
    }

    private fun getVersionFeedbackKey(versionName: String) = "review_version_feedback_$versionName"

    // ==================== STAR RATING DIALOG WITH FIREBASE ====================

    private fun showStarRatingDialog(activity: Activity) {
        // Track that review prompt was shown
        val triggerReason = determineTriggerReason()
        firebaseReviewManager.trackReviewPromptShown("star_rating", triggerReason)

        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_star_rating, null)

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(dialogView)
            .setCancelable(false)
            .create()

        // Apply theme colors
        applyThemeToStarRatingDialog(dialogView, activity)

        // Setup star rating functionality
        setupStarRating(dialogView, activity, dialog)

        // Update last prompted time
        prefs.edit().putLong(KEY_LAST_PROMPTED, System.currentTimeMillis()).apply()

        // Add delay from Remote Config
        val delaySeconds = firebaseReviewManager.getReviewPromptDelaySeconds()
        Handler(Looper.getMainLooper()).postDelayed({
            if (!activity.isFinishing) {
                dialog.show()
            }
        }, delaySeconds * 1000L)
    }

    private fun determineTriggerReason(): String {
        val videosWatched = prefs.getInt(KEY_VIDEOS_WATCHED, 0)
        val usageDays = prefs.getInt(KEY_APP_USAGE_DAYS, 0)
        val featuresUsed = prefs.getStringSet(KEY_FEATURES_USED, emptySet())?.size ?: 0

        val minVideos = firebaseReviewManager.getMinVideosWatched()
        val minDays = firebaseReviewManager.getMinUsageDays()

        return when {
            videosWatched >= minVideos -> "video_completion"
            usageDays >= minDays -> "usage_duration"
            featuresUsed >= DEFAULT_MIN_FEATURES_USED -> "feature_engagement"
            else -> "mixed_criteria"
        }
    }

    private fun setupStarRating(dialogView: View, activity: Activity, dialog: AlertDialog) {
        val star1 = dialogView.findViewById<ImageView>(R.id.star1)
        val star2 = dialogView.findViewById<ImageView>(R.id.star2)
        val star3 = dialogView.findViewById<ImageView>(R.id.star3)
        val star4 = dialogView.findViewById<ImageView>(R.id.star4)
        val star5 = dialogView.findViewById<ImageView>(R.id.star5)
        val stars = listOf(star1, star2, star3, star4, star5)

        val ratingFeedbackText = dialogView.findViewById<TextView>(R.id.ratingFeedbackText)
        val buttonContainer = dialogView.findViewById<LinearLayout>(R.id.buttonContainer)
        val ratePlayStoreBtn = dialogView.findViewById<MaterialButton>(R.id.ratePlayStoreBtn)
        val sendFeedbackBtn = dialogView.findViewById<MaterialButton>(R.id.sendFeedbackBtn)
        val maybeLaterBtn = dialogView.findViewById<MaterialButton>(R.id.maybeLaterBtn)
        val dontAskBtn = dialogView.findViewById<MaterialButton>(R.id.dontAskBtn)
        val titleText = dialogView.findViewById<TextView>(R.id.titleText)
        val subtitleText = dialogView.findViewById<TextView>(R.id.subtitleText)
        val animationContainer = dialogView.findViewById<FrameLayout>(R.id.animationContainer)

        var selectedRating = 0

        stars.forEachIndexed { index, star ->
            star.setOnClickListener {
                selectedRating = index + 1
                updateStarDisplay(stars, selectedRating)
                handleStarSelection(
                    selectedRating,
                    ratingFeedbackText,
                    buttonContainer,
                    ratePlayStoreBtn,
                    sendFeedbackBtn,
                    titleText,
                    subtitleText,
                    animationContainer,
                    activity,
                    dialog
                )
            }
        }

        // Secondary buttons with Firebase tracking
        maybeLaterBtn.setOnClickListener {
            firebaseReviewManager.trackReviewSkipped("star_rating", "maybe_later")
            dialog.dismiss()
        }
        dontAskBtn.setOnClickListener {
            prefs.edit().putBoolean(KEY_DONT_ASK_AGAIN, true).apply()
            firebaseReviewManager.trackUserOptedOut("dont_ask_again")
            dialog.dismiss()
        }
    }

    private fun handleStarSelection(
        rating: Int,
        ratingFeedbackText: TextView,
        buttonContainer: LinearLayout,
        ratePlayStoreBtn: MaterialButton,
        sendFeedbackBtn: MaterialButton,
        titleText: TextView,
        subtitleText: TextView,
        animationContainer: FrameLayout,
        activity: Activity,
        dialog: AlertDialog
    ) {
        updateRatingFeedbackText(ratingFeedbackText, rating)

        buttonContainer.visibility = View.VISIBLE
        buttonContainer.alpha = 0f
        buttonContainer.animate()
            .alpha(1f)
            .setDuration(300)
            .start()

        when {
            rating >= 4 -> {
                // Positive rating - show Play Store button
                ratePlayStoreBtn.visibility = View.VISIBLE
                sendFeedbackBtn.visibility = View.GONE

                ratePlayStoreBtn.setOnClickListener {
                    markStarRatingGiven()

                    // Track Firebase analytics
                    firebaseReviewManager.trackStarRatingSubmitted(rating, true)

                    showThankYouAnimation(titleText, subtitleText) {
                        openPlayStore(activity)
                        dialog.dismiss()
                    }
                }

                // Show celebration animation for high ratings
                if (rating == 5) {
                    showCelebrationAnimation(animationContainer)
                }
            }
            else -> {
                // Negative rating - show feedback button
                ratePlayStoreBtn.visibility = View.GONE
                sendFeedbackBtn.visibility = View.VISIBLE

                sendFeedbackBtn.setOnClickListener {
                    markStarRatingGiven()

                    // Track Firebase analytics
                    firebaseReviewManager.trackStarRatingSubmitted(rating, false)

                    dialog.dismiss()
                    showVersionFeedbackDialog(activity, isFromNegativeRating = true)
                }
            }
        }
    }

    // ==================== VERSION FEEDBACK WITH FIREBASE ====================

    private fun showVersionFeedbackDialog(activity: Activity, isFromNegativeRating: Boolean = false) {
        // Track prompt shown
        firebaseReviewManager.trackReviewPromptShown("version_feedback",
            if (isFromNegativeRating) "negative_star_rating" else "version_update")

        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_version_feedback, null)

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        // Apply theme and setup
        applyThemeToVersionFeedbackDialog(dialogView, activity)
        setupVersionFeedback(dialogView, activity, dialog, isFromNegativeRating)

        dialog.show()
    }

    private fun handleFeedbackSubmission(
        dialogView: View,
        feedbackEditText: TextInputEditText,
        thankYouContainer: LinearLayout,
        actionButtonContainer: LinearLayout,
        feedbackInputLayout: com.google.android.material.textfield.TextInputLayout,
        quickReactionContainer: LinearLayout,
        activity: Activity,
        dialog: AlertDialog,
        isFromNegativeRating: Boolean = false
    ) {
        val feedbackText = feedbackEditText.text.toString().trim()
        val selectedReaction = getSelectedReaction(dialogView)

        // Save locally (existing code)
        saveFeedbackLocally(feedbackText, selectedReaction)

        // Track in Firebase
        firebaseReviewManager.trackVersionFeedbackSubmitted(
            feedback = feedbackText,
            reaction = selectedReaction,
            fromNegativeRating = isFromNegativeRating
        )

        // Mark version feedback as given
        prefs.edit().putBoolean(getVersionFeedbackKey(currentVersionName), true).apply()

        // Update Firebase analytics
        updateFirebaseAnalytics()

        // Show thank you message
        showFeedbackThankYou(
            thankYouContainer,
            actionButtonContainer,
            feedbackInputLayout,
            quickReactionContainer,
            dialog
        )
    }

    // ==================== FIREBASE ANALYTICS UPDATE ====================

    private fun updateFirebaseAnalytics() {
        // This will trigger the updateUserAnalyticsSummary in FirebaseReviewManager
        val analytics = firebaseReviewManager.getReviewAnalytics()
        // Analytics are automatically updated in Firestore
    }

    // ==================== EXISTING METHODS (Updated with Firebase) ====================

    private fun applyThemeToStarRatingDialog(dialogView: View, activity: Activity) {
        val themeColor = MaterialColors.getColor(activity, R.attr.themeColor, Color.RED)

        val ratePlayStoreBtn = dialogView.findViewById<MaterialButton>(R.id.ratePlayStoreBtn)
        val sendFeedbackBtn = dialogView.findViewById<MaterialButton>(R.id.sendFeedbackBtn)

        ratePlayStoreBtn.backgroundTintList = ContextCompat.getColorStateList(activity, R.color.white)
        ratePlayStoreBtn.setTextColor(themeColor)
        sendFeedbackBtn.backgroundTintList = ContextCompat.getColorStateList(activity, R.color.white)
        sendFeedbackBtn.setTextColor(themeColor)
    }

    private fun applyThemeToVersionFeedbackDialog(dialogView: View, activity: Activity) {
        val themeColor = MaterialColors.getColor(activity, R.attr.themeColor, Color.RED)
        val themeColorStateList = ColorStateList.valueOf(themeColor)

        val versionChip = dialogView.findViewById<Chip>(R.id.versionChip)
        val sendFeedbackBtn = dialogView.findViewById<MaterialButton>(R.id.sendFeedbackBtn)

        versionChip.chipBackgroundColor = ContextCompat.getColorStateList(activity, R.color.white)
        versionChip.setTextColor(themeColor)
        versionChip.chipIconTint = themeColorStateList
        versionChip.text = "v$currentVersionName"

        sendFeedbackBtn.backgroundTintList = themeColorStateList
    }

    private fun setupVersionFeedback(dialogView: View, activity: Activity, dialog: AlertDialog, isFromNegativeRating: Boolean) {
        val questionText = dialogView.findViewById<TextView>(R.id.questionText)
        val subtitleText = dialogView.findViewById<TextView>(R.id.subtitleText)
        val feedbackEditText = dialogView.findViewById<TextInputEditText>(R.id.feedbackEditText)
        val characterCount = dialogView.findViewById<TextView>(R.id.characterCount)
        val sendFeedbackBtn = dialogView.findViewById<MaterialButton>(R.id.sendFeedbackBtn)
        val skipBtn = dialogView.findViewById<MaterialButton>(R.id.skipBtn)
        val thankYouContainer = dialogView.findViewById<LinearLayout>(R.id.thankYouContainer)
        val actionButtonContainer = dialogView.findViewById<LinearLayout>(R.id.actionButtonContainer)
        val feedbackInputLayout = dialogView.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.feedbackInputLayout)
        val quickReactionContainer = dialogView.findViewById<LinearLayout>(R.id.quickReactionContainer)

        // Adjust messaging for negative ratings
        if (isFromNegativeRating) {
            questionText.text = "Help us improve FTV Player"
            subtitleText.text = "What went wrong? Your feedback is valuable!"
        }

        // Setup quick reaction chips
        setupQuickReactionChips(dialogView, feedbackEditText)

        // Setup character counter
        setupCharacterCounter(feedbackEditText, characterCount)

        // Setup action buttons with Firebase tracking
        sendFeedbackBtn.setOnClickListener {
            handleFeedbackSubmission(
                dialogView,
                feedbackEditText,
                thankYouContainer,
                actionButtonContainer,
                feedbackInputLayout,
                quickReactionContainer,
                activity,
                dialog,
                isFromNegativeRating
            )
        }

        skipBtn.setOnClickListener {
            firebaseReviewManager.trackReviewSkipped("version_feedback", "skip")
            dialog.dismiss()
        }
    }

    // ==================== UTILITY METHODS ====================

    private fun updateStarDisplay(stars: List<ImageView>, rating: Int) {
        stars.forEachIndexed { index, star ->
            if (index < rating) {
                star.setImageResource(R.drawable.star_filled)
                star.imageTintList = null
                animateStarFill(star)
            } else {
                star.setImageResource(R.drawable.star_outline)
                star.imageTintList = ContextCompat.getColorStateList(star.context, R.color.white)
            }
        }
    }

    private fun animateStarFill(star: ImageView) {
        val scaleUp = ObjectAnimator.ofFloat(star, "scaleX", 1f, 1.3f, 1f)
        val scaleUpY = ObjectAnimator.ofFloat(star, "scaleY", 1f, 1.3f, 1f)

        val animatorSet = AnimatorSet()
        animatorSet.playTogether(scaleUp, scaleUpY)
        animatorSet.duration = 300
        animatorSet.interpolator = OvershootInterpolator()
        animatorSet.start()
    }

    private fun updateRatingFeedbackText(ratingFeedbackText: TextView, rating: Int) {
        val feedbackText = when (rating) {
            1 -> "We're sorry to hear that 😔"
            2 -> "Help us improve!"
            3 -> "We can do better!"
            4 -> "Thank you! 😊"
            5 -> "Awesome! You're amazing! 🎉"
            else -> "Tap a star to rate"
        }

        ratingFeedbackText.text = feedbackText

        // Animate text change
        ratingFeedbackText.alpha = 0f
        ratingFeedbackText.animate()
            .alpha(1f)
            .setDuration(200)
            .start()
    }

    private fun showCelebrationAnimation(animationContainer: FrameLayout) {
        animationContainer.visibility = View.VISIBLE
        val celebrationText = TextView(animationContainer.context).apply {
            text = "🎉✨🎊"
            textSize = 24f
            setTextColor(Color.WHITE)
        }

        animationContainer.addView(celebrationText)

        val animator = ObjectAnimator.ofFloat(celebrationText, "alpha", 0f, 1f, 0f)
        animator.duration = 2000
        animator.start()
    }

    private fun showThankYouAnimation(titleText: TextView, subtitleText: TextView, onComplete: () -> Unit) {
        titleText.text = "Thank You! 🙏"
        subtitleText.text = "Your rating helps us a lot!"

        titleText.animate()
            .scaleX(1.1f)
            .scaleY(1.1f)
            .setDuration(300)
            .withEndAction {
                titleText.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(200)
                    .start()
            }
            .start()

        Handler(Looper.getMainLooper()).postDelayed({
            onComplete()
        }, 1500)
    }

    private fun markStarRatingGiven() {
        prefs.edit().putBoolean(KEY_STAR_RATING_GIVEN, true).apply()
    }

    private fun openPlayStore(activity: Activity) {
        try {
            val playStoreIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${activity.packageName}"))
            activity.startActivity(playStoreIntent)
        } catch (e: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${activity.packageName}"))
            activity.startActivity(webIntent)
        }
    }

    private fun setupQuickReactionChips(dialogView: View, feedbackEditText: TextInputEditText) {
        val loveItChip = dialogView.findViewById<Chip>(R.id.loveItChip)
        val goodChip = dialogView.findViewById<Chip>(R.id.goodChip)
        val okayChip = dialogView.findViewById<Chip>(R.id.okayChip)
        val needsWorkChip = dialogView.findViewById<Chip>(R.id.needsWorkChip)
        val chips = listOf(loveItChip, goodChip, okayChip, needsWorkChip)

        chips.forEach { chip ->
            chip.setOnClickListener {
                chips.forEach { it.isChecked = false }
                chip.isChecked = true
                updateFeedbackTextFromChip(feedbackEditText, chip.text.toString())
                animateChipSelection(chip)
            }
        }
    }

    private fun updateFeedbackTextFromChip(feedbackEditText: TextInputEditText, chipText: String) {
        val currentText = feedbackEditText.text.toString()
        if (currentText.isEmpty()) {
            val autoText = when {
                chipText.contains("Love") -> "I really love this version! "
                chipText.contains("Good") -> "This version is good overall. "
                chipText.contains("Okay") -> "This version is okay, but could be improved. "
                chipText.contains("Needs work") -> "This version needs some improvements. "
                else -> ""
            }
            feedbackEditText.setText(autoText)
            feedbackEditText.setSelection(autoText.length)
        }
    }

    private fun animateChipSelection(chip: Chip) {
        val scaleX = ObjectAnimator.ofFloat(chip, "scaleX", 1f, 0.95f, 1.05f, 1f)
        val scaleY = ObjectAnimator.ofFloat(chip, "scaleY", 1f, 0.95f, 1.05f, 1f)

        val animatorSet = AnimatorSet()
        animatorSet.playTogether(scaleX, scaleY)
        animatorSet.duration = 200
        animatorSet.start()
    }

    private fun setupCharacterCounter(feedbackEditText: TextInputEditText, characterCount: TextView) {
        feedbackEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val length = s?.length ?: 0
                characterCount.text = "$length/300"

                characterCount.setTextColor(
                    when {
                        length > 280 -> Color.parseColor("#FF5722")
                        length > 250 -> Color.parseColor("#FF9800")
                        else -> Color.parseColor("#80FFFFFF")
                    }
                )
            }
        })
    }

    private fun getSelectedReaction(dialogView: View): String? {
        val loveItChip = dialogView.findViewById<Chip>(R.id.loveItChip)
        val goodChip = dialogView.findViewById<Chip>(R.id.goodChip)
        val okayChip = dialogView.findViewById<Chip>(R.id.okayChip)
        val needsWorkChip = dialogView.findViewById<Chip>(R.id.needsWorkChip)

        return when {
            loveItChip.isChecked -> "Love it"
            goodChip.isChecked -> "Good"
            okayChip.isChecked -> "Okay"
            needsWorkChip.isChecked -> "Needs work"
            else -> null
        }
    }

    private fun saveFeedbackLocally(feedbackText: String, reaction: String?) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val feedbackData = """
            Version: $currentVersionName
            Date: $timestamp
            Reaction: ${reaction ?: "None"}
            Feedback: $feedbackText
            ---
        """.trimIndent()

        val existingFeedback = prefs.getString("version_feedback_log", "")
        prefs.edit().putString("version_feedback_log", existingFeedback + feedbackData).apply()

        if (reaction == "Needs work" || reaction == "Okay") {
            val count = prefs.getInt(KEY_NEGATIVE_FEEDBACK_COUNT, 0)
            prefs.edit().putInt(KEY_NEGATIVE_FEEDBACK_COUNT, count + 1).apply()
        }
    }

    private fun showFeedbackThankYou(
        thankYouContainer: LinearLayout,
        actionButtonContainer: LinearLayout,
        feedbackInputLayout: com.google.android.material.textfield.TextInputLayout,
        quickReactionContainer: LinearLayout,
        dialog: AlertDialog
    ) {
        actionButtonContainer.visibility = View.GONE
        feedbackInputLayout.visibility = View.GONE
        quickReactionContainer.visibility = View.GONE

        thankYouContainer.visibility = View.VISIBLE
        thankYouContainer.alpha = 0f
        thankYouContainer.animate()
            .alpha(1f)
            .setDuration(500)
            .start()

        Handler(Looper.getMainLooper()).postDelayed({
            dialog.dismiss()
        }, 3000)
    }

    // ==================== PUBLIC ANALYTICS METHODS ====================

    fun getDetailedAnalytics(): ReviewAnalytics {
        val totalVideosWatched = prefs.getInt(KEY_VIDEOS_WATCHED, 0)
        val totalUsageDays = prefs.getInt(KEY_APP_USAGE_DAYS, 0)
        val featuresUsed = prefs.getStringSet(KEY_FEATURES_USED, emptySet()) ?: emptySet()
        val hasGivenStars = prefs.getBoolean(KEY_STAR_RATING_GIVEN, false)
        val hasGivenVersionFeedback = prefs.getBoolean(getVersionFeedbackKey(currentVersionName), false)
        val negativeFeedbackCount = prefs.getInt(KEY_NEGATIVE_FEEDBACK_COUNT, 0)
        val dontAskAgain = prefs.getBoolean(KEY_DONT_ASK_AGAIN, false)
        val installDate = Date(prefs.getLong(KEY_INSTALL_DATE, System.currentTimeMillis()))
        val lastPrompted = Date(prefs.getLong(KEY_LAST_PROMPTED, 0))

        return ReviewAnalytics(
            totalVideosWatched = totalVideosWatched,
            totalUsageDays = totalUsageDays,
            featuresUsedCount = featuresUsed.size,
            featuresUsedList = featuresUsed.toList(),
            hasGivenStarRating = hasGivenStars,
            hasGivenVersionFeedback = hasGivenVersionFeedback,
            negativeFeedbackCount = negativeFeedbackCount,
            userOptedOut = dontAskAgain,
            installDate = installDate,
            lastPromptedDate = lastPrompted,
            allFeedbackLog = prefs.getString("version_feedback_log", "") ?: "",
            firebaseAnalytics = firebaseReviewManager.getReviewAnalytics()
        )
    }

    fun getAllUserFeedback(): String {
        val feedbackLog = prefs.getString("version_feedback_log", "") ?: ""
        val firebaseAnalytics = firebaseReviewManager.getReviewAnalytics()

        if (feedbackLog.isEmpty()) return "No feedback collected yet"

        return """
        ==================== USER FEEDBACK LOG ====================
        
        $feedbackLog
        
        ==================== ANALYTICS SUMMARY ====================
        Total Videos Watched: ${prefs.getInt(KEY_VIDEOS_WATCHED, 0)}
        App Usage Days: ${prefs.getInt(KEY_APP_USAGE_DAYS, 0)}
        Features Used: ${prefs.getStringSet(KEY_FEATURES_USED, emptySet())?.joinToString(", ") ?: "None"}
        Star Rating Given: ${if (prefs.getBoolean(KEY_STAR_RATING_GIVEN, false)) "Yes" else "No"}
        Version Feedback Given: ${if (prefs.getBoolean(getVersionFeedbackKey(currentVersionName), false)) "Yes" else "No"}
        Negative Feedback Count: ${prefs.getInt(KEY_NEGATIVE_FEEDBACK_COUNT, 0)}
        User Opted Out: ${if (prefs.getBoolean(KEY_DONT_ASK_AGAIN, false)) "Yes" else "No"}
        Install Date: ${Date(prefs.getLong(KEY_INSTALL_DATE, System.currentTimeMillis()))}
        Last Prompted: ${Date(prefs.getLong(KEY_LAST_PROMPTED, 0))}
        
        ==================== FIREBASE SETTINGS ====================
        Review System Enabled: ${firebaseReviewManager.isReviewSystemEnabled()}
        Min Videos Required: ${firebaseReviewManager.getMinVideosWatched()}
        Min Usage Days: ${firebaseReviewManager.getMinUsageDays()}
        Cooldown Days: ${firebaseReviewManager.getCooldownDays()}
        Prompt Delay: ${firebaseReviewManager.getReviewPromptDelaySeconds()}s
        """.trimIndent()
    }

    // ==================== TESTING METHODS ====================

    fun forceShowStarRating(activity: Activity) {
        firebaseReviewManager.trackReviewPromptShown("star_rating", "force_test")
        showStarRatingDialog(activity)
    }

    fun forceShowVersionFeedback(activity: Activity) {
        firebaseReviewManager.trackReviewPromptShown("version_feedback", "force_test")
        showVersionFeedbackDialog(activity)
    }

    fun resetReviewData() {
        prefs.edit().clear().apply()
        // Note: Firebase data remains for analytics purposes
    }

    fun refreshRemoteConfig(callback: (Boolean) -> Unit) {
        firebaseReviewManager.refreshRemoteConfig(callback)
    }

    // ==================== FIREBASE CUSTOM EVENTS ====================

    fun logCustomReviewEvent(eventName: String, parameters: Map<String, Any> = emptyMap()) {
        firebaseReviewManager.logCustomEvent(eventName, parameters)
    }
}

// ==================== DATA CLASSES ====================

data class ReviewAnalytics(
    val totalVideosWatched: Int,
    val totalUsageDays: Int,
    val featuresUsedCount: Int,
    val featuresUsedList: List<String>,
    val hasGivenStarRating: Boolean,
    val hasGivenVersionFeedback: Boolean,
    val negativeFeedbackCount: Int,
    val userOptedOut: Boolean,
    val installDate: Date,
    val lastPromptedDate: Date,
    val allFeedbackLog: String,
    val firebaseAnalytics: Map<String, Any>
)