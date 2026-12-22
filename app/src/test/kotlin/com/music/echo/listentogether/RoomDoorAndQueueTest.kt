package iad1tya.echo.music.listentogether

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/** Row 2101: getting into and out of a room, what the host approves, and a queue change that must not cut a guest's music. */
class RoomDoorAndQueueTest {
    private val client =
        ListenTogetherClient(
            clientVersion = "test",
            userAgent = "AuraHiRes/test (JVM)",
            auraRooms = { true },
            elapsedRealtime = { System.nanoTime() / 1_000_000 },
        )
    private val session = ListenTogetherSession(client, tokenStore = null)

    private fun deliver(type: String, payload: Any?) {
        val onMessage = ListenTogetherSession::class.java.getDeclaredMethod("onMessage", String::class.java, Any::class.java)
        onMessage.isAccessible = true
        onMessage.invoke(session, type, payload)
    }

    private fun field(name: String) = ListenTogetherSession::class.java.getDeclaredField(name).apply { isAccessible = true }

    @Suppress("UNCHECKED_CAST")
    private fun knockAt(code: String) {
        client.roomTarget = ListenTogetherClient.RoomTarget.Join(code)
        (field("_state").get(session) as MutableStateFlow<ListenTogetherState>).update { it.copy(pendingJoinCode = code) }
    }

    private fun assertTheWayInIsClosed() {
        assertNull("no socket may stay aimed at that room", client.roomTarget)
        assertNull(session.state.value.pendingJoinCode)
        assertTrue("ready for the next room", session.state.value.isConnected)
    }

    private fun host() = deliver(MessageTypes.ROOM_CREATED, RoomCreatedPayload(roomCode = "ABC234", userId = "me", sessionToken = "me.t"))

    @Test
    fun aCancelledRequestLetsGoOfTheRoom() {
        knockAt("ABC234")
        session.cancelJoin()
        assertTheWayInIsClosed()
    }

    @Test
    fun aRefusedRequestLetsGoOfTheRoomAndSaysSo() {
        knockAt("ABC234")
        deliver(MessageTypes.JOIN_REJECTED, JoinRejectedPayload(reason = "rejected"))
        assertTheWayInIsClosed()
        assertEquals(JOIN_DECLINED_ERROR, session.state.value.error)
        // The closed socket says goodbye after that: nobody is reconnecting it, so «Conectando» would stay for good.
        ListenTogetherSession::class.java.getDeclaredMethod("onEvent", ListenTogetherEvent::class.java).apply { isAccessible = true }
            .invoke(session, ListenTogetherEvent.Disconnected(reason = "closed", willRetry = true))
        assertTheWayInIsClosed()
    }

    @Test
    fun aFullRoomLetsGoOfTheRoom() {
        knockAt("ABC234")
        deliver(MessageTypes.ERROR, ErrorPayload(code = "room_full", message = "La sala está llena"))
        assertTheWayInIsClosed()
        assertEquals("La sala está llena", session.state.value.error)
    }

    @Test
    fun beingRemovedLetsGoOfTheRoom() {
        client.roomTarget = ListenTogetherClient.RoomTarget.Join("ABC234")
        deliver(MessageTypes.JOIN_APPROVED, JoinApprovedPayload(roomCode = "ABC234", userId = "me", sessionToken = "me.t", state = RoomState()))
        deliver(MessageTypes.KICKED, KickedPayload(reason = "kicked"))
        assertTheWayInIsClosed()
        assertFalse(session.state.value.inRoom)
        assertEquals("kicked", session.state.value.error)
    }

    @Test
    fun anErrorInsideTheRoomKeepsItsSocket() {
        client.roomTarget = ListenTogetherClient.RoomTarget.Join("ABC234")
        host()
        deliver(MessageTypes.ERROR, ErrorPayload(code = "no_such_user", message = "x"))
        assertTrue(session.state.value.inRoom)
        assertEquals(ListenTogetherClient.RoomTarget.Join("ABC234"), client.roomTarget)
    }

    @Test
    fun aBlockedPersonIsNeverLetInNorShown() {
        host()
        session.autoApproveJoins = true
        session.isBlocked = { it == "Pesado" }
        deliver(MessageTypes.JOIN_REQUEST, JoinRequestPayload(userId = "u1", username = "Pesado"))
        session.autoApproveJoins = false
        deliver(MessageTypes.JOIN_REQUEST, JoinRequestPayload(userId = "u1", username = "Pesado"))
        deliver(MessageTypes.JOIN_REQUEST, JoinRequestPayload(userId = "u2", username = "Beto"))
        assertEquals(listOf("u2"), session.state.value.joinRequests.map { it.userId })
        val request = source("ListenTogetherSession").substringAfter("MessageTypes.JOIN_REQUEST -> {").substringBefore("MessageTypes.USER_JOINED")
        assertTrue("before the automatic approval", request.indexOf("if (isBlocked(p.username)) {") in 0 until request.indexOf("if (autoApproveJoins) {"))
    }

    @Test
    fun anApprovedSuggestionReachesTheHostsQueueOnceAndNoGuestsQueue() = runBlocking {
        val got = mutableListOf<String>()
        val job = launch(Dispatchers.Unconfined) { session.approvedSuggestions.collect { got += it.id } }
        val approved = SuggestionApprovedPayload(suggestionId = "s1", trackInfo = TrackInfo(id = "a"))
        deliver(MessageTypes.JOIN_APPROVED, JoinApprovedPayload(roomCode = "ABC234", userId = "me", sessionToken = "me.t", state = RoomState()))
        deliver(MessageTypes.SUGGESTION_APPROVED, approved)
        assertEquals(emptyList<String>(), got)
        host()
        // Aura's server sends it to the host twice: in the broadcast and as the answer.
        deliver(MessageTypes.SUGGESTION_APPROVED, approved)
        deliver(MessageTypes.SUGGESTION_APPROVED, approved)
        deliver(MessageTypes.SUGGESTION_APPROVED, SuggestionApprovedPayload(suggestionId = "s2", trackInfo = TrackInfo(id = "b")))
        job.cancel()
        assertEquals(listOf("a", "b"), got)
        val bridge = source("ListenTogetherPlaybackBridge")
        assertTrue(bridge.contains("scope.launch { queueApprovedSuggestions() }"))
        assertTrue(bridge.contains("onMain { service.addToQueue(listOf(track.toRoomMediaItem())) }"))
    }

    @Suppress("UNCHECKED_CAST")
    @Test
    fun aHostThatHandsTheRoomOverFollowsItFromWhereItLeftIt() {
        host()
        deliver(MessageTypes.JOIN_REQUEST, JoinRequestPayload(userId = "u2", username = "Beto"))
        field("sentTrack").set(session, TrackInfo(id = "now"))
        field("sentQueue").set(session, listOf(TrackInfo(id = "now"), TrackInfo(id = "next")))
        (field("sentAnchor").get(session) as AtomicReference<SentAnchor?>).set(SentAnchor(position = 30_000L, serverTime = 5_000L, playing = true))
        deliver(MessageTypes.HOST_CHANGED, HostChangedPayload(newHostId = "other", newHostName = "Beto"))
        val s = session.state.value
        assertFalse(s.isHost)
        assertEquals("now", s.currentTrack?.id)
        assertEquals(listOf("now", "next"), s.queue.map { it.id })
        assertTrue("the music goes on", s.isPlaying)
        assertEquals(30_000L, s.position)
        assertEquals(5_000L, s.lastActionServerTime)
        assertTrue("the new host answers them now", s.joinRequests.isEmpty())
    }

    @Test
    fun aGuestsSongsThatAlreadyAgreeWithTheRoomStay() {
        assertEquals(2, upcomingToKeep(listOf("b", "c", "x"), listOf("b", "c", "d", "e")))
        assertEquals("only longer", 2, upcomingToKeep(listOf("b", "c"), listOf("b", "c", "d")))
        assertEquals("a song put next", 0, upcomingToKeep(listOf("b", "c"), listOf("n", "b", "c")))
        assertEquals(0, upcomingToKeep(emptyList(), listOf("b")))
    }

    @Test
    fun aQueueChangeEditsAroundTheSongAndNeverReloadsIt() {
        val bridge = source("ListenTogetherPlaybackBridge")
        val watch = bridge.substringAfter("private suspend fun watchRoomForGuests()").substringBefore("private suspend fun guestPositionHeartbeat()")
        assertTrue(watch.indexOf("refreshAroundCurrent(service, track)") in 0 until watch.indexOf("if (!reused) playTrack("))
        val refresh = bridge.substringAfter("private fun refreshAroundCurrent(").substringBefore("\n    }\n")
        for (call in listOf("setMediaItem", "prepare()", "seekTo", "playWhenReady =")) assertFalse(call, refresh.contains(call))
        assertTrue("a seed still in flight must not land on the room's list", refresh.contains("service.queueGeneration++"))
        assertTrue(refresh.contains("service.adoptDirectQueue(items = items, title = \"Listen Together\", startIndex = startIndex)"))
        assertTrue("a player with nothing prepared is loaded", refresh.contains("if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) return false"))
    }

    @Test
    fun aJoinNeverTravelsOnAnotherRoomsSocket() {
        val s = source("ListenTogetherSession")
        val join = s.substringAfter("fun joinRoom(").substringBefore("val sent = client.send(")
        assertTrue("the same room again is nothing", join.contains("if (current != null && current.equals(code, ignoreCase = true)) return@launch"))
        assertTrue("another one: leave first", join.indexOf("if (current != null) leaveRoom().join()") in 0 until join.indexOf("endAuraSocket()"))
        assertTrue(join.indexOf("endAuraSocket()") < join.indexOf("client.roomTarget = "))
        val connect = s.substringAfter("    fun connect() {").substringBefore("\n    }\n")
        assertTrue("a live room stays connected on screen", connect.indexOf("if (client.isConnected) return") in 0 until connect.indexOf("ConnectionState.Connecting"))
        val close = source("ListenTogetherClient").substringAfter("private fun closeCurrentSocket(job: Job?) {").substringBefore("\n    }\n")
        assertTrue("let go of at once", close.indexOf("session = null") in 0 until close.indexOf("launch {"))
    }

    @Test
    fun aCodeThatLeadsNowhereIsAnsweredAtOnce() {
        val gone = source("ListenTogetherClient").substringAfter("private suspend fun endResumeIfRoomIsGone(").substringBefore("\n    }\n")
        assertFalse("with or without a token", gone.contains("sessionToken == null"))
        for (screen in listOf("ui/screens/ListenTogetherScreen.kt", "ui/menu/PlayerMenu.kt")) {
            assertTrue(screen, File(main, screen).readText().contains("listentogether.ROOM_GONE_ERROR -> invalidRoomCodeText"))
        }
    }

    private val main: File =
        generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/kotlin/com/music/echo") }.first { it.isDirectory }

    private fun source(name: String) = File(main, "listentogether/$name.kt").readText()
}
