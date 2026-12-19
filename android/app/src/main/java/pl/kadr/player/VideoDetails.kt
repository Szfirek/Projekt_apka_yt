package pl.kadr.player

internal data class VideoDetails(
    val id: String,
    val title: String,
    val author: String,
    val durationSeconds: Long?,
    val thumbnailUrl: String?
)