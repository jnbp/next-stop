package io.github.jnbp.nextstop.data

/*
 * rv116: the scenarios of the simulated live trip (see TripSimulation.kt). Real, neutral Berlin
 * stations on the Stadtbahn, the U5 and the Ring, with made-up runs: S Spandau to S+U Frankfurter
 * Allee or S Ostkreuz. Times in minutes after SIM_BASE (09:00), events in seconds.
 */
object SimScenarios {
    // The stations (positions rounded; only their order and distances matter).
    private val start = SimStop("spandau-altstadt", "Spandau, Altstadt", 52.5372, 13.2052)
    private val spandau = SimStop("spandau", "S+U Spandau", 52.5345, 13.1975, setOf("suburban", "subway"))
    private val spandauFern = SimStop("spandau-fern", "Berlin-Spandau", 52.5345, 13.1970, setOf("express", "regional"))
    private val stresow = SimStop("stresow", "S Stresow", 52.5323, 13.2093, setOf("suburban"))
    private val pichelsberg = SimStop("pichelsberg", "S Pichelsberg", 52.5101, 13.2273, setOf("suburban"))
    private val olympia = SimStop("olympiastadion", "S Olympiastadion", 52.5112, 13.2423, setOf("suburban"))
    private val heerstr = SimStop("heerstrasse", "S Heerstr.", 52.5082, 13.2585, setOf("suburban"))
    private val messe = SimStop("messe-sued", "S Messe Süd", 52.4985, 13.2707, setOf("suburban"))
    private val westkreuz = SimStop("westkreuz", "S Westkreuz", 52.5010, 13.2834, setOf("suburban"))
    private val charlottenburg = SimStop("charlottenburg", "S Charlottenburg", 52.5049, 13.3039, setOf("suburban"))
    private val savigny = SimStop("savignyplatz", "S Savignyplatz", 52.5052, 13.3190, setOf("suburban"))
    private val zoo = SimStop("zoo", "S+U Zoologischer Garten", 52.5067, 13.3325, setOf("suburban", "subway"))
    private val tiergarten = SimStop("tiergarten", "S Tiergarten", 52.5140, 13.3363, setOf("suburban"))
    private val bellevue = SimStop("bellevue", "S Bellevue", 52.5200, 13.3475, setOf("suburban"))
    private val hbf = SimStop("hbf", "S+U Hauptbahnhof", 52.5251, 13.3694, setOf("suburban", "subway"))
    private val hbfFern = SimStop("hbf-fern", "Berlin Hbf", 52.5253, 13.3690, setOf("express", "regional"))
    private val friedrichstr = SimStop("friedrichstrasse", "S+U Friedrichstr.", 52.5203, 13.3871, setOf("suburban", "subway"))
    private val hackescher = SimStop("hackescher-markt", "S Hackescher Markt", 52.5225, 13.4024, setOf("suburban"))
    private val alexS = SimStop("alexanderplatz-s", "S+U Alexanderplatz", 52.5215, 13.4110, setOf("suburban", "subway"))
    private val alexU = SimStop("alexanderplatz-u5", "U Alexanderplatz (U5)", 52.5212, 13.4135, setOf("subway"))
    private val jannowitz = SimStop("jannowitzbruecke", "S+U Jannowitzbrücke", 52.5155, 13.4180, setOf("suburban", "subway"))
    private val ostbahnhof = SimStop("ostbahnhof", "S Ostbahnhof", 52.5103, 13.4349, setOf("suburban"))
    private val ostbahnhofFern = SimStop("ostbahnhof-fern", "Berlin Ostbahnhof", 52.5101, 13.4345, setOf("express", "regional"))
    private val warschauer = SimStop("warschauer-strasse", "S Warschauer Str.", 52.5051, 13.4492, setOf("suburban"))
    private val ostkreuz = SimStop("ostkreuz", "S Ostkreuz", 52.5030, 13.4690, setOf("suburban"))
    private val schilling = SimStop("schillingstrasse", "U Schillingstr.", 52.5200, 13.4220, setOf("subway"))
    private val strausberger = SimStop("strausberger-platz", "U Strausberger Platz", 52.5180, 13.4325, setOf("subway"))
    private val weberwiese = SimStop("weberwiese", "U Weberwiese", 52.5168, 13.4447, setOf("subway"))
    private val frankfurterTor = SimStop("frankfurter-tor", "U Frankfurter Tor", 52.5157, 13.4540, setOf("subway"))
    private val samariter = SimStop("samariterstrasse", "U Samariterstr.", 52.5148, 13.4648, setOf("subway"))
    private val alexPlatz = SimStop("alexanderplatz-platz", "Alexanderplatz, Weltzeituhr", 52.5212, 13.4132)
    private val treptower = SimStop("treptower-park", "S Treptower Park", 52.4935, 13.4614, setOf("suburban"))
    private val plaenterwald = SimStop("plaenterwald", "S Plänterwald", 52.4782, 13.4738, setOf("suburban"))
    private val baumschulenweg = SimStop("baumschulenweg", "S Baumschulenweg", 52.4673, 13.4895, setOf("suburban"))
    private val schoeneweide = SimStop("schoeneweide", "S Schöneweide", 52.4550, 13.5097, setOf("suburban"))
    private val adlershof = SimStop("adlershof", "S Adlershof", 52.4348, 13.5413, setOf("suburban"))
    private val frankfurterAllee = SimStop("frankfurter-allee", "S+U Frankfurter Allee", 52.5136, 13.4752, setOf("suburban", "subway"))

    // The S3 from Spandau to Ostkreuz: a call every two or three minutes, every ten minutes.
    private val s3 = SimRide(
        id = "s3", line = "S3", product = "suburban", direction = "S Erkner",
        calls = listOf(
            SimCall(spandau, 5.0, "2"), SimCall(stresow, 7.0), SimCall(pichelsberg, 10.0), SimCall(olympia, 12.0),
            SimCall(heerstr, 14.0), SimCall(messe, 16.0), SimCall(westkreuz, 18.0), SimCall(charlottenburg, 20.0),
            SimCall(savigny, 22.0), SimCall(zoo, 24.0), SimCall(tiergarten, 26.0), SimCall(bellevue, 28.0),
            SimCall(hbf, 31.0), SimCall(friedrichstr, 33.0), SimCall(hackescher, 35.0), SimCall(alexS, 37.0, "2"),
            SimCall(jannowitz, 39.0), SimCall(ostbahnhof, 41.0), SimCall(warschauer, 43.0), SimCall(ostkreuz, 46.0),
        ),
    )

    // The U5 from Alexanderplatz east, every five minutes.
    private val u5 = SimRide(
        id = "u5", line = "U5", product = "subway", direction = "U Hönow",
        calls = listOf(
            SimCall(alexU, 45.0, "1"), SimCall(schilling, 47.0), SimCall(strausberger, 48.0), SimCall(weberwiese, 50.0),
            SimCall(frankfurterTor, 51.0), SimCall(samariter, 53.0), SimCall(frankfurterAllee, 55.0),
        ),
        headwayMinutes = 5, runsAfter = 5,
    )

    // The Ring from Ostkreuz to Frankfurter Allee, every five minutes: another way for Plan B.
    private val s41 = SimRide(
        id = "s41", line = "S41", product = "suburban", direction = "Ring S41",
        calls = listOf(SimCall(ostkreuz, 37.0, "11"), SimCall(frankfurterAllee, 40.0)),
        headwayMinutes = 5, runsBefore = 0, runsAfter = 6,
    )

    // A long-distance train on the Stadtbahn, and the S5 on from Ostbahnhof.
    private val ice = SimRide(
        id = "ice", line = "ICE 948", product = "express", direction = "Berlin Ostbahnhof",
        calls = listOf(SimCall(spandauFern, 10.0, "5"), SimCall(hbfFern, 20.0, "13"), SimCall(ostbahnhofFern, 28.0, "7")),
        headwayMinutes = 0,
    )
    private val s5 = SimRide(
        id = "s5", line = "S5", product = "suburban", direction = "S Strausberg Nord",
        calls = listOf(SimCall(ostbahnhof, 33.0, "4"), SimCall(warschauer, 35.0), SimCall(ostkreuz, 38.0)),
        headwayMinutes = 10, runsAfter = 3,
    )

    // rv116 (the watch walkthrough): the S5 from Alexanderplatz to Ostkreuz, the S9 on to Adlershof.
    private val s5Alex = SimRide(
        id = "s5a", line = "S5", product = "suburban", direction = "S Strausberg Nord",
        calls = listOf(
            SimCall(alexS, 5.0, "3"), SimCall(jannowitz, 7.0), SimCall(ostbahnhof, 9.0),
            SimCall(warschauer, 11.0), SimCall(ostkreuz, 14.0, "3"),
        ),
    )
    private val s9 = SimRide(
        id = "s9", line = "S9", product = "suburban", direction = "S Flughafen BER",
        calls = listOf(
            SimCall(ostkreuz, 19.0, "11"), SimCall(treptower, 21.0), SimCall(plaenterwald, 23.0),
            SimCall(baumschulenweg, 25.0), SimCall(schoeneweide, 28.0), SimCall(adlershof, 31.0),
        ),
        headwayMinutes = 10, runsAfter = 3,
    )

    // Spandau to Frankfurter Allee: on foot to the S3, change at Alexanderplatz to the U5.
    private val toFrankfurterAllee = listOf(
        SimPart.Walk(start, spandau, 4),
        SimPart.Ride("s3", 0, 15),
        SimPart.Walk(alexS, alexU, 4),
        SimPart.Ride("u5", 0, 6),
    )

    // The calls of the S3 as named in the events.
    private const val S3_HEERSTR = 4
    private const val S3_SAVIGNY = 8
    private const val S3_ZOO = 9
    private const val S3_TIERGARTEN = 10

    private fun minute(m: Double): Int = Math.round(m * 60).toInt()

    /** "Pünktlich mit Umstieg": everything on time; the U5 arrives a minute early. */
    val punctual = SimScenario(
        id = "punctual",
        rides = listOf(s3, u5, s41),
        plan = toFrankfurterAllee,
        events = listOf(SimEvent(minute(50.0), SimEventKind.EarlyArrival, listOf(SimChange.Delay("u5", -60, fromCall = 5)))),
        startSeconds = -60,
    )

    /** "Verspätung, Umstieg wackelt": the S3 grows late, the change becomes risky; the U5 waits a little. */
    val wobbly = SimScenario(
        id = "wobbly",
        rides = listOf(s3, u5, s41),
        plan = toFrankfurterAllee,
        events = listOf(
            SimEvent(minute(12.0), SimEventKind.Delay, listOf(SimChange.Delay("s3", 180, fromCall = S3_HEERSTR))),
            SimEvent(minute(20.0), SimEventKind.Delay, listOf(SimChange.Delay("s3", 240, fromCall = S3_SAVIGNY))),
            SimEvent(minute(31.0), SimEventKind.Delay, listOf(SimChange.Delay("u5", 120))),
        ),
        startSeconds = -60,
    )

    /** "Umstieg verpasst → Plan B": the S3 falls nine minutes behind, the change breaks; then the next U5 is cancelled. */
    val missed = SimScenario(
        id = "missed",
        rides = listOf(s3, u5, s41),
        plan = toFrankfurterAllee,
        events = listOf(
            SimEvent(minute(10.0), SimEventKind.Delay, listOf(SimChange.Delay("s3", 240, fromCall = 2))),
            SimEvent(minute(22.0), SimEventKind.ChangeBroken, listOf(SimChange.Delay("s3", 540, fromCall = S3_ZOO))),
            SimEvent(minute(30.0), SimEventKind.Cancelled, listOf(SimChange.Cancelled("u5#2"))),
        ),
        startSeconds = -60,
    )

    /**
     * "Keine Live-Daten → GPS-Schätzung": the S3 sends only its timetable while it runs five minutes
     * late (the position knows better); its live data come back with a catch-up no train can make
     * (an implausible prognosis); its arrival by the provider passes while it still runs.
     */
    val noLive = SimScenario(
        id = "no-live",
        rides = listOf(s3, u5, s41),
        plan = toFrankfurterAllee,
        events = listOf(
            SimEvent(minute(6.0), SimEventKind.LiveMissing, listOf(SimChange.LiveMissing("s3"), SimChange.Delay("s3", 300, fromCall = 1, reported = false))),
            SimEvent(minute(25.0), SimEventKind.Implausible, listOf(SimChange.Reported("s3", List(S3_TIERGARTEN + 3) { 300 } + listOf(60, 0)))),
            SimEvent(minute(30.0), SimEventKind.Delay, listOf(SimChange.Delay("u5", 120))),
            SimEvent(minute(37.5), SimEventKind.PassedTime, emptyList()),
        ),
        startSeconds = -60,
    )

    /** "Fernzug mit Zugtyp-Abfrage": an ICE with its formation, a change of platform, two minutes late; the S5 on. */
    val longDistance = SimScenario(
        id = "long-distance",
        rides = listOf(ice, s5, s3),
        plan = listOf(
            SimPart.Walk(start, spandauFern, 5),
            SimPart.Ride("ice", 0, 2),
            SimPart.Walk(ostbahnhofFern, ostbahnhof, 3),
            SimPart.Ride("s5", 0, 2),
        ),
        events = listOf(
            SimEvent(minute(1.0), SimEventKind.Platform, listOf(SimChange.Platform("ice", 0, "6"))),
            SimEvent(minute(12.0), SimEventKind.Delay, listOf(SimChange.Delay("ice", 120, fromCall = 1))),
        ),
        startSeconds = 180,
        formation = true,
    )

    /** "Nacht, letzte Fahrt": the last S3 and the last U5; the change breaks and nothing runs after them. */
    val night = SimScenario(
        id = "night",
        rides = listOf(s3.copy(headwayMinutes = 0), u5.copy(headwayMinutes = 0)),
        plan = toFrankfurterAllee,
        events = listOf(
            SimEvent(minute(15.0), SimEventKind.Delay, listOf(SimChange.Delay("s3", 240, fromCall = S3_HEERSTR + 1))),
            SimEvent(minute(25.0), SimEventKind.ChangeBroken, listOf(SimChange.Delay("s3", 480, fromCall = S3_TIERGARTEN))),
        ),
        startSeconds = -60,
    )

    /**
     * "Berlin: Umstieg in Ostkreuz" (the scenario the watch walkthrough starts, see
     * TripSimulationReceiver): the S5 to Ostkreuz grows three minutes late, the change to the S9
     * gets tight; the S9 then runs without live data (a GPS estimate on board).
     */
    val berlinChange = SimScenario(
        id = "berlin-change",
        rides = listOf(s5Alex, s9),
        plan = listOf(
            SimPart.Walk(alexPlatz, alexS, 3),
            SimPart.Ride("s5a", 0, 4),
            SimPart.Walk(ostkreuz, ostkreuz, 2),
            SimPart.Ride("s9", 0, 5),
        ),
        events = listOf(
            SimEvent(minute(8.0), SimEventKind.Delay, listOf(SimChange.Delay("s5a", 180, fromCall = 2))),
            SimEvent(minute(17.0), SimEventKind.LiveMissing, listOf(SimChange.LiveMissing("s9"), SimChange.Delay("s9", 120, fromCall = 1, reported = false))),
        ),
        startSeconds = 30,
    )

    /** Every scenario, in the order the developer options list them. */
    val all: List<SimScenario> = listOf(berlinChange, punctual, wobbly, missed, noLive, longDistance, night)

    /** The scenario [id]; null for none. */
    fun byId(id: String): SimScenario? = all.firstOrNull { it.id == id }
}
