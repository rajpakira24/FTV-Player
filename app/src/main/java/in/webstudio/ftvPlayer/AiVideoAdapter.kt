package `in`.webstudio.ftvPlayer

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestOptions
import `in`.webstudio.ftvPlayer.databinding.VideoViewBinding

class AiVideoAdapter(
    private val context: Context,
    private val onOpenVideo: (Int) -> Unit
) : RecyclerView.Adapter<AiVideoAdapter.Holder>() {

    private val results = ArrayList<AiVideoResult>()

    class Holder(binding: VideoViewBinding) : RecyclerView.ViewHolder(binding.root) {
        val title = binding.videoName
        val reason = binding.folderName
        val duration = binding.duration
        val image = binding.videoImg
        val root = binding.root
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        return Holder(VideoViewBinding.inflate(LayoutInflater.from(context), parent, false))
    }

    override fun getItemCount(): Int = results.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val result = results[position]
        val video = result.video
        holder.title.text = video.title
        holder.reason.text = "AI: ${result.reason} • ${video.folderName}"
        holder.duration.text = DateUtils.formatElapsedTime(video.duration / 1000)
        Glide.with(context)
            .asBitmap()
            .load(video.artUri)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .apply(RequestOptions().placeholder(R.mipmap.ic_launcher).centerCrop())
            .into(holder.image)
        holder.root.setOnClickListener { onOpenVideo(position) }
    }

    @SuppressLint("NotifyDataSetChanged")
    fun submitList(newResults: List<AiVideoResult>) {
        results.clear()
        results.addAll(newResults)
        notifyDataSetChanged()
    }

    fun currentVideos(): ArrayList<Video> = ArrayList(results.map { it.video })
}
