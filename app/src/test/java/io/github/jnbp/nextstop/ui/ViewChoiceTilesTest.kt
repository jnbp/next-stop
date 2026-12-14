package io.github.jnbp.nextstop.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

/** rv95 review: the pictures of the setup's tiles chart/list keep their size with a large system font. */
class ViewChoiceTilesTest {
    @Test
    fun thePicturesLeaveTheFontScaleOutButKeepTheScreensDensity() {
        val large = Density(2.75f, fontScale = 2f)
        val picture = pictureDensity(large)
        assertEquals(2.75f, picture.density, 0f)
        assertEquals(1f, picture.fontScale, 0f)
        // 8 sp in a picture is as tall as 8 dp, whatever the system font.
        with(picture) { assertEquals(8.dp.toPx(), 8.sp.toPx(), 0.001f) }
        with(large) { assertEquals(2f * 8.dp.toPx(), 8.sp.toPx(), 0.001f) }
    }
}
