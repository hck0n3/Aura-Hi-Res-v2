package iad1tya.echo.music.utils

/** Row 1241: which way a library artist shown in Search gets its photo ([LibraryArtistPhoto]). Pure, no Android. */
object LibraryArtistPhotoRules {
    enum class Route { Channel, Name }

    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")

    /** A real YouTube channel id: the only id its artist page is asked with. */
    fun isChannelId(id: String): Boolean = CHANNEL_ID.matches(id)

    /** null = it has a photo, nothing to ask; else by its channel, or by name (a generated `LA…` id, a phone file's artist). */
    fun route(id: String, thumbnailUrl: String?): Route? = when {
        !thumbnailUrl.isNullOrBlank() -> null
        isChannelId(id) -> Route.Channel
        else -> Route.Name
    }

    /** The photo an artist page gave, through [resized]; null when it gave none (row 61: nothing stands in for it). */
    fun photo(pageThumbnail: String?, resized: (String) -> String): String? =
        pageThumbnail?.takeIf { it.isNotBlank() }?.let(resized)
}
