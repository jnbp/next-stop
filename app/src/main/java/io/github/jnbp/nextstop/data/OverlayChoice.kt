package io.github.jnbp.nextstop.data

/*
 * Which realtime sources (see RealtimeOverlay) are on, and how the settings page "Datenquellen"
 * lists them under "Echtzeit": no order (the freshest plausible value wins), in groups by
 * region and kind, each marked official or unofficial. The open feeds start on; the large feed of
 * gtfs.de (all of Germany, tens of MB a download), the VBN feed (only served over plain http) and
 * the EFA servers (unofficial, no open licence) start off and are switched on by hand.
 */

/** The groups of the realtime sources in the settings, in this order. */
enum class OverlayGroup {
    /** The open feed of the VBB. */
    BerlinBrandenburg,

    /** Open feeds of other regions (VBN, KVV). */
    OpenFeeds,

    /** The public timetable servers (EFA) of transit associations. */
    Efa,

    /** Disruption notices (gtfs.de). */
    Notices,
}

/** The group [this] is listed under in the settings. */
val OverlaySource.overlayGroup: OverlayGroup
    get() = when {
        this == OverlaySource.VbbRt -> OverlayGroup.BerlinBrandenburg
        kind == OverlayKind.AlertFeed -> OverlayGroup.Notices
        kind == OverlayKind.Efa -> OverlayGroup.Efa
        else -> OverlayGroup.OpenFeeds
    }

/** True for a source its holder offers to apps under a licence (marked "offiziell"); the EFA servers are "inoffiziell". */
val OverlaySource.official: Boolean
    get() = open

/**
 * True for a source that is on until switched off. Off until switched on: the large feed of all
 * Germany (data volume), the VBN feed, which its holder serves only over plain http (so every
 * connection of the app is encrypted unless the user switches it on), and the EFA servers of
 * transit associations (unofficial interfaces without an open licence: only on the user's own
 * choice). Also for installs that never touched its switch: only a switch by hand is stored
 * (see overlayOn), so an EFA server is on there only where it was switched on by hand.
 */
val OverlaySource.defaultOn: Boolean
    get() = !large && this != OverlaySource.VbnRt && kind != OverlayKind.Efa

/** The realtime sources by group, in the order of the settings; the EFA servers only where [efaIncluded] (builds with public-transport-enabler). */
fun overlayGroups(efaIncluded: Boolean): List<Pair<OverlayGroup, List<OverlaySource>>> =
    OverlayGroup.entries.mapNotNull { group ->
        OverlaySource.entries
            .filter { it.overlayGroup == group && (efaIncluded || it.kind != OverlayKind.Efa) }
            .takeIf { it.isNotEmpty() }
            ?.let { group to it }
    }

/**
 * Whether [source] is on: switched off by hand ([off], see AppPrefs.overlayOff), switched on by
 * hand ([on], see AppPrefs.overlayOn), else as it starts ([defaultOn]).
 */
fun overlayOn(source: OverlaySource, off: Set<String>, on: Set<String>): Boolean = when {
    source.key in off -> false
    source.key in on -> true
    else -> source.defaultOn
}

/** The keys of every source that is off (see [overlayOn]), with the other keys of [off] (the own-key entries): for RealtimeOverlays.disabled. */
fun disabledOverlays(off: Set<String>, on: Set<String>): Set<String> =
    off + OverlaySource.entries.filterNot { overlayOn(it, off, on) }.map { it.key }

/** [off] and [on] after [key] was switched to [value] by hand: in one of them, never both. */
fun switchedOverlay(key: String, value: Boolean, off: Set<String>, on: Set<String>): Pair<Set<String>, Set<String>> =
    if (value) (off - key) to (on + key) else (off + key) to (on - key)

/** The key of the entry for the official RMV API (HAFAS ReST) with an own access key, in AppPrefs.overlayOff. */
const val RMV_OVERLAY_KEY = "rmv-hafas"

/** True when the RMV entry is on: a key is entered and it is not switched off. */
fun rmvOverlayOn(accessId: String, off: Set<String>): Boolean = accessId.isNotBlank() && RMV_OVERLAY_KEY !in off
