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
    fun `the new player is the phone's portrait shape and the split pane, and it stays with the lyrics open`() {
        val player = main("ui/newui/AuraPlayer.kt")
        // Row 1998 (owner 2026-12-22, «B · La página manda»): also the pane beside a page. Never on a wide window: there the wide shape turns off while a video shows, and the design must not flip with it.
        assertTrue(player.contains("val newDesignPortrait = newDesignOn && !isTvOrCar && !isWideLayout && !useWideShape && !immersiveVideo &&\n        immersiveCanvasArtwork == null"))
        assertTrue(player.contains("val newDesignPlayer = newDesignPortrait && !isFullScreen"))
        // With the lyrics open the new header carries their controls: close, full screen and the lyrics menu (one body for
        // both headers); the menu's «Letra» opens and closes them.
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = {").substringBefore("val newDesignMenuExtras")
        assertTrue(header.contains("contentDescription = stringResource(R.string.cd_close_lyrics),"))
        assertTrue(header.contains("onClick = { ActionLog.tap(ActionId.PLR_LYRICS_FULL); isFullScreen = !isFullScreen },"))
        assertTrue(header.contains("onClick = openLyricsMenu,"))
        // Owner 2026-12-09 (row 1035): Cast left the header for the ⋯ menu, so the header no longer keeps it a slot.
        assertFalse(header.contains("Spacer(Modifier.width(TidalPlayerMetrics.Circle + TidalPlayerMetrics.CircleGap))"))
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
        for (label in listOf("R.string.smart_mix_add", "R.string.smart_mix_remove", "R.string.action_download", "R.string.go_to_playlist")) {
            assertTrue("song: $label", song.contains(label))
        }
        // Row 1603 (owner 2026-12-17): «No me gusta» is the 👎 left of the ❤, so the menu does not repeat it.
        assertFalse(song.contains("R.string.action_dislike"))
        // Row 1604 (owner 2026-12-17): «No recomendar» asks first, then hides the artist and takes back its likes and follow.
        assertTrue(song.contains("song += AuraPlayerMenuRow(AuraIcons.Block, stringResource(R.string.do_not_recommend))"))
        assertTrue(song.contains("askArtistDrop(meta, dropArtist)"))
        val drop = player.substringAfter("pendingDrop?.takeIf { it.songId == mediaMetadata?.id }?.let { drop ->").substringBefore("pendingUnfollow?.takeIf")
        assertTrue(drop.contains("dislikeArtist(drop.artistId)"))
        assertTrue(drop.contains("ArtistDrop.apply(database, drop.artistId, drop.artistName)"))
        assertTrue(drop.contains("R.plurals.do_not_recommend_drop_artist"))
        val likeRow = player.substringAfter("val newDesignLikeAndAdd: @Composable (Modifier) -> Unit = { touchBox ->")
            .substringBefore("AuraLikeHeartButton(")
        assertTrue(likeRow.contains("icon = if (disliked) AuraIcons.ThumbDownFilled else AuraIcons.ThumbDown,"))
        // Row 1607: undoing never asks; with an artist to hide, the 👎 asks «No me gusta» or «No recomendar».
        assertTrue(likeRow.contains("if (!disliked && dropArtistOf(meta) != null) dislikeChoiceFor = meta.id\n                                else playerConnection.toggleDislikeCurrentSong()"))
        val choice = player.substringAfter("mediaMetadata?.takeIf { it.id == dislikeChoiceFor }?.let { m ->").substringBefore("pendingDrop?.takeIf")
        assertTrue(choice.contains("R.string.dislike_choice_song_desc") && choice.contains("playerConnection.toggleDislikeCurrentSong()"))
        assertTrue(choice.contains("R.string.dislike_choice_artist_desc") && choice.contains("askArtistDrop(m, artist)"))
        // Row 1152 (owner 2026-12-13, «no quiero nada repetido en ese menú»): «Añadir a una lista» is the «+» by the ❤.
        assertFalse(song.contains("R.string.add_to_playlist"))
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
        // Without the chips under the title, the menu keeps the subscribe and album rows (row 1152: not the artist's).
        assertTrue(menu.contains("val artistChipsOnPlayer = fromPlayer && extras == null && mediaMetadata.artists.any { it.name.isNotBlank() }"))
        // Row 1152 (owner 2026-12-13, «entre más utilidad tengan los pones arriba»): the menu drawn is what follows `LazyColumn(`;
        // what it had besides its first rows (the previous design's whole menu) is defined above it and opens as «Más opciones».
        val list = menu.substringAfter("    LazyColumn(\n")
        val volume = list.indexOf("VolumeSlider(")
        val chips = list.indexOf("AuraSleepTimerChip(visible = true)")
        val atHandSong = list.indexOf("extras.song.forEach { extra -> if (extra.atHand) extraRow(extra, onDismiss) }")
        val atHandArtist = list.indexOf("artistAndAlbumRows()\n")
        val atHandPlayback = list.indexOf("extras.playback.forEach { extra -> if (extra.atHand) extraRow(extra, onDismiss) }")
        val radio = list.indexOf("if (!isListenTogetherGuest) startRadioRow()\n")
        val atHandTimer = list.indexOf("sleepTimerRow()\n")
        val presets = list.indexOf("AuraSleepTimerPresets(onPicked = onDismiss")
        val playbackRest = list.indexOf("extras.playback.forEach { extra -> if (!extra.atHand && !extra.more) extraRow(extra, onDismiss) }")
        val songRest = list.indexOf("extras.song.forEach { extra -> if (!extra.atHand && !extra.more) extraRow(extra, onDismiss) }")
        val moreRow = list.indexOf("onClick = { ActionLog.tap(ActionId.PMENU_MORE_OPTIONS); showMoreOptions = true },")
        val rest = list.indexOf("restOfMenu()")
        assertTrue("volume, then the running timer and the offline notice", volume in 0 until chips)
        assertTrue("then the rows at hand", chips in 0 until atHandSong)
        assertTrue(atHandSong < atHandArtist && atHandArtist < atHandPlayback && atHandPlayback < radio && radio < atHandTimer)
        assertTrue("then the timer's presets", atHandTimer < presets)
        assertTrue("then the playback rows left, the song's own left and «Más opciones» last", presets < playbackRest && playbackRest < songRest && songRest < moreRow)
        assertTrue("the previous design draws the rest where it was", moreRow < rest)
        assertTrue(menu.contains("AuraOfflinePlaybackChip(playsHere = extras.playsHere)"))
        // Mis dispositivos: the speaker's sheet carries them while paired (AuraPlayerOutputExtras), so the ⋯ no longer repeats
        // them; they stay out of the player file (RemotePlaybackGuardTest).
        assertFalse(menu.contains("ActionLog.tap(ActionId.QBAR_DEVICES)"))
        assertFalse(player.contains("AuraIcons.Device"))
    }

    @Test
    fun `the bottom row and the header keep the bar's and the header's rules`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val bar = player.substringAfter("val newDesignBar: @Composable (Boolean, () -> Unit) -> Unit = { interactive, openQueue ->")
            .substringBefore("// ── LA DISPOSICIÓN")
        // The strip sits invisible over the expanded queue: none of its buttons may answer then.
        assertEquals("queue, share, more, and the split pane's one button body", 4, Regex("interactive = interactive,").findAll(bar).count())
        assertTrue("the split pane's download", bar.contains("downloadButton(it, 20.dp, AuraPalette.OnGround, interactive, cell)"))
        assertTrue(bar.contains("newDesignFrom(interactive, true)"))
        val from = player.substringAfter("val newDesignFrom: @Composable (interactive: Boolean, labelled: Boolean) -> Unit =").substringBefore("val newDesignHeader")
        assertTrue(from.contains("PlayerPlaylistRoute.sourceDoorShown(listenTogetherRole != RoomRole.NONE, remoteActive, queueTitle)"))
        assertTrue(from.contains("RemotePlayback.continueHere()"))
        assertTrue(from.contains("R.string.tv_playing_from"))
        assertTrue("row 893", bar.contains("!meta.id.isCloudMediaId()"))
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = { headerModifier ->")
            .substringBefore("val newDesignMenuExtras")
        // Row 1047 (owner 2026-12-09): the output button is always the speaker, never the headphones' icon.
        assertTrue(header.contains("painter = painterResource(R.drawable.speaker_apple),"))
        assertFalse(header.contains("headset_applemusic"))
        assertFalse(header.contains("rememberAuraBluetoothHeadphone()"))
        assertTrue(header.contains("showNewDesignAudioOutput = true"))
        assertFalse("row 1035: no Cast slot left of the speaker", header.contains("CastButton"))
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

    @Test
    fun `owner 2026-12-09, TIDAL's header, bottom row and menu`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val parts = main("ui/newui/AuraNewDesignPlayerParts.kt")
        val menu = main("ui/newui/AuraPlayerMenu.kt")

        // 1. In the new design only the queue button (and the drag) opens the queue: the docked strip's own tap is off there,
        // and kept for the previous design's bar.
        val sheet = main("ui/component/BottomSheet.kt")
        assertTrue(sheet.contains("    expandOnCollapsedTap: Boolean = true,\n"))
        assertTrue(sheet.contains("if (!expandOnCollapsedTap) Modifier else Modifier.clickable("))
        val queue = main("ui/newui/AuraQueue.kt")
        assertTrue(queue.contains("expandOnCollapsedTap = newDesignBar == null,"))
        val bar = player.substringAfter("val newDesignBar: @Composable (Boolean, () -> Unit) -> Unit = { interactive, openQueue ->")
            .substringBefore("// ── LA DISPOSICIÓN")
        assertTrue(bar.contains("onClick = { ActionLog.tap(ActionId.QBAR_QUEUE); openQueue() },"))

        // 2. «Canción | Vídeo» at the header's top centre, only when the ⋯ row's «Vídeo / Música» is offered (one rule for both).
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = { headerModifier ->")
            .substringBefore("val newDesignMenuExtras")
        assertTrue(header.contains("val pillShown = headerMeta != null && !showInlineLyrics && newDesignOffersVideo(headerMeta)"))
        assertTrue(header.contains("if (pillShown) {\n                AuraHeaderPill("))
        assertTrue(header.contains("playerConnection.toggleVideoMode()"))
        assertTrue(player.contains("val offersVideo = newDesignOffersVideo(meta)"))
        assertTrue(parts.contains("ModeSegment(stringResource(R.string.player_mode_song), AuraIcons.Music, selected = !videoMode) { onPick(false) }"))
        assertTrue(parts.contains("ModeSegment(stringResource(R.string.video), AuraIcons.Video, selected = videoMode) { onPick(true) }"))
        // Review 2026-12-09: on 320–411 dp the pill keeps clear of the artists and of the speaker, else it is not drawn;
        // the stack folds to one photo to leave the icons room. Owner 2026-12-09 (row 1035): icons only, never words, and
        // Cast is in the ⋯ menu, so only the speaker is reserved at the right.
        assertTrue(parts.contains("val HeaderRightReserved = Circle\n"))
        assertFalse("no text form of the pill", parts.contains("SongVideoPillForm"))
        assertTrue(parts.contains("val chosen = if (placeable.width <= room) placeable else null"))
        assertTrue(parts.contains("return if (room - artistStackWidth(artists, 2) >= TidalPlayerMetrics.PillIconOnlyWidth) 2 else 1"))
        assertTrue(header.contains("val stackPhotos = artistStackPhotos(maxWidth, headerArtists, pillShown)"))
        assertTrue(header.contains("leftReserved = if (headerArtists > 0) artistStackWidth(headerArtists, stackPhotos) else 0.dp,"))
        assertTrue(header.contains("maxPhotos = stackPhotos,"))
        for (dir in listOf("values", "values-es")) {
            assertTrue(dir, res("$dir/echo_strings.xml").contains("name=\"player_mode_song\""))
        }

        // 3. The speaker's sheet: the outputs, «Ecualizador» and «Sonido», and «Mis dispositivos» while paired. The new
        // design's ⋯ no longer lists the two; the previous design's ⋯ still does.
        assertTrue(player.contains("AuraPlayerOutputExtras(\n                    navController = navController,"))
        val outputExtras = menu.substringAfter("fun androidx.compose.foundation.layout.ColumnScope.AuraPlayerOutputExtras(")
        assertTrue(outputExtras.contains("SlabRowsColumn { soundRows(navController, playerBottomSheetState, onDismiss) }"))
        assertTrue(outputExtras.contains("if (pairedBy != iad1tya.echo.music.devicesync.DeviceSyncHub.PairedBy.None) {\n"))
        assertTrue(outputExtras.contains("        AuraDevicesSheetContent(navController = navController, onDismiss = onDismiss, volumeAboveFor = "))
        assertTrue(menu.contains("if (extras == null) soundRows(navController, playerBottomSheetState, onDismiss)"))
        assertEquals("one «Ecualizador» row body", 1, Regex(Regex.escape("ActionLog.tap(ActionId.PMENU_EQUALIZER)")).findAll(menu).count())
        val audioSheet = main("echomusic/AudioDeviceBottomSheet.kt")
        assertEquals("the extras under both bodies' volume", 2, Regex(Regex.escape("extras?.invoke(this)")).findAll(audioSheet).count())
        // Review 2026-12-09: one volume slider per device — the sheet's own drives the controlled device (row 608).
        assertTrue(outputExtras.contains("volumeAboveFor = remoteTarget?.deviceId)"))
        val devicesSheet = main("ui/newui/AuraDevicesSheet.kt")
        assertTrue(devicesSheet.contains("    volumeAboveFor: String? = null,\n"))
        assertTrue(devicesSheet.contains("if (playingElsewhere.deviceId != volumeAboveFor) VolumeSlider("))

        // 4. The translucent circles: queue, share, ⋯ and speaker. Row 1035 (owner 2026-12-09, «el botón de transmitir a la TV
        // quítalo del reproductor, que quede en el menú de los tres puntos»): the pinned Cast is drawn only when the new design
        // is not (previous design, TV, wide, video), with its shadow and corner as before, and (row 1998) in the split pane's corner.
        assertEquals(3, Regex(Regex.escape("modifier = Modifier.size(TidalPlayerMetrics.Circle).background(tidalCircleFill, CircleShape),")).findAll(bar).count())
        assertTrue(header.contains(".background(tidalCircleFill, CircleShape)"))
        assertTrue(player.contains("if ((!newDesignPlayer || inSplitPane) &&\n            !LocalIsInPipMode.current &&"))
        assertTrue(player.contains(".offset(y = if (newDesignPlayer) 2.dp else (-8).dp)\n                    .padding(start = 0.dp, end = 0.dp, top = 0.dp, bottom = 0.dp)"))
        assertFalse(player.contains("NEW_DESIGN_CAST") || parts.contains("NEW_DESIGN_CAST"))
        val gmsCast = File(root, "app/src/gms/kotlin/com/music/echo/ui/component/CastButton.kt").readText()
        assertFalse(gmsCast.contains("circleFill"))
        assertTrue(parts.contains("const val CircleFillAlpha = 0.08f"))
        // TIDAL's measured whites, explicit: the app-wide OnGroundMuted / Faint move on their own.
        assertTrue(parts.contains("internal val tidalCircleFill: Color = Color.White.copy(alpha = TidalPlayerMetrics.CircleFillAlpha)"))
        assertTrue(parts.contains("val MutedInk = Color.White.copy(alpha = 0.6f)"))
        assertFalse(parts.contains("OnGroundMuted,") || parts.contains("OnGroundFaint"))
        assertTrue(player.substringAfter("val newDesignFrom: @Composable").substringBefore("val newDesignHeader").contains("color = TidalPlayerMetrics.MutedInk,"))
        assertTrue(parts.contains("val Circle = 48.dp"))
        assertTrue(parts.contains("val SideMargin = 24.dp"))

        // 5. Several artists: two photos and «+N», fanned out on a tap, one photo per artist (initials without one); one
        // artist keeps the single door, and a photo of the fan opens its artist through the same door.
        assertTrue(header.contains("AuraArtistBubbles("))
        assertTrue(header.contains("goToArtistOf(meta)"))
        assertTrue(header.contains("openArtistPage(artist)"))
        assertTrue(player.contains("openArtistPage(named.first())"))
        assertTrue(parts.contains("val shownPhotos = minOf(artists.size, folded)"))
        // Its taps are logged (ActionLogGuardTest), and a picked artist opens only once the popup's window is gone.
        assertTrue(parts.contains("ActionLog.tap(ActionId.PLR_ARTISTS)\n            expanded = true"))
        assertTrue(parts.contains("ActionLog.tap(ActionId.PLR_ARTIST_PICK)\n                                            expanded = false\n                                            picked = artist"))
        assertTrue(parts.contains("if ((fanned || expanded) && picked == null) {"))
        assertTrue(parts.contains("LaunchedEffect(picked) {"))
        assertTrue(parts.contains("text = \"+\$count\","))
        assertTrue(parts.contains("text = artistInitials(artist.name),"))
        assertTrue(parts.contains("onDismissRequest = { expanded = false },"))
        assertTrue("the fan moves while placing, not by recomposing", parts.contains("// Read while placing"))

        // 6. The rows the ⋯ menu puts first.
        val extras = player.substringAfter("val newDesignMenuExtras: @Composable () -> AuraPlayerMenuExtras = extras@{")
            .substringBefore("val openPlayerMenuFromPlayer: () -> Unit = {")
        assertEquals("smart mix (two), download, lyrics, video", 5, Regex("atHand = true").findAll(extras).count())
        assertTrue(menu.contains("if (extras == null) artistAndAlbumRows()"))
        assertTrue(menu.contains("if (extras == null) sleepTimerRow()"))
    }

    @Test
    fun `row 1035, owner 2026-12-09 - icon pill, Cast in the menu, room for many artists and only them while fanned out`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val parts = main("ui/newui/AuraNewDesignPlayerParts.kt")
        val menu = main("ui/newui/AuraPlayerMenu.kt")

        // 1. «que solo sea íconos, no letras»: each half is its icon, named for TalkBack; no words.
        val segment = parts.substringAfter("private fun RowScope.ModeSegment(").substringBefore("\n}\n")
        assertTrue(segment.contains("Icon(imageVector = icon, contentDescription = label, tint = ink, modifier = Modifier.size(18.dp))"))
        assertTrue(segment.contains(".selectable(selected = selected, role = Role.Tab, onClick = onClick)"))
        assertFalse("no words in the pill", segment.contains("Text("))

        // 2. «quítalo del reproductor, que quede en el menú de los tres puntos»: the new design draws no Cast button; its ⋯ has a
        // «Google Cast» row (not at hand) that opens the button's own picker, composed with the player (the local network
        // request outlives the menu). foss has no Cast, so no row; the menu keeps «Transmitiendo a …».
        assertTrue(player.contains("val openCastPicker = if (newDesignPlayer) rememberCastPickerOpener() else null"))
        val extras = player.substringAfter("val newDesignMenuExtras: @Composable () -> AuraPlayerMenuExtras = extras@{")
            .substringBefore("val openPlayerMenuFromPlayer: () -> Unit = {")
        val playback = extras.substringBefore("val song = mutableListOf<AuraPlayerMenuRow>()")
        assertTrue(playback.contains("if (openCastPicker != null && (!inSplitPane || showInlineLyrics)) {\n"))
        assertTrue(playback.contains("playback += AuraPlayerMenuRow(AuraIcons.Cast, stringResource(R.string.google_cast), active = castingReal, onClick = openCastPicker)\n"))
        assertFalse("composed with the player, not inside the menu", extras.contains("rememberCastPickerOpener"))
        assertTrue(player.contains("if ((!newDesignPlayer || inSplitPane) &&\n            !LocalIsInPipMode.current &&"))
        val gmsCast = File(root, "app/src/gms/kotlin/com/music/echo/ui/component/CastButton.kt").readText()
        assertTrue(gmsCast.contains("val onCastClick = rememberCastPickerOpener() ?: return"))
        assertTrue(gmsCast.contains("fun rememberCastPickerOpener(): (() -> Unit)? {"))
        assertTrue(gmsCast.contains("return if (enableGoogleCast) onCastClick else null"))
        val fossCast = File(root, "app/src/foss/kotlin/com/music/echo/ui/component/CastButton.kt").readText()
        assertTrue(fossCast.contains("fun rememberCastPickerOpener(): (() -> Unit)? = null"))
        assertTrue(menu.contains("text = stringResource(R.string.casting_to, castDeviceName ?: \"\"),"))
        for (dir in listOf("values", "values-es")) {
            assertTrue(dir, res("$dir/echo_strings.xml").contains("name=\"google_cast\""))
        }

        // 3. Many artists: the pill keeps the circles' gap from the stack and the speaker (shifting right past a long stack);
        // with the artists fanned out the pill and the speaker fade, and come back when they fold or the bubbles go.
        assertTrue(parts.contains("val PillClearance = CircleGap\n"))
        assertTrue(parts.contains("val start = (leftReserved + TidalPlayerMetrics.PillClearance).roundToPx()"))
        assertTrue(parts.contains("val room = headerWidth - TidalPlayerMetrics.HeaderRightReserved - TidalPlayerMetrics.PillClearance * 2"))
        assertTrue(parts.contains("LaunchedEffect(expanded) { reportExpanded(expanded) }"))
        assertTrue(parts.contains("DisposableEffect(Unit) { onDispose { reportExpanded(false) } }"))
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = { headerModifier ->")
            .substringBefore("val newDesignMenuExtras")
        assertTrue(header.contains("onExpandedChange = { artistsOpen = it },"))
        assertTrue(header.contains("animateFloatAsState(if (artistsOpen) 0f else 1f, AuraMotion.float"))
        assertEquals("the pill and the speaker", 2, Regex(Regex.escape(".graphicsLayer { alpha = behindFan.value }")).findAll(header).count())

        // 4. «Letra» bottom-left and the artist's ⭐ bottom-right of the SONG's cover (new design only; the video card and the
        // open lyrics take that branch's place). A filled ⭐ asks «¿Dejar de seguir a X?» and then unfollows by the chip's own
        // path (Aura and the account); several artists open the chip's chooser. The star reaches the account: plain tap only.
        val cover = player.substringAfter("val coverMeta = mediaMetadata\n").substringBefore("modifier = Modifier.matchParentSize(),")
        assertTrue(cover.contains("if (newDesignPlayer && coverMeta != null) {"))
        assertTrue(cover.contains("AuraCoverCornerButtons("))
        assertTrue(cover.contains("ActionLog.tap(ActionId.PLR_COVER_LYRICS)\n                                showInlineLyrics = true"))
        assertTrue(cover.contains("coverArtists.size > 1 -> {\n                                        followDoor.chooseArtistToFollow(coverMeta.id)\n                                        chooserFromStar = true\n                                    }"))
        assertTrue(cover.contains("firstFollowed -> pendingUnfollow = coverMeta.id to firstArtist"))
        assertTrue(cover.contains("else -> followArtistFromPlayer(firstArtist, false)"))
        val unfollow = player.substringAfter("pendingUnfollow?.takeIf { it.first == mediaMetadata?.id }").substringBefore("pendingFollow?.takeIf")
        assertTrue(unfollow.contains("stringResource(R.string.player_unsubscribe_confirm, artist.name)"))
        assertTrue(unfollow.contains("ActionLog.tap(ActionId.PLR_UNSUBSCRIBE_CONFIRM)\n                        pendingUnfollow = null\n                        followArtistFromPlayer(artist, true)"))
        val corners = parts.substringAfter("internal fun AuraCoverCornerButtons(").substringBefore("private fun CoverCornerButton(")
        assertTrue(corners.contains("firstTap = false,"))
        assertTrue("no buttons on a cover too small for them", corners.contains("val tooSmall = if (clover) side - centre * 2 < AuraSpacing.MinTouchTarget * 2 else side < centre * 4\n        if (tooSmall) return@BoxWithConstraints"))
        for (dir in listOf("values", "values-es", "values-es-rUS")) {
            assertTrue(dir, res("$dir/strings.xml").contains("name=\"player_unsubscribe_confirm\""))
        }

        // 5. «todo lo que marqué lo quiero a la misma altura, para que el nombre de la canción tenga más espacio»: the ❤ and «+»
        // sit at the end of the ARTIST line, at zero layout height (48 dp targets kept, the 51 dp row does not grow), and the
        // title line has the column's whole width. Without an artist line they stay at the row's end. Old design untouched.
        assertTrue(player.contains("val artistLineButtons = newDesignPlayer && meta.artists.any { it.name.isNotBlank() }"))
        assertTrue(player.contains("if (artistLineButtons) {\n"))
        assertTrue(player.contains("modifier = Modifier.height(0.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true),\n                            ) { newDesignLikeAndAdd(Modifier.height(artistBandTouch)) }"))
        assertTrue(player.contains("if (newDesignPlayer) {\n                        // No artist line to sit on: the pair stays at the row's end, centred on the title as before.\n                        if (!artistLineButtons) newDesignLikeAndAdd(Modifier)\n                    } else AuraLikeHeartButton("))
        val titleBlock = player.substringAfter("val titleRowLiked = currentSong?.song?.liked == true").substringBefore("// The artist actions open BELOW the title row")
        assertEquals("the pair is drawn once", 1, Regex(Regex.escape("ActionLog.tap(ActionId.PLR_ADD_PLAYLIST); showChoosePlaylistDialog = true")).findAll(titleBlock).count())
    }

    @Test
    fun `row 1035 review - the star's chooser asks before unfollowing, the star reads every artist, the touch boxes keep to their band, the circles stay on the clover`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val parts = main("ui/newui/AuraNewDesignPlayerParts.kt")

        // #2: opened from the star, a «Suscrito» chip asks «¿Dejar de seguir a …?»; following stays one tap. Every other door to the
        // chooser (the chip, the ⋮ menu) and its closing clear the flag, so they keep their direct tap.
        assertTrue(player.contains("var chooserFromStar by rememberSaveable { mutableStateOf(false) }"))
        val chip = player.substringAfter("if (showSelectArtistDialog && chooserIsCurrent && selectArtistToFollow) {").substringBefore("} else if (showSelectArtistDialog && chooserIsCurrent) {")
        assertTrue(chip.contains("if (followed && chooserFromStar && songId != null) pendingUnfollow = songId to artist\n                            else followArtistFromPlayer(artist, followed)"))
        assertTrue(chip.contains("onDismiss = { showSelectArtistDialog = false; selectArtistToFollow = false; chooserFromStar = false }"))
        assertTrue(chip.contains("firstTap = false,"))
        assertTrue(player.contains("chooseArtistToFollow = { songId ->\n                chooserFromStar = false\n"))
        assertTrue(player.contains("ActionLog.tap(ActionId.PLR_SUBSCRIBE_PICK)\n                                            chooserFromStar = false\n"))
        assertTrue(player.contains("selectArtistToFollow = false\n            chooserFromStar = false\n            showSongPlaylistChooser = false"))
        assertEquals("only the star raises it", 1, Regex(Regex.escape("chooserFromStar = true")).findAll(player).count())

        // #6: the star is the chip's «Suscrito» / «Suscrito a N de M» / «Suscribirme» over ALL the song's artists: filled, half, outline.
        val cover = player.substringAfter("val coverMeta = mediaMetadata\n").substringBefore("modifier = Modifier.matchParentSize(),")
        assertTrue(cover.contains("val coverStar = PlayerArtistFollow.several(coverFollowedEach)"))
        assertTrue(cover.contains("star = if (firstArtist == null) null else coverStar,"))
        assertTrue(cover.contains("R.string.player_artists_some_subscribed,"))
        assertTrue(parts.contains("PlayerArtistFollow.Several.ALL -> Icons.Rounded.Star\n                    PlayerArtistFollow.Several.SOME -> Icons.AutoMirrored.Rounded.StarHalf\n                    PlayerArtistFollow.Several.NONE -> Icons.Rounded.StarBorder"))

        // #3/#4: the heart / plus boxes on the artist line reach only into the gap to the title line and the gap to the timeline.
        assertTrue(player.contains("val artistBandReach = minOf(TIDAL_TITLE_TO_ARTIST, tidal?.titleToSlider ?: 3.dp)"))
        assertTrue(player.contains("val artistBandTouch = (with(LocalDensity.current) { AuraType.NewDesignPlayerArtist.lineHeight.toDp() } + artistBandReach * 2)"))
        // Row 1603: the 👎 left of the heart takes the band too.
        assertEquals("the three buttons take the band", 3, Regex(Regex.escape(".then(touchBox)\n")).findAll(player).count())
        assertTrue("the title row's gap stays the one the band is cut to", player.contains("if (tidal != null) Spacer(Modifier.height(TIDAL_TITLE_TO_ARTIST))"))
        assertTrue("the timeline's gap stays the one the band is cut to", player.contains("Spacer(Modifier.height(tidal?.titleToSlider ?: if (dense) 6.dp else 14.dp))"))

        // #7: with «Portada giratoria» the circles sit inside the clover's innermost circle (Thumbnail's own key, no per-frame work).
        assertTrue(cover.contains("iad1tya.echo.music.constants.RotatingThumbnailKey,"))
        assertTrue(cover.contains("clover = rotatingCover,"))
        assertTrue(parts.contains("internal const val CLOVER_INNER_RADIUS = 0.45f"))
        assertTrue(parts.contains("val centre = if (clover) coverButtonCentreInClover(side) else coverButtonCentre(coverRadius)"))
        assertTrue(main("ui/player/Thumbnail.kt").contains("MaterialShapes.Clover8Leaf.toShape()"))
    }

    @Test
    fun `row 1152, owner 2026-12-13 - the menu repeats nothing the player shows, the most useful first, the rest behind Mas opciones`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val parts = main("ui/newui/AuraNewDesignPlayerParts.kt")
        val menu = main("ui/newui/AuraPlayerMenu.kt")
        val extras = player.substringAfter("val newDesignMenuExtras: @Composable () -> AuraPlayerMenuExtras = extras@{")
            .substringBefore("val openPlayerMenuFromPlayer: () -> Unit = {")

        // «Letra» and «Vídeo / Música» only while the player does not draw its own: the cover's «Letra» (not on the video card,
        // nor on a cover too small for it; the open lyrics close from the header) and the header's «Canción | Vídeo».
        assertTrue(extras.contains("if (!newDesignCoverButtonsDrawn && !showInlineLyrics && !inSplitPane) playback += AuraPlayerMenuRow(AuraIcons.Lyrics,"))
        assertTrue(extras.contains("if (offersVideo && !newDesignPillDrawn && !inSplitPane) {"))
        assertTrue(player.contains("onDrawn = { newDesignCoverButtonsDrawn = it },"))
        assertTrue(player.contains("onDrawn = { newDesignPillDrawn = it },"))
        val corners = parts.substringAfter("internal fun AuraCoverCornerButtons(").substringBefore("private fun CoverCornerButton(")
        assertTrue(corners.contains("if (tooSmall) return@BoxWithConstraints\n        DisposableEffect(Unit) {\n            reportDrawn(true)\n            onDispose { reportDrawn(false) }"))
        val pill = parts.substringAfter("internal fun AuraHeaderPill(").substringBefore("internal fun AuraSongVideoSwitch(")
        assertTrue(pill.contains("DisposableEffect(Unit) { onDispose { reportDrawn(false) } }"))
        assertTrue(pill.contains("val chosen = if (placeable.width <= room) placeable else null\n        onDrawn(chosen != null)"))
        // «Suscribirme» only while the cover's ⭐ is not drawn; «Ver artista» never in the new design (its header photos and the
        // artist line open the artist); «Añadir a una lista» is the «+».
        assertTrue(extras.contains("coverButtons = newDesignCoverButtonsDrawn)"))
        assertTrue(menu.contains("!artistChipsOnPlayer && extras?.coverButtons != true\n        ) {"))
        assertTrue(menu.contains("if (artists.isNotEmpty() && !artistChipsOnPlayer && extras == null) {"))
        // «Iniciar radio» joins the first rows (one body for both designs); search, comments, the split flip and «Minimizar»
        // go behind «Más opciones».
        assertEquals("one «Iniciar radio» body", 1, Regex(Regex.escape("ActionLog.tap(ActionId.PMENU_START_RADIO)")).findAll(menu).count())
        assertTrue(menu.contains("if (extras == null) startRadioRow()\n"))
        assertEquals("search, comments, split, minimize", 4, Regex("more = true").findAll(extras).count())
        // «Más opciones»: the existing string in every language, the window the menu's choosers use, the rest of the menu in it
        // with the extras' own rows first and its sections listed without the accordion.
        assertTrue(menu.contains("label = stringResource(R.string.more_options),"))
        // Review of row 1152: the window is reset when the menu closes, so reopening the menu inside its fade starts without it.
        assertTrue(menu.contains("val menuVisible = LocalMenuState.current.isVisible\n    LaunchedEffect(menuVisible) { if (!menuVisible) showMoreOptions = false }"))
        assertTrue(menu.contains("if (showMoreOptions && extras != null && menuVisible) {\n        ListDialog(onDismiss = { showMoreOptions = false }) { restOfMenu() }"))
        assertTrue(menu.contains("extras?.playback?.forEach { extra -> if (extra.more) extraRow(extra, onDismiss) }"))
        assertEquals("its three sections listed", 3, Regex(Regex.escape("flat = extras != null,")).findAll(menu).count())
        assertTrue(menu.contains("if (flat) {\n        AuraGlassSlab(modifier = Modifier.padding(horizontal = AuraSpacing.Gutter)) { SlabRowsColumn(sectionBody) }"))
        for (file in listOf("values/strings.xml", "values-es/echo_strings.xml", "values-es-rUS/echo_strings.xml")) {
            assertTrue(file, res(file).contains("name=\"more_options\""))
        }
        assertTrue(main("utils/ActionId.kt").contains("PMENU_MORE_OPTIONS(\"UI.PMENU.MORE_OPTIONS\"),"))
    }


    @Test
    fun `row 1998 - the split pane keeps on screen what its previous player had, and its menu repeats none of it`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = { headerModifier ->")
            .substringBefore("val newDesignMenuExtras")
        assertTrue("full view and minimize, also with the lyrics open", header.contains("if (inSplitPane) {\n") && header.contains("playerPaneButtons()"))
        assertTrue(header.indexOf("playerPaneButtons()") < header.indexOf("} else if (showInlineLyrics) {"))
        assertTrue("what is playing from", header.contains("newDesignFrom(true, false)"))
        assertTrue("one body for both headers", player.contains("modifier = headerModifier,\n            ) {\n                playerPaneButtons()"))
        val gate = "if (hasArtists && !newDesignPlayer || newDesignPlayer && inSplitPane) {"
        assertTrue("the chips row", player.contains(gate))
        val chips = player.substringAfter(gate).substringBefore("// ── Vídeo / crossfade chips")
        assertTrue(chips.contains("AuraSleepTimerChip(visible = state.isExpanded)"))
        assertTrue("row 795", chips.contains("AuraOfflinePlaybackChip(playsHere = !isCasting)"))
        assertTrue(chips.contains("text = stringResource(if (videoMode) R.string.music else R.string.video),"))
        assertTrue(chips.contains("showNewDesignComments = true"))
        val bar = player.substringAfter("val newDesignBar: @Composable (Boolean, () -> Unit) -> Unit = { interactive, openQueue ->")
            .substringBefore("// ── LA DISPOSICIÓN").substringAfter("else Row(")
        for (action in listOf("openQueue()", "showNewDesignAudioOutput = true", "showInlineLyrics = !showInlineLyrics", "downloadButton(", "openQuickSearch()", "sharePlaying(it)", "openPlayerMenuFromPlayer()")) {
            assertTrue(action, bar.contains(action))
        }
        val extras = player.substringAfter("val newDesignMenuExtras: @Composable () -> AuraPlayerMenuExtras = extras@{")
            .substringBefore("val openPlayerMenuFromPlayer: () -> Unit = {")
        assertTrue(extras.contains("if (!inSplitPane || paneLyricsForSearch) playback += AuraPlayerMenuRow(AuraIcons.Search"))
        assertTrue(extras.contains("if (!inSplitPane) playback += AuraPlayerMenuRow(AuraIcons.ChevronDown"))
        assertTrue(extras.contains("if (!phoneTrack && !inSplitPane) {"))
        assertTrue("the lyrics always have a button: the cover's, or the row's", bar.contains("if (paneSevenButtons || paneLyricsForSearch) button(AuraIcons.Lyrics,"))
        assertTrue(bar.contains("if (!paneLyricsForSearch) button(AuraIcons.Search,"))
        assertTrue("no empty corner without Cast", header.contains("if (!showInlineLyrics && openCastPicker != null) Spacer("))
        assertTrue("Cast is in the pane's corner, and in the menu while the lyrics take it", extras.contains("if (openCastPicker != null && (!inSplitPane || showInlineLyrics)) {"))
    }

    @Test
    fun `row 2090 - the split pane's rest is the queue's next songs, without the playing one`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val branch = player.substringAfter("val tidalLayout = if (newDesignPlayer) {")
        assertTrue(branch.contains("if (inSplitPane) {\n                            auraPanePlayerLayout("))
        // After the last song the lyrics card rises into that room; without a card the blocks share it.
        assertTrue(branch.contains("canFillSpare = paneHasNext || lyricsUnderCover && !showVideoSurface,"))
        assertTrue("a track change alone recomposes nothing", player.contains("derivedStateOf { playingWindowIndex.value in 0 until queueWindowsForShuffle.lastIndex }"))
        assertTrue(branch.contains("val lyricsCardRaised = if (inSplitPane && lyricsCardShown && !paneHasNext) tidalLayout.spareHeight else 0.dp"))
        assertTrue(branch.contains("video = showVideoSurface,"))
        val upNext = branch.substringAfter("if (tidalLayout.spareHeight > lyricsCardRaised) {").substringBefore("if (lyricsCardShown) {")
        assertTrue(upNext.contains("AuraWideQueuePane(\n                                        upNextOnly = true,\n                                        scrollable = false,"))
        val queue = main("ui/newui/AuraQueue.kt").substringAfter("internal fun AuraWideQueuePane(")
        assertTrue(queue.contains("is AuraQueueEntry.Song -> entry.queueIndex > currentWindowIndex"))
        assertTrue("the wide player's column keeps the whole queue", queue.contains("!upNextOnly || when (entry) {"))
    }
}
