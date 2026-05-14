package `in`.webstudio.ftvPlayer

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.MenuItem
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import `in`.webstudio.ftvPlayer.databinding.ActivityFoldersBinding
import `in`.webstudio.ftvPlayer.utils.ReviewManager
import java.io.File

class FoldersActivity : AppCompatActivity() {

    private lateinit var adapter: VideoAdapter

    // Add ReviewManager
    private lateinit var reviewManager: ReviewManager

    companion object {
        lateinit var currentFolderVideos: ArrayList<Video>
    }

    @SuppressLint("SetTextI18n")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize ReviewManager
        reviewManager = ReviewManager.getInstance(this)

        setTheme(MainActivity.themesList[MainActivity.themeIndex])

        val binding = ActivityFoldersBinding.inflate(layoutInflater)
        setContentView(binding.root)
        val position = intent.getIntExtra("position", 0)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = MainActivity.folderList[position].folderName

        binding.toolbar.setNavigationOnClickListener { finish() }
        currentFolderVideos = getAllVideos(MainActivity.folderList[position].id)

        binding.videoRVFA.setHasFixedSize(true)
        binding.videoRVFA.setItemViewCacheSize(10)
        binding.videoRVFA.layoutManager = LinearLayoutManager(this@FoldersActivity)
        adapter = VideoAdapter(this@FoldersActivity, currentFolderVideos, isFolder = true)
        binding.videoRVFA.adapter = adapter
        binding.totalVideosFA.text = "Total Videos: ${currentFolderVideos.size}"

        // Record folder access
        reviewManager.recordPositiveInteraction("folder_access")
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        finish()
        return true
    }

    @SuppressLint("InlinedApi", "Recycle", "Range")
    private fun getAllVideos(folderId: String): ArrayList<Video> {
        val tempList = ArrayList<Video>()
        val selection = MediaStore.Video.Media.BUCKET_ID + " like? "
        val projection = arrayOf(
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.BUCKET_ID
        )
        val cursor = this.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection, selection, arrayOf(folderId),
            MainActivity.sortList[MainActivity.sortValue]
        )
        if (cursor != null)
            if (cursor.moveToNext())
                do {
                    // FIXED: Add proper null safety checks with ?: operator
                    val titleC = cursor.getString(cursor.getColumnIndex(MediaStore.Video.Media.TITLE))
                        ?: "Unknown"
                    val idC = cursor.getString(cursor.getColumnIndex(MediaStore.Video.Media._ID))
                        ?: "Unknown"
                    val folderC = cursor.getString(cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME))
                        ?: "Internal Storage"
                    val sizeC = cursor.getString(cursor.getColumnIndex(MediaStore.Video.Media.SIZE))
                        ?: "0"
                    val pathC = cursor.getString(cursor.getColumnIndex(MediaStore.Video.Media.DATA))
                        ?: "Unknown"
                    // CRITICAL FIX: Add null checking for duration field
                    val durationC = cursor.getString(cursor.getColumnIndex(MediaStore.Video.Media.DURATION))
                        ?.toLong() ?: 0L

                    try {
                        val file = File(pathC)
                        val artUriC = Uri.fromFile(file)
                        val video = Video(
                            title = titleC,
                            id = idC,
                            folderName = folderC,
                            duration = durationC,
                            size = sizeC,
                            path = pathC,
                            artUri = artUriC
                        )
                        if (file.exists()) tempList.add(video)

                    } catch (e: Exception) {
                        // Log the exception for debugging but continue processing
                        android.util.Log.w("FoldersActivity", "Error processing video: ${e.message}")
                    }
                } while (cursor.moveToNext())
        cursor?.close()
        return tempList
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        adapter.onResult(requestCode, resultCode)
    }
}