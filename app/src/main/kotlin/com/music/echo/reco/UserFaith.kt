package iad1tya.echo.music.reco

import android.content.Context

/**
 * Row 1725 (owner 2026-12-20, registro28, chose «Recordar tu corrección»): the user's «Es cristiana» / «No es cristiana» on a queue
 * started from one song is remembered for that song's artist, for good, so the next queue from the same artist starts right without
 * correcting it again. «Detectado» forgets it. The user's word outranks every stored source ([ArtistFaith.vote]). Artist key →
 * true Christian / false secular, on this device only; nothing is sent anywhere, nothing goes to the log.
 */
object UserFaith {
    private const val PREFS = "user_artist_faith"

    private fun prefs(context: Context) =
        context.getSharedPreferences(iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)

    /** Remembers the user's word on [artist]'s faith. Disk only; off the main thread. */
    fun record(context: Context, artist: String?, christian: Boolean) {
        val key = ArtistStyleMemory.key(artist) ?: return
        prefs(context).edit().putBoolean(key, christian).apply()
    }

    /** Forgets the user's word on [artist]'s faith («Detectado»). Disk only; off the main thread. */
    fun forget(context: Context, artist: String?) {
        val key = ArtistStyleMemory.key(artist) ?: return
        prefs(context).edit().remove(key).apply()
    }

    /** Artist key → the user's word. Disk only; off the main thread. */
    fun snapshot(context: Context): Map<String, Boolean> =
        prefs(context).all.mapNotNull { (k, v) -> (v as? Boolean)?.let { k to it } }.toMap()
}
