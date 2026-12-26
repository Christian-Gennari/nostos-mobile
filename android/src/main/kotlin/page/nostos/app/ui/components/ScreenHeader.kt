package page.nostos.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import page.nostos.app.R
import page.nostos.app.ui.theme.NostosSizes

/**
 * The header every top-level place shares: its name and at most three quiet
 * icons, the first of which is search. Search takes the title's place while it
 * is in use, so the content starts right under the name the rest of the time.
 */
@Composable
fun NostosTopHeader(
    title: String,
    query: String,
    onQueryChange: (String) -> Unit,
    searchPlaceholder: String,
    actionCount: Int,
    modifier: Modifier = Modifier,
    showSearch: Boolean = true,
    trailingOverflow: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    var searchOpen by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    var takeFocus by remember { mutableStateOf(false) }
    if (showSearch && (searchOpen || query.isNotEmpty())) {
        val focus = remember { FocusRequester() }
        val close = {
            onQueryChange("")
            searchOpen = false
        }
        BackHandler(onBack = close)
        LaunchedEffect(Unit) {
            if (takeFocus) focus.requestFocus()
            takeFocus = false
        }
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onClick = close, modifier = Modifier.testTag("header-search-close"))
            SearchField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = searchPlaceholder,
                modifier = Modifier.weight(1f).focusRequester(focus).testTag("header-search-field"),
            )
        }
        return
    }
    val icons: @Composable RowScope.() -> Unit = {
        if (showSearch) {
            NostosTopBarIconButton(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = searchPlaceholder,
                onClick = {
                    takeFocus = true
                    searchOpen = true
                },
                modifier = Modifier.testTag("header-search"),
            )
        }
        actions()
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val titleWidth =
            with(density) {
                rememberTextMeasurer()
                    .measure(
                        text = title,
                        style = MaterialTheme.typography.headlineLarge,
                        layoutDirection = LocalLayoutDirection.current,
                        density = density,
                    ).size.width
                    .toDp()
            }
        val trailingInset =
            if (trailingOverflow) NostosSizes.topBarOverflowInset else NostosSizes.topBarIconInset
        val overflowShift =
            if (trailingOverflow) NostosSizes.topBarOverflowInset - NostosSizes.topBarIconInset else 0.dp
        val iconsWidth = NostosSizes.touchTarget * (actionCount + if (showSearch) 1 else 0)
        if (titleWidth + iconsWidth > maxWidth + trailingInset) {
            Column(modifier = Modifier.fillMaxWidth()) {
                ScreenTitle(text = title)
                Row(
                    modifier = Modifier.fillMaxWidth().offset(x = overflowShift),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                    content = icons,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScreenTitle(text = title, modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier.offset(x = overflowShift),
                    verticalAlignment = Alignment.CenterVertically,
                    content = icons,
                )
            }
        }
    }
}
