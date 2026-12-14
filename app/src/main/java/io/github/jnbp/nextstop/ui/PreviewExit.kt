package io.github.jnbp.nextstop.ui

/*
 * The way out of the full-screen preview of a journey (JourneyPreviewDialog, used by "Andere
 * Wege" in the connection detail and the Live-Fahrt and by the preview of a shortcut). The
 * dialog window fades in by itself when it opens, but when it leaves the composition its
 * content is gone at once, so the window's own exit has nothing left to animate. The preview
 * therefore plays its way out itself before it is closed: it fades and shrinks a little, the
 * opening backwards.
 */

/** How long the preview takes to fade out when it is closed, in milliseconds. */
const val PREVIEW_EXIT_MILLIS = 160

/** How small the preview gets as it fades out. */
const val PREVIEW_EXIT_SCALE = 0.94f

/** How opaque the preview is [progress] (0 to 1) of its way out. */
fun previewExitAlpha(progress: Float): Float = 1f - progress.coerceIn(0f, 1f)

/** How big the preview is [progress] (0 to 1) of its way out. */
fun previewExitScale(progress: Float): Float = 1f - (1f - PREVIEW_EXIT_SCALE) * progress.coerceIn(0f, 1f)
