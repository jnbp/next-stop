package io.github.jnbp.nextstop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jnbp.nextstop.R
import io.github.jnbp.nextstop.data.RegionCountry
import io.github.jnbp.nextstop.data.Support
import io.github.jnbp.nextstop.data.germanyWideRealtime
import io.github.jnbp.nextstop.ui.theme.AppColors
import io.github.jnbp.nextstop.ui.theme.AppFont

/*
 * rv118map (the owner, 11 December 2026): the parts of the page "Regionen & Daten" (RegionsPage.kt)
 * added tonight: the search field above the countries (under their header and the legend of the
 * marks, which stay where they were agreed), the line when nothing is found, and what the
 * fold-out of Germany says first: the whole country through DELFI, long-distance trains included.
 */

private const val REGION_SEARCH_MAX_LENGTH = 40

/** The search field of the countries: a glass of search, the query, and a cross to clear it (as the search of the disruptions). */
@Composable
internal fun RegionSearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val hint = stringResource(R.string.rv118_regions_search_hint)
    val keyboard = LocalSoftwareKeyboardController.current
    BasicTextField(
        value = value,
        onValueChange = { onChange(it.take(REGION_SEARCH_MAX_LENGTH)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The list filters as it is typed: the key of the keyboard only puts the keyboard away (review), so the countries found are seen.
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        textStyle = TextStyle(color = AppColors.Ink, fontSize = 15.sp, fontFamily = AppFont),
        cursorBrush = SolidColor(AppColors.Blue),
        modifier = modifier
            .fillMaxWidth()
            .testTag(UiTags.REGIONS_SEARCH)
            .semantics { contentDescription = hint },
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(AppColors.Card)
                    .heightIn(min = 44.dp)
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlyphIcon(Glyph.Search, color = AppColors.Muted, size = 18.dp)
                Box(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
                    if (value.isEmpty()) Text(text = hint, color = AppColors.Muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    innerTextField()
                }
                FieldClearButton(visible = value.isNotEmpty(), onClear = { onChange("") })
            }
        },
    )
}

/** Said in place of the countries where the search finds none. */
@Composable
internal fun RegionSearchNothing(query: String, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.rv118_regions_search_none, query.trim()),
        color = AppColors.Muted,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        modifier = modifier.fillMaxWidth().testTag(UiTags.REGIONS_SEARCH_NONE).padding(horizontal = 8.dp, vertical = 12.dp),
    )
}

/**
 * At the top of Germany's "Verkehrsunternehmen und Datenquellen": the whole country comes through
 * DELFI, the nationwide timetable of every operator, DB Fernverkehr and DB Regio among them, and
 * how far it is live. Nothing for another country (see germanyWideRealtime).
 */
@Composable
internal fun GermanyWideLine(country: RegionCountry) {
    val regional = germanyWideRealtime(country) ?: return
    Column(modifier = Modifier.fillMaxWidth().testTag(UiTags.REGIONS_GERMANY_WIDE), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = stringResource(R.string.rv118_de_wide_title), color = AppColors.Ink, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 17.sp)
        Text(text = stringResource(R.string.rv118_de_wide_text), color = AppColors.Ink, fontSize = 13.sp, lineHeight = 17.sp)
        Text(
            text = stringResource(
                when (regional) {
                    Support.Yes -> R.string.rv118_de_wide_live_all
                    Support.No -> R.string.rv118_de_wide_live_long
                    else -> R.string.rv118_de_wide_live_partly
                },
            ),
            color = AppColors.Muted,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}
