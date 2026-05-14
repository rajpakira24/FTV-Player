package `in`.webstudio.ftvPlayer

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.READ_MEDIA_VIDEO
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.MenuItem
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import `in`.webstudio.ftvPlayer.databinding.ActivityMainBinding
import `in`.webstudio.ftvPlayer.databinding.ThemeViewBinding
import `in`.webstudio.ftvPlayer.utils.FirebaseReviewManager
import `in`.webstudio.ftvPlayer.utils.ReviewManager

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var toggle: ActionBarDrawerToggle

    //    private var runnable: Runnable? = null
    private lateinit var currentFragment: Fragment

    private lateinit var reviewManager: ReviewManager
    private lateinit var firebaseReviewManager: FirebaseReviewManager

    companion object {
        lateinit var videoList: ArrayList<Video>
        lateinit var folderList: ArrayList<Folder>
        lateinit var searchList: ArrayList<Video>
        var search: Boolean = false
        var themeIndex: Int = 0
        var sortValue: Int = 0
        val themesList = arrayOf(
            R.style.coolPinkNav, R.style.coolBlueNav, R.style.coolPurpleNav, R.style.coolGreenNav,
            R.style.coolRedNav, R.style.coolBlackNav
        )

        //        var dataChanged: Boolean = false
//        var adapterChanged: Boolean = false
        val sortList = arrayOf(
            MediaStore.Video.Media.DATE_ADDED + " DESC",
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.TITLE + " DESC",
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.SIZE + " DESC"
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize ReviewManager
        reviewManager = ReviewManager.getInstance(this)
        firebaseReviewManager = FirebaseReviewManager.getInstance(this)

        val editor = getSharedPreferences("Themes", MODE_PRIVATE)
        themeIndex = editor.getInt("themeIndex", 0)

        setTheme(themesList[themeIndex])
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        //for Nav Drawer
        toggle = ActionBarDrawerToggle(this, binding.root, R.string.open, R.string.close)
        binding.root.addDrawerListener(toggle)
        toggle.syncState()

        toggle.drawerArrowDrawable.color = resources.getColor(R.color.white)

        if (requestRuntimePermission()) {
            folderList = ArrayList()
            videoList = getAllVideos(this)
            setFragment(VideosFragment())

            // Record successful app launch
            reviewManager.recordPositiveInteraction("app_launch")
        } else {
            folderList = ArrayList()
            videoList = ArrayList()
        }

        binding.bottomNav.setOnItemSelectedListener {
            when (it.itemId) {
                R.id.videoView -> setFragment(VideosFragment())
                R.id.foldersView -> setFragment(FoldersFragment())
            }
            return@setOnItemSelectedListener true
        }

        binding.aiFab.setOnClickListener {
            startActivity(Intent(this, AiAssistantActivity::class.java))
        }

        binding.navView.setNavigationItemSelectedListener {
            when (it.itemId) {
                R.id.themesNav -> {
                    val customDialog =
                        LayoutInflater.from(this).inflate(R.layout.theme_view, binding.root, false)
                    val bindingTV = ThemeViewBinding.bind(customDialog)
                    val dialog = MaterialAlertDialogBuilder(this).setView(customDialog)
                        .setTitle("Select Theme")
                        .create()
                    dialog.show()

                    val themeSwatches = listOf(
                        bindingTV.themePink,
                        bindingTV.themeBlue,
                        bindingTV.themePurple,
                        bindingTV.themeGreen,
                        bindingTV.themeRed,
                        bindingTV.themeBlack
                    )
                    themeSwatches.forEachIndexed { index, swatch ->
                        swatch.setBackgroundResource(
                            if (index == themeIndex) R.drawable.theme_swatch_selected_bg
                            else R.drawable.theme_swatch_unselected_bg
                        )
                        swatch.alpha = if (index == themeIndex) 1f else 0.9f
                    }

                    bindingTV.themePink.setOnClickListener { saveTheme(0) }
                    bindingTV.themeBlue.setOnClickListener { saveTheme(1) }
                    bindingTV.themePurple.setOnClickListener { saveTheme(2) }
                    bindingTV.themeGreen.setOnClickListener { saveTheme(3) }
                    bindingTV.themeRed.setOnClickListener { saveTheme(4) }
                    bindingTV.themeBlack.setOnClickListener { saveTheme(5) }

                    reviewManager.recordPositiveInteraction("theme_access")
                }

                R.id.sortOrderNav -> {
                    val menuItems = arrayOf(
                        "Latest",
                        "Oldest",
                        "Name(A to Z)",
                        "Name(Z to A)",
                        "File Size(Smallest)",
                        "File Size(Largest)"
                    )
                    var value = sortValue
                    val dialog = MaterialAlertDialogBuilder(this)
                        .setTitle("Sort By")
                        .setPositiveButton("OK") { _, _ ->
                            val sortEditor = getSharedPreferences("Sorting", MODE_PRIVATE).edit()
                            sortEditor.putInt("sortValue", value)
                            sortEditor.apply()

                            //for restarting app
                            finish()
                            startActivity(intent)
                        }
                        .setSingleChoiceItems(menuItems, sortValue) { _, pos ->
                            value = pos
                        }
                        .create()
                    dialog.show()
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setBackgroundColor(Color.RED)

                    reviewManager.recordPositiveInteraction("sort_videos")
                }

                R.id.aboutNav -> {
                    startActivity(Intent(this, AboutActivity::class.java))
                    reviewManager.recordPositiveInteraction("about_access")
                }
                R.id.exitNav -> finishAffinity()
                R.id.navUrl -> {
                    startActivity(Intent(this@MainActivity, UrlActivity::class.java))
                    reviewManager.recordPositiveInteraction("url_feature_access")
                }
//                R.id.navYoutube -> {
//                    if (checkForInternet(this)) {
//                        val url = "https://youtube.com/"
//                        val builder = CustomTabsIntent.Builder()
//                        @Suppress("DEPRECATION")
//                        builder.setToolbarColor(
//                            MaterialColors.getColor(
//                                this,
//                                R.attr.themeColor,
//                                Color.RED
//                            )
//                        )
//                        val customTabsIntent = builder.build()
//                        customTabsIntent.intent.`package` = "com.android.chrome"
//                        customTabsIntent.launchUrl(this, Uri.parse(url))
//                    } else Snackbar.make(binding.root, "Internet Not Connected", 3000).show()
//                }
            }
            return@setNavigationItemSelectedListener true
        }

        // Check app version for updates
        checkAppVersion()

    }

    private fun setFragment(fragment: Fragment) {
        currentFragment = fragment
        val transaction = supportFragmentManager.beginTransaction()
        transaction.replace(R.id.fragmentFL, fragment)
        transaction.disallowAddToBackStack()
        transaction.commit()
    }


    private fun requestRuntimePermission(): Boolean {

        if(Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU){
            if(ActivityCompat.checkSelfPermission(this, READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(READ_EXTERNAL_STORAGE), 13)
                return false
            }
        }else{
            //android 13 or Higher permission request
            if(ActivityCompat.checkSelfPermission(this, READ_MEDIA_VIDEO)
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(READ_MEDIA_VIDEO), 13)
                return false
            }
        }

        // Requesting storage permission for devices less than API 28
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(this, WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(WRITE_EXTERNAL_STORAGE), 13)
                return false
            }
        }
        return true
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if(requestCode == 13){
            if(grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED){
                Toast.makeText(this, "Permission Granted",Toast.LENGTH_SHORT).show()
                // Your code after permission granted
                folderList = ArrayList()
                videoList = getAllVideos(this)
                setFragment(VideosFragment())
            }else{
                Snackbar.make(findViewById(android.R.id.content), "Storage Permission Needed!!", Snackbar.LENGTH_LONG).setAction("OK") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ActivityCompat.requestPermissions(this, arrayOf(READ_MEDIA_VIDEO), 13)
                    }
                }.show()
            }

        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {

        val gradientList = arrayOf(
            R.drawable.nav_header_liquid_bg,
            R.drawable.nav_header_liquid_bg,
            R.drawable.nav_header_liquid_bg,
            R.drawable.nav_header_liquid_bg,
            R.drawable.nav_header_liquid_bg,
            R.drawable.nav_header_liquid_bg
        )

        findViewById<LinearLayout>(R.id.gradientLayout).setBackgroundResource(gradientList[themeIndex])

        if (toggle.onOptionsItemSelected(item))
            return true
        return super.onOptionsItemSelected(item)
    }

    override fun onResume() {
        super.onResume()

        // Check for review opportunity after user returns to main screen
        // Add delay to let user settle in
        Handler(Looper.getMainLooper()).postDelayed({
            reviewManager.checkAndShowReviewIfAppropriate(this)
        }, 2000) // 2 second delay
    }

    private fun saveTheme(index: Int) {
        val editor = getSharedPreferences("Themes", MODE_PRIVATE).edit()
        editor.putInt("themeIndex", index)
        editor.apply()

        // Record positive interaction for theme change
        reviewManager.recordPositiveInteraction("theme_change")

        //for restarting app
        finish()
        startActivity(intent)
    }

    // Add this new method to track app updates
    private fun checkAppVersion() {
        val prefs = getSharedPreferences("app_prefs", MODE_PRIVATE)
        val lastVersionCode = prefs.getInt("last_version_code", 0)
        val currentVersionCode = packageManager.getPackageInfo(packageName, 0).versionCode

        if (lastVersionCode != 0 && lastVersionCode < currentVersionCode) {
            // App was updated - record positive interaction
            reviewManager.recordPositiveInteraction("app_update")
        }

        // Save current version
        prefs.edit().putInt("last_version_code", currentVersionCode).apply()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        (currentFragment as? VideosFragment)?.adapter?.onResult(requestCode, resultCode)
    }
}
