package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1232 — owner 2026-12-14: «Recuerda que dentro de la playlist no quiero letra en su miniatura ni en su marco quiero que
 * el diseño de la playlist se aproveche al máximo dentro del marco para que la miniatura se vea más grande dentro del marco».
 * Row 1208 took the name out of the frame; the word «Playlist» was still written on a list's cover by the rows' type chip
 * (Biblioteca ▸ Fijados, Buscar, offline search) and by the wide search grid's type pill. The type stays outside: the line under
 * the name says it, and the wide grid keeps the pill's icon (source guards: no Android SDK in the unit job).
 */
class AuraPlaylistCoverNoWordGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `no type word on a list's cover in the rows`() {
        val pins = main("ui/newui/AuraLibraryTabs.kt").substringAfter("val pinListRow: @Composable (AuraResolvedPin, Modifier) -> Unit")
            .substringBefore("// Row 875:")
        assertTrue(pins.contains("typeChip = visual.label.takeIf { r.contentKind != AuraContentKind.Playlist },"))
        assertTrue("the type stays under the name", pins.contains("subtitle = r.subtitleText(),"))

        val live = main("ui/newui/AuraLiveSearch.kt").substringAfter("        is Playlist -> {").substringBefore("\n        }\n")
        assertFalse(live.contains("typeChip"))
        assertTrue("the type stays under the name", live.contains("subtitle = \"\${visual.label} · \" + pluralStringResource("))

        val suggestions = main("ui/newui/AuraSearchSuggestions.kt")
        val localList = suggestions.substringAfter("                    is Playlist -> {").substringBefore("navigateOnce(\"local_playlist/")
        assertFalse(localList.contains("typeChip"))
        assertTrue("the type stays under the name", localList.contains("subtitle = \"\${visual.label} · \" + pluralStringResource("))
        assertTrue(
            suggestions.contains(
                "        typeChip = visual.label.takeIf {\n" +
                    "            visual.kind != AuraContentKind.Song && visual.kind != AuraContentKind.Album && " +
                    "visual.kind != AuraContentKind.Playlist\n" +
                    "        },\n",
            ),
        )
        assertTrue("the type stays under the name", suggestions.contains("val type = auraYtTypeLabel(item)"))

        val offline = main("ui/newui/AuraOfflineSearch.kt").substringAfter("private fun OfflineCollectionResultRow(")
        assertTrue(offline.contains("typeChip = visual.label.takeIf { kind != AuraContentKind.Playlist },"))
        assertTrue("the type stays under the name", offline.contains("subtitle = \"\${visual.label} · \${offlineCollectionSubtitle(collection)}\","))
    }

    @Test
    fun `the wide search grid keeps the icon, not the word, on a list's cover`() {
        val wide = main("ui/newui/AuraSearchWide.kt")
        val badge = wide.substringAfter("internal fun AuraTypeBadge(").substringBefore("\n}\n")
        assertTrue(badge.contains("    label: Boolean = true,"))
        assertTrue(badge.contains("contentDescription = if (label) null else auraSearchKindLabel(kind),"))
        assertTrue(badge.contains("        if (label) {\n            Text(\n                text = auraSearchKindLabel(kind),"))
        val card = wide.substringAfter("internal fun AuraSearchGridCard(").substringBefore("// ── The split")
        assertTrue(
            card.contains(
                "AuraTypeBadge(entry.kind, Modifier.align(Alignment.TopStart).padding(7.dp), label = entry.kind != AuraContentKind.Playlist)",
            ),
        )
        // Every other result keeps its word (row 488).
        val row = wide.substringAfter("internal fun AuraSearchWideRow(").substringBefore("/** [AuraSearchWideRow] for a YouTube Music result. */")
        assertTrue(row.contains("AuraTypeBadge(entry.kind)"))
    }
}
