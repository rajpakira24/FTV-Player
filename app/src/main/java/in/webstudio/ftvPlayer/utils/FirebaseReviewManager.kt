// File: app/src/main/java/in/webstudio/ftvPlayer/utils/FirebaseReviewManager.kt

package `in`.webstudio.ftvPlayer.utils

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.analytics
import com.google.firebase.analytics.logEvent
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import com.google.firebase.Firebase
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.remoteconfig.remoteConfig
import `in`.webstudio.ftvPlayer.BuildConfig
import org.json.JSONObject
import java.util.*

class FirebaseReviewManager private constructor(private val context: Context) {

    private val analytics: FirebaseAnalytics = Firebase.analytics
    private val firestore: FirebaseFirestore = Firebase.firestore
    private val crashlytics = Firebase.crashlytics
    private val remoteConfig = Firebase.remoteConfig

    companion object {
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var INSTANCE: FirebaseReviewManager? = null

        fun getInstance(context: Context): FirebaseReviewManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: FirebaseReviewManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        // Analytics Event Names
        private const val EVENT_REVIEW_PROMPT_SHOWN = "review_prompt_shown"
        private const val EVENT_REVIEW_SUBMITTED = "review_submitted"
        private const val EVENT_REVIEW_SKIPPED = "review_skipped"
        private const val EVENT_FEEDBACK_SUBMITTED = "feedback_submitted"
        private const val EVENT_PLAYSTORE_REDIRECT = "playstore_redirect"
        private const val EVENT_USER_OPTED_OUT = "user_opted_out"
        private const val EVENT_FEATURE_USED = "feature_used"
        private const val EVENT_VIDEO_COMPLETED = "video_completed"

        // Firestore Collections
        private const val COLLECTION_REVIEWS = "user_reviews"
        private const val COLLECTION_FEEDBACK = "user_feedback"
        private const val COLLECTION_ANALYTICS = "review_analytics"
        private const val COLLECTION_USER_BEHAVIOR = "user_behavior"
    }

    init {
        setupUserProperties()
    }

    // ==================== ANALYTICS TRACKING ====================

    fun trackReviewPromptShown(promptType: String, triggerReason: String) {
        analytics.logEvent(EVENT_REVIEW_PROMPT_SHOWN) {
            param("prompt_type", promptType) // "star_rating" or "version_feedback"
            param("trigger_reason", triggerReason) // "video_completion", "feature_usage", etc.
            param("app_version", BuildConfig.VERSION_NAME)
            param("user_videos_watched", getUserVideosWatched().toLong())
            param("user_usage_days", getUserUsageDays().toLong())
            param("features_used_count", getUserFeaturesUsed().size.toLong())
        }

        // Log to Crashlytics for debugging
        crashlytics.log("Review prompt shown: $promptType - $triggerReason")

        // Store event in Firestore
        storeEventInFirestore("review_prompt_shown", mapOf(
            "prompt_type" to promptType,
            "trigger_reason" to triggerReason
        ))
    }

    fun trackStarRatingSubmitted(rating: Int, redirectedToPlayStore: Boolean) {
        analytics.logEvent(EVENT_REVIEW_SUBMITTED) {
            param("rating", rating.toLong())
            param("redirected_to_playstore", if (redirectedToPlayStore) 1L else 0L)
            param("app_version", BuildConfig.VERSION_NAME)
            param("user_videos_watched", getUserVideosWatched().toLong())
            param("user_usage_days", getUserUsageDays().toLong())
        }

        // Store detailed review data in Firestore
        storeStarRatingInFirestore(rating, redirectedToPlayStore)

        // Track Play Store redirect separately
        if (redirectedToPlayStore) {
            analytics.logEvent(EVENT_PLAYSTORE_REDIRECT) {
                param("rating", rating.toLong())
                param("app_version", BuildConfig.VERSION_NAME)
            }
        }

        crashlytics.log("Star rating submitted: $rating stars, redirected: $redirectedToPlayStore")
    }

    fun trackVersionFeedbackSubmitted(feedback: String, reaction: String?, fromNegativeRating: Boolean) {
        analytics.logEvent(EVENT_FEEDBACK_SUBMITTED) {
            param("feedback_length", feedback.length.toLong())
            param("reaction", reaction ?: "none")
            param("from_negative_rating", if (fromNegativeRating) 1L else 0L)
            param("app_version", BuildConfig.VERSION_NAME)
            param("has_text_feedback", if (feedback.isNotBlank()) 1L else 0L)
        }

        // Store detailed feedback in Firestore
        storeFeedbackInFirestore(feedback, reaction, fromNegativeRating)

        crashlytics.log("Version feedback submitted: reaction=$reaction, length=${feedback.length}")
    }

    fun trackFeatureUsed(featureName: String) {
        analytics.logEvent(EVENT_FEATURE_USED) {
            param("feature_name", featureName)
            param("app_version", BuildConfig.VERSION_NAME)
            param("user_videos_watched", getUserVideosWatched().toLong())
        }

        // Store feature usage pattern
        storeEventInFirestore("feature_used", mapOf(
            "feature_name" to featureName
        ))
    }

    fun trackVideoCompleted(duration: Long) {
        analytics.logEvent(EVENT_VIDEO_COMPLETED) {
            param("video_duration_seconds", duration / 1000)
            param("app_version", BuildConfig.VERSION_NAME)
            param("total_videos_watched", getUserVideosWatched().toLong())
        }
    }

    fun trackReviewSkipped(promptType: String, skipReason: String) {
        analytics.logEvent(EVENT_REVIEW_SKIPPED) {
            param("prompt_type", promptType)
            param("skip_reason", skipReason) // "maybe_later", "dont_ask_again", "dismissed"
            param("app_version", BuildConfig.VERSION_NAME)
        }

        crashlytics.log("Review skipped: $promptType - $skipReason")
    }

    fun trackUserOptedOut(optOutReason: String) {
        analytics.logEvent(EVENT_USER_OPTED_OUT) {
            param("opt_out_reason", optOutReason)
            param("app_version", BuildConfig.VERSION_NAME)
            param("user_videos_watched", getUserVideosWatched().toLong())
            param("user_usage_days", getUserUsageDays().toLong())
        }

        crashlytics.log("User opted out: $optOutReason")
    }

    // ==================== FIRESTORE DATA STORAGE ====================

    private fun storeStarRatingInFirestore(rating: Int, redirectedToPlayStore: Boolean) {
        val reviewData = hashMapOf(
            "rating" to rating,
            "redirected_to_playstore" to redirectedToPlayStore,
            "app_version" to BuildConfig.VERSION_NAME,
            "app_version_code" to BuildConfig.VERSION_CODE,
            "timestamp" to com.google.firebase.Timestamp.now(),
            "device_model" to Build.MODEL,
            "android_version" to Build.VERSION.RELEASE,
            "user_id" to getUserId(),
            "videos_watched" to getUserVideosWatched(),
            "usage_days" to getUserUsageDays(),
            "features_used" to getUserFeaturesUsed(),
            "features_used_count" to getUserFeaturesUsed().size
        )

        firestore.collection(COLLECTION_REVIEWS)
            .add(reviewData)
            .addOnSuccessListener { documentReference ->
                crashlytics.log("Star rating stored successfully: ${documentReference.id}")
                updateUserAnalyticsSummary()
            }
            .addOnFailureListener { e ->
                crashlytics.recordException(e)
                // Fallback to local storage
                storeDataLocally("pending_reviews", reviewData)
            }
    }

    private fun storeFeedbackInFirestore(feedback: String, reaction: String?, fromNegativeRating: Boolean) {
        val feedbackData = hashMapOf(
            "feedback_text" to feedback,
            "reaction" to (reaction ?: "none"),
            "from_negative_rating" to fromNegativeRating,
            "app_version" to BuildConfig.VERSION_NAME,
            "app_version_code" to BuildConfig.VERSION_CODE,
            "timestamp" to com.google.firebase.Timestamp.now(),
            "device_model" to Build.MODEL,
            "android_version" to Build.VERSION.RELEASE,
            "user_id" to getUserId(),
            "videos_watched" to getUserVideosWatched(),
            "usage_days" to getUserUsageDays(),
            "features_used" to getUserFeaturesUsed(),
            "feedback_length" to feedback.length,
            "has_text_feedback" to feedback.isNotBlank()
        )

        firestore.collection(COLLECTION_FEEDBACK)
            .add(feedbackData)
            .addOnSuccessListener { documentReference ->
                crashlytics.log("Feedback stored successfully: ${documentReference.id}")
                updateUserAnalyticsSummary()
            }
            .addOnFailureListener { e ->
                crashlytics.recordException(e)
                // Fallback to local storage
                storeDataLocally("pending_feedback", feedbackData)
            }
    }

    private fun storeEventInFirestore(eventType: String, eventData: Map<String, Any>) {
        val eventRecord = hashMapOf(
            "event_type" to eventType,
            "event_data" to eventData,
            "timestamp" to com.google.firebase.Timestamp.now(),
            "app_version" to BuildConfig.VERSION_NAME,
            "user_id" to getUserId(),
            "device_model" to Build.MODEL,
            "android_version" to Build.VERSION.RELEASE
        )

        firestore.collection(COLLECTION_USER_BEHAVIOR)
            .add(eventRecord)
            .addOnFailureListener { e ->
                // Silently fail for behavior events to avoid impacting user experience
                crashlytics.recordException(e)
            }
    }

    // ==================== USER ANALYTICS SUMMARY ====================

    private fun updateUserAnalyticsSummary() {
        val analyticsData = hashMapOf(
            "user_id" to getUserId(),
            "total_videos_watched" to getUserVideosWatched(),
            "total_usage_days" to getUserUsageDays(),
            "features_used_count" to getUserFeaturesUsed().size,
            "features_used_list" to getUserFeaturesUsed(),
            "app_version" to BuildConfig.VERSION_NAME,
            "app_version_code" to BuildConfig.VERSION_CODE,
            "last_updated" to com.google.firebase.Timestamp.now(),
            "device_model" to Build.MODEL,
            "android_version" to Build.VERSION.RELEASE,
            "has_given_star_rating" to hasGivenStarRating(),
            "has_given_version_feedback" to hasGivenVersionFeedback(),
            "install_date" to getInstallDate(),
            "user_opted_out" to hasUserOptedOut(),
            "last_app_open" to com.google.firebase.Timestamp.now()
        )

        firestore.collection(COLLECTION_ANALYTICS)
            .document(getUserId())
            .set(analyticsData, com.google.firebase.firestore.SetOptions.merge())
            .addOnFailureListener { e ->
                crashlytics.recordException(e)
            }
    }

    // ==================== REMOTE CONFIG ====================

    fun getMinVideosWatched(): Int = remoteConfig.getLong("min_videos_watched").toInt()
    fun getMinUsageDays(): Int = remoteConfig.getLong("min_usage_days").toInt()
    fun getCooldownDays(): Int = remoteConfig.getLong("cooldown_days").toInt()
    fun isReviewSystemEnabled(): Boolean = remoteConfig.getBoolean("review_system_enabled")
    fun getReviewPromptDelaySeconds(): Int = remoteConfig.getLong("review_prompt_delay_seconds").toInt()
    fun getMaxReviewPromptsPerVersion(): Int = remoteConfig.getLong("max_review_prompts_per_version").toInt()

    fun refreshRemoteConfig(callback: (Boolean) -> Unit) {
        remoteConfig.fetchAndActivate()
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    crashlytics.log("Remote Config refreshed successfully")
                    callback(true)
                } else {
                    crashlytics.log("Remote Config refresh failed")
                    task.exception?.let { crashlytics.recordException(it) }
                    callback(false)
                }
            }
    }

    // ==================== USER PROPERTIES ====================

    private fun setupUserProperties() {
        analytics.setUserProperty("app_version", BuildConfig.VERSION_NAME)
        analytics.setUserProperty("device_model", Build.MODEL)
        analytics.setUserProperty("android_version", Build.VERSION.RELEASE)

        crashlytics.setUserId(getUserId())
        crashlytics.setCustomKey("app_version", BuildConfig.VERSION_NAME)
        crashlytics.setCustomKey("videos_watched", getUserVideosWatched())
        crashlytics.setCustomKey("usage_days", getUserUsageDays())
    }

    // ==================== UTILITY METHODS ====================

    private fun getUserId(): String {
        val prefs = context.getSharedPreferences("firebase_prefs", Context.MODE_PRIVATE)
        var userId = prefs.getString("user_id", null)
        if (userId == null) {
            userId = "user_${System.currentTimeMillis()}_${(1000..9999).random()}"
            prefs.edit().putString("user_id", userId).apply()
        }
        return userId
    }

    private fun getUserVideosWatched(): Int {
        return context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
            .getInt("videos_watched_successfully", 0)
    }

    private fun getUserUsageDays(): Int {
        return context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
            .getInt("app_usage_days", 0)
    }

    private fun getUserFeaturesUsed(): List<String> {
        return context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
            .getStringSet("features_used", emptySet())?.toList() ?: emptyList()
    }

    private fun hasGivenStarRating(): Boolean {
        return context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
            .getBoolean("review_star_given", false)
    }

    private fun hasGivenVersionFeedback(): Boolean {
        val versionName = BuildConfig.VERSION_NAME
        return context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
            .getBoolean("review_version_feedback_$versionName", false)
    }

    private fun hasUserOptedOut(): Boolean {
        return context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
            .getBoolean("review_dont_ask_again", false)
    }

    private fun getInstallDate(): com.google.firebase.Timestamp {
        val installTime = context.getSharedPreferences("review_prefs", Context.MODE_PRIVATE)
            .getLong("app_install_date", System.currentTimeMillis())
        return com.google.firebase.Timestamp(Date(installTime))
    }

    // ==================== FALLBACK LOCAL STORAGE ====================

    private fun storeDataLocally(key: String, data: HashMap<String, Any>) {
        try {
            val prefs = context.getSharedPreferences("firebase_fallback", Context.MODE_PRIVATE)
            val existingData = prefs.getString(key, "[]") ?: "[]"
            val jsonArray = org.json.JSONArray(existingData)
            jsonArray.put(JSONObject(data as Map<*, *>))
            prefs.edit().putString(key, jsonArray.toString()).apply()

            crashlytics.log("Data stored locally as fallback: $key")
        } catch (e: Exception) {
            crashlytics.recordException(e)
        }
    }

    // ==================== SYNC PENDING DATA ====================

    fun syncPendingData() {
        val prefs = context.getSharedPreferences("firebase_fallback", Context.MODE_PRIVATE)

        // Sync pending reviews
        val pendingReviews = prefs.getString("pending_reviews", "[]") ?: "[]"
        syncDataArray(pendingReviews, COLLECTION_REVIEWS) {
            prefs.edit().remove("pending_reviews").apply()
            crashlytics.log("Pending reviews synced successfully")
        }

        // Sync pending feedback
        val pendingFeedback = prefs.getString("pending_feedback", "[]") ?: "[]"
        syncDataArray(pendingFeedback, COLLECTION_FEEDBACK) {
            prefs.edit().remove("pending_feedback").apply()
            crashlytics.log("Pending feedback synced successfully")
        }
    }

    private fun syncDataArray(jsonArrayString: String, collection: String, onComplete: () -> Unit) {
        try {
            val jsonArray = org.json.JSONArray(jsonArrayString)
            if (jsonArray.length() == 0) {
                onComplete()
                return
            }

            var syncedCount = 0
            val totalCount = jsonArray.length()

            for (i in 0 until jsonArray.length()) {
                val jsonObject = jsonArray.getJSONObject(i)
                val dataMap = hashMapOf<String, Any>()

                // Convert JSONObject to HashMap
                jsonObject.keys().forEach { key ->
                    dataMap[key] = jsonObject.get(key)
                }

                firestore.collection(collection)
                    .add(dataMap)
                    .addOnCompleteListener {
                        syncedCount++
                        if (syncedCount == totalCount) {
                            onComplete()
                        }
                    }
            }
        } catch (e: Exception) {
            crashlytics.recordException(e)
            onComplete() // Complete anyway to avoid getting stuck
        }
    }

    // ==================== PUBLIC ANALYTICS METHODS ====================

    fun getReviewAnalytics(): Map<String, Any> {
        return mapOf(
            "user_id" to getUserId(),
            "videos_watched" to getUserVideosWatched(),
            "usage_days" to getUserUsageDays(),
            "features_used_count" to getUserFeaturesUsed().size,
            "features_used_list" to getUserFeaturesUsed(),
            "has_given_star_rating" to hasGivenStarRating(),
            "has_given_version_feedback" to hasGivenVersionFeedback(),
            "user_opted_out" to hasUserOptedOut(),
            "install_date" to getInstallDate(),
            "app_version" to BuildConfig.VERSION_NAME,
            "device_model" to Build.MODEL,
            "android_version" to Build.VERSION.RELEASE
        )
    }

    fun logCustomEvent(eventName: String, parameters: Map<String, Any> = emptyMap()) {
        analytics.logEvent(eventName) {
            parameters.forEach { (key, value) ->
                when (value) {
                    is String -> param(key, value)
                    is Long -> param(key, value)
                    is Double -> param(key, value)
                    is Int -> param(key, value.toLong())
                    is Boolean -> param(key, if (value) 1L else 0L)
                    else -> param(key, value.toString())
                }
            }
            param("app_version", BuildConfig.VERSION_NAME)
            param("user_id", getUserId())
        }
    }

    // ==================== DEBUGGING METHODS ====================

    fun getFirebaseStatus(): String {
        return """
        🔥 Firebase Status:
        User ID: ${getUserId()}
        Review System Enabled: ${isReviewSystemEnabled()}
        Min Videos: ${getMinVideosWatched()}
        Min Days: ${getMinUsageDays()}
        Cooldown: ${getCooldownDays()} days
        
        📊 Current User Stats:
        Videos Watched: ${getUserVideosWatched()}
        Usage Days: ${getUserUsageDays()}
        Features Used: ${getUserFeaturesUsed().size}
        
        ⭐ Review Status:
        Star Rating Given: ${hasGivenStarRating()}
        Version Feedback Given: ${hasGivenVersionFeedback()}
        User Opted Out: ${hasUserOptedOut()}
        """.trimIndent()
    }
}