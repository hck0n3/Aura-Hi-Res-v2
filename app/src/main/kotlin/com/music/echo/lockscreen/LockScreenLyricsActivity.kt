package iad1tya.echo.music.lockscreen

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import iad1tya.echo.music.R
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.lyrics.LyricsEntry
import iad1tya.echo.music.lyrics.LyricsUtils
import iad1tya.echo.music.playback.MusicService
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import androidx.lifecycle.lifecycleScope

/**
 * Owner 2026-12-21 («letra sincronizada en la pantalla de bloqueo»): shown over the lock screen when the screen turns on
 * while music plays (MusicService starts it as the screen goes off, only with the switch on, the «Mostrar sobre otras apps»
 * permission and synced lyrics). Synced lyrics only. It closes itself once the phone is unlocked.
 */
@AndroidEntryPoint
class LockScreenLyricsActivity : ComponentActivity() {

    @Inject lateinit var database: MusicDatabase

    private val connection = MutableStateFlow<PlayerConnection?>(null)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? MusicService.MusicBinder ?: return finish()
            connection.value?.dispose()
            connection.value = PlayerConnection(this@LockScreenLyricsActivity, binder, database, lifecycleScope, lifecycle)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            connection.value?.dispose()
            connection.value = null
            finish()
        }
    }

    // The phone was unlocked: the lyrics give the screen back to what the user was doing.
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
        bindService(Intent(this, MusicService::class.java), serviceConnection, 0)
        setContent {
            val pc by connection.collectAsState()
            pc?.let { LockScreenLyrics(it, database, onUnlock = ::unlock) }
                ?: Box(Modifier.fillMaxSize().background(Color.Black))
        }
    }

    private fun unlock() {
        ActionLog.tap(ActionId.LOCK_LYRICS_UNLOCK)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && keyguard?.isKeyguardLocked == true) {
            keyguard.requestDismissKeyguard(this, null)
        } else {
            finish()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unlocked) }
        runCatching { unbindService(serviceConnection) }
        connection.value?.dispose()
        connection.value = null
        super.onDestroy()
    }
}

@Composable
private fun LockScreenLyrics(playerConnection: PlayerConnection, database: MusicDatabase, onUnlock: () -> Unit) {
    val metadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isPlaying.collectAsState()
    val song by remember(metadata?.id) { database.song(metadata?.id) }.collectAsState(null)
    // Collected, not read once: the next song's lyrics are fetched after the change and land here when they arrive.
    val lines by produceState<List<LyricsEntry>>(emptyList(), metadata?.id) {
        value = emptyList()
        database.lyrics(metadata?.id).collect { value = LockScreenLyricsRules.syncedLines(it?.lyrics) }
    }
    // The position, read only while the screen shows this page (a stopped page polls nothing).
    val lifecycleState by (androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow)
        .collectAsStateWithLifecycle()
    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(lifecycleState.isAtLeast(Lifecycle.State.RESUMED), isPlaying, metadata?.id) {
        position = playerConnection.player.currentPosition
        if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED) || !isPlaying) return@LaunchedEffect
        while (isActive) {
            position = playerConnection.player.currentPosition
            delay(250)
        }
    }
    val offset = song?.song?.lyricsOffset ?: 0
    val index = if (lines.isEmpty()) -1 else LyricsUtils.findCurrentLineIndex(lines, position + offset)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = metadata?.thumbnailUrl,
            contentDescription = null,
            alpha = 0.25f,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        ) {
            Text(
                text = metadata?.title.orEmpty(),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = metadata?.artists?.joinToString { it.name }.orEmpty(),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            if (lines.isEmpty()) {
                Text(
                    text = stringResource(R.string.lock_screen_lyrics_none),
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                )
            } else {
                for (i in (index - 1)..(index + 2)) {
                    val line = lines.getOrNull(i)?.text ?: continue
                    Text(
                        text = line,
                        color = if (i == index) Color.White else Color.White.copy(alpha = 0.4f),
                        fontWeight = if (i == index) FontWeight.Bold else FontWeight.Normal,
                        fontSize = if (i == index) 28.sp else 20.sp,
                        lineHeight = if (i == index) 34.sp else 26.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { ActionLog.tap(ActionId.LOCK_LYRICS_PREVIOUS); playerConnection.seekToPrevious() }) {
                    Icon(painterResource(R.drawable.skip_previous), contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
                IconButton(
                    onClick = { ActionLog.tap(ActionId.LOCK_LYRICS_PLAY_PAUSE); playerConnection.togglePlayPause() },
                    modifier = Modifier.size(72.dp),
                ) {
                    Icon(
                        painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(56.dp),
                    )
                }
                IconButton(onClick = { ActionLog.tap(ActionId.LOCK_LYRICS_NEXT); playerConnection.seekToNext() }) {
                    Icon(painterResource(R.drawable.skip_next), contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onUnlock) {
                Text(stringResource(R.string.lock_screen_lyrics_unlock), color = Color.White)
            }
        }
    }
}
