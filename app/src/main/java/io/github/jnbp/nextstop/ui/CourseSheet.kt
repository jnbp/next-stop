package io.github.jnbp.nextstop.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * rv137 (the owner's Pixel: putting the sheet of a line course away was "sehr heftig", the camera
 * jumped to a new frame only after it, and the names of the ends stayed behind): the sheet goes
 * away or comes back in this time, decelerating, without overshoot (at once without animations);
 * the camera goes along in the same time, toward the room the sheet will leave (see CourseSheetRest).
 */
const val COURSE_SHEET_MILLIS = 280

/** The settle of a sheet let go after a short pull: back into place, without a bounce. */
const val COURSE_SHEET_SETTLE_BACK_MILLIS = 200

/** The calm motion of the sheet of a line course: [millis], decelerating; at once where animations are off. */
fun <T> courseSheetSpec(animationsOn: Boolean, millis: Int = COURSE_SHEET_MILLIS): FiniteAnimationSpec<T> =
    if (animationsOn) tween(millis, easing = LinearOutSlowInEasing) else snap()

/**
 * rv137: where the sheet of a line course comes to rest: the upper edge it rests at, or, while it
 * goes away or comes back, the one it will rest at (pixels of the screen; NaN while unknown). The
 * camera frames into the room above it at once and in step with the sheet, not after it (see
 * CourseFollow and refitCourse in AppRoot). [moves] counts the moves of the sheet, as state, so
 * the camera wakes at once. What the sheet covers right now (its edge while it moves) is
 * reported apart, as it always was (see coversMapBottom): the names of the ends follow that.
 */
object CourseSheetRest {
    /** The upper edge the sheet rests at or goes to (pixels of the screen); NaN while unknown. */
    var top = Float.NaN
        private set

    /** Counts the moves of the sheet put away or brought back. */
    var moves by mutableIntStateOf(0)
        private set

    /** The sheet starts to go away or come back, to rest at [restTop]. */
    fun moving(restTop: Float) {
        top = restTop
        moves++
    }

    /** The sheet lies still with its upper edge at [restTop] (a list that grew, a new course). */
    fun resting(restTop: Float) {
        top = restTop
    }

    /** The sheet is gone (the course was closed). */
    fun clear() {
        top = Float.NaN
    }
}

/**
 * rv137: where a sheet whose lower edge stays at [bottom] comes to rest when it is put away
 * ([collapse]) or brought back: its height then is [collapsedHeight] or [expandedHeight] (as last
 * measured); NaN where that height is not known yet.
 */
fun sheetRestingTop(collapse: Boolean, bottom: Float, collapsedHeight: Float, expandedHeight: Float): Float {
    val height = if (collapse) collapsedHeight else expandedHeight
    if (bottom.isNaN() || height.isNaN() || height <= 0f) return Float.NaN
    return bottom - height
}

/**
 * rv137: whether two free rooms of the camera (as CourseFollow works them out, dp) are alike
 * within [slackDp]: the room foreseen when the sheet started to move and the one measured once it
 * rests differ by a pixel or so, which must not frame the camera anew.
 */
fun roomsAlike(a: List<Double>?, b: List<Double>?, slackDp: Double = 2.0): Boolean {
    if (a == null || b == null) return a == b
    if (a.size != b.size) return false
    for (index in a.indices) if (abs(a[index] - b[index]) > slackDp) return false
    return true
}
