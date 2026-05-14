package `in`.webstudio.ftvPlayer

import android.annotation.SuppressLint
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import `in`.webstudio.ftvPlayer.databinding.ActivityAboutBinding
import `in`.webstudio.ftvPlayer.utils.ReviewManager

class AboutActivity : AppCompatActivity() {

    // Add ReviewManager
    private lateinit var reviewManager: ReviewManager

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize ReviewManager
        reviewManager = ReviewManager.getInstance(this)

        setTheme(MainActivity.themesList[MainActivity.themeIndex])
        val binding = ActivityAboutBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.title = "About"
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.aboutText.text = "Developed By: WebStudio \n" +
                    "\n" +
                    "If you want to provide feedback, I will love to hear that."

        // Record about page access
        reviewManager.recordPositiveInteraction("about_page_visit")
    }
}