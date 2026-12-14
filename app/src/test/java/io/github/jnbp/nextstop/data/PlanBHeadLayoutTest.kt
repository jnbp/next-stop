package io.github.jnbp.nextstop.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * rv124 review: how the head of Plan B shares its width between its words and the age before the arrow.
 * rv132: the age is plain quiet text (no refresh mark, no button of its own): where even its short form
 * does not fit beside the gain it goes, before the gain is cut.
 */
class PlanBHeadLayoutTest {
    private fun layout(available: Float, both: Float? = 150f, words: Float = 90f, ageFull: Float? = 60f) =
        planBHeadLayout(available, both, words, ageFull = ageFull, ageShort = 35f)

    @Test
    fun theCountGoesFirstThenTheAgeGetsShorterThenTheAgeGoesThenTheGainIsCut() {
        assertEquals(PlanBHeadLayout(PlanBHeadFit.Both, PlanBAgeForm.Full), layout(210f))
        assertEquals(PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Full), layout(209f))
        assertEquals(PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Full), layout(150f))
        // The gain is not cut while a shorter age makes room for it whole.
        assertEquals(PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Short), layout(149f))
        assertEquals(PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Short), layout(125f))
        // rv132: no mark stays (there is none): the age goes whole, and the gain keeps its room.
        assertEquals(PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Hidden), layout(124f))
        assertEquals(PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Hidden), layout(90f))
        // Only without the age the gain is cut.
        assertEquals(PlanBHeadLayout(PlanBHeadFit.GainOnly, PlanBAgeForm.Hidden), layout(60f))
    }

    @Test
    fun withoutAnAgeTheWordsHaveItAllAsBefore() {
        assertEquals(PlanBHeadFit.Both, layout(150f, ageFull = null).fit)
        assertEquals(PlanBHeadFit.GainOnly, layout(149f, ageFull = null).fit)
        // Words without a count ("· sucht …"): the age gets shorter only where they would be cut.
        assertEquals(PlanBAgeForm.Full, layout(90f, both = null, words = 30f).age)
        assertEquals(PlanBAgeForm.Short, layout(89f, both = null, words = 30f).age)
    }

    /**
     * On a 360 dp phone (head about 322 dp wide: 16 dp page margins, the 6 dp indent), in German
     * and English, at font scales 1.0, 1.3 and 2.0 (text widths estimated: letters 0.53 em, digits
     * 0.56, spaces and marks 0.28, the bold title's letters 0.62): at 1.0 the gain and the age in seconds both fit whole; at 1.3 the gain
     * is whole (the age shorter where needed); at 2.0 the age is gone before the gain is cut (rv132: no mark).
     */
    @Test
    fun onA360DpPhoneTheGainStaysWholeUpTo130Percent() {
        for (folder in listOf("values", "values-de")) {
            val res = listOf(File("app/src/main/res/$folder"), File("src/main/res/$folder")).first { it.isDirectory }
            val xml = res.listFiles()!!.filter { it.name.endsWith(".xml") }.joinToString("") { it.readText() }
            fun string(name: String) = Regex("<string name=\"$name\">([^<]*)</string>").find(xml)!!.groupValues[1]
            for (unit in listOf("seconds" to "59", "minutes" to "88")) for (scale in listOf(1.0f, 1.3f, 2.0f)) {
                val ageFull = string("rv112_fresh_short_${unit.first}").replace("%1\$d", unit.second)
                val ageShort = string("rv124_age_short_${unit.first}").replace("%1\$d", unit.second)
                // Roboto-like advances: spaces and marks narrow, digits 0.56 em, letters 0.53 em (a little wide).
                fun width(text: String, sp: Float, em: Float = 0.53f) =
                    text.sumOf { c -> (if (c == ' ' || c == '·' || c == '′' || c == '…') 0.28 else if (c.isDigit()) 0.56 else em.toDouble()) }.toFloat() * sp * scale
                val available = 322f - 26f - 2 * 6f - 16f - width("Plan B", 14f, 0.62f)
                // rv132: the age is its words alone with the gap before them (no mark, no 48 dp touch area).
                fun age(text: String?) = text?.let { 6f + width(it, 12f) } ?: 0f
                for (gainName in listOf("rv95_gain_earlier", "rv95_gain_same", "rv95_gain_later")) {
                    val gain = "· " + string(gainName).replace("%d", "15")
                    val least = width("· +10′…", 13f)
                    val fit = planBHeadLayout(available, width("· 5 Wege · $gain", 13f), width(gain, 13f), age(ageFull), age(ageShort))
                    val ageWidth = when (fit.age) {
                        PlanBAgeForm.Full -> age(ageFull)
                        PlanBAgeForm.Short -> age(ageShort)
                        PlanBAgeForm.Hidden -> age(null)
                    }
                    val left = available - ageWidth
                    assertTrue("$folder $scale $gain: $fit, words get $left of ${width(gain, 13f)}", left >= minOf(least, width(gain, 13f)))
                    if (scale <= 1.3f) assertTrue("$folder $scale $gain: $fit, words get $left of ${width(gain, 13f)}", left >= width(gain, 13f))
                    if (left < width(gain, 13f)) assertEquals("$folder $scale $gain", PlanBAgeForm.Hidden, fit.age)
                    if (scale == 1.0f && unit.first == "seconds") {
                        assertEquals("$folder $gain", PlanBAgeForm.Full, fit.age)
                        assertTrue("$folder $gain: $left", left >= width(gain, 13f))
                    }
                }
            }
        }
    }
}
