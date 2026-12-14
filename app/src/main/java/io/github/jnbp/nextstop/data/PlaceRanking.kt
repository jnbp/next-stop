package io.github.jnbp.nextstop.data

import java.text.Normalizer

// Words of a query that only name the town or the country: a place need not repeat them in its name.
private val TOWN_WORDS = setOf("berlin", "potsdam", "brandenburg", "deutschland", "germany", "de")

// Within this distance a place counts as near and comes before others that match as well.
private const val NEAR_METERS = 3_000
private const val CLOSE_METERS = 15_000

// Places within this distance of the user (or the map) lie in their region and come before all
// places outside it that answer the query; "Hauptbahnhof" finds the main station nearby first.
const val REGION_METERS = 50_000

/**
 * The words of a text in one form for comparing: small letters, umlauts and ß spelled out,
 * accents dropped, and "straße", "strasse" and "str." at the end of a word all as "str", so
 * "Gartenstr" finds "Gartenstraße".
 */
fun searchTokens(text: String): List<String> {
    synchronized(TOKEN_CACHE) { TOKEN_CACHE[text] }?.let { return it }
    val tokens = tokensOf(text)
    synchronized(TOKEN_CACHE) { TOKEN_CACHE[text] = tokens }
    return tokens
}

private fun tokensOf(text: String): List<String> {
    val folded = text.lowercase()
        .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
    // Plain ASCII has no accents to take off.
    val plain = if (folded.all { it.code < 0x80 }) folded else Normalizer.normalize(folded, Normalizer.Form.NFD).replace(MARKS, "")
    val words = plain.split(NON_TOKEN)
        .filter { it.isNotEmpty() }
        .map { word -> if (word.endsWith("strasse")) word.dropLast("strasse".length) + "str" else word }
    // rv135: a name in Japanese, Chinese or Korean script has no letters to compare; the big
    // stations by their English name too ("東京" is "Tokyo", "東京駅" "Tokyo Station").
    return if (folded.all { it.code < 0x80 }) words else words + romanizedStationWords(text.trim())
}

/**
 * rv135: the English words of a station name in CJK script (see EXONYMS), with "station" for its
 * station sign (駅, 站, 역) at the end; empty where the name is none of them. Only whole names:
 * "東京" and "東京駅", not "東京ディズニーランド".
 */
internal fun romanizedStationWords(name: String): List<String> {
    val sign = STATION_SIGNS.firstOrNull { name.length > it.length && name.endsWith(it) }
    val town = if (sign == null) name else name.dropLast(sign.length).trim()
    val english = EXONYMS[town] ?: return emptyList()
    return english.split(' ') + if (sign != null) listOf("station") else emptyList()
}

// The signs of a station after its name: Japanese and Chinese, Korean.
private val STATION_SIGNS = listOf("駅", "站", "역")

// rv135: the big stations of Japan, China, Taiwan and Korea by their English names, as one types them
// abroad ("Tokyo Station"). Transitous names them in their own script there.
private val EXONYMS = mapOf(
    "東京" to "tokyo", "新宿" to "shinjuku", "渋谷" to "shibuya", "池袋" to "ikebukuro", "品川" to "shinagawa",
    "上野" to "ueno", "秋葉原" to "akihabara", "新横浜" to "shin yokohama", "横浜" to "yokohama", "名古屋" to "nagoya",
    "京都" to "kyoto", "新大阪" to "shin osaka", "大阪" to "osaka", "梅田" to "umeda", "難波" to "namba",
    "神戸" to "kobe", "三ノ宮" to "sannomiya", "三宮" to "sannomiya", "広島" to "hiroshima", "博多" to "hakata",
    "仙台" to "sendai", "札幌" to "sapporo", "金沢" to "kanazawa", "奈良" to "nara",
    "北京" to "beijing", "北京南" to "beijing south", "北京西" to "beijing west", "上海" to "shanghai",
    "上海虹桥" to "shanghai hongqiao", "广州" to "guangzhou", "广州南" to "guangzhou south", "深圳" to "shenzhen",
    "香港" to "hong kong", "台北" to "taipei", "高雄" to "kaohsiung",
    "서울" to "seoul", "부산" to "busan", "용산" to "yongsan", "인천" to "incheon",
)

// Made once: the search compares every place in its list with what is typed at every key (#109).
private val MARKS = Regex("\\p{M}+")
private val NON_TOKEN = Regex("[^a-z0-9]+")

// The words of the last texts compared (names of places, queries), so a key typed does not
// take every name of the list apart again. Shared by all threads, hence guarded.
private const val TOKEN_CACHE_SIZE = 1024
private val TOKEN_CACHE = object : LinkedHashMap<String, List<String>>(TOKEN_CACHE_SIZE, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > TOKEN_CACHE_SIZE
}

// The words of station names written short or long: "Hbf" is "Hauptbahnhof", "Bhf" is "Bahnhof".
private val STATION_ALIASES = mapOf("hbf" to "hauptbahnhof", "hauptbahnhof" to "hbf", "bhf" to "bahnhof", "bahnhof" to "bhf")

// rv114: words that only say "station". A stop need not repeat them in its name: "Tokyo Station"
// typed is the stop "Tokyo", "Westkreuz Bahnhof" the stop "S Westkreuz" (never one of them alone).
private val STATION_ONLY_WORDS = setOf("station", "bahnhof", "bhf")

/** [query] without the words that only say "station" (see STATION_ONLY_WORDS), unless nothing else is left. */
internal fun withoutStationOnlyWords(query: List<String>): List<String> {
    val rest = query.filter { it !in STATION_ONLY_WORDS }
    return if (rest.isEmpty() || rest.size == query.size) query else rest
}

/**
 * rv141: other names of a station or street as one types them: "Zoo" (also "Bahnhof Zoo", "Zoo
 * Station") for Zoologischer Garten, "Kudamm" for the Kurfürstendamm. Each a run of the words of
 * a name and the words that may stand for it.
 */
private val NAME_ALIASES: List<Pair<List<String>, List<String>>> = listOf(
    listOf("zoologischer", "garten") to listOf("zoo"),
    listOf("kurfuerstendamm") to listOf("kudamm"),
)

/** rv141: the words of a name with each other name of it (see NAME_ALIASES) in place of its run; empty where it has none. */
internal fun aliasNames(words: List<String>): List<List<String>> {
    if (words.isEmpty()) return emptyList()
    val out = ArrayList<List<String>>(1)
    for ((run, alias) in NAME_ALIASES) {
        var at = 0
        while (at + run.size <= words.size) {
            if (words.subList(at, at + run.size) == run) out.add(words.take(at) + alias + words.drop(at + run.size))
            at++
        }
    }
    return out
}

// [words] with the words of the other names of it added (see NAME_ALIASES).
private fun withNameAliases(words: List<String>): List<String> {
    val other = aliasNames(words)
    return if (other.isEmpty()) words else words + other.flatten()
}

/** [words] with the other spelling of each short or long station word added ("hbf" and "hauptbahnhof"). */
internal fun withStationAliases(words: List<String>): List<String> =
    if (words.none { it in STATION_ALIASES }) words else words + words.mapNotNull { STATION_ALIASES[it] }

/** True when [word] of a name is the word [token] typed, also in its other spelling ("Hbf" for "Hauptbahnhof"). */
internal fun sameStationWord(word: String, token: String): Boolean = word == token || STATION_ALIASES[word] == token

// [joined] words with the long station words written short ("leipzig hauptbahnhof" as "leipzig hbf").
private fun shortStationWords(joined: String): String =
    joined.split(' ').joinToString(" ") { if (it == "hauptbahnhof" || it == "bahnhof") STATION_ALIASES.getValue(it) else it }

// [word] of a name begins with [token], also in its other spelling.
internal fun sameStationWordStart(word: String, token: String): Boolean =
    word.startsWith(token) || STATION_ALIASES[word]?.startsWith(token) == true

/**
 * How well [place] answers [query]: the share of the words of the query found at the start of
 * a word of its name, its second line or its areas, plus a little for a name that begins with
 * the query or is the query, and for a place near [near]. Words that only name the town count
 * when the place has them and are left out otherwise. Below zero when not every word is found.
 */
fun placeScore(query: List<String>, place: Stop, near: Pair<Double, Double>?): Double {
    if (query.isEmpty()) return 0.0
    // A stop is compared without the signs of the network and "Bhf" ("S+U Central Bhf" as "Central"),
    // and with them as well (r62): "S Adlershof" typed is the stop "S Adlershof (Berlin)", whose
    // short name "Adlershof" lacks the "S" (without it the stop fell below every place of that name).
    val nameWords = searchTokens(if (place.kind == PlaceKind.Stop) place.name.briefStopName() else place.name.shortStopName())
    val signedWords = if (place.kind == PlaceKind.Stop) searchTokens(place.name.plainStopName()) else nameWords
    val otherWords = searchTokens(listOfNotNull(place.detail, place.postcode).joinToString(" ") + " " + place.areas.joinToString(" "))
    // rv141: with the other names of it ("Zoo" for "Zoologischer Garten", see NAME_ALIASES).
    val aliasWords = withNameAliases(nameWords + signedWords).drop(nameWords.size + signedWords.size)
    val words = withStationAliases(nameWords + signedWords + aliasWords) + otherWords
    // A stop is a station: the words that only say so count as found in it (see STATION_ONLY_WORDS).
    val stationWords = if (place.kind == PlaceKind.Stop) query - withoutStationOnlyWords(query).toSet() else emptyList()
    var found = 0
    var counted = 0
    var inName = 0
    for (token in query) {
        val hit = words.any { it.startsWith(token) }
        if (token in TOWN_WORDS && !hit) continue
        counted++
        if (hit || token in stationWords) found++
        if (token in stationWords || nameWords.any { sameStationWordStart(it, token) } || signedWords.any { sameStationWordStart(it, token) } || aliasWords.any { it.startsWith(token) }) inName++
    }
    if (counted == 0) return 0.0
    var score = found.toDouble() / counted
    // rv114: below zero whatever the bonuses below add (at most 1.0 together): a place near that
    // lacks a word ("New York Penn Station" for "Baltimore Penn Station") no longer counts as an answer.
    if (found < counted) score -= 2.0
    // The name itself, rather than its address, holds the words.
    score += 0.3 * inName / counted
    val joinedName = nameWords.joinToString(" ")
    val joinedQuery = query.filter { it !in TOWN_WORDS }.joinToString(" ")
    val joinedSigned = signedWords.joinToString(" ")
    val joinedAliases = (aliasNames(nameWords) + aliasNames(signedWords)).map { it.joinToString(" ") }
    // "Leipzig Hauptbahnhof" typed is the name "Leipzig Hbf" (and the other way round).
    val shortQuery = shortStationWords(joinedQuery)
    // The stop "Tokyo" is the name "Tokyo Station" typed.
    val stopQuery = if (stationWords.isEmpty()) joinedQuery else query.filter { it !in TOWN_WORDS && it !in stationWords }.joinToString(" ")
    if (joinedQuery.isNotEmpty() && (
            joinedName == joinedQuery || joinedSigned == joinedQuery ||
                (stopQuery.isNotEmpty() && (joinedName == stopQuery || joinedSigned == stopQuery)) ||
                shortStationWords(joinedName) == shortQuery || shortStationWords(joinedSigned) == shortQuery ||
                joinedAliases.any { it == joinedQuery || (stopQuery.isNotEmpty() && it == stopQuery) || shortStationWords(it) == shortQuery }
            )
    ) {
        score += 0.4
    } else if (joinedQuery.isNotEmpty() && (joinedName.startsWith(joinedQuery) || joinedSigned.startsWith(joinedQuery) || joinedAliases.any { it.startsWith(joinedQuery) })) {
        score += 0.25
    }
    // Where two places answer alike, a stop comes first, and a place of a transit provider
    // before the same kind of place from OpenStreetMap.
    if (place.kind == PlaceKind.Stop) score += 0.1
    if (isOsmPlace(place)) score -= 0.05
    val distance = place.distanceMeters?.toDouble()
        ?: near?.let { from -> place.position?.let { groundDistance(from, it) } }
    if (distance != null) {
        score += when {
            distance <= NEAR_METERS -> 0.2
            distance <= CLOSE_METERS -> 0.1
            else -> 0.0
        }
    }
    return score
}

/**
 * Which group of the ranking a place with [score] falls in: 0 inside the region around
 * [region] (see [REGION_METERS]), 1 where its distance is not known, 2 outside, and 3 for a
 * place that does not hold every word of the query, wherever it is.
 */
fun regionTier(score: Double, place: Stop, region: Pair<Double, Double>?): Int {
    if (score < 0) return 3
    val distance = region?.let { from -> place.position?.let { groundDistance(from, it) } }
        ?: place.distanceMeters?.toDouble()
    return when {
        distance == null -> 1
        distance <= REGION_METERS -> 0
        else -> 2
    }
}

/**
 * [places] in the order they answer [query] best: the places of the region around [region]
 * first (see [regionTier]), within each group by [placeScore], so an exact name in the region
 * leads. Places that rank the same keep the order the providers gave them.
 * rv141: within each group the stops come before the other places (addresses, points of
 * interest) that answer as well or about as well, whichever source found them (see
 * [stopsBeforePlaces]): "Zoo Station" gives S+U Zoologischer Garten before the bar "Zoo
 * Station". Not where the query asks for a place (see [queryAsksForPlace]).
 */
fun rankPlaces(
    query: String,
    places: List<Stop>,
    near: Pair<Double, Double>?,
    region: Pair<Double, Double>? = near,
): List<Stop> {
    val tokens = searchTokens(query)
    if (tokens.isEmpty()) return places
    class Ranked(val place: Stop, val index: Int, val score: Double, val tier: Int)
    val ranked = places.mapIndexed { index, place ->
        // Without the position of the user, the middle of the region tells near from far.
        val score = placeScore(tokens, place, near ?: region)
        Ranked(place, index, score, regionTier(score, place, region))
    }
        .sortedWith(compareBy<Ranked> { it.tier }.thenByDescending { it.score }.thenBy { it.index })
    if (queryAsksForPlace(tokens, places.filter { it.kind == PlaceKind.Stop })) return ranked.map { it.place }
    // Each group of the region on its own: a place far away never comes before a stop near by this.
    return ranked.groupBy { it.tier }.toSortedMap().values.flatMap { group -> stopsBeforePlaces(tokens, group.map { it.place }) }
}

// rv141: words of a query that ask for a place of that kind, not for a station ("Café Einstein", "Hotel Adlon"),
// in the languages of the countries with station data too ("Musée", "Museo", "Ristorante", "Pharmacie").
private val PLACE_KIND_WORDS = setOf(
    "bar", "cafe", "restaurant", "hotel", "hostel", "pension", "museum", "kino", "cinema", "theater", "theatre",
    "club", "pub", "kneipe", "imbiss", "pizzeria", "apotheke", "pharmacy", "supermarkt", "supermarket",
    "baeckerei", "bakery", "galerie", "gallery", "klinik", "krankenhaus", "hospital", "praxis", "arzt",
    // French, Italian, Spanish, Dutch, Czech, Polish (accents and marks taken off, as searchTokens does).
    "musee", "museo", "muzeum", "ristorante", "trattoria", "osteria", "boulangerie", "brasserie", "pharmacie",
    "farmacia", "apotheek", "lekarna", "apteka", "hopital", "ospedale", "ziekenhuis", "nemocnice", "szpital",
    "bioscoop", "teatro", "kavarna", "kawiarnia", "cafeteria", "albergo", "hotell", "restauracja",
)

// rv141: a house number after a word ("Kudamm 21", "Invalidenstr. 3a") or a postcode.
private val HOUSE_NUMBER = Regex("[0-9]{1,4}[a-z]?")
private val POSTCODE_TOKEN = Regex("[0-9]{5}")

/**
 * rv141: true where the words [tokens] of a query ask for an address or a point of interest
 * rather than a station: a word of a kind of place ("Café", "Hotel", "Museum", "Bar", see
 * PLACE_KIND_WORDS), a house number after a word ("Kudamm 21") or a postcode. "U2", "S1" or
 * "Terminal" alone are no such words.
 */
internal fun queryAsksForPlace(tokens: List<String>): Boolean = placeSignals(tokens).isNotEmpty()

/**
 * rv141 review: as [queryAsksForPlace], but a word that the name of one of [stops] bears is no
 * sign of a place, where that stop answers the query by its name (see [nameMatch]): "Hôtel de
 * Ville" (the Métro station), "Musée d'Orsay" (the RER station), "Times Sq-42 St" or "Flughafen
 * BER Terminal 1" ask for the station; "Hermannstraße 1" still asks for the address.
 */
internal fun queryAsksForPlace(tokens: List<String>, stops: List<Stop>): Boolean {
    val signals = placeSignals(tokens)
    if (signals.isEmpty()) return false
    // Only the stops that bear one of the words are looked at closer (the list may be long).
    val bearing = stops.filter { stop -> stopNameWords(stop).any { it in signals } }
    if (bearing.isEmpty()) return true
    val borne = bearing.filter { nameMatch(tokens, it) >= NameMatch.Words }.flatMapTo(HashSet()) { stopNameWords(it) }
    return signals.any { it !in borne }
}

// The words of a query that ask for a place (see queryAsksForPlace).
private fun placeSignals(tokens: List<String>): Set<String> {
    val out = HashSet<String>()
    tokens.forEachIndexed { at, token ->
        if (token in PLACE_KIND_WORDS || POSTCODE_TOKEN.matches(token)) out.add(token)
        else if (at >= 1 && HOUSE_NUMBER.matches(token) && tokens.first().any { it.isLetter() }) out.add(token)
    }
    return out
}

// The words of the name of a stop, as shown and as signed.
private fun stopNameWords(stop: Stop): List<String> =
    searchTokens(stop.name.briefStopName()) + searchTokens(stop.name.plainStopName())

/** rv141: how well the name of a place holds a query (see [nameMatch]), from none to the whole name. */
internal enum class NameMatch { None, Generic, Elsewhere, Words, Start, Exact }

/**
 * rv141: how well the name of [place] holds the words [query] typed: [NameMatch.Exact] where it is
 * the query (also by another name of it, "Zoo" for Zoologischer Garten; a stop also without the
 * words that only say "station" and its signs, and either without the name of the town);
 * [NameMatch.Start] where it begins with it, [NameMatch.Words] where every word begins a word of
 * it, [NameMatch.Elsewhere] where a word is only in its second line or areas, [NameMatch.None]
 * where a word is missing. [NameMatch.Generic] for a stop that holds nothing of the query but
 * the name of the town and the word "station" it does not bear ("Station Berlin": S+U Berlin
 * Hauptbahnhof): it answers only as every station of the town would.
 */
internal fun nameMatch(query: List<String>, place: Stop): NameMatch {
    if (query.isEmpty() || placeScore(query, place, null) < 0) return NameMatch.None
    val stop = place.kind == PlaceKind.Stop
    val names = (
        if (stop) listOf(searchTokens(place.name.briefStopName()), searchTokens(place.name.plainStopName())) else listOf(searchTokens(place.name.shortStopName()))
        ).filter { it.isNotEmpty() }
    // The words of the town it lies in ("Paris Gare de Lyon" is "Gare de Lyon" in Paris).
    val town = TOWN_WORDS + place.areas.flatMap { searchTokens(it) }
    val variants = (names + names.flatMap { aliasNames(it) }).let { all -> all + all.map { words -> words.filter { it !in town } }.filter { it.isNotEmpty() } }
        .map { words -> words.map { if (it == "hauptbahnhof" || it == "bahnhof") STATION_ALIASES.getValue(it) else it } }
        .distinct()
    val nameWords = variants.flatten().toSet()
    fun short(token: String) = if (token == "hauptbahnhof" || token == "bahnhof") STATION_ALIASES.getValue(token) else token
    // The town's name counts only where the name bears it (as the town words of placeScore); a stop needs no word for "station" (see STATION_ONLY_WORDS).
    val own = query.filter { it !in town || it in nameWords }.map(::short)
    val core = if (stop) withoutStationOnlyWords(own) else own
    if (stop) {
        val strict = query.filter { it !in TOWN_WORDS && it !in STATION_ONLY_WORDS }
        val unborne = query.any { it in STATION_ONLY_WORDS && short(it) !in nameWords && it !in nameWords }
        if (strict.isEmpty() && unborne && query.any { it !in TOWN_WORDS }) return NameMatch.Generic
    }
    if (core.isEmpty()) return NameMatch.Elsewhere
    val typed = core.joinToString(" ")
    // Either side without the words of the town: "Gare de Lyon" typed is "Paris Gare de Lyon" in Paris.
    val bare = core.filter { it !in town }
    if (variants.any { it == core || it == bare }) return NameMatch.Exact
    if (variants.any { it.joinToString(" ").startsWith(typed) || (bare.isNotEmpty() && it.joinToString(" ").startsWith(bare.joinToString(" "))) }) return NameMatch.Start
    if (core.all { token -> nameWords.any { it.startsWith(token) || STATION_ALIASES[it]?.startsWith(token) == true } }) return NameMatch.Words
    return NameMatch.Elsewhere
}

/**
 * rv141: [ranked] (one group of the region, in the order of [placeScore]) with its stops before
 * its other places, each kind in its own order: the next place comes before the next stop only
 * where its name answers [query] clearly better (two steps of [NameMatch]: the whole name against
 * a stop that holds the words only somewhere in its name, or only by the town and "station").
 * So a station is found first by its name, also where a bar or a square bears the same.
 */
internal fun stopsBeforePlaces(query: List<String>, ranked: List<Stop>): List<Stop> {
    val stops = ranked.filter { it.kind == PlaceKind.Stop }
    if (stops.isEmpty() || stops.size == ranked.size) return ranked
    val others = ranked.filter { it.kind != PlaceKind.Stop }
    val out = ArrayList<Stop>(ranked.size)
    var s = 0
    var o = 0
    // Each name looked at once (rv141 review: long lists of results).
    val stopMatch = IntArray(stops.size) { -1 }
    val otherMatch = IntArray(others.size) { -1 }
    fun stopAt(i: Int): Int = stopMatch[i].takeIf { it >= 0 } ?: nameMatch(query, stops[i]).ordinal.also { stopMatch[i] = it }
    fun otherAt(i: Int): Int = otherMatch[i].takeIf { it >= 0 } ?: nameMatch(query, others[i]).ordinal.also { otherMatch[i] = it }
    while (s < stops.size && o < others.size) {
        if (otherAt(o) >= stopAt(s) + 2) out.add(others[o++]) else out.add(stops[s++])
    }
    while (s < stops.size) out.add(stops[s++])
    while (o < others.size) out.add(others[o++])
    return out
}

/**
 * rv106: [ranked] without the namesakes far abroad of the region around [region] while the
 * region has places that answer [query] themselves: "Museum" typed in Berlin shows Berlin's,
 * not Toronto's station "Museum". rv114: the same for every place outside the region (see
 * [REGION_METERS]), within Europe too ("Alexanderplatz" typed in Berlin shows no "Chur,
 * Alexanderplatz"). A place outside stays where the query names it: the query holds the whole
 * name of its town or country ("Tokyo", "Alexanderplatz Chur"), or it is a town typed in full
 * ("Dresden"), or a word of the query it holds is in none of the places of the region ("Museum
 * Shinjuku" in Berlin), or the region has no place for the query at all. Where the query names
 * a town in full, the places outside the region lie in or near that town (within
 * [REGION_METERS] of one of its places): "Tokyo Station" typed in Berlin shows Tokyo's, not a
 * restaurant "Tokyo Station" in Bremen.
 * rv114 review: the area of the local network counts as the region where the region lies in it
 * (all of Brandenburg from Berlin: "Cottbus" keeps "Cottbus, Stadthalle" though Berlin has a
 * "Cottbusser Platz"); only a place that answers the query makes its town a typed one ("Gare
 * de Lyon" names no town Lyon); and within Europe a place that holds none of the words stays,
 * as before: the provider found it by another name of it ("Prag" brings "Praha hl.n.").
 */
fun withoutFarNamesakes(query: String, ranked: List<Stop>, region: Pair<Double, Double>?): List<Stop> {
    if (region == null) return ranked
    val tokens = searchTokens(query).filter { it !in TOWN_WORDS }
    if (tokens.isEmpty()) return ranked
    val inNetwork = inVbbArea(region.first, region.second)
    fun outside(position: Pair<Double, Double>): Boolean =
        groundDistance(region, position) > REGION_METERS && !(inNetwork && inVbbArea(position.first, position.second))
    fun answers(place: Stop): Boolean = placeScore(tokens, place, null) >= 0
    // Every word of a name or area in the query.
    fun typed(text: String): Boolean = searchTokens(text).let { it.isNotEmpty() && tokens.containsAll(it) }
    fun townTyped(place: Stop): Boolean = place.areas.any { typed(it) } ||
        // A town itself ("Dresden", "Dresden" as its second line or area), never a stop of that name.
        (place.kind != PlaceKind.Stop && place.name.substringBefore(',').let { own -> typed(own) && (listOfNotNull(place.detail) + place.areas).any { searchTokens(it) == searchTokens(own) } })
    val towns = ranked.mapNotNull { place -> place.position?.takeIf { outside(it) && townTyped(place) && answers(place) } }
    val local = ranked.filter { place ->
        val position = place.position
        position != null && !outside(position) && answers(place)
    }
    if (towns.isEmpty() && local.isEmpty()) return ranked
    val localWords = local.flatMapTo(HashSet()) { placeWords(it) }
    return ranked.filter { place ->
        val position = place.position ?: return@filter true
        if (!outside(position) || (townTyped(place) && answers(place))) return@filter true
        // The town typed in full: what lies in or near it, nothing elsewhere.
        if (towns.isNotEmpty()) return@filter towns.any { groundDistance(it, position) <= REGION_METERS }
        val words = placeWords(place)
        // Within Europe, a place found by another name of it ("Praha hl.n." for "Prag") is no namesake.
        if (!farAbroad(region, position) && tokens.none { token -> words.any { it.startsWith(token) } }) return@filter true
        tokens.any { token -> words.any { it.startsWith(token) } && localWords.none { it.startsWith(token) } }
    }
}

/**
 * rv135: [ranked] without the places of the region around [region] that hold none of the words of
 * [query] other than those that only say "station" (see STATION_ONLY_WORDS), where some place
 * answers the query in full: "Tokyo Station" typed in Berlin no longer lists the local stops
 * "Feuerwache" or "Gaspumpstation", nor a "Döner Station", which the providers found by the
 * word "station" alone, before Tokyo's station. Outside the region nothing goes here (a far
 * station found by another name of it, see [withoutFarNamesakes]); a query without such a word,
 * or of nothing but such words, keeps everything.
 */
fun withoutStationWordOnlyMatches(query: String, ranked: List<Stop>, region: Pair<Double, Double>?): List<Stop> {
    // rv135 review: without a region no place lies in it (as in withoutFarNamesakes): a far station
    // found by another name of it ("Москва" for "Moscow Station") was dropped with the local ones.
    if (region == null) return ranked
    val tokens = searchTokens(query).filter { it !in TOWN_WORDS }
    val core = withoutStationOnlyWords(tokens)
    if (core.size == tokens.size) return ranked
    if (ranked.none { placeScore(tokens, it, null) >= 0 }) return ranked
    return ranked.filter { place ->
        // A place without a position stays, as in withoutFarNamesakes.
        val position = place.position ?: return@filter true
        if (groundDistance(region, position) > REGION_METERS) return@filter true
        val words = placeWords(place)
        core.any { token -> words.any { it.startsWith(token) } }
    }
}

// Every word of a place: its name (with the other spellings of station words), second line, postcode and areas.
private fun placeWords(place: Stop): List<String> =
    withStationAliases(withNameAliases(searchTokens(place.name))) +
        searchTokens(listOfNotNull(place.detail, place.postcode).joinToString(" ") + " " + place.areas.joinToString(" "))

/**
 * rv106: the middle of the region a search for places prefers: [base] (the user's position, else
 * the middle of the region known), unless the search is about a place far abroad of it,
 * [anchor] (the other end of the journey being planned, the middle of the map searched on):
 * then that one. Planning a trip in Tokyo from Berlin, "Shibuya" finds Tokyo's; within Europe
 * (and a few hundred kilometres anywhere) the user's own region stays, as before.
 */
fun searchRegionWith(base: Pair<Double, Double>?, anchor: Pair<Double, Double>?): Pair<Double, Double>? = when {
    anchor == null -> base
    base == null -> anchor
    farAbroad(base, anchor) -> anchor
    else -> base
}

/**
 * True when two places that are not stops are one: close together, and the name of one is the
 * first part of the other ("Street 12" and "Street 12, District"), or they have the same name.
 */
fun sameSpot(a: Stop, b: Stop, meters: Double = 80.0): Boolean {
    val first = a.position ?: return false
    val second = b.position ?: return false
    if (groundDistance(first, second) > meters) return false
    val one = searchTokens(a.name.substringBefore(',')).joinToString(" ")
    val other = searchTokens(b.name.substringBefore(',')).joinToString(" ")
    return one.isNotEmpty() && (one == other || one.startsWith(other) || other.startsWith(one))
}

// The products of a station with regional or long-distance trains (see longDistanceStations).
private val FAR_PRODUCTS = setOf("express", "regional")

// Words after the name of the town that make a station its main one ("Hamburg Hbf").
private val MAIN_STATION_WORDS = setOf("hbf", "hauptbahnhof", "central", "centraal")

// Two hits this close are one station (two providers, or a station and its stop for trains).
private const val SAME_FAR_STATION_METERS = 300.0

/**
 * The block "Long distance" below the local hits of a search: the stations among [candidates]
 * whose name is the town [query] names or starts with it as a whole word ("Hamburg Hbf",
 * "Hamburg-Altona" for "Hamburg"; never "Hamburger Str."), served by regional or long-distance
 * trains and outside the region around [region] (those are local hits already). Each station
 * once, none of [local] again. Ranked by importance: long-distance trains first, the main
 * station of the town first, then the order of the providers; at most [limit].
 */
fun longDistanceStations(
    query: String,
    candidates: List<Stop>,
    local: List<Stop>,
    region: Pair<Double, Double>? = null,
    limit: Int = 5,
): List<Stop> {
    val typed = searchTokens(query)
    if (typed.isEmpty()) return emptyList()
    class Far(val stop: Stop, val index: Int, val rank: Int)
    fun same(a: Stop, b: Stop): Boolean = sameFarStation(a, b)
    val ranked = candidates.mapIndexedNotNull { index, stop ->
        if (stop.kind != PlaceKind.Stop || stop.products.none { it in FAR_PRODUCTS }) return@mapIndexedNotNull null
        val words = searchTokens(stop.name.substringBefore('(').substringBefore('['))
        // rv114: "Tokyo Station" typed is the station "Tokyo" too (see STATION_ONLY_WORDS).
        val tokens = if (startsWithWords(words, typed)) typed else withoutStationOnlyWords(typed)
        if (!startsWithWords(words, tokens)) return@mapIndexedNotNull null
        val position = stop.position
        if (region != null && position != null && groundDistance(region, position) <= REGION_METERS) return@mapIndexedNotNull null
        if (local.any { same(it, stop) }) return@mapIndexedNotNull null
        val rest = words.drop(tokens.size)
        val main = rest.isEmpty() || rest.first() in MAIN_STATION_WORDS
        // rv106: on another continent only the station that is the town typed ("Tokyo", "New York
        // Penn Station" typed in full); "Central" typed in Berlin shows no "Central Station" of Sydney.
        if (!main && region != null && position != null && farAbroad(region, position)) return@mapIndexedNotNull null
        Far(stop, index, (if ("express" in stop.products) 0 else 2) + (if (main) 0 else 1))
    }.sortedWith(compareBy<Far>({ it.rank }, { it.index }))
    val kept = ArrayList<Stop>()
    for (far in ranked) {
        if (kept.size >= limit) break
        if (kept.none { same(it, far.stop) }) kept.add(far.stop)
    }
    return kept
}

// [words] begin with [tokens], word by word ("Hbf" for "Hauptbahnhof" too).
private fun startsWithWords(words: List<String>, tokens: List<String>): Boolean =
    words.size >= tokens.size && (0 until tokens.size).all { sameStationWord(words[it], tokens[it]) }

// Two hits of one station: the same id or station, or this close (see SAME_FAR_STATION_METERS).
private fun sameFarStation(a: Stop, b: Stop): Boolean {
    if (a.id == b.id || sameStation(a, a.name, b, b.name)) return true
    val first = a.position ?: return false
    val second = b.position ?: return false
    return groundDistance(first, second) <= SAME_FAR_STATION_METERS
}

/** The list of a search in two blocks: the local hits and the block "Long distance" below them. */
data class SearchBlocks(val local: List<Stop>, val far: List<Stop>)

/**
 * The local hits [local] of a search for [query] and the block "Long distance" (see
 * [longDistanceStations]) from [far], the stations the sources found without the bias for the
 * region. A long-distance station of the town that lies outside the region around [region] is
 * in the block, also where it came among the local hits: there it moves into the block ("Stuttgart"
 * in Berlin puts Stuttgart Hbf below, not at the end of the local list). Places of [fixed] (by
 * id: the own position, history, favourites) stay where they are and are not repeated below.
 * Without a known region the local hits stay as they are.
 */
fun longDistanceBlocks(
    query: String,
    local: List<Stop>,
    far: List<Stop>,
    region: Pair<Double, Double>?,
    fixed: Set<String> = emptySet(),
): SearchBlocks {
    // rv115: the main station of a town typed alone stays with the town's stops listed here
    // ("Cottbus": Cottbus, Hauptbahnhof leads Cottbus's stops, see townMainStations).
    val townMains = townMainStations(query, local.filter { it.id !in fixed })
    val staying = local.filter { it.id in fixed } + townMains
    val fromLocal = if (region == null) emptyList() else local.filter { it.id !in fixed && townMains.none { main -> main.id == it.id } }
    // Without a known region the local hits stay local: all of them count as local, not only the fixed ones.
    val block = longDistanceStations(query, far + fromLocal, local = if (region == null) local else staying, region = region)
    if (block.isEmpty()) return SearchBlocks(local, block)
    val rest = local.filter { place ->
        place.id in fixed || place.kind != PlaceKind.Stop || block.none { sameFarStation(it, place) }
    }
    return SearchBlocks(rest, block)
}

// Two places of one town (from two sources) within this distance are one.
private const val SAME_TOWN_METERS = 30_000.0

/**
 * [places] with each town (or district) place once: "Stuttgart" with "Stuttgart" as its
 * second line from two sources shows once, the first. A place counts as a town where its
 * name is its second line or one of its areas; stops, addresses and points of interest with
 * names of their own are never merged.
 */
fun withoutTwinTowns(places: List<Stop>): List<Stop> {
    fun townKey(place: Stop): String? {
        if (place.kind == PlaceKind.Stop) return null
        val name = searchTokens(place.name.substringBefore(','))
        if (name.isEmpty() || name.any { word -> word.any { it.isDigit() } }) return null
        val others = listOfNotNull(place.detail) + place.areas
        return name.joinToString(" ").takeIf { key -> others.any { searchTokens(it).joinToString(" ") == key } }
    }
    val kept = ArrayList<Stop>(places.size)
    val keys = ArrayList<String?>(places.size)
    for (place in places) {
        val key = townKey(place)
        val twin = key != null && kept.indices.any { index ->
            keys[index] == key && run {
                val a = kept[index].position
                val b = place.position
                a == null || b == null || groundDistance(a, b) <= SAME_TOWN_METERS
            }
        }
        if (!twin) {
            kept.add(place)
            keys.add(key)
        }
    }
    return if (kept.size == places.size) places else kept
}

// A place this close to a stop of its very name is that station (as SAME_STATION_METERS of the merge).
private const val STATION_PLACE_METERS = 300.0

// Two places closer than this with one name (see oneSpot) are one.
private const val ONE_SPOT_METERS = 80.0

/**
 * r62: [places] with each place once and no place that is a station listed as a stop: an address
 * or point of interest named as a stop of the list with its sign ("S Adlershof" from
 * OpenStreetMap beside the stop "S Adlershof (Berlin)") within [STATION_PLACE_METERS] of it is
 * left out, and of two places that are one spot (see [oneSpot]) the first stays. A place that
 * only shares the plain name of a stop ("Brandenburger Tor", "Schloss Charlottenburg",
 * "Alexanderplatz", a town hall beside its bus stop) is a destination of its own and stays.
 * Stops are never left out; the order is kept.
 */
fun withoutStationPlaces(places: List<Stop>): List<Stop> {
    // rv62: only a name with a sign or "Bhf" tells the station from what it is named after.
    fun signedName(stop: Stop): String? {
        val plain = stop.name.plainStopName()
        if (plain == plain.briefStopName()) return null
        return searchTokens(plain).joinToString(" ").takeIf { it.isNotEmpty() }
    }
    val stops = places.filter { it.kind == PlaceKind.Stop && it.position != null }
        .mapNotNull { stop -> signedName(stop)?.let { stop to it } }
    val kept = ArrayList<Stop>(places.size)
    for (place in places) {
        if (place.kind != PlaceKind.Stop) {
            val at = place.position
            // Only the name before a comma: "S Adlershof, Berlin" is the place "S Adlershof".
            val own = searchTokens(place.name.substringBefore(',')).joinToString(" ")
            val station = at != null && own.isNotEmpty() && stops.any { (stop, name) ->
                name == own && groundDistance(stop.position!!, at) <= STATION_PLACE_METERS
            }
            if (station) continue
            if (kept.any { it.kind != PlaceKind.Stop && oneSpot(it, place) }) continue
        }
        kept.add(place)
    }
    return if (kept.size == places.size) places else kept
}

/**
 * rv62: true when two places that are not stops are one spot found twice: within
 * [ONE_SPOT_METERS], and the words of the whole name of one are those of the other or its
 * first words ("Street 12" and "Street 12, District", "Alexa" and "Alexa Shopping Center").
 * Unlike [sameSpot] the whole name counts (a provider's address "10178 Berlin-Mitte, Street 1"
 * is not one with "10178 Berlin-Mitte, Street 3"), a number is a word ("Street 1" is not
 * "Street 10"), and a street is not one with a house in it ("Street" and "Street 3").
 */
fun oneSpot(a: Stop, b: Stop): Boolean {
    val first = a.position ?: return false
    val second = b.position ?: return false
    if (groundDistance(first, second) > ONE_SPOT_METERS) return false
    val one = searchTokens(a.name)
    val other = searchTokens(b.name)
    if (one.isEmpty() || other.isEmpty()) return false
    val (short, long) = if (one.size <= other.size) one to other else other to one
    if (long.subList(0, short.size) != short) return false
    if (long.size == short.size) return true
    // A house number after a name without one is another place on that street.
    return !(long[short.size].first().isDigit() && short.none { word -> word.first().isDigit() })
}
