package io.github.jnbp.nextstop.data

import android.content.Context
import android.provider.CalendarContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * rv170: which calendars of the device the appointments come from. By default only the user's
 * own ones: those they may write to and own themselves. A calendar someone else shares (a
 * relative's calendar subscribed to), holidays, birthdays and read-only subscriptions stay out.
 * The user can pick other ones in the settings; until they do, new own calendars join by
 * themselves. Only the ids of the picked calendars are stored, nothing of their content.
 */
data class DeviceCalendar(
    val id: Long,
    val name: String,
    val account: String,
    val owner: String,
    val accessLevel: Int,
    val color: Int,
    val visible: Boolean,
    val syncEvents: Boolean,
)

object CalendarChoice {
    // CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR: may add and change events.
    const val ACCESS_CONTRIBUTOR = 500

    private const val KEY_IDS = "calendarIds"
    private const val KEY_CUSTOM = "calendarsCustom"

    /** The default rule: shown, synced, writable and owned by the account it belongs to. */
    fun isOwn(calendar: DeviceCalendar): Boolean =
        calendar.visible &&
            calendar.syncEvents &&
            calendar.accessLevel >= ACCESS_CONTRIBUTOR &&
            calendar.owner.isNotBlank() &&
            calendar.owner.equals(calendar.account, ignoreCase = true)

    /**
     * The calendars appointments come from: with [custom] the stored [stored] ids that still
     * exist, otherwise all own calendars (isOwn).
     */
    fun chosen(all: List<DeviceCalendar>, custom: Boolean, stored: Set<Long>): Set<Long> =
        if (custom) all.map { it.id }.filter { it in stored }.toSet()
        else all.filter(::isOwn).map { it.id }.toSet()

    /** After a tick at [id]: the new set, starting from what is shown now. */
    fun toggled(current: Set<Long>, id: Long, on: Boolean): Set<Long> = if (on) current + id else current - id

    fun custom(context: Context): Boolean = prefs(context).getBoolean(KEY_CUSTOM, false)

    fun stored(context: Context): Set<Long> =
        prefs(context).getStringSet(KEY_IDS, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    /** Keeps the user's own pick; from now on new calendars no longer join by themselves. */
    fun store(context: Context, ids: Set<Long>) {
        prefs(context).edit().putBoolean(KEY_CUSTOM, true).putStringSet(KEY_IDS, ids.map { it.toString() }.toSet()).apply()
    }

    /** Back to the default rule. */
    fun reset(context: Context) {
        prefs(context).edit().remove(KEY_CUSTOM).remove(KEY_IDS).apply()
    }

    /** The ids appointments are read from now (empty without the permission). */
    suspend fun chosenIds(context: Context): Set<Long> =
        chosen(deviceCalendars(context), custom(context), stored(context))

    /** The visible calendars of the device, read on demand (empty without the permission). */
    suspend fun deviceCalendars(context: Context): List<DeviceCalendar> = withContext(Dispatchers.IO) {
        if (!hasCalendarPermission(context)) return@withContext emptyList()
        val found = mutableListOf<DeviceCalendar>()
        try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.OWNER_ACCOUNT,
                    CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                    CalendarContract.Calendars.CALENDAR_COLOR,
                    CalendarContract.Calendars.VISIBLE,
                    CalendarContract.Calendars.SYNC_EVENTS,
                ),
                null,
                null,
                "${CalendarContract.Calendars.ACCOUNT_NAME} ASC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    found.add(
                        DeviceCalendar(
                            id = cursor.getLong(0),
                            name = cursor.getString(1).orEmpty(),
                            account = cursor.getString(2).orEmpty(),
                            owner = cursor.getString(3).orEmpty(),
                            accessLevel = if (cursor.isNull(4)) 0 else cursor.getInt(4),
                            color = if (cursor.isNull(5)) 0 else cursor.getInt(5),
                            visible = !cursor.isNull(6) && cursor.getInt(6) == 1,
                            syncEvents = !cursor.isNull(7) && cursor.getInt(7) == 1,
                        ),
                    )
                }
            }
        } catch (e: SecurityException) {
            // The permission was taken back.
        } catch (e: IllegalArgumentException) {
            // A provider without one of the columns.
        }
        found
    }

    private fun prefs(context: Context) = context.getSharedPreferences(AppPrefs.PREFS_NAME, Context.MODE_PRIVATE)
}
