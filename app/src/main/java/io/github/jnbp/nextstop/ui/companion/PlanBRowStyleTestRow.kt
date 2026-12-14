package io.github.jnbp.nextstop.ui.companion

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.jnbp.nextstop.BuildConfig
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.AppPrefs
import io.github.jnbp.nextstop.data.PlanBRowStyle
import io.github.jnbp.nextstop.ui.SegmentedToggle
import io.github.jnbp.nextstop.ui.SettingsRow
import io.github.jnbp.nextstop.ui.theme.AppColors

/** rv156: the test row is in the settings only in a debug build (playDebug, githubDebug). */
internal val PLAN_B_ROW_TEST_SHOWN: Boolean get() = BuildConfig.DEBUG

/**
 * rv156 "Plan-B-Liste (nur Testversion)": the four compact forms of Plan B's list to compare on
 * the device (see PlanBRowStyle). Shown only where [PLAN_B_ROW_TEST_SHOWN]; a release always uses B.
 * Read by Plan B each time it unfolds. Goes away with the forms that were not picked.
 */
@Composable
internal fun PlanBRowStyleTestRow(shape: Shape) {
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    var style by remember { mutableStateOf(prefs.planBRowStyleTest) }
    val styles = PlanBRowStyle.entries
    SettingsRow(
        shape = shape,
        title = stringResource(R.string.rv156_row_test_title),
        text = stringResource(R.string.rv156_row_test_text),
    ) {
        SegmentedToggle(
            labels = styles.map { it.name },
            selected = styles.indexOf(style),
            onSelect = { index ->
                style = styles[index]
                prefs.planBRowStyleTest = styles[index]
            },
            minHeight = 40.dp,
            ground = AppColors.Chip,
        )
    }
}
