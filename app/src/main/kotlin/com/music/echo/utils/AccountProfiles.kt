package iad1tya.echo.music.utils

import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import com.music.innertube.YouTube
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.constants.AccountChannelHandleKey
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.AccountNameKey
import iad1tya.echo.music.constants.DataSyncIdKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.db.MusicDatabaseEntryPoint
import iad1tya.echo.music.playback.MusicService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import java.util.UUID
import kotlin.system.exitProcess

/**
 * Every Google account has its own library (owner 2026-12-26: «al iniciar sesión en Aura sale todo mi contenido de mi correo personal
 * en otro usuario»). The library, history, likes, playlists, settings, clouds, downloads and what Aura learned used to belong to the
 * phone: signing out with «mantener datos» and signing in with another account handed them all to whoever came next.
 *
 * Nothing in the app chooses between accounts: the files of the account in use are always the usual ones (`song.db`, the settings, the
 * preferences, the files dir), and those of the others wait in `no_backup/accounts/<profile>`. Signing in with another account
 * ([handOver]) writes down which one is next and restarts the app; [resume] exchanges the files in `App.attachBaseContext`, before
 * anything is opened. Only renames inside the app's own storage: no copy, nothing deleted, and one cut short goes on at the next start.
 *
 * What belongs to the phone and not to a person ([staysOnPhone]: the licence, the sound of each output, the logs, the shared caches)
 * never moves. Guest mode ([GuestProfile]) is on top of this: the guest's owner is the account in use.
 */
object AccountProfiles {
    internal const val DIR = "accounts"
    private const val STATE_FILE = "state.txt"

    /** The profile of the files that were there before there were profiles. */
    internal const val FIRST = "first"
    private const val TAG = "AccountProfiles"
    private const val SESSION = "session:"

    /**
     * [active] is the profile whose files are in place, [next] the one a restart must bring, [out] that the files of [active] are all
     * put away already, and [names] what each profile's account is known by ([namesOf]).
     */
    internal data class State(
        val active: String = FIRST,
        val next: String? = null,
        val out: Boolean = false,
        val names: Map<String, Set<String>> = emptyMap(),
    )

    // ── Which account is it ───────────────────────────────────────────────────────────────────────

    /**
     * What an account is known by, as short hashes with their kind in front (never the email or the handle themselves). YouTube leaves
     * some of them out (no handle without a channel, not always the email), so every one it gives is kept ([isSame]).
     */
    internal fun namesOf(cookie: String?, handle: String?, email: String?, name: String?, dataSyncId: String?): Set<String> = buildSet {
        hashOf(handle)?.let { add("handle:$it") }
        hashOf(email)?.let { add("mail:$it") }
        hashOf(dataSyncId)?.let { add("sync:$it") }
        hashOf(name)?.let { add("name:$it") }
        cookie?.split(';')?.map { it.trim() }?.firstOrNull { it.startsWith("SAPISID=") }?.let { hashOf(it) }?.let { add(SESSION + it) }
    }

    /** The sign-in page answers "undefined" for what it does not know: that is nobody's name. */
    private fun hashOf(text: String?): String? = ImportFollowsAccounts.tagOf(text?.takeUnless { it.trim() in NOTHING })

    private val NOTHING = setOf("undefined", "null")

    private val OWN_KINDS = setOf("handle", "mail", "sync")

    /** Whether [known] and [arriving] are one account for sure: the handle, the email, the channel or the session in common. */
    internal fun isSame(known: Set<String>, arriving: Set<String>): Boolean = known.any { it in arriving && !it.startsWith("name:") }

    /** Whether the two have a handle, an email or a channel to compare. Without one nothing tells them apart: not even the same name. */
    private fun comparable(known: Set<String>, arriving: Set<String>): Boolean {
        fun kinds(names: Set<String>) = names.map { it.substringBefore(':') }.filter { it in OWN_KINDS }.toSet()
        return kinds(known).any { it in kinds(arriving) }
    }

    /** Whether nothing that outlives a session is known of the account of the library in use. */
    internal fun isNameless(state: State): Boolean = state.names[state.active].orEmpty().none { it.substringBefore(':') in OWN_KINDS }

    /** Whose library is it: [profile] for sure (null: none, it gets a new one), or one of [unsure], which only the person can tell. */
    internal data class Match(val profile: String?, val unsure: List<String> = emptyList())

    /**
     * The profile of [arriving]. A library nobody is known to own is taken by whoever arrives only while it is [empty]. In any other
     * doubt the person is asked: a library shown to somebody else cannot be taken back, and one put away for good is lost to its owner.
     */
    internal fun match(state: State, arriving: Set<String>, empty: Boolean): Match {
        val all = listOf(state.active) + (state.names.keys - state.active)
        all.firstOrNull { isSame(state.names[it].orEmpty(), arriving) }?.let { return Match(it) }
        if (empty && isNameless(state)) return Match(state.active)
        return Match(null, all.filterNot { (empty && it == state.active) || comparable(state.names[it].orEmpty(), arriving) })
    }

    // ── The files ─────────────────────────────────────────────────────────────────────────────────

    private val PLACES = listOf("shared_prefs", "databases", "files", "no_backup")

    /** Preferences of the phone: the licence, the profiles, the install and update marks, the sound of each output, the servers in use. */
    private val PHONE_PREFS = setOf(
        "jr_license", GuestProfile.PREFS, "aura_install_marker", "update_install_marker", "update_settings", "settings",
        "echomusic_settings", "echo_eq_prefs", "eq_device_profiles", "nanosonic_eq_profiles",
        "aura_edge", "notice_taps", "image_loader_prefs", "player_cache_prefs", "WebViewChromiumPrefs",
    )

    private val PHONE_FILES = setOf("logs", "coil", "autoeq_index.tsv", "profileInstalled")
    private val PHONE_FILE_PREFIXES = listOf("cipher_", "player_configs_cache", "shazam_recognition_config_cache", "changelog_cache_")
    private val PHONE_NO_BACKUP = setOf(DIR, "sound_metered_budget.txt")

    /** Whether [name], an entry of [place], is the phone's and stays where it is whoever signs in. Anything not known is a person's. */
    internal fun staysOnPhone(place: String, name: String): Boolean = when (place) {
        "shared_prefs" -> name.removeSuffix(".bak").removeSuffix(".xml").let { it in PHONE_PREFS || it.startsWith("com.google.") }
        "files" -> name in PHONE_FILES || PHONE_FILE_PREFIXES.any { name.startsWith(it) }
        "no_backup" -> name in PHONE_NO_BACKUP || name.startsWith("androidx.work") || name.startsWith("com.google.")
        else -> name.startsWith("androidx.work") || name.startsWith("com.google.") || name.startsWith("google_")
    }

    private fun root(dataDir: File) = File(dataDir, "no_backup/$DIR")

    /** Where the files of [profile] wait while another account is in use. */
    internal fun waiting(dataDir: File, profile: String) = File(root(dataDir), profile)

    /** SQLite's companions of a database: apart from it they are lost, and with another one they break it. */
    private val COMPANIONS = listOf("-wal", "-shm", "-journal")

    private fun mainName(name: String) = COMPANIONS.firstOrNull { name.endsWith(it) }?.let { name.removeSuffix(it) } ?: name

    /**
     * Moves every personal file from under [from] to under [to]; a database and its companions go together or not at all. One already
     * there is set aside under another name, never replaced.
     */
    private fun move(from: File, to: File) {
        for (place in PLACES) {
            val entries = File(from, place).listFiles().orEmpty().filterNot { staysOnPhone(place, it.name) }
            if (entries.isEmpty()) continue
            val dest = File(to, place).apply { mkdirs() }
            for ((main, group) in entries.groupBy { mainName(it.name) }) {
                val stamp = "aside${System.nanoTime()}"
                // Without the database only what was left of an exchange cut short remains: the database went first.
                val whole = group.any { it.name == main }
                (if (whole) (listOf("") + COMPANIONS).map { main + it } else group.map { it.name }).map { File(dest, it) }.filter { it.exists() }.forEach {
                    check(it.renameTo(File(dest, "${it.name}.$stamp"))) { "cannot set aside" }
                }
                val moved = mutableListOf<File>()
                for (entry in group.sortedBy { it.name.length }) {
                    if (entry.renameTo(File(dest, entry.name))) {
                        moved += entry
                    } else {
                        moved.forEach { File(dest, it.name).renameTo(it) }
                        error("cannot move")
                    }
                }
            }
        }
    }

    /**
     * Brings the files of the account that signed in, or finishes an exchange that was cut short. Called in `App.attachBaseContext` of
     * the main process, before any store is opened. When the files in use cannot be put away everything stays as it was; if not even
     * that can be done, the next start goes on bringing them back.
     */
    fun resume(dataDir: File) {
        val state = runCatching { read(dataDir) }.getOrNull() ?: return
        val next = state.next ?: return
        if (!state.out) {
            val away = waiting(dataDir, state.active)
            try {
                move(dataDir, away)
                write(dataDir, state.copy(out = true))
            } catch (_: Exception) {
                val back = runCatching { move(away, dataDir) }.isSuccess
                runCatching { write(dataDir, if (back) state.copy(next = null) else state.copy(next = state.active, out = true)) }
                return
            }
        }
        runCatching {
            // A video cache Android may empty: its index is in a database that moves, and would name another account's files.
            File(dataDir, "cache/artist_video").deleteRecursively()
            move(waiting(dataDir, next), dataDir)
            write(dataDir, state.copy(active = next, next = null, out = false))
        }
    }

    internal fun read(dataDir: File): State {
        val file = File(root(dataDir), STATE_FILE)
        if (!file.isFile) return State()
        val lines = file.readLines()
        check(lines.any { it.startsWith("active ") }) { "the profiles cannot be read" }
        var state = State()
        lines.forEach { line ->
            val words = line.split(' ').filter { it.isNotEmpty() }
            val value = words.getOrNull(1) ?: return@forEach
            state = when (words[0]) {
                "active" -> state.copy(active = value)
                "next" -> state.copy(next = value)
                "out" -> state.copy(out = true)
                "profile" -> state.copy(names = state.names + (value to words.drop(2).toSet()))
                else -> state
            }
        }
        return state
    }

    internal fun write(dataDir: File, state: State) {
        val dir = root(dataDir).apply { mkdirs() }
        val temp = File(dir, "$STATE_FILE.tmp")
        temp.outputStream().use { out ->
            val text = buildString {
                appendLine("active ${state.active}")
                state.next?.let { appendLine("next $it") }
                if (state.out) appendLine("out yes")
                state.names.forEach { (profile, names) -> appendLine("profile $profile ${names.joinToString(" ")}") }
            }
            out.write(text.toByteArray())
            out.fd.sync()
        }
        check(temp.renameTo(File(dir, STATE_FILE))) { "cannot save the profiles" }
    }

    // ── Signing in ────────────────────────────────────────────────────────────────────────────────

    /** Writes down whose the library in use is, while its account is signed in: after a sign-out there would be nothing to tell it by. */
    suspend fun remember(context: Context) {
        if (GuestProfile.active) return
        runCatching { writeOwner(context) }
            .onFailure { Timber.tag(TAG).w("ACCOUNT_PROFILE owner not saved: %s", it.javaClass.simpleName) }
    }

    private suspend fun writeOwner(context: Context) {
        val settings = context.dataStore.data.first()
        val names = if (isLoggedCookie(settings[InnerTubeCookieKey])) {
            namesOf(
                settings[InnerTubeCookieKey], settings[AccountChannelHandleKey], settings[AccountEmailKey], settings[AccountNameKey],
                settings[DataSyncIdKey],
            )
        } else {
            // Signed out before there were profiles: the account the import lists were answered for (row 808).
            settings[ImportFollowsAccounts.OwnerKey]?.let { setOf("mail:$it") }.orEmpty()
        }
        withContext(Dispatchers.IO) { claim(context.applicationContext.dataDir, names, signedIn = isLoggedCookie(settings[InnerTubeCookieKey])) }
    }

    /**
     * A sign-in whose answer never came leaves a session nobody knows the account of, and the next sign-in could not tell whose the
     * library is. YouTube is asked again at the start, a few times, only while that is so.
     */
    suspend fun identify(context: Context) {
        remember(context)
        if (GuestProfile.active) return
        for (wait in IDENTIFY_AFTER_MS) {
            delay(wait)
            val cookie = context.dataStore.data.first()[InnerTubeCookieKey]
            if (!isLoggedCookie(cookie)) return
            val state = withContext(Dispatchers.IO) { runCatching { read(context.applicationContext.dataDir) }.getOrNull() } ?: return
            if (state.next != null || !isNameless(state)) return
            // Only the answer to the stored session: a sign-in under way puts its own in place for a moment.
            if (YouTube.cookie != cookie) continue
            val info = YouTube.accountInfo().getOrNull() ?: continue
            if (YouTube.cookie != cookie) continue
            context.dataStore.edit {
                if (it[InnerTubeCookieKey] != cookie) return@edit
                it[AccountNameKey] = info.name
                it[AccountEmailKey] = info.email.orEmpty()
                it[AccountChannelHandleKey] = info.channelHandle.orEmpty()
            }
            remember(context)
            return
        }
    }

    private val IDENTIFY_AFTER_MS = longArrayOf(8_000, 60_000, 300_000)

    @Synchronized
    private fun claim(dataDir: File, names: Set<String>, signedIn: Boolean) {
        val state = read(dataDir)
        if (state.next != null) return
        val known = state.names[state.active].orEmpty()
        if (known.containsAll(names) || (!signedIn && known.isNotEmpty())) return
        // One session is enough: they change at every sign-in.
        val kept = if (names.any { it.startsWith(SESSION) }) known.filterNot { it.startsWith(SESSION) } else known
        write(dataDir, state.copy(names = state.names + (state.active to (kept + names).toSet())))
    }

    /** Whether the library in use is empty and nobody's, so a session may be stored in it before knowing whose it is. */
    suspend fun isUnclaimed(context: Context): Boolean = withContext(Dispatchers.IO) {
        runCatching { read(context.applicationContext.dataDir).let { it.next == null && it.names[it.active].isNullOrEmpty() } && isEmpty(context) }
            .getOrDefault(false)
    }

    private suspend fun isEmpty(context: Context): Boolean =
        MusicDatabaseEntryPoint.get(context).let { !it.hasAnySong() && it.librarySize() == 0 }

    /** Where the account YouTube just accepted goes: the library [inUse], or [profile] (null: a new one). */
    data class Library(val inUse: Boolean, val profile: String?)

    /**
     * The library of the account that arrives ([namesOf]), asking the person when only they can tell. Null when they do not answer.
     * Throws when the profiles cannot be read: a sign-in that fails is tried again, a library opened to somebody else is not undone.
     */
    suspend fun libraryOf(context: Context, arriving: Set<String>): Library? {
        writeOwner(context)
        val state = withContext(Dispatchers.IO) { read(context.applicationContext.dataDir) }
        check(state.next == null) { "another library is on its way" }
        val match = match(state, arriving, withContext(Dispatchers.IO) { isEmpty(context) })
        val profile = match.profile ?: match.unsure.firstOrNull { ask(inUse = it == state.active) ?: return null }
        return Library(inUse = profile == state.active, profile = profile)
    }

    /** A question for whoever is signing in: is the library [inUse], or one put away, theirs? Shown by the screens in front. */
    class Question internal constructor(val inUse: Boolean) {
        internal val answer = CompletableDeferred<Boolean?>()

        /** True: it is mine. False: it is not. Null: do not sign in. */
        fun reply(mine: Boolean?) {
            answer.complete(mine)
        }
    }

    private val asked = MutableStateFlow<Question?>(null)
    val question: StateFlow<Question?> = asked

    private suspend fun ask(inUse: Boolean): Boolean? {
        val question = Question(inUse)
        asked.value = question
        return try {
            withTimeoutOrNull(ANSWER_WITHIN_MS) { question.answer.await() }
        } finally {
            asked.value = null
        }
    }

    private const val ANSWER_WITHIN_MS = 5 * 60_000L

    /**
     * Opens the library of an account that is another one ([libraryOf]; [found] is its profile, null for a new one): its session is stored in its own profile by [session] (a
     * new one starts with this phone's settings and nothing personal) and the app restarts in it. The library in use is left as it was.
     */
    suspend fun handOver(context: Context, found: String?, arriving: Set<String>, session: (MutablePreferences) -> Unit) {
        val app = context.applicationContext
        val state = withContext(Dispatchers.IO) { read(app.dataDir) }
        check(state.next == null) { "another library is on its way" }
        val profile = found ?: UUID.randomUUID().toString().replace("-", "").take(16)
        Timber.tag(TAG).i("ACCOUNT_PROFILE another account signed in, new=%b", found == null)
        withContext(Dispatchers.IO) {
            val home = waiting(app.dataDir, profile)
            app.prepareAccountSettings(File(home, "files/datastore/settings.preferences_pb"), session)
            if (found == null) seedLanguage(app, home)
            val names = state.names[profile].orEmpty().filterNot { it.startsWith(SESSION) }.toSet() + arriving
            write(app.dataDir, state.copy(next = profile, out = false, names = state.names + (state.active to state.names[state.active].orEmpty()) + (profile to names)))
            runCatching { app.stopService(Intent(app, MusicService::class.java)) }
            app.startActivity(
                Intent(app, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK },
            )
            AppLogger.flushBlocking()
        }
        exitProcess(0)
    }

    /** The mirror of the chosen language, read before the settings can be ([resolveAppLanguageTag]). */
    private fun seedLanguage(app: Context, home: File) {
        val tag = app.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getString("app_language", null)
            ?.takeIf { Regex("[A-Za-z0-9_-]+").matches(it) } ?: return
        File(home, "shared_prefs").apply { mkdirs() }.resolve("app_prefs.xml").writeText(
            "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"app_language\">$tag</string>\n</map>\n",
        )
    }
}
