package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-17 («botón de pánico»). The rescue runs every repair the app has, so this pins what it must never reach: the
 * account's cookie and session ids (rows 29, 64, 71, 80), the unavailable-songs list (row 327), the song cache and the downloads,
 * the licence and any setting of the user's; and that it only runs on the tap, once per two minutes. Source guards: the runner
 * and the service cannot run in a JVM test.
 */
class PlaybackRescueGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    /** Without `//` and KDoc lines, so a comment that names what is not touched does not count. */
    private fun code(text: String): String =
        text.lines().filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("/**") || it.trimStart().startsWith("//") }
            .joinToString("\n") { it.substringBefore(" // ") }

    private val forbidden = listOf(
        "DataSyncIdKey", "InnerTubeCookieKey", "VisitorDataKey", "YouTube.cookie =", "YouTube.dataSyncId", "forgetAccount",
        "UnavailableRegistry", "UnavailableSongs", "SongModeAvailability",
        "playerCache", "downloadCache", "removeResource", "DownloadUtil", "removeDownload", "deleteRecursively", ".delete()",
        "license", "License",
        "dataStore", ".edit", "OfflineModeKey] =", "ProxyEnabledKey] =",
        "signOut", "logout",
    )

    @Test
    fun `the runner never reaches the account, the unavailable list, the cache, the downloads, the licence or a setting`() {
        val runner = code(main("playback/PlaybackRescueRunner.kt"))
        for (word in forbidden) assertFalse("PlaybackRescueRunner reaches «$word»", runner.contains(word))
        // The offline switch and the proxy are read from the published snapshot, never written.
        assertTrue(runner.contains("PrefsBridge.peek(OfflineModeKey) == true"))
        assertTrue(runner.contains("PrefsBridge.peek(ProxyEnabledKey) == true"))
        // The one session step is the anonymous rotation that already existed (visitor data only, its own cooldown).
        assertEquals(1, Regex("""BotDetectionMitigator\.""").findAll(runner).count())
        assertTrue(runner.contains("BotDetectionMitigator.rotateGuestSession()"))
        val planner = code(main("playback/PlaybackRescue.kt"))
        assertFalse("the plan is pure", planner.contains("import android") || planner.contains("import iad1tya"))
    }

    @Test
    fun `nothing starts a run but the button, and a run is refused inside the cooldown`() {
        val runner = code(main("playback/PlaybackRescueRunner.kt"))
        val start = runner.substringAfter("fun start(context: Context, service: MusicService?): Boolean {").substringBefore("\n    }\n")
        assertTrue(start.trimStart().startsWith("if (_state.value.running || cooldownLeftMs() > 0L) return false"))
        for (periodic in listOf("while (", "delay(", "repeat(", "PeriodicWork", "init {")) assertFalse("rule 7: $periodic", runner.contains(periodic))
        val callers = File(root, "app/src/main/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("PlaybackRescueRunner.start(") }.map { it.name }.toList()
        assertEquals(listOf("PlaybackRescueScreen.kt"), callers)
        val screen = main("ui/screens/settings/PlaybackRescueScreen.kt")
        assertEquals("inside the button's click", 1, Regex("""PlaybackRescueRunner\.start\(""").findAll(screen).count())
        assertTrue(screen.contains("ActionLog.tap(ActionId.RESCUE_RUN)\n                        if (!PlaybackRescueRunner.start(context, service)) {"))
        for (periodic in listOf("LaunchedEffect", "while (", "delay(")) assertFalse("rule 7 on the screen: $periodic", screen.contains(periodic))
    }

    @Test
    fun `the decoder reset builds nothing and the links step keeps the loaded song's entry`() {
        val cipher = main("utils/cipher/CipherDeobfuscator.kt")
        val reset = cipher.substringAfter("suspend fun resetForRescue() = deobfuscateMutex.withLock {").substringBefore("\n    }\n")
        assertEquals(listOf("closeWebView()", "rendererRecoveryPolicy.onSuccess()", "unusableCipher.clear()"), reset.lines().map { it.trim() }.filter { it.isNotEmpty() })
        val service = main("playback/MusicService.kt")
        val forget = service.substringAfter("fun forgetLinksForRescue(): String? {").substringBefore("\n    }\n")
        assertTrue("rows 40 and 828: the loaded song keeps its entry", forget.contains("songUrlCache.keys.removeAll { it != keep && it != \"yt-video-\$keep\" }"))
        assertFalse("the failed list also keeps failed songs out of the listening history", forget.contains("recentlyFailedSongs.clear()"))
        for (word in listOf("playerCache", "downloadCache", "removeResource", "Unavailable")) assertFalse(word, forget.contains(word))
        val reload = service.substringAfter("fun reloadFailedSongForRescue(): Boolean {").substringBefore("\n    }\n")
        assertTrue(reload.trimStart().startsWith("if (player.playerError == null) return false"))
        assertFalse("play/pause stays the user's", reload.contains("player.play()") || reload.contains("playWhenReady ="))
        val yt = main("utils/YTPlayerUtils.kt")
        val refusals = yt.substringAfter("fun forgetRefusalsForRescue() {").substringBefore("\n    }\n")
        assertEquals(
            listOf("ClientRefusals.clearAll()", "NewPipeRefusals.forgetAll()", "synchronized(newPipeMemo) { newPipeMemo.clear() }"),
            refusals.lines().map { it.trim() }.filter { it.isNotEmpty() },
        )
    }

    @Test
    fun `the avatar menu opens the rescue first and no longer lists the feedback page, which stays in Ajustes`() {
        val sheet = main("ui/screens/SettingDialoge.kt")
        assertEquals("both bodies", 2, Regex("""ActionLog\.tap\(ActionId\.SETDLG_RESCUE\); onNavigate\("settings/playback_rescue"\)""").findAll(sheet).count())
        assertFalse(sheet.contains("settings/feedback"))
        val classic = sheet.substringAfter("            title = \"App\",").substringBefore("R.string.guest_mode")
        assertTrue("first row of «App» on the classic sheet", classic.contains("R.string.playback_rescue_row_title"))
        val dial = sheet.substringAfter("private fun SettingDialogeDialBody(")
        assertTrue("above every group on the phone's sheet", dial.indexOf("R.string.playback_rescue_row_title") in 0 until dial.indexOf("AuraSettingsDialLabel(\"Preferencias\")"))
        val index = main("ui/newui/AuraSettingsScreen.kt")
        assertTrue(index.contains("{ navController.navigate(\"settings/feedback\") }.opensPage(\"settings/feedback\")"))
        assertTrue(index.contains("{ navController.navigate(\"settings/playback_rescue\") }.opensPage(\"settings/playback_rescue\")"))
        assertTrue(main("ui/screens/NavigationBuilder.kt").contains("composable(\"settings/playback_rescue\") {"))
    }

    @Test
    fun `the fixed texts say what to do, in Spanish and English, without the Worker's notice`() {
        val es = File(root, "app/src/main/res/values-es/playback_rescue_strings.xml").readText()
        val wait = es.substringAfter("name=\"playback_rescue_wait_fix_body\">").substringBefore("</string>")
        for (part in listOf("Ya nos dimos cuenta y lo estamos solucionando", "sin actualizar la app", "próxima actualización lo antes posible",
            "toca «Reparar ahora» otra vez", "cierra Aura del todo y vuelve a abrirla", "pide ayuda por correo")) {
            assertTrue(part, wait.contains(part))
        }
        assertTrue(es.contains("<string name=\"playback_rescue_row_title\">¿La música dejó de sonar?</string>"))
        assertTrue(es.contains("<string name=\"playback_rescue_email\">Pedir ayuda por correo</string>"))
        val en = File(root, "app/src/main/res/values/playback_rescue_strings.xml").readText()
        val names = Regex("""<string name="(\w+)"""")
        assertEquals(names.findAll(en).map { it.groupValues[1] }.toList(), names.findAll(es).map { it.groupValues[1] }.toList())
        // Row 183: the owner's notice channel is not shown here (decision 2026-12-17: fixed text only).
        val screen = main("ui/screens/settings/PlaybackRescueScreen.kt")
        for (word in listOf("EdgeClient", "notice", "AuraServices")) assertFalse(word, screen.contains(word))
        assertTrue(screen.contains("SupportContact.openFeedback("))
        assertTrue(screen.contains("attachLogs = true,"))
        assertTrue(screen.contains("R.string.feedback_no_mail_app"))
    }

    @Test
    fun `the log lines carry step names, states and the test song's id only`() {
        val runner = main("playback/PlaybackRescueRunner.kt")
        val lines = Regex("""Timber\.tag\(TAG\)\.[iw]\("([^"]*)"""").findAll(runner).map { it.groupValues[1] }.toList()
        assertEquals(
            listOf("RESCUE failed error=%s", "RESCUE outcome=%s", "RESCUE step=%s state=%s", "RESCUE start service=%b", "RESCUE test id=%s"),
            lines,
        )
    }
}
