package iad1tya.echo.music.localmedia

import java.util.Locale

/**
 * Row 1724 (owner 2026-12-20: «Cuando está el modo offline me salen los audios de WhatsApp, eso no debería de pasar»; chose «No
 * importarlos nunca» and both the voice notes and the audio files received): the folders where messaging apps keep the voice notes
 * and audio they receive, and where the phone keeps voice and call recordings. Their files are not music, so the device scan never
 * imports them. Review: only where those apps and recorders write — at the top of the storage, or under `Android/media/<app>/` —
 * never a folder of the same name inside the user's music («Music/Björk/Telegram» stays). Pure.
 */
internal object NotMusicFolders {
    /** Top-level folders (Android 10 and older, and recorders). */
    private val ROOTS = setOf("whatsapp", "whatsapp business", "telegram", "recordings", "call recordings", "callrecordings")

    /** Apps whose `Android/media/<package>/` folder holds their media (Android 11+). */
    private val PACKAGES = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.telegram.messenger.web", "org.thoughtcrime.securesms",
    )

    /** Folder names only those apps use, for the walk of a folder the user picked by hand. */
    private val APP_DIRS = PACKAGES + setOf(
        "whatsapp voice notes", "whatsapp audio", "whatsapp business voice notes", "whatsapp business audio",
        "telegram audio", "telegram voice",
    )

    /** [folderPath]: the scan's normalized folder path, relative to the storage root. */
    fun isNotMusic(folderPath: String?): Boolean {
        if (folderPath.isNullOrBlank()) return false
        val parts = folderPath.replace('\\', '/').lowercase(Locale.ROOT).split('/').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        if (parts[0] in ROOTS) return true
        if (parts.size >= 2 && parts[0] == "miui" && parts[1] == "sound_recorder") return true
        return parts.size >= 3 && parts[0] == "android" && parts[1] == "media" && parts[2] in PACKAGES
    }

    /** A folder met while walking a picked folder whose name belongs to one of those apps only. */
    fun isNotMusicDir(name: String?): Boolean = name != null && name.trim().lowercase(Locale.ROOT) in APP_DIRS
}
