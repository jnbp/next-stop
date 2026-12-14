package io.github.jnbp.nextstop.widget

import io.github.jnbp.nextstop.ui.StepKind
import io.github.jnbp.nextstop.ui.TripStep
import io.github.jnbp.nextstop.ui.stepDelay
import io.github.jnbp.nextstop.ui.stepPlannedTime
import java.time.OffsetDateTime

// The time of the followed trip's step on the widget, as the phone's live trip and the
// notification show it: the app's own estimate says "ca.", the provider's delay never stands
// beside it (the struck timetable time means "the provider says it is late").

/**
 * Whether the minutes of [step] ([minutes] to go) say "ca." in front: a time the app estimated
 * ([TripStep.estimated]), as the live trip on the phone; not with "now", not once arrived.
 */
internal fun widgetCountAbout(step: TripStep, minutes: Long): Boolean =
    step.estimated && step.kind != StepKind.Arrived && minutes >= 1

/**
 * The timetable time struck through beside [step] (DelayDisplay.StruckPlanned), with the
 * step's time after it in the colour of delay: only for the provider's live time, never for
 * the app's own estimate (that says "ca." at the minutes instead).
 */
internal fun widgetStruckPlanned(step: TripStep): OffsetDateTime? = if (step.estimated) null else stepPlannedTime(step)

/** The "+N" of the provider beside [step]: never for an estimate (as the notification, stepClockText). */
internal fun widgetStepDelay(step: TripStep): Long = if (step.estimated) 0L else stepDelay(step)

// The height of a line of text in em (Roboto with its font padding, a little generous).
private const val WIDGET_LINE_EM = 1.17f

/**
 * Whether "ca." ([aboutSp]) on its own line above the minutes ([faceSp]) and, in the big form,
 * the line badge ([badge], 10 sp) fit the tile of [tileDp] at the system's font scale [scale]:
 * at a large font the small tile holds the minutes alone, so "ca." is left out there rather than
 * cutting off the minutes (Glance cannot measure text).
 */
internal fun widgetTileAboutFits(tileDp: Float, faceSp: Float, badge: Boolean, scale: Float, aboutSp: Float = 10f): Boolean =
    (aboutSp + faceSp + (if (badge) 10f else 0f)) * WIDGET_LINE_EM * scale <= tileDp
