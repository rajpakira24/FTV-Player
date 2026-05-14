package `in`.webstudio.ftvPlayer

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import `in`.webstudio.ftvPlayer.databinding.FragmentVideosBinding
import `in`.webstudio.ftvPlayer.utils.ReviewManager


class VideosFragment : Fragment() {

    lateinit var adapter: VideoAdapter
    private lateinit var binding: FragmentVideosBinding

    // Add ReviewManager
    private lateinit var reviewManager: ReviewManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)

        // Initialize ReviewManager
        reviewManager = ReviewManager.getInstance(requireContext())
    }

    @SuppressLint("SetTextI18n")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        requireContext().theme.applyStyle(MainActivity.themesList[MainActivity.themeIndex], true)
        val view = inflater.inflate(R.layout.fragment_videos, container, false)
        binding = FragmentVideosBinding.bind(view)
        binding.VideoRV.setHasFixedSize(true)
        binding.VideoRV.setItemViewCacheSize(10)
        binding.VideoRV.layoutManager = LinearLayoutManager(requireContext())
        adapter = VideoAdapter(requireContext(), MainActivity.videoList)
        binding.VideoRV.adapter = adapter
        binding.totalVideos.text = "Total Videos: ${MainActivity.videoList.size}"

        //for refreshing layout
        binding.root.setOnRefreshListener {
            MainActivity.videoList = getAllVideos(requireContext())
            adapter.updateList(MainActivity.videoList)
            binding.totalVideos.text = "Total Videos: ${MainActivity.videoList.size}"

            binding.root.isRefreshing = false

            // Record positive interaction for refresh
            reviewManager.recordPositiveInteraction("refresh_videos")
        }

        // FIXED: Enhanced Now Playing Button Implementation
        binding.nowPlayingBtn.setOnClickListener {
            handleNowPlayingClick()

            // Record interaction
            reviewManager.recordPositiveInteraction("now_playing_access")
        }

        return view
    }

    // NEW: Proper now playing button handler
    private fun handleNowPlayingClick() {
        try {
            // Check if there's a valid now playing video
            if (PlayerActivity.nowPlayingId.isNotEmpty() || PlayerActivity.lastPlayedVideoPath.isNotEmpty()) {

                // Find the currently playing video in the main video list
                val currentVideo = when {
                    PlayerActivity.nowPlayingId.isNotEmpty() -> {
                        MainActivity.videoList.find { it.id == PlayerActivity.nowPlayingId }
                    }
                    PlayerActivity.lastPlayedVideoPath.isNotEmpty() -> {
                        MainActivity.videoList.find { it.path == PlayerActivity.lastPlayedVideoPath }
                    }
                    else -> null
                }

                if (currentVideo != null) {
                    // Update PlayerActivity position to the current video
                    PlayerActivity.position = MainActivity.videoList.indexOf(currentVideo)

                    if (PlayerActivity.position != -1) {
                        // Valid video found, launch player
                        val intent = Intent(requireContext(), PlayerActivity::class.java)
                        intent.putExtra("class", "NowPlaying")
                        startActivity(intent)
                    } else {
                        // Video not found in current list, but we have the info
                        // Try to restore from saved state
                        launchPlayerWithSavedState()
                    }
                } else {
                    // No current video found, try to restore from saved state
                    launchPlayerWithSavedState()
                }
            } else {
                // No video currently playing
                android.widget.Toast.makeText(
                    requireContext(),
                    "No video currently playing",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Exception) {
            android.widget.Toast.makeText(
                requireContext(),
                "Error opening now playing: ${e.message}",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    // NEW: Launch player with saved state when video not in current list
    private fun launchPlayerWithSavedState() {
        try {
            if (PlayerActivity.lastPlayedVideoPath.isNotEmpty()) {
                // Create a temporary video object from saved state
                val tempVideo = Video(
                    id = PlayerActivity.lastPlayedVideoId,
                    title = PlayerActivity.lastPlayedVideoTitle.ifEmpty { "Unknown Video" },
                    duration = 0L,
                    folderName = "Unknown",
                    size = "0",
                    path = PlayerActivity.lastPlayedVideoPath,
                    artUri = android.net.Uri.parse(PlayerActivity.lastPlayedVideoPath)
                )

                // Check if file still exists
                val file = java.io.File(PlayerActivity.lastPlayedVideoPath)
                if (file.exists()) {
                    // Add to player list temporarily
                    PlayerActivity.playerList = arrayListOf(tempVideo)
                    PlayerActivity.position = 0

                    val intent = Intent(requireContext(), PlayerActivity::class.java)
                    intent.putExtra("class", "NowPlaying")
                    startActivity(intent)
                } else {
                    android.widget.Toast.makeText(
                        requireContext(),
                        "Last played video file not found",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    // Clear invalid saved state
                    clearInvalidNowPlayingState()
                }
            } else {
                android.widget.Toast.makeText(
                    requireContext(),
                    "No video currently playing",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: Exception) {
            android.widget.Toast.makeText(
                requireContext(),
                "Error restoring video: ${e.message}",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            clearInvalidNowPlayingState()
        }
    }

    // NEW: Clear invalid now playing state
    private fun clearInvalidNowPlayingState() {
        PlayerActivity.nowPlayingId = ""
        PlayerActivity.lastPlayedVideoId = ""
        PlayerActivity.lastPlayedVideoPath = ""
        PlayerActivity.lastPlayedVideoTitle = ""
        PlayerActivity.lastPlayedPosition = 0L
        PlayerActivity.position = -1

        // Hide the now playing button
        binding.nowPlayingBtn.visibility = View.INVISIBLE
    }

    @Deprecated("Deprecated in Java")
    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.search_view, menu)
        val searchItem = menu.findItem(R.id.searchView)
        val searchView = searchItem?.actionView as SearchView
        searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean = true
            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                MainActivity.search = false
                MainActivity.searchList = ArrayList()
                adapter.updateList(searchList = MainActivity.videoList)
                return true
            }
        })
        searchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                if (!query.isNullOrEmpty()) {
                    reviewManager.recordPositiveInteraction("search_videos")
                }
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                if (newText.isNullOrEmpty()) {
                    MainActivity.search = false
                    MainActivity.searchList = ArrayList()
                    adapter.updateList(searchList = MainActivity.videoList)
                } else {
                    MainActivity.searchList = ArrayList()
                    for (video in MainActivity.videoList) {
                        if (video.title.lowercase().contains(newText.lowercase()))
                            MainActivity.searchList.add(video)
                    }
                    MainActivity.search = true
                    adapter.updateList(searchList = MainActivity.searchList)
                }
                return true
            }
        })
        super.onCreateOptionsMenu(menu, inflater)
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onResume() {
        super.onResume()

        // IMPROVED: Better now playing button visibility logic
        updateNowPlayingButtonVisibility()

        // Refresh adapter if needed
        // if(MainActivity.adapterChanged) adapter.notifyDataSetChanged()
        // MainActivity.adapterChanged = false
    }

    // NEW: Update now playing button visibility with better logic
    private fun updateNowPlayingButtonVisibility() {
        try {
            val shouldShow = when {
                // Check if player is currently active
                PlayerActivity.player != null && PlayerActivity.position != -1 -> true

                // Check if we have valid saved state
                PlayerActivity.lastPlayedVideoPath.isNotEmpty() -> {
                    // Verify file still exists
                    java.io.File(PlayerActivity.lastPlayedVideoPath).exists()
                }

                // Check if nowPlayingId is valid
                PlayerActivity.nowPlayingId.isNotEmpty() -> {
                    MainActivity.videoList.any { it.id == PlayerActivity.nowPlayingId }
                }

                else -> false
            }

            binding.nowPlayingBtn.visibility = if (shouldShow) View.VISIBLE else View.INVISIBLE

        } catch (e: Exception) {
            // If any error occurs, hide the button and clear state
            binding.nowPlayingBtn.visibility = View.INVISIBLE
            clearInvalidNowPlayingState()
        }
    }

    // NEW: Public method to update now playing state from outside
    fun updateNowPlayingState(videoId: String, videoPath: String, videoTitle: String) {
        PlayerActivity.nowPlayingId = videoId
        PlayerActivity.lastPlayedVideoPath = videoPath
        PlayerActivity.lastPlayedVideoTitle = videoTitle
        updateNowPlayingButtonVisibility()
    }

    // NEW: Method to be called when a video starts playing
    fun onVideoStartedPlaying(video: Video, position: Int) {
        PlayerActivity.nowPlayingId = video.id
        PlayerActivity.lastPlayedVideoId = video.id
        PlayerActivity.lastPlayedVideoPath = video.path
        PlayerActivity.lastPlayedVideoTitle = video.title
        PlayerActivity.position = position
        PlayerActivity.lastPlayedPosition = 0L // Reset position for new video

        updateNowPlayingButtonVisibility()
    }
}