package io.github.jnbp.nextstop.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import io.github.jnbp.nextstop.wear.R
import io.github.jnbp.nextstop.wear.data.SyncedPlace

/*
 * The top of the pages "Where to?" and "Where from?" in the expressive look: the start and the
 * destination under each other, joined by a dotted line, the destination being the search itself;
 * below it home and work.
 */

private val MARK_WIDTH = 20.dp

// Clear of the round edge at the height of the two rows.
private val HEAD_START = 14.dp
private val ROW_GAP = 5.dp

/** From [origin] (a tap chooses another) to the place searched for. */
@Composable
internal fun FromToHead(origin: String, onOrigin: () -> Unit, onSearch: () -> Unit) {
    val tones = rememberAccentTones()
    val choose = stringResource(R.string.r36wear_choose_start)
    Column(modifier = Modifier.fillMaxWidth().padding(start = HEAD_START)) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Canvas(Modifier.width(MARK_WIDTH).fillMaxHeight()) {
                val at = Offset(size.width / 2 - 2.dp.toPx(), (size.height - ROW_GAP.toPx()) / 2)
                drawCircle(Color.White, radius = 4.5.dp.toPx(), center = at, style = Stroke(2.5.dp.toPx()))
                dots(at.x, at.y + 10.dp.toPx(), size.height)
            }
            StartRow(
                name = origin, onClick = onOrigin, spoken = "$choose: $origin", prefix = stringResource(R.string.look_from),
                modifier = Modifier.weight(1f).padding(end = 14.dp, bottom = ROW_GAP),
            )
        }
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(MARK_WIDTH).fillMaxHeight()) {
                Canvas(Modifier.width(MARK_WIDTH).fillMaxHeight()) { dots(size.width / 2 - 2.dp.toPx(), 2.dp.toPx(), size.height / 2 - 9.dp.toPx()) }
                Icon(painterResource(R.drawable.ic_place), contentDescription = null, tint = tones.main, modifier = Modifier.align(Alignment.CenterStart).size(16.dp))
            }
            SearchRow(stringResource(R.string.where_to), onSearch, Modifier.weight(1f))
        }
    }
}

/** Another start: the own position ([onHere]), or a place searched for. */
@Composable
internal fun WhereFromHead(onHere: () -> Unit, onSearch: () -> Unit) {
    val here = stringResource(R.string.my_position)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
        StartRow(name = here, onClick = onHere, spoken = here, icon = R.drawable.ic_place, modifier = Modifier.padding(horizontal = 16.dp))
        SearchRow(stringResource(R.string.r36wear_where_from), onSearch, Modifier)
    }
}

/** The dots of the way between two rows, from [top] to [bottom]. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.dots(x: Float, top: Float, bottom: Float) {
    var y = top
    while (y <= bottom) {
        drawCircle(WAY_DOTS, radius = 1.3.dp.toPx(), center = Offset(x, y))
        y += 6.dp.toPx()
    }
}

private val WAY_DOTS = Color(0xFF9AA1B1)

@Composable
private fun StartRow(name: String, onClick: () -> Unit, spoken: String, modifier: Modifier = Modifier, prefix: String? = null, icon: Int? = null) {
    val tones = rememberAccentTones()
    val press = rememberWatchPress()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(19.dp))
            .background(tones.deep)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = tones.soft, modifier = Modifier.size(16.dp))
        if (prefix != null) Text(prefix, color = tones.soft, fontSize = 12.sp, maxLines = 1, modifier = Modifier.clearAndSetSemantics { })
        Text(name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clearAndSetSemantics { })
        if (prefix != null) Text("›", color = tones.soft, fontSize = 15.sp, modifier = Modifier.clearAndSetSemantics { })
    }
}

/** The question of the page as its main button: a tap types or speaks. */
@Composable
private fun SearchRow(question: String, onClick: () -> Unit, modifier: Modifier) {
    val press = rememberWatchPress()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(27.dp))
            .background(Brand.Blue)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { heading() }
            .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(question, color = Brand.OnBlue, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FittingText(
                listOf(stringResource(R.string.type_or_speak), stringResource(R.string.r39wui_type_or_speak_short)),
                style = MaterialTheme.typography.labelSmall, color = Brand.OnBlue,
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = Brand.OnBlue, modifier = Modifier.size(22.dp))
    }
}

/** Home or work under the search, with its icon and the name it has on the phone. */
@Composable
internal fun HomeOrWork(place: SyncedPlace, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tones = rememberAccentTones()
    val press = rememberWatchPress()
    Row(
        modifier = modifier
            .heightIn(min = 42.dp)
            .then(press.modifier)
            .clip(RoundedCornerShape(21.dp))
            .background(tones.mid)
            .clickable(interactionSource = press.source, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        Icon(painterResource(if (place.icon == "Work") R.drawable.ic_work else R.drawable.ic_home), contentDescription = null, tint = tones.soft, modifier = Modifier.size(16.dp))
        FittingText(
            listOf(place.label), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = tones.soft, minScale = 0.8f,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** The recent places shown under home and work, without these two: at most [count]. */
internal fun recentBeside(recent: List<SyncedPlace>, quick: List<SyncedPlace>, count: Int): List<SyncedPlace> {
    val shown = quick.map { it.place.id }.toSet()
    return recent.filter { it.place.id !in shown }.take(count)
}
