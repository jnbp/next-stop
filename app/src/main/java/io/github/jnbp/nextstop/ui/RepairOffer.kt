package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.ALT_CHANGE_SWITCH
import io.github.jnbp.nextstop.data.Journey
import io.github.jnbp.nextstop.data.brokenChange
import io.github.jnbp.nextstop.data.rapidLineName
import io.github.jnbp.nextstop.data.repairFor
import io.github.jnbp.nextstop.ui.theme.AppColors

/** rv72: every journey of the open search, for the repair a broken journey's details offer (see RepairOffer). */
val LocalRepairPool = compositionLocalOf<List<Journey>> { emptyList() }

/**
 * rv72: in the details of [journey], under the change before the leg [nextLeg] where that change
 * broke by the live times ("zu spät"): the same rides up to it with the next way on that can be
 * caught (see repairFor), as a link in the look of the other offers at a change: "Stattdessen
 * mit S1 um 10:21 weiter · an 10:29". A tap opens that journey in place of this one ([onAdapt]
 * with ALT_CHANGE_SWITCH). Nothing under any other change, nor where nothing repairs it yet.
 */
@Composable
internal fun RepairOffer(journey: Journey, nextLeg: Int, onAdapt: (Int, Journey) -> Unit) {
    val pool = LocalRepairPool.current
    val repair = remember(journey, pool) { brokenChange(journey)?.takeIf { journey.legs.getOrNull(nextLeg) === it.next }?.let { repairFor(journey, pool) } } ?: return
    val change = brokenChange(journey) ?: return
    val ride = repair.rides.getOrNull(change.rideIndex) ?: return
    val line = rapidLineName(ride.line, ride.product) ?: ride.line.orEmpty()
    Text(
        text = stringResource(R.string.rv72_repair_offer, line, ride.departure.clock(), repair.arrival.clock()),
        color = AppColors.Blue,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(start = 76.dp, top = 2.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .testTag(UiTags.DETAIL_REPAIR)
            .clickable(role = Role.Button) { onAdapt(ALT_CHANGE_SWITCH, repair) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}
