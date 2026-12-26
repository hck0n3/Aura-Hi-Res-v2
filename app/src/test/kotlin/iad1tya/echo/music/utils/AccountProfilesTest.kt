package iad1tya.echo.music.utils

import iad1tya.echo.music.devicesync.SyncCode
import iad1tya.echo.music.edge.BackupCrypto
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Registry row 2293 (owner 2026-12-26: «al iniciar sesión en Aura sale todo mi contenido de mi correo personal en otro usuario»):
 * every Google account has its own library, and one account's never reaches another.
 */
class AccountProfilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private fun names(handle: String? = null, email: String? = null, name: String? = null, session: String = "1", sync: String? = null) =
        AccountProfiles.namesOf("SID=x; SAPISID=$session; HSID=y", handle, email, name, sync)

    private fun File.put(path: String, text: String) = File(this, path).apply { parentFile!!.mkdirs() }.writeText(text)

    private fun File.text(path: String) = File(this, path).takeIf { it.isFile }?.readText()

    // ── Which account ─────────────────────────────────────────────────────────────────────────────

    private fun same(known: Set<String>, arriving: Set<String>) = AccountProfiles.isSame(known, arriving)

    @Test
    fun `one thing in common is the same account, whatever YouTube left out this time`() {
        val ana = names("@ana", "ana@example.com", "Ana")
        assertTrue(same(ana, names(handle = "@Ana ", session = "2")))
        assertTrue(same(ana, names(email = "ANA@example.com", session = "2")))
        assertTrue("another channel of the same Google account", same(ana, names("@ana-dj", "ana@example.com", session = "2")))
        assertTrue("a new handle on the same channel", same(names("@ana", sync = "c1"), names("@ana2", session = "2", sync = "c1")))
    }

    private val first = AccountProfiles.FIRST

    private fun match(state: AccountProfiles.State, arriving: Set<String>, empty: Boolean = false) = AccountProfiles.match(state, arriving, empty)

    private fun sure(profile: String?) = AccountProfiles.Match(profile)

    private fun ask(vararg profiles: String) = AccountProfiles.Match(null, profiles.toList())

    @Test
    fun `with nothing to compare the person is asked, and the name never decides`() {
        val state = AccountProfiles.State(names = mapOf(first to names("@ana", name = "Ana")))
        assertEquals("another handle", sure(null), match(state, names("@ana.g", name = "Ana", session = "2")))
        assertEquals(ask(first), match(state, names(email = "ana@example.com", name = "Ana", session = "2")))
        assertEquals(ask(first), match(state, names(name = "Ana", session = "2")))
        assertEquals(ask(first), match(state, names(email = "luis@example.com", name = "Luis", session = "2")))
        // One that is waiting is offered too: its owner would never find it again.
        val both = AccountProfiles.State("b", names = mapOf(first to names("@ana"), "b" to names("@luis", "luis@example.com")))
        assertEquals(ask(first), match(both, names(email = "ana@example.com", session = "2")))
    }

    @Test
    fun `a library with something in it is never handed over in silence`() {
        // Signed in while YouTube did not answer: only its session is known.
        val session = AccountProfiles.State(names = mapOf(first to names()))
        assertEquals(sure(first), match(session, names("@ana")))
        assertEquals(ask(first), match(session, names("@luis", session = "2")))
        // Updated while signed out.
        assertEquals(ask(first), match(AccountProfiles.State(), names("@luis")))
        assertEquals("an empty one is whoever's arrives", sure(first), match(AccountProfiles.State(), names("@luis"), empty = true))
        assertTrue(AccountProfiles.isNameless(session))
        assertFalse(AccountProfiles.isNameless(session.copy(names = mapOf(first to names("@ana")))))
    }

    @Test
    fun `what the page does not know is nobody's name`() {
        for (word in listOf("undefined", "null", " ", "")) assertTrue(word, names(sync = word).all { it.startsWith("session:") })
        val bridge = main("ui/screens/LoginSessionBridge.kt")
        assertTrue(bridge.contains("if (newDataSyncId != null && isKnown(newDataSyncId))"))
    }

    @Test
    fun `the email and the handle are never written down`() {
        val all = names("@ana", "ana@example.com").joinToString(" ")
        assertFalse(all.contains("ana"))
        assertTrue(names("@ana").all { Regex("(handle|mail|sync|name|session):[0-9a-f]{12}").matches(it) })
    }

    @Test
    fun `every account finds its own library`() {
        val owned = AccountProfiles.State(names = mapOf(first to names("@ana")))
        assertEquals(sure(first), match(owned, names("@ana", session = "3")))
        assertEquals("a new one", sure(null), match(owned, names("@luis", session = "2")))
        val both = owned.copy(active = "b", names = owned.names + ("b" to names("@luis", session = "2")))
        assertEquals("back to Ana's", sure(first), match(both, names("@ana", session = "4")))
        assertEquals(sure("b"), match(both, names("@luis", session = "5")))
    }

    // ── The files ─────────────────────────────────────────────────────────────────────────────────

    private fun anasPhone(): File = temp.newFolder().also {
        it.put("databases/song.db", "ana's library")
        it.put("databases/song.db-wal", "ana's last plays")
        it.put("databases/exoplayer_internal.db", "ana's downloads")
        it.put("files/datastore/settings.preferences_pb", "ana's settings")
        it.put("files/download/1.exo", "ana's song")
        it.put("files/persistent_queue.data", "ana's queue")
        it.put("files/logs/app.log", "log")
        it.put("shared_prefs/search_memory.xml", "ana's searches")
        it.put("shared_prefs/tidal_tokens.xml", "ana's tidal")
        it.put("shared_prefs/jr_license.xml", "licence")
        it.put("shared_prefs/aura_profile.xml", "guest")
        it.put("shared_prefs/echo_eq_prefs.xml", "eq")
        it.put("no_backup/androidx.work.workdb", "jobs")
        it.put("no_backup/cloud/rclone.conf", "ana's clouds")
    }

    private fun File.goTo(profile: String) = AccountProfiles.write(this, AccountProfiles.read(this).copy(next = profile))

    @Test
    fun `another account finds nothing of the first one, and coming back finds everything`() {
        val phone = anasPhone()
        AccountProfiles.waiting(phone, "b").put("files/datastore/settings.preferences_pb", "luis's settings")
        phone.goTo("b")
        AccountProfiles.resume(phone)

        assertEquals("b", AccountProfiles.read(phone).active)
        assertNull(AccountProfiles.read(phone).next)
        assertEquals("luis's settings", phone.text("files/datastore/settings.preferences_pb"))
        val visible = phone.walkTopDown().onEnter { it.name != AccountProfiles.DIR }.filter { it.isFile }.map { it.readText() }.toList()
        assertTrue("$visible", visible.none { it.startsWith("ana's") })
        assertEquals("licence", phone.text("shared_prefs/jr_license.xml"))
        assertEquals("eq", phone.text("shared_prefs/echo_eq_prefs.xml"))
        assertEquals("guest", phone.text("shared_prefs/aura_profile.xml"))
        assertEquals("log", phone.text("files/logs/app.log"))
        assertEquals("jobs", phone.text("no_backup/androidx.work.workdb"))

        phone.put("databases/song.db", "luis's library")
        phone.goTo(AccountProfiles.FIRST)
        AccountProfiles.resume(phone)
        assertEquals("ana's library", phone.text("databases/song.db"))
        assertEquals("ana's last plays", phone.text("databases/song.db-wal"))
        assertEquals("ana's song", phone.text("files/download/1.exo"))
        assertEquals("ana's clouds", phone.text("no_backup/cloud/rclone.conf"))
        assertEquals("ana's settings", phone.text("files/datastore/settings.preferences_pb"))
        assertEquals("luis's library", AccountProfiles.waiting(phone, "b").text("databases/song.db"))
    }

    @Test
    fun `an exchange cut short goes on at the next start`() {
        // While the first account's were being put away.
        val early = anasPhone()
        early.goTo("b")
        AccountProfiles.waiting(early, AccountProfiles.FIRST).let { away ->
            File(away, "databases").mkdirs()
            assertTrue(File(early, "databases/song.db").renameTo(File(away, "databases/song.db")))
        }
        AccountProfiles.resume(early)
        assertNull(early.text("databases/song.db-wal"))
        assertEquals("ana's last plays", AccountProfiles.waiting(early, AccountProfiles.FIRST).text("databases/song.db-wal"))

        // While the other's were being brought: the ones already in place are its own, not the first account's.
        val late = temp.newFolder()
        late.put("databases/song.db", "luis's library")
        AccountProfiles.waiting(late, "b").put("files/persistent_queue.data", "luis's queue")
        AccountProfiles.write(late, AccountProfiles.State(next = "b", out = true))
        AccountProfiles.resume(late)
        assertEquals("luis's library", late.text("databases/song.db"))
        assertEquals("luis's queue", late.text("files/persistent_queue.data"))
        assertNull(AccountProfiles.waiting(late, AccountProfiles.FIRST).text("databases/song.db"))
        assertEquals("b", AccountProfiles.read(late).active)
    }

    @Test
    fun `with nothing pending no file is touched, and a file in the way is kept`() {
        val phone = anasPhone()
        AccountProfiles.resume(phone)
        assertEquals("ana's library", phone.text("databases/song.db"))
        assertFalse(File(phone, "no_backup/accounts").exists())

        AccountProfiles.waiting(phone, AccountProfiles.FIRST).put("databases/song.db", "an older one")
        phone.goTo("b")
        AccountProfiles.resume(phone)
        val kept = File(AccountProfiles.waiting(phone, AccountProfiles.FIRST), "databases").listFiles()!!.map { it.readText() }
        assertTrue(kept.containsAll(listOf("an older one", "ana's library")))
    }

    @Test
    fun `the profiles are read back as they were written`() {
        val dir = temp.newFolder()
        val state = AccountProfiles.State("b", "c", true, mapOf(AccountProfiles.FIRST to names("@ana"), "b" to names("@luis"), "c" to emptySet()))
        AccountProfiles.write(dir, state)
        assertEquals(state, AccountProfiles.read(dir))
        assertEquals(AccountProfiles.State(), AccountProfiles.read(temp.newFolder()))
    }

    @Test
    fun `profiles that cannot be read are never taken for none`() {
        val dir = temp.newFolder()
        dir.put("no_backup/accounts/state.txt", "")
        assertTrue(runCatching { AccountProfiles.read(dir) }.isFailure)
        AccountProfiles.resume(dir)
        assertEquals("", dir.text("no_backup/accounts/state.txt"))
        val library = main("utils/AccountProfiles.kt").substringAfter("suspend fun libraryOf(").substringBefore("\n    }\n")
        assertFalse("a failure refuses the sign-in", library.contains("runCatching"))
        assertTrue(library.contains("check(state.next == null)"))
    }

    @Test
    fun `a database never keeps the last plays of another one`() {
        val phone = temp.newFolder()
        phone.put("databases/song.db", "luis's library")
        phone.put("databases/song.db-wal", "luis's last plays")
        AccountProfiles.waiting(phone, first).put("databases/song.db", "ana's library")
        AccountProfiles.write(phone, AccountProfiles.State(active = "b", next = first, out = true))
        AccountProfiles.resume(phone)
        assertEquals("ana's library", phone.text("databases/song.db"))
        assertNull(phone.text("databases/song.db-wal"))
        val all = File(phone, "databases").listFiles()!!.map { it.readText() }
        assertTrue("nothing is deleted", all.containsAll(listOf("luis's library", "luis's last plays")))
    }

    // ── The wiring ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the files are exchanged before anything is opened, only by the app's main process`() {
        val attach = main("App.kt").substringAfter("override fun attachBaseContext(base: Context) {").substringBefore("\n    }\n")
        val resume = attach.indexOf("if (isDefaultProcess(base.packageName)) iad1tya.echo.music.utils.AccountProfiles.resume(base.dataDir)")
        assertTrue(resume in 0 until attach.indexOf("GuestProfile.init(base)"))
        assertTrue(resume < attach.indexOf("LearnedBackup.applyPending("))
    }

    @Test
    fun `the session of another account is never stored in the library in use`() {
        val login = main("ui/screens/LoginScreen.kt")
        val own = login.indexOf("AccountProfiles.libraryOf(context, arriving)")
        assertTrue(own in 0 until login.indexOf("context.dataStore.edit { storeSession(it) }"))
        assertTrue(own < login.indexOf("syncUtils.syncLibraryAfterLogin()"))
        // A sync of the library in use may be running: the session is put in use only once the library is its own.
        assertEquals(1, Regex.fromLiteral("YouTube.cookie = cookie").findAll(login).count())
        assertTrue(own < login.indexOf("YouTube.cookie = cookie") && login.indexOf("return@launch", own) < login.indexOf("YouTube.cookie = cookie"))
        assertTrue(login.contains("YouTube.accountInfoOf(cookie, visitorData, dataSyncId).onSuccess"))
        assertTrue(login.substring(own).substringBefore("return@launch").contains("if (library?.inUse != true) {"))
        val page = main("ui/screens/YouTubeLoginActivity.kt")
        assertEquals(1, Regex(Regex.escape("it[InnerTubeCookieKey] = sessionCookie")).findAll(page).count())
        assertTrue(page.contains("AccountProfiles.isUnclaimed(applicationContext)) dataStore.edit { it[InnerTubeCookieKey] = sessionCookie }"))
        // The phone's sync room goes with the account it came with.
        val tv = main("ui/screens/settings/TvLinkScreens.kt")
        assertTrue(tv.indexOf("val pairing: (MutablePreferences) -> Unit = {") in 0 until tv.indexOf("DeviceSyncCodeKey] = syncCode!!"))
    }

    @Test
    fun `the question is asked on both sign-in screens, and the identity again at the start`() {
        assertTrue(main("MainActivity.kt").contains("ui.screens.AccountLibraryQuestion()"))
        assertTrue(main("ui/screens/YouTubeLoginActivity.kt").contains("AccountProfiles.question.collect"))
        val app = main("App.kt")
        assertTrue(app.contains("AccountProfiles.identify(this@App)"))
        assertTrue("another account turned its copies off", app.contains("AutoBackupWorker.scheduleFromPrefs(this@App)"))
        assertTrue("leaving the question closes the page, with no error and no second question", main("ui/screens/YouTubeLoginActivity.kt").contains("onDeclined = { finish() }"))
        for (own in listOf("taste_ai_consent_version", "auto_backup_last_ok", "auto_backup_last_full_size", "auto_backup_shrunk", "update_backup_last_size", "update_backup_anchor")) {
            assertTrue("$own is a person's", own in GuestProfile.NOT_COPIED)
        }
    }

    // ── The devices of one licence ────────────────────────────────────────────────────────────────

    @Test
    fun `a shared licence no longer joins the libraries of two accounts`() {
        val ana = SyncCode.autoGroupId("KEY-1", "user@example.com", "@ana")
        assertEquals(ana, SyncCode.autoGroupId(" KEY-1", "User@example.com ", " @Ana"))
        assertNotEquals(ana, SyncCode.autoGroupId("KEY-1", "user@example.com", "@luis"))
        assertNull(SyncCode.autoGroupId("KEY-1", "user@example.com", null))
        // The same room Aura PC computes (src-tauri/src/devicesync/code.rs).
        assertEquals("073635ed7d69c9416f14dc06c94902c08e2c3bee08ed4ae1fb5ca0c1ebb3b0d4", ana)
        assertNotEquals("the room of before, only to find its ledger", ana, SyncCode.licenseGroupId("KEY-1", "user@example.com"))
        assertEquals("@ana", SyncCode.accountOf("@ana", "ana@example.com", "Ana"))
        assertEquals("ana@example.com", SyncCode.accountOf("", "ana@example.com", "Ana"))
    }

    @Test
    fun `a shared licence no longer shares the cloud copies, and an older one is restored only after asking`() {
        val ana = BackupCrypto.secretFor(null, "KEY-1", "user@example.com", "@ana")
        assertNotEquals(ana, BackupCrypto.secretFor(null, "KEY-1", "user@example.com", "@luis"))
        assertEquals(ana, BackupCrypto.secretFor(null, "KEY-1", "user@example.com", " @Ana "))
        assertEquals("license:KEY-1|user@example.com", BackupCrypto.secretFor(null, "KEY-1", "user@example.com"))
        val screen = main("ui/screens/settings/BackupAndRestore.kt")
        assertTrue(screen.contains("identity?.second, iad1tya.echo.music.devicesync.SyncCode.accountOf(prefs))"))
        assertTrue(screen.contains("olderCopy = older\n                            return@launch"))
    }

    // ── Another person's device ───────────────────────────────────────────────────────────────────

    @Test
    fun `somebody else's device gets the licence alone from the QR`() {
        val screen = main("ui/screens/settings/TvLinkScreens.kt")
        val send = screen.substringAfter("val send = { mine: Boolean ->").substringBefore("TvLinkRelay.send(")
        for (own in listOf(
            "if (!mine) iad1tya.echo.music.tvlink.TvLinkPairing.Plan.None else", "takeIf { mine && isLoggedCookie(it) }",
            "visitorData = if (mine)", "dataSyncId = if (mine)", "syncServer = if (mine)",
        )) assertTrue(own, send.contains(own))
        assertTrue(screen.contains("ActionLog.tap(ActionId.TVLINK_SEND_LICENSE); askToShare()"))
    }
}
