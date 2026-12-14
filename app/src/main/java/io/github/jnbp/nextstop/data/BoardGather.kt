package io.github.jnbp.nextstop.data

/*
 * rv82: the boards made of the departures of several stops (the "nearby" board, the stops added
 * to a board) ask all of them at once and show them as they come (see gatherAsTheyCome). Before,
 * each such board waited for the slowest of its stops: one stop whose provider hung kept the
 * whole list empty for the read timeout of its connection.
 */

/**
 * The "nearby" board of [stops] (nearest first), each asked by [load]: [show] gets the board of
 * the stops answered so far, as they come (with the rows of [kept], the board shown before, for
 * the stops not answered yet: a refresh round does not empty the list first); the board of all
 * that answered within [capMillis] is returned. A run that passes two of the stops is listed once, at the nearer one. Throws the
 * failure when every stop failed (no network, the sources down: that is no empty board, #196).
 */
suspend fun nearbyBoard(
    stops: List<Stop>,
    load: suspend (Stop) -> List<Departure>,
    kept: List<Departure> = emptyList(),
    capMillis: Long = SourcePolicy.SOLE_SOURCE_CAP_MILLIS,
    settleMillis: Long = SourcePolicy.SETTLE_MILLIS,
    timing: FlowTiming? = null,
    show: suspend (List<Departure>) -> Unit,
): List<Departure> {
    val tasks = stops.mapIndexed { index, stop -> GatherTask(index, awaited = true) { load(stop) } }
    val answers = gatherAsTheyCome(tasks, capMillis, settleMillis) { partial ->
        val board = nearbyMerged(
            stops.indices.map { index -> partial[index] ?: Result.success(kept.filter { it.stop?.id == stops[index].id }) },
        )
        timing?.first(board.size)
        show(board)
    }
    val lists = stops.indices.map { answers.getValue(it) }
    failureOfAll(lists)?.let {
        timing?.done(0, failed = true)
        throw it
    }
    return nearbyMerged(lists).also { timing?.done(it.size) }
}

/** The departures of the stops' answers [lists] (nearest stop first) in one board: by time, each run once. */
fun nearbyMerged(lists: List<Result<List<Departure>>>): List<Departure> {
    val seenRuns = HashSet<String>()
    return inDepartureOrder(
        lists.flatMap { it.getOrDefault(emptyList()) }.filter { departure -> departure.tripId == null || seenRuns.add(departure.tripId) },
    )
}

/**
 * The boards of the stops added to a board, by stop id: [show] gets them as they come, with
 * [kept] (the boards of the round before) for those not answered yet or failed; the same map,
 * as it stands after [capMillis], is returned. A stop that fails keeps what it had.
 */
suspend fun addedStopBoards(
    stops: List<Stop>,
    kept: Map<String, List<Departure>>,
    load: suspend (Stop) -> List<Departure>,
    capMillis: Long = SourcePolicy.SOLE_SOURCE_CAP_MILLIS,
    settleMillis: Long = SourcePolicy.SETTLE_MILLIS,
    show: suspend (Map<String, List<Departure>>) -> Unit,
): Map<String, List<Departure>> {
    fun boards(answers: Map<String, Result<List<Departure>>>): Map<String, List<Departure>> =
        stops.mapNotNull { stop -> (answers[stop.id]?.getOrNull() ?: kept[stop.id])?.let { stop.id to it } }.toMap()
    val tasks = stops.distinctBy { it.id }.map { stop -> GatherTask(stop.id, awaited = true) { load(stop) } }
    return boards(gatherAsTheyCome(tasks, capMillis, settleMillis) { partial -> show(boards(partial)) })
}
