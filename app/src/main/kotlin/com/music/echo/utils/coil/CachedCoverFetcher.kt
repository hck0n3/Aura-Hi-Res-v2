package iad1tya.echo.music.utils.coil

import coil3.ImageLoader
import coil3.Uri
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.network.NetworkFetcher
import coil3.request.CachePolicy
import coil3.request.Options
import coil3.size.Size
import coil3.toUri
import iad1tya.echo.music.ui.utils.COVER_LIST_BUCKET
import iad1tya.echo.music.ui.utils.COVER_LIST_BUCKET_LEAN
import iad1tya.echo.music.ui.utils.COVER_PLAYER_BUCKET
import iad1tya.echo.music.ui.utils.COVER_PLAYER_BUCKET_LEAN
import kotlinx.coroutines.CancellationException

/**
 * Row 2100 (owner 2026-12-21, data saving): a cover already on disk in another size is not downloaded again. The size is part of a
 * Google image URL and the URL is the disk key, so the player's 1200/2048 px file, the lists' 544 px one and a screen's raw
 * `=w226-h226` were separate downloads of one picture. Before the network, the same picture is looked up in the renditions
 * the app itself asks for, never a smaller or lower-quality one; with none on disk it answers null and Coil goes on to the network.
 */
internal object CoverRenditions {
    private val SQUARE = Regex("""^(https://(?:lh\d+|yt3)\.googleusercontent\.com/[^=?#]+)=w(\d+)-h(\d+)(?:-p)?-l(\d+)-rj$""")

    /** The square files the app asks for (`resize`, `resizePlayerCover`), as (px, JPEG quality), smallest first. */
    private val KNOWN = listOf(
        COVER_LIST_BUCKET_LEAN to 90,
        COVER_LIST_BUCKET to 90,
        COVER_PLAYER_BUCKET_LEAN to 90,
        COVER_PLAYER_BUCKET to 90,
        COVER_PLAYER_BUCKET to 95,
        2048 to 95,
    )

    /**
     * The other URLs whose file can stand in for [url], best first (the smallest that is enough); empty for any other image.
     * [exactSize]: the request decodes at the file's own size, so nothing above the player's 1200 px fits (memory).
     */
    fun standIns(url: String, exactSize: Boolean): List<String> {
        val (base, w, h, q) = SQUARE.matchEntire(url)?.destructured ?: return emptyList()
        val side = w.toIntOrNull() ?: return emptyList()
        val quality = q.toIntOrNull() ?: return emptyList()
        if (w != h) return emptyList()
        return KNOWN
            .filter { (px, jpeg) -> jpeg >= quality && px >= side && (!exactSize || px <= maxOf(side, COVER_PLAYER_BUCKET)) }
            .map { (px, jpeg) -> "$base=w$px-h$px-p-l$jpeg-rj" }
            .filter { it != url }
    }
}

internal class CachedCoverFetcher(
    private val url: String,
    private val standIns: List<String>,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val network: Fetcher.Factory<Uri>,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        if (onDisk(url)) return null
        val diskOnly = options.copy(networkCachePolicy = CachePolicy.DISABLED)
        for (standIn in standIns) {
            if (!onDisk(standIn)) continue
            try {
                network.create(standIn.toUri(), diskOnly, imageLoader)?.fetch()?.let { return it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A stored error answer or an unreadable file: the next one, then the network.
            }
        }
        return null
    }

    private fun onDisk(key: String): Boolean = imageLoader.diskCache?.openSnapshot(key)?.use { true } ?: false

    class Factory(private val network: NetworkFetcher.Factory) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (!options.diskCachePolicy.readEnabled || options.diskCacheKey != null) return null
            val url = data.toString()
            val standIns = CoverRenditions.standIns(url, exactSize = options.size == Size.ORIGINAL)
            return if (standIns.isEmpty()) null else CachedCoverFetcher(url, standIns, options, imageLoader, network)
        }
    }
}
