package io.github.jnbp.nextstop.data

/**
 * rv179: which hints of a ride the user wants to see ("Hinweise zur Fahrt" in the settings):
 * how full it is expected to be, bicycles allowed, step-free access. All on by default.
 */
data class RideHintChoice(
    val occupancy: Boolean = true,
    val bikes: Boolean = true,
    val stepFree: Boolean = true,
)

/** The hints a ride shows: each where the provider says so and the user wants it. */
data class RideHintsShown(val occupancy: Boolean, val bikes: Boolean, val stepFree: Boolean) {
    val any: Boolean get() = occupancy || bikes || stepFree
}

/**
 * The hints of a ride to show: what is known ([occupancyKnown], [bikesAllowed], [stepFreeKnown])
 * and wanted ([choice]). With a step-free search ([stepFreeSearch]) the step-free hint never
 * shows: every connection found is step-free already, so it would say nothing.
 */
fun rideHintsShown(
    occupancyKnown: Boolean,
    bikesAllowed: Boolean,
    stepFreeKnown: Boolean,
    choice: RideHintChoice,
    stepFreeSearch: Boolean,
): RideHintsShown = RideHintsShown(
    occupancy = occupancyKnown && choice.occupancy,
    bikes = bikesAllowed && choice.bikes,
    stepFree = stepFreeKnown && choice.stepFree && !stepFreeSearch,
)
