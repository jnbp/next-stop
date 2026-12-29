package io.github.jnbp.nextstop.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.PlatformKind
import io.github.jnbp.nextstop.data.platformAndTrack
import io.github.jnbp.nextstop.data.shownPlatform

/**
 * A platform as people read it, for a ride of [product]: "Gleis 4" for a track, "Steig 13"
 * for a bay of a tram or bus stop, texts such as "Pos. 11" as they are; null where there is
 * none or it is not plausible (an id of a stop point such as "78", see shownPlatform).
 */
@Composable
fun platformLabel(platform: String?, product: String? = null): String? {
    val shown = shownPlatform(platform, product) ?: return null
    return when (shown.kind) {
        PlatformKind.Track -> stringResource(R.string.platform, shown.name)
        PlatformKind.Bay -> stringResource(R.string.platform_bay, shown.name)
        PlatformKind.PlatformTrack -> stringResource(R.string.platform_and_track, shown.name, shown.track.orEmpty())
        PlatformKind.Text -> shown.name
    }.let(::platformWhole)
}

/** [platformLabel] outside of a composition: for notifications and shared texts. */
fun platformLabel(context: Context, platform: String?, product: String? = null): String? {
    val shown = shownPlatform(platform, product) ?: return null
    return when (shown.kind) {
        PlatformKind.Track -> context.getString(R.string.platform, shown.name)
        PlatformKind.Bay -> context.getString(R.string.platform_bay, shown.name)
        PlatformKind.PlatformTrack -> context.getString(R.string.platform_and_track, shown.name, shown.track.orEmpty())
        PlatformKind.Text -> shown.name
    }.let(::platformWhole)
}

/** [platform] behind the word "Gleis" of a sentence ("jetzt von Gleis %s"): as it came, or the track with its platform ("1 (Bahnsteig 2)"). */
fun trackInSentence(context: Context, platform: String): String =
    platformAndTrack(platform)?.let { (name, track) -> context.getString(R.string.platform_track_of, track, name) } ?: platform

/**
 * rv132 (the walkthrough of 11.12.: "Fußweg 9′ zu S+U Spandau, Gleis" and a lone "2" on the next
 * line): a platform label ("Gleis 2", "Steig 13", "Pos. 11") as one unbreakable piece, its spaces
 * non-breaking, so a line wraps before it and never inside it. rv132 review: only a short label
 * ([PLATFORM_WHOLE_MAX] characters at most); a longer free text a provider sends as its platform
 * ("Bussteig vor dem Haupteingang") still wraps where it must, rather than being cut as one piece.
 */
fun platformWhole(label: String): String = if (label.length <= PLATFORM_WHOLE_MAX) label.replace(' ', '\u00A0') else label

/** rv132 review: the longest platform label kept as one piece (see platformWhole). */
internal const val PLATFORM_WHOLE_MAX = 16
