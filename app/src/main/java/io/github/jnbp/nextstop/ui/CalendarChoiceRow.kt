package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.CalendarChoice
import io.github.jnbp.nextstop.data.DeviceCalendar
import io.github.jnbp.nextstop.data.hasCalendarPermission
import io.github.jnbp.nextstop.ui.theme.AppColors

/**
 * rv170: which calendars the appointments come from. Lists the visible calendars of the device
 * with their colour, name and account; ticked are the chosen ones (by default the user's own,
 * see CalendarChoice). Without the permission it says so.
 */
@Composable
internal fun CalendarChoiceRow(shape: Shape) {
    val context = LocalContext.current
    var calendars by remember { mutableStateOf<List<DeviceCalendar>?>(null) }
    var chosen by remember { mutableStateOf(emptySet<Long>()) }
    var custom by remember { mutableStateOf(CalendarChoice.custom(context)) }
    val granted = hasCalendarPermission(context)
    LaunchedEffect(granted) {
        val all = CalendarChoice.deviceCalendars(context).filter { it.visible }
        calendars = all
        chosen = CalendarChoice.chosen(all, CalendarChoice.custom(context), CalendarChoice.stored(context))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.Card)
            .settingAnchor(stringResource(R.string.rv170_calendars_title))
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SettingText(stringResource(R.string.rv170_calendars_title), stringResource(R.string.rv170_calendars_text))
        val list = calendars
        when {
            !granted ->
                Text(stringResource(R.string.rv170_calendars_no_permission), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            list == null -> Unit
            list.isEmpty() ->
                Text(stringResource(R.string.rv170_calendars_none), color = AppColors.Muted, fontSize = 12.sp, lineHeight = 16.sp)
            else -> {
                list.forEach { calendar ->
                    val on = calendar.id in chosen
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = on, role = Role.Checkbox) { value ->
                                chosen = CalendarChoice.toggled(chosen, calendar.id, value)
                                CalendarChoice.store(context, chosen)
                                custom = true
                            }
                            .defaultMinSize(minHeight = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(if (calendar.color != 0) Color(calendar.color) else AppColors.Muted))
                        Column(Modifier.weight(1f)) {
                            Text(calendar.name.ifBlank { calendar.account }, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val note = if (CalendarChoice.isOwn(calendar)) calendar.account else stringResource(R.string.rv170_calendars_shared, calendar.account)
                            Text(note, color = AppColors.Muted, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(checked = on, onCheckedChange = null, modifier = Modifier.minimumInteractiveComponentSize())
                    }
                }
                if (custom) {
                    TextButton(onClick = {
                        CalendarChoice.reset(context)
                        custom = false
                        chosen = CalendarChoice.chosen(list, false, emptySet())
                    }) { Text(stringResource(R.string.rv170_calendars_reset)) }
                }
            }
        }
    }
}
