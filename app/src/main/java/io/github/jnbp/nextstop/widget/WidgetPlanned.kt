package io.github.jnbp.nextstop.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.Alignment
import io.github.jnbp.nextstop.MainActivity
import io.github.jnbp.nextstop.data.PlannedTrip
import io.github.jnbp.nextstop.data.nextPlannedTrip
import io.github.jnbp.nextstop.data.plainStopName
import io.github.jnbp.nextstop.data.plannedTripState
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.ui.ACTION_OPEN_PLANNED
import io.github.jnbp.nextstop.ui.EXTRA_PLANNED_ID
import io.github.jnbp.nextstop.ui.plannedCountdownLabel
import io.github.jnbp.nextstop.ui.plannedStateLabel
import io.github.jnbp.nextstop.ui.troubled
import java.time.OffsetDateTime

/*
 * rv88plan: the next planned trip on the trip widget (within a day) and the automatic widget
 * (within two hours), while no trip is followed: "Geplant: Potsdam Hbf", the countdown and the
 * state of its last check. From the stored trip and the clock only: no load of its own.
 */

/** The trip widget shows a planned trip leaving within this many minutes. */
internal const val TRIP_WIDGET_PLANNED_MINUTES = 24 * 60L

/** The automatic widget shows one leaving within this many minutes (before its other choices). */
internal const val AUTO_WIDGET_PLANNED_MINUTES = 120L

/** Beyond this many minutes the widget says the clock time (it is drawn again each minute only when near). */
internal const val WIDGET_COUNTDOWN_MINUTES = 60L

/** The planned trip a widget of [kind] shows at [now], of [trips]; null for none (or another kind). */
internal fun widgetPlannedTrip(kind: WidgetKind, trips: List<PlannedTrip>, now: OffsetDateTime): PlannedTrip? = when (kind) {
    WidgetKind.Trip -> nextPlannedTrip(trips, now, TRIP_WIDGET_PLANNED_MINUTES)
    WidgetKind.Auto -> nextPlannedTrip(trips, now, AUTO_WIDGET_PLANNED_MINUTES)
    else -> null
}

/** Opens the planned trip [trip] in the app (as its notification does). */
internal fun openPlannedAction(context: Context, trip: PlannedTrip): Action = actionStartActivity(
    Intent(context, MainActivity::class.java)
        .setAction(ACTION_OPEN_PLANNED)
        .putExtra(EXTRA_PLANNED_ID, trip.id)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
)

/** The planned trip in a widget: one line in a single row; else header, countdown, state and lines. */
@Composable
internal fun PlannedBody(trip: PlannedTrip, colors: WidgetColors, now: OffsetDateTime, layout: WidgetLayout, auto: Boolean = false) {
    val context = LocalContext.current
    val to = trip.toName.plainStopName()
    val countdown = plannedCountdownLabel(context, trip.leaveAt, now, WIDGET_COUNTDOWN_MINUTES)
    val state = plannedTripState(trip)
    if (layout.compact) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label("$to · $countdown", colors.ink, size = 14.sp, bold = true)
        }
        return
    }
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        WidgetHeader(context.getString(R.string.rv88_planned_to, to), colors, auto = auto)
        Gap(height = 4.dp)
        Label(countdown, colors.ink, size = 20.sp, bold = true)
        if (state != null) {
            Gap(height = 2.dp)
            Label(plannedStateLabel(context, state), if (state.troubled()) colors.delay else colors.muted, size = 13.sp, bold = true)
        }
        if (layout.roomy && trip.lines.isNotEmpty()) {
            Gap(height = 6.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                trip.lines.take(3).forEachIndexed { index, line ->
                    if (index > 0) Gap(width = 4.dp)
                    LineBadge(line, trip.products.getOrElse(index) { "" })
                }
            }
        }
    }
}
