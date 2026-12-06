

package iad1tya.echo.music.db.entities

import iad1tya.echo.music.utils.ShareLinks

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import org.apache.commons.lang3.RandomStringUtils
import java.time.LocalDateTime

@Immutable
@Entity(tableName = "playlist")
data class PlaylistEntity(
    @PrimaryKey val id: String = generatePlaylistId(),
    val name: String,
    val browseId: String? = null,
    val createdAt: LocalDateTime? = LocalDateTime.now(),
    val lastUpdateTime: LocalDateTime? = LocalDateTime.now(),
    @ColumnInfo(name = "isEditable", defaultValue = true.toString())
    val isEditable: Boolean = true,
    val bookmarkedAt: LocalDateTime? = null,
    val remoteSongCount: Int? = null,
    val playEndpointParams: String? = null,
    val thumbnailUrl: String? = null,
    val shuffleEndpointParams: String? = null,
    val radioEndpointParams: String? = null,
    @ColumnInfo(name = "isLocal", defaultValue = false.toString())
    val isLocal: Boolean = false,
    @ColumnInfo(name = "isAutoSync", defaultValue = false.toString())
    val isAutoSync: Boolean = false,
    /**
     * Descarga automática de TODA la lista, presente y futura.
     *
     * 🔴 Punto 3 del dueño (2026-09-17): *"agregar un interruptor (toggle) en el menú de cada lista de
     * reproducción. Si está activo, todo el contenido actual y cualquier canción que se agregue en el
     * futuro a esa lista se descargará automáticamente"*.
     *
     * Vive en la LISTA y no en un ajuste global porque eso es exactamente lo que pidió: por lista.
     * Con `defaultValue` en SQL para que la migración la genere Room sola — ver la nota de la
     * migración 40→41 en `MusicDatabase`: una `Migration` a mano hay que registrarla en los DOS
     * builders, y olvidar el de Hilt es lo que rompió todas las instalaciones en 0.6.117.
     */
    @ColumnInfo(name = "autoDownload", defaultValue = false.toString())
    val autoDownload: Boolean = false,
) {
    companion object {
        const val LIKED_PLAYLIST_ID = "LP_LIKED"
        const val DOWNLOADED_PLAYLIST_ID = "LP_DOWNLOADED"

        /** The user's own lists never draw [AURA_ID_MARK] (registry ROWL4A): that id is drawn again. */
        fun generatePlaylistId(): String =
            generateSequence { "LP" + RandomStringUtils.insecure().next(8, true, false) }.first { !isAuraPlaylistId(it) }

        /**
         * Registry ROWL4A: a list Aura made for the user (AI generator, «Tu año en Aura», «Pedir música») wears the generated
         * cover. Its id keeps [generatePlaylistId]'s shape — `LP` + 8 letters, which device sync reads as the user's own list
         * (LibrarySyncCore.isOwnPlaylistId) — with [AURA_ID_MARK] as its first three letters, so the mark travels with the list.
         */
        const val AURA_ID_MARK = "Aur"

        fun generateAuraPlaylistId() = "LP" + AURA_ID_MARK + RandomStringUtils.insecure().next(5, true, false)

        fun isAuraPlaylistId(id: String) =
            id.length == 10 && id.startsWith("LP$AURA_ID_MARK") && id.drop(2).all { it.isLetter() }
    }

    val shareLink: String?
        get() {
            return if (browseId != null)
                ShareLinks.playlist(browseId)
            else null
        }

    fun localToggleLike() = copy(
        bookmarkedAt = if (bookmarkedAt != null) null else LocalDateTime.now()
    )

    fun toggleLike() = localToggleLike().also {
        // Durable + immediate (see AccountPush), same as AlbumEntity.toggleLike.
        if (browseId != null) {
            iad1tya.echo.music.utils.AccountPush.submit(
                if (bookmarkedAt == null) iad1tya.echo.music.utils.AccountPushPolicy.Op.PLAYLIST_SAVE
                else iad1tya.echo.music.utils.AccountPushPolicy.Op.PLAYLIST_UNSAVE,
                browseId,
            )
        }
    }
}
