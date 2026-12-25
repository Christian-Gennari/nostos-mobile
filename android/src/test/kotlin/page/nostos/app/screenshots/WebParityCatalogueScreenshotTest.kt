package page.nostos.app.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import page.nostos.app.R
import page.nostos.app.testing.TestScreenshotSurface
import page.nostos.app.ui.components.EmptyState
import page.nostos.app.ui.components.HelpNotice
import page.nostos.app.ui.components.HelpText
import page.nostos.app.ui.components.HelpTextNotice
import page.nostos.app.ui.components.NostosButton
import page.nostos.app.ui.components.NostosButtonStyle
import page.nostos.app.ui.components.NostosCheckbox
import page.nostos.app.ui.components.NostosChip
import page.nostos.app.ui.components.NostosCompactButton
import page.nostos.app.ui.components.NostosIconButton
import page.nostos.app.ui.components.NostosMenuItem
import page.nostos.app.ui.components.NostosMultilineField
import page.nostos.app.ui.components.NostosProgressBar
import page.nostos.app.ui.components.NostosSegmented
import page.nostos.app.ui.components.NostosSwitch
import page.nostos.app.ui.components.NostosTab
import page.nostos.app.ui.components.NostosTextAction
import page.nostos.app.ui.components.NostosTextField
import page.nostos.app.ui.components.QuietNotice
import page.nostos.app.ui.components.SearchField
import page.nostos.app.ui.theme.NostosSizes
import page.nostos.app.ui.theme.NostosSpacing
import page.nostos.app.ui.theme.NostosTheme
import page.nostos.app.ui.theme.NostosType
import page.nostos.app.ui.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h3200dp-mdpi", application = Application::class)
class WebParityCatalogueScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var theme by mutableStateOf(ThemeMode.Light)

    private fun capture(
        name: String,
        themeMode: ThemeMode,
    ) {
        composeRule.runOnIdle { theme = themeMode }
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage("screenshots/ui-catalogue-$name.png")
    }

    @Test
    fun capturesTheSharedComponentCatalogueInEveryTheme() {
        composeRule.setContent {
            TestScreenshotSurface(themeMode = theme) {
                ComponentCatalogue()
            }
        }
        capture("light", ThemeMode.Light)
        capture("sepia", ThemeMode.Sepia)
        capture("mist", ThemeMode.Mist)
        capture("study", ThemeMode.Study)
        capture("dark", ThemeMode.Dark)
    }
}

@Composable
private fun ComponentCatalogue() {
    val colors = NostosTheme.colors
    val focusedField = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusedField.requestFocus() }
    }
    var segment by remember { mutableStateOf("pages") }
    var tab by remember { mutableStateOf(0) }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(colors.background)
                .testTag("ui-catalogue")
                .padding(NostosSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(NostosSpacing.medium),
    ) {
        CatalogueHeading("Buttons")
        NostosButton(text = "Primary", onClick = {})
        NostosButton(text = "Outline", onClick = {}, style = NostosButtonStyle.Outline)
        NostosButton(text = "Quiet", onClick = {}, style = NostosButtonStyle.Quiet)
        NostosButton(text = "Danger", onClick = {}, style = NostosButtonStyle.Danger)
        NostosButton(text = "Disabled", onClick = {}, enabled = false)
        NostosButton(
            text = "With icon",
            onClick = {},
            leadingIcon = painterResource(R.drawable.ic_download),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            NostosCompactButton(text = "Primary", onClick = {})
            NostosCompactButton(text = "Outline", onClick = {}, style = NostosButtonStyle.Outline)
            NostosCompactButton(text = "Quiet", onClick = {}, style = NostosButtonStyle.Quiet)
            NostosCompactButton(text = "Danger", onClick = {}, style = NostosButtonStyle.Danger)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
        ) {
            NostosCompactButton(text = "Disabled", onClick = {}, enabled = false)
            NostosCompactButton(text = "Disabled", onClick = {}, enabled = false, style = NostosButtonStyle.Outline)
            NostosTextAction(text = "Ghost", onClick = {})
            NostosTextAction(text = "Delete", onClick = {}, danger = true)
            NostosTextAction(text = "Disabled", onClick = {}, enabled = false)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NostosIconButton(
                painter = painterResource(R.drawable.ic_more_vertical),
                contentDescription = "More actions",
                onClick = {},
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_star_filled),
                contentDescription = "Favourite",
                onClick = {},
                showBadge = true,
            )
            NostosIconButton(
                painter = painterResource(R.drawable.ic_download),
                contentDescription = "Disabled",
                onClick = {},
                enabled = false,
            )
        }

        CatalogueHeading("Fields")
        NostosTextField(
            value = "",
            onValueChange = {},
            label = "Default label",
            placeholder = "Placeholder text",
        )
        NostosTextField(
            value = "Focused value",
            onValueChange = {},
            label = "Focused field",
            modifier = Modifier.focusRequester(focusedField),
        )
        NostosTextField(
            value = "Disabled value",
            onValueChange = {},
            label = "Disabled field",
            enabled = false,
        )
        NostosTextField(
            value = "Wrong",
            onValueChange = {},
            label = "Error field",
            isError = true,
            supportingText = "Enter a value.",
        )
        NostosTextField(
            value = "42",
            onValueChange = {},
            label = "With trailing",
            trailing = {
                Text(text = "pages", style = NostosType.detailMuted, color = colors.muted)
            },
        )
        NostosMultilineField(
            value = "A note with a few words.",
            onValueChange = {},
            label = "Note",
        )
        SearchField(value = "", onValueChange = {}, placeholder = "Search…")
        SearchField(value = "Moby", onValueChange = {}, placeholder = "Search…")

        CatalogueHeading("Selection controls")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NostosSwitch(checked = true, onCheckedChange = {})
            NostosSwitch(checked = false, onCheckedChange = {})
            NostosSwitch(checked = true, onCheckedChange = null, enabled = false)
            NostosCheckbox(checked = true, enabled = true)
            NostosCheckbox(checked = false, enabled = true)
            NostosCheckbox(checked = true, enabled = false)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NostosChip(label = "Selected", selected = true, onClick = {})
            NostosChip(label = "Unselected", selected = false, onClick = {})
            NostosChip(label = "Removable", selected = false, onClick = {}, removable = true)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NostosChip(label = "Selected removable", selected = true, onClick = {}, removable = true)
            NostosChip(
                label = "With icon",
                selected = false,
                onClick = {},
                painter = painterResource(R.drawable.ic_star),
            )
        }
        NostosSegmented(
            options = listOf("pages" to "Pages", "scroll" to "Scrolling"),
            selected = segment,
            onSelect = { segment = it },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NostosSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NostosTab(
                label = "Selected tab",
                selected = tab == 0,
                onClick = { tab = 0 },
                painter = painterResource(R.drawable.ic_book),
            )
            NostosTab(
                label = "Other tab",
                selected = tab == 1,
                onClick = { tab = 1 },
            )
        }

        CatalogueHeading("Menus")
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(colors.surface, RoundedCornerShape(NostosSizes.menuCorner))
                    .border(
                        NostosSpacing.hairline,
                        colors.border,
                        RoundedCornerShape(NostosSizes.menuCorner),
                    ).padding(vertical = NostosSizes.menuInset),
        ) {
            NostosMenuItem(
                text = "Default item",
                onClick = {},
                painter = painterResource(R.drawable.ic_copy),
            )
            NostosMenuItem(text = "Selected item", onClick = {}, selected = true)
            NostosMenuItem(text = "Unselected item", onClick = {}, selected = false)
            NostosMenuItem(text = "Danger item", onClick = {}, danger = true)
            NostosMenuItem(text = "Disabled item", onClick = {}, enabled = false)
        }

        CatalogueHeading("Dialog")
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(NostosSizes.dialogCorner),
            color = colors.surface,
            tonalElevation = 0.dp,
            border = androidx.compose.foundation.BorderStroke(NostosSpacing.hairline, colors.border),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(NostosSizes.dialogPadding)) {
                Text(text = "Remove this?", style = NostosType.dialogTitle, color = colors.text)
                Spacer(Modifier.height(NostosSpacing.small))
                Text(
                    text = "This cannot be undone.",
                    style = NostosType.dialogBody,
                    color = colors.muted,
                )
                Spacer(Modifier.height(NostosSpacing.xLarge))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    NostosCompactButton(text = "Cancel", onClick = {}, style = NostosButtonStyle.Outline)
                    Spacer(Modifier.size(NostosSpacing.small))
                    NostosCompactButton(text = "Remove", onClick = {}, style = NostosButtonStyle.Danger)
                }
            }
        }

        CatalogueHeading("Sheet")
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape =
                RoundedCornerShape(
                    topStart = NostosSizes.sheetCorner,
                    topEnd = NostosSizes.sheetCorner,
                ),
            color = colors.surface,
            tonalElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(NostosSpacing.large),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(
                                width = NostosSizes.sheetHandleWidth,
                                height = NostosSizes.sheetHandleHeight,
                            ).background(
                                colors.muted.copy(alpha = NostosSizes.SHEET_HANDLE_ALPHA),
                                RoundedCornerShape(percent = 50),
                            ),
                )
                Spacer(Modifier.height(NostosSpacing.large))
                Text(text = "Sheet content", style = NostosType.emptyDetail, color = colors.text)
            }
        }

        CatalogueHeading("Notices, empty state and progress")
        QuietNotice(text = "A quiet inline notice.")
        HelpNotice(title = "Help title", body = "A helpful explanation.")
        HelpNotice(title = "Danger title", body = "Something went wrong.", danger = true)
        HelpTextNotice(help = HelpText(R.string.error_offline_title, R.string.error_offline_body))
        HelpTextNotice(
            help = HelpText(R.string.error_rate_limited_title, R.string.error_rate_limited_body_soon),
            danger = true,
        )
        EmptyState(title = "Nothing here yet", body = "Detail text for the empty state.")
        NostosProgressBar(progress = 0.6f)
        NostosProgressBar()
    }
}

@Composable
private fun CatalogueHeading(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = NostosSpacing.large),
        style = NostosType.sectionLabel,
        color = NostosTheme.colors.text,
        textAlign = TextAlign.Start,
    )
}
