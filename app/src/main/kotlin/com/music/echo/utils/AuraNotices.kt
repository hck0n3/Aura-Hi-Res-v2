package iad1tya.echo.music.utils

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One of Aura's own notices (row 2031, owner 2026-12-22, option «A · En tu foto»). [route] is what its tap opens, the same as
 * its Android notification's. [seen]: the account menu was opened with it there; [announced]: its capsule was already shown.
 */
data class AuraNotice(
    val id: String,
    val kind: Kind,
    val title: String,
    val body: String,
    val route: String,
    val image: String? = null,
    val at: Long = 0L,
    val seen: Boolean = false,
    val announced: Boolean = false,
) {
    enum class Kind { RELEASE, SAVED, WEEK, UPDATE, IMPORT }
}

/** The list's rules, pure for the tests: newest first, one per id, at most [MAX], none older than [TemporaryNotices.LIFETIME_MS]. */
internal object AuraNoticeRules {
    const val MAX = 5

    fun alive(list: List<AuraNotice>, now: Long): List<AuraNotice> =
        list.filter { now - it.at in 0L until TemporaryNotices.LIFETIME_MS }.sortedByDescending { it.at }.take(MAX)

    fun add(list: List<AuraNotice>, notice: AuraNotice, now: Long): List<AuraNotice> =
        alive(listOf(notice.copy(at = now)) + list.filterNot { it.id == notice.id }, now)

    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    fun encode(list: List<AuraNotice>): String = list.joinToString("\n") { n ->
        listOf(
            n.at.toString(), n.kind.name, if (n.seen) "1" else "0", if (n.announced) "1" else "0",
            clean(n.id), clean(n.route), clean(n.image.orEmpty()), clean(n.title), clean(n.body),
        ).joinToString("\t")
    }

    /** Malformed lines are dropped, never thrown on. */
    fun decode(stored: String): List<AuraNotice> = stored.split('\n').mapNotNull { line ->
        val p = line.split('\t')
        if (p.size != 9) return@mapNotNull null
        AuraNotice(
            at = p[0].toLongOrNull() ?: return@mapNotNull null,
            kind = AuraNotice.Kind.entries.firstOrNull { it.name == p[1] } ?: return@mapNotNull null,
            seen = p[2] == "1",
            announced = p[3] == "1",
            id = p[4],
            route = p[5],
            image = p[6].ifEmpty { null },
            title = p[7],
            body = p[8],
        )
    }
}

/**
 * The notices the account menu lists, the photo's dot and the capsule read. On this phone only, no network and no polling: a
 * worker or the app posts one, and they leave on their own after a day. The guest has their own, empty list. Nothing here is
 * logged (rule 4: titles and artists).
 */
object AuraNotices {
    private const val PREFS = "aura_notices"
    private const val KEY = "list"

    const val ID_UPDATE = "update"
    const val ID_UPDATED = "updated"
    const val ID_WEEK = "week"
    const val ID_IMPORT = "import"

    private val lock = Any()
    private var loaded = false
    private val _items = MutableStateFlow<List<AuraNotice>>(emptyList())
    val items: StateFlow<List<AuraNotice>> = _items.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)

    private fun change(context: Context, transform: (List<AuraNotice>, Long) -> List<AuraNotice>) = synchronized(lock) {
        val before = if (loaded) _items.value else AuraNoticeRules.decode(prefs(context).getString(KEY, null).orEmpty())
        val now = System.currentTimeMillis()
        val after = transform(AuraNoticeRules.alive(before, now), now)
        if (!loaded || after != before) {
            loaded = true
            _items.value = after
            if (after != before) prefs(context).edit().putString(KEY, AuraNoticeRules.encode(after)).apply()
        }
    }

    /** Reads the stored list the first time and drops what expired. */
    fun refresh(context: Context) = change(context) { list, _ -> list }

    fun post(context: Context, notice: AuraNotice) = change(context) { list, now -> AuraNoticeRules.add(list, notice, now) }

    fun remove(context: Context, id: String) = change(context) { list, _ -> list.filterNot { it.id == id } }

    /** The Android notification of a notice was tapped: what it told is open now, so it leaves the list too. */
    fun removeByRoute(context: Context, route: String) = change(context) { list, _ -> list.filterNot { it.route == route } }

    fun clear(context: Context) = change(context) { _, _ -> emptyList() }

    fun markSeen(context: Context) = change(context) { list, _ -> list.map { it.copy(seen = true, announced = true) } }

    fun markAnnounced(context: Context) = change(context) { list, _ -> list.map { it.copy(announced = true) } }
}
