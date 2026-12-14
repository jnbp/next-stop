package io.github.jnbp.nextstop.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.SIM_BASE
import io.github.jnbp.nextstop.data.SimEventKind
import io.github.jnbp.nextstop.data.SimScenarios
import io.github.jnbp.nextstop.data.simulatedJourney
import io.github.jnbp.nextstop.ui.theme.AppColors
import java.time.format.DateTimeFormatter

/*
 * rv116: what the simulated live trip shows (see TripSimulationDriver.kt): the dialog of the
 * developer options (the scenarios, the speed, start; while one runs: pause, next event, end)
 * and the calm banner "Simulation" over the live trip, so a simulated trip is never taken for a
 * real one. Chosen: a quiet sand-coloured line under the top bar with three small actions; the
 * alternatives were a mark in the hero box (lost over the map) or a full-width strip at the very
 * top (louder than any real warning of the trip).
 */

private val SCENARIO_CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

/** The name of the scenario [id]. */
@Composable
private fun scenarioName(id: String): String = stringResource(
    when (id) {
        "berlin-change" -> R.string.rv116_sc_berlin
        "punctual" -> R.string.rv116_sc_punctual
        "wobbly" -> R.string.rv116_sc_wobbly
        "missed" -> R.string.rv116_sc_missed
        "no-live" -> R.string.rv116_sc_no_live
        "long-distance" -> R.string.rv116_sc_long
        else -> R.string.rv116_sc_night
    },
)

/** What happens in the scenario [id], in a sentence. */
@Composable
private fun scenarioText(id: String): String = stringResource(
    when (id) {
        "berlin-change" -> R.string.rv116_sc_berlin_text
        "punctual" -> R.string.rv116_sc_punctual_text
        "wobbly" -> R.string.rv116_sc_wobbly_text
        "missed" -> R.string.rv116_sc_missed_text
        "no-live" -> R.string.rv116_sc_no_live_text
        "long-distance" -> R.string.rv116_sc_long_text
        else -> R.string.rv116_sc_night_text
    },
)

/** The name of an event of a scenario. */
@Composable
private fun eventName(kind: SimEventKind): String = stringResource(
    when (kind) {
        SimEventKind.Delay -> R.string.rv116_ev_delay
        SimEventKind.LiveMissing -> R.string.rv116_ev_live_missing
        SimEventKind.PassedTime -> R.string.rv116_ev_passed
        SimEventKind.Implausible -> R.string.rv116_ev_implausible
        SimEventKind.ChangeBroken -> R.string.rv116_ev_change_broken
        SimEventKind.Cancelled -> R.string.rv116_ev_cancelled
        SimEventKind.Platform -> R.string.rv116_ev_platform
        SimEventKind.EarlyArrival -> R.string.rv116_ev_early
    },
)

/** The developer options' row text while a simulation runs, else its explanation. */
@Composable
internal fun simulationRowText(): String {
    val status = TripSimulation.status.collectAsState().value
    return if (status == null) stringResource(R.string.rv116_sim_text) else stringResource(R.string.rv116_sim_running, scenarioName(status.scenarioId))
}

/** A small pill to choose, as the chips of the app: [selected] on the colour of the container. */
@Composable
private fun SimChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = if (selected) AppColors.OnBlueContainer else AppColors.Ink,
        fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) AppColors.BlueContainer else AppColors.Chip)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/**
 * "Simulierte Live-Fahrt": without a simulation, the scenarios, the speed and Start (which opens
 * the trip); while one runs, where it stands, the speed, pause, next event and end.
 */
@Composable
internal fun TripSimulationDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val status = TripSimulation.status.collectAsState().value
    var picked by remember { mutableStateOf(SimScenarios.all.first().id) }
    var speed by remember { mutableIntStateOf(status?.speed ?: 10) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(UiTags.SIM_DIALOG),
        title = { Text(text = stringResource(R.string.rv116_sim_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
            ) {
                if (status == null) {
                    for (scenario in SimScenarios.all) {
                        val selected = scenario.id == picked
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTags.SIM_SCENARIO)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) AppColors.BlueContainer else AppColors.Chip)
                                .clickable { picked = scenario.id }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = scenarioName(scenario.id),
                                color = if (selected) AppColors.OnBlueContainer else AppColors.Ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = scenarioText(scenario.id),
                                color = if (selected) AppColors.OnBlueContainer else AppColors.Muted,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                } else {
                    Text(text = scenarioName(status.scenarioId), color = AppColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = stringResource(R.string.rv116_sim_clock, SIM_BASE.plusSeconds(status.seconds.toLong()).format(SCENARIO_CLOCK)),
                        color = AppColors.Muted,
                        fontSize = 13.sp,
                    )
                    status.lastEvent?.let { kind ->
                        Text(text = stringResource(R.string.rv116_sim_last, eventName(kind)), color = AppColors.Muted, fontSize = 13.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SimChip(
                            text = stringResource(if (status.paused) R.string.rv116_sim_resume else R.string.rv116_sim_pause),
                            selected = false,
                            onClick = { if (status.paused) TripSimulation.resume() else TripSimulation.pause() },
                        )
                        if (status.hasNext) {
                            SimChip(text = stringResource(R.string.rv116_sim_next), selected = false, onClick = { TripSimulation.nextEvent(context) })
                        }
                    }
                }
                Text(text = stringResource(R.string.rv116_sim_speed), color = AppColors.Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (value in TripSimulation.SPEEDS) {
                        SimChip(
                            text = "$value×",
                            selected = value == (status?.speed ?: speed),
                            onClick = {
                                speed = value
                                if (status != null) TripSimulation.setSpeed(value)
                            },
                        )
                    }
                }
                Text(text = stringResource(R.string.rv116_sim_note), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            }
        },
        confirmButton = {
            if (status == null) {
                TextButton(
                    modifier = Modifier.testTag(UiTags.SIM_START),
                    onClick = {
                        if (TripSimulation.start(context, picked, speed)) {
                            onDismiss()
                        } else {
                            Toast.makeText(context, R.string.rv116_sim_refused, Toast.LENGTH_LONG).show()
                        }
                    },
                ) { Text(text = stringResource(R.string.rv116_sim_start)) }
            } else {
                TextButton(onClick = {
                    TripSimulation.stop(context)
                    onDismiss()
                }) { Text(text = stringResource(R.string.rv116_sim_end)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(R.string.developer_close)) }
        },
    )
}

/**
 * The calm banner over a simulated live trip: "Simulation", the scenario and its speed, with
 * pause, the next event and end. Nothing for a real trip.
 */
@Composable
internal fun SimulationBanner(journey: Journey, modifier: Modifier = Modifier) {
    if (!simulatedJourney(journey)) return
    val context = LocalContext.current
    val status = TripSimulation.status.collectAsState().value
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(UiTags.SIM_BANNER)
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SandContainer)
            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = stringResource(R.string.rv116_sim_banner) +
            (status?.let { " · " + scenarioName(it.scenarioId) + " · " + it.speed + "×" } ?: "")
        Text(
            text = label,
            color = AppColors.SandInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (status != null) {
            BannerAction(
                text = stringResource(if (status.paused) R.string.rv116_sim_resume else R.string.rv116_sim_pause),
                tag = UiTags.SIM_PAUSE,
            ) { if (status.paused) TripSimulation.resume() else TripSimulation.pause() }
            if (status.hasNext) BannerAction(text = stringResource(R.string.rv116_sim_next_short), tag = UiTags.SIM_NEXT) { TripSimulation.nextEvent(context) }
        }
        BannerAction(text = stringResource(R.string.rv116_sim_end), tag = UiTags.SIM_END) {
            if (TripSimulation.active) TripSimulation.stop(context) else endFollowedTrip(context)
        }
    }
}

@Composable
private fun BannerAction(text: String, tag: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = AppColors.SandInk,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .testTag(tag)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    )
}
