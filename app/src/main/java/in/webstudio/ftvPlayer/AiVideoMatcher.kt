package `in`.webstudio.ftvPlayer

import java.util.Locale

data class AiVideoResult(
    val video: Video,
    val reason: String,
    val score: Int
)

object AiVideoMatcher {
    private val stopWords = setOf(
        "i", "me", "my", "want", "watch", "see", "show", "play", "video", "videos",
        "the", "a", "an", "to", "of", "for", "with", "from", "in", "on"
    )

    fun find(query: String, videos: List<Video>): List<AiVideoResult> {
        if (videos.isEmpty()) return emptyList()

        val cleanQuery = query.trim().lowercase(Locale.getDefault())
        if (cleanQuery.isEmpty()) return recommendations(videos)

        val tokens = cleanQuery
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length > 1 && it !in stopWords }

        val wantsShort = cleanQuery.hasAny("short", "small", "reel", "status", "clip", "instagram")
        val wantsLong = cleanQuery.hasAny("movie", "film", "long", "full", "cinema")
        val wantsMusic = cleanQuery.hasAny("song", "music", "audio", "dance")
        val wantsCamera = cleanQuery.hasAny("camera", "recorded", "shoot")
        val wantsDownload = cleanQuery.hasAny("download", "movie", "film")

        return videos.mapIndexed { index, video ->
            val title = video.title.lowercase(Locale.getDefault())
            val folder = video.folderName.lowercase(Locale.getDefault())
            val path = video.path.lowercase(Locale.getDefault())
            val searchable = "$title $folder $path".replace(Regex("[._\\-]+"), " ")

            var score = 0
            val reasons = linkedSetOf<String>()

            if (title.contains(cleanQuery)) {
                score += 80
                reasons.add("title match")
            }
            if (folder.contains(cleanQuery)) {
                score += 55
                reasons.add("folder match")
            }

            tokens.forEach { token ->
                when {
                    title.contains(token) -> {
                        score += 28
                        reasons.add("matches \"$token\"")
                    }
                    folder.contains(token) -> {
                        score += 20
                        reasons.add("from $folder")
                    }
                    searchable.contains(token) -> score += 8
                }
            }

            if (wantsShort && video.duration in 1..120_000L) {
                score += 30
                reasons.add("short video")
            }
            if (wantsLong && video.duration >= 45 * 60_000L) {
                score += 35
                reasons.add("full length")
            }
            if (wantsMusic && searchable.hasAny("song", "music", "audio", "dance")) {
                score += 30
                reasons.add("music related")
            }
            if (wantsCamera && folder.contains("camera")) {
                score += 35
                reasons.add("camera folder")
            }
            if (wantsDownload && folder.contains("download")) {
                score += 25
                reasons.add("download folder")
            }

            if (score > 0) {
                score += (videos.size - index).coerceAtMost(20)
            }

            AiVideoResult(
                video = video,
                reason = reasons.take(2).joinToString(", ").ifEmpty { "recommended match" },
                score = score
            )
        }
            .filter { it.score > 0 }
            .sortedByDescending { it.score }
            .take(30)
            .ifEmpty { recommendations(videos) }
    }

    fun recommendations(videos: List<Video>): List<AiVideoResult> {
        val longVideos = videos
            .filter { it.duration >= 20 * 60_000L }
            .sortedByDescending { it.duration }
            .take(8)

        val shortVideos = videos
            .filter { it.duration in 1..120_000L }
            .take(8)

        val mixed = (longVideos + shortVideos + videos.take(8))
            .distinctBy { it.path }
            .take(20)

        return mixed.mapIndexed { index, video ->
            val reason = when {
                video.duration >= 45 * 60_000L -> "full length pick"
                video.duration in 1..120_000L -> "quick watch"
                else -> "recent library pick"
            }
            AiVideoResult(video = video, reason = reason, score = 100 - index)
        }
    }

    private fun String.hasAny(vararg words: String): Boolean = words.any { contains(it) }
}
