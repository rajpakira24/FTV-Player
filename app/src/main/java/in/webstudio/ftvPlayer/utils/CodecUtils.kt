package `in`.webstudio.ftvPlayer.utils

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.source.MediaSource
import com.google.android.exoplayer2.source.ProgressiveMediaSource
import com.google.android.exoplayer2.source.dash.DashMediaSource
import com.google.android.exoplayer2.source.hls.HlsMediaSource
import com.google.android.exoplayer2.source.smoothstreaming.SsMediaSource
import com.google.android.exoplayer2.upstream.DefaultDataSourceFactory
import com.google.android.exoplayer2.util.Util
import java.io.File

class CodecUtils(private val context: Context) {
    private val dataSourceFactory = DefaultDataSourceFactory(
        context,
        Util.getUserAgent(context, context.packageName)
    )

    fun getVideoAspectRatio(videoUri: Uri): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, videoUri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
            return Pair(width, height)
        } catch (e: Exception) {
            e.printStackTrace()
            return Pair(16, 9) // Default aspect ratio
        } finally {
            retriever.release()
        }
    }

    fun buildMediaSource(uri: Uri): MediaSource {
        val mediaItem = MediaItem.fromUri(uri)
        return when (val fileExtension = getFileExtension(uri)) {
            // Dash format
            "mpd" -> DashMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
            // HLS format
            "m3u8" -> HlsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
            // Smooth Streaming
            "ism" -> SsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
            // All other formats (MP4, MKV, AVI, etc.)
            else -> ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem)
        }
    }

    private fun getFileExtension(uri: Uri): String {
        return try {
            val path = uri.path ?: return ""
            val file = File(path)
            file.extension.lowercase()
        } catch (e: Exception) {
            ""
        }
    }

    companion object {
        const val PORTRAIT_RATIO = 0.75  // 9:16 aspect ratio threshold
        const val LANDSCAPE_RATIO = 1.33  // 16:9 aspect ratio threshold
    }
}