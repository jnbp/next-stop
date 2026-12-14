package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** rv196: notices about lifts on the watch, by the phone's words (its NoticeKindsTest); made-up texts. */
class NoticeKindsTest {
    @Test
    fun liftsAndEscalatorsAreAccessibility() {
        listOf(
            "Aufzug außer Betrieb" to "Der Aufzug zwischen Bahnsteig und Straße ist gestört.",
            "Störung" to "Bahnsteigaufzug am Ausgang Nord defekt",
            "Fahrstuhl gesperrt" to "",
            "Rolltreppe zum Bahnsteig außer Betrieb" to "",
            "Fahrtreppe defekt" to "",
            "Ausfall des Aufzugs" to "",
            "Die Station ist derzeit nicht barrierefrei erreichbar." to "",
            "Elevator out of service" to "",
            "Escalators under repair" to "",
            "Lift to platform 2 not available" to "",
        ).forEach { (title, body) -> assertTrue(title, isAccessibilityNotice(title, body)) }
    }

    @Test
    fun realDisruptionsStayDisruptions() {
        listOf(
            "Ersatzverkehr mit Bussen" to "Bitte nutzen Sie den Aufzug am Ausgang Süd.",
            "Umleitung" to "Die Linie wird umgeleitet.",
            "Bauarbeiten" to "Einzelne Fahrten fallen aus.",
            "Zugausfall" to "",
            "Kein Halt an der Haltestelle" to "",
            "Haltestelle verlegt" to "",
            "Polizeieinsatz" to "Verspätungen möglich",
            "Detour" to "Buses are diverted",
            "Trains cancelled between two stations" to "",
            "Elevator closed, station closed" to "",
            "Bauarbeiten" to "Gleis 2 gesperrt",
            "Geänderte Abfahrtszeiten" to "",
        ).forEach { (title, body) -> assertFalse(title, isAccessibilityNotice(title, body)) }
    }

    @Test
    fun wordsInsideOtherWordsDoNotCount() {
        assertFalse(isAccessibilityNotice("Shift of the timetable", ""))
        assertFalse(isAccessibilityNotice("Liftoff", ""))
    }

    @Test
    fun liftsShowOnlyAsThePhoneChose() {
        val lift = RunNotice("Störung.", "Der Aufzug zum Bahnsteig ist außer Betrieb.")
        val detour = RunNotice("Umleitung", "Die Busse fahren eine Umleitung.")
        assertFalse(noticeShown(lift, liftNotices = false))
        assertTrue(noticeShown(lift, liftNotices = true))
        assertTrue(noticeShown(detour, liftNotices = false))
    }

    @Test
    fun thePhonesChoiceIsOffUntilItSaysSo() {
        assertFalse(liftNoticesShown(emptyMap()))
        assertTrue(liftNoticesShown(mapOf(WatchSettingKeys.PHONE_LIFT_NOTICES to SyncedSetting("true", 4))))
        assertFalse(liftNoticesShown(mapOf(WatchSettingKeys.PHONE_LIFT_NOTICES to SyncedSetting("false", 5))))
        // The store pictures keep their lift notice whatever the phone said.
        assertTrue(liftNoticesShown(mapOf(WatchSettingKeys.PHONE_LIFT_NOTICES to SyncedSetting("false", 5)), forced = true))
        assertEquals("phoneLiftNotices", WatchSettingKeys.PHONE_LIFT_NOTICES)
    }
}
