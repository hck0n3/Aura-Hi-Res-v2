package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.innertube.models.VideoChapter
import iad1tya.echo.music.R
import iad1tya.echo.music.chapters.VideoChapterLookup
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.makeTimeString

/**
 * Owner 2026-12-21 («capítulos en vídeos y mezclas largas»): over the timeline, the chapter playing now; a tap lists every
 * chapter and a chapter's row jumps to it. Nothing is drawn for a song without chapters.
 */
@Composable
fun AuraChapterLine(
    chapters: List<VideoChapter>,
    positionMs: () -> Long,
    canSeek: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (chapters.isEmpty()) return
    var showList by remember { mutableStateOf(false) }
    val index = VideoChapterLookup.currentIndex(chapters, positionMs())
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clickable(role = Role.Button) { ActionLog.tap(ActionId.PLR_CHAPTERS); showList = true },
    ) {
        Icon(
            painter = painterResource(R.drawable.list),
            contentDescription = stringResource(R.string.chapters),
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = if (index >= 0) "${chapters[index].title} · ${index + 1}/${chapters.size}" else stringResource(R.string.chapters),
            style = MaterialTheme.typography.bodySmall,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (showList) {
        AuraAlertDialog(
            onDismissRequest = { showList = false },
            title = { Text(stringResource(R.string.chapters)) },
            confirmButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.PLR_CHAPTERS_CLOSE); showList = false }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            text = {
                LazyColumn {
                    itemsIndexed(chapters) { i, chapter ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = canSeek) {
                                    ActionLog.tap(ActionId.PLR_CHAPTER_SEEK)
                                    onSeek(chapter.startSeconds * 1000L)
                                    showList = false
                                }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(
                                text = makeTimeString(chapter.startSeconds * 1000L),
                                style = MaterialTheme.typography.bodyMedium,
                                color = AuraPalette.OnGroundMuted,
                            )
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (i == index) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            },
        )
    }
}
