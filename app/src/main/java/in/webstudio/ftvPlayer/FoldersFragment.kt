package `in`.webstudio.ftvPlayer

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import `in`.webstudio.ftvPlayer.databinding.FragmentFoldersBinding
import `in`.webstudio.ftvPlayer.FoldersAdapter
import `in`.webstudio.ftvPlayer.utils.ReviewManager


class FoldersFragment : Fragment() {

    // Add ReviewManager
    private lateinit var reviewManager: ReviewManager

    @SuppressLint("SetTextI18n")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        // Initialize ReviewManager
        reviewManager = ReviewManager.getInstance(requireContext())

        requireContext().theme.applyStyle(MainActivity.themesList[MainActivity.themeIndex], true)
        val view = inflater.inflate(R.layout.fragment_folders, container, false)
        val binding = FragmentFoldersBinding.bind(view)
        binding.FoldersRV.setHasFixedSize(true)
        binding.FoldersRV.setItemViewCacheSize(10)
        binding.FoldersRV.layoutManager = LinearLayoutManager(requireContext())
        binding.FoldersRV.adapter = FoldersAdapter(requireContext(), MainActivity.folderList)
        binding.totalFolders.text = "Total Folders: ${MainActivity.folderList.size}"

        // Record folder browsing
        reviewManager.recordPositiveInteraction("folders_browse")

        return view
    }

}