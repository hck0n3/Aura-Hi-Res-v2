package iad1tya.echo.music.playback

import android.content.Context
import iad1tya.echo.music.constants.DJ_PRO_OFFERED
import iad1tya.echo.music.playback.audio.DjMixTape
import java.io.File

/** Row 2404: where the last mix is kept; in the folder whose files are shared from «Registros». */
private fun djTapeFile(context: Context) = File(context.filesDir, "logs/${DjMixTape.FILE_NAME}")

/** Row 2404: the last mix as it was heard, if this build keeps it and there has been one. */
fun lastDjMix(context: Context): File? = djTapeFile(context).takeIf { DJ_PRO_OFFERED && it.length() > 0 }

/** Row 2404: null in the builds for everyone, which also forget what a beta kept. */
internal fun MusicService.djMixTape(): DjMixTape? {
    val file = djTapeFile(this)
    if (!DJ_PRO_OFFERED) {
        runCatching { file.delete() }
        return null
    }
    val dir = File(cacheDir, "dj-tape")
    runCatching { dir.deleteRecursively() } // what a take cut short by the end of the app left
    return DjMixTape(dir, file) { seconds, songs ->
        timber.log.Timber.tag("DjMixTape").i("CROSSFADE_TRACE ev=dj-tape seconds=%.1f songs=%d", seconds, songs)
    }
}
