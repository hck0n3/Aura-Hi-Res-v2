package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWNE7 — owner 2026-12-06: «Abajo de las playlist donde salen artistas destacados no siempre cargan todas las
 * portadas» and «En cualquier lado que deba cargar portadas de mi app tiene que cargarlas». An artist without a channel id gets a
 * photo by name; a failed lookup or cover is asked again on an event (shown again, network back), once, never in a loop.
 */
class ArtistPhotoByNameGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió: actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `a failure is asked again only on another network or after the wait, an answer clears it`() {
        val gate = PhotoRetryGate(retryAfterMs = 60_000)
        assertTrue(gate.mayTry("a", epoch = 1, nowMs = 0))
        gate.failed("a", epoch = 1, nowMs = 1_000)
        assertFalse(gate.mayTry("a", epoch = 1, nowMs = 30_000))
        assertTrue("the network came back", gate.mayTry("a", epoch = 2, nowMs = 30_000))
        assertTrue("a minute later", gate.mayTry("a", epoch = 1, nowMs = 61_000))
        assertTrue("other keys are not held", gate.mayTry("b", epoch = 1, nowMs = 30_000))
        gate.settled("a")
        assertTrue(gate.mayTry("a", epoch = 1, nowMs = 2_000))
        assertEquals(60_000L, PhotoRetryGate.RETRY_AFTER_MS)
    }

    @Test
    fun `by name - library first, exact channel name, bounded, kept on disk, nothing offline or with data saver, no logs`() {
        val s = main("utils/ArtistPhotoByName.kt")
        val lookup = s.substringAfter("private suspend fun lookupOnIo(").substringBefore("\n    }\n")
        // The library's own photo first, no request.
        assertTrue(lookup.indexOf("database.artistPhotoByName(trimmed)") < lookup.indexOf("PlayerArtistFollow.canResolveByName(trimmed)"))
        assertTrue(lookup.indexOf("kept(context, key)?.let { return it }") < lookup.indexOf("if (!NetworkState.online.value) return Answer.NotNow"))
        assertTrue(lookup.contains("if (dataSaver == true) return Answer.NotNow"))
        assertTrue(lookup.contains("if (!gate.mayTry(key, NetworkState.epoch.value, SystemClock.elapsedRealtime())) return Answer.NotNow"))
        assertTrue(lookup.contains("searches.withPermit {\n            kept(context, key) ?: search(context, key, trimmed)"))
        assertTrue(s.contains("private const val CONCURRENT = 2"))
        assertTrue(s.contains("private const val TTL_MS = 7L * 24 * 60 * 60 * 1000"))
        assertTrue(s.contains("private const val FILE = \"artist_photo_by_name.json\""))
        // Row 646's rule: EXACTLY that name, never a partial match; a failed search is no answer.
        val search = s.substringAfter("private suspend fun search(").substringBefore("\n    }\n")
        assertTrue(search.contains(".firstOrNull { ArtistNameMatching.normalize(it.title) == key }"))
        assertTrue(search.contains("gate.failed(key, epoch, SystemClock.elapsedRealtime())\n                return Answer.NotNow"))
        assertTrue(search.contains("remember(context, key, photo)"))
        // A row only gets a photo while it has none.
        assertTrue(s.contains("?.takeIf { it.thumbnailUrl.isNullOrBlank() }"))
        assertFalse(s.contains("Timber.") || s.contains("AppLogger"))
        assertTrue(
            main("db/DatabaseDao.kt").contains(
                "SELECT thumbnailUrl FROM artist WHERE name = :name COLLATE NOCASE AND thumbnailUrl IS NOT NULL AND thumbnailUrl != '' LIMIT 1",
            ),
        )
    }

    @Test
    fun `own lists - an artist is settled only by an answer, and asked again when shown or the network changes`() {
        val vm = main("viewmodels/LocalPlaylistViewModel.kt")
        assertFalse("marked as tried before the request", vm.contains("if (!attempted.add(artist.id)) continue"))
        assertTrue(vm.contains("combine(featuredArtists, NetworkState.online, NetworkState.epoch, featuredArtistsShown)"))
        assertTrue(vm.contains("if (ArtistPhotoByName.fill(context, database, artist) != ArtistPhotoByName.Answer.NotNow) settled += artist.id"))
        assertTrue(vm.contains("gate.failed(artist.id, epoch, SystemClock.elapsedRealtime())"))
        val ui = main("ui/screens/playlist/AddMusicComponents.kt")
        assertTrue(ui.contains("LaunchedEffect(viewModel) { viewModel.onFeaturedArtistsShown() }"))
        // The glyph is always under the photo: a failed or missing photo is never an empty circle.
        val item = ui.substringAfter("private fun FeaturedArtistItem(").substringBefore("Spacer(Modifier.height(6.dp))")
        assertTrue(item.indexOf("painterResource(R.drawable.artist)") in 0 until item.indexOf("AuraStableCoverImage("))
        assertFalse(item.contains("} else {"))
    }

    @Test
    fun `other platforms' lists, library artists and stats ask again what failed, and look up by name what has no channel`() {
        val footer = main("viewmodels/ExternalListFooter.kt")
        assertTrue(footer.contains("if (songs == loadedSongs) refillPhotos()"))
        assertTrue(footer.contains("ArtistPhotoByName.lookup(context, database, artist.title)"))
        assertTrue(footer.contains("ArtistPhotoByName.Answer.NotNow -> null"))
        assertTrue(footer.contains("photoRetries.failed(id, epoch, SystemClock.elapsedRealtime())"))
        assertTrue(footer.contains("combine(NetworkState.online, NetworkState.epoch) { online, _ -> online }.drop(1).collect { online -> if (online) refillPhotos() }"))
        val library = main("viewmodels/LibraryViewModels.kt")
        assertFalse("every candidate marked before take(10)", library.contains("&& refreshedArtistsThisSession.add(it.id)"))
        assertTrue(library.contains("refreshRetries.failed(artist.id, epoch, SystemClock.elapsedRealtime())"))
        val stats = main("viewmodels/StatsViewModel.kt")
        assertTrue(stats.contains("for (artist in artists.map { it.artist }.filter { !it.isYouTubeArtist }.take(10)) {"))
    }

    @Test
    fun `a cover that failed tries the caller's other picture once, then the original once more on an event`() {
        val s = main("ui/newui/AuraContent.kt")
        val image = s.substringAfter("fun AuraStableCoverImage(").substringBefore("/** Upgrade ytimg URLs")
        assertTrue(image.contains("fallbackUrl: String? = null,"))
        assertEquals(2, Regex(Regex.escape("onError = { failed() },")).findAll(image).count())
        assertTrue(image.contains("?.takeIf { !fallbackTried && it != url?.let(::upgradeAuraYoutubeCover) }"))
        assertTrue(image.contains("if (url != null && loadUrl == null && failedAtMs != 0L && !retried) {"))
        assertTrue(image.contains("NetworkState.epoch.first { it != failedEpoch }"))
        assertTrue(image.contains("if (SystemClock.elapsedRealtime() - failedAtMs >= PhotoRetryGate.RETRY_AFTER_MS) retryOriginal()"))
        // Bounded: the one retry is spent for good.
        assertTrue(image.substringAfter("fun retryOriginal() {").substringBefore("}").contains("retried = true"))
        assertTrue(s.contains("fallbackUrl = youtubeCoverOrFallback(seed, null),"))
    }
}
