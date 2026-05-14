package `in`.webstudio.ftvPlayer

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.webkit.URLUtil
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import `in`.webstudio.ftvPlayer.databinding.ActivityUrlBinding
import `in`.webstudio.ftvPlayer.utils.ReviewManager


class UrlActivity : AppCompatActivity() {

    private lateinit var binding: ActivityUrlBinding

    // Add ReviewManager
    private lateinit var reviewManager: ReviewManager

    companion object {
        //        var linkToPlay: String = "http://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
        var linkToPlay: String = ""
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize ReviewManager
        reviewManager = ReviewManager.getInstance(this)

        setTheme(MainActivity.themesList[MainActivity.themeIndex])
        binding = ActivityUrlBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.title = "Play Url"
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.playBtn.setOnClickListener {
            if (checkForInternet(this)) {
                val url = binding.addedLink.text.toString()
                val isValid = URLUtil.isValidUrl(url)
                if (url.isNotEmpty() && isValid) {

                    // Record online play feature usage
                    reviewManager.recordPositiveInteraction("online_video_play")

                    if (url.contains("youtu", true)) {
                        Snackbar.make(
                            binding.root,
                            "Use Youtube Feature To Play It. \uD83D\uDC49",
                            5000
                        )
                            .setAction("Play") {
                                val builder = CustomTabsIntent.Builder()
                                @Suppress("DEPRECATION")
                                builder.setToolbarColor(
                                    MaterialColors.getColor(
                                        this,
                                        R.attr.themeColor,
                                        Color.RED
                                    )
                                )
                                val customTabsIntent = builder.build()
                                customTabsIntent.intent.`package` = "com.android.chrome"
                                customTabsIntent.launchUrl(this, Uri.parse(url))
                            }
                            .show()
                    } else {
                        linkToPlay = url
                        startActivity(Intent(this, UrlPlayerActivity::class.java))
                    }
                } else Snackbar.make(binding.root, "Enter A Proper Link First!! \uD83D\uDE03", 3000)
                    .show()
            } else Snackbar.make(binding.root, "\uD83C\uDF10 Internet Not Connected.", 3000).show()
        }
    }
}