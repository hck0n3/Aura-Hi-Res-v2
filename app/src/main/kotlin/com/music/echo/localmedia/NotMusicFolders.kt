package iad1tya.echo.music.localmedia

import java.util.Locale

/**
 * Row 1724 (owner 2026-12-20: «Cuando está el modo offline me salen los audios de WhatsApp, eso no debería de pasar»; chose «No
 * importarlos nunca» and both the voice notes and the audio files received): the folders where messaging apps keep the voice notes
 * and audio they receive, and where the phone keeps voice and call recordings. Their files are not music, so the device scan never
 * imports them. Matched by a whole folder name anywhere in the file's folder path, case ignored. Pure.
 */
internal object NotMusicFolders {
    private val NAMES = setOf(
        // WhatsApp and WhatsApp Business: «WhatsApp Voice Notes», «WhatsApp Audio», and the app folders above them.
        "whatsapp", "whatsapp business", "com.whatsapp", "com.whatsapp.w4b",
        // Telegram: «Telegram Audio», «Telegram Voice».
        "telegram", "org.telegram.messenger", "org.telegram.messenger.web",
        // Signal.
        "signal", "org.thoughtcrime.securesms",
        // Voice and call recordings (Android's «Recordings», Samsung «Recordings/Call», Xiaomi «MIUI/sound_recorder»).
        "recordings", "call recordings", "callrecordings", "sound_recorder",
    )

    fun isNotMusic(folderPath: String?): Boolean {
        if (folderPath.isNullOrBlank()) return false
        return folderPath.replace('\\', '/').lowercase(Locale.ROOT).split('/').any { it.trim() in NAMES }
    }
}
