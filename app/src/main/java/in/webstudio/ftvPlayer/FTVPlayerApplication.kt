package `in`.webstudio.ftvPlayer

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings

class FTVPlayerApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // Initialize Firebase
        initializeFirebase()
    }

    private fun initializeFirebase() {
        try {
            // Initialize Firebase (automatic with google-services.json)
            FirebaseApp.initializeApp(this)

            // Initialize Analytics
            Firebase.analytics.setAnalyticsCollectionEnabled(true)

            // Initialize Crashlytics
            Firebase.crashlytics.setCrashlyticsCollectionEnabled(true)

            // Set up Remote Config with default values
            setupRemoteConfig()

            // Log successful initialization
            Firebase.crashlytics.log("Firebase initialized successfully in FTV Player")

        } catch (e: Exception) {
            // Log initialization errors
            e.printStackTrace()
        }
    }

    private fun setupRemoteConfig() {
        val remoteConfig = Firebase.remoteConfig

        // Configure Remote Config settings
        val configSettings = remoteConfigSettings {
            minimumFetchIntervalInSeconds = 3600 // 1 hour for production
            // Use 0 for testing to fetch immediately: minimumFetchIntervalInSeconds = 0
        }
        remoteConfig.setConfigSettingsAsync(configSettings)

        // Set default values for review system
        val defaults = mapOf(
            "min_videos_watched" to 3L,
            "min_usage_days" to 2L,
            "cooldown_days" to 30L,
            "review_system_enabled" to true,
            "review_prompt_delay_seconds" to 2L,
            "max_review_prompts_per_version" to 3L
        )
        remoteConfig.setDefaultsAsync(defaults)

        // Fetch and activate remote config
        remoteConfig.fetchAndActivate()
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    Firebase.crashlytics.log("Remote Config updated successfully")
                } else {
                    Firebase.crashlytics.log("Remote Config update failed")
                    task.exception?.let { Firebase.crashlytics.recordException(it) }
                }
            }
    }
}