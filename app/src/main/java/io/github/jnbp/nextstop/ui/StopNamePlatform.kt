package io.github.jnbp.nextstop.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How the name of a stop and its platform share a row: side by side, or the platform under the name. */
enum class NamePlatformFit { Side, Stacked }

/**
 * Where the platform goes in a row of [width] px: beside the name when the whole name
 * ([nameWidth], on one line) and the platform ([platformWidth]) fit with [gap] and [trailing]
 * between and after them; else under the name, which then has the whole width, as long as both
 * lines fit in [maxHeight] (bounded rows of a fixed height). Only where they do not, the name
 * shares its line with the platform after all (and is cut at its end).
 */
fun namePlatformFit(
    width: Int,
    nameWidth: Int,
    platformWidth: Int,
    gap: Int,
    trailing: Int,
    stackedHeight: Int,
    maxHeight: Int,
): NamePlatformFit = when {
    platformWidth <= 0 -> NamePlatformFit.Side
    nameWidth + gap + platformWidth + trailing <= width -> NamePlatformFit.Side
    stackedHeight <= maxHeight -> NamePlatformFit.Stacked
    else -> NamePlatformFit.Side
}

/**
 * The name of a stop and its platform ("Steig 11", "Gl. 3") in a row of the ride: the platform
 * never squeezes the name to a few letters. Where both fit on one line they stand side by side
 * (the platform after the name, [gap] between, [trailing] after it); where not, the platform
 * goes under the name, which gets the whole width (and wraps as its own maxLines allow). Used
 * by every row of a ride that shows a platform: the journey details and the live trip.
 * [name] and [platform] are each one Text (the platform may be null: then only the name).
 */
@Composable
internal fun StopNameAndPlatform(
    modifier: Modifier = Modifier,
    gap: Dp = 8.dp,
    trailing: Dp = 0.dp,
    name: @Composable () -> Unit,
    platform: (@Composable () -> Unit)?,
) {
    Layout(
        modifier = modifier,
        content = {
            name()
            platform?.invoke()
        },
    ) { measurables, constraints ->
        val nameMeasurable = measurables[0]
        val platformMeasurable = measurables.getOrNull(1)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else nameMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val gapPx = gap.roundToPx()
        val trailingPx = trailing.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        if (platformMeasurable == null) {
            val placed = nameMeasurable.measure(loose.copy(maxWidth = width))
            val height = maxOf(placed.height, constraints.minHeight)
            return@Layout layout(width, height) { placed.placeRelative(0, (height - placed.height) / 2) }
        }
        val platformPlaced = platformMeasurable.measure(Constraints(maxWidth = width))
        val nameWidth = nameMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val stackedName = nameMeasurable.minIntrinsicHeight(width)
        val fit = namePlatformFit(
            width = width,
            nameWidth = nameWidth,
            platformWidth = platformPlaced.width,
            gap = gapPx,
            trailing = trailingPx,
            stackedHeight = stackedName + platformPlaced.height,
            maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE,
        )
        when (fit) {
            NamePlatformFit.Stacked -> {
                val namePlaced = nameMeasurable.measure(Constraints(maxWidth = width))
                val content = namePlaced.height + platformPlaced.height
                val height = maxOf(content, constraints.minHeight).coerceAtMost(if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE)
                val top = (height - content) / 2
                layout(width, height) {
                    namePlaced.placeRelative(0, top)
                    platformPlaced.placeRelative(0, top + namePlaced.height)
                }
            }
            NamePlatformFit.Side -> {
                val room = (width - gapPx - platformPlaced.width - trailingPx).coerceAtLeast(0)
                val namePlaced = nameMeasurable.measure(Constraints(maxWidth = room))
                val content = maxOf(namePlaced.height, platformPlaced.height)
                val height = maxOf(content, constraints.minHeight).coerceAtMost(if (constraints.hasBoundedHeight) constraints.maxHeight else Int.MAX_VALUE)
                layout(width, height) {
                    namePlaced.placeRelative(0, (height - namePlaced.height) / 2)
                    platformPlaced.placeRelative(width - trailingPx - platformPlaced.width, (height - platformPlaced.height) / 2)
                }
            }
        }
    }
}
