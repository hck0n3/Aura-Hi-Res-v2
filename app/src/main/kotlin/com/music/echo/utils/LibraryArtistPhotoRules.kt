package iad1tya.echo.music.utils

/** Row 1241: which way an artist shown in Search gets its photo ([LibraryArtistPhoto]). Pure, no Android. */
object LibraryArtistPhotoRules {
    enum class Route { Channel, Name }

    /** What a channel's stored answer says: its photo, or none. */
    sealed interface Kept {
        data class Photo(val url: String) : Kept

        data object None : Kept
    }

    /** How long a channel's answer is kept: the same 7 days as the name path ([ArtistPhotoByName]). */
    const val TTL_MS = 7L * 24 * 60 * 60 * 1000

    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")
    private const val UPLOADS_ARTIST_PREFIX = "FEmusic_library_privately_owned_artist"

    /** A real YouTube channel id. */
    fun isChannelId(id: String): Boolean = CHANNEL_ID.matches(id)

    /**
     * A library artist: null = it has a photo, nothing to ask; by its artist page for a real channel or an artist of the user's
     * uploads (the Library tab's rule, `ArtistEntity.isYouTubeArtist`); else by name (a generated `LA…` id, a phone file's artist).
     */
    fun route(id: String, thumbnailUrl: String?): Route? = when {
        !thumbnailUrl.isNullOrBlank() -> null
        isChannelId(id) || id.startsWith(UPLOADS_ARTIST_PREFIX) -> Route.Channel
        else -> Route.Name
    }

    /** A YouTube Music artist result with no photo: asked by its channel only, never by name (its id is the authority). */
    fun asksResult(isArtist: Boolean, id: String, thumbnail: String?): Boolean =
        isArtist && thumbnail.isNullOrBlank() && isChannelId(id)

    /** The photo an artist page gave, through [resized]; null when it gave none (row 61: nothing stands in for it). */
    fun photo(pageThumbnail: String?, resized: (String) -> String): String? =
        pageThumbnail?.takeIf { it.isNotBlank() }?.let(resized)

    /**
     * A channel's stored answer at [nowMs]: null = nothing to go by (none stored, older than [TTL_MS], or only a first failure,
     * which is no fact about the artist: row 61).
     */
    fun kept(photo: String?, savedAtMs: Long, failedOnce: Boolean, nowMs: Long): Kept? = when {
        nowMs - savedAtMs !in 0 until TTL_MS -> null
        failedOnce -> null
        else -> photo?.let { Kept.Photo(it) } ?: Kept.None
    }
}
