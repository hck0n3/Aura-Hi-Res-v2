package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1906 (owner 2026-12-21: «2. El modelo aprende de todo lo que suena», with his numbers). */
class ModelLearnsEverythingTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private fun main(p: String) = File(root, "app/src/main/kotlin/com/music/echo/$p").readText()

    @Test
    fun `his own choice is a new feature at the end, and a model stored before it keeps what it learned`() {
        assertEquals(QueueModel.Feature.USER.ordinal + 1, QueueModel.Feature.SEQUENCE.ordinal)
        assertEquals(QueueModel.Feature.VERSION.ordinal + 1, QueueModel.Feature.USER.ordinal)
        val older = QueueModel.decode("50,30," + (0 until QueueModel.Feature.USER.ordinal).joinToString(",") { "0.25" })!!
        assertEquals(QueueModel.SIZE, older.weights.size)
        assertEquals(0.25, older.weights[QueueModel.Feature.VERSION.ordinal], 0.0)
        assertEquals(0.0, older.weights[QueueModel.Feature.USER.ordinal], 0.0)
        // A queue song never carries it: what he chose cannot move the queue's songs by itself.
        val queueSong = QueueModel.features(mapOf(QueueModel.Feature.TASTE to 1.0))
        assertEquals(0.0, queueSong[QueueModel.Feature.USER.ordinal], 0.0)
    }

    @Test
    fun `a strong sign teaches as two songs`() {
        val x = QueueModel.features(mapOf(QueueModel.Feature.USER to 1.0))
        val one = QueueModel.trained(QueueModel.empty(), x, heard = true)
        val two = QueueModel.trained(QueueModel.empty(), x, heard = true, weight = 2.0)
        val i = QueueModel.Feature.USER.ordinal
        assertEquals(one.weights[i] * 2, two.weights[i], 1e-12)
    }

    @Test
    fun `wired - every song he chooses, his likes, lists, downloads, repeats and «No me gusta»`() {
        val learn = main("playback/ListenLearning.kt")
        // Read once per song he chose (the queue did not add it), not in shuffle, off the main thread.
        assertTrue(learn.contains("if (started != null && !s.currentSmart && !s.currentShuffled && !s.currentRequest && allowed && !started.id.isLocalMediaId()) {"))
        assertTrue(learn.contains("val x = runCatching { userSongFeatures(started, s.lastHeard) }.getOrNull()"))
        assertTrue(learn.contains("if (s.current?.id == started.id && s.startedAt == now) s.currentUserFeatures = x"))
        // Learned from when it ends, after the history / cast / guest gate, with the burst's weight (row 1905).
        val gate = learn.indexOf("if (!step.allowed) return")
        val own = learn.indexOf("QueueModel.learn(this@learnListening, endedUserFeatures, heard, weight)")
        assertTrue(gate in 0 until own)
        assertTrue(learn.contains("if (!endedSmart && endedUserFeatures != null && !endedShuffled && (SongChainMemory.heard(step) || early)) {"))
        // The strong signs: only the song playing now, once per kind, never in shuffle or when not allowed.
        val strong = learn.substringAfter("internal fun MusicService.learnStrongSign(").substringBefore("\n}\n")
        assertTrue(strong.contains("if (!allowed || mediaId == null || s.current?.id != mediaId || s.currentShuffled || s.currentRequest) return"))
        assertTrue(main("playback/MusicService.kt").substringAfter("internal suspend fun userSongFeatures(").contains("SoundStore.cachedSnapshot()"))
        assertTrue(strong.contains("if (!s.strongTaught.add(liked)) return"))
        assertTrue(strong.contains("QueueModel.learn(this@learnStrongSign, x, liked, STRONG_SIGN_WEIGHT, measured = false)"))
        assertTrue(learn.contains("internal const val STRONG_SIGN_WEIGHT = 2.0"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("watchTasteReactions()\n        watchStrongSigns()"))
        val watch = service.substringAfter("private fun watchStrongSigns() {").substringBefore("\n    }\n")
        assertTrue(watch.contains("if (id != null && liked && before?.first == id && !before.second) learnStrongSign(id, true, strongSignAllowed())"))
        assertTrue(watch.contains("SoftLikeLog.strong.collect { id -> learnStrongSign(id, true, strongSignAllowed()) }"))
        val allowed = service.substringAfter("private fun strongSignAllowed(): Boolean = ").substringBefore("\n\n")
        for (rule in listOf("!pauseListenHistoryHint", "castConnectionHandler?.isCasting?.value != true", "listenTogetherManager.isInRoom && !listenTogetherManager.isHost")) {
            assertTrue(rule, allowed.contains(rule))
        }
        val dislike = service.substringAfter("fun dislikeCurrentSong() {").substringBefore("dislikeHandledHere.add(mediaId)")
        assertTrue(dislike.contains("learnStrongSign(mediaId, false, strongSignAllowed())"))
        assertTrue(service.contains("if (player.currentMediaItem?.mediaId in added) learnStrongSign(player.currentMediaItem?.mediaId, false, strongSignAllowed())"))
        // The synced «No me gusta» skip is the app's move, never a song heard (fresh review).
        assertTrue(service.contains("if (skipCurrent) player.currentMediaItem?.mediaId?.let { id ->\n                        dislikeHandledHere.add(id)"))
        val soft = main("reco/SoftLikeLog.kt")
        assertTrue(soft.contains("val STRONG = setOf(Source.PLAYLIST, Source.DOWNLOAD, Source.REPLAY)"))
        assertTrue(soft.contains("if (source in STRONG) strong.tryEmit(songId)"))
        // Its features come from the queue's own sources and scales, his choice marked.
        val features = service.substringAfter("internal suspend fun userSongFeatures(").substringBefore("\n    }\n")
        assertTrue(features.contains("QueueFeature.TASTE to taste / 2.0,"))
        assertTrue(features.contains("QueueFeature.CO_REL to coRel / 3.0,"))
        assertTrue(features.contains("QueueFeature.USER to 1.0,"))
    }
}
