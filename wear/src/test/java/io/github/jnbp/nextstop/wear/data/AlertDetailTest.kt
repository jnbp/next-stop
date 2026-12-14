package io.github.jnbp.nextstop.wear.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertDetailTest {
    private val from = { line: String, platform: String -> "$line ab $platform" }

    @Test
    fun getOffSaysWhenAndChangeSaysWhereNext() {
        assertEquals("Flughafen München · an 15:15", alertDetail("Flughafen München", false, "an 15:15", null, null, from))
        assertEquals("München Hbf · S8 ab Gl. 2", alertDetail("München Hbf", true, "an 14:34", "S8", "Gl. 2", from))
        assertEquals("München Hbf · S8", alertDetail("München Hbf", true, null, "S8", null, from))
        assertEquals("München Hbf", alertDetail("München Hbf", true, null, null, null, from))
    }
}
