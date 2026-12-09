package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-08: «Quiero que cuando abra el reproductor de Aura las portadas sean idénticas en tamaño y estilo… quiero este
 * diseño sí o sí. Y que en apariencia me permita volver al diseño anterior», then «para el modo tv no lo cambies, todo lo que no
 * tiene la nueva interfaz ponlo en el menú de los tres puntos, que todo reordénalo allí».
 *
 * Pinned as source text (nothing here fails to compile if it drifts): the switch, where the new design draws, that the previous
 * design is still the one drawn when it is off (and on TV / car), and that what leaves the screen lands in the ⋯ menu.
 */
class AuraNewDesignPlayerGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun res(path: String): String =
        File(root, "app/src/main/res/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `one switch, on by default, in Apariencia, and in English and Spanish`() {
        val keys = main("constants/PreferenceKeys.kt")
        assertTrue(keys.contains("val AuraNewDesignKey = booleanPreferencesKey(\"aura_new_design_2026_12\")"))
        assertTrue(keys.contains("const val AuraNewDesignDefault = true"))
        val settings = main("ui/screens/settings/AppearanceSettings.kt")
        assertTrue(settings.contains("iad1tya.echo.music.constants.AuraNewDesignKey,"))
        assertTrue("the row changes nothing on a TV, so it is not shown there", settings.contains("val newDesignRowShown = !iad1tya.echo.music.ui.utils.rememberIsTvOrCar()"))
        for (dir in listOf("values", "values-es")) {
            val strings = res("$dir/strings.xml")
            assertTrue(dir, strings.contains("name=\"aura_new_design_title\""))
            assertTrue(dir, strings.contains("name=\"aura_new_design_desc\""))
        }
    }

    @Test
    fun `the new player is the phone's portrait shape only, and it stays with the lyrics open`() {
        val player = main("ui/newui/AuraPlayer.kt")
        // Never on a wide window: there the wide shape turns off while a video shows, and the design must not flip with it.
        assertTrue(player.contains("val newDesignPortrait = newDesignOn && !isTvOrCar && !isWideLayout && !useWideShape && !inSplitPane && !immersiveVideo &&\n        immersiveCanvasArtwork == null"))
        assertTrue(player.contains("val newDesignPlayer = newDesignPortrait && !isFullScreen"))
        // With the lyrics open the new header carries their controls: close, full screen and the lyrics menu (one body for
        // both headers); the menu's «Letra» opens and closes them.
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = {").substringBefore("val newDesignMenuExtras")
        assertTrue(header.contains("contentDescription = stringResource(R.string.cd_close_lyrics),"))
        assertTrue(header.contains("onClick = { ActionLog.tap(ActionId.PLR_LYRICS_FULL); isFullScreen = !isFullScreen },"))
        assertTrue(header.contains("onClick = openLyricsMenu,"))
        assertTrue(header.contains("if (!showInlineLyrics) Spacer(Modifier.width(CAST_TOUCH_TARGET - 8.dp))"))
        assertEquals("one lyrics-menu body", 1, Regex("""LyricsMenu\(""").findAll(player).count())
        assertTrue(player.contains("showInlineLyrics = !showInlineLyrics\n            }"))
        // The queue under the player wears the same plain ground.
        assertTrue(player.contains("newDesignGround = newDesignPortrait,"))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("recipe = auraNewDesignGroundRecipe(newDesignGround, ground.style, ground.recipe),"))
        // Its own title and artist type; the previous design keeps AuraType.PlayerTitle / PlayerArtist.
        assertTrue(player.contains("style = if (newDesignPlayer) AuraType.NewDesignPlayerTitle else AuraType.PlayerTitle,"))
        assertTrue(player.contains("style = if (newDesignPlayer) AuraType.NewDesignPlayerArtist else AuraType.PlayerArtist,"))
        // The previous header is still drawn whenever the new one is not.
        assertTrue(player.contains("} else headerContent(\n"))
        // The queue bar comes back whenever the new row is not handed down.
        assertTrue(player.contains("newDesignBar = if (newDesignPlayer) newDesignBar else null,"))
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("if (newDesignBar != null) newDesignBar(state.isCollapsed) { state.expandSoft() } else AuraQueueBar("))
        // TV draws its own player and never reads the switch.
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walk().filter { it.extension == "kt" }.forEach {
            assertFalse("${it.name} reads the phone design switch", it.readText().contains("AuraNewDesignKey"))
        }
    }

    @Test
    fun `what the new screen leaves out is in the menu, playback first and then the song`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val extras = player.substringAfter("val newDesignMenuExtras: @Composable () -> AuraPlayerMenuExtras = extras@{")
            .substringBefore("val openPlayerMenuFromPlayer: () -> Unit = {")
        val playback = extras.substringBefore("val song = mutableListOf<AuraPlayerMenuRow>()")
        val song = extras.substringAfter("val song = mutableListOf<AuraPlayerMenuRow>()")
        for (label in listOf("R.string.queue_tab_lyrics", "R.string.video", "R.string.search", "R.string.comments", "R.string.cd_minimize_player", "R.string.cd_player_split_view")) {
            assertTrue("playback: $label", playback.contains(label))
        }
        for (label in listOf("R.string.smart_mix_add", "R.string.smart_mix_remove", "R.string.action_dislike", "R.string.add_to_playlist", "R.string.action_download", "R.string.go_to_playlist")) {
            assertTrue("song: $label", song.contains(label))
        }
        // The download row keeps the button's rules (row 505: never removes on a tap; row 348: «Exportar como MP3» off).
        assertTrue(song.contains("active || deferred || done || held || exported -> showDownloadOrExportDialog = true"))
        assertTrue(song.contains("!enableExportAsMp3 -> downloadDirectly()"))
        // …and its display: «Descargando» with the ring and the percentage, the queued tint, «Descargada» when done.
        assertTrue(song.contains("transferring -> R.string.downloading"))
        assertTrue(song.contains("tint = if (queuedOnly) AuraPalette.Teal.copy(alpha = 0.85f) else null,"))
        assertTrue(song.contains("CircularProgressIndicator(\n                                        progress = { fraction },"))
        assertTrue(player.contains("playerExtras = if (newDesignPlayer) newDesignMenuExtras else null,"))
        // «Minimizar» is the split-aware collapse (the chevron stays the one plain collapse, rows 390-391), and the doors out
        // of the player are the ones both designs share — not copies.
        assertTrue(playback.contains("{ state.collapseAfterNavigate() }"))
        assertFalse(extras.contains("state.collapseSoft()"))
        assertTrue(song.contains("navigateFromPlayer(door.route)"))
        assertTrue(song.contains("openSongPlaylistChooser(meta)"))
        assertTrue(player.substringAfter("val newDesignHeader").substringBefore("val newDesignMenuExtras").contains("goToArtistOf(meta)"))
        assertEquals("one way to an artist for both designs", 1, Regex(Regex.escape("navigateFromPlayer(\"artist/\$browseId\")")).findAll(player).count())

        val menu = main("ui/newui/AuraPlayerMenu.kt")
        // Without the chips under the title, the menu keeps the artist, subscribe and album rows.
        assertTrue(menu.contains("val artistChipsOnPlayer = fromPlayer && extras == null && mediaMetadata.artists.any { it.name.isNotBlank() }"))
        val volume = menu.indexOf("VolumeSlider(")
        val chips = menu.indexOf("AuraSleepTimerChip(visible = true)")
        val playbackSlab = menu.indexOf("extras.playback.forEach")
        val songSlab = menu.indexOf("extras.song.forEach")
        val fixed = menu.indexOf("// ── Fijas (siempre visibles)")
        assertTrue("volume, then the running timer and the offline notice", volume in 0 until chips)
        assertTrue("then the playback rows", chips < playbackSlab)
        assertTrue("then the song's own", playbackSlab < songSlab)
        assertTrue("then everything the menu already had", songSlab < fixed)
        assertTrue(menu.contains("AuraOfflinePlaybackChip(playsHere = extras.playsHere)"))
        // Mis dispositivos keeps its pairing rule, and stays out of the player file (RemotePlaybackGuardTest).
        assertTrue(menu.contains("if (pairedBy != iad1tya.echo.music.devicesync.DeviceSyncHub.PairedBy.None) row("))
        assertFalse(player.contains("AuraIcons.Device"))
    }

    @Test
    fun `the bottom row and the header keep the bar's and the header's rules`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val bar = player.substringAfter("val newDesignBar: @Composable (Boolean, () -> Unit) -> Unit = { interactive, openQueue ->")
            .substringBefore("// ── LA DISPOSICIÓN")
        // The strip sits invisible over the expanded queue: none of its buttons may answer then.
        assertEquals(3, Regex("interactive = interactive,").findAll(bar).count())
        assertTrue(bar.contains("PlayerPlaylistRoute.sourceDoorShown(listenTogetherRole != RoomRole.NONE, remoteActive, queueTitle)"))
        assertTrue(bar.contains("RemotePlayback.continueHere()"))
        assertTrue(bar.contains("R.string.tv_playing_from"))
        assertTrue("row 893", bar.contains("!meta.id.isCloudMediaId()"))
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = { headerModifier ->")
            .substringBefore("val newDesignMenuExtras")
        assertTrue(header.contains("rememberAuraBluetoothHeadphone()"))
        assertTrue(header.contains("showNewDesignAudioOutput = true"))
        assertTrue("the pinned Cast keeps the corner", header.contains("Spacer(Modifier.width(CAST_TOUCH_TARGET - 8.dp))"))
        // Its cover is TIDAL's (owner 2026-12-08, «idénticas en tamaño y estilo»): square, 24 dp side margins, even with
        // «Inspirado en Apple Music»; every other caller keeps the default, so the previous cover is unchanged.
        val thumbnail = main("ui/player/Thumbnail.kt")
        assertTrue(player.contains("tidalCover = newDesignPortrait,"))
        assertTrue(thumbnail.contains("    tidalCover: Boolean = false,\n"))
        assertTrue(thumbnail.contains("val appleMusicCoverStyle = !useNewPlayerDesign && !tidalCover"))
        assertTrue(thumbnail.contains("cropAlbumArt = cropAlbumArt || appleMusicCoverStyle || tidalCover,"))
        assertTrue(thumbnail.contains("private val TIDAL_COVER_SIDE_PADDING = 24.dp"))
        assertTrue(thumbnail.contains("appleMusicCoverStyle -> 4.dp\n                    else -> TIDAL_COVER_SIDE_PADDING"))
        // Its ground: «Predeterminado» goes plain; the user's other styles keep drawing. Row 1022: at any width (the app's
        // flat colour is the wide player's ground too), never on TV / car.
        assertTrue(player.contains("recipe = auraNewDesignGroundRecipe(newDesignOn && !isTvOrCar, ground.style, ground.recipe),"))
    }
}
