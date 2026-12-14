package io.github.jnbp.nextstop.ui

/** What the app notifies about. Each goes out on one of the few channels of [ChannelKind]. */
enum class NotifyFeature {
    /** The followed trip, live and quiet (the ongoing notification or Live Update). */
    Trip,

    /** "Trip started on the watch, tap to follow it here" (see PhoneBridge). */
    WatchStarted,

    /** Get off: one stop before and shortly before the arrival (see AlightReminders). */
    Alight,

    /** A change of platform on a followed trip (see PlatformAlerts). */
    Platform,

    /** A connection at a change broke by a delay (see ConnectionRescue). */
    Connection,

    /** "Bald losgehen" / "Jetzt losgehen" of a planned trip, with its buttons (see PlannedTripAlarms). */
    Planned,

    /** Something faster turned up for a followed trip (see FasterWatch). */
    Shortcut,

    /** Rings like an alarm clock before getting off a long ride (see WakeAlarm). */
    WakeAlarm,

    /** New disruptions on a watched route (see DisruptionWatch). */
    Disruptions,

    /** rv74: news of a planned trip found in the background (see PlannedTripWatch); a cancelled ride or broken change goes as [Planned]. */
    PlannedCheck,
}

/**
 * The notification channels of the app, by importance, with their ids. The ids are new
 * with this set of channels: the ones before are removed (see [RETIRED_CHANNEL_IDS]).
 */
enum class ChannelKind(val id: String) {
    /** "Live-Fahrt": the followed trip, quiet. */
    Live("live_trip"),

    /** "Live-Fahrt: Wichtig": prompts to act now, with sound and vibration. */
    Important("live_trip_important"),

    /**
     * "Live-Fahrt: Vorschläge": the shortcut alert, with sound and as a pop-up. The id is new
     * (until 0.3 it was "live_trip_suggestions", silent): Android keeps the importance of a
     * channel once it exists, so only a new channel rings on phones that had the old one.
     */
    Suggestions("live_trip_suggestions_v2"),

    /**
     * "Wecker": the wake-up alarm, full screen. The channel itself is silent: the app rings and
     * vibrates by itself (see WakeSound). The id is new (until 0.3 "wake_up_alarm", with the
     * sound of the alarm): Android keeps the sound of a channel once it exists.
     */
    Alarm("wake_up_alarm_v2"),

    /** "Störungen": disruptions on the watched routes. */
    Disruptions("route_disruptions"),

    /** "Geplante Fahrten": news of a planned trip found in the background, quiet (rv74). */
    PlannedCheck("planned_trips"),
}

/** The channel [feature] goes out on. */
fun channelKindOf(feature: NotifyFeature): ChannelKind = when (feature) {
    NotifyFeature.Trip, NotifyFeature.WatchStarted -> ChannelKind.Live
    NotifyFeature.Alight, NotifyFeature.Platform, NotifyFeature.Connection, NotifyFeature.Planned -> ChannelKind.Important
    NotifyFeature.Shortcut -> ChannelKind.Suggestions
    NotifyFeature.WakeAlarm -> ChannelKind.Alarm
    NotifyFeature.Disruptions -> ChannelKind.Disruptions
    NotifyFeature.PlannedCheck -> ChannelKind.PlannedCheck
}

/** The ids of the channels before [ChannelKind]; removed on every start of the app. */
val RETIRED_CHANNEL_IDS: Set<String> = setOf(
    "trip", "trip_live", "alight", "faster", "watch", "disruptions", "wake_alarm", "platform", "planned", "connection",
    // The silent channel of the shortcut alert (see ChannelKind.Suggestions).
    "live_trip_suggestions",
    // The wake-up alarm with the sound of the notification (see ChannelKind.Alarm).
    "wake_up_alarm",
)
