package iad1tya.echo.music.devicesync

import iad1tya.echo.music.devicesync.LibrarySyncCore.Plan
import iad1tya.echo.music.devicesync.LibrarySyncCore.Reg
import java.util.TreeMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Registry row 536 / 539 — TWO devices running the real [LibrarySync] against a stand-in for the Worker that follows the Worker's rules
 * (`docs/worker/sync/src/index.js`: last writer wins, one log entry per item, «since N» pages, a signal to the others). What no unit
 * test of one piece can show: that the pieces, together, make a like, a playlist edit or a dislike made on one device show up on the other,
 * live, after being offline, without echoing back and without a wrong clock losing a deliberate change.
 */
class LibrarySyncSimulationTest {
    private lateinit var scope: CoroutineScope
    private lateinit var room: FakeRoom

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.Default + Job())
        room = FakeRoom()
        DeviceSyncHub.libraryStatus.value = DeviceSyncHub.LibraryStatus.Off
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    // ── the world ───────────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** The Worker's library part, in memory. */
    class FakeRoom {
        private class Entry(val ts: Long, val v: String, val seq: Long)

        private val kv = HashMap<String, Entry>()
        private val log = TreeMap<Long, Triple<String, Long, String>>()
        private var seq = 0L
        private val inboxes = LinkedHashMap<String, Channel<JsonObject>>()
        @Volatile var pushes = 0
        @Volatile var pulls = 0
        /** Row 900: false = a room older than lib 3, whose `lib_ack` carries no `ids`. */
        @Volatile var perOpAck = true
        /** Row 900: how many items the room holds at most (the Worker's LIB_MAX_KEYS); a new key past it is neither taken nor acknowledged. */
        @Volatile var capacity = Int.MAX_VALUE
        /** Row 900: how many times each op id reached the room. */
        val received = HashMap<String, Int>()

        /** Row 901: the Worker's cleanup forgets a removal (its value and its log entry). */
        @Synchronized
        fun prune(key: String) {
            kv.remove(key)?.let { log.remove(it.seq) }
        }

        @Synchronized
        fun join(id: String, inbox: Channel<JsonObject>) {
            inboxes[id] = inbox
        }

        @Synchronized
        fun leave(id: String) {
            inboxes.remove(id)
        }

        val head: Long @Synchronized get() = seq

        @Synchronized
        fun receive(from: String, msg: JsonObject) {
            when ((msg["t"] as JsonPrimitive).content) {
                "lib_push" -> {
                    pushes++
                    var accepted = 0
                    val ids = ArrayList<String>()
                    for (op in msg["ops"] as JsonArray) {
                        val a = op as JsonArray
                        val key = (a[0] as JsonPrimitive).content
                        val ts = (a[1] as JsonPrimitive).longOrNull ?: continue
                        val v = (a[2] as JsonPrimitive).content
                        val id = (a.getOrNull(3) as? JsonPrimitive)?.contentOrNull
                        if (id != null) received[id] = (received[id] ?: 0) + 1
                        val cur = kv[key]
                        if (cur != null && !(ts > cur.ts || (ts == cur.ts && v > cur.v))) { if (id != null) ids += id; continue }
                        if (cur == null && kv.size >= capacity) continue
                        if (id != null) ids += id
                        seq++
                        if (cur != null) log.remove(cur.seq)
                        kv[key] = Entry(ts, v, seq)
                        log[seq] = Triple(key, ts, v)
                        accepted++
                    }
                    deliver(from, buildJsonObject {
                        put("t", "lib_ack"); put("seq", seq); put("accepted", accepted)
                        if (perOpAck) put("ids", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } })
                    })
                    if (accepted > 0) inboxes.keys.filter { it != from }.forEach { deliver(it, buildJsonObject { put("t", "lib_ops"); put("seq", seq) }) }
                }
                "lib_pull" -> {
                    pulls++
                    var since = (msg["since"] as JsonPrimitive).longOrNull ?: 0L
                    val reset = since > seq
                    if (reset) since = 0
                    val page = log.tailMap(since + 1).entries.take(400)
                    val items = buildJsonArray {
                        page.forEach { (_, e) ->
                            add(buildJsonArray { add(JsonPrimitive(e.first)); add(JsonPrimitive(e.second)); add(JsonPrimitive(e.third)) })
                        }
                    }
                    val last = page.lastOrNull()?.key ?: since
                    deliver(from, buildJsonObject {
                        put("t", "lib_state"); put("items", items); put("seq", last); put("head", seq)
                        put("more", page.size == 400 && last < seq); put("reset", reset)
                    })
                }
            }
        }

        private fun deliver(to: String, msg: JsonObject) {
            // In the order the room said it, as a WebSocket does. A coroutine per message let two acks swap places on a busy runner: each
            // then settled the other's batch, the sync read it as a full room, and a rename waited an hour.
            inboxes[to]?.trySend(msg)
        }

        fun value(key: String): String? = kv[key]?.v
    }

    /** What a device has: a library kept in memory. */
    class FakeBackend : LibraryBackend {
        val songs = HashMap<String, LibrarySyncCore.SongMeta>()
        val likes = HashSet<String>()
        val dislikes = HashSet<Pair<String, String>>()
        val playlists = LinkedHashMap<String, String>()
        val members = LinkedHashSet<Pair<String, String>>()
        val albums = HashMap<String, LibrarySyncCore.AlbumMeta>()
        val savedAlbums = HashSet<String>()
        /** Row 2113: the History (song id, second), and what the user took out of it, as `RemovedPlays` keeps it. */
        val plays = LinkedHashSet<Pair<String, Long>>()
        private var removedPlays = listOf<String>()

        fun play(id: String, second: Long) = synchronized(lock) {
            if (id !in songs) addSong(id)
            plays += id to second
        }

        fun removePlay(id: String, second: Long) = synchronized(lock) {
            plays -= id to second
            removedPlays = removedPlays + LibrarySyncCore.playKey(id, second)
        }

        fun clearPlays(upTo: Long) = synchronized(lock) {
            plays.clear()
            removedPlays = listOf(RemovedPlays.ALL + upTo)
        }

        /** How many of the latest listens [readLocal] tells, as `LibrarySyncAdapter.PLAY_SYNC_LIMIT`. */
        var playWindow = Int.MAX_VALUE
        override suspend fun playsHere(keys: List<String>) =
            synchronized(lock) { plays.map { LibrarySyncCore.playKey(it.first, it.second) }.toSet().intersect(keys.toSet()) }
        override fun removedPlays() = synchronized(lock) { removedPlays }
        override fun forgetRemovedPlays(lines: List<String>) = synchronized(lock) { removedPlays = removedPlays - lines.toSet() }
        /** Row id → the YouTube playlist it is linked to (`PlaylistEntity.browseId`); [playlists] and [members] are by row id. */
        val browseIds = HashMap<String, String>()
        /** Biblioteca ▸ Fijados, local playlists only: row id → the pin's snapshot. */
        val pins = LinkedHashMap<String, LibrarySyncCore.PinMeta>()
        /** Row 2316: the artists followed here, and the taps `FollowTaps` keeps. */
        val follows = HashSet<String>()
        val followTaps = HashMap<String, String>()

        fun tapFollow(channel: String, on: Boolean) = synchronized(lock) {
            if (on) follows += channel else follows -= channel
            followTaps[LibrarySyncCore.followKey(channel)] =
                LibrarySyncCore.encodeFollow(LibrarySyncCore.FollowMeta("Artista $channel", "", on, System.nanoTime()))
        }

        override fun followTapsHere() = synchronized(lock) { followTaps.keys.toSet() }
        var applied = 0
        /** How many times [apply] was asked to set each like (song id → tries). */
        val likeTries = HashMap<String, Int>()

        fun saveAlbum(id: String) = synchronized(lock) {
            albums.getOrPut(id) { LibrarySyncCore.AlbumMeta("Álbum $id", "http://c/$id", "OLAK$id", 2020, 10, 2400) }
            savedAlbums += id
        }

        fun addSong(id: String, title: String = "Título $id") = synchronized(lock) {
            songs[id] = LibrarySyncCore.SongMeta(title, "Artista", "http://c/$id")
        }

        fun like(id: String) = synchronized(lock) {
            if (id !in songs) addSong(id)
            likes += id
        }

        private val lock = Any()

        private fun rows() = playlists.keys.map { LibrarySyncCore.PlaylistRow(it, browseIds[it]) }

        /** Row 900: the songs of [row] in their order here. */
        fun order(row: String): List<String> = synchronized(lock) { members.filter { it.first == row }.map { it.second } }

        /** Row 900: the user adds [song] to [row] at [index]. */
        fun insert(row: String, song: String, index: Int) = synchronized(lock) {
            if (song !in songs) addSong(song)
            val list = members.filter { it.first == row }.map { it.second }.toMutableList()
            list.add(index, song)
            setOrder(row, list)
        }

        /** Row 900: the user drags [song] of [row] to [index]. */
        fun move(row: String, song: String, index: Int) = synchronized(lock) {
            val songs = members.filter { it.first == row }.map { it.second }.toMutableList()
            songs.remove(song)
            songs.add(index, song)
            setOrder(row, songs)
        }

        private fun setOrder(row: String, songs: List<String>) {
            members.removeAll { it.first == row }
            songs.forEach { members += row to it }
        }

        override suspend fun readLocal(playlists: LibrarySyncCore.PlaylistIds, songMetaKnown: (String) -> Boolean): Map<String, String> = synchronized(lock) {
            val facts = LinkedHashMap<String, String>()
            val referenced = LinkedHashSet<String>()
            likes.forEach { facts[LibrarySyncCore.likeKey(it)] = "1"; referenced += it }
            val keyOf = rows().associate { it.id to playlists.keyOf(it) }
            // The same rule as LibrarySyncAdapter (row 741): one row per key says the list's name and songs.
            val sources = playlists.sources(rows())
            rows().forEach { row -> playlists.linkFact(row)?.let { (k, v) -> facts[k] = v } }
            this.playlists.forEach { (id, n) -> sources[id]?.let { k -> facts[LibrarySyncCore.playlistKey(k)] = LibrarySyncCore.encodePlaylistName(n) } }
            members.forEach { (p, s) -> sources[p]?.let { k -> facts[LibrarySyncCore.memberKey(k, s)] = "1"; referenced += s } }
            // Row 900: each song's position, as LibrarySyncAdapter does.
            members.groupBy({ it.first }, { it.second }).forEach { (p, songs) ->
                sources[p]?.let { k -> facts.putAll(LibrarySyncCore.PlaylistOrder.facts(k, songs, playlists.orderOf(k))) }
            }
            facts.putAll(followTaps)
            pins.forEach { (p, meta) -> keyOf[p]?.let { k -> facts[LibrarySyncCore.pinKey(LibrarySyncCore.PinRef("l", "P", k))] = LibrarySyncCore.encodePin(meta) } }
            dislikes.forEach { (set, id) -> facts[LibrarySyncCore.dislikeKey(set, id)] = "1" }
            savedAlbums.forEach { id ->
                facts[LibrarySyncCore.albumKey(id)] = "1"
                if (!songMetaKnown(LibrarySyncCore.albumMetaKey(id))) albums[id]?.let { facts[LibrarySyncCore.albumMetaKey(id)] = LibrarySyncCore.encodeAlbum(it) }
            }
            plays.sortedByDescending { it.second }.take(playWindow).forEach { (id, at) -> facts[LibrarySyncCore.playKey(id, at)] = "1"; referenced += id }
            referenced.filter { !songMetaKnown(LibrarySyncCore.songKey(it)) }.forEach { id ->
                songs[id]?.let { facts[LibrarySyncCore.songKey(id)] = LibrarySyncCore.encodeSong(it) }
            }
            facts
        }

        override suspend fun apply(plan: Plan): ApplyResult = synchronized(lock) {
            var unresolved = 0
            val unplaced = HashSet<String>()
            for ((id, meta) in plan.songs) if (id !in songs) songs[id] = meta
            // The same placing rules as LibrarySyncAdapter (row 740). A list that arrives here is created with its key as its row id.
            val targets = LibrarySyncCore.PlaylistTargets(rows(), plan.before, plan.after)
            for ((k, n) in plan.playlistUpserts) {
                val all = targets.rowsOf(k)
                if (all.isNotEmpty()) all.forEach { playlists[it] = n }
                else if (targets.forAddition(k) == null) { playlists[k] = n; targets.add(LibrarySyncCore.PlaylistRow(k, null)) }
            }
            for ((row, b) in targets.unlinked()) if (b !in browseIds.values) browseIds[row] = b
            for ((p, s) in plan.memberAdds) {
                val row = targets.forAddition(p)
                if (row != null && s in songs) members += row to s else { unresolved++; unplaced += LibrarySyncCore.memberKey(p, s) }
            }
            for (p in plan.plays) if (p.first in songs) plays += p else { unresolved++; unplaced += LibrarySyncCore.playKey(p.first, p.second) }
            plays -= plan.playRemovals.toSet()
            for ((id, _) in plan.likes) likeTries[id] = (likeTries[id] ?: 0) + 1
            for ((id, on) in plan.likes) if (on) { if (id in songs) likes += id else { unresolved++; unplaced += LibrarySyncCore.likeKey(id) } } else likes -= id
            for ((set, id, on) in plan.dislikes) if (on) dislikes += set to id else dislikes -= set to id
            for ((id, meta) in plan.albums) albums.putIfAbsent(id, meta)
            for ((id, on) in plan.albumSaves) if (on) { if (id in albums) savedAlbums += id else { unresolved++; unplaced += LibrarySyncCore.albumKey(id) } } else savedAlbums -= id
            for ((channel, value, meta) in plan.follows) {
                followTaps[LibrarySyncCore.followKey(channel)] = value
                if (meta.on) follows += channel else follows -= channel
            }
            for ((p, s) in plan.memberRemovals) targets.forRemoval(p).forEach { members -= it to s }
            for (p in plan.playlistRemovals) targets.forRemoval(p).forEach { row ->
                playlists -= row; browseIds -= row; pins -= row; members.removeAll { it.first == row }
            }
            for ((ref, meta) in plan.pinUpserts) {
                if (ref.scope != "l" || ref.code != "P" || !meta.local) continue
                val row = targets.forAddition(ref.id)
                if (row != null) pins[row] = meta else { unresolved++; unplaced += LibrarySyncCore.pinKey(ref) }
            }
            for (ref in plan.pinRemovals) if (ref.scope == "l" && ref.code == "P") targets.forRemoval(ref.id).forEach { pins -= it }
            for (key in plan.reorder) {
                val positions = plan.after.orderOf(key)
                if (positions.isEmpty()) continue
                for (row in targets.rowsOf(key)) setOrder(row, LibrarySyncCore.PlaylistOrder.sorted(members.filter { it.first == row }.map { it.second }, positions))
            }
            applied++
            ApplyResult(applied, unresolved, unplaced)
        }
    }

    class FakeLedger : LedgerPersistence {
        var stored = HashMap<String, Reg>()
        override fun load(): HashMap<String, Reg> = HashMap(stored)
        override fun append(regs: Collection<Reg>) { regs.forEach { stored[it.key] = it } }
        override fun compactIfBloated(map: Map<String, Reg>) = false
        override fun rewrite(map: Map<String, Reg>) { stored = HashMap(map) }
    }

    inner class Device(
        val id: String,
        clockSkewMs: Long = 0L,
        val enabled: () -> Boolean = { true },
        private var fresh: Boolean = false,
        /** A restarted app: the same library, ledger and since as an earlier instance, with nothing of its memory. */
        val backend: FakeBackend = FakeBackend(),
        val ledger: FakeLedger = FakeLedger(),
        var since: Long = 0L,
        clockKnown: () -> Boolean = { true },
        /** Row 900: the journal on «disk»; a restarted app gets the same one. */
        val journal: JournalPersistence = MemoryJournal(),
    ) {
        private val inbox = Channel<JsonObject>(Channel.UNLIMITED)
        @Volatile var online = false
        private var consumer: Job? = null
        val sync = LibrarySync(
            adapter = backend,
            store = ledger,
            sinceStore = object : SinceStore {
                override fun get() = since
                override fun put(value: Long) { since = value }
                override fun freshStart() = fresh
                override fun endFreshStart() { fresh = false }
            },
            scope = scope,
            sendMessage = { msg -> if (online) { room.receive(id, msg); true } else false },
            isEnabled = enabled,
            clock = { System.currentTimeMillis() + clockSkewMs },
            timing = LibrarySync.Timing(fastDelayMs = 20, slowDelayMs = 20, minIntervalMs = 20, pullTimeoutMs = 2_000),
            clockKnown = clockKnown,
            journal = journal,
            onRoomFull = { roomFullNotices++ },
        )

        /** Row 900: how many times the user was told the room is full. */
        @Volatile var roomFullNotices = 0

        /** [holdAnswers]: the room's answers wait in the inbox until [releaseAnswers] (a slow first pull after a reconnect). */
        fun connect(holdAnswers: Boolean = false) {
            online = true
            room.join(id, inbox)
            if (!holdAnswers) releaseAnswers()
            sync.onConnected(serverLib = 2)
        }

        fun releaseAnswers() {
            consumer = scope.launch { for (m in inbox) sync.handle(m) }
        }

        fun disconnect() {
            online = false
            room.leave(id)
            consumer?.cancel()
            sync.onDisconnected()
        }

        /** The user acts on this device: the hook the app calls (`libraryChanged`). */
        fun changed() = sync.kick(fast = true)
    }

    // 15 s, not 4 s: the simulation runs on the real clock and a loaded CI runner missed 4 s twice (beta6 and beta9
    // builds) on code nothing had changed. Only the ceiling grows: each check still returns as soon as it holds.
    private fun eventually(what: String, ms: Long = 15_000, condition: () -> Boolean) = runBlocking {
        try {
            // The condition reads the fakes' maps while the sync writes them: a read caught half-way is «not yet», not a failure.
            val holds = { try { condition() } catch (e: ConcurrentModificationException) { false } }
            withTimeout(ms) { while (!holds()) delay(10) }
        } catch (e: Exception) {
            throw AssertionError("never happened: $what", e)
        }
    }

    private fun settle() = runBlocking { delay(300) }

    // ── the scenarios ───────────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a new device receives the whole library of the other, songs included`() {
        val phone = Device("phone")
        phone.backend.like("s1"); phone.backend.like("s2")
        phone.backend.playlists["LPabcdefgh"] = "Gym"
        phone.backend.addSong("s3"); phone.backend.members += "LPabcdefgh" to "s3"
        phone.backend.dislikes += "song" to "bad1"
        phone.connect()
        settle()

        val tablet = Device("tablet")
        tablet.connect()
        eventually("tablet has the likes") { tablet.backend.likes == setOf("s1", "s2") }
        eventually("tablet has the playlist and its song") { tablet.backend.playlists["LPabcdefgh"] == "Gym" && ("LPabcdefgh" to "s3") in tablet.backend.members }
        assertTrue("the song's title came with it", tablet.backend.songs["s1"]?.title == "Título s1")
        assertTrue(("song" to "bad1") in tablet.backend.dislikes)
    }

    @Test
    fun `row 2316 - an artist followed on one device is followed on the others, and unfollowed too`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.connect(); tablet.connect()
        settle()
        phone.backend.tapFollow("UCband", true); phone.changed()
        eventually("the tablet follows") { "UCband" in tablet.backend.follows }
        tablet.backend.tapFollow("UCband", false); tablet.changed()
        eventually("the phone no longer follows") { "UCband" !in phone.backend.follows }
        // The account gave it back behind the ledger's back: taking it off again is still said.
        phone.backend.follows += "UCband"; tablet.backend.follows += "UCband"
        tablet.backend.tapFollow("UCband", false); tablet.changed()
        eventually("the phone hears the second unfollow") { "UCband" !in phone.backend.follows }
    }

    @Test
    fun `row 2316 - a follow the account's list has not shown yet is neither sent as gone nor lost`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.connect(); tablet.connect()
        settle()
        phone.backend.tapFollow("UCband", true); phone.changed()
        eventually("the tablet follows") { "UCband" in tablet.backend.follows }
        // The account's own list, behind: the follow leaves the library, no tap did it.
        tablet.backend.follows.clear(); tablet.changed()
        settle()
        assertTrue(LibrarySyncCore.decodeFollow(room.value("fo:UCband")!!)!!.on)
        assertTrue("UCband" in phone.backend.follows)
    }

    @Test
    fun `row 2316 - a follow an older version took without knowing it is applied, not sent back as gone`() {
        val phone = Device("phone")
        phone.connect()
        settle()
        phone.backend.tapFollow("UCband", true); phone.changed()
        eventually("the room has it") { room.value("fo:UCband") != null }
        val old = Device("tablet")
        old.connect()
        eventually("in its ledger") { "fo:UCband" in old.ledger.stored && "UCband" in old.backend.follows }
        settle()
        old.disconnect()
        old.backend.follows.clear(); old.backend.followTaps.clear()
        val updated = Device("tablet", backend = old.backend, ledger = old.ledger, since = old.since)
        updated.connect()
        eventually("the updated app follows") { "UCband" in updated.backend.follows }
        settle()
        assertTrue(LibrarySyncCore.decodeFollow(room.value("fo:UCband")!!)!!.on)
    }

    @Test
    fun `a big library pushed in many batches does not make the other device pull it over and over`() {
        val phone = Device("phone")
        for (i in 1..7_000) phone.backend.like("big$i")
        val tablet = Device("tablet")
        tablet.connect() // already in the room while the phone sends everything: it gets one «lib_ops» per batch
        phone.connect()
        eventually("the tablet has every like", ms = 20_000) { tablet.backend.likes.size == 7_000 }
        settle()
        val pages = 14_000 / 400 + 1
        assertTrue("the tablet asked ${room.pulls} times for ~$pages pages of data", room.pulls <= pages * 4)
        // And once caught up it can send: a like made on the tablet reaches the phone.
        tablet.backend.addSong("fresh"); tablet.backend.like("fresh"); tablet.changed()
        eventually("the phone gets the like the tablet made after catching up", ms = 10_000) { "fresh" in phone.backend.likes }
    }

    @Test
    fun `a saved album travels as the album only, never as likes of its songs, and an unsave travels too`() {
        val phone = Device("phone")
        phone.backend.saveAlbum("MPREb_one")
        phone.backend.like("solo") // a song liked on its own
        phone.connect()
        settle()
        val tablet = Device("tablet")
        tablet.connect()
        eventually("the tablet has the saved album with its details") {
            "MPREb_one" in tablet.backend.savedAlbums && tablet.backend.albums["MPREb_one"]?.title == "Álbum MPREb_one"
        }
        assertEquals("the album's songs are NOT liked on the other device", setOf("solo"), tablet.backend.likes)
        phone.backend.savedAlbums -= "MPREb_one"; phone.changed()
        eventually("the unsave reaches the tablet") { "MPREb_one" !in tablet.backend.savedAlbums }
        tablet.backend.saveAlbum("MPREb_two"); tablet.changed()
        eventually("an album saved on the tablet reaches the phone") { "MPREb_two" in phone.backend.savedAlbums }
    }

    @Test
    fun `a like, an unlike and a dislike made on one device show up on the other live`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.connect(); tablet.connect()
        settle()

        phone.backend.like("liveSong"); phone.changed()
        eventually("the like reaches the tablet") { "liveSong" in tablet.backend.likes }

        phone.backend.dislikes += "artist" to "UC1"; phone.changed()
        eventually("the dislike reaches the tablet") { ("artist" to "UC1") in tablet.backend.dislikes }

        phone.backend.likes -= "liveSong"; phone.changed()
        eventually("the unlike reaches the tablet") { "liveSong" !in tablet.backend.likes }
    }

    @Test
    fun `playlist edits travel - create, add, remove, rename, delete`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.connect(); tablet.connect()
        settle()

        phone.backend.playlists["LPplaylist1"] = "Mi lista"; phone.backend.addSong("a"); phone.backend.addSong("b")
        phone.backend.members += "LPplaylist1" to "a"; phone.backend.members += "LPplaylist1" to "b"
        phone.changed()
        eventually("create + add") { tablet.backend.playlists["LPplaylist1"] == "Mi lista" && tablet.backend.members.size == 2 }

        phone.backend.members -= "LPplaylist1" to "a"; phone.changed()
        eventually("remove a song") { tablet.backend.members == setOf("LPplaylist1" to "b") }

        phone.backend.playlists["LPplaylist1"] = "Renombrada"; phone.changed()
        eventually("rename") { tablet.backend.playlists["LPplaylist1"] == "Renombrada" }

        phone.backend.playlists.remove("LPplaylist1"); phone.backend.members.clear(); phone.changed()
        eventually("delete") { tablet.backend.playlists.isEmpty() && tablet.backend.members.isEmpty() }
    }

    @Test
    fun `changes made while a device was offline arrive when it connects`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.connect(); tablet.connect()
        settle()
        tablet.disconnect()

        phone.backend.like("whileAway"); phone.backend.playlists["LPawaytest1"] = "Mientras no estabas"
        phone.changed()
        settle()
        assertTrue("the tablet was away, it knows nothing", "whileAway" !in tablet.backend.likes)

        tablet.connect()
        eventually("it catches up on connect") { "whileAway" in tablet.backend.likes && tablet.backend.playlists["LPawaytest1"] == "Mientras no estabas" }
    }

    @Test
    fun `a change made while OFFLINE is sent when the device reconnects, not lost`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.connect(); tablet.connect()
        settle()
        phone.disconnect()
        phone.backend.like("offlineLike")
        phone.changed() // nothing can be sent: the hook is a no-op while disconnected
        settle()
        assertTrue("offlineLike" !in tablet.backend.likes)

        phone.connect()
        eventually("the offline like goes out on reconnect") { "offlineLike" in tablet.backend.likes }
    }

    // Owner 2026-11-22: a change made while a device was away used to get its time when it was SENT, i.e. after the room's
    // state had already been applied over it. These three pin «newest wins by when the change was MADE».

    @Test
    fun `a like made offline is not undone by an older unlike the room got while the device was away`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("known")
        phone.connect(); tablet.connect()
        eventually("both caught up") { "known" in tablet.backend.likes }
        settle()
        tablet.disconnect()
        // Monday: the phone likes Y and then changes its mind.
        phone.backend.like("Y"); phone.changed()
        eventually("the like is in the room") { room.value("lk:Y") == "1" }
        phone.backend.likes -= "Y"; phone.changed()
        eventually("the unlike is in the room") { room.value("lk:Y") == "0" }
        settle()
        // Tuesday, offline: the tablet likes Y.
        tablet.backend.like("Y"); tablet.changed()
        settle()
        tablet.connect()
        eventually("the tablet's newer like reaches the room") { room.value("lk:Y") == "1" }
        eventually("and the phone") { "Y" in phone.backend.likes }
        settle()
        assertTrue("the tablet kept its like", "Y" in tablet.backend.likes)
    }

    @Test
    fun `an unlike made offline is not undone by an older like the room got while the device was away`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("Y")
        phone.connect(); tablet.connect()
        eventually("both have Y") { "Y" in tablet.backend.likes }
        settle()
        tablet.disconnect()
        // Monday: the phone unlikes Y and likes it again.
        phone.backend.likes -= "Y"; phone.changed()
        eventually("the unlike is in the room") { room.value("lk:Y") == "0" }
        phone.backend.like("Y"); phone.changed()
        eventually("the like is in the room again") { room.value("lk:Y") == "1" }
        settle()
        // Tuesday, offline: the tablet unlikes Y.
        tablet.backend.likes -= "Y"; tablet.changed()
        settle()
        tablet.connect()
        eventually("the tablet's newer unlike reaches the room") { room.value("lk:Y") == "0" }
        eventually("and the phone") { "Y" !in phone.backend.likes }
        settle()
        assertFalse("the tablet kept its unlike", "Y" in tablet.backend.likes)
    }

    /** Row 753: back in the room, a change made before the first pull has landed keeps its time too. */
    @Test
    fun `a like made while the first pull after a reconnect is on its way is not undone by an older unlike`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("known")
        phone.connect(); tablet.connect()
        eventually("both caught up") { "known" in tablet.backend.likes }
        settle()
        tablet.disconnect()
        // Monday: the phone likes Y and then changes its mind.
        phone.backend.like("Y"); phone.changed()
        eventually("the like is in the room") { room.value("lk:Y") == "1" }
        phone.backend.likes -= "Y"; phone.changed()
        eventually("the unlike is in the room") { room.value("lk:Y") == "0" }
        settle()
        // Tuesday: the tablet is back in the room and likes Y before the answer to its first pull has arrived.
        tablet.connect(holdAnswers = true)
        tablet.backend.like("Y"); tablet.changed()
        settle()
        tablet.releaseAnswers()
        eventually("the tablet's newer like reaches the room") { room.value("lk:Y") == "1" }
        eventually("and the phone") { "Y" in phone.backend.likes }
        settle()
        assertTrue("the tablet kept its like", "Y" in tablet.backend.likes)
    }

    @Test
    fun `a change the room got AFTER the offline one still wins`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("Y")
        phone.connect(); tablet.connect()
        eventually("both have Y") { "Y" in tablet.backend.likes }
        settle()
        tablet.disconnect()
        // First the offline tablet unlikes Y, then the phone unlikes and likes it again: the phone's like is the newest.
        tablet.backend.likes -= "Y"; tablet.changed()
        settle()
        phone.backend.likes -= "Y"; phone.changed()
        eventually("the unlike is in the room") { room.value("lk:Y") == "0" }
        phone.backend.like("Y"); phone.changed()
        eventually("the like is in the room again") { room.value("lk:Y") == "1" }
        settle()
        tablet.connect()
        eventually("the newest change, the phone's like, reaches the tablet") { "Y" in tablet.backend.likes }
        settle()
        assertEquals("1", room.value("lk:Y"))
        assertTrue("Y" in phone.backend.likes)
    }

    @Test
    fun `a device that never caught up with the room does not turn the library it brought into new changes while offline`() {
        val tablet = Device("tablet")
        repeat(3) { tablet.backend.like("w$it") }
        tablet.connect()
        eventually("the room has the likes") { (0 until 3).all { room.value("lk:w$it") == "1" } }
        tablet.backend.likes.clear(); tablet.changed()
        eventually("the room has the removals") { (0 until 3).all { room.value("lk:w$it") == "0" } }

        // A phone new to this room still has them, and something kicks its sync before it ever connects.
        val phone = Device("phone")
        repeat(3) { phone.backend.like("w$it") }
        phone.changed()
        settle()
        assertTrue("nothing recorded before the first catch-up", phone.ledger.stored.isEmpty())
        phone.connect()
        eventually("the phone caught up") { (0 until 3).all { phone.ledger.stored["lk:w$it"]?.value == "0" } }
        settle()
        assertTrue("the room's removals stand", (0 until 3).all { room.value("lk:w$it") == "0" })
        assertTrue("nothing the user removed came back on the tablet", tablet.backend.likes.isEmpty())
    }

    // Review of the offline stamp: a change nobody watched being made must not be dated when it is FOUND, or an old change of a
    // stale device beats newer changes of the others. In these cases the room's newer change wins, as before the stamp existed.

    private fun twoDevicesWithPlaylist(tablet: Device): Device {
        val phone = Device("phone")
        phone.backend.playlists["LPgymgymgy"] = "Gym"
        phone.connect(); tablet.connect()
        eventually("the tablet has the playlist") { tablet.backend.playlists["LPgymgymgy"] == "Gym" }
        settle()
        return phone
    }

    @Test
    fun `a rename made while Biblioteca was off does not beat a newer rename once it is back on offline`() {
        var on = true
        val tablet = Device("tablet", enabled = { on })
        val phone = twoDevicesWithPlaylist(tablet)
        // Monday: Biblioteca off on the tablet, the playlist renamed there.
        on = false
        tablet.backend.playlists["LPgymgymgy"] = "Correr"; tablet.changed()
        settle()
        // Tuesday: renamed on the phone.
        phone.backend.playlists["LPgymgymgy"] = "Gym 2"; phone.changed()
        eventually("the phone's rename is in the room") { room.value("pl:LPgymgymgy") == LibrarySyncCore.encodePlaylistName("Gym 2") }
        // Friday: the tablet, offline, turns Biblioteca back on and something changes in its database.
        tablet.disconnect()
        on = true
        tablet.changed()
        settle()
        tablet.connect()
        eventually("the newer rename reaches the tablet") { tablet.backend.playlists["LPgymgymgy"] == "Gym 2" }
        settle()
        assertEquals(LibrarySyncCore.encodePlaylistName("Gym 2"), room.value("pl:LPgymgymgy"))
        assertEquals("Gym 2", phone.backend.playlists["LPgymgymgy"])
    }

    @Test
    fun `a change made while the app was not running does not beat a newer one after a restart offline`() {
        val tablet = Device("tablet")
        val phone = twoDevicesWithPlaylist(tablet)
        // Monday: the tablet's sync is gone (app or service not running) and something renames the playlist there.
        tablet.disconnect(); tablet.sync.stop()
        tablet.backend.playlists["LPgymgymgy"] = "Correr"
        settle()
        // Tuesday: renamed on the phone.
        phone.backend.playlists["LPgymgymgy"] = "Gym 2"; phone.changed()
        eventually("the phone's rename is in the room") { room.value("pl:LPgymgymgy") == LibrarySyncCore.encodePlaylistName("Gym 2") }
        // Friday: the app starts again, still offline, with the same library, ledger and since.
        val restarted = Device("tablet", backend = tablet.backend, ledger = tablet.ledger, since = tablet.since)
        restarted.changed()
        settle()
        assertTrue("nothing recorded by an instance that never caught up", restarted.ledger.stored["pl:LPgymgymgy"]?.pending != true)
        restarted.connect()
        eventually("the newer rename reaches the tablet") { restarted.backend.playlists["LPgymgymgy"] == "Gym 2" }
        settle()
        assertEquals(LibrarySyncCore.encodePlaylistName("Gym 2"), room.value("pl:LPgymgymgy"))
    }

    @Test
    fun `without the server's time in this process a fast clock never dates an offline change`() {
        // Two hours fast, and no hello_ok ever gave this process the server's offset.
        val tablet = Device("tablet", clockSkewMs = 2 * 3_600_000L, clockKnown = { false })
        val phone = twoDevicesWithPlaylist(tablet)
        tablet.disconnect()
        tablet.backend.playlists["LPgymgymgy"] = "Correr"; tablet.changed()
        settle()
        phone.backend.playlists["LPgymgymgy"] = "Gym 2"; phone.changed()
        eventually("the phone's rename is in the room") { room.value("pl:LPgymgymgy") == LibrarySyncCore.encodePlaylistName("Gym 2") }
        tablet.connect()
        eventually("the newer rename reaches the tablet") { tablet.backend.playlists["LPgymgymgy"] == "Gym 2" }
        settle()
        assertEquals(LibrarySyncCore.encodePlaylistName("Gym 2"), room.value("pl:LPgymgymgy"))
    }

    @Test
    fun `nothing echoes - once both agree, no more messages are pushed`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("s1")
        phone.connect(); tablet.connect()
        eventually("agree") { "s1" in tablet.backend.likes }
        settle()
        val pushesAfterSync = room.pushes
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("no new registers from an unchanged library", head, room.head)
        assertEquals(pushesAfterSync, room.pushes)
    }

    @Test
    fun `a device whose clock is an hour behind still wins when it unlikes what the other one liked later`() {
        val phone = Device("phone", clockSkewMs = 0)
        val tablet = Device("tablet", clockSkewMs = -3_600_000L)
        phone.connect(); tablet.connect()
        settle()
        phone.backend.like("song"); phone.changed()
        eventually("tablet has the like") { "song" in tablet.backend.likes }

        tablet.backend.likes -= "song"; tablet.changed() // its clock says an hour AGO — the unlike must not be discarded as old
        eventually("the unlike wins on the phone") { "song" !in phone.backend.likes }
    }

    @Test
    fun `a mass deletion from the other device is held, additions still arrive`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        repeat(40) { phone.backend.like("keep$it") }
        phone.connect(); tablet.connect()
        eventually("tablet has all 40") { tablet.backend.likes.size == 40 }
        settle()

        // the phone is wiped (a bug, an emptied account): 40 removals plus one genuine new like
        phone.backend.likes.clear(); phone.backend.like("genuinelyNew"); phone.changed()
        eventually("the new like arrives") { "genuinelyNew" in tablet.backend.likes }
        settle()
        assertTrue("the removals were held: the tablet still has its likes", tablet.backend.likes.size >= 40)
    }

    @Test
    fun `a device new to the room keeps what a braked mass removal took away, and never sends it back as new`() {
        val tablet = Device("tablet")
        repeat(40) { tablet.backend.like("w$it") }
        tablet.connect()
        eventually("the room has the 40 likes") { (0 until 40).all { room.value("lk:w$it") == "1" } }
        // The user clears all 40 at once on the tablet: more than the brake lets another device apply.
        tablet.backend.likes.clear(); tablet.changed()
        eventually("the room has the 40 removals") { (0 until 40).all { room.value("lk:w$it") == "0" } }

        // A phone joins this room with an empty ledger (a room switch, a new pairing) and still has those 40 in its library.
        val phone = Device("phone")
        repeat(40) { phone.backend.like("w$it") }
        phone.connect()
        eventually("the phone caught up") { phone.ledger.stored.keys.count { it.startsWith("lk:") } == 40 }
        phone.changed()
        settle(); settle()
        assertEquals("the phone's copies were not deleted on a hunch", 40, phone.backend.likes.size)
        assertTrue("and not sent back to the room as new likes", (0 until 40).all { room.value("lk:w$it") == "0" })
        assertTrue("so nothing the user removed came back on the tablet", tablet.backend.likes.isEmpty())
    }

    @Test
    fun `a stopped sync sends no pull on the socket, and a sync that is not connected applies no state`() {
        val phone = Device("phone")
        phone.connect()
        eventually("the phone caught up") { DeviceSyncHub.libraryStatus.value is DeviceSyncHub.LibraryStatus.Synced }
        settle()
        // The room changes (a room switch stops this instance): a late signal must not make it pull on the new socket.
        phone.sync.stop()
        val pulls = room.pulls
        runBlocking { phone.sync.handle(buildJsonObject { put("t", "lib_ops"); put("seq", 1) }) }
        settle()
        assertEquals("the stopped instance sent no lib_pull", pulls, room.pulls)

        // A state that arrives before this instance is connected (a stale answer from the previous room) is not applied.
        val tablet = Device("tablet")
        runBlocking {
            tablet.sync.handle(buildJsonObject {
                put("t", "lib_state"); put("seq", 7); put("more", false)
                put("items", buildJsonArray {
                    add(buildJsonArray { add(JsonPrimitive("sg:stale")); add(JsonPrimitive(1L)); add(JsonPrimitive(LibrarySyncCore.encodeSong(LibrarySyncCore.SongMeta("t", "a", "c")))) })
                    add(buildJsonArray { add(JsonPrimitive("lk:stale")); add(JsonPrimitive(1L)); add(JsonPrimitive("1")) })
                })
            })
        }
        assertTrue("nothing was applied", tablet.backend.likes.isEmpty() && tablet.backend.songs.isEmpty())
        assertTrue("and nothing was written to its ledger", tablet.ledger.stored.isEmpty())
    }

    @Test
    fun `an old server is reported, not waited for in silence`() {
        val phone = Device("phone")
        phone.online = true
        room.join("phone", Channel(Channel.UNLIMITED))
        phone.sync.onConnected(serverLib = 0)
        assertEquals(DeviceSyncHub.LibraryStatus.ServerOutdated, DeviceSyncHub.libraryStatus.value)
        assertFalse(DeviceSyncHub.libraryOwnedByDevices)
        assertEquals("no library message was sent to a server that cannot answer", 0, room.pushes)
    }

    @Test
    fun `switched off, the library sync sends and applies nothing`() {
        var on = false
        val phone = Device("phone", enabled = { on }); val tablet = Device("tablet")
        phone.backend.like("s1")
        phone.connect(); tablet.connect()
        settle()
        assertTrue("s1" !in tablet.backend.likes)
        assertEquals(0L, room.head)
        on = true
        phone.sync.resync()
        eventually("switched on, it syncs") { "s1" in tablet.backend.likes }
    }

    @Test
    fun `the status says what happened`() {
        val phone = Device("phone")
        phone.backend.like("s1")
        phone.connect()
        eventually("synced status") { DeviceSyncHub.libraryStatus.value is DeviceSyncHub.LibraryStatus.Synced }
        val s = DeviceSyncHub.libraryStatus.value as DeviceSyncHub.LibraryStatus.Synced
        assertTrue(s.known >= 1)
        eventually("nothing left to send") { (DeviceSyncHub.libraryStatus.value as? DeviceSyncHub.LibraryStatus.Synced)?.pending == 0 }
    }

    @Test
    fun `a register of a family this build does not understand is never removed by it`() {
        val phone = Device("phone")
        phone.backend.like("s1")
        phone.connect()
        eventually("the phone's like is in the room") { room.value("lk:s1") == "1" }
        // A newer app version wrote a kind of register this build cannot read.
        room.receive("newer", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { add(buildJsonArray { add(JsonPrimitive("zz:future")); add(JsonPrimitive(System.currentTimeMillis())); add(JsonPrimitive("1")) }) })
        })
        val tablet = Device("tablet")
        tablet.connect()
        eventually("the tablet caught up") { "s1" in tablet.backend.likes }
        tablet.changed(); phone.changed()
        settle(); settle()
        assertEquals("the unknown register is still on in the room", "1", room.value("zz:future"))
    }

    @Test
    fun `a playlist song that arrives a page before its playlist is placed later, never sent back as a removal`() {
        val phone = Device("phone")
        phone.backend.addSong("m1")
        phone.backend.playlists["LPbig"] = "Antes"
        phone.backend.members += "LPbig" to "m1"
        for (i in 1..450) phone.backend.like("many$i")
        phone.connect()
        // 450 likes + 450 songs + the list + its song + that song + (row 900) the song's position in the list.
        eventually("the phone sent its library", ms = 10_000) { room.head == 904L }
        // A rename gives the playlist a newer place in the room's log: after its song, two pages later.
        phone.backend.playlists["LPbig"] = "Después"; phone.changed()
        eventually("the rename is in the room") { room.value("pl:LPbig") == LibrarySyncCore.encodePlaylistName("Después") }
        // A like of a song no device ever described: it can never be placed here.
        room.receive("other", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { add(buildJsonArray { add(JsonPrimitive("lk:ghost")); add(JsonPrimitive(System.currentTimeMillis())); add(JsonPrimitive("1")) }) })
        })

        val tablet = Device("tablet")
        tablet.connect()
        eventually("the tablet placed the song once its playlist arrived", ms = 10_000) {
            tablet.backend.playlists["LPbig"] == "Después" && ("LPbig" to "m1") in tablet.backend.members
        }
        tablet.changed(); phone.changed()
        settle(); settle()
        assertEquals("the song is still in the playlist in the room", "1", room.value("pm:LPbig:m1"))
        assertTrue("and on the phone", ("LPbig" to "m1") in phone.backend.members)
        assertEquals("what cannot be placed is not removed either", "1", room.value("lk:ghost"))
    }

    @Test
    fun `a register this device cannot decode is parked, never sent back as a removal that deletes it on the device that made it`() {
        val phone = Device("phone")
        phone.backend.playlists["LPblankname"] = " " // the create dialog only rejects an EMPTY name
        phone.connect()
        eventually("the playlist is in the room") { room.value("pl:LPblankname") == LibrarySyncCore.encodePlaylistName(" ") }
        // A pin with a blank title (or from a newer version) that this build cannot draw.
        val pin = LibrarySyncCore.pinKey(LibrarySyncCore.PinRef("l", "P", "PLblank"))
        val pinValue = LibrarySyncCore.encodePin(LibrarySyncCore.PinMeta(" "))
        room.receive("newer", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { add(buildJsonArray { add(JsonPrimitive(pin)); add(JsonPrimitive(System.currentTimeMillis())); add(JsonPrimitive(pinValue)) }) })
        })

        val tablet = Device("tablet")
        tablet.connect()
        eventually("the tablet caught up") { tablet.ledger.stored.containsKey("pl:LPblankname") && tablet.ledger.stored.containsKey(pin) }
        tablet.changed(); phone.changed()
        settle(); settle()
        assertEquals("the playlist is still in the room", LibrarySyncCore.encodePlaylistName(" "), room.value("pl:LPblankname"))
        assertEquals("and on the phone that made it", " ", phone.backend.playlists["LPblankname"])
        assertEquals("the pin is still in the room", pinValue, room.value(pin))
    }

    @Test
    fun `a parked like that becomes real here is no longer parked - the user's unlike goes out and the old like does not come back`() {
        val tablet = Device("tablet")
        tablet.connect()
        settle()
        // A like of a song this device has never seen: it cannot be placed, so it is parked.
        room.receive("other", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { add(buildJsonArray { add(JsonPrimitive("lk:ghost")); add(JsonPrimitive(System.currentTimeMillis())); add(JsonPrimitive("1")) }) })
        })
        eventually("the tablet parked the like") { tablet.ledger.stored["lk:ghost"]?.parked == true }
        // The song reaches the tablet another way and the user likes it here; then changes their mind.
        tablet.backend.like("ghost"); tablet.changed()
        settle()
        tablet.backend.likes -= "ghost"; tablet.changed()
        eventually("the unlike reaches the room") { room.value("lk:ghost") == "0" }
        // Something else arrives and the tablet pulls again: the old like must not be applied again.
        room.receive("other", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { add(buildJsonArray { add(JsonPrimitive("dk:song:other")); add(JsonPrimitive(System.currentTimeMillis())); add(JsonPrimitive("1")) }) })
        })
        eventually("the tablet pulled again") { ("song" to "other") in tablet.backend.dislikes }
        settle()
        assertFalse("the unlike stands", "ghost" in tablet.backend.likes)
        assertEquals("0", room.value("lk:ghost"))
    }

    @Test
    fun `a parked like is retried once after a 5-page download, not after every page, and is placed when its song arrived`() {
        val tablet = Device("tablet")
        tablet.connect()
        settle()
        room.receive("other", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { add(buildJsonArray { add(JsonPrimitive("lk:ghost")); add(JsonPrimitive(System.currentTimeMillis())); add(JsonPrimitive("1")) }) })
        })
        eventually("the tablet parked the like") { tablet.ledger.stored["lk:ghost"]?.parked == true }
        tablet.disconnect()
        // While the tablet is away: 1 700 changes (five pages of 400), the song of the like last.
        val now = System.currentTimeMillis()
        room.receive("other", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray {
                repeat(1_700) { add(buildJsonArray { add(JsonPrimitive("dk:song:d$it")); add(JsonPrimitive(now)); add(JsonPrimitive("1")) }) }
                add(buildJsonArray {
                    add(JsonPrimitive(LibrarySyncCore.songKey("ghost")))
                    add(JsonPrimitive(now))
                    add(JsonPrimitive(LibrarySyncCore.encodeSong(LibrarySyncCore.SongMeta("Título ghost", "Artista", "http://c/ghost"))))
                })
            })
        })
        val triesBefore = tablet.backend.likeTries["ghost"] ?: 0
        val pullsBefore = room.pulls
        tablet.connect()
        eventually("the tablet caught up and placed the like", ms = 10_000) { tablet.since == room.head && "ghost" in tablet.backend.likes }
        settle()
        assertTrue("it was a download of five pages (pulls=${room.pulls - pullsBefore})", room.pulls - pullsBefore >= 5)
        val tries = (tablet.backend.likeTries["ghost"] ?: 0) - triesBefore
        assertTrue("the parked like was tried $tries times during the download", tries in 1..2)
        assertFalse("and it is no longer parked", tablet.ledger.stored["lk:ghost"]?.parked == true)
    }

    @Test
    fun `after a backup is restored the room wins over the old library, and what only the backup had is added`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        repeat(40) { phone.backend.like("r$it") }
        phone.connect(); tablet.connect()
        eventually("the tablet has all 40") { tablet.backend.likes.size == 40 }
        // The user removes 20 on the tablet, ten at a time: each step is a normal tidy-up, under the brake (also on the restored phone).
        for (step in 0 until 2) {
            for (i in step * 10 until step * 10 + 10) tablet.backend.likes -= "r$i"
            tablet.changed()
            eventually("step $step reaches the phone") { phone.backend.likes.size == 40 - (step + 1) * 10 }
        }
        phone.disconnect()

        // The phone restores an old backup (all 40 likes, plus one only the backup had); its sync memory starts empty and fresh.
        val restored = Device("phone", fresh = true)
        repeat(40) { restored.backend.like("r$it") }
        restored.backend.like("onlyInBackup")
        restored.connect()
        val kept = (20 until 40).map { "r$it" }.toSet()
        eventually("the room's removals win on the restored phone") { restored.backend.likes == kept + "onlyInBackup" }
        eventually("what only the backup had reaches the tablet") { "onlyInBackup" in tablet.backend.likes }
        settle(); settle()
        assertEquals("nothing the user removed came back", kept + "onlyInBackup", tablet.backend.likes)
        assertTrue((0 until 20).all { room.value("lk:r$it") == "0" })
    }

    @Test
    fun `a backup restored while the room holds a mass removal the other devices braked is not wiped, and brings nothing back`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        repeat(40) { phone.backend.like("b$it") }
        phone.connect(); tablet.connect()
        eventually("the tablet has all 40") { tablet.backend.likes.size == 40 }
        settle()
        // A faulty device pushes 40 removals at once: the tablet brakes them and keeps its likes.
        val now = System.currentTimeMillis()
        room.receive("faulty", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { repeat(40) { add(buildJsonArray { add(JsonPrimitive("lk:b$it")); add(JsonPrimitive(now)); add(JsonPrimitive("0")) }) } })
        })
        settle(); settle()
        assertEquals("the tablet braked the removals", 40, tablet.backend.likes.size)
        phone.disconnect()

        // The phone restores its backup (the same 40 likes); its sync memory starts empty and fresh.
        val restored = Device("phone", fresh = true)
        repeat(40) { restored.backend.like("b$it") }
        restored.connect()
        eventually("the restored phone caught up") { restored.ledger.stored.keys.count { it.startsWith("lk:") } == 40 }
        restored.changed()
        settle(); settle()
        assertEquals("the restored library was not wiped by the room's removals", 40, restored.backend.likes.size)
        assertTrue("and the held removals were not sent back as new likes", (0 until 40).all { room.value("lk:b$it") == "0" })
        assertEquals(40, tablet.backend.likes.size)
    }

    // Row 740: a local list that LibraryUploadSync links to the YouTube account gets a browseId. It used to travel under that browseId
    // from then on: the other devices saw «list deleted, new list created», and with a big list the brake kept the deletion = two lists.

    private fun Device.listWithSongs(id: String, name: String, songs: Int, prefix: String) {
        backend.playlists[id] = name
        for (i in 1..songs) { backend.addSong("$prefix$i"); backend.members += id to "$prefix$i" }
    }

    private fun Device.songsOf(row: String) = backend.members.filter { it.first == row }.map { it.second }.toSet()

    @Test
    fun `a list linked to YouTube on one device stays one list on the other, with its songs and its pin`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPgymgymgy", "Gym", 5, "g")
        phone.backend.pins["LPgymgymgy"] = LibrarySyncCore.PinMeta("Gym", local = true, at = 1L)
        phone.connect(); tablet.connect()
        eventually("the tablet has the list, its songs and its pin") { tablet.songsOf("LPgymgymgy").size == 5 && "LPgymgymgy" in tablet.backend.pins }
        settle()
        val head = room.head

        phone.backend.browseIds["LPgymgymgy"] = "PLgymOnYouTube"; phone.changed() // LibraryUploadSync linked it
        eventually("the link reached the room") { room.head > head }
        settle(); settle()
        assertEquals("one list on the tablet", setOf("LPgymgymgy"), tablet.backend.playlists.keys)
        assertEquals((1..5).map { "g$it" }.toSet(), tablet.songsOf("LPgymgymgy"))
        assertEquals("its pin", setOf("LPgymgymgy"), tablet.backend.pins.keys)
        assertEquals("and one on the phone", setOf("LPgymgymgy"), phone.backend.playlists.keys)
        assertEquals("nothing was removed in the room", LibrarySyncCore.encodePlaylistName("Gym"), room.value("pl:LPgymgymgy"))
        assertTrue((1..5).all { room.value("pm:LPgymgymgy:g$it") == "1" })
        assertEquals(LibrarySyncCore.encodePin(LibrarySyncCore.PinMeta("Gym", local = true, at = 1L)), room.value("pn:l:P:LPgymgymgy"))
        assertEquals("no second key for the same list", null, room.value("pl:PLgymOnYouTube"))
        eventually("the tablet learned the link") { tablet.backend.browseIds["LPgymgymgy"] == "PLgymOnYouTube" }
    }

    @Test
    fun `a big list linked on one device is never left duplicated by the mass-removal brake on the other`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPbigbigbig", "Todo", 60, "b")
        phone.connect(); tablet.connect()
        eventually("the tablet has the 60 songs") { tablet.songsOf("LPbigbigbig").size == 60 }
        settle()
        val head = room.head

        phone.backend.browseIds["LPbigbigbig"] = "PLtodo"; phone.changed()
        eventually("the link reached the room") { room.head > head }
        settle(); settle()
        assertEquals("one list, not two", setOf("LPbigbigbig"), tablet.backend.playlists.keys)
        assertEquals(60, tablet.songsOf("LPbigbigbig").size)
        assertTrue("no removal was ever held", tablet.ledger.stored.values.none { LibrarySyncCore.isHeld(it) })
        assertTrue("the room still has every song of the list", (1..60).all { room.value("pm:LPbigbigbig:b$it") == "1" })
    }

    @Test
    fun `both devices linking the same list to the same YouTube playlist leave one list and nothing removed`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPsamesame", "Misma", 30, "m")
        phone.connect(); tablet.connect()
        eventually("the tablet has the list") { tablet.songsOf("LPsamesame").size == 30 }
        settle()
        // Both link it while away from the room (each device's own LibraryUploadSync found the same playlist on the account).
        phone.disconnect(); tablet.disconnect()
        phone.backend.browseIds["LPsamesame"] = "PLmisma"; phone.changed()
        tablet.backend.browseIds["LPsamesame"] = "PLmisma"; tablet.changed()
        settle()
        phone.connect(); tablet.connect()
        settle(); settle()
        for (d in listOf(phone, tablet)) {
            assertEquals(setOf("LPsamesame"), d.backend.playlists.keys)
            assertEquals(30, d.songsOf("LPsamesame").size)
        }
        assertEquals(LibrarySyncCore.encodePlaylistName("Misma"), room.value("pl:LPsamesame"))
        assertTrue((1..30).all { room.value("pm:LPsamesame:m$it") == "1" })
        assertEquals(null, room.value("pl:PLmisma"))
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("and nothing echoes afterwards", head, room.head)
    }

    @Test
    fun `both devices linking the same list to two different YouTube playlists still leave one list, and nothing ping-pongs`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPracerace", "Carrera", 5, "r")
        phone.connect(); tablet.connect()
        eventually("the tablet has the list") { tablet.songsOf("LPracerace").size == 5 }
        settle()
        phone.disconnect(); tablet.disconnect()
        phone.backend.browseIds["LPracerace"] = "PLfromPhone"; phone.changed()
        tablet.backend.browseIds["LPracerace"] = "PLfromTablet"; tablet.changed()
        settle()
        phone.connect(); tablet.connect()
        settle(); settle()
        for (d in listOf(phone, tablet)) assertEquals(setOf("LPracerace"), d.backend.playlists.keys)
        assertEquals("each device keeps the link it made", "PLfromPhone", phone.backend.browseIds["LPracerace"])
        assertEquals("PLfromTablet", tablet.backend.browseIds["LPracerace"])
        assertEquals(LibrarySyncCore.encodePlaylistName("Carrera"), room.value("pl:LPracerace"))
        assertTrue(room.value("pb:LPracerace") in setOf("PLfromPhone", "PLfromTablet"))
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("the two links do not fight", head, room.head)
    }

    @Test
    fun `a device that already has the YouTube copy of a linked list gets no second one, and its extra song reaches the other`() {
        val phone = Device("phone")
        phone.listWithSongs("LPgymgymgy", "Gym", 5, "g")
        phone.connect()
        settle()
        phone.backend.browseIds["LPgymgymgy"] = "PLgymOnYouTube"; phone.changed()
        eventually("the link is in the room") { room.value("pb:LPgymgymgy") == "PLgymOnYouTube" }
        settle()
        // The tablet downloaded that YouTube playlist on its own (its YouTube sync), under an id of its own, before joining the room.
        val tablet = Device("tablet")
        tablet.backend.playlists["LPdownload"] = "Gym"; tablet.backend.browseIds["LPdownload"] = "PLgymOnYouTube"
        for (s in listOf("g1", "g2", "extra")) { tablet.backend.addSong(s); tablet.backend.members += "LPdownload" to s }
        tablet.connect()
        eventually("the phone gets the tablet's extra song") { "extra" in phone.songsOf("LPgymgymgy") }
        settle(); settle()
        assertEquals("one list on the tablet, its own", setOf("LPdownload"), tablet.backend.playlists.keys)
        assertEquals((1..5).map { "g$it" }.toSet() + "extra", tablet.songsOf("LPdownload"))
        assertEquals(setOf("LPgymgymgy"), phone.backend.playlists.keys)
        assertEquals("the list kept its key", null, room.value("pl:PLgymOnYouTube"))
    }

    @Test
    fun `an older version moving a linked list to its browseId deletes nothing here`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPgymgymgy", "Gym", 6, "g")
        phone.backend.pins["LPgymgymgy"] = LibrarySyncCore.PinMeta("Gym", local = true, at = 1L)
        phone.connect(); tablet.connect()
        eventually("the tablet has the list") { tablet.songsOf("LPgymgymgy").size == 6 && "LPgymgymgy" in tablet.backend.pins }
        phone.backend.browseIds["LPgymgymgy"] = "PLgymOnYouTube"; phone.changed()
        eventually("the tablet learned the link") { tablet.backend.browseIds["LPgymgymgy"] == "PLgymOnYouTube" }
        settle()
        // A third device on an older build links its copy and moves it the old way: every register of the old key off, all under the new one.
        val now = System.currentTimeMillis() + 1_000
        fun op(key: String, v: String) = buildJsonArray { add(JsonPrimitive(key)); add(JsonPrimitive(now)); add(JsonPrimitive(v)) }
        room.receive("old", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray {
                add(op("pl:PLgymOnYouTube", LibrarySyncCore.encodePlaylistName("Gym")))
                for (i in 1..6) add(op("pm:PLgymOnYouTube:g$i", "1"))
                add(op("pn:l:P:PLgymOnYouTube", LibrarySyncCore.encodePin(LibrarySyncCore.PinMeta("Gym", local = true, at = 1L))))
                add(op("pl:LPgymgymgy", "0"))
                for (i in 1..6) add(op("pm:LPgymgymgy:g$i", "0"))
                add(op("pn:l:P:LPgymgymgy", "0"))
            })
        })
        settle(); settle(); settle()
        for (d in listOf(phone, tablet)) {
            assertEquals(setOf("LPgymgymgy"), d.backend.playlists.keys)
            assertEquals(6, d.songsOf("LPgymgymgy").size)
            assertEquals(setOf("LPgymgymgy"), d.backend.pins.keys)
            assertTrue("kept as a change of name, not by the brake", d.ledger.stored.values.none { LibrarySyncCore.isHeld(it) })
        }
        assertEquals("the list lives on under the browseId", LibrarySyncCore.encodePlaylistName("Gym"), room.value("pl:PLgymOnYouTube"))
        assertTrue((1..6).all { room.value("pm:PLgymOnYouTube:g$it") == "1" })
        assertEquals("0", room.value("pl:LPgymgymgy"))
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("and it settles there", head, room.head)
    }

    @Test
    fun `a list linked before it ever went to the room travels under its browseId only`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPnewnewnw", "Nueva", 3, "n")
        phone.backend.browseIds["LPnewnewnw"] = "PLnueva"
        phone.connect(); tablet.connect()
        eventually("the tablet has it") { tablet.songsOf("PLnueva").size == 3 }
        assertEquals(null, room.value("pl:LPnewnewnw"))
        assertEquals(null, room.value("pb:LPnewnewnw"))
    }

    @Test
    fun `a song removed from a linked list, and then the list deleted, still go away on the other device`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPgymgymgy", "Gym", 5, "g")
        phone.backend.pins["LPgymgymgy"] = LibrarySyncCore.PinMeta("Gym", local = true, at = 1L)
        phone.connect(); tablet.connect()
        eventually("the tablet has the list") { tablet.songsOf("LPgymgymgy").size == 5 && "LPgymgymgy" in tablet.backend.pins }
        phone.backend.browseIds["LPgymgymgy"] = "PLgymOnYouTube"; phone.changed()
        eventually("the tablet learned the link") { tablet.backend.browseIds["LPgymgymgy"] == "PLgymOnYouTube" }
        settle()

        tablet.backend.members -= "LPgymgymgy" to "g1"; tablet.changed()
        eventually("the removal reaches the phone") { "g1" !in phone.songsOf("LPgymgymgy") }
        phone.backend.pins.clear(); phone.changed()
        eventually("the unpin reaches the tablet") { tablet.backend.pins.isEmpty() }
        phone.backend.playlists.clear(); phone.backend.members.clear(); phone.backend.browseIds.clear(); phone.changed()
        eventually("the deletion reaches the tablet") { tablet.backend.playlists.isEmpty() && tablet.backend.members.isEmpty() }
        settle()
        assertEquals("0", room.value("pl:LPgymgymgy"))
        assertEquals("and does not come back under the browseId", null, room.value("pl:PLgymOnYouTube"))
    }

    @Test
    fun `a restored backup does not bring back a linked list another device deleted, nor a song removed from one`() {
        val phone = Device("phone")
        phone.listWithSongs("LPgymgymgy", "Gym", 5, "g")
        phone.listWithSongs("LPrunrunru", "Run", 4, "r")
        phone.connect()
        settle()
        phone.backend.browseIds["LPgymgymgy"] = "PLgymOnYouTube"; phone.backend.browseIds["LPrunrunru"] = "PLrunOnYouTube"; phone.changed()
        eventually("the links are in the room") { room.value("pb:LPgymgymgy") == "PLgymOnYouTube" && room.value("pb:LPrunrunru") == "PLrunOnYouTube" }
        settle()
        // A backup taken now, on another device: both lists, linked, with their songs.
        val tablet = Device("tablet", fresh = true)
        tablet.listWithSongs("LPgymgymgy", "Gym", 5, "g"); tablet.backend.browseIds["LPgymgymgy"] = "PLgymOnYouTube"
        tablet.listWithSongs("LPrunrunru", "Run", 4, "r"); tablet.backend.browseIds["LPrunrunru"] = "PLrunOnYouTube"
        // Since then the phone deleted one list and took a song out of the other.
        phone.backend.playlists -= "LPgymgymgy"; phone.backend.browseIds -= "LPgymgymgy"; phone.backend.members.removeAll { it.first == "LPgymgymgy" }
        phone.backend.members -= "LPrunrunru" to "r1"
        phone.changed()
        eventually("the phone's changes are in the room") { room.value("pl:LPgymgymgy") == "0" && room.value("pm:LPrunrunru:r1") == "0" }
        settle()

        tablet.connect() // the restore emptied its ledger: it reads the room from the start
        eventually("the room wins on the restored tablet") {
            tablet.backend.playlists.keys == setOf("LPrunrunru") && tablet.songsOf("LPrunrunru") == setOf("r2", "r3", "r4")
        }
        settle(); settle()
        assertTrue(tablet.songsOf("LPgymgymgy").isEmpty())
        assertEquals("the deleted list did not come back", "0", room.value("pl:LPgymgymgy"))
        assertEquals("nor under its browseId", null, room.value("pl:PLgymOnYouTube"))
        assertEquals("the removed song did not come back", "0", room.value("pm:LPrunrunru:r1"))
        assertEquals(setOf("LPrunrunru"), phone.backend.playlists.keys)
        assertEquals(setOf("r2", "r3", "r4"), phone.songsOf("LPrunrunru"))
    }

    @Test
    fun `a song removed from a list still travels when this device also has its own YouTube copy of it`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.listWithSongs("LPgymgymgy", "Gym", 5, "g")
        phone.connect(); tablet.connect()
        eventually("the tablet has the list") { tablet.songsOf("LPgymgymgy").size == 5 }
        settle()
        tablet.disconnect()
        phone.backend.browseIds["LPgymgymgy"] = "PLgymOnYouTube"; phone.changed()
        eventually("the link is in the room") { room.value("pb:LPgymgymgy") == "PLgymOnYouTube" }
        // Before it learns the link, the tablet's own YouTube sync downloads that playlist as a second row.
        tablet.backend.playlists["LPdownload"] = "Gym (YouTube)"; tablet.backend.browseIds["LPdownload"] = "PLgymOnYouTube"
        for (i in 1..5) tablet.backend.members += "LPdownload" to "g$i"
        tablet.changed()
        tablet.connect()
        settle(); settle()
        assertEquals("both rows are still here", setOf("LPgymgymgy", "LPdownload"), tablet.backend.playlists.keys)
        assertEquals("one list on the phone", setOf("LPgymgymgy"), phone.backend.playlists.keys)
        assertEquals((1..5).map { "g$it" }.toSet(), phone.songsOf("LPgymgymgy"))
        assertEquals("the list travels under one name, the one of the row whose id is its key", LibrarySyncCore.encodePlaylistName("Gym"), room.value("pl:LPgymgymgy"))

        tablet.backend.members -= "LPgymgymgy" to "g3"; tablet.changed()
        eventually("the removal reaches the phone although the YouTube copy still has the song") { "g3" !in phone.songsOf("LPgymgymgy") }
        assertEquals("0", room.value("pm:LPgymgymgy:g3"))
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("nothing echoes afterwards", head, room.head)
    }

    // Row 807 (owner 2026-11-24, H10): what the brake held waits for the user's «Aplicar» / «Descartar».

    /** The phone empties a list of 30 songs and 40 likes at once; the tablet's brake holds all 70 removals. */
    private fun heldOnTablet(): Pair<Device, Device> {
        val phone = Device("phone"); val tablet = Device("tablet")
        repeat(40) { phone.backend.like("h$it") }
        phone.listWithSongs("LPheldheld", "Todo", 30, "m")
        phone.connect(); tablet.connect()
        eventually("the tablet has the 40 likes and the list") { tablet.backend.likes.size == 40 && tablet.songsOf("LPheldheld").size == 30 }
        settle()
        val trips = DeviceSyncHub.heldTrip.value?.token ?: 0
        phone.backend.likes.clear(); phone.backend.members.clear(); phone.changed()
        eventually("the room has the removals") { (0 until 40).all { room.value("lk:h$it") == "0" } && (1..30).all { room.value("pm:LPheldheld:m$it") == "0" } }
        eventually("the tablet held them") { tablet.ledger.stored.values.count { LibrarySyncCore.isHeld(it) } == 70 }
        assertEquals("the tablet kept everything", 40, tablet.backend.likes.size)
        assertEquals(30, tablet.songsOf("LPheldheld").size)
        assertTrue("the app was told once, with the count", (DeviceSyncHub.heldTrip.value?.token ?: 0) > trips)
        return phone to tablet
    }

    @Test
    fun `Aplicar makes the held removals here through the same apply, and the room is left as it was`() {
        val (phone, tablet) = heldOnTablet()
        val head = room.head
        val resolved = runBlocking { tablet.sync.resolveHeld(apply = true) }
        assertEquals(70, resolved)
        assertTrue("the likes are gone here too", tablet.backend.likes.isEmpty())
        assertTrue("and the songs of the list", tablet.songsOf("LPheldheld").isEmpty())
        assertEquals("the list itself was not removed (only its songs were)", setOf("LPheldheld"), tablet.backend.playlists.keys)
        assertTrue("nothing is held any more", tablet.ledger.stored.values.none { LibrarySyncCore.isHeld(it) })
        tablet.changed(); phone.changed()
        settle(); settle()
        assertEquals("nothing went back to the room", head, room.head)
        assertTrue(phone.backend.likes.isEmpty())
    }

    @Test
    fun `Descartar keeps the copies here and puts them back on the other device`() {
        val (phone, tablet) = heldOnTablet()
        val resolved = runBlocking { tablet.sync.resolveHeld(apply = false) }
        assertEquals(70, resolved)
        assertEquals("nothing was removed here", 40, tablet.backend.likes.size)
        assertEquals(30, tablet.songsOf("LPheldheld").size)
        eventually("the room has them again") { (0 until 40).all { room.value("lk:h$it") == "1" } && (1..30).all { room.value("pm:LPheldheld:m$it") == "1" } }
        eventually("and the phone got them back") { phone.backend.likes.size == 40 && phone.songsOf("LPheldheld").size == 30 }
        assertTrue("nothing is held any more", tablet.ledger.stored.values.none { LibrarySyncCore.isHeld(it) })
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("nothing echoes afterwards", head, room.head)
    }

    @Test
    fun `what the brake holds is shown after a restart, offline, before any pull`() {
        val (phone, tablet) = heldOnTablet()
        phone.disconnect(); tablet.disconnect()
        settle()
        DeviceSyncHub.heldRemovals.value = emptyMap()
        // The app restarts with no connection: the ledger alone says what is held, and «Borrados retenidos» must show it.
        val restarted = Device("tablet", backend = tablet.backend, ledger = tablet.ledger, since = tablet.since)
        restarted.sync.start()
        eventually("the held counts are published without the room") { DeviceSyncHub.heldRemovals.value == mapOf("lk" to 40, "pm" to 30) }
        assertEquals(70, runBlocking { restarted.sync.resolveHeld(apply = false) })
        assertEquals("answered offline, nothing is held any more", emptyMap<String, Int>(), DeviceSyncHub.heldRemovals.value)
    }

    @Test
    fun `nothing held, nothing resolved`() {
        val phone = Device("phone")
        phone.backend.like("only")
        phone.connect()
        eventually("the phone caught up") { room.value("lk:only") == "1" }
        assertEquals(0, runBlocking { phone.sync.resolveHeld(apply = true) })
        assertEquals(0, runBlocking { phone.sync.resolveHeld(apply = false) })
        assertEquals(setOf("only"), phone.backend.likes)
    }

    // ── row 900: each op is acknowledged on its own ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun `an op the room did not acknowledge stays pending and goes out again with the same id, applied once`() {
        val phone = Device("phone")
        phone.backend.like("first")
        phone.connect()
        eventually("the room has the first like") { room.value("lk:first") == "1" }
        settle()
        room.capacity = 1 // the room is full: a new key is neither taken nor acknowledged
        phone.backend.like("second"); phone.changed()
        eventually("the like reached the full room") { room.received.keys.any { id -> phone.ledger.stored["lk:second"]?.let { LibrarySyncCore.opId(it) } == id } }
        settle()
        assertEquals("not in the room", null, room.value("lk:second"))
        assertTrue("still pending here: nothing is forgotten without the room's ack", phone.ledger.stored["lk:second"]?.pending == true)
        assertEquals("the like that was acknowledged is settled", false, phone.ledger.stored["lk:first"]?.pending)

        room.capacity = Int.MAX_VALUE
        // A full room is not asked again on every pass (see the next test): the next connection tries again.
        phone.disconnect(); phone.connect()
        eventually("the second try lands") { room.value("lk:second") == "1" }
        eventually("and is settled here") { phone.ledger.stored["lk:second"]?.pending == false }
        val id = LibrarySyncCore.opId(phone.ledger.stored.getValue("lk:second"))
        assertTrue("the retry carried the same op id", (room.received[id] ?: 0) >= 2)
        val head = room.head
        phone.changed(); settle()
        assertEquals("settled: nothing more goes out", head, room.head)
    }

    @Test
    fun `a full room is not asked again on every pass, and the user is told once`() {
        val phone = Device("phone")
        phone.backend.like("first")
        phone.connect()
        eventually("the room has the first like") { room.value("lk:first") == "1" }
        settle()
        room.capacity = 1
        phone.backend.like("second"); phone.changed()
        eventually("the like reached the full room") {
            phone.ledger.stored["lk:second"]?.let { room.received.containsKey(LibrarySyncCore.opId(it)) } == true
        }
        settle()
        val id = LibrarySyncCore.opId(phone.ledger.stored.getValue("lk:second"))
        repeat(5) { phone.changed(); settle() }
        phone.backend.like("third"); phone.changed(); settle()
        assertEquals("turned down once, never resent on the passes that followed", 1, room.received[id])
        assertTrue("still pending here: nothing is forgotten", phone.ledger.stored["lk:second"]?.pending == true)
        assertEquals("told once, not once per refusal", 1, phone.roomFullNotices)
    }

    @Test
    fun `a room older than per-op acks still settles the whole batch, as before`() {
        room.perOpAck = false
        val phone = Device("phone")
        phone.backend.like("a"); phone.backend.like("b")
        phone.connect()
        eventually("the room has both") { room.value("lk:a") == "1" && room.value("lk:b") == "1" }
        eventually("both settled with an ack that lists no ids") { phone.ledger.stored.values.none { it.pending } }
    }

    // ── row 900: the journal of changes made before this instance caught up ─────────────────────────────────────────────────────

    /** Both devices agree on «known»; the tablet's app then stops while offline and a NEW instance starts, still offline. */
    private fun tabletRestartedOffline(phone: Device, tablet: Device): Device {
        phone.connect(); tablet.connect()
        eventually("both caught up") { "known" in tablet.backend.likes }
        settle()
        tablet.disconnect(); tablet.sync.stop()
        val restarted = Device("tablet", enabled = tablet.enabled, backend = tablet.backend, ledger = tablet.ledger, since = tablet.since, journal = tablet.journal)
        restarted.sync.start()
        settle()
        return restarted
    }

    @Test
    fun `a like made offline after a restart keeps its time and is not undone by an older unlike`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("known")
        val restarted = tabletRestartedOffline(phone, tablet)
        // Monday: the phone likes Y and changes its mind.
        phone.backend.like("Y"); phone.changed()
        eventually("the like is in the room") { room.value("lk:Y") == "1" }
        phone.backend.likes -= "Y"; phone.changed()
        eventually("the unlike is in the room") { room.value("lk:Y") == "0" }
        settle()
        // Tuesday: the restarted tablet, never caught up in this instance and offline, likes Y.
        restarted.backend.like("Y"); restarted.changed()
        eventually("journaled at once") { restarted.journal.load().any { it.key == "lk:Y" && it.value == "1" } }
        assertTrue("not in the ledger yet: it cannot be dated without the room's clock", restarted.ledger.stored["lk:Y"] == null)
        restarted.connect()
        eventually("the tablet's newer like reaches the room") { room.value("lk:Y") == "1" }
        eventually("and the phone") { "Y" in phone.backend.likes }
        settle()
        assertTrue("the tablet kept its like", "Y" in restarted.backend.likes)
        assertTrue("the journal is empty once dated", restarted.journal.load().isEmpty())
        eventually("settled only after the room's ack") { restarted.ledger.stored["lk:Y"]?.pending == false }
    }

    @Test
    fun `an offline change journaled after a restart still loses to a newer change of the other device`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("known"); phone.backend.like("Y")
        val restarted = tabletRestartedOffline(phone, tablet)
        // First the restarted tablet unlikes Y offline; THEN the phone unlikes and likes it again: the phone's like is the newest,
        // although the tablet's change reaches the room after it.
        restarted.backend.likes -= "Y"; restarted.changed()
        eventually("journaled") { restarted.journal.load().any { it.key == "lk:Y" } }
        settle()
        phone.backend.likes -= "Y"; phone.changed()
        eventually("the unlike is in the room") { room.value("lk:Y") == "0" }
        phone.backend.like("Y"); phone.changed()
        eventually("the like is in the room again") { room.value("lk:Y") == "1" }
        settle()
        restarted.connect()
        eventually("the newest change, the phone's like, reaches the tablet") { "Y" in restarted.backend.likes }
        settle()
        assertEquals("1", room.value("lk:Y"))
        assertTrue("Y" in phone.backend.likes)
    }

    @Test
    fun `the journal survives another restart before the device is back, and the playlist edit keeps its time`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("known"); phone.backend.playlists["LPgymgymgy"] = "Gym"
        val first = tabletRestartedOffline(phone, tablet)
        // Monday: renamed on the phone.
        phone.backend.playlists["LPgymgymgy"] = "Gym 2"; phone.changed()
        eventually("the phone's rename is in the room") { room.value("pl:LPgymgymgy") == LibrarySyncCore.encodePlaylistName("Gym 2") }
        settle()
        // Tuesday, offline: renamed on the restarted tablet — the newest change.
        first.backend.playlists["LPgymgymgy"] = "Correr"; first.changed()
        eventually("journaled") { first.journal.load().any { it.key == "pl:LPgymgymgy" } }
        settle()
        // Wednesday, still offline, the tablet's app restarts again before it ever reconnects.
        first.sync.stop()
        val second = Device("tablet", backend = first.backend, ledger = first.ledger, since = first.since, journal = first.journal)
        second.sync.start()
        settle()
        assertTrue("the restart kept the journal", second.journal.load().any { it.key == "pl:LPgymgymgy" })
        second.connect()
        eventually("the tablet's rename, the newest, reaches the phone") { phone.backend.playlists["LPgymgymgy"] == "Correr" }
        assertEquals(LibrarySyncCore.encodePlaylistName("Correr"), room.value("pl:LPgymgymgy"))
    }

    @Test
    fun `a change made while Biblioteca was off is not journaled once it is back on`() {
        var on = true
        val phone = Device("phone"); val tablet = Device("tablet", enabled = { on })
        phone.backend.like("known"); phone.backend.playlists["LPgymgymgy"] = "Gym"
        val restarted = tabletRestartedOffline(phone, tablet)
        on = false
        restarted.backend.playlists["LPgymgymgy"] = "Correr"; restarted.changed()
        settle()
        on = true
        restarted.changed()
        settle()
        assertTrue("nothing watched, nothing journaled", restarted.journal.load().isEmpty())
    }

    // ── row 900: the order of a playlist ────────────────────────────────────────────────────────────────────────────────────────

    private fun twoDevicesWithOrderedList(): Pair<Device, Device> {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.playlists["LPorderlist"] = "Orden"
        (1..5).forEach { phone.backend.insert("LPorderlist", "s$it", it - 1) }
        phone.connect(); tablet.connect()
        eventually("the tablet has the list in the phone's order") { tablet.backend.order("LPorderlist") == listOf("s1", "s2", "s3", "s4", "s5") }
        settle()
        return phone to tablet
    }

    @Test
    fun `a reorder travels and nothing echoes afterwards`() {
        val (phone, tablet) = twoDevicesWithOrderedList()
        phone.backend.move("LPorderlist", "s4", 0); phone.changed()
        eventually("the move reaches the tablet") { tablet.backend.order("LPorderlist") == listOf("s4", "s1", "s2", "s3", "s5") }
        settle()
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("one move, then silence", head, room.head)
    }

    @Test
    fun `a song added on one device while another is moved on the other keeps both`() {
        val (phone, tablet) = twoDevicesWithOrderedList()
        tablet.disconnect()
        // At the same time: the phone adds s6 after s2, the offline tablet moves s5 to the top.
        phone.backend.insert("LPorderlist", "s6", 2); phone.changed()
        eventually("the addition is in the room") { room.value("pm:LPorderlist:s6") == "1" }
        tablet.backend.move("LPorderlist", "s5", 0); tablet.changed()
        settle()
        tablet.connect()
        val both = listOf("s5", "s1", "s2", "s6", "s3", "s4")
        eventually("the tablet has both changes") { tablet.backend.order("LPorderlist") == both }
        eventually("and the phone too") { phone.backend.order("LPorderlist") == both }
        val head = room.head
        phone.changed(); tablet.changed()
        settle(); settle()
        assertEquals("they agree: nothing more goes out", head, room.head)
    }

    @Test
    fun `two moves of the same song - the newest wins on both devices`() {
        val (phone, tablet) = twoDevicesWithOrderedList()
        tablet.disconnect()
        tablet.backend.move("LPorderlist", "s3", 0); tablet.changed() // first: to the top, offline
        settle()
        phone.backend.move("LPorderlist", "s3", 4); phone.changed() // later: to the bottom
        eventually("the phone's move is in the room") { room.value("po:LPorderlist:s3") != null }
        settle()
        tablet.connect()
        val newest = listOf("s1", "s2", "s4", "s5", "s3")
        eventually("the tablet follows the newest move") { tablet.backend.order("LPorderlist") == newest }
        assertEquals(newest, phone.backend.order("LPorderlist"))
    }

    // ── row 901: what the room's cleanup forgot ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a removal the room forgot before a device came back deletes nothing there and brings nothing back elsewhere`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.backend.like("x"); phone.backend.like("stay")
        phone.connect(); tablet.connect()
        eventually("both have the likes") { tablet.backend.likes == setOf("x", "stay") }
        settle()
        tablet.disconnect()
        phone.backend.likes -= "x"; phone.changed()
        eventually("the unlike is in the room") { room.value("lk:x") == "0" }
        // The tablet stayed away longer than the room keeps a device in mind: the cleanup forgot the unlike.
        room.prune("lk:x")
        tablet.connect()
        settle(); settle()
        tablet.changed(); phone.changed()
        settle(); settle()
        assertTrue("nothing was deleted on the device that missed it", "x" in tablet.backend.likes)
        assertEquals("and nothing came back in the room", null, room.value("lk:x"))
        assertFalse("nor on the phone", "x" in phone.backend.likes)
        assertTrue(setOf("stay").all { it in phone.backend.likes && it in tablet.backend.likes })
    }

    // ── row 901 (H11, row 654a): old removals on a first pairing ────────────────────────────────────────────────────────────────

    private fun roomRemovedThreeLikes(): Device {
        val tablet = Device("tablet")
        repeat(3) { tablet.backend.like("w$it") }
        tablet.connect()
        eventually("the room has the likes") { (0 until 3).all { room.value("lk:w$it") == "1" } }
        tablet.backend.likes.clear(); tablet.changed()
        eventually("the room has the removals") { (0 until 3).all { room.value("lk:w$it") == "0" } }
        return tablet
    }

    @Test
    fun `a device new to the room keeps what the others removed before it joined, held for the user to decide`() {
        val tablet = roomRemovedThreeLikes()
        val trips = DeviceSyncHub.heldTrip.value?.token ?: 0
        val phone = Device("phone")
        repeat(3) { phone.backend.like("w$it") }
        phone.backend.like("mine")
        phone.connect()
        eventually("the phone caught up") { phone.ledger.stored["lk:mine"]?.pending == false }
        settle()
        assertEquals("nothing deleted on a first pairing", setOf("w0", "w1", "w2", "mine"), phone.backend.likes)
        // (DeviceSyncHub is shared by both simulated devices: the phone's own ledger says what it holds)
        assertEquals(3, phone.ledger.stored.values.count { LibrarySyncCore.isHeld(it) && it.key.startsWith("lk:") })
        val trip = DeviceSyncHub.heldTrip.value
        assertTrue("told once, in the words of a new pairing", trip != null && trip.token > trips && trip.newHere && trip.count == 3)
        assertTrue("the room's removals stand until the user answers", (0 until 3).all { room.value("lk:w$it") == "0" })
        assertFalse("nothing removed came back on the tablet", (0 until 3).any { "w$it" in tablet.backend.likes })

        // «Descartar»: the phone's copies go back to the room and to the tablet.
        assertEquals(3, runBlocking { phone.sync.resolveHeld(apply = false) })
        eventually("the tablet got them back") { (0 until 3).all { "w$it" in tablet.backend.likes } }
    }

    @Test
    fun `a first pairing does not hold the old name of a list that moved under another of its names`() {
        // The room: «Gym» travels as LPabcabcab, linked to PLgymYT; PLgymYT itself was retired earlier (row 740), "0" with its songs.
        val then = System.currentTimeMillis() - 60_000
        fun op(key: String, v: String) = buildJsonArray { add(JsonPrimitive(key)); add(JsonPrimitive(then)); add(JsonPrimitive(v)) }
        room.receive("other", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray {
                add(op("pl:LPabcabcab", LibrarySyncCore.encodePlaylistName("Gym")))
                add(op("pb:LPabcabcab", "PLgymYT"))
                for (i in 1..6) add(op("pm:LPabcabcab:g$i", "1"))
                add(op("pl:PLgymYT", "0"))
                for (i in 1..6) add(op("pm:PLgymYT:g$i", "0"))
            })
        })
        val trips = DeviceSyncHub.heldTrip.value?.token ?: 0
        // A new device with its own copy of the same YouTube playlist: with an empty ledger it is keyed by the browseId.
        val phone = Device("phone")
        phone.listWithSongs("LPcccccccc", "Gym", 6, "g")
        phone.backend.browseIds["LPcccccccc"] = "PLgymYT"
        phone.connect()
        eventually("the phone caught up") { phone.ledger.stored.containsKey("pl:LPabcabcab") && phone.ledger.stored.values.none { it.pending } }
        settle()
        assertTrue("a change of name is not a removal to review", phone.ledger.stored.values.none { LibrarySyncCore.isHeld(it) })
        assertEquals("no «new here» notice", trips, DeviceSyncHub.heldTrip.value?.token ?: 0)
        assertEquals((1..6).map { "g$it" }.toSet(), phone.songsOf("LPcccccccc"))
    }

    @Test
    fun `Aplicar after a restart offline is not journaled as the user's own removal, so a newer re-add elsewhere still wins`() {
        val tablet = roomRemovedThreeLikes()
        val phone = Device("phone")
        repeat(3) { phone.backend.like("w$it") }
        phone.connect()
        eventually("held") { phone.ledger.stored.values.count { LibrarySyncCore.isHeld(it) } == 3 }
        settle()
        phone.disconnect(); phone.sync.stop()
        val restarted = Device("phone", backend = phone.backend, ledger = phone.ledger, since = phone.since, journal = phone.journal)
        restarted.sync.start()
        settle()
        // While the phone is away, the tablet likes w0 again.
        tablet.backend.like("w0"); tablet.changed()
        eventually("the room has w0 again") { room.value("lk:w0") == "1" }
        // The restarted phone, still offline, applies the held removals.
        assertEquals(3, runBlocking { restarted.sync.resolveHeld(apply = true) })
        restarted.changed()
        settle()
        assertTrue("what the sync removed is not a change of the user's", restarted.journal.load().none { it.key.startsWith("lk:w") })
        restarted.connect()
        eventually("w0 comes back here: the tablet's like is newer than the removal") { "w0" in restarted.backend.likes }
        settle()
        assertTrue("and stays on the tablet", "w0" in tablet.backend.likes)
    }

    @Test
    fun `Aplicar on a first pairing removes the old copies here too`() {
        roomRemovedThreeLikes()
        val phone = Device("phone")
        repeat(3) { phone.backend.like("w$it") }
        phone.connect()
        eventually("held") { phone.ledger.stored.values.count { LibrarySyncCore.isHeld(it) } == 3 }
        assertEquals(3, runBlocking { phone.sync.resolveHeld(apply = true) })
        assertTrue(phone.backend.likes.isEmpty())
        assertTrue((0 until 3).all { room.value("lk:w$it") == "0" })
    }

    // ── row 2113: what is deleted on one device is deleted for good ───────────────────────────────────────────────────────────────

    @Test
    fun `a listen taken out of the History leaves it on the other device and does not come back`() {
        val a = Device("a"); val b = Device("b")
        a.backend.play("s1", 100); a.backend.play("s2", 200)
        a.connect(); b.connect()
        eventually("b has the history") { b.backend.plays.size == 2 }
        settle()
        b.disconnect()
        b.backend.removePlay("s1", 100)
        b.changed()
        settle()
        b.connect()
        eventually("a lost it") { a.backend.plays == setOf("s2" to 200L) }
        a.disconnect(); a.connect()
        b.backend.like("x"); b.changed()
        eventually("another change travels") { "x" in a.backend.likes }
        settle()
        assertEquals(setOf("s2" to 200L), a.backend.plays)
        assertEquals(setOf("s2" to 200L), b.backend.plays)
        assertEquals("nothing left to tell", emptyList<String>(), b.backend.removedPlays())
    }

    @Test
    fun `an emptied History is emptied on the other device, and what is played later stays`() {
        val a = Device("a"); val b = Device("b")
        for (i in 1..60) a.backend.play("s$i", i.toLong())
        a.connect(); b.connect()
        eventually("b has the history") { b.backend.plays.size == 60 }
        settle()
        a.backend.clearPlays(upTo = 1_000)
        a.backend.play("s1", 2_000)
        a.changed()
        eventually("b is empty but for the new one, without the brake") { b.backend.plays == setOf("s1" to 2_000L) }
        assertEquals(setOf("s1" to 2_000L), a.backend.plays)
    }

    @Test
    fun `a History emptied before pairing deletes nothing of the other device, however long it is`() {
        val a = Device("a"); val b = Device("b")
        a.backend.playWindow = 5
        a.backend.clearPlays(upTo = 1_000)
        for (i in 1..40) b.backend.play("s$i", i.toLong())
        b.connect()
        eventually("b told its history") { room.value("hv:s1:1") == "1" }
        a.connect()
        eventually("a has it") { a.backend.plays.size == 40 }
        a.changed()
        settle()
        assertEquals(40, b.backend.plays.size)
        assertEquals(40, a.backend.plays.size)
    }

    @Test
    fun `a listen that only got old is never told as deleted`() {
        val a = Device("a"); val b = Device("b")
        a.backend.play("s1", 100)
        a.connect(); b.connect()
        eventually("b has it") { b.backend.plays.size == 1 }
        settle()
        a.backend.plays.clear() // out of the window the sync reads, not deleted by the user
        a.changed()
        settle()
        assertEquals(1, b.backend.plays.size)
    }

    @Test
    fun `what another device removed is known here before the room answers, until it is added again`() {
        val ledger = HashMap<String, Reg>()
        fun put(key: String, value: String, parked: Boolean = false) { ledger[key] = Reg(key, 1, value, parked = parked) }
        put("lk:song", "0"); put("lk:kept", "1"); put("lk:held", "0", parked = true)
        put("ab:MPRE1", "0")
        put("pl:PLgone", "0")
        put("pl:LPabcdefgh", LibrarySyncCore.encodePlaylistName("Mía")); put("pb:LPabcdefgh", "PLmine")
        put("pm:LPabcdefgh:out", "0"); put("pm:LPabcdefgh:in", "1")
        // The same list under its browseId, moved to its first name (row 740): neither it nor its song was removed.
        put("pl:PLmine", "0"); put("pm:PLmine:in", "0")
        val removed = RemovedOnDevices.of(ledger)
        assertTrue(removed.song("song") && removed.album("MPRE1") && removed.list("PLgone"))
        assertTrue("by any of its names", removed.member("PLmine", "out") && removed.member("LPabcdefgh", "out"))
        assertFalse(removed.song("kept") || removed.song("held") || removed.song("never seen"))
        assertFalse(removed.list("PLmine") || removed.list("LPabcdefgh") || removed.member("PLmine", "in") || removed.member("LPabcdefgh", "in"))
        put("lk:song", "1")
        assertFalse("added again in Aura", RemovedOnDevices.of(ledger).song("song"))
    }

    @Test
    fun `an unlike of the other device is published here for the YouTube pulls, also after a restart offline`() {
        val a = Device("a"); val b = Device("b")
        a.backend.like("s1")
        a.connect(); b.connect()
        eventually("b has it") { "s1" in b.backend.likes }
        settle()
        a.backend.likes -= "s1"
        a.changed()
        eventually("b lost it") { "s1" !in b.backend.likes }
        eventually("in b's ledger") { b.ledger.stored["lk:s1"]?.value == "0" }
        a.sync.stop(); b.sync.stop()
        assertFalse("nobody running", DeviceSyncHub.removedOnDevices?.song("s1") == true)
        val again = Device("b", backend = b.backend, ledger = b.ledger, since = b.since)
        again.sync.start()
        eventually("read from the ledger before any connection") { DeviceSyncHub.removedOnDevices?.song("s1") == true }
        again.sync.stop()
    }

    @Test
    fun `the same register twice reaches the room as one change`() {
        val phone = Device("phone"); val tablet = Device("tablet")
        phone.connect(); tablet.connect()
        settle()
        phone.backend.like("twice"); phone.changed()
        eventually("in the room") { room.value("lk:twice") == "1" }
        val reg = phone.ledger.stored.getValue("lk:twice")
        val head = room.head
        // The same op sent again (a retry after a lost ack): same id, nothing new in the room.
        room.receive("phone", buildJsonObject {
            put("t", "lib_push")
            put("ops", buildJsonArray { add(buildJsonArray { add(JsonPrimitive(reg.key)); add(JsonPrimitive(reg.ts)); add(JsonPrimitive(reg.value)); add(JsonPrimitive(LibrarySyncCore.opId(reg))) }) })
        })
        settle()
        assertEquals(head, room.head)
        assertEquals(setOf("twice"), tablet.backend.likes)
    }
}
