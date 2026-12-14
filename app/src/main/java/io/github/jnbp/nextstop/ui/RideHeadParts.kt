package io.github.jnbp.nextstop.ui

/**
 * The parts of the second line of a ride's head: its times ("11′", with the whole train name
 * before them where the badge leaves it out) and, where the course of the line can be opened,
 * the room of the link to it after them. Null parts are left out; an empty text gives no part.
 */
internal fun rideHeadLineParts(times: String?, course: Boolean): List<RideHeadPart> =
    listOfNotNull(
        times?.takeIf { it.isNotEmpty() }?.let { RideHeadPart.Times },
        if (course) RideHeadPart.Course else null,
    )

internal enum class RideHeadPart { Times, Course }

/** Whether the link to the course shows in the head: only while the ride's stops are unfolded ([open]). */
internal fun rideHeadLinkShown(open: Boolean, course: Boolean): Boolean = open && course
