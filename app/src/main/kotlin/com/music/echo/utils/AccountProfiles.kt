package iad1tya.echo.music.utils

import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.MutablePreferences
import iad1tya.echo.music.MainActivity
import iad1tya.echo.music.constants.AccountChannelHandleKey
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.constants.AccountNameKey
import iad1tya.echo.music.constants.DataSyncIdKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.playback.MusicService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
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

    private fun hashOf(text: String?): String? = ImportFollowsAccounts.tagOf(text)

    private val OWN_KINDS = setOf("handle", "mail", "sync")

    /**
     * Whether [known] and [arriving] are one account: the handle, the email, the channel or the session in common. Two people can have
     * the same display name, so it decides only when there is nothing else to compare. In doubt they are two: a library that waits apart
     * is not lost, one shown to somebody else cannot be taken back.
     */
    internal fun isSame(known: Set<String>, arriving: Set<String>): Boolean {
        val common = known.filter { it in arriving }
        if (common.any { !it.startsWith("name:") }) return true
        fun kinds(names: Set<String>) = names.map { it.substringBefore(':') }.filter { it in OWN_KINDS }.toSet()
        return common.isNotEmpty() && kinds(known).none { it in kinds(arriving) }
    }

    /** The profile of [arriving], or null when it needs one of its own. A library nobody is known to own is taken by whoever arrives. */
    internal fun profileOf(state: State, arriving: Set<String>): String? {
        val owner = state.names[state.active].orEmpty()
        if (owner.all { it.startsWith(SESSION) } || isSame(owner, arriving)) return state.active
        return state.names.entries.firstOrNull { (_, known) -> isSame(known, arriving) }?.key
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

    /** Moves every personal file from under [from] to under [to]. One already there is set aside under another name, never replaced. */
    private fun move(from: File, to: File) {
        for (place in PLACES) {
            val entries = File(from, place).listFiles().orEmpty().filterNot { staysOnPhone(place, it.name) }
            if (entries.isEmpty()) continue
            val dest = File(to, place).apply { mkdirs() }
            for (entry in entries) {
                val target = File(dest, entry.name)
                if (target.exists()) check(target.renameTo(File(dest, "${entry.name}.aside${System.nanoTime()}"))) { "cannot set aside" }
                check(entry.renameTo(target)) { "cannot move" }
            }
        }
    }

    /**
     * Brings the files of the account that signed in, or finishes an exchange that was cut short. Called in `App.attachBaseContext` of
     * the main process, before any store is opened. When the files in use cannot be put away everything stays as it was.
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
                runCatching { move(away, dataDir) }
                runCatching { write(dataDir, state.copy(next = null)) }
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
        var state = State()
        file.forEachLine { line ->
            val words = line.split(' ').filter { it.isNotEmpty() }
            val value = words.getOrNull(1) ?: return@forEachLine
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
        runCatching {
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
        }.onFailure { Timber.tag(TAG).w("ACCOUNT_PROFILE owner not saved: %s", it.javaClass.simpleName) }
    }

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

    /** Whether the library in use belongs to nobody known yet, so a session may be stored in it before knowing whose it is. */
    fun isUnclaimed(context: Context): Boolean =
        runCatching { read(context.applicationContext.dataDir).let { it.names[it.active].isNullOrEmpty() } }.getOrDefault(false)

    /** Whether the account YouTube just accepted ([namesOf]) is another one than the library's in use. */
    suspend fun isAnotherAccount(context: Context, arriving: Set<String>): Boolean {
        remember(context)
        return withContext(Dispatchers.IO) { runCatching { read(context.applicationContext.dataDir) }.getOrDefault(State()) }
            .let { it.next == null && profileOf(it, arriving) != it.active }
    }

    /**
     * Opens the library of an account that is another one ([isAnotherAccount]): its session is stored in its own profile by [session] (a
     * new one starts with this phone's settings and nothing personal) and the app restarts in it. The library in use is left as it was.
     */
    suspend fun handOver(context: Context, arriving: Set<String>, session: (MutablePreferences) -> Unit) {
        val app = context.applicationContext
        val state = withContext(Dispatchers.IO) { read(app.dataDir) }
        val found = profileOf(state, arriving)
        val profile = found ?: UUID.randomUUID().toString().replace("-", "").take(16)
        Timber.tag(TAG).i("ACCOUNT_PROFILE another account signed in, new=%b", found == null)
        withContext(Dispatchers.IO) {
            val home = waiting(app.dataDir, profile)
            app.prepareAccountSettings(File(home, "files/datastore/settings.preferences_pb"), session)
            if (found == null) seedLanguage(app, home)
            val names = state.names[profile].orEmpty().filterNot { it.startsWith(SESSION) }.toSet() + arriving
            write(app.dataDir, state.copy(next = profile, out = false, names = state.names + (profile to names)))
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
