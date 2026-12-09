package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.TranslateArtistAlbumInfoKey
import iad1tya.echo.music.constants.TranslateLanguageKey
import iad1tya.echo.music.ui.tv.TvColors
import iad1tya.echo.music.ui.tv.TvType
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.InfoLanguage
import iad1tya.echo.music.utils.TextTranslator
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.resolveAppLanguageTag
import java.util.Locale

/**
 * Owner 2026-12-03: «la información de artistas, álbumes… en otro idioma, que me la ofrezca en español». The «Acerca de» text of an
 * artist or album, translated automatically when it is not in the app's language ([TextTranslator]); [text] is what to show, and
 * [toggle] switches between the translation and the original. Nothing to toggle ([translated] null) when the text needs no
 * translation, the translation failed or is still on its way, or the owner switched it off (Ajustes ▸ IA).
 */
@Stable
internal class AboutTranslation(
    private val original: String?,
    val translated: String?,
    /** The language the original is in, named in the app's language («inglés»); null when unknown. */
    val sourceName: String?,
    private val showOriginal: MutableState<Boolean>,
) {
    /** The translation is what the block shows (its links, if any, are the original's: shown only with it). */
    val showsTranslation: Boolean get() = translated != null && !showOriginal.value

    val text: String? get() = if (showsTranslation) translated else original

    fun toggle() {
        showOriginal.value = !showOriginal.value
    }
}

/**
 * The translation of [text], whose source says it is written in [sourceLanguage] (null: unknown, Google detects it). Asked once per
 * text while it is shown (the translator keeps every answer), only when the setting is on.
 */
@Composable
internal fun rememberAboutTranslation(text: String?, sourceLanguage: String?): AboutTranslation {
    val context = LocalContext.current
    val enabled by rememberPreference(TranslateArtistAlbumInfoKey, defaultValue = true)
    val preferred by rememberPreference(TranslateLanguageKey, defaultValue = "es-419")
    val appLanguage = remember(context) { resolveAppLanguageTag(context) }
    val target = InfoLanguage.translationTarget(appLanguage, preferred)
    val wanted = enabled && !text.isNullOrBlank() && InfoLanguage.needsTranslation(sourceLanguage, appLanguage)
    var result by remember(text, sourceLanguage, target) {
        mutableStateOf(if (text != null) TextTranslator.cached(text, target) else null)
    }
    LaunchedEffect(text, sourceLanguage, target, wanted) {
        if (!wanted || text == null || result != null) return@LaunchedEffect
        result = TextTranslator.translate(context.applicationContext, text, target, sourceLanguage)
    }
    val showOriginal = rememberSaveable(text) { mutableStateOf(false) }
    // Owner 2026-12-09 («el Acerca de… sale vacío»): a blank translation never replaces the text.
    val translated = (result as? TextTranslator.Result.Translated)?.takeIf { wanted && it.text.isNotBlank() }
    val sourceName = translated?.sourceLanguage?.let { languageName(it, appLanguage) }
    return AboutTranslation(text, translated?.text, sourceName, showOriginal)
}

/** «inglés» for «en» in a Spanish app; null when Java does not know the language. */
private fun languageName(tag: String, appLanguage: String): String? =
    runCatching { Locale.forLanguageTag(tag).getDisplayLanguage(Locale.forLanguageTag(appLanguage)) }.getOrNull()
        ?.takeIf { it.isNotBlank() && !it.equals(tag, ignoreCase = true) }

/** «Traducido del inglés · Ver original», or «Ver traducción» while the original shows. */
@Composable
private fun aboutTranslationLabel(translation: AboutTranslation, accent: androidx.compose.ui.graphics.Color) = buildAnnotatedString {
    if (translation.showsTranslation) {
        append(
            translation.sourceName?.let { stringResource(R.string.info_translated_from, it) } ?: stringResource(R.string.info_translated),
        )
        append(" · ")
        withStyle(SpanStyle(color = accent)) { append(stringResource(R.string.info_show_original)) }
    } else {
        withStyle(SpanStyle(color = accent)) { append(stringResource(R.string.info_show_translation)) }
    }
}

/** The line under a translated «Acerca de» on the phone and tablet; nothing when there is no translation. */
@Composable
internal fun AboutTranslationLine(translation: AboutTranslation, modifier: Modifier = Modifier) {
    if (translation.translated == null) return
    Text(
        text = aboutTranslationLabel(translation, AuraPalette.Teal),
        style = AuraType.NavLabel,
        color = AuraPalette.OnGroundMuted,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clickable(role = Role.Button) { ActionLog.tap(ActionId.INFO_TRANSLATION_TOGGLE); translation.toggle() }
            .padding(top = 2.dp),
    )
}

/**
 * The same line on the TV: its own focus stop (the remote reaches it with ↓ from the «Acerca de» card), outlined while focused; OK
 * switches between the translation and the original.
 */
@Composable
internal fun TvAboutTranslationLine(translation: AboutTranslation, modifier: Modifier = Modifier) {
    if (translation.translated == null) return
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    Text(
        text = aboutTranslationLabel(translation, TvColors.OnGround),
        style = TvType.CardSubtitle,
        color = TvColors.OnGroundMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(shape)
            .then(if (focused) Modifier.border(2.dp, TvColors.FocusOutline, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                ActionLog.tap(ActionId.INFO_TRANSLATION_TOGGLE)
                translation.toggle()
            }
            .padding(horizontal = 6.dp, vertical = 4.dp),
    )
}
