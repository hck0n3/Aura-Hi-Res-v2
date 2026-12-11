package iad1tya.echo.music.feature.radio

import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

/**
 * Second automatic live-radio catalog: AirwaveDB (CC0 station/stream metadata).
 *
 * Source: https://github.com/AirwaveDB/api — generated JSON from AirwaveDB/database + streams.
 * Most rows originate from RadioBrowser; ~7k add `verified-radio-streams`. Aura keeps RadioBrowser
 * as the primary live API and merges AirwaveDB country slices that fit the download budget.
 */
internal class AirwaveDbApi(
    private val client: OkHttpClient = defaultClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
) {
    suspend fun stationsForCountry(
        countryCode: String,
        category: RadioCategory = RadioCategory.Popular,
        limit: Int = 32,
        offset: Int = 0,
    ): List<RadioStation> = withContext(Dispatchers.IO) {
        val code = countryCode.trim().lowercase(Locale.ROOT).take(2)
        if (!SAFE_COUNTRY.matches(code)) return@withContext emptyList()
        val body = try {
            execute("v1/countries/$code.json", MAX_COUNTRY_BYTES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            return@withContext emptyList()
        }
        val stations = JSONObject(body).optJSONArray("stations") ?: return@withContext emptyList()
        val wanted = category.airwaveCategoryId
        val mapped = ArrayList<RadioStation>(minOf(stations.length(), limit + offset))
        for (index in 0 until stations.length()) {
            val station = stations.optJSONObject(index)?.toAirwaveRadioStation() ?: continue
            if (wanted != null && station.tags.none { it.equals(wanted, ignoreCase = true) }) continue
            mapped.add(station)
        }
        val from = offset.coerceAtLeast(0)
        if (from >= mapped.size) emptyList() else mapped.drop(from).take(limit.coerceIn(1, MAX_PAGE))
    }

    private suspend fun execute(path: String, maxBytes: Int): String {
        val url = "$baseUrl/${path.trimStart('/')}"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        client.await(request).use { response ->
            if (!response.isSuccessful) error("AirwaveDB HTTP ${response.code}")
            val body = response.body ?: error("AirwaveDB empty body")
            return body.readBoundedUtf8(maxBytes)
        }
    }

    private companion object {
        const val DEFAULT_BASE_URL = "https://raw.githubusercontent.com/AirwaveDB/api/main"
        const val USER_AGENT = "AuraHiRes/1.0 (Android; Live Radio; AirwaveDB)"
        const val MAX_COUNTRY_BYTES = 2_500_000
        const val MAX_PAGE = 64
        val SAFE_COUNTRY = Regex("^[a-z]{2}$")

        fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .callTimeout(35, TimeUnit.SECONDS)
                .build()
    }
}

/** Maps Aura browse chips onto AirwaveDB category ids (null = no category filter). */
internal val RadioCategory.airwaveCategoryId: String?
    get() = when (this) {
        RadioCategory.Popular, RadioCategory.Worldwide, RadioCategory.Music -> null
        RadioCategory.Rock -> "rock"
        RadioCategory.Jazz -> "jazz"
        RadioCategory.News -> "news"
    }

/**
 * Prefer the RadioBrowser UUID when AirwaveDB lists one, so merges dedupe against the primary API.
 * Stations that only exist in `verified-radio-streams` keep the stable `awb_` id.
 */
internal fun JSONObject.toAirwaveRadioStation(): RadioStation? {
    val awbId = optString("id").trim()
    if (awbId.isBlank()) return null
    val name = optString("name").trim()
    if (name.length !in 2..160) return null
    val countryCode = optString("country").trim().uppercase(Locale.ROOT)
    val languages = optStringList("languages")
    val categories = optStringList("categories")
    val tags = (optStringList("tags") + categories).distinct()
    val streams = optJSONArray("streams") ?: return null
    val stream = pickAirwaveStream(streams) ?: return null
    val url = stream.optString("url").trim()
    if (url.isBlank()) return null
    val rbUuid = radioBrowserUuid(stream)
    val uuid = rbUuid ?: awbId
    val verifiedBoost = if (stream.optJSONArray("sources")?.toStringList()
            ?.any { it.equals("verified-radio-streams", true) } == true
    ) {
        50
    } else {
        0
    }
    return RadioStation(
        uuid = uuid,
        name = name,
        streamUrl = url,
        resolvedStreamUrl = url,
        faviconUrl = optString("favicon").trim(),
        homepageUrl = optString("homepage").trim(),
        country = countryCode,
        countryCode = countryCode,
        language = languages.firstOrNull().orEmpty(),
        tags = tags,
        codec = stream.optString("codec").trim().uppercase(Locale.ROOT),
        bitrateKbps = stream.optInt("bitrate", 0).coerceAtLeast(0),
        votes = verifiedBoost,
        clickCount = 0,
        lastCheckOk = stream.optBoolean("lastCheckOk", true),
    )
}

private fun pickAirwaveStream(streams: JSONArray): JSONObject? {
    var best: JSONObject? = null
    var bestScore = Long.MIN_VALUE
    for (index in 0 until streams.length()) {
        val stream = streams.optJSONObject(index) ?: continue
        if (!stream.optBoolean("lastCheckOk", true)) continue
        val url = stream.optString("url").trim()
        if (!RadioUrlPolicy.isAllowed(url)) continue
        if (isRadioPlaylistUrl(url)) continue
        val https = if (url.startsWith("https://", true)) 2_000L else 0L
        val bitrate = stream.optInt("bitrate", 0).coerceIn(0, 512).toLong()
        val verified = if (stream.optJSONArray("sources")?.toStringList()
                ?.any { it.equals("verified-radio-streams", true) } == true
        ) {
            5_000L
        } else {
            0L
        }
        val score = verified + https + bitrate
        if (score > bestScore) {
            bestScore = score
            best = stream
        }
    }
    return best
}

private fun radioBrowserUuid(stream: JSONObject): String? {
    val sources = stream.optJSONArray("sources")?.toStringList().orEmpty()
    if (sources.none { it.equals("radio-browser", true) }) return null
    val ids = stream.optJSONArray("sourceIds")?.toStringList().orEmpty()
    return ids.firstOrNull { RADIO_BROWSER_UUID.matches(it) }
}

private val RADIO_BROWSER_UUID = Regex("^[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}$")

private fun JSONObject.optStringList(key: String): List<String> =
    optJSONArray(key)?.toStringList().orEmpty()

private fun JSONArray.toStringList(): List<String> = buildList(length()) {
    for (index in 0 until length()) {
        optString(index).trim().takeIf { it.isNotEmpty() }?.let(::add)
    }
}

private suspend fun OkHttpClient.await(request: Request): Response = suspendCancellableCoroutine { continuation ->
    val call = newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: java.io.IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) continuation.resume(response) else response.close()
        }
    })
}

private fun okhttp3.ResponseBody.readBoundedUtf8(maxBytes: Int): String {
    if (contentLength() > maxBytes) error("AirwaveDB response too large")
    byteStream().use { input ->
        val output = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) error("AirwaveDB response too large")
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
